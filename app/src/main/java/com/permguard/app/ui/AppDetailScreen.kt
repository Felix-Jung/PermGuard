package com.permguard.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.data.AppAnalyticsSnapshot
import com.permguard.app.data.PlaceInfo
import com.permguard.app.data.PlaceNameResolver
import com.permguard.app.data.StatsRange
import com.permguard.app.model.AppMetaInfo
import com.permguard.app.model.AppPermState
import com.permguard.app.model.InstalledAppInfo
import com.permguard.app.noir.AppAuditResult
import com.permguard.app.noir.Recommendation
import com.permguard.app.noir.RiskThresholds
import com.permguard.app.root.ScopeCheckState
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermCategory
import com.permguard.app.model.PermConfig
import com.permguard.app.model.PermEvent
import com.permguard.app.model.PermMode
import com.permguard.app.model.PermSpec
import com.permguard.app.model.PermTemplate
import com.permguard.app.root.CapabilitySnapshot
import com.permguard.app.xposed.SystemPolicyEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    pkg: String,
    appInfo: InstalledAppInfo?,
    appMeta: AppMetaInfo?,
    appAnalytics: AppAnalyticsSnapshot?,
    appStatsRange: StatsRange,
    appEvents: List<PermEvent>,
    appLabels: Map<String, String> = emptyMap(),
    capabilities: CapabilitySnapshot,
    config: PermConfig,
    appAudit: AppAuditResult? = null,
    isScanningAudit: Boolean = false,
    isLoading: Boolean,
    permStates: List<AppPermState>,
    templates: List<PermTemplate>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSetMode: (PermSpec, PermMode) -> Unit,
    onSetBulkMode: (List<PermSpec>, PermMode) -> Unit,
    onApplyTemplate: (PermTemplate) -> Unit,
    onResetApp: () -> Unit,
    onToggleFakeLocation: (Boolean) -> Unit,
    onToggleSpoofAndroidId: (Boolean) -> Unit,
    onSetCustomAndroidId: (String?) -> Unit = {},
    onSetNetworkRule: (blockWifi: Boolean, blockMobile: Boolean) -> Unit,
    onSetAppFrozen: (Boolean) -> Unit,
    onForceStopApp: () -> Unit,
    onSetAppStatsRange: (StatsRange) -> Unit,
    onGrantFakeIgnore: (PermSpec) -> Unit,
    onRevokeRuntimePerm: (PermSpec) -> Unit,
    onScanPrivacy: () -> Unit = {},
    onToggleTrackerBlock: (Boolean) -> Unit = {},
    onBlockTrackerDomains: (Collection<String>) -> Unit = {},
    onRemoveTrackerBlockedDomain: (String) -> Unit = {},
    onAddTrackerAllowedDomain: (String) -> Unit = {},
    onRemoveTrackerAllowedDomain: (String) -> Unit = {},
    xposedScope: com.permguard.app.root.XposedScopeStatus = com.permguard.app.root.XposedScopeStatus(),
    onAddToXposedScope: () -> Unit = {},
    onApplyRecommendation: (Recommendation) -> Unit = {},
    onViewAppLogs: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val appLabel = appInfo?.label ?: pkg

    var onlyDeclared by remember(pkg) { mutableStateOf(false) }
    var initializedDeclaredDefault by remember(pkg) { mutableStateOf(false) }
    var activePermState by remember(pkg) { mutableStateOf<AppPermState?>(null) }
    var showMoreSheet by remember(pkg) { mutableStateOf(false) }
    var showTemplateSheet by remember(pkg) { mutableStateOf(false) }
    var showBulkSheet by remember(pkg) { mutableStateOf(false) }
    var pendingBulkMode by remember(pkg) { mutableStateOf<PermMode?>(null) }
    var showResetConfirm by remember(pkg) { mutableStateOf(false) }
    var showDeviceIdSheet by remember(pkg) { mutableStateOf(false) }
    var showAppMetaExpanded by remember(pkg) { mutableStateOf(false) }
    var showPrivacyAuditSheet by remember(pkg) { mutableStateOf(false) }
    val trackerBlockedSet = config.trackerBlockedDomains[pkg].orEmpty()
    val trackerAllowedSet = config.trackerAllowedDomains[pkg].orEmpty()
    val isTrackerBlockEnabled = pkg in config.trackerBlockEnabledPackages && trackerBlockedSet.isNotEmpty()
    val xposedScopeState = xposedScope.stateFor(pkg)
    var detailTab by remember(pkg) { mutableIntStateOf(0) } // 0: 权限控制, 1: 行为统计
    var trendBlockedOnly by remember(pkg) { mutableStateOf(false) }
    var statsSubTab by remember(pkg) { mutableIntStateOf(0) } // 0: 分类, 1: 时间线
    var timelineFilter by remember(pkg) { mutableIntStateOf(0) } // 0: 全部, 1: 后台, 2: 已拦截
    val isFrozen = appInfo?.isDisabled == true

    val declaredCount = remember(permStates) { permStates.count { it.isDeclaredByApp } }
    val activeRuleCount = remember(permStates) { permStates.count { it.configuredMode != PermMode.DEFAULT } }

    LaunchedEffect(pkg, isLoading, declaredCount) {
        if (!isLoading && !initializedDeclaredDefault) {
            onlyDeclared = declaredCount > 0
            initializedDeclaredDefault = true
        }
    }

    val isFakeLocation = pkg in config.fakeLocationPackages
    val isSpoofAndroidId = pkg in config.spoofAndroidIdPackages
    val customAndroidId = config.customAndroidIds[pkg]?.takeIf { SystemPolicyEngine.isValidAndroidId(it) }
    val defaultDerivedAndroidId = remember(pkg) { SystemPolicyEngine.defaultFakeAndroidId(pkg) }
    val activeFakeAndroidId = customAndroidId ?: defaultDerivedAndroidId
    val isCustomAndroidId = customAndroidId != null
    val isWifiBlocked = config.isWifiBlocked(pkg)
    val isMobileBlocked = config.isMobileBlocked(pkg)

    val visibleOps = remember(permStates, onlyDeclared) {
        permStates.filter { state ->
            !onlyDeclared || state.isDeclaredByApp || state.configuredMode != PermMode.DEFAULT
        }
    }

    val groupedByCategory = remember(visibleOps) {
        PermCategory.entries.mapNotNull { cat ->
            val list = visibleOps.filter { it.spec.category == cat }
            if (list.isEmpty()) null else cat to list
        }
    }

    val context = LocalContext.current
    val resolvedPlace by produceState<PlaceInfo?>(
        initialValue = PlaceNameResolver.getCached(context, config.fakeLatitude, config.fakeLongitude),
        key1 = config.fakeLatitude,
        key2 = config.fakeLongitude
    ) {
        value = PlaceNameResolver.resolve(context, config.fakeLatitude, config.fakeLongitude)
    }
    val shortPlace = remember(resolvedPlace, config.fakeLocationName, config.fakeLatitude, config.fakeLongitude) {
        resolvedPlace?.shortName?.takeIf { it.isNotBlank() }
            ?: config.fakeLocationName.takeIf { it.isNotBlank() }
            ?: formatLocationShort(config.fakeLatitude, config.fakeLongitude)
    }
    val fakeLocSubtitle = when {
        isFakeLocation -> "正在模拟：$shortPlace"
        config.fakeLocationEnabled -> "全局模拟：$shortPlace"
        else -> "开启后使用预设位置"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar (Matches Screen 3 clean modal bar!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = PermIcons.Back,
                        contentDescription = "返回",
                        tint = PermPalette.textPrimary(isDark),
                        modifier = Modifier.size(21.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appLabel,
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pkg,
                        style = MonoStyle.copy(fontSize = 11.5.sp),
                        color = PermPalette.textSecondary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                SoftPill(
                    text = "更多",
                    bg = accent,
                    textColor = Color.White,
                    onClick = { showMoreSheet = true },
                    modifier = Modifier.padding(end = 6.dp)
                )
            }

            if (isLoading && permStates.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = accent)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. Compact Bento Hero Header Card + 4 Quick Action Pills
                    item(key = "hero") {
                        BentoCard(contentPadding = PaddingValues(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppIconBadge(pkg = pkg, size = 48.dp)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = appLabel,
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = PermPalette.textPrimary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (!appInfo?.versionName.isNullOrBlank()) {
                                            SoftPill(
                                                text = "v${appInfo.versionName}",
                                                bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                                textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                            )
                                        }
                                        SoftPill(
                                            text = if (activeRuleCount > 0) "已设 $activeRuleCount 项" else "未配置规则",
                                            bg = if (activeRuleCount > 0) PermPalette.accentSoft(isDark) else ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                            textColor = if (activeRuleCount > 0) accent else ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                        )
                                        if (isFrozen) {
                                            SoftPill(
                                                text = "已冻结",
                                                bg = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0),
                                                textColor = if (isDark) Color(0xFF93C5FD) else Color(0xFF334155)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            // 2x2 BentoSelectableOptionPill grid (Screen 3 style!)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    BentoSelectableOptionPill(
                                        label = "套用模板",
                                        selected = false,
                                        onClick = { showTemplateSheet = true },
                                        modifier = Modifier.weight(1f)
                                    )
                                    BentoSelectableOptionPill(
                                        label = "批量设置",
                                        selected = false,
                                        onClick = { showBulkSheet = true },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    BentoSelectableOptionPill(
                                        label = "查看记录",
                                        selected = false,
                                        onClick = onViewAppLogs,
                                        modifier = Modifier.weight(1f)
                                    )
                                    BentoSelectableOptionPill(
                                        label = "恢复默认",
                                        selected = false,
                                        onClick = { showResetConfirm = true },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (capabilities.canFreezeApps) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        BentoSelectableOptionPill(
                                            label = if (isFrozen) "解冻应用" else "冻结应用",
                                            selected = isFrozen,
                                            onClick = { onSetAppFrozen(!isFrozen) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        BentoSelectableOptionPill(
                                            label = "强行停止",
                                            selected = false,
                                            onClick = onForceStopApp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 1b. Prominent Top Segmented Switcher: 权限控制 | 行为统计
                    item(key = "detail_tab_switcher") {
                        DetailSectionSwitcher(
                            selectedTab = detailTab,
                            statsTotalCount = appAnalytics?.total ?: 0,
                            onSelectTab = { detailTab = it }
                        )
                    }

                    if (detailTab == 0) {
                    // 2. 隐私伪装与网络 BentoCard
                    item(key = "spoofing") {
                        BentoCard(contentPadding = PaddingValues(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "隐私伪装与网络",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PermPalette.textPrimary(isDark)
                                )
                                SoftPill(
                                    text = "仅对本应用",
                                    bg = ModeColors.pillBgForAction("FAKE", isDark),
                                    textColor = ModeColors.pillTextForAction("FAKE", isDark)
                                )
                            }

                            Spacer(Modifier.height(10.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showDeviceIdSheet = true }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TintedIconBox(
                                    icon = PermIcons.Fingerprint,
                                    tint = ModeColors.pillTextForAction("FAKE", isDark),
                                    bg = ModeColors.pillBgForAction("FAKE", isDark),
                                    size = 34.dp,
                                    cornerRadius = 10.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "伪装设备 ID",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                                            color = PermPalette.textPrimary(isDark)
                                        )
                                        if (isSpoofAndroidId) {
                                            SoftPill(
                                                text = if (isCustomAndroidId) "自定义" else "点击管理",
                                                bg = ModeColors.pillBgForAction("FAKE", isDark),
                                                textColor = ModeColors.pillTextForAction("FAKE", isDark)
                                            )
                                        }
                                        if (!capabilities.canSpoofAndroidId) {
                                            SoftPill(
                                                text = "需 Root",
                                                bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                                textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isSpoofAndroidId) {
                                            "ID: $activeFakeAndroidId"
                                        } else {
                                            "生成本应用专属假 Android ID · 点击自定义"
                                        },
                                        style = if (isSpoofAndroidId) {
                                            MonoStyle.copy(fontSize = 12.sp)
                                        } else {
                                            MaterialTheme.typography.bodySmall
                                        },
                                        color = if (isSpoofAndroidId) {
                                            ModeColors.pillTextForAction("FAKE", isDark)
                                        } else {
                                            PermPalette.textSecondary(isDark)
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IndigoSwitch(
                                    checked = isSpoofAndroidId,
                                    onCheckedChange = onToggleSpoofAndroidId
                                )
                            }

                            HairlineDivider(startIndent = 46.dp)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleFakeLocation(!isFakeLocation) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TintedIconBox(
                                    icon = PermIcons.LocationPin,
                                    tint = if (isFakeLocation || config.fakeLocationEnabled) {
                                        ModeColors.pillTextForAction("FAKE", isDark)
                                    } else {
                                        accent
                                    },
                                    bg = if (isFakeLocation || config.fakeLocationEnabled) {
                                        ModeColors.pillBgForAction("FAKE", isDark)
                                    } else {
                                        PermPalette.accentSoft(isDark)
                                    },
                                    size = 34.dp,
                                    cornerRadius = 10.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "返回虚拟定位",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                                            color = PermPalette.textPrimary(isDark)
                                        )
                                        if (!capabilities.canUseFakeLocation) {
                                            SoftPill(
                                                text = "需 Root",
                                                bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                                textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                            )
                                        }
                                    }
                                    Text(
                                        text = fakeLocSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isFakeLocation || config.fakeLocationEnabled) {
                                            ModeColors.pillTextForAction("FAKE", isDark)
                                        } else {
                                            PermPalette.textSecondary(isDark)
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IndigoSwitch(
                                    checked = isFakeLocation,
                                    onCheckedChange = onToggleFakeLocation
                                )
                            }

                            HairlineDivider(startIndent = 46.dp)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetNetworkRule(!isWifiBlocked, isMobileBlocked) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TintedIconBox(
                                    icon = PermIcons.ShieldAlert,
                                    tint = if (isWifiBlocked) {
                                        ModeColors.pillTextFor(PermMode.DENY, isDark)
                                    } else {
                                        accent
                                    },
                                    bg = if (isWifiBlocked) {
                                        ModeColors.pillBgFor(PermMode.DENY, isDark)
                                    } else {
                                        PermPalette.accentSoft(isDark)
                                    },
                                    size = 34.dp,
                                    cornerRadius = 10.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "禁止使用 Wi-Fi",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                                            color = PermPalette.textPrimary(isDark)
                                        )
                                        if (!capabilities.canUseFirewall) {
                                            SoftPill(
                                                text = "需 Root",
                                                bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                                textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "阻断本应用通过 Wi-Fi 联网",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PermPalette.textSecondary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IndigoSwitch(
                                    checked = isWifiBlocked,
                                    onCheckedChange = { checked -> onSetNetworkRule(checked, isMobileBlocked) }
                                )
                            }

                            HairlineDivider(startIndent = 46.dp)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetNetworkRule(isWifiBlocked, !isMobileBlocked) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TintedIconBox(
                                    icon = PermIcons.ActivityPulse,
                                    tint = if (isMobileBlocked) {
                                        ModeColors.pillTextFor(PermMode.DENY, isDark)
                                    } else {
                                        accent
                                    },
                                    bg = if (isMobileBlocked) {
                                        ModeColors.pillBgFor(PermMode.DENY, isDark)
                                    } else {
                                        PermPalette.accentSoft(isDark)
                                    },
                                    size = 34.dp,
                                    cornerRadius = 10.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "禁止使用移动网络",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                                            color = PermPalette.textPrimary(isDark)
                                        )
                                        if (!capabilities.canUseFirewall) {
                                            SoftPill(
                                                text = "需 Root",
                                                bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                                textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "阻断本应用通过蜂窝流量联网",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PermPalette.textSecondary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IndigoSwitch(
                                    checked = isMobileBlocked,
                                    onCheckedChange = { checked -> onSetNetworkRule(isWifiBlocked, checked) }
                                )
                            }
                        }
                    }

                    // 2b. 隐私扫描 & 追踪域名拦截 (NOIR Engine + Tracker Blackhole)
                    item(key = "privacy_audit") {
                        BentoCard(contentPadding = PaddingValues(16.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        showPrivacyAuditSheet = true
                                        if (appAudit == null && !isScanningAudit) {
                                            onScanPrivacy()
                                        }
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TintedIconBox(
                                    icon = PermIcons.ShieldAlert,
                                    tint = if (isTrackerBlockEnabled) {
                                        PermPalette.successText(isDark)
                                    } else {
                                        ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                                    },
                                    bg = if (isTrackerBlockEnabled) {
                                        PermPalette.successContainer(isDark)
                                    } else {
                                        ModeColors.pillBgFor(PermMode.IGNORE, isDark)
                                    },
                                    size = 38.dp,
                                    cornerRadius = 11.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "隐私扫描 & 追踪域名",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PermPalette.textPrimary(isDark)
                                        )
                                        if (isTrackerBlockEnabled) {
                                            val canHook = capabilities.canUseSystemHooks
                                            SoftPill(
                                                text = when {
                                                    !canHook -> "需框架模块"
                                                    xposedScopeState == ScopeCheckState.IN_SCOPE -> "作用域就绪 ${trackerBlockedSet.size}"
                                                    xposedScopeState == ScopeCheckState.MISSING -> "未勾作用域"
                                                    else -> "已启用 ${trackerBlockedSet.size}"
                                                },
                                                bg = when {
                                                    !canHook -> PermPalette.warningContainer(isDark)
                                                    xposedScopeState == ScopeCheckState.IN_SCOPE -> PermPalette.successContainer(isDark)
                                                    xposedScopeState == ScopeCheckState.MISSING -> PermPalette.warningContainer(isDark)
                                                    else -> PermPalette.accentSoft(isDark)
                                                },
                                                textColor = when {
                                                    !canHook -> PermPalette.warningText(isDark)
                                                    xposedScopeState == ScopeCheckState.IN_SCOPE -> PermPalette.successText(isDark)
                                                    xposedScopeState == ScopeCheckState.MISSING -> PermPalette.warningText(isDark)
                                                    else -> accent
                                                }
                                            )
                                        } else if (appAudit != null) {
                                            val isHigh = appAudit.score >= RiskThresholds.HIGH_RISK_SCORE
                                            val isMed = appAudit.score >= RiskThresholds.MEDIUM_RISK_SCORE
                                            SoftPill(
                                                text = "${appAudit.score}分 · ${if (isHigh) "高风险" else if (isMed) "中风险" else "低风险"}",
                                                bg = when {
                                                    isHigh -> PermPalette.errorContainer(isDark)
                                                    isMed -> PermPalette.warningContainer(isDark)
                                                    else -> PermPalette.successContainer(isDark)
                                                },
                                                textColor = when {
                                                    isHigh -> PermPalette.errorText(isDark)
                                                    isMed -> PermPalette.warningText(isDark)
                                                    else -> PermPalette.successText(isDark)
                                                }
                                            )
                                        }
                                    }
                                    Text(
                                        text = when {
                                            isScanningAudit -> "正在静态分析 APK 中的追踪 SDK 与域名…"
                                            appAudit != null -> "发现 ${appAudit.trackerSdks.size} 个追踪 SDK · ${appAudit.trackerHosts.size} 个追踪域名"
                                            trackerBlockedSet.isNotEmpty() -> "已配置 ${trackerBlockedSet.size} 条黑洞规则 · 点此管理或扫描"
                                            else -> "扫描 APK 追踪 SDK/上报域名并配置实时黑洞拦截"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PermPalette.textSecondary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                SoftPill(
                                    text = if (isScanningAudit) "扫描中" else "打开 ›",
                                    bg = PermPalette.accentSoft(isDark),
                                    textColor = accent
                                )
                            }
                        }
                    }

                    // 2c. Collapsible 应用信息 Inspector BentoCard
                    if (appMeta != null) {
                        item(key = "app_meta") {
                            BentoCard(contentPadding = PaddingValues(16.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showAppMetaExpanded = !showAppMetaExpanded }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "应用信息",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PermPalette.textPrimary(isDark)
                                            )
                                            if (appMeta.isDebuggable) {
                                                SoftPill(
                                                    text = "可调试",
                                                    bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                                                    textColor = ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "目标 API ${appMeta.targetSdk} · ${formatApkSize(appMeta.apkSizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = PermPalette.textSecondary(isDark)
                                        )
                                    }
                                    SoftPill(
                                        text = if (showAppMetaExpanded) "收起 ▴" else "展开 ▾",
                                        bg = PermPalette.accentSoft(isDark),
                                        textColor = accent
                                    )
                                }

                                AnimatedVisibility(
                                    visible = showAppMetaExpanded,
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        HairlineDivider(startIndent = 0.dp)
                                        AppMetaRow("SDK 版本", "目标 API ${appMeta.targetSdk} / 最低 API ${appMeta.minSdk}")
                                        AppMetaRow("安装包大小", formatApkSize(appMeta.apkSizeBytes))
                                        if (appInfo != null && appInfo.uid > 0) {
                                            AppMetaRow("应用 UID", "${appInfo.uid}")
                                        }
                                        if (appMeta.lastUpdateTime > 0L) {
                                            val updatedText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                                                .format(Date(appMeta.lastUpdateTime))
                                            AppMetaRow("最近更新", updatedText)
                                        }
                                        AppMetaRow(
                                            "组件数量",
                                            "Activity ${appMeta.activityCount} · Service ${appMeta.serviceCount} · Receiver ${appMeta.receiverCount} · Provider ${appMeta.providerCount}"
                                        )
                                        if (appMeta.signingSha256.isNotBlank()) {
                                            InsetTile(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        cm.setPrimaryClip(ClipData.newPlainText("SHA-256", appMeta.signingSha256))
                                                        Toast.makeText(context, "已复制签名 SHA-256", Toast.LENGTH_SHORT).show()
                                                    },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                                            ) {
                                                Text(
                                                    text = "签名指纹 SHA-256（点击复制）",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = PermPalette.textSecondary(isDark)
                                                )
                                                Spacer(Modifier.height(3.dp))
                                                Text(
                                                    text = appMeta.signingSha256,
                                                    style = MonoStyle.copy(fontSize = 11.sp),
                                                    color = PermPalette.textPrimary(isDark),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Clean Pill Filter Toggle Row
                    item(key = "filter_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "权限明细",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = PermPalette.textPrimary(isDark)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                QuietChip(
                                    label = "仅看已申请 ($declaredCount)",
                                    selected = onlyDeclared,
                                    onClick = { onlyDeclared = true }
                                )
                                QuietChip(
                                    label = "全部 (${permStates.size})",
                                    selected = !onlyDeclared,
                                    onClick = { onlyDeclared = false }
                                )
                            }
                        }
                    }

                    // 4. Category-Grouped BentoCards
                    if (groupedByCategory.isEmpty()) {
                        item(key = "empty") {
                            EmptyStatePanel(
                                icon = PermIcons.Filter,
                                title = "此应用未申请敏感权限",
                                subtitle = "可切换至「全部 (${permStates.size})」配置应用列表、剪贴板或防摇一摇",
                                actionLabel = "查看全部权限",
                                onAction = { onlyDeclared = false }
                            )
                        }
                    } else {
                        groupedByCategory.forEach { (category, opsInCategory) ->
                            item(key = "cat_${category.name}") {
                                BentoCard(contentPadding = PaddingValues(16.dp)) {
                                    Text(
                                        text = category.label,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PermPalette.textSecondary(isDark)
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    opsInCategory.forEachIndexed { idx, item ->
                                        BentoPermissionRow(
                                            item = item,
                                            onClick = { activePermState = item }
                                        )
                                        if (idx < opsInCategory.lastIndex) {
                                            HairlineDivider(startIndent = 44.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    } else {
                        // TAB 1: Jiumi-Grade Per-App Behavior Analytics (行为统计)
                        val analytics = appAnalytics

                        item(key = "app_stats_range") {
                            StatsRangeSelector(
                                selected = appStatsRange,
                                onSelect = onSetAppStatsRange
                            )
                        }

                        // Summary BentoCard
                        item(key = "app_stats_summary") {
                            val totalCount = analytics?.total ?: 0
                            val bgCount = analytics?.bgTotal ?: 0
                            val blockedCount = analytics?.blockedTotal ?: 0
                            val fgCount = analytics?.fgTotal ?: 0
                            val avgBucket = analytics?.avgPerBucket ?: 0f
                            val peakBucket = analytics?.peakBucket ?: 0
                            val unitLabel = if (appStatsRange == StatsRange.TODAY_24H) "小时" else "天"

                            BentoCard(contentPadding = PaddingValues(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "行为概览",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PermPalette.textPrimary(isDark)
                                    )
                                    Text(
                                        text = "均值 ${String.format(Locale.US, "%.1f", avgBucket)}/$unitLabel · 峰值 $peakBucket",
                                        style = MonoStyle.copy(fontSize = 11.5.sp),
                                        color = PermPalette.textSecondary(isDark)
                                    )
                                }

                                Spacer(Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AppStatMetricTile(
                                        label = "行为总计",
                                        value = "$totalCount",
                                        valueColor = PermPalette.textPrimary(isDark),
                                        modifier = Modifier.weight(1f)
                                    )
                                    AppStatMetricTile(
                                        label = "后台触发",
                                        value = "$bgCount",
                                        valueColor = if (bgCount > 0) {
                                            ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                                        } else {
                                            PermPalette.textPrimary(isDark)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    AppStatMetricTile(
                                        label = "拦截/拒绝",
                                        value = "$blockedCount",
                                        valueColor = if (blockedCount > 0) {
                                            ModeColors.pillTextFor(PermMode.DENY, isDark)
                                        } else {
                                            PermPalette.textPrimary(isDark)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Spacer(Modifier.height(12.dp))
                                ForegroundBackgroundRatioBar(
                                    fgCount = fgCount,
                                    bgCount = bgCount
                                )

                                val findings = analytics?.attentionFindings.orEmpty()
                                if (findings.isNotEmpty()) {
                                    Spacer(Modifier.height(12.dp))
                                    HairlineDivider(startIndent = 0.dp)
                                    Spacer(Modifier.height(10.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        findings.forEach { finding ->
                                            AttentionFindingPill(
                                                finding = finding,
                                                onClick = {
                                                    val normOp = PermCatalog.normalizeOpName(finding.op)
                                                    val match = permStates.firstOrNull { it.spec.op == normOp }
                                                    if (match != null) {
                                                        activePermState = match
                                                    } else {
                                                        detailTab = 0
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    findings.take(3).forEach { finding ->
                                        Text(
                                            text = "· ${finding.message}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = PermPalette.textSecondary(isDark),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // Trend BentoCard
                        item(key = "app_stats_trend") {
                            val trendTitle = when (appStatsRange) {
                                StatsRange.TODAY_24H -> "24 小时趋势"
                                StatsRange.DAYS_7 -> "近 7 天趋势"
                                StatsRange.DAYS_30 -> "近 30 天趋势"
                            }
                            BentoCard(contentPadding = PaddingValues(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = trendTitle,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PermPalette.textPrimary(isDark)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SoftPill(
                                            text = "全部",
                                            bg = if (!trendBlockedOnly) PermPalette.accentSoft(isDark) else ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                            textColor = if (!trendBlockedOnly) accent else ModeColors.pillTextFor(PermMode.DEFAULT, isDark),
                                            onClick = { trendBlockedOnly = false }
                                        )
                                        SoftPill(
                                            text = "仅拦截",
                                            bg = if (trendBlockedOnly) ModeColors.pillBgFor(PermMode.DENY, isDark) else ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                            textColor = if (trendBlockedOnly) ModeColors.pillTextFor(PermMode.DENY, isDark) else ModeColors.pillTextFor(PermMode.DEFAULT, isDark),
                                            onClick = { trendBlockedOnly = true }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                ActivityTrendBarChart(
                                    buckets = analytics?.trend.orEmpty(),
                                    showBlockedOnly = trendBlockedOnly,
                                    height = 132.dp
                                )
                            }
                        }

                        // Sub-switcher: 分类 | 时间线
                        item(key = "app_stats_subtab") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BentoSelectableOptionPill(
                                    label = "按分类统计",
                                    selected = statsSubTab == 0,
                                    onClick = { statsSubTab = 0 },
                                    modifier = Modifier.weight(1f)
                                )
                                BentoSelectableOptionPill(
                                    label = "时间线 (${appEvents.size})",
                                    selected = statsSubTab == 1,
                                    onClick = { statsSubTab = 1 },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (statsSubTab == 0) {
                            item(key = "app_stats_categories") {
                                val categories = analytics?.categoryBreakdown.orEmpty()
                                if (categories.isEmpty()) {
                                    EmptyStatePanel(
                                        icon = PermIcons.ActivityPulse,
                                        title = "该时段暂无权限行为记录",
                                        subtitle = "可切换上方时间范围，或在运行该应用后回来查看"
                                    )
                                } else {
                                    BentoCard(contentPadding = PaddingValues(16.dp)) {
                                        Text(
                                            text = "权限分类分布（点击条目调整策略）",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PermPalette.textSecondary(isDark)
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        CategoryBreakdownList(
                                            items = categories,
                                            onClickOp = { op ->
                                                val normOp = PermCatalog.normalizeOpName(op)
                                                val match = permStates.firstOrNull { it.spec.op == normOp }
                                                if (match != null) {
                                                    activePermState = match
                                                } else {
                                                    detailTab = 0
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            val bgEventsCount = appEvents.count { it.isBackground }
                            val blockedEventsCount = appEvents.count { it.isBlocked || it.isFaked }
                            val filteredTimeline = appEvents.filter { ev ->
                                when (timelineFilter) {
                                    1 -> ev.isBackground
                                    2 -> ev.isBlocked || ev.isFaked
                                    else -> true
                                }
                            }

                            item(key = "app_timeline_filters") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    QuietChip(
                                        label = "全部 (${appEvents.size})",
                                        selected = timelineFilter == 0,
                                        onClick = { timelineFilter = 0 }
                                    )
                                    QuietChip(
                                        label = "后台 ($bgEventsCount)",
                                        selected = timelineFilter == 1,
                                        onClick = { timelineFilter = 1 }
                                    )
                                    QuietChip(
                                        label = "已拦截 ($blockedEventsCount)",
                                        selected = timelineFilter == 2,
                                        onClick = { timelineFilter = 2 }
                                    )
                                }
                            }

                            if (filteredTimeline.isEmpty()) {
                                item(key = "app_timeline_empty") {
                                    EmptyStatePanel(
                                        icon = PermIcons.ActivityPulse,
                                        title = "暂无匹配的时间线记录",
                                        subtitle = "可切换筛选标签或稍后刷新查看最新访问"
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    filteredTimeline.take(80),
                                    key = { idx, ev -> "${idx}_${ev.ts}_${ev.op}_${ev.action}" }
                                ) { _, ev ->
                                    val opLabel = PermCatalog.labelForOp(ev.op)
                                    val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ev.ts))
                                    val actionBg = ModeColors.pillBgForAction(ev.action, isDark)
                                    val actionText = ModeColors.pillTextForAction(ev.action, isDark)
                                    val readableDetail = humanizeEventDetail(ev.op, ev.detail, appLabels, ev.action)
                                    val readableAction = humanizeActionResult(ev.action)
                                    BentoCard(
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                                        onClick = {
                                            val normOp = PermCatalog.normalizeOpName(ev.op)
                                            val match = permStates.firstOrNull { it.spec.op == normOp }
                                            if (match != null) {
                                                activePermState = match
                                            }
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            TintedIconBox(
                                                icon = PermIcons.iconForOp(ev.op),
                                                tint = actionText,
                                                bg = actionBg,
                                                size = 32.dp,
                                                cornerRadius = 9.dp
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = opLabel,
                                                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = PermPalette.textPrimary(isDark),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (ev.isBackground) {
                                                        SoftPill(
                                                            text = "后台",
                                                            bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                                                            textColor = ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = if (readableDetail.isNotBlank()) "$timeStr · $readableDetail" else timeStr,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = PermPalette.textSecondary(isDark),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                SoftPill(
                                                    text = readableAction,
                                                    bg = actionBg,
                                                    textColor = actionText
                                                )
                                                if (ev.count > 1) {
                                                    SoftPill(
                                                        text = "×${ev.count}",
                                                        bg = PermPalette.cardHigh(isDark),
                                                        textColor = PermPalette.textPrimary(isDark)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "nav_spacer") {
                        Spacer(Modifier.navigationBarsPadding().height(12.dp))
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) { data ->
            Snackbar(
                shape = RoundedCornerShape(14.dp),
                containerColor = if (isDark) PermPalette.ElevatedCardHigh else PermPalette.TextPrimaryLight,
                contentColor = if (isDark) PermPalette.TextPrimaryDark else PermPalette.CeramicSurface
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    // ModeOptionSheet when tapping ANY permission row
    val currentItem = activePermState
    if (currentItem != null) {
        val isDenyConflict = currentItem.runtimeGranted == true && currentItem.configuredMode == PermMode.DENY
        val runtimeNote = when {
            isDenyConflict ->
                "检测到冲突：系统设置仍为「允许」（可能被小米/HyperOS 拦住了自动撤回，或你在系统里重新允许了）。可点下方按钮再次撤回。"
            currentItem.runtimeGranted == false -> "系统状态：未授权（应用请求时会先弹窗询问你）"
            currentItem.runtimeGranted == true -> "系统状态：已授权"
            else -> null
        }
        val extraLabel = when {
            isDenyConflict -> "再次撤回系统授权"
            currentItem.runtimeGranted == true -> "撤回系统授权"
            currentItem.runtimeGranted == false -> "直接假授权（免弹窗返空）"
            else -> null
        }
        ModeOptionSheet(
            title = currentItem.spec.label,
            subtitle = currentItem.spec.description,
            runtimeStatusText = runtimeNote,
            currentMode = currentItem.configuredMode,
            onSelectMode = { newMode -> onSetMode(currentItem.spec, newMode) },
            extraActionLabel = extraLabel,
            extraActionDestructive = currentItem.runtimeGranted == true,
            onExtraAction = when (currentItem.runtimeGranted) {
                true -> ({ onRevokeRuntimePerm(currentItem.spec) })
                false -> ({ onGrantFakeIgnore(currentItem.spec) })
                null -> null
            },
            onDismiss = { activePermState = null }
        )
    }

    // "更多" Action Sheet
    if (showMoreSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMoreSheet = false },
            sheetState = sheetState,
            containerColor = PermPalette.glassSheet(isDark),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f))
            }
        ) {
            EnableSheetWindowBlur()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GroupedSection {
                    SettingsRow(
                        title = "套用权限模板",
                        subtitle = "快速应用隐私收敛、严格隔离或防摇一摇模板",
                        showChevron = true,
                        onClick = {
                            showMoreSheet = false
                            showTemplateSheet = true
                        }
                    )
                    HairlineDivider()
                    SettingsRow(
                        title = "批量设置权限",
                        subtitle = "全部允许 / 全部仅前台 / 全部返回空 / 全部拒绝",
                        showChevron = true,
                        onClick = {
                            showMoreSheet = false
                            showBulkSheet = true
                        }
                    )
                    HairlineDivider()
                    SettingsRow(
                        title = "查看此应用记录",
                        subtitle = "筛选该应用的权限访问与拦截历史",
                        showChevron = true,
                        onClick = {
                            showMoreSheet = false
                            onViewAppLogs()
                        }
                    )
                    HairlineDivider()
                    SettingsRow(
                        title = if (isFrozen) "解冻应用" else "冻结应用",
                        subtitle = if (capabilities.canFreezeApps) {
                            if (isFrozen) "重新启用该应用，恢复图标与运行" else "停用应用且保留数据，彻底杜绝后台自启"
                        } else {
                            "需要 Root 或 Shizuku 权限"
                        },
                        showChevron = true,
                        onClick = {
                            showMoreSheet = false
                            onSetAppFrozen(!isFrozen)
                        }
                    )
                    HairlineDivider()
                    SettingsRow(
                        title = "强行停止",
                        subtitle = if (capabilities.canFreezeApps) {
                            "立即结束该应用全部进程与后台服务"
                        } else {
                            "需要 Root 或 Shizuku 权限"
                        },
                        showChevron = true,
                        onClick = {
                            showMoreSheet = false
                            onForceStopApp()
                        }
                    )
                }

                GroupedSection {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 50.dp)
                            .clickable {
                                showMoreSheet = false
                                showResetConfirm = true
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "恢复全部默认",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = ModeColors.pillTextFor(PermMode.DENY, isDark)
                        )
                    }
                }
            }
        }
    }

    // Template Picker Sheet
    if (showTemplateSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showTemplateSheet = false },
            sheetState = sheetState,
            containerColor = PermPalette.glassSheet(isDark),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f))
            }
        ) {
            EnableSheetWindowBlur()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "为「$appLabel」套用模板",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                GroupedSection {
                    templates.forEachIndexed { idx, tpl ->
                        SettingsRow(
                            title = tpl.name,
                            subtitle = tpl.description,
                            trailingText = "${tpl.rules.size} 项",
                            showChevron = true,
                            onClick = {
                                showTemplateSheet = false
                                onApplyTemplate(tpl)
                            }
                        )
                        if (idx < templates.lastIndex) HairlineDivider()
                    }
                }
            }
        }
    }

    // Bulk Mode Selection Sheet
    if (showBulkSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showBulkSheet = false },
            sheetState = sheetState,
            containerColor = PermPalette.glassSheet(isDark),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f))
            }
        ) {
            EnableSheetWindowBlur()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "批量设置权限",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "选择要统一应用到此应用的模式。",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                GroupedSection {
                    val modes = listOf(
                        Triple(PermMode.ALLOW, "全部允许", "本软件放行，未授权的运行时权限仍会先询问"),
                        Triple(PermMode.FOREGROUND, "全部仅前台", "退到后台自动拦截，未授权仍会弹窗"),
                        Triple(PermMode.IGNORE, "全部返回空", "静默给空数据不闪退，未授权仍会弹窗"),
                        Triple(PermMode.DENY, "全部拒绝", "彻底拒绝，并同步撤回已授予的系统权限")
                    )
                    modes.forEachIndexed { idx, (mode, title, desc) ->
                        SettingsRow(
                            title = title,
                            subtitle = desc,
                            showChevron = true,
                            onClick = {
                                showBulkSheet = false
                                pendingBulkMode = mode
                            }
                        )
                        if (idx < modes.lastIndex) HairlineDivider()
                    }
                }
            }
        }
    }

    // Bulk Mode Confirmation Dialog
    val bulkMode = pendingBulkMode
    if (bulkMode != null) {
        val hasFilteredSubset = visibleOps.isNotEmpty() && visibleOps.size < permStates.size
        val primaryTargets = if (hasFilteredSubset) visibleOps else permStates
        val denyNote = if (bulkMode == PermMode.DENY) {
            "已授权的运行时权限将同步撤回。"
        } else {
            "未授权的运行时权限不会自动点允许，仍会正常弹窗询问。"
        }

        AlertDialog(
            onDismissRequest = { pendingBulkMode = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text("批量设为「${bulkMode.label}」", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = if (hasFilteredSubset) {
                            "将对当前显示的 ${visibleOps.size} 项权限设为「${bulkMode.label}」。$denyNote"
                        } else {
                            "将对「$appLabel」的全部 ${permStates.size} 项权限设为「${bulkMode.label}」。$denyNote"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = PermPalette.textSecondary(isDark)
                    )
                    if (hasFilteredSubset) {
                        BentoSelectableOptionPill(
                            label = "对全部 ${permStates.size} 项权限生效",
                            selected = true,
                            onClick = {
                                pendingBulkMode = null
                                onSetBulkMode(permStates.map { it.spec }, bulkMode)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingBulkMode = null
                        onSetBulkMode(primaryTargets.map { it.spec }, bulkMode)
                    }
                ) {
                    Text(
                        text = if (hasFilteredSubset) "仅当前 ${visibleOps.size} 项" else "确认",
                        color = accent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBulkMode = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (showPrivacyAuditSheet) {
        PrivacyAuditSheet(
            pkg = pkg,
            appLabel = appLabel,
            audit = appAudit,
            isScanning = isScanningAudit,
            isEnabled = isTrackerBlockEnabled,
            canUseSystemHooks = capabilities.canUseSystemHooks,
            scopeState = xposedScopeState,
            scopeCliAvailable = xposedScope.cliAvailable,
            blockedDomains = trackerBlockedSet,
            allowedDomains = trackerAllowedSet,
            onRescan = onScanPrivacy,
            onToggleEnabled = onToggleTrackerBlock,
            onAddToScope = onAddToXposedScope,
            onApplyRecommendation = onApplyRecommendation,
            onBlockDomains = onBlockTrackerDomains,
            onRemoveBlocked = onRemoveTrackerBlockedDomain,
            onAddAllowed = onAddTrackerAllowedDomain,
            onRemoveAllowed = onRemoveTrackerAllowedDomain,
            onDismiss = { showPrivacyAuditSheet = false }
        )
    }

    // Per-App Custom Fake Android ID Sheet
    if (showDeviceIdSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var customInput by remember(pkg, showDeviceIdSheet) { mutableStateOf(activeFakeAndroidId) }
        val inputValid = SystemPolicyEngine.isValidAndroidId(customInput)
        val inputHasError = customInput.isNotEmpty() && !inputValid

        ModalBottomSheet(
            onDismissRequest = { showDeviceIdSheet = false },
            sheetState = sheetState,
            containerColor = PermPalette.glassSheet(isDark),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f))
            }
        ) {
            EnableSheetWindowBlur()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "伪装设备 ID",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "为「$appLabel」单独返回虚拟 Android ID，防止跨应用设备指纹追踪。",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                GroupedSection {
                    SettingsSwitchRow(
                        title = "启用伪装设备 ID",
                        subtitle = if (capabilities.canSpoofAndroidId) {
                            "开启后向本应用返回下方 16 位十六进制 ID"
                        } else {
                            "需要 Root + 系统框架模块才能生效"
                        },
                        checked = isSpoofAndroidId,
                        onCheckedChange = onToggleSpoofAndroidId
                    )
                }

                // Active ID Readout Tile
                InsetTile(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "当前伪装 ID",
                                style = MaterialTheme.typography.labelLarge,
                                color = PermPalette.textSecondary(isDark)
                            )
                            SoftPill(
                                text = if (isCustomAndroidId) "自定义" else "默认派生",
                                bg = ModeColors.pillBgForAction("FAKE", isDark),
                                textColor = ModeColors.pillTextForAction("FAKE", isDark)
                            )
                        }
                        SoftPill(
                            text = "复制",
                            bg = PermPalette.accentSoft(isDark),
                            textColor = accent,
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Android ID", activeFakeAndroidId))
                                Toast.makeText(context, "已复制伪装设备 ID", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = activeFakeAndroidId,
                        style = MonoStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1
                    )
                }

                // Quick Actions: Randomize / Restore Default
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BentoSelectableOptionPill(
                        label = "随机换新 ID",
                        selected = false,
                        onClick = {
                            val nextId = SystemPolicyEngine.randomAndroidId()
                            customInput = nextId
                            onSetCustomAndroidId(nextId)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    BentoSelectableOptionPill(
                        label = "恢复默认派生",
                        selected = !isCustomAndroidId,
                        onClick = {
                            customInput = defaultDerivedAndroidId
                            onSetCustomAndroidId(null)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Custom 16-Hex Input Card
                BentoCard(contentPadding = PaddingValues(14.dp)) {
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { raw ->
                            customInput = raw.trim().lowercase(Locale.US).take(16)
                        },
                        label = { Text("自定义 16 位十六进制 ID") },
                        textStyle = MonoStyle.copy(fontSize = 15.sp),
                        singleLine = true,
                        isError = inputHasError,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (inputHasError) {
                            "格式无效：需为 16 位十六进制字符 (0-9, a-f)，当前 ${customInput.length}/16"
                        } else {
                            "需为 16 位十六进制字符 (0-9, a-f) · 当前 ${customInput.length}/16"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (inputHasError) {
                            ModeColors.pillTextFor(PermMode.DENY, isDark)
                        } else {
                            PermPalette.textSecondary(isDark)
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryPillButton(
                        text = "保存自定义 ID",
                        onClick = {
                            if (inputValid) {
                                onSetCustomAndroidId(customInput)
                                showDeviceIdSheet = false
                            } else {
                                Toast.makeText(context, "请输入完整的 16 位十六进制字符", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            shape = RoundedCornerShape(20.dp),
            title = { Text("恢复全部默认？", fontWeight = FontWeight.Bold) },
            text = {
                Text("将清除对「$appLabel」设置的全部权限规则、禁网规则、追踪域名黑洞、虚拟定位与设备 ID 伪装。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onResetApp()
                    }
                ) {
                    Text(
                        text = "确认恢复",
                        color = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}
