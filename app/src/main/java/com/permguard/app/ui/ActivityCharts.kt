package com.permguard.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.data.AttentionFinding
import com.permguard.app.data.AttentionKind
import com.permguard.app.data.CategoryBreakdownItem
import com.permguard.app.data.StatsRange
import com.permguard.app.data.TrendBucket
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermCategory
import kotlin.math.max
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────────────────────
// 1. StatsRangeSelector — 3-Way Sliding Porcelain / Obsidian Time Range Picker
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun StatsRangeSelector(
    selected: StatsRange,
    onSelect: (StatsRange) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val haptic = LocalHapticFeedback.current
    val ranges = StatsRange.entries
    val selectedIndex = ranges.indexOf(selected).coerceAtLeast(0)

    val trackShape = RoundedCornerShape(14.dp)
    val thumbShape = RoundedCornerShape(11.dp)
    val trackFill = PermPalette.cardHigh(isDark)
    val trackBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.85f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(trackShape)
            .background(trackFill, trackShape)
            .border(0.8.dp, trackBorder, trackShape)
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / ranges.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
            label = "statsRangeOffset"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(thumbShape)
                .background(
                    if (isDark) PermPalette.accentSoft(true) else Color.White.copy(alpha = 0.96f),
                    thumbShape
                )
                .border(
                    width = 0.85.dp,
                    color = if (isDark) PermPalette.accent(true).copy(alpha = 0.45f) else Color.White,
                    shape = thumbShape
                )
        )

        Row(modifier = Modifier.fillMaxSize()) {
            ranges.forEach { range ->
                val isSelected = range == selected
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        PermPalette.onPrimaryContainer(isDark)
                    } else {
                        PermPalette.textSecondary(isDark)
                    },
                    animationSpec = tween(160),
                    label = "statsRangeText"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(thumbShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (!isSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(range)
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = range.label,
                        color = textColor,
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. ActivityTrendBarChart — Stacked FG/BG Rounded Canvas Bar Chart
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ActivityTrendBarChart(
    buckets: List<TrendBucket>,
    showBlockedOnly: Boolean = false,
    height: Dp = 128.dp,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val fgColor = PermPalette.accent(isDark)
    val bgColor = PermPalette.warning(isDark)
    val blockedColor = PermPalette.error(isDark)
    val gridColor = PermPalette.subtleDivider(isDark)
    val axisTextColor = PermPalette.mutedText(isDark)

    val maxVal = remember(buckets, showBlockedOnly) {
        buckets.maxOfOrNull { if (showBlockedOnly) it.blockedCount else it.total } ?: 0
    }
    val hasData = maxVal > 0 && buckets.isNotEmpty()
    val chartCeiling = remember(maxVal) {
        when {
            maxVal <= 4 -> 4
            maxVal <= 10 -> ((maxVal + 1) / 2) * 2
            else -> ((maxVal + 3) / 4) * 4
        }
    }
    val midTick = chartCeiling / 2
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

    val revealProgress by animateFloatAsState(
        targetValue = if (hasData) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "trendChartReveal"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Compact Legend Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (showBlockedOnly) {
                    ChartLegendDot(color = blockedColor, label = "拦截 / 拒绝")
                } else {
                    ChartLegendDot(color = fgColor, label = "前台")
                    ChartLegendDot(color = bgColor, label = "后台")
                }
            }
            Text(
                text = if (hasData) "峰值 $maxVal" else "暂无波动",
                style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                color = axisTextColor,
                maxLines = 1,
                softWrap = false
            )
        }

        // Chart Area + Left Y-Axis
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Y-Axis Labels
            Column(
                modifier = Modifier
                    .width(34.dp)
                    .fillMaxHeight()
                    .padding(end = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = if (hasData) formatCompactAxis(chartCeiling) else "—",
                    style = MonoStyle.copy(fontSize = 10.sp),
                    color = axisTextColor,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = if (hasData) formatCompactAxis(midTick) else "",
                    style = MonoStyle.copy(fontSize = 10.sp),
                    color = axisTextColor,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "0",
                    style = MonoStyle.copy(fontSize = 10.sp),
                    color = axisTextColor,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Stacked Bar Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas

                    val topPad = 4.dp.toPx()
                    val bottomPad = 2.dp.toPx()
                    val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)
                    val baseY = h - bottomPad
                    val midY = topPad + usableH / 2f

                    drawLine(
                        color = gridColor,
                        start = Offset(0f, topPad),
                        end = Offset(w, topPad),
                        strokeWidth = 0.8.dp.toPx(),
                        pathEffect = dashEffect
                    )
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, midY),
                        end = Offset(w, midY),
                        strokeWidth = 0.8.dp.toPx(),
                        pathEffect = dashEffect
                    )
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, baseY),
                        end = Offset(w, baseY),
                        strokeWidth = 1.dp.toPx()
                    )

                    if (!hasData || buckets.isEmpty()) return@Canvas

                    val count = buckets.size
                    val slotW = w / count.toFloat()
                    val gap = when {
                        count <= 7 -> slotW * 0.34f
                        count <= 24 -> (slotW * 0.28f).coerceAtLeast(2.dp.toPx())
                        else -> (slotW * 0.26f).coerceAtLeast(1.5.dp.toPx())
                    }
                    val barW = (slotW - gap).coerceIn(2.dp.toPx(), 24.dp.toPx())
                    val cornerPx = (barW * 0.38f).coerceAtMost(4.dp.toPx())
                    val minVisibleH = 2.dp.toPx()
                    val segmentGapPx = 1.dp.toPx()

                    buckets.forEachIndexed { index, bucket ->
                        val left = index * slotW + (slotW - barW) / 2f
                        if (showBlockedOnly) {
                            val v = bucket.blockedCount
                            if (v > 0) {
                                val rawH = (v.toFloat() / chartCeiling.toFloat()) * usableH * revealProgress
                                val barH = rawH.coerceAtLeast(minVisibleH)
                                drawRoundRect(
                                    color = blockedColor,
                                    topLeft = Offset(left, baseY - barH),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                                )
                            }
                        } else {
                            val total = bucket.total
                            if (total > 0) {
                                val totalH = ((total.toFloat() / chartCeiling.toFloat()) * usableH * revealProgress)
                                    .coerceAtLeast(minVisibleH)
                                val fgRatio = bucket.fgCount.toFloat() / total.toFloat()
                                val fgH = if (bucket.fgCount > 0) (totalH * fgRatio).coerceAtLeast(minVisibleH) else 0f
                                val bgH = if (bucket.bgCount > 0) (totalH - fgH).coerceAtLeast(minVisibleH) else 0f

                                if (bucket.fgCount > 0 && bucket.bgCount > 0) {
                                    // Draw FG bottom segment & BG top segment with subtle clean split
                                    val clampedFgH = fgH.coerceAtMost((totalH - minVisibleH).coerceAtLeast(minVisibleH))
                                    val clampedBgH = (totalH - clampedFgH - segmentGapPx).coerceAtLeast(minVisibleH * 0.8f)
                                    drawRoundRect(
                                        color = fgColor,
                                        topLeft = Offset(left, baseY - clampedFgH),
                                        size = Size(barW, clampedFgH),
                                        cornerRadius = CornerRadius(cornerPx * 0.65f, cornerPx * 0.65f)
                                    )
                                    drawRoundRect(
                                        color = bgColor,
                                        topLeft = Offset(left, baseY - clampedFgH - segmentGapPx - clampedBgH),
                                        size = Size(barW, clampedBgH),
                                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                                    )
                                } else if (bucket.fgCount > 0) {
                                    drawRoundRect(
                                        color = fgColor,
                                        topLeft = Offset(left, baseY - totalH),
                                        size = Size(barW, totalH),
                                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                                    )
                                } else {
                                    drawRoundRect(
                                        color = bgColor,
                                        topLeft = Offset(left, baseY - totalH),
                                        size = Size(barW, totalH),
                                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                                    )
                                }
                            }
                        }
                    }
                }

                if (!hasData) {
                    Text(
                        text = if (showBlockedOnly) "该时段无拦截事件" else "该时段暂无行为记录",
                        style = MaterialTheme.typography.bodySmall,
                        color = axisTextColor
                    )
                }
            }
        }

        // Sparse X-Axis Labels aligned cleanly with chart area
        if (buckets.isNotEmpty()) {
            val shownIndices = remember(buckets.size) {
                computeSparseAxisIndices(buckets.size)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 34.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                shownIndices.forEach { idx ->
                    val label = buckets.getOrNull(idx)?.label.orEmpty()
                    Text(
                        text = label,
                        style = MonoStyle.copy(fontSize = 10.sp),
                        color = axisTextColor,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(color: Color, label: String) {
    val isDark = LocalIsDarkTheme.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = PermPalette.textSecondary(isDark),
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun computeSparseAxisIndices(count: Int): List<Int> {
    if (count <= 0) return emptyList()
    if (count <= 7) return (0 until count).toList()
    if (count <= 24) {
        val last = count - 1
        return listOf(0, (count * 0.25f).roundToInt(), (count * 0.5f).roundToInt(), (count * 0.75f).roundToInt(), last)
            .distinct()
            .filter { it in 0..last }
    }
    val last = count - 1
    val step = max(1, count / 5)
    val result = mutableListOf<Int>()
    var i = 0
    while (i < last) {
        result += i
        i += step
    }
    if (result.lastOrNull() != last) {
        if (result.isNotEmpty() && last - result.last() < step / 2) {
            result[result.lastIndex] = last
        } else {
            result += last
        }
    }
    return result
}

private fun formatCompactAxis(value: Int): String = when {
    value >= 10_000 -> "${value / 1000}k"
    value >= 1_000 -> {
        val tenths = (value / 100f).roundToInt()
        val whole = tenths / 10
        val frac = tenths % 10
        if (frac == 0) "${whole}k" else "$whole.${frac}k"
    }
    else -> value.toString()
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. ForegroundBackgroundRatioBar — Dual-Segment 8dp FG/BG Proportion Capsule
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ForegroundBackgroundRatioBar(
    fgCount: Int,
    bgCount: Int,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val total = (fgCount + bgCount).coerceAtLeast(0)
    val fgFractionTarget = if (total > 0) fgCount.toFloat() / total.toFloat() else 0f
    val bgFractionTarget = if (total > 0) bgCount.toFloat() / total.toFloat() else 0f

    val fgFraction by animateFloatAsState(
        targetValue = fgFractionTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "fgRatio"
    )
    val bgFraction by animateFloatAsState(
        targetValue = bgFractionTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "bgRatio"
    )

    val fgPct = if (total > 0) (fgFractionTarget * 100f).roundToInt() else 0
    val bgPct = if (total > 0) (100 - fgPct).coerceAtLeast(0) else 0

    val fgColor = PermPalette.accent(isDark)
    val bgColor = PermPalette.warning(isDark)
    val trackColor = PermPalette.cardHigh(isDark)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(fgColor)
                )
                Text(
                    text = "前台 $fgPct%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = PermPalette.textPrimary(isDark),
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "($fgCount)",
                    style = MonoStyle.copy(fontSize = 11.sp),
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(bgColor)
                )
                Text(
                    text = "后台 $bgPct%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = PermPalette.textPrimary(isDark),
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "($bgCount)",
                    style = MonoStyle.copy(fontSize = 11.sp),
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 1
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(trackColor, CircleShape)
        ) {
            if (total > 0) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(if (fgCount > 0 && bgCount > 0) 2.dp else 0.dp)
                ) {
                    if (fgFraction > 0.001f) {
                        Box(
                            modifier = Modifier
                                .weight(fgFraction.coerceAtLeast(0.02f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(fgColor)
                        )
                    }
                    if (bgFraction > 0.001f) {
                        Box(
                            modifier = Modifier
                                .weight(bgFraction.coerceAtLeast(0.02f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(bgColor)
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. AttentionFindingPill — Restrained Anomaly Badge with Status Dot
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun AttentionFindingPill(
    finding: AttentionFinding,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val (bg, fg, dot) = when (finding.kind) {
        AttentionKind.BACKGROUND_ACCESS -> Triple(
            PermPalette.warningContainer(isDark),
            PermPalette.warningText(isDark),
            PermPalette.warning(isDark)
        )
        AttentionKind.FREQUENT_ACCESS -> Triple(
            PermPalette.accentSoft(isDark),
            PermPalette.onPrimaryContainer(isDark),
            PermPalette.accent(isDark)
        )
        AttentionKind.FREQUENT_DENIED -> Triple(
            PermPalette.errorContainer(isDark),
            PermPalette.errorText(isDark),
            PermPalette.error(isDark)
        )
    }

    val shape = RoundedCornerShape(999.dp)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.85f)
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .let { base -> if (onClick != null) base.liquidPressScale(interactionSource) else base }
            .clip(shape)
            .background(bg, shape)
            .border(0.75.dp, borderColor, shape)
            .let { base ->
                if (onClick != null) {
                    base.clickable(
                        interactionSource = interactionSource,
                        indication = ripple(color = fg),
                        onClick = onClick
                    )
                } else {
                    base
                }
            }
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dot)
        )
        Text(
            text = finding.kind.label,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 5. CategoryBreakdownList — Expandable PermCategory Proportional Breakdown
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun CategoryBreakdownList(
    items: List<CategoryBreakdownItem>,
    onClickOp: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    if (items.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "该时段暂无分类行为记录",
                style = MaterialTheme.typography.bodySmall,
                color = PermPalette.mutedText(isDark)
            )
        }
        return
    }

    val expandedCategories = remember { mutableStateMapOf<PermCategory, Boolean>() }
    val maxCategoryTotal = remember(items) {
        (items.maxOfOrNull { it.total } ?: 1).coerceAtLeast(1)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        items.forEachIndexed { index, item ->
            val expanded = expandedCategories[item.category] == true
            val chevronRotation by animateFloatAsState(
                targetValue = if (expanded) 90f else 0f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "catChevron"
            )
            val barFillRatio = (item.total.toFloat() / maxCategoryTotal.toFloat()).coerceIn(0.04f, 1f)
            val bgRatioInBar = if (item.total > 0) (item.bgCount.toFloat() / item.total.toFloat()).coerceIn(0f, 1f) else 0f
            val fgRatioInBar = (1f - bgRatioInBar).coerceIn(0f, 1f)

            val (iconTint, iconBg) = categoryAccentColors(item.category, isDark)

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = PermPalette.accent(isDark)),
                            onClick = { expandedCategories[item.category] = !expanded }
                        )
                        .padding(vertical = 11.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TintedIconBox(
                        icon = PermIcons.iconForCategory(item.category),
                        tint = iconTint,
                        bg = iconBg,
                        size = 34.dp,
                        cornerRadius = 10.dp
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = item.category.label,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = PermPalette.textPrimary(isDark),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.weight(1f))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${item.total} 次",
                                    style = MonoStyle.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                                    color = PermPalette.textPrimary(isDark),
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (item.bgCount > 0) {
                                    Text(
                                        text = "后台 ${item.bgCount}",
                                        style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                        color = PermPalette.warningText(isDark),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                if (item.blockedCount > 0) {
                                    Text(
                                        text = "拦截 ${item.blockedCount}",
                                        style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                        color = PermPalette.errorText(isDark),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        // Proportional horizontal fill bar (FG + BG split)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(PermPalette.cardHigh(isDark), CircleShape)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth(barFillRatio)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                            ) {
                                if (fgRatioInBar > 0.001f) {
                                    Box(
                                        modifier = Modifier
                                            .weight(fgRatioInBar)
                                            .fillMaxHeight()
                                            .background(PermPalette.accent(isDark))
                                    )
                                }
                                if (bgRatioInBar > 0.001f) {
                                    Box(
                                        modifier = Modifier
                                            .weight(bgRatioInBar)
                                            .fillMaxHeight()
                                            .background(PermPalette.warning(isDark))
                                    )
                                }
                            }
                        }
                    }

                    Icon(
                        imageVector = PermIcons.ChevronRight,
                        contentDescription = if (expanded) "收起" else "展开",
                        tint = PermPalette.textSecondary(isDark).copy(alpha = 0.65f),
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }

                // Expandable per-op details (exact sibling fadeIn + expandVertically transition)
                AnimatedVisibility(
                    visible = expanded && item.ops.isNotEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 46.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        item.ops.forEach { opItem ->
                            val rowInteraction = remember { MutableInteractionSource() }
                            val opRowShape = RoundedCornerShape(12.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .let { base -> if (onClickOp != null) base.liquidPressScale(rowInteraction) else base }
                                    .clip(opRowShape)
                                    .background(PermPalette.cardHigh(isDark), opRowShape)
                                    .let { base ->
                                        if (onClickOp != null) {
                                            base.clickable(
                                                interactionSource = rowInteraction,
                                                indication = ripple(color = PermPalette.accent(isDark)),
                                                onClick = { onClickOp(opItem.op) }
                                            )
                                        } else {
                                            base
                                        }
                                    }
                                    .padding(horizontal = 11.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = PermIcons.iconForOp(opItem.op),
                                    contentDescription = null,
                                    tint = PermPalette.textSecondary(isDark),
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = PermCatalog.labelForOp(opItem.op),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = PermPalette.textPrimary(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${opItem.total}次",
                                    style = MonoStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                                    color = PermPalette.textPrimary(isDark),
                                    maxLines = 1
                                )
                                if (opItem.bgCount > 0) {
                                    Text(
                                        text = "后台${opItem.bgCount}",
                                        style = MonoStyle.copy(fontSize = 10.5.sp),
                                        color = PermPalette.warningText(isDark),
                                        maxLines = 1
                                    )
                                }
                                if (opItem.blockedCount > 0) {
                                    Text(
                                        text = "拦${opItem.blockedCount}",
                                        style = MonoStyle.copy(fontSize = 10.5.sp),
                                        color = PermPalette.errorText(isDark),
                                        maxLines = 1
                                    )
                                }
                                if (onClickOp != null) {
                                    Icon(
                                        imageVector = PermIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = PermPalette.mutedText(isDark),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (index < items.lastIndex) {
                HairlineDivider(startIndent = 46.dp)
            }
        }
    }
}

private fun categoryAccentColors(category: PermCategory, isDark: Boolean): Pair<Color, Color> = when (category) {
    PermCategory.PRIVACY -> PermPalette.onPrimaryContainer(isDark) to PermPalette.accentSoft(isDark)
    PermCategory.LOCATION_SENSOR -> PermPalette.accentCyan(isDark) to PermPalette.accentCyanContainer(isDark)
    PermCategory.MEDIA_STORAGE -> PermPalette.warningText(isDark) to PermPalette.warningContainer(isDark)
    PermCategory.BEHAVIOR -> PermPalette.successText(isDark) to PermPalette.successContainer(isDark)
}
