package com.permguard.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.BuildConfig
import com.permguard.app.data.PlaceNameResolver
import com.permguard.app.data.UndoEntry
import com.permguard.app.data.UpdateChecker
import com.permguard.app.model.InstalledAppInfo
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermMode
import com.permguard.app.root.ActiveBackend
import com.permguard.app.root.CapabilitySnapshot
import com.permguard.app.root.PrivilegeMode
import com.permguard.app.xposed.SystemPolicyEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class SettingsLocationPreset(
    val name: String,
    val lat: Double,
    val lng: Double
)

internal val SETTINGS_LOCATION_PRESETS = listOf(
    SettingsLocationPreset("北京", 39.9042, 116.4074),
    SettingsLocationPreset("上海", 31.2304, 121.4737),
    SettingsLocationPreset("东京", 35.6762, 139.6503),
    SettingsLocationPreset("纽约", 40.7128, -74.0060)
)

@Composable
fun SettingsScreen(
    state: MainUiState,
    onSetThemeMode: (String) -> Unit,
    onSetPrivilegeMode: (PrivilegeMode) -> Unit,
    onRequestShizukuAuth: () -> Unit,
    onSyncNow: () -> Unit,
    onRefresh: () -> Unit,
    onToggleLogAll: (Boolean) -> Unit,
    onToggleMotionPrecision: (Boolean) -> Unit,
    onUpdateFakeLocation: (Boolean, Double, Double) -> Unit,
    onToggleAppSpoofAndroidId: (String, Boolean) -> Unit,
    onSetCustomAndroidId: (String, String?) -> Unit,
    onUndoChange: (UndoEntry) -> Unit,
    onClearUndoHistory: () -> Unit,
    onExportJson: () -> String,
    onImportJson: (String) -> Unit,
    onOpenApp: (String) -> Unit,
    onSetAppLockEnabled: (Boolean) -> Unit = {},
    onSetWhitelistPackages: (Set<String>) -> Unit = {},
    onSetStatsRetentionDays: (Int) -> Unit = {},
    onClearAllStatsAndLogs: () -> Unit = {},
    onResetAllRules: () -> Unit = {},
    onToggleAutoCheckUpdate: (Boolean) -> Unit = {},
    onCheckUpdateNow: () -> Unit = {}
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val context = LocalContext.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var showPrivilegeSheet by remember { mutableStateOf(false) }
    var showDiagnosticsSheet by remember { mutableStateOf(false) }
    var showSpoofedIdsSheet by remember { mutableStateOf(false) }
    var showFakeLocationSheet by remember { mutableStateOf(false) }
    var showMapPickerSheet by remember { mutableStateOf(false) }
    var showMotionSheet by remember { mutableStateOf(false) }
    var showWhitelistSheet by remember { mutableStateOf(false) }
    var showRetentionSheet by remember { mutableStateOf(false) }
    var showClearDataConfirm by remember { mutableStateOf(false) }
    var resetAllStep by remember { mutableIntStateOf(0) } // 0 = hidden, 1 = warning, 2 = final confirm
    var showUndoSheet by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }

    val systemHookKeys = remember { setOf("appops", "applist", "clipboard", "location", "android_id") }
    val activeHooks = remember(state.hookStatus.hooks) {
        systemHookKeys.count { key -> state.hookStatus.hooks[key]?.startsWith("ok", ignoreCase = true) == true }
    }
    val totalHooks = systemHookKeys.size

    val currentPrivilegeMode = remember(state.config.privilegeMode) {
        PrivilegeMode.fromWire(state.config.privilegeMode)
    }
    val privilegeBadgeText = remember(currentPrivilegeMode, state.capabilities.backend) {
        when (currentPrivilegeMode) {
            PrivilegeMode.AUTO -> "自动 · ${state.capabilities.backend.label}"
            else -> currentPrivilegeMode.label
        }
    }

    var resolvedPlaceName by remember(state.config.fakeLatitude, state.config.fakeLongitude) {
        mutableStateOf(
            PlaceNameResolver.getCached(
                context,
                state.config.fakeLatitude,
                state.config.fakeLongitude
            )?.shortName
        )
    }
    LaunchedEffect(state.config.fakeLatitude, state.config.fakeLongitude) {
        if (resolvedPlaceName == null) {
            val info = PlaceNameResolver.resolve(
                context,
                state.config.fakeLatitude,
                state.config.fakeLongitude
            )
            if (info != null) {
                resolvedPlaceName = info.shortName
            }
        }
    }

    val fakeLocationPillText = if (!state.config.fakeLocationEnabled && state.config.fakeLocationPackages.isEmpty()) {
        "未开启"
    } else {
        resolvedPlaceName ?: String.format(
            Locale.US,
            "%.2f, %.2f",
            state.config.fakeLatitude,
            state.config.fakeLongitude
        )
    }

    val spoofedCount = state.config.spoofAndroidIdPackages.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Top Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "设置",
                style = MaterialTheme.typography.headlineMedium,
                color = PermPalette.textPrimary(isDark)
            )
            Text(
                text = "运行模式、外观主题、伪装管理与数据备份",
                style = MaterialTheme.typography.bodySmall,
                color = PermPalette.textSecondary(isDark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = navBottom + 104.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 运行模式与引擎
            item(key = "settings_engine") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    SettingsSectionHeader("运行模式与引擎")
                    Spacer(Modifier.height(10.dp))

                    SettingsBentoRow(
                        icon = PermIcons.Bolt,
                        iconTint = accent,
                        iconBg = PermPalette.accentSoft(isDark),
                        title = "运行模式",
                        subtitle = "Root、Shizuku 免 Root 与基础只读",
                        trailing = {
                            SoftPill(
                                text = privilegeBadgeText,
                                bg = when (state.capabilities.backend) {
                                    ActiveBackend.ROOT -> ModeColors.pillBgFor(PermMode.ALLOW, isDark)
                                    ActiveBackend.SHIZUKU -> PermPalette.accentSoft(isDark)
                                    ActiveBackend.NONE -> ModeColors.pillBgFor(PermMode.DEFAULT, isDark)
                                },
                                textColor = when (state.capabilities.backend) {
                                    ActiveBackend.ROOT -> ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                                    ActiveBackend.SHIZUKU -> accent
                                    ActiveBackend.NONE -> ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                },
                                leadingDot = state.capabilities.backend != ActiveBackend.NONE
                            )
                        },
                        onClick = { showPrivilegeSheet = true }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.ShieldCheck,
                        iconTint = if (state.hookStatus.active) {
                            ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                        } else {
                            ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                        },
                        iconBg = if (state.hookStatus.active) {
                            ModeColors.pillBgFor(PermMode.ALLOW, isDark)
                        } else {
                            ModeColors.pillBgFor(PermMode.IGNORE, isDark)
                        },
                        title = "引擎诊断",
                        subtitle = "查看系统框架模块状态并手动同步规则",
                        trailing = {
                            SoftPill(
                                text = "$activeHooks/$totalHooks 模块",
                                bg = if (activeHooks == totalHooks) {
                                    ModeColors.pillBgFor(PermMode.ALLOW, isDark)
                                } else {
                                    PermPalette.accentSoft(isDark)
                                },
                                textColor = if (activeHooks == totalHooks) {
                                    ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                                } else {
                                    accent
                                }
                            )
                        },
                        onClick = { showDiagnosticsSheet = true }
                    )
                }
            }

            // 2. 外观主题
            item(key = "settings_theme") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    SettingsSectionHeader("外观主题")
                    Spacer(Modifier.height(10.dp))

                    InsetTile(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(4.dp)
                    ) {
                        val themeOptions = listOf(
                            "system" to "跟随系统",
                            "light" to "瓷白玻璃",
                            "dark" to "曜石玻璃"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            themeOptions.forEach { (modeWire, label) ->
                                val selected = state.config.themeMode == modeWire
                                val shape = RoundedCornerShape(12.dp)
                                val interactionSource = remember(modeWire) { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .liquidPressScale(interactionSource)
                                        .clip(shape)
                                        .background(
                                            if (selected) {
                                                if (isDark) PermPalette.accentSoft(true) else Color.White
                                            } else {
                                                Color.Transparent
                                            },
                                            shape
                                        )
                                        .clickable(
                                            interactionSource = interactionSource,
                                            indication = ripple(color = accent),
                                            onClick = { onSetThemeMode(modeWire) }
                                        )
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) accent else PermPalette.textSecondary(isDark),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. 隐私伪装管理
            item(key = "settings_spoofing") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    SettingsSectionHeader("隐私伪装管理")
                    Spacer(Modifier.height(10.dp))

                    SettingsBentoRow(
                        icon = PermIcons.Fingerprint,
                        iconTint = ModeColors.pillTextForAction("FAKE", isDark),
                        iconBg = ModeColors.pillBgForAction("FAKE", isDark),
                        title = "设备 ID 伪装管理",
                        subtitle = "查看、复制、随机换新或自定义 16 位假 ID",
                        trailing = {
                            SoftPill(
                                text = if (spoofedCount > 0) "已伪装 $spoofedCount 款" else "未启用",
                                bg = if (spoofedCount > 0) {
                                    ModeColors.pillBgForAction("FAKE", isDark)
                                } else {
                                    ModeColors.pillBgFor(PermMode.DEFAULT, isDark)
                                },
                                textColor = if (spoofedCount > 0) {
                                    ModeColors.pillTextForAction("FAKE", isDark)
                                } else {
                                    ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                }
                            )
                        },
                        onClick = { showSpoofedIdsSheet = true }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.LocationPin,
                        iconTint = accent,
                        iconBg = PermPalette.accentSoft(isDark),
                        title = "虚拟定位",
                        subtitle = if (state.config.fakeLocationPackages.isNotEmpty()) {
                            "已为 ${state.config.fakeLocationPackages.size} 款应用返回模拟坐标"
                        } else {
                            "设定全局模拟坐标，供单应用伪装开关读取"
                        },
                        trailing = {
                            SoftPill(
                                text = fakeLocationPillText,
                                bg = if (fakeLocationPillText == "未开启") {
                                    ModeColors.pillBgFor(PermMode.DEFAULT, isDark)
                                } else {
                                    PermPalette.accentSoft(isDark)
                                },
                                textColor = if (fakeLocationPillText == "未开启") {
                                    ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                } else {
                                    accent
                                }
                            )
                        },
                        onClick = { showFakeLocationSheet = true }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.MotionSensor,
                        iconTint = ModeColors.pillTextFor(PermMode.IGNORE, isDark),
                        iconBg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                        title = "防摇一摇方式",
                        subtitle = "控制开屏摇一摇传感器的拦截策略",
                        trailing = {
                            SoftPill(
                                text = if (state.config.motionSensorPrecisionOnly) "精细过滤" else "通用静音",
                                bg = PermPalette.accentSoft(isDark),
                                textColor = accent
                            )
                        },
                        onClick = { showMotionSheet = true }
                    )
                }
            }

            // 4. 安全与豁免
            item(key = "settings_security_whitelist") {
                val whitelistCount = state.config.whitelistPackages.size
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    SettingsSectionHeader("安全与豁免")
                    Spacer(Modifier.height(10.dp))

                    SettingsBentoRow(
                        icon = PermIcons.FolderLock,
                        iconTint = accent,
                        iconBg = PermPalette.accentSoft(isDark),
                        title = "应用锁保护",
                        subtitle = "打开 PermGuard 时需验证锁屏密码/指纹",
                        trailing = {
                            IndigoSwitch(
                                checked = state.config.appLockEnabled,
                                onCheckedChange = onSetAppLockEnabled
                            )
                        },
                        onClick = { onSetAppLockEnabled(!state.config.appLockEnabled) }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.ShieldCheck,
                        iconTint = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                        iconBg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                        title = "个人白名单",
                        subtitle = "一键隐私加固与批量套用自动跳过白名单应用",
                        trailing = {
                            SoftPill(
                                text = if (whitelistCount > 0) "已豁免 $whitelistCount 款" else "未设置",
                                bg = if (whitelistCount > 0) {
                                    ModeColors.pillBgFor(PermMode.ALLOW, isDark)
                                } else {
                                    ModeColors.pillBgFor(PermMode.DEFAULT, isDark)
                                },
                                textColor = if (whitelistCount > 0) {
                                    ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                                } else {
                                    ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                }
                            )
                        },
                        onClick = { showWhitelistSheet = true }
                    )
                }
            }

            // 5. 记录与数据
            item(key = "settings_data") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    SettingsSectionHeader("记录与数据")
                    Spacer(Modifier.height(10.dp))

                    SettingsBentoRow(
                        icon = PermIcons.ActivityPulse,
                        iconTint = accent,
                        iconBg = PermPalette.accentSoft(isDark),
                        title = "记录放行访问",
                        subtitle = "关闭时仅记录拦截事件，更省电",
                        trailing = {
                            IndigoSwitch(
                                checked = state.config.logAllAccess,
                                onCheckedChange = onToggleLogAll
                            )
                        },
                        onClick = { onToggleLogAll(!state.config.logAllAccess) }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.Calendar,
                        iconTint = accent,
                        iconBg = PermPalette.accentSoft(isDark),
                        title = "统计保留周期",
                        subtitle = "超过保留天数的历史统计自动清理",
                        trailing = {
                            SoftPill(
                                text = "${state.config.statsRetentionDays} 天",
                                bg = PermPalette.accentSoft(isDark),
                                textColor = accent
                            )
                        },
                        onClick = { showRetentionSheet = true }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.Reset,
                        iconTint = ModeColors.pillTextFor(PermMode.IGNORE, isDark),
                        iconBg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                        title = "变更记录与撤销",
                        subtitle = "查看近期权限改动并一键恢复",
                        trailing = {
                            SoftPill(
                                text = "${state.undoEntries.size} 条",
                                bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                            )
                        },
                        onClick = { showUndoSheet = true }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.Trash,
                        iconTint = ModeColors.pillTextFor(PermMode.IGNORE, isDark),
                        iconBg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                        title = "本地数据与清理",
                        subtitle = "点此清空历史统计、拦截日志与扫描缓存",
                        trailing = {
                            SoftPill(
                                text = formatLocalDataSize(state.localDataSizeBytes),
                                bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                            )
                        },
                        onClick = { showClearDataConfirm = true }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.Share,
                        iconTint = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                        iconBg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                        title = "备份与恢复配置",
                        subtitle = "通过剪贴板导出或导入完整规则 JSON",
                        trailing = {
                            Icon(
                                imageVector = PermIcons.ChevronRight,
                                contentDescription = null,
                                tint = PermPalette.textSecondary(isDark).copy(alpha = 0.6f),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        onClick = { showBackupSheet = true }
                    )
                }
            }

            // 6. 系统快捷入口
            item(key = "settings_system_shortcuts") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    SettingsSectionHeader("系统快捷入口")
                    Spacer(Modifier.height(10.dp))

                    SettingsBentoRow(
                        icon = PermIcons.Settings,
                        iconTint = accent,
                        iconBg = PermPalette.accentSoft(isDark),
                        title = "PermGuard 应用信息",
                        subtitle = "快速设置联网权限、自启动与省电策略",
                        trailing = {
                            Icon(
                                imageVector = PermIcons.ChevronRight,
                                contentDescription = null,
                                tint = PermPalette.textSecondary(isDark).copy(alpha = 0.6f),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.ListCheck,
                        iconTint = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                        iconBg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                        title = "系统权限管理器",
                        subtitle = "直达系统原生权限管理页面",
                        trailing = {
                            Icon(
                                imageVector = PermIcons.ChevronRight,
                                contentDescription = null,
                                tint = PermPalette.textSecondary(isDark).copy(alpha = 0.6f),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        onClick = {
                            val opened = runCatching {
                                context.startActivity(
                                    Intent("android.intent.action.MANAGE_PERMISSIONS")
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.isSuccess
                            if (!opened) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_PRIVACY_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        }
                    )

                    HairlineDivider(startIndent = 48.dp, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsBentoRow(
                        icon = PermIcons.Tune,
                        iconTint = ModeColors.pillTextForAction("FAKE", isDark),
                        iconBg = ModeColors.pillBgForAction("FAKE", isDark),
                        title = "开发者选项",
                        subtitle = "一键开启无线调试配合 Shizuku 使用",
                        trailing = {
                            Icon(
                                imageVector = PermIcons.ChevronRight,
                                contentDescription = null,
                                tint = PermPalette.textSecondary(isDark).copy(alpha = 0.6f),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        onClick = {
                            val opened = runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.isSuccess
                            if (!opened) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        }
                    )
                }
            }

            // 7. 危险操作
            item(key = "settings_danger_zone") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    SettingsSectionHeader("危险操作")
                    Spacer(Modifier.height(10.dp))

                    SettingsBentoRow(
                        icon = PermIcons.ShieldAlert,
                        iconTint = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        iconBg = ModeColors.pillBgFor(PermMode.DENY, isDark),
                        title = "重置全部规则为默认",
                        subtitle = "清空所有应用权限、追踪黑洞、防火墙与伪装开关",
                        trailing = {
                            SoftPill(
                                text = "重置",
                                bg = ModeColors.pillBgFor(PermMode.DENY, isDark),
                                textColor = ModeColors.pillTextFor(PermMode.DENY, isDark)
                            )
                        },
                        onClick = { resetAllStep = 1 }
                    )
                }
            }

            // 5. 关于与更新
            item(key = "settings_about") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TintedIconBox(
                            icon = PermIcons.ShieldCheck,
                            tint = Color.White,
                            bg = accent,
                            size = 40.dp,
                            cornerRadius = 12.dp
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "PermGuard 轻权限",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = PermPalette.textPrimary(isDark)
                                )
                                SoftPill(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    bg = PermPalette.accentSoft(isDark),
                                    textColor = accent
                                )
                            }
                            Text(
                                text = "本地开源架构 · 零广告零追踪",
                                style = MaterialTheme.typography.labelMedium,
                                color = PermPalette.textSecondary(isDark)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    SettingsBentoRow(
                        icon = PermIcons.Refresh,
                        iconTint = accent,
                        iconBg = PermPalette.accentSoft(isDark),
                        title = "启动时自动检测更新",
                        subtitle = "每 12 小时静默检查 GitHub Releases 新版本",
                        trailing = {
                            IndigoSwitch(
                                checked = state.config.autoCheckUpdate,
                                onCheckedChange = onToggleAutoCheckUpdate
                            )
                        },
                        onClick = { onToggleAutoCheckUpdate(!state.config.autoCheckUpdate) }
                    )

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onCheckUpdateNow,
                            enabled = !state.isCheckingUpdate,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PermPalette.primaryCtaBg(isDark),
                                contentColor = PermPalette.primaryCtaText(isDark)
                            ),
                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp)
                        ) {
                            if (state.isCheckingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = PermPalette.primaryCtaText(isDark)
                                )
                            } else {
                                Icon(
                                    imageVector = PermIcons.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.isCheckingUpdate) "检查中…" else "检查更新",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        InsetTile(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.REPO_URL))
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = PermIcons.Share,
                                    contentDescription = null,
                                    tint = PermPalette.textPrimary(isDark),
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "GitHub 仓库",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PermPalette.textPrimary(isDark),
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    InsetTile(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "所有权限规则、统计与日志均仅保存在本机；检查更新仅请求 GitHub Releases 版本信息。",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                }
            }
        }
    }

    // Sheets
    if (showPrivilegeSheet) {
        SettingsPrivilegeSheet(
            selectedMode = currentPrivilegeMode,
            capabilities = state.capabilities,
            onSelectMode = onSetPrivilegeMode,
            onRequestShizukuAuth = onRequestShizukuAuth,
            onDismiss = { showPrivilegeSheet = false }
        )
    }

    if (showDiagnosticsSheet) {
        SettingsDiagnosticsSheet(
            state = state,
            onSyncNow = onSyncNow,
            onRefresh = onRefresh,
            onDismiss = { showDiagnosticsSheet = false }
        )
    }

    if (showSpoofedIdsSheet) {
        SpoofedIdsManagerSheet(
            spoofedPackages = state.config.spoofAndroidIdPackages.sorted(),
            customAndroidIds = state.config.customAndroidIds,
            appLabels = state.appLabels,
            canUseSystemHooks = state.capabilities.canUseSystemHooks,
            onToggleAppSpoofAndroidId = onToggleAppSpoofAndroidId,
            onSetCustomAndroidId = onSetCustomAndroidId,
            onOpenApp = { pkg ->
                showSpoofedIdsSheet = false
                onOpenApp(pkg)
            },
            onDismiss = { showSpoofedIdsSheet = false }
        )
    }

    if (showFakeLocationSheet) {
        SettingsFakeLocationSheet(
            enabled = state.config.fakeLocationEnabled,
            lat = state.config.fakeLatitude,
            lng = state.config.fakeLongitude,
            resolvedPlaceName = resolvedPlaceName,
            canUseFakeLocation = state.capabilities.canUseFakeLocation,
            onUpdate = onUpdateFakeLocation,
            onOpenMapPicker = {
                showFakeLocationSheet = false
                showMapPickerSheet = true
            },
            onDismiss = { showFakeLocationSheet = false }
        )
    }

    if (showMapPickerSheet) {
        MapPickerSheet(
            initialLat = state.config.fakeLatitude,
            initialLng = state.config.fakeLongitude,
            isGlobalFakeLocationEnabled = state.config.fakeLocationEnabled,
            onDismiss = { showMapPickerSheet = false },
            onConfirm = { newLat, newLng ->
                showMapPickerSheet = false
                onUpdateFakeLocation(state.config.fakeLocationEnabled, newLat, newLng)
            }
        )
    }

    if (showMotionSheet) {
        SettingsMotionSheet(
            precisionOnly = state.config.motionSensorPrecisionOnly,
            onSelect = { precision ->
                onToggleMotionPrecision(precision)
                showMotionSheet = false
            },
            onDismiss = { showMotionSheet = false }
        )
    }

    if (showUndoSheet) {
        SettingsUndoHistorySheet(
            entries = state.undoEntries,
            onUndo = { entry ->
                onUndoChange(entry)
            },
            onClearAll = {
                onClearUndoHistory()
                showUndoSheet = false
            },
            onDismiss = { showUndoSheet = false }
        )
    }

    if (showBackupSheet) {
        SettingsBackupSheet(
            onExportJson = onExportJson,
            onImportJson = { raw ->
                onImportJson(raw)
                showBackupSheet = false
            },
            onDismiss = { showBackupSheet = false }
        )
    }

    if (showWhitelistSheet) {
        SettingsWhitelistSheet(
            apps = state.apps,
            initialWhitelist = state.config.whitelistPackages,
            onSave = { updated ->
                showWhitelistSheet = false
                onSetWhitelistPackages(updated)
            },
            onDismiss = { showWhitelistSheet = false }
        )
    }

    if (showRetentionSheet) {
        SettingsRetentionSheet(
            currentDays = state.config.statsRetentionDays,
            onSelectDays = { days ->
                showRetentionSheet = false
                onSetStatsRetentionDays(days)
            },
            onDismiss = { showRetentionSheet = false }
        )
    }

    if (showClearDataConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDataConfirm = false },
            containerColor = PermPalette.card(isDark),
            title = {
                Text(
                    text = "清空统计与日志？",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark)
                )
            },
            text = {
                Text(
                    text = "将清除所有历史行为统计（7天/30天趋势与排行）、拦截记录及 NOIR 隐私扫描缓存，不会影响已配置的权限规则与自定义模板。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PermPalette.textSecondary(isDark)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDataConfirm = false
                        onClearAllStatsAndLogs()
                    }
                ) {
                    Text(
                        text = "确认清空",
                        color = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataConfirm = false }) {
                    Text("取消", color = PermPalette.textSecondary(isDark))
                }
            }
        )
    }

    if (resetAllStep == 1) {
        AlertDialog(
            onDismissRequest = { resetAllStep = 0 },
            containerColor = PermPalette.card(isDark),
            title = {
                Text(
                    text = "重置全部规则？",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark)
                )
            },
            text = {
                Text(
                    text = "此操作将清空所有应用的权限规则、NOIR 追踪域名黑洞与白名单、Wi-Fi/流量防火墙规则、虚拟定位以及设备 ID 伪装开关（重置前会自动记录快照，仍可在「变更记录与撤销」中恢复）。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PermPalette.textSecondary(isDark)
                )
            },
            confirmButton = {
                TextButton(onClick = { resetAllStep = 2 }) {
                    Text(
                        text = "继续",
                        color = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { resetAllStep = 0 }) {
                    Text("取消", color = PermPalette.textSecondary(isDark))
                }
            }
        )
    } else if (resetAllStep == 2) {
        AlertDialog(
            onDismissRequest = { resetAllStep = 0 },
            containerColor = PermPalette.card(isDark),
            title = {
                Text(
                    text = "最后确认",
                    style = MaterialTheme.typography.titleLarge,
                    color = ModeColors.pillTextFor(PermMode.DENY, isDark)
                )
            },
            text = {
                Text(
                    text = "确定立即将全部管控规则恢复为系统默认状态吗？",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PermPalette.textSecondary(isDark)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        resetAllStep = 0
                        onResetAllRules()
                    }
                ) {
                    Text(
                        text = "确认全部重置",
                        color = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { resetAllStep = 0 }) {
                    Text("取消", color = PermPalette.textSecondary(isDark))
                }
            }
        )
    }
}
