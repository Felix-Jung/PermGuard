package com.permguard.app.ui

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.permguard.app.BuildConfig
import com.permguard.app.data.ActivityStatsStore
import com.permguard.app.data.AppAnalyticsSnapshot
import com.permguard.app.data.GlobalAnalyticsSnapshot
import com.permguard.app.data.PlaceNameResolver
import com.permguard.app.data.PolicyStore
import com.permguard.app.data.ReleaseInfo
import com.permguard.app.data.StatsRange
import com.permguard.app.data.UndoEntry
import com.permguard.app.data.UndoHistoryStore
import com.permguard.app.data.UpdateChecker
import com.permguard.app.model.AppMetaInfo
import com.permguard.app.model.AppPermState
import com.permguard.app.model.InstalledAppInfo
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermConfig
import com.permguard.app.model.PermEvent
import com.permguard.app.model.PermMode
import com.permguard.app.model.PermSpec
import com.permguard.app.model.PermTemplate
import com.permguard.app.model.SystemHookStatus
import com.permguard.app.noir.ActionType
import com.permguard.app.noir.ApkScanner
import com.permguard.app.noir.AppAuditResult
import com.permguard.app.noir.NoirScanStore
import com.permguard.app.noir.Recommendation
import com.permguard.app.noir.RiskThresholds
import com.permguard.app.noir.ScanProgress
import com.permguard.app.noir.ScanSummary
import com.permguard.app.root.ActiveBackend
import com.permguard.app.root.AppManagerController
import com.permguard.app.root.AppOpsController
import com.permguard.app.root.CapabilitySnapshot
import com.permguard.app.root.FirewallController
import com.permguard.app.root.PrivilegeMode
import com.permguard.app.root.PrivilegedShell
import com.permguard.app.root.RootShell
import com.permguard.app.root.SystemBridgeReader
import com.permguard.app.root.ScopeCheckState
import com.permguard.app.root.XposedScopeController
import com.permguard.app.root.XposedScopeStatus
import com.permguard.app.xposed.SystemPolicyEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File
import java.security.MessageDigest
import kotlin.math.roundToInt

// App update + NOIR privacy scan / tracker blackhole actions (split from MainViewModel.kt).

fun MainViewModel.setAutoCheckUpdate(enabled: Boolean) {
    viewModelScope.launch {
        val ctx = getApplication<Application>()
        val saved = withContext(Dispatchers.IO) {
            PolicyStore.saveConfig(ctx, _uiState.value.config.copy(autoCheckUpdate = enabled))
        }
        _uiState.update {
            it.copy(
                config = saved,
                snackbarMessage = if (enabled) "已开启启动时自动检测更新" else "已关闭自动检测更新"
            )
        }
    }
}

fun MainViewModel.checkForUpdates(manual: Boolean) {
    val current = _uiState.value
    if (current.isCheckingUpdate) return
    val now = System.currentTimeMillis()
    if (!manual) {
        if (!current.config.autoCheckUpdate) return
        if (now - current.config.lastUpdateCheckMs < UpdateChecker.AUTO_CHECK_INTERVAL_MS) return
    }
    viewModelScope.launch {
        _uiState.update { it.copy(isCheckingUpdate = true) }
        try {
            val result = UpdateChecker.checkLatestRelease(currentVersion = BuildConfig.VERSION_NAME)
            val ctx = getApplication<Application>()
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, _uiState.value.config.copy(lastUpdateCheckMs = System.currentTimeMillis()))
            }
            _uiState.update { it.copy(config = saved) }
            result.onSuccess { release ->
                when {
                    release == null -> {
                        if (manual) {
                            _uiState.update {
                                it.copy(snackbarMessage = "当前已是最新版本（v${BuildConfig.VERSION_NAME}）")
                            }
                        }
                    }
                    !manual && release.tagName == saved.ignoredUpdateTag -> Unit
                    else -> _uiState.update { it.copy(availableUpdate = release) }
                }
            }.onFailure { err ->
                if (manual) {
                    val reason = err.message?.takeIf { it.isNotBlank() && it.any { ch -> ch.code in 0x4E00..0x9FFF } }
                        ?: "请检查网络连接"
                    _uiState.update { it.copy(snackbarMessage = "检查更新失败：$reason") }
                }
            }
        } finally {
            _uiState.update { it.copy(isCheckingUpdate = false) }
        }
    }
}

