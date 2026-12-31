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
import com.permguard.app.model.PermConfig
import com.permguard.app.model.PermMode
import com.permguard.app.root.ActiveBackend
import com.permguard.app.root.CapabilitySnapshot
import com.permguard.app.root.PrivilegeMode
import com.permguard.app.xposed.SystemPolicyEngine
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BACKUP_JSON_VALIDATOR = Json {
    ignoreUnknownKeys = true
}

// Settings sub-components and bottom sheets (split from SettingsScreen.kt).

@Composable
internal fun SettingsSectionHeader(title: String) {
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
internal fun SettingsBentoRow(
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
internal fun SettingsPrivilegeSheet(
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
                    "NOIR 追踪黑洞（需勾选目标应用）" to capabilities.canUseSystemHooks,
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
internal fun SettingsDiagnosticsSheet(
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
internal fun SpoofedIdsManagerSheet(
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
internal fun SettingsFakeLocationSheet(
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
                .verticalScroll(rememberScrollState())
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
internal fun SettingsMotionSheet(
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
                .verticalScroll(rememberScrollState())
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
internal fun SettingsUndoHistorySheet(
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
                        subtitle = "每次修改权限、套用模板、调整追踪黑洞、伪装或防火墙后，这里都会保留可撤销快照。"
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
internal fun SettingsBackupSheet(
    onExportJson: () -> String,
    onImportJson: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var importText by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }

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
                    text = "将所有应用规则、NOIR 追踪黑洞与白名单、自定义模板、虚拟定位、伪装 ID 与网络规则导出为 JSON 并复制到剪贴板。",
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
                    onValueChange = {
                        importText = it
                        if (importError != null) importError = null
                    },
                    placeholder = { Text("在此粘贴备份的 JSON 内容") },
                    isError = importError != null,
                    minLines = 3,
                    maxLines = 6,
                    textStyle = MonoStyle.copy(fontSize = 12.sp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (importError != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = importError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = ModeColors.pillTextFor(PermMode.DENY, isDark)
                    )
                }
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
                                importError = null
                            } else {
                                importError = "剪贴板为空，请先复制备份的 JSON 内容"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryPillButton(
                        text = "导入配置",
                        icon = PermIcons.Import,
                        enabled = importText.isNotBlank(),
                        onClick = {
                            val trimmed = importText.trim()
                            if (trimmed.isEmpty()) return@PrimaryPillButton
                            val valid = runCatching {
                                BACKUP_JSON_VALIDATOR.decodeFromString<PermConfig>(trimmed)
                            }.isSuccess
                            if (valid) {
                                importError = null
                                onImportJson(trimmed)
                            } else {
                                importError = "导入失败：备份 JSON 格式无效，请检查内容是否完整"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

internal fun formatLocalDataSize(bytes: Long): String {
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
internal fun SettingsWhitelistSheet(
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
internal fun SettingsRetentionSheet(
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
