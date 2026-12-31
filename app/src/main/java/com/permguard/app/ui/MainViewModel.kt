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
import com.permguard.app.noir.ApkScanner
import com.permguard.app.noir.AppAuditResult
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
import com.permguard.app.root.XposedScopeController
import com.permguard.app.root.XposedScopeStatus
import com.permguard.app.xposed.SystemPolicyEngine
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

data class MainUiState(
    val isLoading: Boolean = true,
    val rootAvailable: Boolean = false,
    val hookStatus: SystemHookStatus = SystemHookStatus(),
    val xposedScope: XposedScopeStatus = XposedScopeStatus(),
    val capabilities: CapabilitySnapshot = CapabilitySnapshot(ActiveBackend.NONE, false, false, false, false),
    val config: PermConfig = PermConfig(),
    val apps: List<InstalledAppInfo> = emptyList(),
    val appLabels: Map<String, String> = emptyMap(),
    val events: List<PermEvent> = emptyList(),
    val undoEntries: List<UndoEntry> = emptyList(),
    val localDataSizeBytes: Long = 0L,
    val stats7d: ActivityStatsStore.PeriodStats? = null,
    val stats30d: ActivityStatsStore.PeriodStats? = null,
    val globalAnalytics: GlobalAnalyticsSnapshot? = null,
    val globalStatsRange: StatsRange = StatsRange.TODAY_24H,
    val selectedAppPkg: String? = null,
    val selectedAppOps: List<AppPermState> = emptyList(),
    val selectedAppMeta: AppMetaInfo? = null,
    val selectedAppAnalytics: AppAnalyticsSnapshot? = null,
    val selectedAppStatsRange: StatsRange = StatsRange.TODAY_24H,
    val selectedAppAudit: AppAuditResult? = null,
    val isScanningAppAudit: Boolean = false,
    val noirSummary: ScanSummary? = null,
    val noirScanning: Boolean = false,
    val noirProgress: ScanProgress? = null,
    val showGlobalNoirSheet: Boolean = false,
    val isDetailLoading: Boolean = false,
    val showOnboardingSheet: Boolean = false,
    val isRequestingAuth: Boolean = false,
    val availableUpdate: ReleaseInfo? = null,
    val isCheckingUpdate: Boolean = false,
    val updateDownloadProgress: Float? = null,
    val busyMessage: String? = null,
    val snackbarMessage: String? = null
) {
    val allTemplates: List<PermTemplate>
        get() = PolicyStore.allTemplates(config)

    val managedPackages: Set<String>
        get() = buildSet {
            addAll(config.appRules.keys)
            addAll(config.fakeLocationPackages)
            addAll(config.spoofAndroidIdPackages)
            addAll(config.blockedWifiPackages)
            addAll(config.blockedMobilePackages)
            addAll(config.trackerBlockEnabledPackages)
        }

    val managedAppCount: Int
        get() = managedPackages.size

    val totalRuleCount: Int
        get() = config.appRules.values.sumOf { it.size } +
            config.fakeLocationPackages.size +
            config.spoofAndroidIdPackages.size +
            config.blockedWifiPackages.size +
            config.blockedMobilePackages.size

    val blockedEventCount: Int
        get() = events.count { it.isBlocked || it.isFaked }

    val thirdPartyApps: List<InstalledAppInfo>
        get() = apps.filter { !it.isSystem }

    val thirdPartyAppCount: Int
        get() = thirdPartyApps.size

    val protectedThirdPartyCount: Int
        get() {
            val managed = managedPackages
            return thirdPartyApps.count { it.pkg in managed }
        }

    val privacyScore: Int
        get() {
            var score = 0
            if (rootAvailable) score += 15
            if (hookStatus.active) score += 35
            if (config.autoApplyNewApps) score += 10
            if (config.strictBackgroundMode) score += 12

            val thirdParty = thirdPartyApps
            val coveragePts = if (thirdParty.isNotEmpty()) {
                val managed = managedPackages
                val covered = thirdParty.count { it.pkg in managed }
                ((covered.toDouble() / thirdParty.size.toDouble()) * 28.0).roundToInt()
            } else if (!isLoading) {
                28
            } else {
                0
            }
            score += coveragePts
            return score.coerceIn(0, 100)
        }

    val topBlockedOps: List<Pair<String, Int>>
        get() = events
            .asSequence()
            .filter { it.isBlocked || it.isFaked }
            .groupingBy { PermCatalog.normalizeOpName(it.op) }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key to it.value }

    val topBlockedApps: List<Pair<String, Int>>
        get() = events
            .asSequence()
            .filter { it.isBlocked || it.isFaked }
            .groupingBy { it.pkg }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key to it.value }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val onboardingPrefs by lazy {
        getApplication<Application>().getSharedPreferences("permguard_prefs", Context.MODE_PRIVATE)
    }

    private fun isOnboardingSeen(): Boolean = onboardingPrefs.getBoolean("onboarding_seen", false)

    private fun markOnboardingSeen() {
        onboardingPrefs.edit().putBoolean("onboarding_seen", true).apply()
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        viewModelScope.launch {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                markOnboardingSeen()
                _uiState.update {
                    it.copy(
                        showOnboardingSheet = false,
                        snackbarMessage = "已授权 Shizuku，功能已自动激活"
                    )
                }
            } else {
                _uiState.update { it.copy(snackbarMessage = "Shizuku 授权未通过") }
            }
            refreshAll()
        }
    }

    init {
        runCatching { Shizuku.addRequestPermissionResultListener(shizukuPermissionListener) }
        refreshAll()
        viewModelScope.launch {
            // Wait briefly for initial config load before silent auto-check
            kotlinx.coroutines.delay(1_500L)
            checkForUpdates(manual = false)
        }
    }

    override fun onCleared() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener) }
        super.onCleared()
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val ctx = getApplication<Application>()
            val config = withContext(Dispatchers.IO) { PolicyStore.loadConfig(ctx) }
            val prefMode = PrivilegeMode.fromWire(config.privilegeMode)
            PrivilegedShell.preferredMode = prefMode

            val rootOk = RootShell.isRootAvailable()
            val hookStatus = if (rootOk && prefMode != PrivilegeMode.SHIZUKU && prefMode != PrivilegeMode.BASIC) {
                SystemBridgeReader.readHookStatus()
            } else {
                SystemHookStatus()
            }
            val capabilities = PrivilegedShell.probeCapabilities(prefMode, hookStatus.active)
            val xposedScope = if (capabilities.backend == ActiveBackend.ROOT) {
                XposedScopeController.readScope()
            } else {
                XposedScopeStatus()
            }
            val events = if (capabilities.backend == ActiveBackend.ROOT) {
                SystemBridgeReader.readRecentEvents(400)
            } else {
                emptyList()
            }
            val currentGlobalRange = _uiState.value.globalStatsRange
            val currentSelPkg = _uiState.value.selectedAppPkg
            val currentAppRange = _uiState.value.selectedAppStatsRange
            val loadedAnalytics = withContext(Dispatchers.IO) {
                ActivityStatsStore.ingestEvents(ctx, events, config.statsRetentionDays)
                val undoList = UndoHistoryStore.load(ctx)
                val stats7 = ActivityStatsStore.getPeriodStats(ctx, 7)
                val stats30 = ActivityStatsStore.getPeriodStats(ctx, 30)
                val globalSnap = ActivityStatsStore.getGlobalAnalytics(ctx, currentGlobalRange, events)
                val appSnap = currentSelPkg?.let {
                    ActivityStatsStore.getAppAnalytics(ctx, it, currentAppRange, events)
                }
                val dataBytes = ActivityStatsStore.getLocalDataSizeBytes(ctx)
                LoadedAnalyticsBundle(undoList, stats7, stats30, globalSnap, appSnap, dataBytes)
            }
            val apps = loadInstalledApps(ctx)
            val labels = apps.associate { it.pkg to it.label }

            if (capabilities.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(config)
            }
            if (capabilities.canManageAppOps) {
                markOnboardingSeen()
            }
            val shouldShowOnboarding = !capabilities.canManageAppOps && !isOnboardingSeen()

            _uiState.update {
                it.copy(
                    isLoading = false,
                    rootAvailable = capabilities.backend == ActiveBackend.ROOT,
                    hookStatus = hookStatus,
                    xposedScope = xposedScope,
                    capabilities = capabilities,
                    config = config,
                    apps = apps,
                    appLabels = labels,
                    events = events,
                    undoEntries = loadedAnalytics.undoEntries,
                    localDataSizeBytes = loadedAnalytics.localDataSizeBytes,
                    stats7d = loadedAnalytics.stats7d,
                    stats30d = loadedAnalytics.stats30d,
                    globalAnalytics = loadedAnalytics.globalAnalytics,
                    showOnboardingSheet = shouldShowOnboarding,
                    selectedAppAnalytics = if (it.selectedAppPkg == currentSelPkg) {
                        loadedAnalytics.appAnalytics
                    } else {
                        it.selectedAppAnalytics
                    }
                )
            }
        }
    }

    fun openOnboarding() {
        _uiState.update { it.copy(showOnboardingSheet = true) }
    }

    fun dismissOnboarding() {
        markOnboardingSeen()
        _uiState.update { it.copy(showOnboardingSheet = false) }
    }

    fun requestRootAndRefresh() {
        if (_uiState.value.isRequestingAuth) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRequestingAuth = true) }
            val granted = PrivilegedShell.requestRootAccess()
            if (granted) {
                markOnboardingSeen()
                val ctx = getApplication<Application>()
                val current = _uiState.value.config
                val curMode = PrivilegeMode.fromWire(current.privilegeMode)
                if (curMode == PrivilegeMode.BASIC || curMode == PrivilegeMode.SHIZUKU) {
                    PrivilegedShell.preferredMode = PrivilegeMode.AUTO
                    withContext(Dispatchers.IO) {
                        PolicyStore.saveConfig(ctx, current.copy(privilegeMode = PrivilegeMode.AUTO.wire))
                    }
                }
                _uiState.update {
                    it.copy(
                        isRequestingAuth = false,
                        showOnboardingSheet = false,
                        snackbarMessage = "已获取 Root 权限，功能已自动激活"
                    )
                }
                refreshAll()
            } else {
                _uiState.update {
                    it.copy(
                        isRequestingAuth = false,
                        snackbarMessage = "未获得 Root 授权，请在 KernelSU / Magisk 中允许 PermGuard，或改用 Shizuku"
                    )
                }
            }
        }
    }

    fun refreshCapabilitiesOnResume() {
        val currentState = _uiState.value
        if (currentState.isLoading || currentState.isRequestingAuth) return
        viewModelScope.launch {
            val prev = _uiState.value.capabilities
            val prefMode = PrivilegeMode.fromWire(_uiState.value.config.privilegeMode)
            val rootOk = if (prefMode != PrivilegeMode.SHIZUKU && prefMode != PrivilegeMode.BASIC) {
                PrivilegedShell.isRootAvailable()
            } else {
                false
            }
            val hookStatus = if (rootOk) SystemBridgeReader.readHookStatus() else SystemHookStatus()
            val next = PrivilegedShell.probeCapabilities(prefMode, hookStatus.active)

            val upgradedToRoot = prev.backend != ActiveBackend.ROOT && next.backend == ActiveBackend.ROOT
            val upgradedToShizuku = prev.backend == ActiveBackend.NONE && next.backend == ActiveBackend.SHIZUKU
            val shizukuJustAuthed = !prev.shizukuAuthorized && next.shizukuAuthorized
            val hookJustActivated = !prev.hookActive && next.hookActive

            val needsFullRefresh = upgradedToRoot || upgradedToShizuku || shizukuJustAuthed || hookJustActivated
            if (needsFullRefresh) {
                markOnboardingSeen()
                val msg = when {
                    upgradedToRoot -> "已检测到 Root 权限，正在刷新完整功能"
                    hookJustActivated -> "系统框架模块已激活，正在刷新完整功能"
                    else -> "已连接 Shizuku，免 Root 增强模式已开启"
                }
                _uiState.update {
                    it.copy(
                        showOnboardingSheet = false,
                        snackbarMessage = msg
                    )
                }
                refreshAll()
            } else {
                if (prev.shizukuRunning != next.shizukuRunning || prev.backend != next.backend) {
                    _uiState.update {
                        it.copy(
                            capabilities = next,
                            rootAvailable = next.backend == ActiveBackend.ROOT,
                            hookStatus = hookStatus
                        )
                    }
                }
                if (next.backend == ActiveBackend.ROOT) {
                    val refreshedScope = XposedScopeController.readScope()
                    if (refreshedScope != _uiState.value.xposedScope) {
                        _uiState.update { it.copy(xposedScope = refreshedScope) }
                    }
                }
                val freshApps = loadInstalledApps(getApplication())
                val prevSig = _uiState.value.apps.map { Triple(it.pkg, it.isDisabled, it.versionName) }
                val nextSig = freshApps.map { Triple(it.pkg, it.isDisabled, it.versionName) }
                if (prevSig != nextSig) {
                    val freshLabels = freshApps.associate { it.pkg to it.label }
                    _uiState.update {
                        it.copy(
                            apps = freshApps,
                            appLabels = freshLabels
                        )
                    }
                }
            }

            // Silently refresh currently open app's live runtime/AppOps state on return from System Settings
            val openPkg = _uiState.value.selectedAppPkg
            if (openPkg != null) {
                val refreshedOps = buildAppPermStates(openPkg, _uiState.value.config)
                _uiState.update {
                    if (it.selectedAppPkg == openPkg) {
                        it.copy(selectedAppOps = refreshedOps)
                    } else {
                        it
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun loadInstalledApps(ctx: Application): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val list = try {
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        } catch (_: Throwable) {
            try {
                pm.getInstalledPackages(0)
            } catch (_: Throwable) {
                emptyList()
            }
        }
        list.mapNotNull { pi ->
            val ai = pi.applicationInfo ?: return@mapNotNull null
            if (pi.packageName == ctx.packageName) return@mapNotNull null
            val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pi.packageName)
            val declaredPerms = pi.requestedPermissions?.toSet().orEmpty()
            InstalledAppInfo(
                pkg = pi.packageName,
                label = label,
                uid = ai.uid,
                isSystem = isSys,
                versionName = pi.versionName ?: "",
                firstInstallTime = pi.firstInstallTime,
                declaredPermissions = declaredPerms,
                isDisabled = !ai.enabled
            )
        }.sortedWith(compareBy<InstalledAppInfo> { it.isSystem }.thenBy { it.label.lowercase() })
    }

    @Suppress("DEPRECATION")
    private suspend fun loadAppMetaInfo(ctx: Context, pkg: String): AppMetaInfo? = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val flags = PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
        val pi = runCatching { pm.getPackageInfo(pkg, flags) }.getOrNull()
            ?: runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
            ?: return@withContext null
        val ai = pi.applicationInfo ?: return@withContext null
        val apkSize = runCatching { File(ai.sourceDir).length() }.getOrDefault(0L)
        val certBytes: ByteArray? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val si = pi.signingInfo
                val sigs = si?.apkContentsSigners?.takeIf { it.isNotEmpty() }
                    ?: si?.signingCertificateHistory
                sigs?.firstOrNull()?.toByteArray()
            } else {
                pi.signatures?.firstOrNull()?.toByteArray()
            }
        }.getOrNull()
        val sha256 = if (certBytes != null) {
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(certBytes)
                    .joinToString(":") { "%02X".format(it) }
            }.getOrDefault("")
        } else {
            ""
        }
        AppMetaInfo(
            targetSdk = ai.targetSdkVersion,
            minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ai.minSdkVersion else 0,
            apkSizeBytes = apkSize,
            lastUpdateTime = pi.lastUpdateTime,
            signingSha256 = sha256,
            isDebuggable = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            activityCount = pi.activities?.size ?: 0,
            serviceCount = pi.services?.size ?: 0,
            receiverCount = pi.receivers?.size ?: 0,
            providerCount = pi.providers?.size ?: 0
        )
    }

    fun openAppDetail(pkg: String) {
        _uiState.update {
            it.copy(
                selectedAppPkg = pkg,
                selectedAppMeta = null,
                selectedAppAnalytics = null,
                selectedAppAudit = it.noirSummary?.apps?.firstOrNull { app -> app.pkg == pkg },
                isScanningAppAudit = false,
                isDetailLoading = true
            )
        }
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val states = buildAppPermStates(pkg, _uiState.value.config)
            val meta = loadAppMetaInfo(ctx, pkg)
            val appRange = _uiState.value.selectedAppStatsRange
            val events = _uiState.value.events
            val analytics = withContext(Dispatchers.IO) {
                ActivityStatsStore.getAppAnalytics(ctx, pkg, appRange, events)
            }
            _uiState.update {
                if (it.selectedAppPkg == pkg) {
                    it.copy(
                        selectedAppOps = states,
                        selectedAppMeta = meta,
                        selectedAppAnalytics = analytics,
                        isDetailLoading = false
                    )
                } else {
                    it
                }
            }
        }
    }

    fun closeAppDetail() {
        _uiState.update {
            it.copy(
                selectedAppPkg = null,
                selectedAppOps = emptyList(),
                selectedAppMeta = null,
                selectedAppAnalytics = null,
                selectedAppAudit = null,
                isScanningAppAudit = false
            )
        }
    }

    fun setGlobalStatsRange(range: StatsRange) {
        _uiState.update { it.copy(globalStatsRange = range) }
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val events = _uiState.value.events
            val snapshot = withContext(Dispatchers.IO) {
                ActivityStatsStore.getGlobalAnalytics(ctx, range, events)
            }
            _uiState.update { it.copy(globalStatsRange = range, globalAnalytics = snapshot) }
        }
    }

    fun setAppStatsRange(range: StatsRange) {
        _uiState.update { it.copy(selectedAppStatsRange = range) }
        val pkg = _uiState.value.selectedAppPkg ?: return
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val events = _uiState.value.events
            val snapshot = withContext(Dispatchers.IO) {
                ActivityStatsStore.getAppAnalytics(ctx, pkg, range, events)
            }
            _uiState.update {
                if (it.selectedAppPkg == pkg) {
                    it.copy(selectedAppStatsRange = range, selectedAppAnalytics = snapshot)
                } else {
                    it
                }
            }
        }
    }

    private fun isRuntimeGranted(ctx: Context, pkg: String, perm: String?): Boolean {
        if (perm.isNullOrBlank()) return false
        return runCatching {
            ctx.packageManager.checkPermission(perm, pkg) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    private fun grantedPermissionsFor(ctx: Context, pkg: String): Set<String> {
        val result = HashSet<String>()
        PermCatalog.ALL_SPECS.forEach { spec ->
            val perm = spec.androidPermission
            if (spec.isRuntimePermission && perm != null && isRuntimeGranted(ctx, pkg, perm)) {
                result.add(perm)
            }
        }
        return result
    }

    private suspend fun buildAppPermStates(pkg: String, config: PermConfig): List<AppPermState> {
        val ctx = getApplication<Application>()
        val sysOps = if (_uiState.value.capabilities.canManageAppOps) {
            AppOpsController.queryAppOps(pkg)
        } else {
            emptyMap()
        }
        val configuredMap = config.appRules[pkg].orEmpty()
        val declaredPerms = _uiState.value.apps.firstOrNull { it.pkg == pkg }?.declaredPermissions.orEmpty()

        return PermCatalog.ALL_SPECS.map { spec ->
            val configured = configuredMap[spec.op] ?: PermMode.DEFAULT
            val sysEntry = sysOps[spec.op]
            val granted = if (spec.isRuntimePermission) {
                isRuntimeGranted(ctx, pkg, spec.androidPermission)
            } else {
                null
            }
            AppPermState(
                spec = spec,
                configuredMode = configured,
                systemMode = sysEntry?.first ?: PermMode.DEFAULT,
                rawSystemMode = sysEntry?.second ?: if (spec.isVirtualHookOnly) "hook" else "default",
                isDeclaredByApp = spec.isDeclaredIn(declaredPerms),
                runtimeGranted = granted
            )
        }
    }

    fun setPermissionModeByOp(pkg: String, op: String, mode: PermMode) {
        val norm = PermCatalog.normalizeOpName(op)
        val spec = PermCatalog.BY_OP[norm] ?: return
        setPermissionMode(pkg, spec, mode)
    }

    fun setPermissionMode(pkg: String, spec: PermSpec, mode: PermMode) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val pkgMap = current.appRules[pkg]?.toMutableMap() ?: LinkedHashMap()
            if (mode == PermMode.DEFAULT) {
                pkgMap.remove(spec.op)
            } else {
                pkgMap[spec.op] = mode
            }
            val newApps = current.appRules.toMutableMap()
            if (pkgMap.isEmpty()) newApps.remove(pkg) else newApps[pkg] = pkgMap

            val appLabel = _uiState.value.appLabels[pkg] ?: pkg
            val (saved, undoList) = withContext(Dispatchers.IO) {
                val u = UndoHistoryStore.record(ctx, "$appLabel · ${spec.label} → ${mode.label}", pkg, current)
                val s = PolicyStore.saveConfig(ctx, current.copy(appRules = newApps))
                s to u
            }

            val caps = _uiState.value.capabilities
            if (caps.canManageAppOps) {
                val granted = spec.isRuntimePermission && isRuntimeGranted(ctx, pkg, spec.androidPermission)
                AppOpsController.applyMode(
                    pkg = pkg,
                    spec = spec,
                    mode = mode,
                    isRuntimeGranted = granted,
                    motionPrecisionOnly = saved.motionSensorPrecisionOnly
                )
            }
            if (caps.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }

            val stillGrantedAfterDeny = mode == PermMode.DENY &&
                spec.isRuntimePermission &&
                isRuntimeGranted(ctx, pkg, spec.androidPermission)

            val refreshed = if (_uiState.value.selectedAppPkg == pkg) {
                buildAppPermStates(pkg, saved)
            } else {
                _uiState.value.selectedAppOps
            }

            val snackbarMsg = if (stillGrantedAfterDeny) {
                "已设为拒绝（本应用框架层拦截），但系统设置仍为允许；请检查小米权限/安全设置或手动关闭"
            } else {
                "${spec.label} → ${mode.label}"
            }

            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    selectedAppOps = refreshed,
                    snackbarMessage = snackbarMsg
                )
            }
        }
    }

    fun setBulkPermissionMode(pkg: String, specs: List<PermSpec>, mode: PermMode) {
        if (specs.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(busyMessage = "正在将 ${specs.size} 项权限设为「${mode.label}」...")
            }
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val pkgMap = current.appRules[pkg]?.toMutableMap() ?: LinkedHashMap()
            specs.forEach { spec ->
                if (mode == PermMode.DEFAULT) {
                    pkgMap.remove(spec.op)
                } else {
                    pkgMap[spec.op] = mode
                }
            }
            val newApps = current.appRules.toMutableMap()
            if (pkgMap.isEmpty()) newApps.remove(pkg) else newApps[pkg] = pkgMap

            val appLabel = _uiState.value.appLabels[pkg] ?: pkg
            val (saved, undoList) = withContext(Dispatchers.IO) {
                val u = UndoHistoryStore.record(ctx, "$appLabel · 批量 ${specs.size} 项 → ${mode.label}", pkg, current)
                val s = PolicyStore.saveConfig(ctx, current.copy(appRules = newApps))
                s to u
            }

            val caps = _uiState.value.capabilities
            if (caps.canManageAppOps) {
                val rulesMap = specs.associate { it.op to mode }
                val grantedPerms = grantedPermissionsFor(ctx, pkg)
                AppOpsController.applyRulesBatch(
                    pkg = pkg,
                    rules = rulesMap,
                    grantedPermissions = grantedPerms,
                    motionPrecisionOnly = saved.motionSensorPrecisionOnly
                )
            }
            if (caps.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }

            val refreshed = if (_uiState.value.selectedAppPkg == pkg) {
                buildAppPermStates(pkg, saved)
            } else {
                _uiState.value.selectedAppOps
            }

            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    selectedAppOps = refreshed,
                    busyMessage = null,
                    snackbarMessage = "已将 ${specs.size} 项权限设为「${mode.label}」"
                )
            }
        }
    }

    fun applyOpModeToApps(spec: PermSpec, mode: PermMode, pkgs: List<String>) {
        if (pkgs.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(busyMessage = "正在为 ${pkgs.size} 个应用设置「${spec.label}」→ ${mode.label}...")
            }
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val updatedApps = current.appRules.toMutableMap()

            pkgs.forEach { pkg ->
                val pkgMap = updatedApps[pkg]?.toMutableMap() ?: LinkedHashMap()
                if (mode == PermMode.DEFAULT) {
                    pkgMap.remove(spec.op)
                } else {
                    pkgMap[spec.op] = mode
                }
                if (pkgMap.isEmpty()) updatedApps.remove(pkg) else updatedApps[pkg] = pkgMap
            }

            val (saved, undoList) = withContext(Dispatchers.IO) {
                val u = UndoHistoryStore.record(ctx, "批量 ${pkgs.size} 款 · ${spec.label} → ${mode.label}", null, current)
                val s = PolicyStore.saveConfig(ctx, current.copy(appRules = updatedApps))
                s to u
            }

            val caps = _uiState.value.capabilities
            if (caps.canManageAppOps) {
                val grantedPackages = if (spec.isRuntimePermission && spec.androidPermission != null) {
                    pkgs.filter { isRuntimeGranted(ctx, it, spec.androidPermission) }.toSet()
                } else {
                    emptySet()
                }
                AppOpsController.applyModeToMultiplePackages(
                    pkgs = pkgs,
                    spec = spec,
                    mode = mode,
                    grantedPackages = grantedPackages,
                    motionPrecisionOnly = saved.motionSensorPrecisionOnly
                )
            }
            if (caps.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }

            val selPkg = _uiState.value.selectedAppPkg
            val refreshed = if (selPkg != null && selPkg in pkgs) {
                buildAppPermStates(selPkg, saved)
            } else {
                _uiState.value.selectedAppOps
            }

            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    selectedAppOps = refreshed,
                    busyMessage = null,
                    snackbarMessage = "已为 ${pkgs.size} 个应用设置「${spec.label}」→ ${mode.label}"
                )
            }
        }
    }

    fun applyTemplateToApps(template: PermTemplate, packages: List<String>) {
        if (packages.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(busyMessage = "正在为 ${packages.size} 个应用套用「${template.name}」...") }
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val updatedApps = current.appRules.toMutableMap()

            packages.forEach { pkg ->
                val merged = updatedApps[pkg]?.toMutableMap() ?: LinkedHashMap()
                template.rules.forEach { (op, mode) ->
                    if (mode == PermMode.DEFAULT) merged.remove(op) else merged[op] = mode
                }
                if (merged.isEmpty()) updatedApps.remove(pkg) else updatedApps[pkg] = merged
            }

            val (saved, undoList) = withContext(Dispatchers.IO) {
                val summary = if (packages.size == 1) {
                    val name = _uiState.value.appLabels[packages.first()] ?: packages.first()
                    "$name · 套用「${template.name}」"
                } else {
                    "套用「${template.name}」到 ${packages.size} 款应用"
                }
                val u = UndoHistoryStore.record(ctx, summary, packages.singleOrNull(), current)
                val s = PolicyStore.saveConfig(ctx, current.copy(appRules = updatedApps))
                s to u
            }

            val caps = _uiState.value.capabilities
            if (caps.canManageAppOps) {
                packages.forEach { pkg ->
                    val grantedPerms = grantedPermissionsFor(ctx, pkg)
                    AppOpsController.applyRulesBatch(
                        pkg = pkg,
                        rules = template.rules,
                        grantedPermissions = grantedPerms,
                        motionPrecisionOnly = saved.motionSensorPrecisionOnly
                    )
                }
            }
            if (caps.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }

            val selPkg = _uiState.value.selectedAppPkg
            val refreshed = if (selPkg != null && selPkg in packages) {
                buildAppPermStates(selPkg, saved)
            } else {
                _uiState.value.selectedAppOps
            }

            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    selectedAppOps = refreshed,
                    busyMessage = null,
                    snackbarMessage = "已为 ${packages.size} 个应用套用「${template.name}」"
                )
            }
        }
    }

    fun quickApplyBalancedToAllThirdParty() {
        val state = _uiState.value
        val template = PolicyStore.findTemplate(state.config, "tpl_privacy_balanced")
            ?: PermCatalog.BUILT_IN_TEMPLATES.first()
        val managed = state.managedPackages
        val whitelist = state.config.whitelistPackages
        val eligible = state.thirdPartyApps.filterNot {
            PermCatalog.isFrameworkExcludedFromBulk(it.pkg) || it.pkg in whitelist
        }
        val unprotected = eligible.filter { it.pkg !in managed }.map { it.pkg }
        val targets = unprotected.ifEmpty { eligible.map { it.pkg } }
        if (targets.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "未发现可加固的第三方应用") }
            return
        }
        applyTemplateToApps(template, targets)
    }

    fun grantFakeIgnore(pkg: String, spec: PermSpec) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val pkgMap = current.appRules[pkg]?.toMutableMap() ?: LinkedHashMap()
            pkgMap[spec.op] = PermMode.IGNORE
            val newApps = current.appRules.toMutableMap()
            newApps[pkg] = pkgMap

            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, current.copy(appRules = newApps))
            }

            if (_uiState.value.capabilities.canManageAppOps) {
                AppOpsController.grantFakeIgnore(pkg, spec)
            }
            if (_uiState.value.capabilities.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }

            val refreshed = if (_uiState.value.selectedAppPkg == pkg) {
                buildAppPermStates(pkg, saved)
            } else {
                _uiState.value.selectedAppOps
            }

            _uiState.update {
                it.copy(
                    config = saved,
                    selectedAppOps = refreshed,
                    snackbarMessage = "已为「${spec.label}」开启假授权(免弹窗并返回空)"
                )
            }
        }
    }

    fun revokeRuntimePermission(pkg: String, spec: PermSpec) {
        viewModelScope.launch {
            if (!_uiState.value.capabilities.canManageAppOps) {
                _uiState.update { it.copy(snackbarMessage = "当前模式无权撤销系统授权，请切换 Root 或 Shizuku 模式") }
                return@launch
            }
            val ctx = getApplication<Application>()
            AppOpsController.revokeRuntimePermission(pkg, spec)
            val stillGranted = spec.isRuntimePermission && isRuntimeGranted(ctx, pkg, spec.androidPermission)
            val refreshed = if (_uiState.value.selectedAppPkg == pkg) {
                buildAppPermStates(pkg, _uiState.value.config)
            } else {
                _uiState.value.selectedAppOps
            }
            _uiState.update {
                it.copy(
                    selectedAppOps = refreshed,
                    snackbarMessage = if (stillGranted) {
                        "系统未能撤回「${spec.label}」（可能受系统安全策略限制），请到系统设置手动关闭"
                    } else {
                        "已撤销「${spec.label}」系统授权"
                    }
                )
            }
        }
    }

    fun resetApp(pkg: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyMessage = "正在恢复默认权限...") }
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val updatedApps = current.appRules.toMutableMap()
            updatedApps.remove(pkg)

            val appLabel = _uiState.value.appLabels[pkg] ?: pkg
            val (saved, undoList) = withContext(Dispatchers.IO) {
                val u = UndoHistoryStore.record(ctx, "恢复「$appLabel」全部默认", pkg, current)
                val s = PolicyStore.saveConfig(
                    ctx,
                    current.copy(
                        appRules = updatedApps,
                        fakeLocationPackages = current.fakeLocationPackages - pkg,
                        spoofAndroidIdPackages = current.spoofAndroidIdPackages - pkg,
                        customAndroidIds = current.customAndroidIds - pkg,
                        blockedWifiPackages = current.blockedWifiPackages - pkg,
                        blockedMobilePackages = current.blockedMobilePackages - pkg
                    )
                )
                s to u
            }

            val caps = _uiState.value.capabilities
            if (caps.canManageAppOps) {
                AppOpsController.resetAppOps(pkg)
            }
            if (caps.canUseFirewall) {
                syncFirewallForConfig(saved)
            }
            if (caps.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }

            val refreshed = if (_uiState.value.selectedAppPkg == pkg) {
                buildAppPermStates(pkg, saved)
            } else {
                _uiState.value.selectedAppOps
            }

            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    selectedAppOps = refreshed,
                    busyMessage = null,
                    snackbarMessage = "已恢复默认权限与伪装状态"
                )
            }
        }
    }

    fun setStrictBackgroundMode(enabled: Boolean) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, _uiState.value.config.copy(strictBackgroundMode = enabled))
            }
            if (_uiState.value.rootAvailable) {
                PolicyStore.syncToSystemServer(saved)
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    snackbarMessage = if (enabled) {
                        "已开启后台静默收紧模式（切后台拦截高敏权限）"
                    } else {
                        "已关闭后台静默收紧模式"
                    }
                )
            }
        }
    }

    fun setMotionSensorPrecisionOnly(enabled: Boolean) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, _uiState.value.config.copy(motionSensorPrecisionOnly = enabled))
            }
            val caps = _uiState.value.capabilities
            if (caps.canMuteMotionSensors) {
                AppOpsController.syncAllMotionSensorStates(saved)
            }
            if (caps.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    snackbarMessage = if (enabled) {
                        "已开启精细运动传感器模式（保留光线/距离传感器，需在 Vector/LSPosed 勾选目标应用）"
                    } else {
                        "已切换为系统双引擎防摇一摇（免勾选应用即刻静音）"
                    }
                )
            }
        }
    }

    fun setFakeLocationConfig(enabled: Boolean, lat: Double, lng: Double, placeName: String = "") {
        viewModelScope.launch {
            val clampedLat = lat.coerceIn(-90.0, 90.0)
            val clampedLng = lng.coerceIn(-180.0, 180.0)
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val immediateName = placeName.trim().ifBlank {
                PlaceNameResolver.getCached(ctx, clampedLat, clampedLng)?.shortName.orEmpty()
            }
            val displayLabel = immediateName.ifBlank { formatLocationShort(clampedLat, clampedLng) }
            val (saved, undoList) = withContext(Dispatchers.IO) {
                val summary = if (enabled) "启用虚拟定位 · $displayLabel" else "关闭全局虚拟定位"
                val u = UndoHistoryStore.record(ctx, summary, null, current)
                val s = PolicyStore.saveConfig(
                    ctx,
                    current.copy(
                        fakeLocationEnabled = enabled,
                        fakeLatitude = clampedLat,
                        fakeLongitude = clampedLng,
                        fakeLocationName = immediateName
                    )
                )
                s to u
            }
            if (_uiState.value.capabilities.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    snackbarMessage = if (enabled) {
                        "虚拟定位已启用 · $displayLabel"
                    } else {
                        "已关闭全局虚拟定位"
                    }
                )
            }

            if (immediateName.isBlank()) {
                val resolved = runCatching {
                    PlaceNameResolver.resolve(ctx, clampedLat, clampedLng)
                }.getOrNull()?.shortName.orEmpty()
                if (resolved.isNotBlank()) {
                    val latest = _uiState.value.config
                    if (latest.fakeLatitude == clampedLat && latest.fakeLongitude == clampedLng &&
                        latest.fakeLocationName != resolved
                    ) {
                        val updated = withContext(Dispatchers.IO) {
                            PolicyStore.saveConfig(ctx, latest.copy(fakeLocationName = resolved))
                        }
                        _uiState.update { it.copy(config = updated) }
                    }
                }
            }
        }
    }

    fun toggleAppFakeLocation(pkg: String, enabled: Boolean) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val updated = if (enabled) {
                current.fakeLocationPackages + pkg
            } else {
                current.fakeLocationPackages - pkg
            }
            val appLabel = _uiState.value.appLabels[pkg] ?: pkg
            val (saved, undoList) = withContext(Dispatchers.IO) {
                val u = UndoHistoryStore.record(ctx, "$appLabel · ${if (enabled) "开启" else "关闭"}虚拟定位", pkg, current)
                val s = PolicyStore.saveConfig(ctx, current.copy(fakeLocationPackages = updated))
                s to u
            }
            if (_uiState.value.capabilities.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    snackbarMessage = if (enabled) "已为该应用开启虚拟定位" else "已关闭该应用的虚拟定位"
                )
            }
        }
    }

    fun toggleAppSpoofAndroidId(pkg: String, enabled: Boolean) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val updated = if (enabled) {
                current.spoofAndroidIdPackages + pkg
            } else {
                current.spoofAndroidIdPackages - pkg
            }
            val appLabel = _uiState.value.appLabels[pkg] ?: pkg
            val (saved, undoList) = withContext(Dispatchers.IO) {
                val u = UndoHistoryStore.record(ctx, "$appLabel · ${if (enabled) "开启" else "关闭"}伪装设备 ID", pkg, current)
                val s = PolicyStore.saveConfig(ctx, current.copy(spoofAndroidIdPackages = updated))
                s to u
            }
            if (_uiState.value.capabilities.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    snackbarMessage = if (enabled) "已开启独立伪装 Android ID" else "已关闭伪装 Android ID"
                )
            }
        }
    }

    fun setCustomAndroidId(pkg: String, customId: String?) {
        viewModelScope.launch {
            val clean = customId?.trim()?.lowercase().orEmpty()
            if (clean.isNotEmpty() && !SystemPolicyEngine.isValidAndroidId(clean)) {
                _uiState.update {
                    it.copy(snackbarMessage = "请输入有效的 16 位十六进制设备 ID")
                }
                return@launch
            }
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val label = _uiState.value.appLabels[pkg] ?: pkg
            val nextCustomMap = if (clean.isEmpty()) {
                current.customAndroidIds - pkg
            } else {
                current.customAndroidIds + (pkg to clean)
            }
            val nextSpoofSet = if (clean.isEmpty()) {
                current.spoofAndroidIdPackages
            } else {
                current.spoofAndroidIdPackages + pkg
            }
            val (saved, undoList) = withContext(Dispatchers.IO) {
                val summary = if (clean.isEmpty()) {
                    "$label · 恢复默认伪装设备 ID"
                } else {
                    "$label · 自定义伪装设备 ID"
                }
                val u = UndoHistoryStore.record(ctx, summary, pkg, current)
                val s = PolicyStore.saveConfig(
                    ctx,
                    current.copy(
                        spoofAndroidIdPackages = nextSpoofSet,
                        customAndroidIds = nextCustomMap
                    )
                )
                s to u
            }
            if (_uiState.value.capabilities.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    snackbarMessage = if (clean.isEmpty()) {
                        "已恢复「$label」默认伪装 ID"
                    } else {
                        "已更新「$label」的伪装设备 ID"
                    }
                )
            }
        }
    }

    private fun buildPkgToUidMap(): Map<String, Int> {
        return _uiState.value.apps.associate { it.pkg to it.uid }
    }

    private suspend fun syncFirewallForConfig(config: PermConfig) {
        val rulesByUid = FirewallController.buildRulesByUid(
            blockedWifiPackages = config.blockedWifiPackages,
            blockedMobilePackages = config.blockedMobilePackages,
            pkgToUid = buildPkgToUidMap()
        )
        FirewallController.syncAllNetworkRules(rulesByUid)
    }

    fun setAppNetworkRule(pkg: String, blockWifi: Boolean, blockMobile: Boolean) {
        viewModelScope.launch {
            val app = _uiState.value.apps.firstOrNull { it.pkg == pkg }
            val uid = app?.uid ?: -1
            val label = app?.label ?: pkg
            if ((blockWifi || blockMobile) && (uid < 10000 || pkg == "com.permguard.app")) {
                _uiState.update {
                    it.copy(snackbarMessage = "系统核心组件或本应用不支持禁止联网")
                }
                return@launch
            }

            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val nextWifi = if (blockWifi) {
                current.blockedWifiPackages + pkg
            } else {
                current.blockedWifiPackages - pkg
            }
            val nextMobile = if (blockMobile) {
                current.blockedMobilePackages + pkg
            } else {
                current.blockedMobilePackages - pkg
            }

            val (saved, undoList) = withContext(Dispatchers.IO) {
                val summary = when {
                    blockWifi && blockMobile -> "$label · 禁止全部联网"
                    blockWifi -> "$label · 禁止使用 Wi-Fi"
                    blockMobile -> "$label · 禁止使用移动网络"
                    else -> "$label · 恢复联网"
                }
                val u = UndoHistoryStore.record(ctx, summary, pkg, current)
                val s = PolicyStore.saveConfig(
                    ctx,
                    current.copy(
                        blockedWifiPackages = nextWifi,
                        blockedMobilePackages = nextMobile
                    )
                )
                s to u
            }

            val caps = _uiState.value.capabilities
            if (caps.canUseFirewall) {
                syncFirewallForConfig(saved)
                PolicyStore.syncToSystemServer(saved)
            }

            val msg = when {
                !caps.canUseFirewall -> "已记录规则，但防火墙需要 Root 权限才能生效"
                blockWifi && blockMobile -> "已禁止「$label」使用 Wi-Fi 与移动网络"
                blockWifi -> "已禁止「$label」使用 Wi-Fi"
                blockMobile -> "已禁止「$label」使用移动网络"
                else -> "已恢复「$label」联网权限"
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    snackbarMessage = msg
                )
            }
        }
    }

    fun setPrivilegeMode(mode: PrivilegeMode) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            PrivilegedShell.preferredMode = mode
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, _uiState.value.config.copy(privilegeMode = mode.wire))
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    snackbarMessage = "运行模式已切换为「${mode.label}」"
                )
            }
            refreshAll()
        }
    }

    fun requestShizukuAuth() {
        if (!PrivilegedShell.isShizukuRunning()) {
            _uiState.update {
                it.copy(snackbarMessage = "未检测到 Shizuku 服务运行，请先启动 Shizuku")
            }
            return
        }
        if (PrivilegedShell.isShizukuAuthorized()) {
            _uiState.update { it.copy(snackbarMessage = "Shizuku 已授权") }
            refreshAll()
            return
        }
        PrivilegedShell.requestShizukuPermission(1001)
    }

    fun undoChange(entry: UndoEntry) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val prevConfig = withContext(Dispatchers.IO) { UndoHistoryStore.decodeRules(entry) }
            if (prevConfig == null) {
                val updatedUndo = withContext(Dispatchers.IO) { UndoHistoryStore.remove(ctx, entry.id) }
                _uiState.update {
                    it.copy(undoEntries = updatedUndo, snackbarMessage = "该变更记录无法解析，已移除")
                }
                return@launch
            }

            _uiState.update { it.copy(busyMessage = "正在撤销：${entry.summary}...") }
            val current = _uiState.value.config
            val saved = withContext(Dispatchers.IO) { PolicyStore.saveConfig(ctx, prevConfig) }
            val remainingUndo = withContext(Dispatchers.IO) { UndoHistoryStore.remove(ctx, entry.id) }

            val caps = _uiState.value.capabilities
            if (caps.canManageAppOps) {
                val affectedPkgs = (current.appRules.keys + prevConfig.appRules.keys)
                    .filter { current.appRules[it] != prevConfig.appRules[it] }
                affectedPkgs.forEach { pkg ->
                    val oldMap = current.appRules[pkg].orEmpty()
                    val targetMap = prevConfig.appRules[pkg].orEmpty()
                    val opsToApply = LinkedHashMap<String, PermMode>()
                    (oldMap.keys + targetMap.keys).forEach { op ->
                        val desired = targetMap[op] ?: PermMode.DEFAULT
                        if (oldMap[op] != desired) {
                            opsToApply[op] = desired
                        }
                    }
                    if (opsToApply.isNotEmpty()) {
                        AppOpsController.applyRulesBatch(
                            pkg = pkg,
                            rules = opsToApply,
                            grantedPermissions = grantedPermissionsFor(ctx, pkg),
                            motionPrecisionOnly = saved.motionSensorPrecisionOnly
                        )
                    }
                }
            }
            if (caps.canUseFirewall) {
                syncFirewallForConfig(saved)
            }
            if (caps.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }

            val selPkg = _uiState.value.selectedAppPkg
            val refreshed = if (selPkg != null) buildAppPermStates(selPkg, saved) else _uiState.value.selectedAppOps

            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = remainingUndo,
                    selectedAppOps = refreshed,
                    busyMessage = null,
                    snackbarMessage = "已撤销：${entry.summary}"
                )
            }
        }
    }

    fun clearUndoHistory() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val dataBytes = withContext(Dispatchers.IO) {
                UndoHistoryStore.clear(ctx)
                ActivityStatsStore.getLocalDataSizeBytes(ctx)
            }
            _uiState.update {
                it.copy(
                    undoEntries = emptyList(),
                    localDataSizeBytes = dataBytes,
                    snackbarMessage = "已清空变更记录"
                )
            }
        }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, _uiState.value.config.copy(appLockEnabled = enabled))
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    snackbarMessage = if (enabled) {
                        "已开启应用锁保护（切回或重开时需验证锁屏密码）"
                    } else {
                        "已关闭应用锁保护"
                    }
                )
            }
        }
    }

    fun setWhitelistPackages(pkgs: Set<String>) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, _uiState.value.config.copy(whitelistPackages = pkgs))
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    snackbarMessage = "已更新个人白名单（共 ${saved.whitelistPackages.size} 款豁免应用）"
                )
            }
        }
    }

    fun setStatsRetentionDays(days: Int) {
        val clamped = when {
            days <= 7 -> 7
            days <= 14 -> 14
            else -> 30
        }
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val globalRange = _uiState.value.globalStatsRange
            val selPkg = _uiState.value.selectedAppPkg
            val appRange = _uiState.value.selectedAppStatsRange
            val events = _uiState.value.events
            val (saved, bundle) = withContext(Dispatchers.IO) {
                val s = PolicyStore.saveConfig(ctx, _uiState.value.config.copy(statsRetentionDays = clamped))
                ActivityStatsStore.ingestEvents(ctx, emptyList(), clamped)
                val b = LoadedAnalyticsBundle(
                    undoEntries = _uiState.value.undoEntries,
                    stats7d = ActivityStatsStore.getPeriodStats(ctx, 7),
                    stats30d = ActivityStatsStore.getPeriodStats(ctx, 30),
                    globalAnalytics = ActivityStatsStore.getGlobalAnalytics(ctx, globalRange, events),
                    appAnalytics = selPkg?.let { ActivityStatsStore.getAppAnalytics(ctx, it, appRange, events) },
                    localDataSizeBytes = ActivityStatsStore.getLocalDataSizeBytes(ctx)
                )
                s to b
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    stats7d = bundle.stats7d,
                    stats30d = bundle.stats30d,
                    globalAnalytics = bundle.globalAnalytics,
                    selectedAppAnalytics = if (it.selectedAppPkg == selPkg) bundle.appAnalytics else it.selectedAppAnalytics,
                    localDataSizeBytes = bundle.localDataSizeBytes,
                    snackbarMessage = "统计保留周期已设为 $clamped 天"
                )
            }
        }
    }

    fun clearAllStatsAndLogs() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            if (_uiState.value.capabilities.backend == ActiveBackend.ROOT) {
                SystemBridgeReader.clearEvents()
            }
            val globalRange = _uiState.value.globalStatsRange
            val selPkg = _uiState.value.selectedAppPkg
            val appRange = _uiState.value.selectedAppStatsRange
            val bundle = withContext(Dispatchers.IO) {
                ActivityStatsStore.clearStats(ctx)
                LoadedAnalyticsBundle(
                    undoEntries = _uiState.value.undoEntries,
                    stats7d = ActivityStatsStore.getPeriodStats(ctx, 7),
                    stats30d = ActivityStatsStore.getPeriodStats(ctx, 30),
                    globalAnalytics = ActivityStatsStore.getGlobalAnalytics(ctx, globalRange, emptyList()),
                    appAnalytics = selPkg?.let { ActivityStatsStore.getAppAnalytics(ctx, it, appRange, emptyList()) },
                    localDataSizeBytes = ActivityStatsStore.getLocalDataSizeBytes(ctx)
                )
            }
            _uiState.update {
                it.copy(
                    events = emptyList(),
                    stats7d = bundle.stats7d,
                    stats30d = bundle.stats30d,
                    globalAnalytics = bundle.globalAnalytics,
                    selectedAppAnalytics = if (it.selectedAppPkg == selPkg) bundle.appAnalytics else it.selectedAppAnalytics,
                    localDataSizeBytes = bundle.localDataSizeBytes,
                    snackbarMessage = "已清空全部统计与访问日志"
                )
            }
        }
    }

    fun resetAllRules() {
        viewModelScope.launch {
            _uiState.update { it.copy(busyMessage = "正在重置全部规则为默认...") }
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val prevRuledPkgs = current.appRules.keys.toList()
            val (saved, undoList, dataBytes) = withContext(Dispatchers.IO) {
                val u = UndoHistoryStore.record(ctx, "重置全部规则为默认", null, current)
                val s = PolicyStore.saveConfig(
                    ctx,
                    current.copy(
                        appRules = emptyMap(),
                        blockedWifiPackages = emptySet(),
                        blockedMobilePackages = emptySet(),
                        fakeLocationPackages = emptySet(),
                        spoofAndroidIdPackages = emptySet(),
                        customAndroidIds = emptyMap(),
                        fakeLocationEnabled = false,
                        fakeLocationName = ""
                    )
                )
                Triple(s, u, ActivityStatsStore.getLocalDataSizeBytes(ctx))
            }

            val caps = _uiState.value.capabilities
            if (caps.canManageAppOps) {
                prevRuledPkgs.forEach { pkg -> AppOpsController.resetAppOps(pkg) }
                AppOpsController.syncAllMotionSensorStates(saved)
            }
            if (caps.canUseFirewall) {
                FirewallController.syncAllNetworkRules(emptyMap())
            }
            if (caps.backend == ActiveBackend.ROOT) {
                PolicyStore.syncToSystemServer(saved)
            }

            val selPkg = _uiState.value.selectedAppPkg
            val refreshed = if (selPkg != null) buildAppPermStates(selPkg, saved) else _uiState.value.selectedAppOps

            _uiState.update {
                it.copy(
                    config = saved,
                    undoEntries = undoList,
                    localDataSizeBytes = dataBytes,
                    selectedAppOps = refreshed,
                    busyMessage = null,
                    snackbarMessage = "已重置全部规则（可在变更记录中撤销）"
                )
            }
        }
    }

    fun setAppFrozen(pkg: String, frozen: Boolean) {
        viewModelScope.launch {
            if (!_uiState.value.capabilities.canFreezeApps) {
                _uiState.update {
                    it.copy(snackbarMessage = "当前模式不支持冻结应用，请切换 Root 或 Shizuku 模式")
                }
                return@launch
            }
            val label = _uiState.value.appLabels[pkg] ?: pkg
            val res = if (frozen) {
                AppManagerController.freezeApp(pkg)
            } else {
                AppManagerController.unfreezeApp(pkg)
            }
            if (res.isSuccess) {
                val apps = loadInstalledApps(getApplication())
                _uiState.update {
                    it.copy(
                        apps = apps,
                        appLabels = apps.associate { a -> a.pkg to a.label },
                        snackbarMessage = if (frozen) "已冻结「$label」" else "已解冻「$label」"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        snackbarMessage = "操作失败：${humanizeShellError(res.stderr)}"
                    )
                }
            }
        }
    }

    fun forceStopApp(pkg: String) {
        viewModelScope.launch {
            if (!_uiState.value.capabilities.canFreezeApps) {
                _uiState.update {
                    it.copy(snackbarMessage = "当前模式不支持强行停止，请切换 Root 或 Shizuku 模式")
                }
                return@launch
            }
            val label = _uiState.value.appLabels[pkg] ?: pkg
            val res = AppManagerController.forceStopApp(pkg)
            _uiState.update {
                it.copy(
                    snackbarMessage = if (res.isSuccess) {
                        "已强行停止「$label」"
                    } else {
                        "强行停止失败：${humanizeShellError(res.stderr)}"
                    }
                )
            }
        }
    }

    private fun humanizeShellError(stderr: String): String {
        val raw = stderr.trim()
        if (raw.isNotEmpty()) {
            Log.w("PermGuardVM", raw)
        }
        val lower = raw.lowercase()
        return when {
            raw.isEmpty() -> "操作未成功，请检查权限状态"
            raw.any { it.code in 0x4E00..0x9FFF } && !lower.contains("exception") -> raw
            lower.contains("no privileged backend") -> "未检测到可用 Root 或 Shizuku 服务"
            lower.contains("command timed out") || lower.contains("timeout") -> "执行超时，请稍后重试"
            lower.contains("su execution failed") -> "Root 权限执行失败"
            lower.contains("shizuku") -> "Shizuku 服务调用失败"
            lower.contains("securityexception") || lower.contains("permission") || lower.contains("denied") ->
                "系统拒绝操作或该应用受保护"
            else -> "操作未成功，请检查权限状态"
        }
    }

    fun setAutoApplyNewApps(enabled: Boolean, templateId: String = _uiState.value.config.autoTemplateId) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val sinceMs = if (enabled && current.autoRuleEnabledSinceMs == 0L) {
                System.currentTimeMillis()
            } else if (!enabled) {
                0L
            } else {
                current.autoRuleEnabledSinceMs
            }

            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(
                    ctx,
                    current.copy(
                        autoApplyNewApps = enabled,
                        autoTemplateId = templateId,
                        autoRuleEnabledSinceMs = sinceMs
                    )
                )
            }
            if (_uiState.value.rootAvailable) {
                PolicyStore.syncToSystemServer(saved)
            }
            val tplName = PolicyStore.findTemplate(saved, templateId)?.name ?: templateId
            _uiState.update {
                it.copy(
                    config = saved,
                    snackbarMessage = if (enabled) "已开启新装应用自动护盾：$tplName" else "已关闭新装应用自动规则"
                )
            }
        }
    }

    fun setLogAllAccess(enabled: Boolean) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, _uiState.value.config.copy(logAllAccess = enabled))
            }
            if (_uiState.value.rootAvailable) {
                PolicyStore.syncToSystemServer(saved)
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    snackbarMessage = if (enabled) "已切换为记录全部敏感权限访问" else "已切换为仅记录拦截事件（更省电）"
                )
            }
        }
    }

    fun setThemeMode(mode: String) {
        val normalized = when (mode.lowercase()) {
            "light" -> "light"
            "dark" -> "dark"
            else -> "system"
        }
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, _uiState.value.config.copy(themeMode = normalized))
            }
            _uiState.update { it.copy(config = saved) }
        }
    }

    fun saveCustomTemplate(template: PermTemplate) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val list = current.customTemplates.filterNot { it.id == template.id } + template.copy(builtIn = false)
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, current.copy(customTemplates = list))
            }
            if (_uiState.value.rootAvailable) {
                PolicyStore.syncToSystemServer(saved)
            }
            _uiState.update {
                it.copy(config = saved, snackbarMessage = "已保存模板「${template.name}」")
            }
        }
    }

    fun deleteCustomTemplate(templateId: String) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val current = _uiState.value.config
            val list = current.customTemplates.filterNot { it.id == templateId }
            val fallbackAuto = if (current.autoTemplateId == templateId) {
                PermCatalog.BUILT_IN_TEMPLATES.first().id
            } else {
                current.autoTemplateId
            }
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, current.copy(customTemplates = list, autoTemplateId = fallbackAuto))
            }
            if (_uiState.value.rootAvailable) {
                PolicyStore.syncToSystemServer(saved)
            }
            val isBuiltIn = PolicyStore.isBuiltInTemplateId(templateId)
            _uiState.update {
                it.copy(
                    config = saved,
                    snackbarMessage = if (isBuiltIn) "已恢复内置模板默认规则" else "已删除自定义模板"
                )
            }
        }
    }

    fun syncPolicyNow() {
        viewModelScope.launch {
            if (!_uiState.value.rootAvailable) {
                _uiState.update { it.copy(snackbarMessage = "未检测到 Root 权限，无法同步到系统层") }
                return@launch
            }
            val ok = PolicyStore.syncToSystemServer(_uiState.value.config)
            syncFirewallForConfig(_uiState.value.config)
            val status = SystemBridgeReader.readHookStatus()
            _uiState.update {
                it.copy(
                    hookStatus = status,
                    snackbarMessage = if (ok) "已同步策略到系统框架（约 1 秒内热生效）" else "策略同步失败"
                )
            }
        }
    }

    fun refreshLogs() {
        viewModelScope.launch {
            if (_uiState.value.capabilities.backend != ActiveBackend.ROOT) return@launch
            val ctx = getApplication<Application>()
            val events = SystemBridgeReader.readRecentEvents(400)
            val status = SystemBridgeReader.readHookStatus()
            val globalRange = _uiState.value.globalStatsRange
            val selPkg = _uiState.value.selectedAppPkg
            val appRange = _uiState.value.selectedAppStatsRange
            val retentionDays = _uiState.value.config.statsRetentionDays
            val bundle = withContext(Dispatchers.IO) {
                ActivityStatsStore.ingestEvents(ctx, events, retentionDays)
                LoadedAnalyticsBundle(
                    undoEntries = _uiState.value.undoEntries,
                    stats7d = ActivityStatsStore.getPeriodStats(ctx, 7),
                    stats30d = ActivityStatsStore.getPeriodStats(ctx, 30),
                    globalAnalytics = ActivityStatsStore.getGlobalAnalytics(ctx, globalRange, events),
                    appAnalytics = selPkg?.let { ActivityStatsStore.getAppAnalytics(ctx, it, appRange, events) },
                    localDataSizeBytes = ActivityStatsStore.getLocalDataSizeBytes(ctx)
                )
            }
            _uiState.update {
                it.copy(
                    events = events,
                    hookStatus = status,
                    stats7d = bundle.stats7d,
                    stats30d = bundle.stats30d,
                    globalAnalytics = bundle.globalAnalytics,
                    localDataSizeBytes = bundle.localDataSizeBytes,
                    selectedAppAnalytics = if (it.selectedAppPkg == selPkg) {
                        bundle.appAnalytics
                    } else {
                        it.selectedAppAnalytics
                    }
                )
            }
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            if (!_uiState.value.rootAvailable) return@launch
            val ok = SystemBridgeReader.clearEvents()
            _uiState.update {
                it.copy(
                    events = if (ok) emptyList() else it.events,
                    snackbarMessage = if (ok) "已清空权限访问记录" else "清空失败"
                )
            }
        }
    }

    fun exportConfigJson(): String = PolicyStore.exportConfigJson(_uiState.value.config)

    fun importConfigJson(raw: String) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val result = withContext(Dispatchers.IO) { PolicyStore.importConfigJson(ctx, raw) }
            result.onSuccess { cfg ->
                if (_uiState.value.rootAvailable) {
                    AppOpsController.syncAllMotionSensorStates(cfg)
                    syncFirewallForConfig(cfg)
                    PolicyStore.syncToSystemServer(cfg)
                }
                _uiState.update {
                    it.copy(
                        config = cfg,
                        snackbarMessage = "导入成功：共 ${cfg.appRules.size} 个应用规则"
                    )
                }
            }.onFailure { err ->
                Log.w("PermGuardVM", "importConfigJson failed: ${err.message}", err)
                _uiState.update {
                    it.copy(snackbarMessage = "导入失败：备份 JSON 格式无效，请检查内容是否完整")
                }
            }
        }
    }

    fun setAutoCheckUpdate(enabled: Boolean) {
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

    fun checkForUpdates(manual: Boolean) {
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

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(availableUpdate = null) }
    }

    fun ignoreUpdateVersion(tagName: String) {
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

    fun downloadAndInstallUpdate(release: ReleaseInfo) {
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

    fun scanAppPrivacyAudit(pkg: String) {
        if (_uiState.value.isScanningAppAudit) return
        _uiState.update { it.copy(isScanningAppAudit = true) }
        viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val audit = ApkScanner.scanSingleApp(ctx, pkg)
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

    fun toggleAppTrackerBlocking(pkg: String, enabled: Boolean) {
        val inScope = _uiState.value.xposedScope.contains(pkg)
        val msg = when {
            !enabled -> "已关闭追踪域名拦截"
            inScope -> "已开启追踪域名拦截（作用域已就绪，重启目标应用即生效）"
            _uiState.value.xposedScope.cliAvailable -> "规则已保存，但该应用未勾作用域（点下方按钮一键加入）"
            else -> "规则已保存；需在 LSPosed/Vector 勾选该应用并重启后才会真正生效"
        }
        updateTrackerConfig(
            transform = { cfg ->
                val nextEnabled = cfg.trackerBlockEnabledPackages.toMutableSet().apply {
                    if (enabled) add(pkg) else remove(pkg)
                }
                cfg.copy(trackerBlockEnabledPackages = nextEnabled)
            },
            message = msg
        )
    }

    fun addAppsToXposedScope(pkgs: Collection<String>) {
        viewModelScope.launch {
            val result = XposedScopeController.addPackagesToScope(pkgs, forceStop = true)
            val refreshed = XposedScopeController.readScope()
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

    fun blockTrackerDomains(pkg: String, domains: Collection<String>, enableNow: Boolean = true) {
        val cleaned = domains.mapNotNull { normalizeDomainRule(it) }.distinct()
        if (cleaned.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "请输入有效的域名规则（例如 alog.umeng.com）") }
            return
        }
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
            message = "已添加 ${cleaned.size} 条拦截域名规则"
        )
    }

    fun removeTrackerBlockedDomain(pkg: String, domain: String) {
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
            message = "已移除拦截规则：$domain"
        )
    }

    fun addTrackerAllowedDomain(pkg: String, domain: String) {
        val cleaned = normalizeDomainRule(domain)
        if (cleaned == null) {
            _uiState.update { it.copy(snackbarMessage = "请输入有效的白名单域名") }
            return
        }
        updateTrackerConfig(
            transform = { cfg ->
                val map = cfg.trackerAllowedDomains.toMutableMap()
                val nextSet = (map[pkg].orEmpty() + cleaned).toCollection(LinkedHashSet())
                map[pkg] = nextSet
                cfg.copy(trackerAllowedDomains = map)
            },
            message = "已加入放行白名单：$cleaned"
        )
    }

    fun removeTrackerAllowedDomain(pkg: String, domain: String) {
        updateTrackerConfig(
            transform = { cfg ->
                val map = cfg.trackerAllowedDomains.toMutableMap()
                val nextSet = map[pkg].orEmpty() - domain
                if (nextSet.isEmpty()) map.remove(pkg) else map[pkg] = nextSet
                cfg.copy(trackerAllowedDomains = map)
            },
            message = "已移除放行白名单：$domain"
        )
    }

    private fun normalizeDomainRule(raw: String): String? {
        var s = raw.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("wss://")
            .removePrefix("ws://")
        if (s.isEmpty() || !s.contains('.') || s.contains(' ')) return null
        if (s.length > 160) s = s.take(160)
        return s.trimEnd('/')
    }

    private fun updateTrackerConfig(
        transform: (PermConfig) -> PermConfig,
        message: String
    ) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val saved = withContext(Dispatchers.IO) {
                PolicyStore.saveConfig(ctx, transform(_uiState.value.config))
            }
            if (_uiState.value.rootAvailable) {
                PolicyStore.syncToSystemServer(saved)
            }
            _uiState.update {
                it.copy(
                    config = saved,
                    snackbarMessage = message
                )
            }
        }
    }

    fun openGlobalNoirScan() {
        _uiState.update { it.copy(showGlobalNoirSheet = true) }
        if (_uiState.value.noirSummary == null && !_uiState.value.noirScanning) {
            startGlobalPrivacyScan()
        }
    }

    fun dismissGlobalNoirScan() {
        _uiState.update { it.copy(showGlobalNoirSheet = false) }
    }

    fun startGlobalPrivacyScan() {
        if (_uiState.value.noirScanning) return
        _uiState.update { it.copy(noirScanning = true, noirProgress = null) }
        viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val finalSummary = ApkScanner.scanDevice(
                    context = ctx,
                    onProgress = { prog ->
                        _uiState.update { it.copy(noirProgress = prog) }
                    },
                    onPartialSummary = { partial ->
                        _uiState.update { it.copy(noirSummary = partial) }
                    }
                )
                _uiState.update {
                    it.copy(
                        noirSummary = finalSummary,
                        noirScanning = false,
                        noirProgress = null,
                        snackbarMessage = "全机扫描完成：${finalSummary.candidatePackages} 款候选 · ${finalSummary.highRiskCount} 款高风险 · ${finalSummary.uniqueTrackerDomains.size} 个追踪域名"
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
            }
        }
    }

    fun applyNoirBatchBlockTrackers(results: List<AppAuditResult>) {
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
        var totalDomains = 0
        updateTrackerConfig(
            transform = { cfg ->
                val map = cfg.trackerBlockedDomains.toMutableMap()
                val enabled = cfg.trackerBlockEnabledPackages.toMutableSet()
                targets.forEach { app ->
                    val cleaned = app.trackerHosts.mapNotNull { normalizeDomainRule(it) }
                    if (cleaned.isNotEmpty()) {
                        val merged = (map[app.pkg].orEmpty() + cleaned).toCollection(LinkedHashSet())
                        map[app.pkg] = merged
                        enabled.add(app.pkg)
                        totalDomains += cleaned.size
                    }
                }
                cfg.copy(
                    trackerBlockedDomains = map,
                    trackerBlockEnabledPackages = enabled
                )
            },
            message = "已为 ${targets.size} 款应用添加拦截规则（请在 LSPosed/Vector 按需勾选目标应用）"
        )
    }
}

private data class LoadedAnalyticsBundle(
    val undoEntries: List<UndoEntry>,
    val stats7d: ActivityStatsStore.PeriodStats,
    val stats30d: ActivityStatsStore.PeriodStats,
    val globalAnalytics: GlobalAnalyticsSnapshot,
    val appAnalytics: AppAnalyticsSnapshot?,
    val localDataSizeBytes: Long
)