fun MainViewModel.dismissUpdateDialog() {
    _uiState.update { it.copy(availableUpdate = null) }
}

fun MainViewModel.ignoreUpdateVersion(tagName: String) {
    viewModelScope.launch {
        val ctx = getApplication<Application>()
        val saved = withContext(Dispatchers.IO) {
            PolicyStore.saveConfig(ctx, _uiState.value.config.copy(ignoredUpdateTag = tagName))
        }
        _uiState.update {
            it.copy(
                config = saved,
                availableUpdate = null,
                snackbarMessage = "已忽略版本 $tagName 的提醒"
            )
        }
    }
}

fun MainViewModel.downloadAndInstallUpdate(release: ReleaseInfo) {
    if (_uiState.value.updateDownloadProgress != null) return
    val url = release.apkDownloadUrl
    if (url.isNullOrBlank()) {
        _uiState.update {
            it.copy(snackbarMessage = "该版本未附带直链 APK，请点「浏览器打开」前往 Release 下载")
        }
        return
    }
    viewModelScope.launch {
        _uiState.update { it.copy(updateDownloadProgress = 0f) }
        try {
            val ctx = getApplication<Application>()
            val fileResult = UpdateChecker.downloadApk(
                context = ctx,
                downloadUrl = url,
                fileName = release.apkFileName ?: "PermGuard-${release.tagName}.apk",
                onProgress = { progress ->
                    _uiState.update { it.copy(updateDownloadProgress = progress) }
                }
            )
            fileResult.onSuccess { apkFile ->
                val launched = runCatching {
                    UpdateChecker.launchApkInstaller(ctx, apkFile)
                }.getOrDefault(false)
                _uiState.update {
                    it.copy(
                        snackbarMessage = if (launched) {
                            "下载完成，已打开系统安装界面"
                        } else {
                            "请先允许「安装未知应用」权限，授权后再次点击即可安装"
                        }
                    )
                }
            }.onFailure { err ->
                val reason = err.message?.takeIf { it.isNotBlank() && it.any { ch -> ch.code in 0x4E00..0x9FFF } }
                    ?: "网络异常"
                _uiState.update {
                    it.copy(snackbarMessage = "下载失败：$reason，可改点「浏览器打开」")
                }
            }
        } finally {
            _uiState.update { it.copy(updateDownloadProgress = null) }
        }
    }
}

fun MainViewModel.scanAppPrivacyAudit(pkg: String) {
    if (_uiState.value.isScanningAppAudit) return
    _uiState.update { it.copy(isScanningAppAudit = true) }
    viewModelScope.launch {
        try {
            val ctx = getApplication<Application>()
            val audit = ApkScanner.scanSingleApp(ctx, pkg)
            if (audit != null) {
                val merged = NoirScanStore.upsert(_uiState.value.noirSummary, audit)
                    ?: ScanSummary(
                        scannedAtMillis = System.currentTimeMillis(),
                        totalPackagesOnDevice = maxOf(1, _uiState.value.apps.size),
                        candidatePackages = 1,
                        highRiskCount = if (audit.score >= RiskThresholds.HIGH_RISK_SCORE) 1 else 0,
                        uniqueTrackerDomains = audit.trackerHosts.sorted(),
                        apps = listOf(audit)
                    )
                val dataBytes = withContext(Dispatchers.IO) {
                    NoirScanStore.save(ctx, merged)
                    ActivityStatsStore.getLocalDataSizeBytes(ctx)
                }
                _uiState.update { it.copy(noirSummary = merged, localDataSizeBytes = dataBytes) }
            }
            _uiState.update {
                if (it.selectedAppPkg == pkg) {
                    it.copy(
                        selectedAppAudit = audit,
                        isScanningAppAudit = false,
                        snackbarMessage = if (audit != null) {
                            "扫描完成：发现 ${audit.trackerSdks.size} 个追踪 SDK、${audit.trackerHosts.size} 个追踪域名"
                        } else {
                            "无法读取该应用安装包"
                        }
                    )
                } else {
                    it.copy(isScanningAppAudit = false)
                }
            }
        } catch (_: Throwable) {
            _uiState.update {
                it.copy(
                    isScanningAppAudit = false,
                    snackbarMessage = "隐私扫描失败，请稍后重试"
                )
            }
        }
    }
}

