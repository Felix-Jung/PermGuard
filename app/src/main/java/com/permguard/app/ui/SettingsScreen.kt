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

private data class SettingsLocationPreset(
    val name: String,
    val lat: Double,
    val lng: Double
)

private val SETTINGS_LOCATION_PRESETS = listOf(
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

    val activeHooks = remember(state.hookStatus.hooks) {
        state.hookStatus.hooks.values.count { it.startsWith("ok", ignoreCase = true) }
    }
    val totalHooks = 5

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
                        subtitle = "点此清空历史统计与拦截日志",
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
                        subtitle = "清空所有应用权限、防火墙与伪装开关",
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
                    text = "将清除所有历史行为统计（7天/30天趋势与排行）及拦截记录，不会影响已配置的权限规则与自定义模板。",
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
                    text = "此操作将清空所有应用的权限规则、Wi-Fi/流量防火墙规则、虚拟定位以及设备 ID 伪装开关（重置前会自动记录快照，仍可在「变更记录与撤销」中恢复）。",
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

@Composable
private fun SettingsSectionHeader(title: String) {
    val isDark = LocalIsDarkTheme.current
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold
        ),
        color = PermPalette.textPrimary(isDark)
    )
}

@Composable
private fun SettingsBentoRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidPressScale(interactionSource)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = PermPalette.accent(isDark)),
                onClick = onClick
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TintedIconBox(
            icon = icon,
            tint = iconTint,
            bg = iconBg,
            size = 36.dp,
            cornerRadius = 11.dp
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = PermPalette.textPrimary(isDark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = PermPalette.textSecondary(isDark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailing()
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 1. Privilege Mode & Capability Matrix Sheet
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsPrivilegeSheet(
    selectedMode: PrivilegeMode,
    capabilities: CapabilitySnapshot,
    onSelectMode: (PrivilegeMode) -> Unit,
    onRequestShizukuAuth: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "运行模式",
                style = MaterialTheme.typography.titleLarge,
                color = PermPalette.textPrimary(isDark),
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            BentoCard(contentPadding = PaddingValues(14.dp)) {
                val modes = PrivilegeMode.entries
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    modes.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { mode ->
                                BentoSelectableOptionPill(
                                    label = mode.label,
                                    selected = mode == selectedMode,
                                    onClick = { onSelectMode(mode) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                InsetTile(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    val shizukuStatus = when {
                        capabilities.shizukuAuthorized -> "Shizuku 已运行且已授权"
                        capabilities.shizukuRunning -> "Shizuku 已运行，等待授权"
                        else -> "未检测到运行中的 Shizuku 服务"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "当前通道：${capabilities.backend.label}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = shizukuStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = PermPalette.textSecondary(isDark)
                            )
                        }
                        if (capabilities.shizukuRunning && !capabilities.shizukuAuthorized) {
                            SoftPill(
                                text = "授权 Shizuku",
                                bg = accent,
                                textColor = Color.White,
                                onClick = onRequestShizukuAuth
                            )
                        }
                    }
                }
            }

            BentoCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "当前模式可用能力",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = PermPalette.textPrimary(isDark)
                )
                Spacer(Modifier.height(10.dp))

                val matrix = listOf(
                    "AppOps 权限管控" to capabilities.canManageAppOps,
                    "应用冻结与强行停止" to capabilities.canFreezeApps,
                    "防摇一摇通用静音" to capabilities.canMuteMotionSensors,
                    "返回空 / 应用列表隐藏" to capabilities.canUseSystemHooks,
                    "虚拟定位与假设备 ID" to capabilities.canUseFakeLocation,
                    "Wi-Fi / 流量防火墙" to capabilities.canUseFirewall
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    matrix.forEachIndexed { idx, (label, ok) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = if (ok) "✓ 可用" else "— 需更高权限",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (ok) {
                                    ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                                } else {
                                    PermPalette.textSecondary(isDark)
                                }
                            )
                        }
                        if (idx < matrix.lastIndex) {
                            HairlineDivider(startIndent = 0.dp)
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. Engine Diagnostics Sheet
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsDiagnosticsSheet(
    state: MainUiState,
    onSyncNow: () -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val hookItems = listOf(
        "appops" to "AppOps 核心拦截",
        "applist" to "应用列表隐藏",
        "clipboard" to "剪贴板读写拦截",
        "location" to "定位拦截与模拟",
        "android_id" to "设备 Android ID 伪装"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "引擎诊断",
                style = MaterialTheme.typography.titleLarge,
                color = PermPalette.textPrimary(isDark),
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            BentoCard(contentPadding = PaddingValues(14.dp)) {
                val metaRows = listOf(
                    "当前后端" to state.capabilities.backend.label,
                    "框架状态" to if (state.hookStatus.active) "已接管系统框架" else "未激活",
                    "系统进程 PID" to if (state.hookStatus.pid > 0) state.hookStatus.pid.toString() else "—",
                    "系统 API" to if (state.hookStatus.sdkInt > 0) "API ${state.hookStatus.sdkInt}" else "—",
                    "策略同步时间" to if (state.hookStatus.policyUpdatedMs > 0L) {
                        timeFmt.format(Date(state.hookStatus.policyUpdatedMs))
                    } else {
                        "未同步"
                    }
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    metaRows.forEachIndexed { idx, (k, v) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = k,
                                style = MaterialTheme.typography.bodySmall,
                                color = PermPalette.textSecondary(isDark)
                            )
                            Text(
                                text = v,
                                style = MonoStyle.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                                color = PermPalette.textPrimary(isDark)
                            )
                        }
                        if (idx < metaRows.lastIndex) {
                            HairlineDivider(startIndent = 0.dp)
                        }
                    }
                }
            }

            BentoCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "系统层钩子模块",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = PermPalette.textPrimary(isDark)
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    hookItems.forEachIndexed { idx, (key, label) ->
                        val raw = state.hookStatus.hooks[key]
                        val ok = raw?.startsWith("ok", ignoreCase = true) == true
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = PermPalette.textPrimary(isDark)
                            )
                            SoftPill(
                                text = if (ok) "在线" else "未加载",
                                bg = if (ok) {
                                    ModeColors.pillBgFor(PermMode.ALLOW, isDark)
                                } else {
                                    ModeColors.pillBgFor(PermMode.DEFAULT, isDark)
                                },
                                textColor = if (ok) {
                                    ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                                } else {
                                    ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                },
                                leadingDot = ok
                            )
                        }
                        if (idx < hookItems.lastIndex) {
                            HairlineDivider(startIndent = 0.dp)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrimaryPillButton(
                    text = "手动强制同步规则",
                    icon = PermIcons.Sync,
                    onClick = onSyncNow,
                    modifier = Modifier.weight(1.35f)
                )
                SecondaryPillButton(
                    text = "刷新",
                    icon = PermIcons.Refresh,
                    onClick = onRefresh,
                    modifier = Modifier.weight(0.85f)
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. Spoofed Android IDs Manager Sheet
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SpoofedIdsManagerSheet(
    spoofedPackages: List<String>,
    customAndroidIds: Map<String, String>,
    appLabels: Map<String, String>,
    canUseSystemHooks: Boolean,
    onToggleAppSpoofAndroidId: (String, Boolean) -> Unit,
    onSetCustomAndroidId: (String, String?) -> Unit,
    onOpenApp: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var editingPkg by remember { mutableStateOf<String?>(null) }
    var copiedPkg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "设备 ID 伪装管理",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = if (canUseSystemHooks) {
                            "共 ${spoofedPackages.size} 款应用已启用独立伪装 ID"
                        } else {
                            "需激活系统框架（Root + LSPosed）后生效"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            if (spoofedPackages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyStatePanel(
                        icon = PermIcons.Fingerprint,
                        title = "暂未启用设备 ID 伪装",
                        subtitle = "可在「应用」详情页打开单应用的「伪装设备 ID」开关，防止跨应用关联追踪。"
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(spoofedPackages, key = { it }) { pkg ->
                        val appLabel = appLabels[pkg] ?: pkg
                        val customId = customAndroidIds[pkg]
                        val isCustom = !customId.isNullOrBlank()
                        val activeId = customId ?: SystemPolicyEngine.defaultFakeAndroidId(pkg)

                        BentoCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenApp(pkg) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AppIconBadge(pkg = pkg, size = 34.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = appLabel,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = PermPalette.textPrimary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = pkg,
                                        style = MonoStyle.copy(fontSize = 11.sp),
                                        color = PermPalette.textSecondary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                SoftPill(
                                    text = if (isCustom) "自定义" else "默认派生",
                                    bg = if (isCustom) {
                                        ModeColors.pillBgForAction("FAKE", isDark)
                                    } else {
                                        PermPalette.accentSoft(isDark)
                                    },
                                    textColor = if (isCustom) {
                                        ModeColors.pillTextForAction("FAKE", isDark)
                                    } else {
                                        accent
                                    }
                                )
                            }

                            Spacer(Modifier.height(10.dp))

                            InsetTile(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = activeId,
                                        style = MonoStyle.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.8.sp
                                        ),
                                        color = PermPalette.textPrimary(isDark)
                                    )
                                    Text(
                                        text = if (copiedPkg == pkg) "已复制" else "复制",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                copyToClipboard(context, "Android ID", activeId)
                                                copiedPkg = pkg
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SoftPill(
                                    text = "随机换新",
                                    bg = PermPalette.accentSoft(isDark),
                                    textColor = accent,
                                    onClick = {
                                        onSetCustomAndroidId(pkg, SystemPolicyEngine.randomAndroidId())
                                    }
                                )
                                SoftPill(
                                    text = "自定义编辑",
                                    bg = PermPalette.cardHigh(isDark),
                                    textColor = PermPalette.textPrimary(isDark),
                                    onClick = { editingPkg = pkg }
                                )
                                if (isCustom) {
                                    SoftPill(
                                        text = "恢复默认 ID",
                                        bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                                        textColor = ModeColors.pillTextFor(PermMode.IGNORE, isDark),
                                        onClick = { onSetCustomAndroidId(pkg, null) }
                                    )
                                }
                                SoftPill(
                                    text = "关闭伪装",
                                    bg = ModeColors.pillBgFor(PermMode.DENY, isDark),
                                    textColor = ModeColors.pillTextFor(PermMode.DENY, isDark),
                                    onClick = { onToggleAppSpoofAndroidId(pkg, false) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingPkg != null) {
        val pkg = editingPkg!!
        val currentId = customAndroidIds[pkg] ?: SystemPolicyEngine.defaultFakeAndroidId(pkg)
        var draft by remember(pkg, currentId) { mutableStateOf(currentId) }
        val trimmed = draft.trim().lowercase()
        val isValid = SystemPolicyEngine.isValidAndroidId(trimmed)

        AlertDialog(
            onDismissRequest = { editingPkg = null },
            containerColor = PermPalette.card(isDark),
            title = {
                Text(
                    text = "自定义伪装设备 ID",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = appLabels[pkg] ?: pkg,
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark)
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { if (it.length <= 16) draft = it },
                        singleLine = true,
                        label = { Text("16 位十六进制 ID") },
                        supportingText = {
                            Text(
                                text = if (isValid) "格式正确（${trimmed.length}/16）" else "需为 16 位十六进制字符 (0-9, a-f)",
                                color = if (isValid) {
                                    ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                                } else {
                                    ModeColors.pillTextFor(PermMode.DENY, isDark)
                                }
                            )
                        },
                        isError = draft.isNotEmpty() && !isValid,
                        textStyle = MonoStyle.copy(fontSize = 14.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = isValid,
                    onClick = {
                        editingPkg = null
                        onSetCustomAndroidId(pkg, trimmed)
                    }
                ) {
                    Text("保存", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { draft = SystemPolicyEngine.randomAndroidId() }) {
                        Text("随机生成")
                    }
                    TextButton(onClick = { editingPkg = null }) {
                        Text("取消", color = PermPalette.textSecondary(isDark))
                    }
                }
            }
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. Fake Location Settings Sheet (launches real MapPickerSheet)
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsFakeLocationSheet(
    enabled: Boolean,
    lat: Double,
    lng: Double,
    resolvedPlaceName: String?,
    canUseFakeLocation: Boolean,
    onUpdate: (Boolean, Double, Double) -> Unit,
    onOpenMapPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "虚拟定位",
                style = MaterialTheme.typography.titleLarge,
                color = PermPalette.textPrimary(isDark),
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            if (!canUseFakeLocation) {
                InsetTile(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text(
                        text = "提示：虚拟定位需要 Root + 系统框架钩子激活后生效。",
                        style = MaterialTheme.typography.bodySmall,
                        color = ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                    )
                }
            }

            BentoCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "启用全局虚拟定位兜底",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "关闭时仍可为单个应用单独开启虚拟定位",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                    IndigoSwitch(
                        checked = enabled,
                        onCheckedChange = { onUpdate(it, lat, lng) }
                    )
                }

                Spacer(Modifier.height(12.dp))

                InsetTile(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text(
                        text = resolvedPlaceName ?: "当前模拟坐标",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = PermPalette.textPrimary(isDark)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = String.format(Locale.US, "WGS-84: %.5f, %.5f", lat, lng),
                        style = MonoStyle.copy(fontSize = 12.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SETTINGS_LOCATION_PRESETS.forEach { preset ->
                        val isMatch = kotlin.math.abs(lat - preset.lat) < 0.01 &&
                            kotlin.math.abs(lng - preset.lng) < 0.01
                        BentoSelectableOptionPill(
                            label = preset.name,
                            selected = isMatch,
                            onClick = { onUpdate(enabled, preset.lat, preset.lng) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            PrimaryPillButton(
                text = "在地图中选点与搜索地名",
                icon = PermIcons.LocationPin,
                onClick = onOpenMapPicker,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 5. Anti-Shake Mode Sheet
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsMotionSheet(
    precisionOnly: Boolean,
    onSelect: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "防摇一摇方式",
                style = MaterialTheme.typography.titleLarge,
                color = PermPalette.textPrimary(isDark),
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            BentoCard(
                onClick = { onSelect(false) },
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "通用静音（推荐）",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "无需在框架中逐个勾选应用，通过系统 sensorservice 直接静音防摇一摇，支持 Shizuku 与 Root。",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                    if (!precisionOnly) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = PermIcons.Check,
                            contentDescription = "已选中",
                            tint = PermPalette.accent(isDark),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            BentoCard(
                onClick = { onSelect(true) },
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "精细过滤",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "仅精准拦截重力、加速度与陀螺仪，保留自动亮度与距离传感器（需在 LSPosed 中勾选目标应用）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                    if (precisionOnly) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = PermIcons.Check,
                            contentDescription = "已选中",
                            tint = PermPalette.accent(isDark),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 6. Undo History Sheet
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsUndoHistorySheet(
    entries: List<UndoEntry>,
    onUndo: (UndoEntry) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.76f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "变更记录与撤销",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark)
                )
                if (entries.isNotEmpty()) {
                    Text(
                        text = "清空",
                        style = MaterialTheme.typography.labelLarge,
                        color = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onClearAll)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyStatePanel(
                        icon = PermIcons.Reset,
                        title = "暂无变更记录",
                        subtitle = "每次修改权限、套用模板、调整伪装或防火墙后，这里都会保留可撤销快照。"
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        BentoCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = entry.summary,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = PermPalette.textPrimary(isDark),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = fmt.format(Date(entry.ts)),
                                        style = MonoStyle.copy(fontSize = 11.sp),
                                        color = PermPalette.textSecondary(isDark)
                                    )
                                }
                                SoftPill(
                                    text = "撤销",
                                    bg = PermPalette.accentSoft(isDark),
                                    textColor = accent,
                                    onClick = { onUndo(entry) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 7. Backup & Restore Sheet
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsBackupSheet(
    onExportJson: () -> String,
    onImportJson: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var importText by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "备份与恢复配置",
                style = MaterialTheme.typography.titleLarge,
                color = PermPalette.textPrimary(isDark),
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            BentoCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "导出当前规则",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = PermPalette.textPrimary(isDark)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "将所有应用规则、自定义模板、虚拟定位、伪装 ID 与网络规则导出为 JSON 并复制到剪贴板。",
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark)
                )
                Spacer(Modifier.height(10.dp))
                PrimaryPillButton(
                    text = "导出配置到剪贴板",
                    icon = PermIcons.Copy,
                    onClick = {
                        val exported = onExportJson()
                        copyToClipboard(context, "PermGuard Config", exported)
                        notice = "已复制完整配置 JSON（${exported.length} 字符）"
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (notice != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = notice!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                    )
                }
            }

            BentoCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "从 JSON 恢复",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = PermPalette.textPrimary(isDark)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    placeholder = { Text("在此粘贴备份的 JSON 内容") },
                    minLines = 3,
                    maxLines = 6,
                    textStyle = MonoStyle.copy(fontSize = 12.sp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryPillButton(
                        text = "从剪贴板粘贴",
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (clipText.isNotBlank()) {
                                importText = clipText
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryPillButton(
                        text = "导入配置",
                        icon = PermIcons.Import,
                        onClick = {
                            if (importText.isNotBlank()) {
                                onImportJson(importText)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun formatLocalDataSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 8. Personal Whitelist Manager Sheet
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsWhitelistSheet(
    apps: List<InstalledAppInfo>,
    initialWhitelist: Set<String>,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var searchQuery by remember { mutableStateOf("") }
    var onlyWhitelisted by remember { mutableStateOf(false) }
    var showSystem by remember { mutableStateOf(false) }
    val selectedMap = remember(initialWhitelist) {
        mutableStateMapOf<String, Boolean>().apply {
            initialWhitelist.forEach { put(it, true) }
        }
    }

    val selectedCount = selectedMap.count { it.value }
    val visibleApps = remember(apps, searchQuery, onlyWhitelisted, showSystem, selectedCount) {
        val q = searchQuery.trim().lowercase()
        apps.filter { app ->
            val isChecked = selectedMap[app.pkg] == true
            val matchScope = if (onlyWhitelisted) isChecked else (showSystem || !app.isSystem)
            val matchQuery = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.pkg.lowercase().contains(q)
            matchScope && matchQuery
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "取消",
                    style = MaterialTheme.typography.titleMedium,
                    color = PermPalette.textSecondary(isDark),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "个人白名单",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "已豁免 $selectedCount 款 · 一键加固自动跳过",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                val saveInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .liquidPressScale(saveInteraction)
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .clickable(
                            interactionSource = saveInteraction,
                            indication = ripple(color = Color.White),
                            onClick = {
                                onSave(selectedMap.filterValues { it }.keys.toSet())
                            }
                        )
                        .padding(horizontal = 15.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "保存",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                        color = Color.White
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            CleanSearchBar(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "搜索应用名或包名",
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuietChip(
                    label = "仅看已豁免 ($selectedCount)",
                    selected = onlyWhitelisted,
                    onClick = { onlyWhitelisted = !onlyWhitelisted }
                )
                QuietChip(
                    label = "含系统",
                    selected = showSystem,
                    onClick = { showSystem = !showSystem }
                )
                if (selectedCount > 0) {
                    QuietChip(
                        label = "清空豁免",
                        selected = false,
                        onClick = { selectedMap.clear() }
                    )
                }
            }

            if (visibleApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyStatePanel(
                        icon = PermIcons.ShieldCheck,
                        title = if (onlyWhitelisted) "暂未添加白名单应用" else "没有匹配的应用",
                        subtitle = if (onlyWhitelisted) "点按任意信任应用（如银行、输入法、健康工具）即可加入豁免列表。" else "请更换搜索关键词。"
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleApps, key = { it.pkg }) { app ->
                        val isChecked = selectedMap[app.pkg] == true
                        val isCore = remember(app.pkg) { PermCatalog.isFrameworkExcludedFromBulk(app.pkg) }
                        val shape = RoundedCornerShape(18.dp)
                        val borderColor = if (isChecked) accent else PermPalette.border(isDark)
                        val rowInteraction = remember(app.pkg) { MutableInteractionSource() }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidPressScale(rowInteraction)
                                .clip(shape)
                                .background(
                                    if (isChecked) PermPalette.accentSoft(isDark) else PermPalette.card(isDark),
                                    shape
                                )
                                .border(if (isChecked) 1.5.dp else 1.dp, borderColor, shape)
                                .clickable(
                                    interactionSource = rowInteraction,
                                    indication = ripple(color = accent),
                                    onClick = {
                                        if (isChecked) selectedMap.remove(app.pkg) else selectedMap[app.pkg] = true
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AppIconBadge(pkg = app.pkg, size = 36.dp)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PermPalette.textPrimary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isCore) {
                                        SoftPill(
                                            text = "默认跳过",
                                            bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                            textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                        )
                                    }
                                }
                                Text(
                                    text = app.pkg,
                                    style = MonoStyle.copy(fontSize = 11.sp),
                                    color = PermPalette.textSecondary(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isChecked) {
                                Icon(
                                    imageVector = PermIcons.Check,
                                    contentDescription = "已豁免",
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 9. Statistics Retention Period Sheet (7 / 14 / 30 days)
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsRetentionSheet(
    currentDays: Int,
    onSelectDays: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "统计保留周期",
                style = MaterialTheme.typography.titleLarge,
                color = PermPalette.textPrimary(isDark),
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            BentoCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    text = "选择本机行为统计数据的最长保存天数，过期记录将自动裁剪，保持轻量省空间。",
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark)
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(7, 14, 30).forEach { days ->
                        BentoSelectableOptionPill(
                            label = "$days 天",
                            selected = currentDays == days,
                            onClick = { onSelectDays(days) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
