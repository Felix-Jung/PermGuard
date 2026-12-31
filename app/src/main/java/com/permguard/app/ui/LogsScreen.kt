package com.permguard.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.data.AppRankItem
import com.permguard.app.data.AttentionFinding
import com.permguard.app.data.GlobalAnalyticsSnapshot
import com.permguard.app.data.StatsRange
import com.permguard.app.data.TrackerAnalytics
import com.permguard.app.data.TrackerLogSummary
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermEvent
import com.permguard.app.model.PermMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val LOG_FILTER_LABELS = listOf(
    "全部",
    "已拦截",
    "仅后台",
    "应用列表",
    "剪贴板",
    "定位",
    "重力传感",
    "音视频",
    "追踪拦截"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(
    state: MainUiState,
    initialPkgFilter: String?,
    onClearInitialPkgFilter: () -> Unit,
    onRefresh: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenApp: (String) -> Unit,
    onQuickSetPerm: (pkg: String, op: String, mode: PermMode) -> Unit,
    onSetStatsRange: (StatsRange) -> Unit = {},
    onAllowTrackerDomain: (pkg: String, domain: String) -> Unit = { _, _ -> },
    onRemoveTrackerRule: (pkg: String, rule: String) -> Unit = { _, _ -> }
) {
    val isDark = LocalIsDarkTheme.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val trackerSummary = remember(state.events, state.globalStatsRange) {
        TrackerAnalytics.summarize(state.events, state.globalStatsRange)
    }

    // 0 = 活动概览 (Jiumi-grade global analytics), 1 = 调用明细 (event feed)
    var activeTab by remember {
        mutableIntStateOf(if (!initialPkgFilter.isNullOrBlank()) 1 else 0)
    }
    var query by remember { mutableStateOf(initialPkgFilter ?: "") }
    var filterChip by remember { mutableIntStateOf(0) }
    var selectedEvent by remember { mutableStateOf<PermEvent?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(initialPkgFilter) {
        if (!initialPkgFilter.isNullOrBlank()) {
            query = initialPkgFilter
            filterChip = 0
            activeTab = 1
            onClearInitialPkgFilter()
        }
    }

    val filteredEvents = remember(state.events, state.appLabels, query, filterChip) {
        val q = query.trim().lowercase()
        state.events.filter { ev ->
            val normOp = PermCatalog.normalizeOpName(ev.op)
            val matchChip = when (filterChip) {
                1 -> ev.isBlocked || ev.isFaked || ev.action.equals("FAKE", ignoreCase = true)
                2 -> ev.isBackground
                3 -> normOp == "GET_INSTALLED_APPS"
                4 -> normOp.contains("CLIPBOARD")
                5 -> normOp.contains("LOCATION")
                6 -> normOp == "MOTION_SENSORS" || normOp == "BODY_SENSORS" || normOp == "ACTIVITY_RECOGNITION"
                7 -> normOp == "CAMERA" || normOp == "RECORD_AUDIO"
                8 -> normOp == "TRACKER_BLOCK"
                else -> true
            }
            if (!matchChip) return@filter false
            if (q.isEmpty()) return@filter true

            val appName = state.appLabels[ev.pkg]?.lowercase().orEmpty()
            val opLabel = PermCatalog.labelForOp(ev.op).lowercase()
            val humanDetail = humanizeEventDetail(ev.op, ev.detail, state.appLabels, ev.action).lowercase()
            ev.pkg.lowercase().contains(q) ||
                appName.contains(q) ||
                normOp.lowercase().contains(q) ||
                opLabel.contains(q) ||
                humanDetail.contains(q) ||
                ev.detail.lowercase().contains(q)
        }
    }

    val cardTimeFormat = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }
    val fullTimeFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Porcelain Bento Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "权限记录",
                    style = MaterialTheme.typography.headlineMedium,
                    color = PermPalette.textPrimary(isDark)
                )
                Text(
                    text = "全局行为分析、异常关注与拦截时间线",
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val headerGlassFill = PermPalette.card(isDark)
            val headerBorder = remember(isDark) { PermPalette.specularBorderBrush(isDark) }
            val refreshInteraction = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier.liquidPressScale(refreshInteraction),
                shape = CircleShape,
                color = headerGlassFill,
                border = BorderStroke(0.9.dp, headerBorder)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clickable(
                            interactionSource = refreshInteraction,
                            indication = ripple(color = PermPalette.accent(isDark)),
                            onClick = onRefresh
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = PermIcons.Refresh,
                        contentDescription = "刷新",
                        tint = PermPalette.textPrimary(isDark),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            val canClear = state.events.isNotEmpty() || (state.globalAnalytics?.total ?: 0) > 0
            val clearInteraction = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier.liquidPressScale(clearInteraction),
                shape = RoundedCornerShape(50),
                color = headerGlassFill,
                border = BorderStroke(0.9.dp, headerBorder)
            ) {
                Row(
                    modifier = Modifier
                        .clickable(
                            enabled = canClear,
                            interactionSource = clearInteraction,
                            indication = ripple(),
                            onClick = { showClearConfirm = true }
                        )
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = PermIcons.Trash,
                        contentDescription = "清空",
                        tint = if (canClear) {
                            PermPalette.textSecondary(isDark)
                        } else {
                            PermPalette.textSecondary(isDark).copy(alpha = 0.4f)
                        },
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "清空",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (canClear) {
                            PermPalette.textSecondary(isDark)
                        } else {
                            PermPalette.textSecondary(isDark).copy(alpha = 0.4f)
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Top Segmented Mode Switcher: 活动概览 | 调用明细
        LogsTopTabSwitcher(
            selectedTab = activeTab,
            eventCount = state.events.size,
            onSelectTab = { activeTab = it },
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 10.dp)
        )

        if (activeTab == 0) {
            GlobalAnalyticsOverviewTab(
                analytics = state.globalAnalytics,
                trackerSummary = trackerSummary,
                selectedRange = state.globalStatsRange,
                appLabels = state.appLabels,
                hookActive = state.hookStatus.active,
                navBottom = navBottom,
                onSetRange = onSetStatsRange,
                onRefresh = onRefresh,
                onOpenApp = onOpenApp,
                onJumpToOpTimeline = { op ->
                    query = PermCatalog.labelForOp(op)
                    filterChip = 0
                    activeTab = 1
                },
                onJumpToTrackerHost = { host ->
                    query = host
                    filterChip = 8
                    activeTab = 1
                }
            )
        } else {
            // 调用明细: Filter Pills + Search + Crafted Event Cards
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LOG_FILTER_LABELS.forEachIndexed { idx, label ->
                    QuietChip(
                        label = label,
                        selected = filterChip == idx,
                        onClick = { filterChip = idx }
                    )
                }
            }

            CleanSearchBar(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索应用、权限或行为",
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 2.dp,
                    bottom = navBottom + 104.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredEvents.isEmpty()) {
                    item(key = "logs_empty_state") {
                        BentoCard(contentPadding = PaddingValues(16.dp)) {
                            when {
                                state.events.isNotEmpty() -> {
                                    EmptyStatePanel(
                                        icon = PermIcons.Filter,
                                        title = "无匹配记录",
                                        subtitle = "请换个搜索词或切换上方筛选分类",
                                        actionLabel = "重置筛选",
                                        onAction = {
                                            query = ""
                                            filterChip = 0
                                        }
                                    )
                                }

                                state.hookStatus.active -> {
                                    EmptyStatePanel(
                                        icon = PermIcons.ShieldCheck,
                                        title = "暂无权限记录",
                                        subtitle = "当应用触发被拦截的敏感权限（或在「设置」页开启「记录放行访问」）时，这里会实时展示。",
                                        actionLabel = "立即刷新",
                                        onAction = onRefresh
                                    )
                                }

                                else -> {
                                    EmptyStatePanel(
                                        icon = PermIcons.ShieldAlert,
                                        title = "防护引擎未激活",
                                        subtitle = "在 LSPosed / Vector 中勾选「系统框架 (android)」并重启后即可记录敏感权限调用（追踪域名黑洞与精细防摇一摇需额外勾选目标应用）。",
                                        actionLabel = "立即刷新",
                                        onAction = onRefresh
                                    )
                                }
                            }
                        }
                    }
                } else {
                    item(key = "logs_hint_row") {
                        Text(
                            text = "共 ${filteredEvents.size} 条记录 · 点击任意卡片可快捷修改该权限",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }

                    itemsIndexed(
                        items = filteredEvents,
                        key = { index, ev -> "${index}_${ev.ts}_${ev.pkg}_${ev.op}_${ev.action}_${ev.count}" }
                    ) { _, ev ->
                        val formattedTime = if (ev.ts > 0L) {
                            cardTimeFormat.format(Date(ev.ts))
                        } else {
                            "--:--:--"
                        }

                        LogBentoCard(
                            event = ev,
                            appLabel = state.appLabels[ev.pkg] ?: ev.pkg,
                            appLabels = state.appLabels,
                            formattedTime = formattedTime,
                            onClick = { selectedEvent = ev }
                        )
                    }
                }
            }
        }
    }

    // Tapping ANY log card opens ModeOptionSheet
    if (selectedEvent != null) {
        val ev = selectedEvent!!
        val normOp = PermCatalog.normalizeOpName(ev.op)
        val trackedSpec = PermCatalog.BY_OP[normOp]
        val appLabel = state.appLabels[ev.pkg] ?: ev.pkg
        val opLabel = PermCatalog.labelForOp(ev.op)
        val humanDetail = humanizeEventDetail(ev.op, ev.detail, state.appLabels, ev.action)
        val fullTime = if (ev.ts > 0L) fullTimeFormat.format(Date(ev.ts)) else ""
        val relativeTime = formatRelativeTime(ev.ts)
        val liveMode = state.config.appRules[ev.pkg]?.get(normOp) ?: PermMode.DEFAULT
        val bgPrefix = if (ev.isBackground) "后台 · " else ""
        val repeatSuffix = if (ev.count > 1) "（连续 ${ev.count} 次）" else ""

        if (trackedSpec != null) {
            val detailSummary = if (humanDetail == opLabel) "系统权限调用" else humanDetail
            ModeOptionSheet(
                title = "$appLabel · $opLabel",
                subtitle = "$bgPrefix$detailSummary · ${ModeColors.labelForAction(ev.action)}$repeatSuffix",
                runtimeStatusText = if (fullTime.isNotBlank()) {
                    val suffix = if (relativeTime.isNotBlank()) "（$relativeTime）" else ""
                    "触发时间：$fullTime$suffix"
                } else {
                    null
                },
                currentMode = liveMode,
                onSelectMode = { mode ->
                    onQuickSetPerm(ev.pkg, normOp, mode)
                },
                extraActionLabel = "打开该应用全部权限",
                onExtraAction = { onOpenApp(ev.pkg) },
                onDismiss = { selectedEvent = null }
            )
        } else {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { selectedEvent = null },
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
                        .padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "$appLabel · $opLabel",
                            style = MaterialTheme.typography.titleLarge,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "$bgPrefix$humanDetail · ${ModeColors.labelForAction(ev.action)}$repeatSuffix",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = PermPalette.textSecondary(isDark)
                        )
                        if (fullTime.isNotBlank()) {
                            val suffix = if (relativeTime.isNotBlank()) "（$relativeTime）" else ""
                            Text(
                                text = "触发时间：$fullTime$suffix",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                color = PermPalette.textSecondary(isDark).copy(alpha = 0.88f)
                            )
                        }
                    }

                    val isTrackerEvent = normOp == "TRACKER_BLOCK"
                    val parsedTracker = if (isTrackerEvent) TrackerAnalytics.parseDetail(ev.detail) else null
                    val targetHost = parsedTracker?.host?.let { TrackerAnalytics.hostOnly(it) }.orEmpty()
                    val matchedRule = parsedTracker?.rule?.takeIf { it.isNotBlank() }
                    val alreadyAllowed = targetHost.isNotEmpty() &&
                        targetHost in state.config.trackerAllowedDomains[ev.pkg].orEmpty()
                    val ruleStillBlocked = matchedRule != null &&
                        matchedRule in state.config.trackerBlockedDomains[ev.pkg].orEmpty()

                    GroupedSection {
                        if (isTrackerEvent && targetHost.isNotEmpty()) {
                            SettingsRow(
                                title = if (alreadyAllowed) "该域名已在白名单中" else "放行此域名（加入白名单）",
                                subtitle = if (alreadyAllowed) {
                                    "$targetHost 已放行，重启目标应用后生效"
                                } else {
                                    "误杀救急：精准放行 $targetHost，不影响其他规则"
                                },
                                onClick = {
                                    if (!alreadyAllowed) {
                                        onAllowTrackerDomain(ev.pkg, targetHost)
                                    }
                                    selectedEvent = null
                                }
                            )
                            HairlineDivider(startIndent = 16.dp)
                            if (ruleStillBlocked && matchedRule != null) {
                                SettingsRow(
                                    title = "移除命中黑洞规则",
                                    subtitle = "从该应用拦截列表移除规则：$matchedRule",
                                    onClick = {
                                        onRemoveTrackerRule(ev.pkg, matchedRule)
                                        selectedEvent = null
                                    }
                                )
                                HairlineDivider(startIndent = 16.dp)
                            }
                            SettingsRow(
                                title = "复制域名",
                                subtitle = targetHost,
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Tracker Host", targetHost))
                                    Toast.makeText(context, "已复制 $targetHost", Toast.LENGTH_SHORT).show()
                                    selectedEvent = null
                                }
                            )
                            HairlineDivider(startIndent = 16.dp)
                        }
                        SettingsRow(
                            title = if (isTrackerEvent) "打开该应用隐私与黑洞规则" else "打开该应用全部权限",
                            subtitle = if (isTrackerEvent) {
                                "在应用详情页查看扫描报告并管理追踪域名规则"
                            } else {
                                "在应用详情页中管理此项隐私伪装开关"
                            },
                            showChevron = true,
                            onClick = {
                                selectedEvent = null
                                onOpenApp(ev.pkg)
                            }
                        )
                        HairlineDivider(startIndent = 16.dp)
                        SettingsRow(
                            title = if (isTrackerEvent) "只看此应用追踪拦截" else "只看此应用记录",
                            onClick = {
                                query = ev.pkg
                                filterChip = if (isTrackerEvent) 8 else 0
                                activeTab = 1
                                selectedEvent = null
                            }
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = PermPalette.card(isDark),
            title = {
                Text(
                    text = "清空全部记录？",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark)
                )
            },
            text = {
                Text(
                    text = if (state.events.isNotEmpty()) {
                        "将清除已保存的 ${state.events.size} 条权限记录及统计，不影响现有规则。"
                    } else {
                        "将清除已保存的历史统计与权限记录，不影响现有规则。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = PermPalette.textSecondary(isDark)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearLogs()
                    }
                ) {
                    Text(
                        text = "清空",
                        color = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消", color = PermPalette.textSecondary(isDark))
                }
            }
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Top Segmented Switcher: 活动概览 | 调用明细
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun LogsTopTabSwitcher(
    selectedTab: Int,
    eventCount: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val trackShape = RoundedCornerShape(50)
    val thumbShape = RoundedCornerShape(50)
    val labels = listOf(
        "活动概览",
        if (eventCount > 0) "调用明细 ($eventCount)" else "调用明细"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(trackShape)
            .background(PermPalette.card(isDark), trackShape)
            .border(0.9.dp, PermPalette.specularBorderBrush(isDark), trackShape)
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / 2
        val thumbOffset by animateDpAsState(
            targetValue = segmentWidth * selectedTab,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
            label = "logsTabOffset"
        )

        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(thumbShape)
                .background(accent, thumbShape)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            labels.forEachIndexed { idx, label ->
                val isSelected = idx == selectedTab
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White else PermPalette.textSecondary(isDark),
                    animationSpec = tween(160),
                    label = "logsTabText_$idx"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(thumbShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(idx) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Tab 0: Jiumi-Grade Global Analytics Overview
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun GlobalAnalyticsOverviewTab(
    analytics: GlobalAnalyticsSnapshot?,
    trackerSummary: TrackerLogSummary,
    selectedRange: StatsRange,
    appLabels: Map<String, String>,
    hookActive: Boolean,
    navBottom: androidx.compose.ui.unit.Dp,
    onSetRange: (StatsRange) -> Unit,
    onRefresh: () -> Unit,
    onOpenApp: (String) -> Unit,
    onJumpToOpTimeline: (String) -> Unit,
    onJumpToTrackerHost: (String) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    var showBlockedOnly by remember { mutableStateOf(false) }
    var routineExpanded by remember { mutableStateOf(false) }
    var showAllFindings by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 2.dp,
            bottom = navBottom + 104.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Time Range Selector (今天 | 7 天 | 30 天)
        item(key = "analytics_range_selector") {
            StatsRangeSelector(
                selected = selectedRange,
                onSelect = onSetRange
            )
        }

        if ((analytics == null || analytics.total == 0) && trackerSummary.totalBlocked == 0) {
            item(key = "analytics_empty") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    EmptyStatePanel(
                        icon = if (hookActive) PermIcons.ActivityPulse else PermIcons.ShieldAlert,
                        title = if (hookActive) "${selectedRange.label}暂无行为统计" else "防护引擎未激活",
                        subtitle = if (hookActive) {
                            "当应用在${selectedRange.label}触发敏感权限读取或拦截时，这里将自动生成趋势图、后台占比与异常提醒。"
                        } else {
                            "在 LSPosed / Vector 中勾选「系统框架 (android)」并重启后即可实时统计行为（追踪域名黑洞与精细防摇一摇需额外勾选目标应用）。"
                        },
                        actionLabel = "立即刷新",
                        onAction = onRefresh
                    )
                }
            }
            return@LazyColumn
        }

        // 1b. NOIR Tracker Domain Intercept Ranking BentoCard (auto-hidden when 0)
        if (trackerSummary.totalBlocked > 0) {
            item(key = "analytics_tracker_ranking") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "追踪域名拦截榜（NOIR）",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = "${selectedRange.label}共拦截 ${trackerSummary.totalBlocked} 次 · 涉及 ${trackerSummary.affectedApps} 款应用",
                                style = MaterialTheme.typography.bodySmall,
                                color = PermPalette.textSecondary(isDark)
                            )
                        }
                        SoftPill(
                            text = "全部 ›",
                            bg = PermPalette.accentSoft(isDark),
                            textColor = accent,
                            onClick = { onJumpToTrackerHost("") }
                        )
                    }

                    if (trackerSummary.topHosts.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        val maxCount = trackerSummary.topHosts.maxOf { it.count }.coerceAtLeast(1)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            trackerSummary.topHosts.forEach { item ->
                                val ratio = (item.count.toFloat() / maxCount.toFloat()).coerceIn(0.08f, 1f)
                                InsetTile(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onJumpToTrackerHost(item.host) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = item.host,
                                            style = MonoStyle.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                                            color = PermPalette.textPrimary(isDark),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "${item.count} 次 · ${item.appCount} 款",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PermPalette.warningText(isDark),
                                            maxLines = 1
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(PermPalette.card(isDark))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(ratio)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(PermPalette.warning(isDark))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (analytics == null || analytics.total == 0) {
            return@LazyColumn
        }

        // 2. Summary + FG/BG Ratio + Stacked Trend Bar Chart BentoCard
        item(key = "analytics_summary_trend") {
            val chartTitle = when (selectedRange) {
                StatsRange.TODAY_24H -> "24 小时行为趋势"
                StatsRange.DAYS_7 -> "近 7 天行为趋势"
                StatsRange.DAYS_30 -> "近 30 天行为趋势"
            }

            BentoCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = chartTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = PermPalette.textPrimary(isDark)
                    )

                    // Mini "全部 | 仅拦截" toggle
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(PermPalette.cardHigh(isDark))
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        MiniChartModePill(
                            label = "全部",
                            selected = !showBlockedOnly,
                            onClick = { showBlockedOnly = false }
                        )
                        MiniChartModePill(
                            label = "仅拦截",
                            selected = showBlockedOnly,
                            onClick = { showBlockedOnly = true }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 4 Compact Tabular Metrics: 总计 · 均值 · 峰值 · 已拦截
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnalyticsMetricTile(
                        label = "总计",
                        value = formatCompactMetricCount(analytics.total),
                        valueColor = PermPalette.textPrimary(isDark),
                        modifier = Modifier.weight(1f)
                    )
                    AnalyticsMetricTile(
                        label = "均值",
                        value = formatAvg(analytics.avgPerBucket),
                        valueColor = PermPalette.textPrimary(isDark),
                        modifier = Modifier.weight(1f)
                    )
                    AnalyticsMetricTile(
                        label = "峰值",
                        value = formatCompactMetricCount(analytics.peakBucket),
                        valueColor = accent,
                        modifier = Modifier.weight(1f)
                    )
                    AnalyticsMetricTile(
                        label = "已拦截",
                        value = formatCompactMetricCount(analytics.blockedTotal),
                        valueColor = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(14.dp))

                ForegroundBackgroundRatioBar(
                    fgCount = analytics.fgTotal,
                    bgCount = analytics.bgTotal
                )

                Spacer(Modifier.height(14.dp))

                ActivityTrendBarChart(
                    buckets = analytics.trend,
                    showBlockedOnly = showBlockedOnly,
                    height = 136.dp
                )
            }
        }

        // 3. "需要关注" Anomaly Alert BentoCard
        if (analytics.attentionFindings.isNotEmpty()) {
            item(key = "analytics_attention") {
                val visibleFindings = if (showAllFindings) {
                    analytics.attentionFindings
                } else {
                    analytics.attentionFindings.take(5)
                }

                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "需要关注",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = PermPalette.textPrimary(isDark)
                            )
                            SoftPill(
                                text = "${analytics.attentionFindings.size} 项提醒",
                                bg = ModeColors.pillBgFor(PermMode.DENY, isDark),
                                textColor = ModeColors.pillTextFor(PermMode.DENY, isDark),
                                leadingDot = true
                            )
                        }
                        if (analytics.attentionFindings.size > 5) {
                            Text(
                                text = if (showAllFindings) "收起" else "全部",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { showAllFindings = !showAllFindings }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        visibleFindings.forEach { finding ->
                            AttentionFindingRow(
                                finding = finding,
                                appLabel = appLabels[finding.pkg] ?: finding.pkg,
                                onClick = { onOpenApp(finding.pkg) }
                            )
                        }
                    }
                }
            }
        }

        // 4. User App Ranking + Collapsible "系统例行工作" Footer BentoCard
        if (analytics.topUserApps.isNotEmpty() || analytics.routineSystemApps.isNotEmpty()) {
            item(key = "analytics_app_ranking") {
                val topUser = remember(analytics.topUserApps) { analytics.topUserApps.take(10) }
                val maxUserTotal = topUser.firstOrNull()?.total?.coerceAtLeast(1) ?: 1

                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "应用排行",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = if (topUser.isNotEmpty()) "${analytics.topUserApps.size} 款用户应用" else "仅系统例行",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    if (topUser.isEmpty()) {
                        Text(
                            text = "当前时间段暂无第三方应用触发记录",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark),
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            topUser.forEachIndexed { idx, item ->
                                AppRankRow(
                                    rank = idx + 1,
                                    item = item,
                                    appLabel = appLabels[item.pkg] ?: item.pkg,
                                    maxTotal = maxUserTotal,
                                    onClick = { onOpenApp(item.pkg) }
                                )
                            }
                        }
                    }

                    // Collapsible "系统例行工作 (N 款)" section
                    if (analytics.routineSystemApps.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        HairlineDivider(startIndent = 0.dp)
                        Spacer(Modifier.height(8.dp))

                        val routineInteraction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(
                                    interactionSource = routineInteraction,
                                    indication = ripple(color = accent),
                                    onClick = { routineExpanded = !routineExpanded }
                                )
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "系统例行工作 (${analytics.routineSystemApps.size} 款)",
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                                color = PermPalette.textSecondary(isDark)
                            )
                            Text(
                                text = if (routineExpanded) "收起 ▴" else "展开 ▾",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                        }

                        AnimatedVisibility(
                            visible = routineExpanded,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            val maxRoutine = analytics.routineSystemApps.firstOrNull()?.total?.coerceAtLeast(1) ?: 1
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                analytics.routineSystemApps.forEachIndexed { idx, item ->
                                    AppRankRow(
                                        rank = idx + 1,
                                        item = item,
                                        appLabel = appLabels[item.pkg] ?: item.pkg,
                                        maxTotal = maxRoutine,
                                        onClick = { onOpenApp(item.pkg) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Category Breakdown BentoCard
        if (analytics.categoryBreakdown.isNotEmpty()) {
            item(key = "analytics_categories") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "权限分类分布",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "点按分类查看细项",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    CategoryBreakdownList(
                        items = analytics.categoryBreakdown,
                        onClickOp = onJumpToOpTimeline
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniChartModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val bg = if (selected) {
        if (isDark) PermPalette.accentSoft(true) else Color.White
    } else {
        Color.Transparent
    }
    val fg = if (selected) accent else PermPalette.textSecondary(isDark)

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun AnalyticsMetricTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    InsetTile(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = PermPalette.textSecondary(isDark),
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MonoStyle.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AttentionFindingRow(
    finding: AttentionFinding,
    appLabel: String,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)

    InsetTile(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppIconBadge(pkg = finding.pkg, size = 32.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = appLabel,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    AttentionFindingPill(finding = finding)
                }
                Text(
                    text = finding.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = PermIcons.ChevronRight,
                contentDescription = null,
                tint = PermPalette.textSecondary(isDark).copy(alpha = 0.55f),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun AppRankRow(
    rank: Int,
    item: AppRankItem,
    appLabel: String,
    maxTotal: Int,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val bgColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    val interactionSource = remember(item.pkg) { MutableInteractionSource() }

    val totalFraction = (item.total.toFloat() / maxTotal.toFloat()).coerceIn(0.06f, 1f)
    val fgCount = (item.total - item.bgCount).coerceAtLeast(0)
    val fgShare = if (item.total > 0) fgCount.toFloat() / item.total.toFloat() else 1f
    val bgShare = (1f - fgShare).coerceAtLeast(0f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidPressScale(interactionSource)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = accent),
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Text(
            text = "$rank",
            style = MonoStyle.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            ),
            color = if (rank <= 3) accent else PermPalette.textSecondary(isDark),
            modifier = Modifier.width(18.dp)
        )

        AppIconBadge(pkg = item.pkg, size = 32.dp)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = appLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = PermPalette.textPrimary(isDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (item.attentionCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(ModeColors.pillTextFor(PermMode.DENY, isDark))
                    )
                }

                Spacer(Modifier.weight(1f))

                Text(
                    text = buildString {
                        append("${item.total}")
                        if (item.blockedCount > 0) {
                            append(" · 拦 ${item.blockedCount}")
                        }
                    },
                    style = MonoStyle.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Dual FG (Indigo) + BG (Amber) proportional bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE2E8F5)
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(totalFraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                ) {
                    if (fgShare > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(fgShare)
                                .fillMaxHeight()
                                .background(accent)
                        )
                    }
                    if (bgShare > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(bgShare)
                                .fillMaxHeight()
                                .background(bgColor)
                        )
                    }
                }
            }
        }

        Icon(
            imageVector = PermIcons.ChevronRight,
            contentDescription = null,
            tint = PermPalette.textSecondary(isDark).copy(alpha = 0.55f),
            modifier = Modifier.size(14.dp)
        )
    }
}

private fun formatAvg(avg: Float): String {
    if (avg <= 0f) return "0"
    return when {
        avg >= 10_000f -> String.format(Locale.US, "%.1fk", avg / 1000f)
        avg >= 10f -> String.format(Locale.US, "%.0f", avg)
        else -> String.format(Locale.US, "%.1f", avg)
    }
}

private fun formatCompactMetricCount(value: Int): String = when {
    value >= 100_000 -> "${value / 1000}k"
    value >= 10_000 -> String.format(Locale.US, "%.1fk", value / 1000.0)
    else -> value.toString()
}

// ─────────────────────────────────────────────────────────────────────────────
// Crafted Log Event BentoCard (Background Tag + Burst Repeat ×N Badge)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun LogBentoCard(
    event: PermEvent,
    appLabel: String,
    appLabels: Map<String, String>,
    formattedTime: String,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val opLabel = PermCatalog.labelForOp(event.op)
    val humanDetail = remember(event.op, event.detail, event.action, appLabels) {
        humanizeEventDetail(event.op, event.detail, appLabels, event.action)
    }
    val actionLabel = humanizeActionResult(event.action)
    val actionBg = ModeColors.pillBgForAction(event.action, isDark)
    val actionText = ModeColors.pillTextForAction(event.action, isDark)
    val isTrackerBlock = PermCatalog.normalizeOpName(event.op) == "TRACKER_BLOCK"
    val isDeny = event.action.equals("DENY", ignoreCase = true)

    BentoCard(
        onClick = onClick,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppIconBadge(pkg = event.pkg, size = 34.dp)

            Text(
                text = appLabel,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = PermPalette.textPrimary(isDark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (event.isBackground) {
                SoftPill(
                    text = "后台",
                    bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                    textColor = ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                )
            }

            SoftPill(
                text = actionLabel,
                bg = actionBg,
                textColor = actionText
            )

            if (event.count > 1) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(PermPalette.accentSoft(isDark))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "×${event.count}",
                        style = MonoStyle.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = PermPalette.accent(isDark),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = humanDetail,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = PermPalette.textSecondary(isDark),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (isDeny) {
            Spacer(Modifier.height(8.dp))
            val bannerBg = if (isTrackerBlock) {
                PermPalette.warningContainer(isDark)
            } else {
                ModeColors.pillBgFor(PermMode.DENY, isDark)
            }
            val bannerFg = if (isTrackerBlock) {
                PermPalette.warningText(isDark)
            } else {
                ModeColors.pillTextFor(PermMode.DENY, isDark)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(bannerBg)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = PermIcons.ShieldAlert,
                    contentDescription = null,
                    tint = bannerFg,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (isTrackerBlock) {
                        "该追踪域名已被黑洞拦截，点此卡片可一键放行或移除规则"
                    } else {
                        "该次请求已被彻底拒绝，点此卡片可随时调整为返回空或仅前台"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = bannerFg,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SoftPill(
                text = opLabel,
                bg = PermPalette.accentSoft(isDark),
                textColor = PermPalette.accent(isDark)
            )

            Text(
                text = formattedTime,
                style = MonoStyle.copy(fontSize = 11.5.sp),
                color = PermPalette.textSecondary(isDark),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private val HIDDEN_COUNT_REGEX = Regex("hidden\\s*=\\s*(\\d+)", RegexOption.IGNORE_CASE)
private val PROBE_PKG_REGEX = Regex("(?:getPackageInfo|getApplicationInfo)\\s*\\(\\s*([^)\\s,]+)", RegexOption.IGNORE_CASE)
private val CJK_REGEX = Regex("[\\u4E00-\\u9FFF]")

internal fun humanizeActionResult(action: String): String = when (action.uppercase()) {
    "ALLOW" -> "放行"
    "FG_BLOCK" -> "后台拦截"
    "IGNORE" -> "返回空"
    "DENY" -> "已拒绝"
    "FAKE" -> "伪装数据"
    else -> ModeColors.labelForAction(action)
}

internal fun humanizeEventDetail(
    op: String,
    rawDetail: String,
    appLabels: Map<String, String> = emptyMap(),
    action: String = ""
): String {
    val detail = rawDetail.trim()
    val lower = detail.lowercase()
    val normOp = PermCatalog.normalizeOpName(op)
    val upperAction = action.trim().uppercase()
    val isFake = upperAction == "FAKE" || lower.contains("fake")

    fun actionFallback(): String = when (upperAction) {
        "ALLOW" -> "正常调用「${PermCatalog.labelForOp(op)}」"
        "FG_BLOCK" -> "后台调用被拦截"
        "IGNORE" -> "调用已静默返回空数据"
        "DENY" -> "权限请求已被拒绝"
        "FAKE" -> "调用已返回伪装数据"
        else -> "系统权限检查"
    }

    if (detail.isNotEmpty()) {
        val hiddenCount = HIDDEN_COUNT_REGEX.find(detail)?.groupValues?.getOrNull(1)
        when {
            lower.contains("getinstalledpackages") ||
                lower.contains("getinstalledapplications") ||
                lower.contains("queryintentactivities") -> {
                val hiddenNum = hiddenCount?.toIntOrNull() ?: 0
                return if (hiddenNum > 0) {
                    "扫描应用列表（已隐藏 $hiddenNum 个软件）"
                } else {
                    "查询已安装应用列表（已过滤隐藏）"
                }
            }

            lower.contains("getpackageinfo") || lower.contains("getapplicationinfo") -> {
                val rawArg = PROBE_PKG_REGEX.find(detail)?.groupValues?.getOrNull(1)
                val targetPkg = rawArg?.substringAfter('=')?.trim().orEmpty()
                return if (targetPkg.isNotEmpty()) {
                    val targetName = appLabels[targetPkg] ?: targetPkg
                    "探测是否安装了「$targetName」"
                } else {
                    "探测其他软件是否安装"
                }
            }

            lower.contains("setprimaryclip") -> return "尝试写入剪贴板"

            lower.contains("getprimaryclip") ||
                lower.contains("hasprimaryclip") ||
                lower.contains("hasclipboardtext") -> {
                return "尝试读取剪贴板"
            }

            lower.contains("android_id") || lower.contains("settingsprovider") -> {
                return if (isFake) "读取设备 Android ID（已返回伪装 ID）" else "读取设备 Android ID"
            }

            lower.contains("lpm.getlastlocation") ||
                lower.contains("getlastlocation") ||
                lower.contains("deliverlocation") ||
                lower.contains("acceptlocationchange") ||
                lower.contains("processreportedlocation") ||
                lower.contains("locationlistener") ||
                lower.contains("requestlocationupdates") ||
                lower.contains("getcurrentlocation") -> {
                return if (isFake) "读取位置信息（已返回模拟位置）" else "获取位置信息"
            }

            lower == "fake" || lower.startsWith("fake(") || lower.startsWith("fake:") -> {
                return when {
                    normOp.contains("LOCATION") -> "读取位置信息（已返回模拟位置）"
                    normOp == "ANDROID_ID" -> "读取设备 Android ID（已返回伪装 ID）"
                    else -> "读取「${PermCatalog.labelForOp(op)}」（已返回伪装数据）"
                }
            }

            lower.contains("linear_acceleration") -> return "调用线性加速度传感器"
            lower.contains("accelerometer") -> return "调用加速度传感器（摇一摇）"
            lower.contains("gravity") -> return "调用重力传感器"
            lower.contains("gyroscope") -> return "调用陀螺仪传感器"
            lower.contains("rotation_vector") -> return "调用旋转方向传感器"
            lower.contains("orientation") -> return "调用方向传感器"
            lower.contains("significant_motion") -> return "监听设备晃动"

            lower == "appops-check" || lower.startsWith("appops-check") -> {
                return "检查是否拥有此权限"
            }

            lower == "appops-proxy" || lower.startsWith("appops-proxy") -> {
                return "代理读取隐私数据"
            }

            lower == "appops" || lower.startsWith("appops-") || lower.startsWith("appops:") -> {
                return actionFallback()
            }

            CJK_REGEX.containsMatchIn(detail) -> return detail
        }
    }

    return when (normOp) {
        "GET_INSTALLED_APPS" -> "查询已安装应用列表（已过滤隐藏）"
        "READ_CLIPBOARD" -> "尝试读取剪贴板"
        "WRITE_CLIPBOARD" -> "尝试写入剪贴板"
        "FINE_LOCATION", "COARSE_LOCATION", "MONITOR_LOCATION" -> {
            if (isFake) "读取位置信息（已返回模拟位置）" else "获取位置信息"
        }
        "MOTION_SENSORS" -> "调用重力/运动传感器（摇一摇）"
        "ANDROID_ID" -> if (isFake) "读取设备 Android ID（已返回伪装 ID）" else "读取设备 Android ID"
        "TRACKER_BLOCK" -> if (detail.isNotEmpty()) "拦截追踪请求：$detail" else "拦截追踪/广告域名请求"
        else -> actionFallback()
    }
}

private fun formatRelativeTime(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    val diffSec = ((System.currentTimeMillis() - tsMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 10L -> "刚刚"
        diffSec < 60L -> "${diffSec}秒前"
        diffSec < 3600L -> "${diffSec / 60L}分钟前"
        diffSec < 86400L -> "${diffSec / 3600L}小时前"
        else -> "${diffSec / 86400L}天前"
    }
}
