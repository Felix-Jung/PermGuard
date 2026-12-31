package com.permguard.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.R
import com.permguard.app.data.PlaceInfo
import com.permguard.app.data.PlaceNameResolver
import com.permguard.app.data.UndoEntry
import com.permguard.app.model.InstalledAppInfo
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermMode
import com.permguard.app.model.PermTemplate
import com.permguard.app.root.ActiveBackend
import com.permguard.app.root.CapabilitySnapshot
import com.permguard.app.root.PrivilegeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private data class LocationPreset(
    val name: String,
    val lat: Double,
    val lng: Double
)

private val LOCATION_PRESETS = listOf(
    LocationPreset("北京", 39.9042, 116.4074),
    LocationPreset("上海", 31.2304, 121.4737),
    LocationPreset("东京", 35.6762, 139.6503),
    LocationPreset("纽约", 40.7128, -74.0060)
)

private val KNOWN_LOCATION_CITIES = listOf(
    LocationPreset("北京", 39.9042, 116.4074),
    LocationPreset("上海", 31.2304, 121.4737),
    LocationPreset("广州", 23.1291, 113.2644),
    LocationPreset("深圳", 22.5431, 114.0579),
    LocationPreset("杭州", 30.2741, 120.1551),
    LocationPreset("成都", 30.5728, 104.0668),
    LocationPreset("香港", 22.3193, 114.1694),
    LocationPreset("台北", 25.0330, 121.5654),
    LocationPreset("东京", 35.6762, 139.6503),
    LocationPreset("新加坡", 1.3521, 103.8198),
    LocationPreset("伦敦", 51.5074, -0.1278),
    LocationPreset("纽约", 40.7128, -74.0060),
    LocationPreset("旧金山", 37.7749, -122.4194)
)

private fun findNearbyCity(lat: Double, lng: Double): LocationPreset? {
    return KNOWN_LOCATION_CITIES.firstOrNull {
        abs(it.lat - lat) < 0.12 && abs(it.lng - lng) < 0.12
    }
}

internal fun formatLocationShort(lat: Double, lng: Double): String {
    val city = findNearbyCity(lat, lng)
    return city?.name ?: String.format(Locale.US, "%.2f, %.2f", lat, lng)
}

internal fun formatLocationDetail(lat: Double, lng: Double): String {
    val city = findNearbyCity(lat, lng)
    val coords = String.format(Locale.US, "%.4f, %.4f", lat, lng)
    return if (city != null) "${city.name} ($coords)" else coords
}

internal fun formatLocationLabel(lat: Double, lng: Double): String {
    val city = findNearbyCity(lat, lng)
    val coords = String.format(Locale.US, "%.2f, %.2f", lat, lng)
    return if (city != null) "${city.name} $coords" else coords
}

private fun formatShortClock(ts: Long): String {
    if (ts <= 0L) return "--:--"
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
}