fun MainViewModel.toggleAppTrackerBlocking(pkg: String, enabled: Boolean) {
    val caps = _uiState.value.capabilities
    val scopeState = _uiState.value.xposedScope.stateFor(pkg)
    val appLabel = _uiState.value.appLabels[pkg] ?: pkg
    val msg = when {
        !enabled -> "已关闭追踪域名拦截"
        !caps.canUseSystemHooks -> "规则已保存（当前为 ${caps.backend.label}，需 Root + 系统框架模块生效）"
        scopeState == ScopeCheckState.IN_SCOPE -> "已开启追踪域名拦截（作用域已就绪，重启目标应用即生效）"
        scopeState == ScopeCheckState.MISSING && _uiState.value.xposedScope.cliAvailable ->
            "规则已保存，但该应用未勾作用域（点下方按钮一键加入）"
        scopeState == ScopeCheckState.MISSING ->
            "规则已保存；尚未在 LSPosed 勾选该应用，请前往勾选并重启目标应用"
        else -> "已开启追踪域名拦截（请确认已在 LSPosed 勾选该应用并重启）"
    }
    updateTrackerConfig(
        transform = { cfg ->
            val nextEnabled = cfg.trackerBlockEnabledPackages.toMutableSet().apply {
                if (enabled) add(pkg) else remove(pkg)
            }
            cfg.copy(trackerBlockEnabledPackages = nextEnabled)
        },
        undoSummary = "$appLabel · ${if (enabled) "开启" else "关闭"}追踪域名黑洞",
        undoPkg = pkg,
        message = msg
    )
}

fun MainViewModel.addAppsToXposedScope(pkgs: Collection<String>) {
    viewModelScope.launch {
        val result = XposedScopeController.addPackagesToScope(pkgs, forceStop = true)
        val refreshed = XposedScopeController.readScope(getApplication())
        _uiState.update { state ->
            val msg = result.fold(
                onSuccess = { count -> "已将 $count 款应用加入作用域并重启，下次打开即生效" },
                onFailure = { err ->
                    val reason = err.message?.takeIf { m -> m.any { ch -> ch.code in 0x4E00..0x9FFF } }
                        ?: "请前往 LSPosed/Vector 手动勾选"
                    "添加作用域失败：$reason"
                }
            )
            state.copy(xposedScope = refreshed, snackbarMessage = msg)
        }
    }
}

fun MainViewModel.blockTrackerDomains(pkg: String, domains: Collection<String>, enableNow: Boolean = true) {
    val cleaned = domains.mapNotNull { normalizeTrackerDomainRule(it) }.distinct()
    if (cleaned.isEmpty()) {
        _uiState.update { it.copy(snackbarMessage = "请输入有效的域名规则（例如 alog.umeng.com）") }
        return
    }
    val caps = _uiState.value.capabilities
    val appLabel = _uiState.value.appLabels[pkg] ?: pkg
    val suffix = if (!caps.canUseSystemHooks) "（当前为 ${caps.backend.label}，需 Root + 框架模块生效）" else ""
    updateTrackerConfig(
        transform = { cfg ->
            val map = cfg.trackerBlockedDomains.toMutableMap()
            val nextSet = (map[pkg].orEmpty() + cleaned).toCollection(LinkedHashSet())
            map[pkg] = nextSet
            val nextEnabled = if (enableNow) cfg.trackerBlockEnabledPackages + pkg else cfg.trackerBlockEnabledPackages
            cfg.copy(
                trackerBlockedDomains = map,
                trackerBlockEnabledPackages = nextEnabled
            )
        },
        undoSummary = "$appLabel · 添加 ${cleaned.size} 条黑洞域名",
        undoPkg = pkg,
        message = "已添加 ${cleaned.size} 条拦截域名规则$suffix"
    )
}

fun MainViewModel.removeTrackerBlockedDomain(pkg: String, domain: String) {
    val appLabel = _uiState.value.appLabels[pkg] ?: pkg
    updateTrackerConfig(
        transform = { cfg ->
            val map = cfg.trackerBlockedDomains.toMutableMap()
            val nextSet = map[pkg].orEmpty() - domain
            if (nextSet.isEmpty()) map.remove(pkg) else map[pkg] = nextSet
            val nextEnabled = if (nextSet.isEmpty()) cfg.trackerBlockEnabledPackages - pkg else cfg.trackerBlockEnabledPackages
            cfg.copy(
                trackerBlockedDomains = map,
                trackerBlockEnabledPackages = nextEnabled
            )
        },
        undoSummary = "$appLabel · 移除黑洞域名 $domain",
        undoPkg = pkg,
        message = "已移除拦截规则：$domain"
    )
}

