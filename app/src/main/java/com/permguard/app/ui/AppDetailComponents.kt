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
import com.permguard.app.noir.ActionType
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

// App detail rows, switchers and privacy audit sheet (split from AppDetailScreen.kt).

internal fun calmPermSubtitle(item: AppPermState): String {
    if (item.runtimeGranted == false) {
        return when (item.configuredMode) {
            PermMode.DEFAULT, PermMode.ALLOW -> "系统未授权 · 会先询问"
            PermMode.FOREGROUND -> "系统未授权 · 同意后仅前台"
            PermMode.IGNORE -> "系统未授权 · 同意后返回空"
            PermMode.DENY -> "已拒绝"
        }
    }
    if (item.runtimeGranted == true) {
        return when (item.configuredMode) {
            PermMode.IGNORE -> "系统已授权 · 当前返回空数据"
            PermMode.FOREGROUND -> "系统已授权 · 仅前台可用"
            PermMode.DENY -> "系统仍为允许 · 与拒绝冲突（点此处理）"
            else -> "系统已授权"
        }
    }
    return item.spec.description
}

@Composable
internal fun BentoPermissionRow(
    item: AppPermState,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val effectiveMode = item.configuredMode
    val isDenyConflict = item.runtimeGranted == true && effectiveMode == PermMode.DENY
    val pillLabel = when {
        isDenyConflict -> "拒绝(冲突)"
        effectiveMode != PermMode.DEFAULT -> effectiveMode.label
        item.runtimeGranted == false -> "未授权"
        item.runtimeGranted == true -> "已授权"
        else -> "默认"
    }
    val pillBg = when {
        isDenyConflict -> ModeColors.pillBgFor(PermMode.IGNORE, isDark)
        effectiveMode != PermMode.DEFAULT -> ModeColors.pillBgFor(effectiveMode, isDark)
        item.runtimeGranted == true -> ModeColors.pillBgFor(PermMode.ALLOW, isDark)
        else -> ModeColors.pillBgFor(PermMode.DEFAULT, isDark)
    }
    val pillText = when {
        isDenyConflict -> ModeColors.pillTextFor(PermMode.IGNORE, isDark)
        effectiveMode != PermMode.DEFAULT -> ModeColors.pillTextFor(effectiveMode, isDark)
        item.runtimeGranted == true -> ModeColors.pillTextFor(PermMode.ALLOW, isDark)
        else -> ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
    }

    val rowInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 54.dp)
            .liquidPressScale(rowInteraction, pressedScale = 0.98f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TintedIconBox(
            icon = PermIcons.iconForOp(item.spec.op),
            tint = pillText,
            bg = pillBg,
            size = 32.dp,
            cornerRadius = 9.dp
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = item.spec.label,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
                color = PermPalette.textPrimary(isDark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = calmPermSubtitle(item),
                style = MaterialTheme.typography.bodySmall,
                color = if (isDenyConflict) {
                    ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                } else {
                    PermPalette.textSecondary(isDark)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        SoftPill(
            text = pillLabel,
            bg = pillBg,
            textColor = pillText,
            leadingDot = effectiveMode != PermMode.DEFAULT
        )
    }
}

@Composable
internal fun AppMetaRow(
    label: String,
    value: String
) {
    val isDark = LocalIsDarkTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = PermPalette.textSecondary(isDark)
        )
        Spacer(Modifier.size(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = PermPalette.textPrimary(isDark),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun formatApkSize(bytes: Long): String {
    if (bytes <= 0L) return "未知"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        val kb = bytes / 1024.0
        String.format(Locale.US, "%.0f KB", kb)
    }
}

@Composable
internal fun DetailSectionSwitcher(
    selectedTab: Int,
    statsTotalCount: Int,
    onSelectTab: (Int) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val outerShape = RoundedCornerShape(50)
    val glassBg = if (isDark) Color(0xFF1B2236).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.68f)
    val glassBorder = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.88f)
    val tabs = listOf(
        "权限控制",
        if (statsTotalCount > 0) "行为统计 ($statsTotalCount)" else "行为统计"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(glassBg, outerShape)
            .border(1.dp, glassBorder, outerShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEachIndexed { idx, label ->
            val selected = selectedTab == idx
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .liquidPressScale(interaction)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) accent else Color.Transparent)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onSelectTab(idx) }
                    )
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else PermPalette.textSecondary(isDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PrivacyAuditSheet(
    pkg: String,
    appLabel: String,
    audit: AppAuditResult?,
    isScanning: Boolean,
    isEnabled: Boolean,
    canUseSystemHooks: Boolean = true,
    scopeState: ScopeCheckState,
    scopeCliAvailable: Boolean,
    blockedDomains: Set<String>,
    allowedDomains: Set<String>,
    onRescan: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onAddToScope: () -> Unit,
    onApplyRecommendation: (Recommendation) -> Unit = {},
    onBlockDomains: (Collection<String>) -> Unit,
    onRemoveBlocked: (String) -> Unit,
    onAddAllowed: (String) -> Unit,
    onRemoveAllowed: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    var newBlockDomain by remember(pkg) { mutableStateOf("") }
    var newAllowDomain by remember(pkg) { mutableStateOf("") }
    var showAllTrackers by remember(pkg) { mutableStateOf(false) }
    var showReviewHosts by remember(pkg) { mutableStateOf(false) }
    var showFunctionalHosts by remember(pkg) { mutableStateOf(false) }
    var showCommandEndpoints by remember(pkg) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PermPalette.glassSheet(isDark),
        dragHandle = { BottomSheetDefaults.DragHandle(color = PermPalette.mutedText(isDark).copy(alpha = 0.45f)) }
    ) {
        EnableSheetWindowBlur()
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "隐私扫描 & 追踪域名",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "$appLabel · NOIR 静态引擎 + 进程内黑洞",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SoftPill(
                        text = if (isScanning) "扫描中…" else "重新扫描",
                        bg = PermPalette.accentSoft(isDark),
                        textColor = accent,
                        onClick = if (isScanning) null else onRescan
                    )
                }
            }

            item(key = "switch") {
                InsetTile(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "启用追踪域名实时黑洞",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = when {
                                    isEnabled && !canUseSystemHooks -> "规则已保存，但当前未激活 Root + 系统框架模块，暂无法生效"
                                    isEnabled && scopeState == ScopeCheckState.IN_SCOPE -> "已加入 LSPosed/Vector 作用域（重启目标应用后生效）"
                                    isEnabled && scopeState == ScopeCheckState.MISSING -> "规则已保存，但尚未加入作用域，当前暂未生效"
                                    isEnabled -> "规则已启用（请确认已在 LSPosed 勾选此应用并重启目标应用）"
                                    else -> "拦截命中的 DNS / HTTP / Socket / OkHttp 请求"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isEnabled && (!canUseSystemHooks || scopeState == ScopeCheckState.MISSING)) {
                                    PermPalette.warningText(isDark)
                                } else {
                                    PermPalette.textSecondary(isDark)
                                }
                            )
                        }
                        IndigoSwitch(
                            checked = isEnabled,
                            onCheckedChange = onToggleEnabled
                        )
                    }
                    if (isEnabled && scopeState == ScopeCheckState.MISSING) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (scopeCliAvailable) "点击右侧一键加入作用域并重启目标应用" else "请前往 LSPosed/Vector 手动勾选此应用并重启",
                                style = MaterialTheme.typography.labelSmall,
                                color = PermPalette.warningText(isDark),
                                modifier = Modifier.weight(1f)
                            )
                            if (scopeCliAvailable) {
                                SoftPill(
                                    text = "一键加入作用域",
                                    bg = accent,
                                    textColor = Color.White,
                                    onClick = onAddToScope
                                )
                            }
                        }
                    }
                }
            }

            if (isScanning) {
                item(key = "scanning") {
                    InsetTile(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.2.dp,
                                color = accent
                            )
                            Text(
                                text = "正在解析 DEX 中的域名与追踪 SDK…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = PermPalette.textPrimary(isDark)
                            )
                        }
                    }
                }
            } else if (audit != null) {
                item(key = "audit_summary") {
                    val isHigh = audit.score >= RiskThresholds.HIGH_RISK_SCORE
                    val isMed = audit.score >= RiskThresholds.MEDIUM_RISK_SCORE
                    InsetTile(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "风险评分：${audit.score} 分（${if (isHigh) "高风险" else if (isMed) "中风险" else "低风险"}）",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = when {
                                        isHigh -> PermPalette.errorText(isDark)
                                        isMed -> PermPalette.warningText(isDark)
                                        else -> PermPalette.successText(isDark)
                                    }
                                )
                                Text(
                                    text = "分类：${audit.category.label} · 敏感权限 ${audit.permissions.size} 项 · 追踪域名 ${audit.trackerHosts.size} 个",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PermPalette.textSecondary(isDark)
                                )
                            }
                        }

                        if (audit.scoreReasons.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            audit.scoreReasons.entries
                                .sortedByDescending { it.value }
                                .take(4)
                                .forEach { (reason, pts) ->
                                    Text(
                                        text = "· $reason (+$pts)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PermPalette.textSecondary(isDark)
                                    )
                                }
                        }

                        if (audit.dataTypes.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "疑似涉及数据类型（${audit.dataTypes.size}）",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = PermPalette.textPrimary(isDark)
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                audit.dataTypes.forEach { dt ->
                                    SoftPill(
                                        text = dt.label,
                                        bg = PermPalette.cardHigh(isDark),
                                        textColor = PermPalette.textPrimary(isDark)
                                    )
                                }
                            }
                        }

                        if (audit.trackerSdks.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "检测到追踪 / 广告 SDK",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = PermPalette.textPrimary(isDark)
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                audit.trackerSdks.take(16).forEach { sdk ->
                                    SoftPill(
                                        text = sdk,
                                        bg = PermPalette.warningContainer(isDark),
                                        textColor = PermPalette.warningText(isDark)
                                    )
                                }
                            }
                        }

                        if (audit.trackerHosts.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "追踪域名（安全可拦）",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = PermPalette.textPrimary(isDark)
                                )
                                SoftPill(
                                    text = "一键全部拦截 (${audit.trackerHosts.size})",
                                    bg = accent,
                                    textColor = Color.White,
                                    onClick = { onBlockDomains(audit.trackerHosts) }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            val visibleTrackers = if (showAllTrackers) audit.trackerHosts else audit.trackerHosts.take(20)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                visibleTrackers.forEach { host ->
                                    val already = host in blockedDomains
                                    SoftPill(
                                        text = if (already) "✓ $host" else "+ $host",
                                        bg = if (already) PermPalette.successContainer(isDark) else PermPalette.card(isDark),
                                        textColor = if (already) PermPalette.successText(isDark) else PermPalette.textPrimary(isDark),
                                        onClick = {
                                            if (already) onRemoveBlocked(host) else onBlockDomains(listOf(host))
                                        }
                                    )
                                }
                                val hiddenTrackers = audit.trackerHosts.size - 20
                                if (hiddenTrackers > 0) {
                                    SoftPill(
                                        text = if (showAllTrackers) "收起" else "+$hiddenTrackers 更多",
                                        bg = PermPalette.accentSoft(isDark),
                                        textColor = accent,
                                        onClick = { showAllTrackers = !showAllTrackers }
                                    )
                                }
                            }
                        }

                        if (audit.reviewHosts.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "待复核域名（${audit.reviewHosts.size}）",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = PermPalette.textPrimary(isDark)
                                )
                                SoftPill(
                                    text = if (showReviewHosts) "收起 ▴" else "展开 ▾",
                                    bg = PermPalette.cardHigh(isDark),
                                    textColor = PermPalette.textSecondary(isDark),
                                    onClick = { showReviewHosts = !showReviewHosts }
                                )
                            }
                            if (showReviewHosts) {
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    audit.reviewHosts.take(30).forEach { host ->
                                        val already = host in blockedDomains
                                        SoftPill(
                                            text = if (already) "✓ $host" else "+ $host",
                                            bg = if (already) PermPalette.errorContainer(isDark) else PermPalette.card(isDark),
                                            textColor = if (already) PermPalette.errorText(isDark) else PermPalette.textPrimary(isDark),
                                            onClick = {
                                                if (already) onRemoveBlocked(host) else onBlockDomains(listOf(host))
                                            }
                                        )
                                    }
                                    if (audit.reviewHosts.size > 30) {
                                        SoftPill(
                                            text = "+${audit.reviewHosts.size - 30} 更多",
                                            bg = PermPalette.cardHigh(isDark),
                                            textColor = PermPalette.textSecondary(isDark)
                                        )
                                    }
                                }
                            }
                        }

                        if (audit.functionalHosts.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "功能域名（${audit.functionalHosts.size}，建议保留）",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = PermPalette.textSecondary(isDark)
                                )
                                SoftPill(
                                    text = if (showFunctionalHosts) "收起 ▴" else "展开 ▾",
                                    bg = PermPalette.cardHigh(isDark),
                                    textColor = PermPalette.textSecondary(isDark),
                                    onClick = { showFunctionalHosts = !showFunctionalHosts }
                                )
                            }
                            if (showFunctionalHosts) {
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    audit.functionalHosts.take(24).forEach { host ->
                                        val whitelisted = host in allowedDomains
                                        SoftPill(
                                            text = if (whitelisted) "✓ $host" else host,
                                            bg = if (whitelisted) PermPalette.successContainer(isDark) else PermPalette.cardHigh(isDark),
                                            textColor = if (whitelisted) PermPalette.successText(isDark) else PermPalette.textSecondary(isDark),
                                            onClick = {
                                                if (whitelisted) onRemoveAllowed(host) else onAddAllowed(host)
                                            }
                                        )
                                    }
                                    if (audit.functionalHosts.size > 24) {
                                        SoftPill(
                                            text = "+${audit.functionalHosts.size - 24} 更多",
                                            bg = PermPalette.cardHigh(isDark),
                                            textColor = PermPalette.textSecondary(isDark)
                                        )
                                    }
                                }
                            }
                        }

                        if (audit.commandEndpoints.isNotEmpty() || audit.endpointsTruncated) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "可疑上报接口（${audit.commandEndpoints.size}）",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = PermPalette.textPrimary(isDark)
                                )
                                SoftPill(
                                    text = if (showCommandEndpoints) "收起 ▴" else "展开 ▾",
                                    bg = PermPalette.cardHigh(isDark),
                                    textColor = PermPalette.textSecondary(isDark),
                                    onClick = { showCommandEndpoints = !showCommandEndpoints }
                                )
                            }
                            if (showCommandEndpoints) {
                                Spacer(Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    audit.commandEndpoints.take(20).forEach { ep ->
                                        Text(
                                            text = ep,
                                            style = MonoStyle.copy(fontSize = 11.sp),
                                            color = PermPalette.textSecondary(isDark),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (audit.endpointsTruncated) {
                                        Text(
                                            text = "注：安装包接口较多，静态扫描已按上限截断展示部分样本。",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PermPalette.warningText(isDark)
                                        )
                                    }
                                }
                            }
                        }

                        if (audit.recommendations.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "隐私整改建议（支持一键应用）",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = PermPalette.textPrimary(isDark)
                            )
                            Spacer(Modifier.height(6.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                audit.recommendations.take(6).forEach { rec ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = rec.action.label,
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = PermPalette.textPrimary(isDark)
                                            )
                                            Text(
                                                text = rec.reason,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = PermPalette.textSecondary(isDark),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (rec.action != ActionType.REVIEW) {
                                            SoftPill(
                                                text = "一键应用",
                                                bg = PermPalette.accentSoft(isDark),
                                                textColor = accent,
                                                onClick = { onApplyRecommendation(rec) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "blocked_rules") {
                InsetTile(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    Text(
                        text = "黑洞拦截列表（${blockedDomains.size}）",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PermPalette.textPrimary(isDark)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newBlockDomain,
                            onValueChange = { newBlockDomain = it },
                            placeholder = { Text("如 umeng.com 或 api.xxx/track", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            textStyle = MonoStyle.copy(fontSize = 12.sp)
                        )
                        SoftPill(
                            text = "添加",
                            bg = accent,
                            textColor = Color.White,
                            onClick = {
                                if (newBlockDomain.isNotBlank()) {
                                    val valid = normalizeTrackerDomainRule(newBlockDomain) != null
                                    onBlockDomains(listOf(newBlockDomain))
                                    if (valid) newBlockDomain = ""
                                }
                            }
                        )
                    }
                    if (blockedDomains.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            blockedDomains.sorted().forEach { domain ->
                                SoftPill(
                                    text = "$domain ×",
                                    bg = PermPalette.errorContainer(isDark),
                                    textColor = PermPalette.errorText(isDark),
                                    onClick = { onRemoveBlocked(domain) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "allowed_rules") {
                InsetTile(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    Text(
                        text = "放行白名单（${allowedDomains.size}，优先于拦截）",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PermPalette.textPrimary(isDark)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newAllowDomain,
                            onValueChange = { newAllowDomain = it },
                            placeholder = { Text("如 push.umeng.com", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            textStyle = MonoStyle.copy(fontSize = 12.sp)
                        )
                        SoftPill(
                            text = "放行",
                            bg = PermPalette.accentSoft(isDark),
                            textColor = accent,
                            onClick = {
                                if (newAllowDomain.isNotBlank()) {
                                    val valid = normalizeTrackerDomainRule(newAllowDomain) != null
                                    onAddAllowed(newAllowDomain)
                                    if (valid) newAllowDomain = ""
                                }
                            }
                        )
                    }
                    if (allowedDomains.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            allowedDomains.sorted().forEach { domain ->
                                SoftPill(
                                    text = "$domain ×",
                                    bg = PermPalette.successContainer(isDark),
                                    textColor = PermPalette.successText(isDark),
                                    onClick = { onRemoveAllowed(domain) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
internal fun AppStatMetricTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    InsetTile(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Text(
            text = value,
            style = MonoStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = PermPalette.textSecondary(isDark),
            maxLines = 1
        )
    }
}