private data class AppHardeningDiff(
    val app: InstalledAppInfo,
    val changes: List<Triple<String, PermMode, PermMode>>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(
    state: MainUiState,
    onRefresh: () -> Unit,
    onSyncNow: () -> Unit,
    onQuickHarden: () -> Unit,
    onApplyTemplateToPackages: (PermTemplate, List<String>) -> Unit,
    onToggleAutoNewApp: (Boolean, String) -> Unit,
    onToggleStrictBg: (Boolean) -> Unit,
    onToggleMotionPrecision: (Boolean) -> Unit,
    onUpdateFakeLocation: (Boolean, Double, Double) -> Unit,
    onToggleLogAll: (Boolean) -> Unit,
    onSetThemeMode: (String) -> Unit,
    onSetPrivilegeMode: (PrivilegeMode) -> Unit,
    onRequestRoot: () -> Unit,
    onRequestShizukuAuth: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onUndoChange: (UndoEntry) -> Unit,
    onClearUndoHistory: () -> Unit,
    onExportJson: () -> String,
    onImportJson: (String) -> Unit,
    onGoApps: () -> Unit,
    onGoLogs: () -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenGlobalNoir: () -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)

    var showDiagnosticsSheet by remember { mutableStateOf(false) }
    var showHardeningSheet by remember { mutableStateOf(false) }
    var showAutoProtectSheet by remember { mutableStateOf(false) }
    var showMotionSheet by remember { mutableStateOf(false) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var showMapPickerSheet by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var showPrivilegeModeSheet by remember { mutableStateOf(false) }
    var showUndoSheet by remember { mutableStateOf(false) }

    val caps = state.capabilities
    val hookActive = caps.hookActive
    val selectedPrivilegeMode = remember(state.config.privilegeMode) {
        PrivilegeMode.fromWire(state.config.privilegeMode)
    }
    val subsystems = remember {
        listOf(
            "appops" to "AppOps 权限核心",
            "applist" to "应用列表过滤",
            "clipboard" to "剪贴板拦截",
            "location" to "定位空返与伪装",
            "android_id" to "设备 ID 伪装"
        )
    }
    val activeHookCount = subsystems.count { (key, _) ->
        state.hookStatus.hooks[key]?.startsWith("ok", ignoreCase = true) == true
    }

    val heroTitle = when {
        caps.backend == ActiveBackend.ROOT && hookActive -> "系统框架防护运行中"
        caps.backend == ActiveBackend.ROOT -> "Root 模式运行中"
        caps.backend == ActiveBackend.SHIZUKU -> "Shizuku 免 Root 模式"
        else -> "基础只读模式"
    }
    val heroSubtitle = when {
        caps.backend == ActiveBackend.ROOT && hookActive -> "规则 1 秒热生效 · 零冗余低内存"
        caps.backend == ActiveBackend.ROOT -> "已在 Root 模式运行 · 勾选系统框架可解锁返回空、假定位与假 ID"
        caps.backend == ActiveBackend.SHIZUKU -> "AppOps 管控 / 冻结 / 通用防摇一摇已就绪"
        else -> "需要 Root 或 Shizuku 才能管控应用权限；授权后切回本应用自动刷新"
    }
    val heroModeBadge = when {
        caps.backend == ActiveBackend.ROOT && hookActive -> "Root · 系统框架"
        caps.backend == ActiveBackend.ROOT -> "Root 模式"
        caps.backend == ActiveBackend.SHIZUKU -> "Shizuku 免 Root"
        else -> "基础只读"
    }

    val activeTemplateName = remember(state.allTemplates, state.config.autoTemplateId) {
        state.allTemplates.firstOrNull { it.id == state.config.autoTemplateId }?.name ?: "隐私收敛"
    }
    val resolvedPlace by produceState<PlaceInfo?>(
        initialValue = PlaceNameResolver.getCached(context, state.config.fakeLatitude, state.config.fakeLongitude),
        key1 = state.config.fakeLatitude,
        key2 = state.config.fakeLongitude
    ) {
        value = PlaceNameResolver.resolve(context, state.config.fakeLatitude, state.config.fakeLongitude)
    }
    val shortPlace = remember(
        resolvedPlace,
        state.config.fakeLocationName,
        state.config.fakeLatitude,
        state.config.fakeLongitude
    ) {
        resolvedPlace?.shortName?.takeIf { it.isNotBlank() }
            ?: state.config.fakeLocationName.takeIf { it.isNotBlank() }
            ?: formatLocationShort(state.config.fakeLatitude, state.config.fakeLongitude)
    }
    val fakeLocationActive = state.config.fakeLocationEnabled || state.config.fakeLocationPackages.isNotEmpty()
    val unprotectedCount = remember(state.thirdPartyApps, state.managedPackages, state.config.whitelistPackages) {
        state.thirdPartyApps.count { app ->
            !PermCatalog.isFrameworkExcludedFromBulk(app.pkg) &&
                app.pkg !in state.config.whitelistPackages &&
                app.pkg !in state.managedPackages
        }
    }
    val recentBlocked = remember(state.events) {
        state.events.filter { it.isBlocked || it.isFaked }.take(3)
    }
    val scrollState = rememberScrollState()
    val scrimAlpha by animateFloatAsState(
        targetValue = if (scrollState.value > 0) 0.90f else 0f,
        animationSpec = tween(180),
        label = "overviewStatusScrim"
    )

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Top Brand Header (Real Full-Bleed App Launcher Logo + Breathing LiveStatusHaloPill)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color.Transparent,
                border = BorderStroke(0.9.dp, PermPalette.specularBorderBrush(isDark))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_logo),
                    contentDescription = "PermGuard",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = "PermGuard 轻权限",
                    fontSize = 20.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = PermPalette.textPrimary(isDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$activeHookCount/${subsystems.size} 引擎在线 · AppOps / 应用列表 / 传感器",
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val badgeText = when {
                caps.backend == ActiveBackend.ROOT && hookActive -> "已激活"
                caps.backend == ActiveBackend.ROOT -> "Root"
                caps.backend == ActiveBackend.SHIZUKU -> "Shizuku"
                else -> "基础模式"
            }
            val statusInteraction = remember { MutableInteractionSource() }
            LiveStatusHaloPill(
                text = badgeText,
                active = (caps.backend == ActiveBackend.ROOT && hookActive) || caps.backend == ActiveBackend.SHIZUKU,
                partial = caps.backend == ActiveBackend.ROOT && !hookActive,
                modifier = Modifier
                    .liquidPressScale(statusInteraction)
                    .clickable(
                        interactionSource = statusInteraction,
                        indication = null,
                        onClick = { showDiagnosticsSheet = true }
                    )
            )
        }

        // 2. Hero Bento Card wrapped in Sibling HeroAmbientGlowBox
        HeroAmbientGlowBox(modifier = Modifier.fillMaxWidth()) {
            BentoCard(contentPadding = PaddingValues(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(PermPalette.accentSoft(isDark))
                        .border(
                            width = 0.75.dp,
                            color = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(50)
                        )
                        .clickable { showPrivilegeModeSheet = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = PermIcons.ShieldCheck,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = heroModeBadge,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                }

                SoftPill(
                    text = "$activeHookCount/${subsystems.size} 模块",
                    bg = PermPalette.accentSoft(isDark),
                    textColor = accent,
                    onClick = { showDiagnosticsSheet = true }
                )
            }

            if (fakeLocationActive) {
                Spacer(Modifier.height(8.dp))
                SoftPill(
                    text = "模拟定位 · $shortPlace",
                    bg = ModeColors.pillBgForAction("FAKE", isDark),
                    textColor = ModeColors.pillTextForAction("FAKE", isDark),
                    leadingDot = true,
                    onClick = { showLocationSheet = true }
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = heroTitle,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = heroSubtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = PermPalette.textSecondary(isDark),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                AnimatedShieldEmblem(
                    active = hookActive && state.rootAvailable,
                    partial = !hookActive && state.rootAvailable,
                    size = 50.dp,
                    onClick = onSyncNow
                )
            }

            Spacer(Modifier.height(16.dp))

            // 2-Column Inner Inset Metric Tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InsetTile(
                    modifier = Modifier.weight(1f),
                    onClick = onGoApps,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "已管控应用",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark)
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "${state.managedAppCount}",
                            style = MonoStyle.copy(
                                fontSize = 28.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "款",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = PermPalette.textSecondary(isDark),
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }

                InsetTile(
                    modifier = Modifier.weight(1f),
                    onClick = onGoLogs,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "累计拦截",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark)
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "${state.blockedEventCount}",
                            style = MonoStyle.copy(
                                fontSize = 28.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "次",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = PermPalette.textSecondary(isDark),
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }
            }
            }
        }

        // 3. Dual Pill CTA Row (Actionable auth setup when unprivileged; Hardening + Diagnostics when active)
        if (!caps.canManageAppOps) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PrimaryPillButton(
                        text = if (state.isRequestingAuth) "正在请求 Root…" else "请求 Root 授权",
                        icon = PermIcons.ShieldCheck,
                        onClick = onRequestRoot,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryPillButton(
                        text = if (caps.shizukuRunning) "授权 Shizuku" else "连接 Shizuku",
                        icon = PermIcons.Bolt,
                        onClick = {
                            if (caps.shizukuRunning) {
                                onRequestShizukuAuth()
                            } else {
                                openShizukuOrGuide(context)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "查看配置引导 ›",
                        style = MaterialTheme.typography.labelLarge,
                        color = accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenOnboarding)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrimaryPillButton(
                    text = "一键隐私加固",
                    icon = PermIcons.ShieldCheck,
                    onClick = { showHardeningSheet = true },
                    modifier = Modifier.weight(1f)
                )
                SecondaryPillButton(
                    text = "引擎诊断",
                    icon = PermIcons.Tune,
                    onClick = { showDiagnosticsSheet = true },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 4. Card 2 — 防护能力与策略 (Matches Screen 1/6 系统保活与权限)
        val allShieldsReady = state.config.autoApplyNewApps && state.config.strictBackgroundMode
        BentoCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "防护能力与策略",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = PermPalette.textPrimary(isDark)
                )
                SoftPill(
                    text = if (allShieldsReady) "全部就绪" else "可开启自动防护",
                    bg = ModeColors.pillBgFor(if (allShieldsReady) PermMode.ALLOW else PermMode.IGNORE, isDark),
                    textColor = ModeColors.pillTextFor(if (allShieldsReady) PermMode.ALLOW else PermMode.IGNORE, isDark)
                )
            }

            Spacer(Modifier.height(12.dp))

            // Row 1: 新装应用自动防护
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showAutoProtectSheet = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconBox(
                    icon = PermIcons.ShieldCheck,
                    tint = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                    bg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                    size = 34.dp,
                    cornerRadius = 10.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "新装应用自动防护",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "当前模板：$activeTemplateName",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.config.autoApplyNewApps) {
                    SoftPill(
                        text = "已开启",
                        bg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                        textColor = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                        onClick = { showAutoProtectSheet = true }
                    )
                } else {
                    SoftPill(
                        text = "去开启",
                        bg = PermPalette.darkInkPill(isDark),
                        textColor = Color.White,
                        onClick = { onToggleAutoNewApp(true, state.config.autoTemplateId) }
                    )
                }
            }

            HairlineDivider(startIndent = 46.dp)

            // Row 2: 防摇一摇拦截
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showMotionSheet = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconBox(
                    icon = PermIcons.MotionSensor,
                    tint = accent,
                    bg = PermPalette.accentSoft(isDark),
                    size = 34.dp,
                    cornerRadius = 10.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "防摇一摇拦截",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1
                    )
                    Text(
                        text = "拦截开屏摇一摇运动传感器",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SoftPill(
                    text = if (state.config.motionSensorPrecisionOnly) "精细过滤" else "通用静音",
                    bg = PermPalette.accentSoft(isDark),
                    textColor = accent,
                    onClick = { showMotionSheet = true }
                )
            }

            HairlineDivider(startIndent = 46.dp)

            // Row 3: 虚拟定位
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showLocationSheet = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconBox(
                    icon = PermIcons.LocationPin,
                    tint = ModeColors.pillTextForAction("FAKE", isDark),
                    bg = ModeColors.pillBgForAction("FAKE", isDark),
                    size = 34.dp,
                    cornerRadius = 10.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "虚拟定位",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1
                    )
                    Text(
                        text = when {
                            state.config.fakeLocationEnabled -> "全局模拟中"
                            state.config.fakeLocationPackages.isNotEmpty() ->
                                "${state.config.fakeLocationPackages.size} 款应用模拟中"
                            else -> "点击设置模拟位置"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SoftPill(
                    text = if (fakeLocationActive) shortPlace else "未开启",
                    bg = if (fakeLocationActive) {
                        ModeColors.pillBgForAction("FAKE", isDark)
                    } else {
                        ModeColors.pillBgFor(PermMode.DEFAULT, isDark)
                    },
                    textColor = if (fakeLocationActive) {
                        ModeColors.pillTextForAction("FAKE", isDark)
                    } else {
                        ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                    },
                    leadingDot = fakeLocationActive,
                    onClick = { showLocationSheet = true }
                )
            }

            HairlineDivider(startIndent = 46.dp)

            // Row 4: 切后台自动防偷窥
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleStrictBg(!state.config.strictBackgroundMode) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconBox(
                    icon = PermIcons.EyeOff,
                    tint = ModeColors.pillTextFor(PermMode.IGNORE, isDark),
                    bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                    size = 34.dp,
                    cornerRadius = 10.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "切后台自动防偷窥",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1
                    )
                    Text(
                        text = "后台拦截剪贴板/定位/相机/麦克风",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IndigoSwitch(
                    checked = state.config.strictBackgroundMode,
                    onCheckedChange = onToggleStrictBg
                )
            }

            HairlineDivider(startIndent = 46.dp)

            // Row 5: 全机隐私扫描（NOIR）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenGlobalNoir() }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconBox(
                    icon = PermIcons.ShieldAlert,
                    tint = if ((state.noirSummary?.highRiskCount ?: 0) > 0) {
                        PermPalette.errorText(isDark)
                    } else {
                        accent
                    },
                    bg = if ((state.noirSummary?.highRiskCount ?: 0) > 0) {
                        PermPalette.errorContainer(isDark)
                    } else {
                        PermPalette.accentSoft(isDark)
                    },
                    size = 34.dp,
                    cornerRadius = 10.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "全机隐私扫描（NOIR）",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1
                    )
                    Text(
                        text = when {
                            state.noirScanning && state.noirProgress != null ->
                                "正在扫描 ${state.noirProgress.current}/${state.noirProgress.total}…"
                            state.noirSummary != null ->
                                "发现 ${state.noirSummary.highRiskCount} 款高风险 · ${state.noirSummary.uniqueTrackerDomains.size} 个追踪域名"
                            else -> "离线扫描全机追踪 SDK、域名并一键拦截"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SoftPill(
                    text = if (state.noirScanning) "扫描中" else if (state.noirSummary != null) "查看 ›" else "去扫描",
                    bg = PermPalette.accentSoft(isDark),
                    textColor = accent
                )
            }
        }

        // 5. Card 3 — 最近拦截 (Matches Screen 1/6 最近转发)
        BentoCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "最近拦截",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = PermPalette.textPrimary(isDark)
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onGoLogs)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "全部记录",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                        color = accent
                    )
                    Icon(
                        imageVector = PermIcons.ChevronRight,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (recentBlocked.isEmpty()) {
                InsetTile(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = if (state.managedAppCount == 0 && unprotectedCount > 0) {
                        { showHardeningSheet = true }
                    } else {
                        onGoLogs
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (state.managedAppCount == 0 && unprotectedCount > 0) {
                                "为第三方应用一键套用「隐私收敛」"
                            } else {
                                "近期运行平稳，暂无新的敏感拦截记录"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = PermPalette.textSecondary(isDark),
                            modifier = Modifier.weight(1f)
                        )
                        if (state.managedAppCount == 0 && unprotectedCount > 0) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "立即配置 ›",
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                                color = accent
                            )
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    recentBlocked.forEachIndexed { idx, ev ->
                        val label = state.appLabels[ev.pkg] ?: ev.pkg
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenApp(ev.pkg) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppIconBadge(pkg = ev.pkg, size = 34.dp)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = PermPalette.textPrimary(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = PermCatalog.labelForOp(ev.op),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PermPalette.textSecondary(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = formatShortClock(ev.ts),
                                    style = MonoStyle.copy(fontSize = 11.5.sp),
                                    color = PermPalette.textSecondary(isDark)
                                )
                                SoftPill(
                                    text = ModeColors.labelForAction(ev.action),
                                    bg = ModeColors.pillBgForAction(ev.action, isDark),
                                    textColor = ModeColors.pillTextForAction(ev.action, isDark)
                                )
                            }
                        }
                        if (idx < recentBlocked.lastIndex) {
                            HairlineDivider(startIndent = 44.dp)
                        }
                    }
                }
            }
        }

        // Floating PorcelainBottomDock clearance
        Spacer(Modifier.navigationBarsPadding().height(104.dp))
    }

    if (scrimAlpha > 0.01f) {
        val scrimBase = PermPalette.bg(isDark)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            scrimBase.copy(alpha = scrimAlpha),
                            scrimBase.copy(alpha = scrimAlpha * 0.72f),
                            Color.Transparent
                        )
                    )
                )
                .statusBarsPadding()
                .height(16.dp)
        )
    }
    }

    // Sheet 1: Engine Diagnostics + Quick Harden
    if (showDiagnosticsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showDiagnosticsSheet = false },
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = heroTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = when {
                            hookActive -> "系统框架 PID ${state.hookStatus.pid} · Android API ${state.hookStatus.sdkInt} · 无需逐个勾选应用"
                            state.rootAvailable -> "请在 Vector / LSPosed 仅勾选「系统框架 (android)」并重启解锁全部引擎"
                            else -> "请在 KernelSU / Magisk 中授予本应用 Root 权限"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                GroupedSection(title = "系统模块状态") {
                    subsystems.forEachIndexed { idx, (key, label) ->
                        val raw = state.hookStatus.hooks[key]
                        val ok = raw?.startsWith("ok", ignoreCase = true) == true
                        SettingsRow(
                            title = label,
                            trailingText = if (ok) "已启用" else "未接入",
                            trailingColor = if (ok) {
                                ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                            } else {
                                PermPalette.textSecondary(isDark)
                            }
                        )
                        if (idx < subsystems.lastIndex) HairlineDivider()
                    }
                }

                GroupedSection {
                    if (unprotectedCount > 0 && state.thirdPartyAppCount > 0) {
                        SettingsRow(
                            title = "预览并一键加固第三方应用",
                            subtitle = "当前有 $unprotectedCount 款未配置应用（先看差异再确认）",
                            trailingText = "预览",
                            trailingColor = accent,
                            onClick = {
                                showDiagnosticsSheet = false
                                showHardeningSheet = true
                            }
                        )
                        HairlineDivider()
                    }
                    SettingsRow(
                        title = "刷新引擎状态",
                        trailingColor = accent,
                        onClick = {
                            showDiagnosticsSheet = false
                            onRefresh()
                        }
                    )
                }

                SecondaryPillButton(
                    text = "手动强制同步规则",
                    icon = PermIcons.Sync,
                    onClick = {
                        showDiagnosticsSheet = false
                        onSyncNow()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // Sheet 1b: Interactive One-Tap Privacy Hardening Diff Preview Sheet
    if (showHardeningSheet) {
        HardeningPreviewSheet(
            state = state,
            onApply = { template, pkgs ->
                showHardeningSheet = false
                onApplyTemplateToPackages(template, pkgs)
            },
            onDismiss = { showHardeningSheet = false }
        )
    }

    // Sheet 2: Auto-Protect Toggle + Default Template Picker
    if (showAutoProtectSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAutoProtectSheet = false },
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
                    text = "新装应用自动防护",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                GroupedSection {
                    SettingsSwitchRow(
                        title = "开启自动防护",
                        subtitle = "安装新第三方应用自动套用下方模板，不替你提前点允许",
                        checked = state.config.autoApplyNewApps,
                        onCheckedChange = { enabled ->
                            onToggleAutoNewApp(enabled, state.config.autoTemplateId)
                        }
                    )
                }

                GroupedSection(title = "选择新装默认模板") {
                    state.allTemplates.forEachIndexed { idx, tpl ->
                        val selected = tpl.id == state.config.autoTemplateId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onToggleAutoNewApp(true, tpl.id)
                                    showAutoProtectSheet = false
                                }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tpl.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (selected) accent else PermPalette.textPrimary(isDark)
                                )
                                Text(
                                    text = "${tpl.rules.size} 项规则 · ${tpl.description}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PermPalette.textSecondary(isDark),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = PermIcons.Check,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        if (idx < state.allTemplates.lastIndex) HairlineDivider()
                    }
                }
            }
        }
    }

    // Sheet 3: Anti-Shake Motion Mode Picker
    if (showMotionSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMotionSheet = false },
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
                        text = "防摇一摇拦截方式",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "决定禁掉「重力与运动传感器」时的生效方式。",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                GroupedSection {
                    val options = listOf(
                        Triple(
                            false,
                            "通用静音（推荐）",
                            "不用在框架里勾选应用，通过系统直接静音该应用传感器，开屏摇一摇即刻失效"
                        ),
                        Triple(
                            true,
                            "精细过滤",
                            "仅拦重力、加速度和陀螺仪，保留自动亮度与听筒感应（需在 Vector / LSPosed 勾选目标应用）"
                        )
                    )
                    options.forEachIndexed { idx, (precision, title, desc) ->
                        val selected = state.config.motionSensorPrecisionOnly == precision
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onToggleMotionPrecision(precision)
                                    showMotionSheet = false
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (selected) accent else PermPalette.textPrimary(isDark)
                                )
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PermPalette.textSecondary(isDark)
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = PermIcons.Check,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        if (idx == 0) HairlineDivider()
                    }
                }
            }
        }
    }

    // Sheet 4: Virtual Location Config
    if (showLocationSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var latInput by remember(state.config.fakeLatitude) {
            mutableStateOf(String.format(Locale.US, "%.4f", state.config.fakeLatitude))
        }
        var lngInput by remember(state.config.fakeLongitude) {
            mutableStateOf(String.format(Locale.US, "%.4f", state.config.fakeLongitude))
        }
        var parseError by remember { mutableStateOf<String?>(null) }

        ModalBottomSheet(
            onDismissRequest = { showLocationSheet = false },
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "虚拟定位坐标",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "在具体应用详情页打开「返回虚拟定位」后，该应用将读取此处设定的假坐标。",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                if (!caps.canUseFakeLocation) {
                    InsetTile(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "虚拟定位拦截需要 Root + 系统框架模块；当前模式（${caps.backend.label}）下仅保存预设坐标。",
                            style = MaterialTheme.typography.bodySmall,
                            color = ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                        )
                    }
                }

                if (fakeLocationActive) {
                    InsetTile(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TintedIconBox(
                                icon = PermIcons.LocationPin,
                                tint = ModeColors.pillTextForAction("FAKE", isDark),
                                bg = ModeColors.pillBgForAction("FAKE", isDark),
                                size = 36.dp,
                                cornerRadius = 10.dp
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "当前模拟位置",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ModeColors.pillTextForAction("FAKE", isDark)
                                    )
                                    SoftPill(
                                        text = if (state.config.fakeLocationEnabled) {
                                            "全局生效"
                                        } else {
                                            "${state.config.fakeLocationPackages.size} 款应用生效"
                                        },
                                        bg = ModeColors.pillBgForAction("FAKE", isDark),
                                        textColor = ModeColors.pillTextForAction("FAKE", isDark)
                                    )
                                }
                                Text(
                                    text = resolvedPlace?.fullAddress?.takeIf { it.isNotBlank() } ?: shortPlace,
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = PermPalette.textPrimary(isDark),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "WGS-84  %.5f, %.5f",
                                        state.config.fakeLatitude,
                                        state.config.fakeLongitude
                                    ),
                                    style = MonoStyle.copy(fontSize = 11.5.sp),
                                    color = PermPalette.textSecondary(isDark).copy(alpha = 0.78f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                GroupedSection {
                    SettingsSwitchRow(
                        title = "启用全局虚拟坐标",
                        subtitle = "关闭时仅对单独开启「返回虚拟定位」的应用生效",
                        checked = state.config.fakeLocationEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateFakeLocation(enabled, state.config.fakeLatitude, state.config.fakeLongitude)
                        }
                    )
                }

                PrimaryPillButton(
                    text = "在地图上自由选点",
                    icon = PermIcons.LocationPin,
                    onClick = {
                        showLocationSheet = false
                        showMapPickerSheet = true
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                BentoCard(contentPadding = PaddingValues(14.dp)) {
                    Text(
                        text = "常用城市",
                        style = MaterialTheme.typography.labelLarge,
                        color = PermPalette.textSecondary(isDark)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LOCATION_PRESETS.forEach { preset ->
                            val selected = abs(state.config.fakeLatitude - preset.lat) < 0.01 &&
                                abs(state.config.fakeLongitude - preset.lng) < 0.01
                            BentoSelectableOptionPill(
                                label = preset.name,
                                selected = selected,
                                onClick = {
                                    latInput = String.format(Locale.US, "%.4f", preset.lat)
                                    lngInput = String.format(Locale.US, "%.4f", preset.lng)
                                    onUpdateFakeLocation(true, preset.lat, preset.lng)
                                    showLocationSheet = false
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = latInput,
                            onValueChange = { latInput = it; parseError = null },
                            label = { Text("纬度") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = lngInput,
                            onValueChange = { lngInput = it; parseError = null },
                            label = { Text("经度") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (parseError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = parseError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = ModeColors.pillTextFor(PermMode.DENY, isDark)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    PrimaryPillButton(
                        text = "保存自定义坐标",
                        onClick = {
                            val lat = latInput.trim().toDoubleOrNull()
                            val lng = lngInput.trim().toDoubleOrNull()
                            if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
                                parseError = "请输入有效的经纬度数字"
                            } else {
                                onUpdateFakeLocation(true, lat, lng)
                                showLocationSheet = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // Sheet 4b: Interactive Pure-Compose Slippy-Map Picker
    if (showMapPickerSheet) {
        MapPickerSheet(
            initialLat = state.config.fakeLatitude,
            initialLng = state.config.fakeLongitude,
            isGlobalFakeLocationEnabled = state.config.fakeLocationEnabled,
            onDismiss = { showMapPickerSheet = false },
            onConfirm = { lat, lng ->
                showMapPickerSheet = false
                onUpdateFakeLocation(true, lat, lng)
            }
        )
    }

    // Sheet 6: Privilege Mode & Capability Matrix Sheet
    if (showPrivilegeModeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPrivilegeModeSheet = false },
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
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "运行模式与权限引擎",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "当前生效后端：${caps.backend.label}${if (caps.hookActive) " + 系统框架模块" else ""}",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                // 2x2 Mode Selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BentoSelectableOptionPill(
                            label = PrivilegeMode.AUTO.label,
                            selected = selectedPrivilegeMode == PrivilegeMode.AUTO,
                            onClick = { onSetPrivilegeMode(PrivilegeMode.AUTO) },
                            modifier = Modifier.weight(1f)
                        )
                        BentoSelectableOptionPill(
                            label = PrivilegeMode.ROOT.label,
                            selected = selectedPrivilegeMode == PrivilegeMode.ROOT,
                            onClick = { onSetPrivilegeMode(PrivilegeMode.ROOT) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BentoSelectableOptionPill(
                            label = PrivilegeMode.SHIZUKU.label,
                            selected = selectedPrivilegeMode == PrivilegeMode.SHIZUKU,
                            onClick = { onSetPrivilegeMode(PrivilegeMode.SHIZUKU) },
                            modifier = Modifier.weight(1f)
                        )
                        BentoSelectableOptionPill(
                            label = PrivilegeMode.BASIC.label,
                            selected = selectedPrivilegeMode == PrivilegeMode.BASIC,
                            onClick = { onSetPrivilegeMode(PrivilegeMode.BASIC) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Live Shizuku Status Card
                InsetTile(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    caps.shizukuRunning && caps.shizukuAuthorized -> "Shizuku 已连接并授权"
                                    caps.shizukuRunning -> "Shizuku 运行中（待授权）"
                                    else -> "未检测到 Shizuku 服务"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = when {
                                    caps.shizukuRunning && caps.shizukuAuthorized ->
                                        "无 Root 也可直接控制 AppOps、冻结应用与通用防摇一摇"
                                    caps.shizukuRunning ->
                                        "点右侧按钮完成授权，即可免 Root 管控权限与冻结应用"
                                    else ->
                                        "如需免 Root 使用，请安装并启动 Shizuku 后再授权"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = PermPalette.textSecondary(isDark)
                            )
                        }
                        if (caps.shizukuRunning && !caps.shizukuAuthorized) {
                            SoftPill(
                                text = "授权 Shizuku",
                                bg = accent,
                                textColor = Color.White,
                                onClick = onRequestShizukuAuth
                            )
                        }
                    }
                }

                // Capability Matrix
                val capRows = listOf(
                    Triple("AppOps 权限管控", caps.canManageAppOps, "需 Root / Shizuku"),
                    Triple("应用冻结与强行停止", caps.canFreezeApps, "需 Root / Shizuku"),
                    Triple("防摇一摇通用静音", caps.canMuteMotionSensors, "需 Root / Shizuku"),
                    Triple("返回空 / 应用列表隐藏", caps.canUseSystemHooks, "需 Root + 框架"),
                    Triple("虚拟定位与假设备 ID", caps.canUseFakeLocation, "需 Root + 框架"),
                    Triple("Wi-Fi / 流量防火墙", caps.canUseFirewall, "需 Root 权限")
                )
                GroupedSection(title = "当前模式可用能力") {
                    capRows.forEachIndexed { idx, (title, available, reqLabel) ->
                        SettingsRow(
                            title = title,
                            trailingText = if (available) "✓ 可用" else "— $reqLabel",
                            trailingColor = if (available) {
                                ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                            } else {
                                PermPalette.textSecondary(isDark)
                            }
                        )
                        if (idx < capRows.lastIndex) HairlineDivider()
                    }
                }
            }
        }
    }

    // Sheet 7: Undo History Sheet
    if (showUndoSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showUndoSheet = false },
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "变更记录与撤销",
                            style = MaterialTheme.typography.titleLarge,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "误调权限、模板或网络规则后可一键还原",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                    if (state.undoEntries.isNotEmpty()) {
                        SoftPill(
                            text = "清空",
                            bg = ModeColors.pillBgFor(PermMode.DENY, isDark),
                            textColor = ModeColors.pillTextFor(PermMode.DENY, isDark),
                            onClick = onClearUndoHistory
                        )
                    }
                }

                if (state.undoEntries.isEmpty()) {
                    InsetTile(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Text(
                            text = "暂无变更记录",
                            style = MaterialTheme.typography.titleMedium,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "当你修改权限、套用模板、开关虚拟定位或禁网时，系统会自动留下快照供随时撤销。",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.undoEntries, key = { it.id }) { entry ->
                            InsetTile(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.summary,
                                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                                            fontWeight = FontWeight.SemiBold,
                                            color = PermPalette.textPrimary(isDark),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(entry.ts)),
                                            style = MonoStyle.copy(fontSize = 11.sp),
                                            color = PermPalette.textSecondary(isDark)
                                        )
                                    }
                                    SoftPill(
                                        text = "撤销",
                                        bg = PermPalette.accentSoft(isDark),
                                        textColor = accent,
                                        onClick = { onUndoChange(entry) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Sheet 5: Backup & Restore
    if (showBackupSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var importText by remember { mutableStateOf("") }
        var backupNotice by remember { mutableStateOf<String?>(null) }

        ModalBottomSheet(
            onDismissRequest = { showBackupSheet = false },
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
                        text = "备份与恢复配置",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "包含所有应用权限规则、模板修改与隐私伪装名单。",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PrimaryPillButton(
                        text = "导出到剪贴板",
                        onClick = {
                            val json = onExportJson()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("PermGuard Config", json))
                            backupNotice = "已复制全部配置到剪贴板（${json.length} 字）"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryPillButton(
                        text = "粘贴剪贴板",
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (clip.isNotBlank()) {
                                importText = clip
                                backupNotice = "已读取剪贴板内容（${clip.length} 字）"
                            } else {
                                backupNotice = "剪贴板为空"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (backupNotice != null) {
                    Text(
                        text = backupNotice!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    label = { Text("粘贴备份 JSON") },
                    minLines = 4,
                    maxLines = 7,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        if (importText.isNotBlank()) {
                            onImportJson(importText)
                            showBackupSheet = false
                        }
                    },
                    enabled = importText.isNotBlank(),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PermPalette.primaryCtaBg(isDark),
                        contentColor = PermPalette.primaryCtaText(isDark)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text("确认导入并生效", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HardeningPreviewSheet(
    state: MainUiState,
    onApply: (PermTemplate, List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val allTemplates = state.allTemplates
    var selectedTemplateId by remember(state.config.autoTemplateId) {
        mutableStateOf(
            allTemplates.firstOrNull { it.id == state.config.autoTemplateId }?.id
                ?: allTemplates.firstOrNull()?.id
                ?: PermCatalog.BUILT_IN_TEMPLATES.first().id
        )
    }
    val previewTemplate = remember(allTemplates, selectedTemplateId) {
        allTemplates.firstOrNull { it.id == selectedTemplateId }
            ?: PermCatalog.BUILT_IN_TEMPLATES.first()
    }

    val appDiffs = remember(state.thirdPartyApps, state.config.appRules, state.config.whitelistPackages, previewTemplate) {
        state.thirdPartyApps
            .filterNot { PermCatalog.isFrameworkExcludedFromBulk(it.pkg) || it.pkg in state.config.whitelistPackages }
            .mapNotNull { app ->
                val existing = state.config.appRules[app.pkg].orEmpty()
                val changes = previewTemplate.rules.entries.mapNotNull { (op, targetMode) ->
                    val currentMode = existing[op] ?: PermMode.DEFAULT
                    if (currentMode != targetMode) Triple(op, currentMode, targetMode) else null
                }
                if (changes.isEmpty()) null else AppHardeningDiff(app, changes)
            }
    }

    var uncheckedPkgs by remember(previewTemplate.id, appDiffs) { mutableStateOf(setOf<String>()) }
    var expandedPkgs by remember(previewTemplate.id) { mutableStateOf(setOf<String>()) }

    val selectedDiffs = remember(appDiffs, uncheckedPkgs) {
        appDiffs.filter { it.app.pkg !in uncheckedPkgs }
    }
    val totalRuleChanges = remember(selectedDiffs) {
        selectedDiffs.sumOf { it.changes.size }
    }
    val allChecked = appDiffs.isNotEmpty() && selectedDiffs.size == appDiffs.size

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "确认一键加固",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = if (appDiffs.isEmpty()) {
                            "套用模板「${previewTemplate.name}」· 无需变动"
                        } else {
                            "套用模板「${previewTemplate.name}」· 将变动 ${selectedDiffs.size} 款应用、共 $totalRuleChanges 项规则"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                if (appDiffs.isNotEmpty()) {
                    SoftPill(
                        text = if (allChecked) "全不选" else "全选",
                        bg = PermPalette.accentSoft(isDark),
                        textColor = accent,
                        onClick = {
                            uncheckedPkgs = if (allChecked) {
                                appDiffs.map { it.app.pkg }.toSet()
                            } else {
                                emptySet()
                            }
                        }
                    )
                }
            }

            // Quick template selector so user can inspect diffs for other templates too
            if (allTemplates.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allTemplates.forEach { tpl ->
                        QuietChip(
                            label = tpl.name,
                            selected = tpl.id == previewTemplate.id,
                            onClick = { selectedTemplateId = tpl.id }
                        )
                    }
                }
            }

            // Two-layer safety assurance note
            InsetTile(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = PermIcons.ShieldCheck,
                        contentDescription = null,
                        tint = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                        modifier = Modifier.size(16.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "仅收紧隐私权限与非运行时权限；不会替未授权的定位/相机/通讯录等提前点允许。",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = PermPalette.textSecondary(isDark)
                        )
                        Text(
                            text = if (state.config.whitelistPackages.isNotEmpty()) {
                                "已自动跳过 Google 框架、系统核心及 ${state.config.whitelistPackages.size} 款个人白名单应用"
                            } else {
                                "已自动跳过 Google 框架与系统核心组件，避免影响依赖软件"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                        )
                    }
                }
            }

            if (appDiffs.isEmpty()) {
                BentoCard(contentPadding = PaddingValues(20.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TintedIconBox(
                            icon = PermIcons.ShieldCheck,
                            tint = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                            bg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                            size = 44.dp,
                            cornerRadius = 14.dp
                        )
                        Text(
                            text = "当前所有第三方应用均已按「${previewTemplate.name}」完成防护，无需变动",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "你也可以点击上方其他模板（如严格隔离 / 防摇一摇专项）预览差异。",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                }

                PrimaryPillButton(
                    text = "知道了",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                // Interactive checklist of EVERY affected app with real rule diffs
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(appDiffs, key = { it.app.pkg }) { diff ->
                        val isChecked = diff.app.pkg !in uncheckedPkgs
                        val isExpanded = diff.app.pkg in expandedPkgs
                        val inlineSummary = remember(diff.changes) {
                            val head = diff.changes.take(2).joinToString("、") { (op, oldM, newM) ->
                                "${PermCatalog.labelForOp(op)}: ${oldM.label}→${newM.label}"
                            }
                            if (diff.changes.size > 2) "$head 等 ${diff.changes.size} 项" else head
                        }

                        BentoCard(contentPadding = PaddingValues(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Check toggle
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (isChecked) accent else Color.Transparent)
                                        .border(
                                            width = 1.5.dp,
                                            color = if (isChecked) accent else PermPalette.textSecondary(isDark).copy(alpha = 0.45f),
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            uncheckedPkgs = if (isChecked) {
                                                uncheckedPkgs + diff.app.pkg
                                            } else {
                                                uncheckedPkgs - diff.app.pkg
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isChecked) {
                                        Icon(
                                            imageVector = PermIcons.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }

                                AppIconBadge(pkg = diff.app.pkg, size = 34.dp)

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            expandedPkgs = if (isExpanded) {
                                                expandedPkgs - diff.app.pkg
                                            } else {
                                                expandedPkgs + diff.app.pkg
                                            }
                                        },
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = diff.app.label,
                                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                            fontWeight = FontWeight.SemiBold,
                                            color = PermPalette.textPrimary(isDark),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        SoftPill(
                                            text = "${diff.changes.size} 项",
                                            bg = PermPalette.accentSoft(isDark),
                                            textColor = accent
                                        )
                                    }
                                    if (!isExpanded) {
                                        Text(
                                            text = "$inlineSummary ▾",
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                            color = PermPalette.textSecondary(isDark),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = isExpanded,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, start = 32.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    HairlineDivider(startIndent = 0.dp)
                                    diff.changes.forEach { (op, oldM, newM) ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = PermCatalog.labelForOp(op),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = PermPalette.textPrimary(isDark),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "${oldM.label} → ${newM.label}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ModeColors.pillTextFor(newM, isDark),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer CTA Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SecondaryPillButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(0.4f)
                    )
                    Button(
                        onClick = {
                            val targets = selectedDiffs.map { it.app.pkg }
                            if (targets.isNotEmpty()) {
                                onApply(previewTemplate, targets)
                            }
                        },
                        enabled = selectedDiffs.isNotEmpty(),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PermPalette.primaryCtaBg(isDark),
                            contentColor = PermPalette.primaryCtaText(isDark)
                        ),
                        modifier = Modifier
                            .weight(0.6f)
                            .height(46.dp)
                    ) {
                        Text(
                            text = "确认加固 (${selectedDiffs.size} 款)",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

internal fun openShizukuOrGuide(context: Context) {
    val launchIntent = runCatching {
        context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
    }.getOrNull()
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launchIntent) }
    } else {
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(webIntent) }.onFailure {
            Toast.makeText(context, "请先安装并启动 Shizuku 应用", Toast.LENGTH_SHORT).show()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WelcomeSetupSheet(
    capabilities: CapabilitySnapshot,
    isRequestingAuth: Boolean,
    onRequestRoot: () -> Unit,
    onRequestShizukuAuth: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconBox(
                    icon = PermIcons.ShieldCheck,
                    tint = accent,
                    bg = PermPalette.accentSoft(isDark),
                    size = 42.dp,
                    cornerRadius = 13.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "欢迎使用 PermGuard",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "请选择一种运行方式开始管理权限",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }
            }

            // Option Card 1: Root + System Framework
            BentoCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Root + 系统框架",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    SoftPill(
                        text = "推荐 · 完整能力",
                        bg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                        textColor = ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "解锁全部权限管控、返回空、虚拟定位、设备 ID 伪装与断网防火墙。",
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark)
                )
                Spacer(Modifier.height(12.dp))
                if (isRequestingAuth) {
                    InsetTile(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = accent
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "正在等待 Root 授权…",
                                style = MaterialTheme.typography.labelLarge,
                                color = PermPalette.textPrimary(isDark)
                            )
                        }
                    }
                } else {
                    PrimaryPillButton(
                        text = "请求 Root 授权",
                        icon = PermIcons.ShieldCheck,
                        onClick = onRequestRoot,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "已在 KernelSU / Magisk 授权但未生效？切回前台会自动刷新",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = PermPalette.textSecondary(isDark).copy(alpha = 0.85f)
                )
            }

            // Option Card 2: Shizuku No-Root Mode
            BentoCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Shizuku 免 Root 模式",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    SoftPill(
                        text = "免 Root 推荐",
                        bg = PermPalette.accentCyanContainer(isDark),
                        textColor = PermPalette.accentCyan(isDark)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "无需 Root，即可管理 AppOps、冻结应用、防摇一摇与活动统计。",
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark)
                )
                Spacer(Modifier.height(12.dp))
                SecondaryPillButton(
                    text = if (capabilities.shizukuRunning) "授权 Shizuku" else "打开 / 获取 Shizuku",
                    icon = PermIcons.Bolt,
                    onClick = {
                        if (capabilities.shizukuRunning) {
                            onRequestShizukuAuth()
                        } else {
                            openShizukuOrGuide(context)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Quiet Skip CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂不授权，先以基础只读模式浏览",
                    style = MaterialTheme.typography.labelLarge,
                    color = PermPalette.textSecondary(isDark),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}