fun MainViewModel.addTrackerAllowedDomain(pkg: String, domain: String) {
    val cleaned = normalizeTrackerDomainRule(domain)
    if (cleaned == null) {
        _uiState.update { it.copy(snackbarMessage = "请输入有效的白名单域名") }
        return
    }
    val appLabel = _uiState.value.appLabels[pkg] ?: pkg
    updateTrackerConfig(
        transform = { cfg ->
            val map = cfg.trackerAllowedDomains.toMutableMap()
            val nextSet = (map[pkg].orEmpty() + cleaned).toCollection(LinkedHashSet())
            map[pkg] = nextSet
            cfg.copy(trackerAllowedDomains = map)
        },
        undoSummary = "$appLabel · 放行白名单 $cleaned",
        undoPkg = pkg,
        message = "已加入放行白名单：$cleaned"
    )
}

fun MainViewModel.removeTrackerAllowedDomain(pkg: String, domain: String) {
    val appLabel = _uiState.value.appLabels[pkg] ?: pkg
    updateTrackerConfig(
        transform = { cfg ->
            val map = cfg.trackerAllowedDomains.toMutableMap()
            val nextSet = map[pkg].orEmpty() - domain
            if (nextSet.isEmpty()) map.remove(pkg) else map[pkg] = nextSet
            cfg.copy(trackerAllowedDomains = map)
        },
        undoSummary = "$appLabel · 移除白名单 $domain",
        undoPkg = pkg,
        message = "已移除放行白名单：$domain"
    )
}

fun MainViewModel.applyNoirRecommendation(pkg: String, rec: Recommendation, audit: AppAuditResult?) {
    when (rec.action) {
        ActionType.SPOOF_IDENTITY -> toggleAppSpoofAndroidId(pkg, true)
        ActionType.HIDE_APP_LIST -> setPermissionModeByOp(pkg, "GET_INSTALLED_APPS", PermMode.IGNORE)
        ActionType.BLOCK_CLIPBOARD -> setPermissionModeByOp(pkg, "READ_CLIPBOARD", PermMode.IGNORE)
        ActionType.APPOP_USAGE_STATS -> setPermissionModeByOp(pkg, "GET_USAGE_STATS", PermMode.IGNORE)
        ActionType.APPOP_PROJECT_MEDIA -> setPermissionModeByOp(pkg, "PROJECT_MEDIA", PermMode.DENY)
        ActionType.BLOCK_TRACKER_DOMAINS -> {
            val hosts = audit?.trackerHosts.orEmpty()
            if (hosts.isNotEmpty()) {
                blockTrackerDomains(pkg, hosts, enableNow = true)
            } else {
                _uiState.update { it.copy(snackbarMessage = "未检测到可自动拉黑的追踪域名") }
            }
        }
        ActionType.BLOCK_DNS -> {
            val hosts = audit?.trackerHosts.orEmpty()
            if (hosts.isNotEmpty()) {
                blockTrackerDomains(pkg, hosts, enableNow = true)
            } else {
                setAppNetworkRule(pkg, blockWifi = true, blockMobile = true)
            }
        }
        ActionType.REVIEW -> {
            _uiState.update { it.copy(snackbarMessage = "该项建议人工核对域名与权限后再决定") }
        }
    }
}

internal fun normalizeTrackerDomainRule(raw: String): String? {
    var s = raw.trim().lowercase()
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("wss://")
        .removePrefix("ws://")
    if (s.isEmpty() || !s.contains('.') || s.contains(' ')) return null
    if (s.length > 160) s = s.take(160)
    return s.trimEnd('/')
}

private fun MainViewModel.updateTrackerConfig(
    transform: (PermConfig) -> PermConfig,
    undoSummary: String,
    undoPkg: String? = null,
    message: String
) {
    viewModelScope.launch {
        val ctx = getApplication<Application>()
        val current = _uiState.value.config
        val (saved, undoList, dataBytes) = withContext(Dispatchers.IO) {
            val u = UndoHistoryStore.record(ctx, undoSummary, undoPkg, current)
            val s = PolicyStore.saveConfig(ctx, transform(current))
            Triple(s, u, ActivityStatsStore.getLocalDataSizeBytes(ctx))
        }
        if (_uiState.value.capabilities.backend == ActiveBackend.ROOT) {
            PolicyStore.syncToSystemServer(saved)
        }
        _uiState.update {
            it.copy(
                config = saved,
                undoEntries = undoList,
                localDataSizeBytes = dataBytes,
                snackbarMessage = message
            )
        }
    }
}

fun MainViewModel.cancelGlobalPrivacyScan() {
    globalScanJob?.cancel()
    globalScanJob = null
    if (_uiState.value.noirScanning) {
        _uiState.update {
            it.copy(
                noirScanning = false,
                noirProgress = null,
                snackbarMessage = "已取消全机隐私扫描"
            )
        }
    }
}

fun MainViewModel.startGlobalPrivacyScan(fullRescan: Boolean = false) {
    if (_uiState.value.noirScanning) return
    val prevSummary = _uiState.value.noirSummary
    val previous = if (fullRescan) emptyList() else prevSummary?.apps.orEmpty()
    _uiState.update { it.copy(noirScanning = true, noirProgress = null) }
    globalScanJob?.cancel()
    globalScanJob = viewModelScope.launch {
        try {
            val ctx = getApplication<Application>()
            val rawSummary = ApkScanner.scanDevice(
                context = ctx,
                previous = previous,
                onProgress = { prog ->
                    _uiState.update { it.copy(noirProgress = prog) }
                },
                onPartialSummary = { partial ->
                    _uiState.update {
                        it.copy(
                            noirSummary = partial.copy(
                                lastDiff = prevSummary?.lastDiff,
                                history = prevSummary?.history.orEmpty()
                            )
                        )
                    }
                }
            )
            val finalSummary = NoirScanStore.finalizeWithHistory(prevSummary, rawSummary)
            val dataBytes = withContext(Dispatchers.IO) {
                NoirScanStore.save(ctx, finalSummary)
                ActivityStatsStore.getLocalDataSizeBytes(ctx)
            }
            val reusedHint = if (finalSummary.reusedCount > 0) " · 复用 ${finalSummary.reusedCount} 款未变化应用" else ""
            _uiState.update {
                it.copy(
                    noirSummary = finalSummary,
                    noirScanning = false,
                    noirProgress = null,
                    localDataSizeBytes = dataBytes,
                    snackbarMessage = "全机扫描完成：${finalSummary.candidatePackages} 款候选 · ${finalSummary.highRiskCount} 款高风险 · ${finalSummary.uniqueTrackerDomains.size} 个追踪域名$reusedHint"
                )
            }
        } catch (_: CancellationException) {
            _uiState.update {
                it.copy(
                    noirScanning = false,
                    noirProgress = null,
                    snackbarMessage = "已取消全机隐私扫描"
                )
            }
        } catch (err: Throwable) {
            val msg = err.message?.takeIf { it.isNotBlank() && it.any { ch -> ch.code in 0x4E00..0x9FFF } }
                ?: "全机扫描失败，请确认已授予应用列表权限"
            _uiState.update {
                it.copy(
                    noirScanning = false,
                    noirProgress = null,
                    snackbarMessage = msg
                )
            }
        } finally {
            globalScanJob = null
        }
    }
}

fun MainViewModel.applyNoirBatchBlockTrackers(results: List<AppAuditResult>) {
    if (_uiState.value.busyMessage != null) return
    val whitelist = _uiState.value.config.whitelistPackages
    val targets = results.filter {
        it.trackerHosts.isNotEmpty() &&
            !PermCatalog.isFrameworkExcludedFromBulk(it.pkg) &&
            it.pkg !in whitelist
    }
    if (targets.isEmpty()) {
        _uiState.update { it.copy(snackbarMessage = "没有可批量拦截的追踪域名") }
        return
    }
    viewModelScope.launch {
        _uiState.update { it.copy(busyMessage = "正在为 ${targets.size} 款应用启用追踪域名黑洞...") }
        val ctx = getApplication<Application>()
        val current = _uiState.value.config
        val map = current.trackerBlockedDomains.toMutableMap()
        val enabled = current.trackerBlockEnabledPackages.toMutableSet()
        val touched = ArrayList<String>()
        targets.forEach { app ->
            val cleaned = app.trackerHosts.mapNotNull { normalizeTrackerDomainRule(it) }
            if (cleaned.isNotEmpty()) {
                map[app.pkg] = (map[app.pkg].orEmpty() + cleaned).toCollection(LinkedHashSet())
                enabled.add(app.pkg)
                touched.add(app.pkg)
            }
        }
        val (saved, undoList, dataBytes) = withContext(Dispatchers.IO) {
            val u = UndoHistoryStore.record(ctx, "NOIR 批量拦截 ${touched.size} 款应用追踪域名", null, current)
            val s = PolicyStore.saveConfig(
                ctx,
                current.copy(trackerBlockedDomains = map, trackerBlockEnabledPackages = enabled)
            )
            Triple(s, u, ActivityStatsStore.getLocalDataSizeBytes(ctx))
        }
        val caps = _uiState.value.capabilities
        if (caps.backend == ActiveBackend.ROOT) {
            PolicyStore.syncToSystemServer(saved)
        }
        // Rules only take effect inside apps that are in the LSPosed/Vector scope:
        // auto-add the missing ones (without force-stopping running apps).
        val scope = _uiState.value.xposedScope
        val missing = if (caps.canUseSystemHooks && scope.canInspect) {
            touched.filterNot { scope.contains(it) }
        } else {
            emptyList()
        }
        var addedToScope = 0
        var refreshedScope = scope
        if (missing.isNotEmpty() && scope.cliAvailable) {
            XposedScopeController.addPackagesToScope(missing, forceStop = false)
                .onSuccess { addedToScope = it }
            refreshedScope = XposedScopeController.readScope(ctx)
        }
        val msg = when {
            !caps.canUseSystemHooks ->
                "已保存 ${touched.size} 款应用的追踪域名规则（当前为 ${caps.backend.label}，需 Root + 框架模块生效）"
            !scope.canInspect -> "已为 ${touched.size} 款应用启用追踪域名黑洞（请确认已在 LSPosed 勾选目标应用并重启）"
            missing.isEmpty() -> "已为 ${touched.size} 款应用启用追踪域名黑洞（作用域已就绪，重启目标应用生效）"
            addedToScope > 0 -> "已为 ${touched.size} 款应用启用黑洞，并自动加入 $addedToScope 款应用的作用域（下次启动这些应用时生效）"
            else -> "已为 ${touched.size} 款应用保存规则；其中 ${missing.size} 款需在 LSPosed/Vector 勾选作用域后生效"
        }
        _uiState.update {
            it.copy(
                config = saved,
                undoEntries = undoList,
                localDataSizeBytes = dataBytes,
                xposedScope = refreshedScope,
                busyMessage = null,
                snackbarMessage = msg
            )
        }
    }
}

fun MainViewModel.applyNoirBatchDisableTrackers(pkgs: List<String>) {
    if (_uiState.value.busyMessage != null || pkgs.isEmpty()) return
    viewModelScope.launch {
        _uiState.update { it.copy(busyMessage = "正在批量关闭 ${pkgs.size} 款应用的追踪黑洞...") }
        val ctx = getApplication<Application>()
        val current = _uiState.value.config
        val targetSet = pkgs.toSet()
        val nextEnabled = current.trackerBlockEnabledPackages - targetSet
        val (saved, undoList, dataBytes) = withContext(Dispatchers.IO) {
            val u = UndoHistoryStore.record(ctx, "NOIR 批量关闭 ${pkgs.size} 款应用追踪黑洞", null, current)
            val s = PolicyStore.saveConfig(ctx, current.copy(trackerBlockEnabledPackages = nextEnabled))
            Triple(s, u, ActivityStatsStore.getLocalDataSizeBytes(ctx))
        }
        if (_uiState.value.capabilities.backend == ActiveBackend.ROOT) {
            PolicyStore.syncToSystemServer(saved)
        }
        _uiState.update {
            it.copy(
                config = saved,
                undoEntries = undoList,
                localDataSizeBytes = dataBytes,
                busyMessage = null,
                snackbarMessage = "已关闭 ${pkgs.size} 款应用的追踪域名黑洞（域名列表保留，可随时重开）"
            )
        }
    }
}
