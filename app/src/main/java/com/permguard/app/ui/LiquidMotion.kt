package com.permguard.app.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────────────────────
// 0. Exact Dock Progress -> HorizontalPager Mapping (`#128` Section 4)
// ─────────────────────────────────────────────────────────────────────────────

fun dockProgressToPage(rawProgress: Float, tabsCount: Int): Pair<Int, Float> {
    val maxIdx = (tabsCount - 1).coerceAtLeast(0)
    val clamped = rawProgress.coerceIn(0f, maxIdx.toFloat())
    val targetPage = clamped.roundToInt().coerceIn(0, maxIdx)
    val offsetFraction = (clamped - targetPage.toFloat()).coerceIn(-0.5f, 0.5f)
    return targetPage to offsetFraction
}

// ─────────────────────────────────────────────────────────────────────────────
// 1. Tactile Button / Card Press Bounce (0.96f, damping = 0.62, stiffness = 400)
// ─────────────────────────────────────────────────────────────────────────────

fun Modifier.liquidPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 400f),
        label = "liquidPressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. Touch-Following InteractiveHighlight AGSL Shader (API 33+ with fallback)
// ─────────────────────────────────────────────────────────────────────────────

private const val INTERACTIVE_HIGHLIGHT_AGSL = """
    uniform float2 size;
    layout(color) uniform half4 color;
    uniform float radius;
    uniform float2 position;
    half4 main(float2 coord) {
        float dist = distance(coord, position);
        float intensity = smoothstep(radius, radius * 0.5, dist);
        return color * intensity;
    }
"""

@Stable
class InteractiveHighlightState(
    private val scope: CoroutineScope
) {
    private val highlightSpec = spring<Float>(dampingRatio = 0.50f, stiffness = 300f)
    private val offsetSpec = spring<Offset>(dampingRatio = 0.50f, stiffness = 300f)
    private var pressJob: Job? = null
    private var offsetJob: Job? = null

    val pressProgressAnim = Animatable(0f)
    val offsetAnim = Animatable(Offset.Zero, Offset.VectorConverter)

    val pressProgress: Float get() = pressProgressAnim.value
    val offset: Offset get() = offsetAnim.value

    fun onDown(position: Offset) {
        offsetJob?.cancel()
        offsetJob = scope.launch { offsetAnim.snapTo(position) }
        pressJob?.cancel()
        pressJob = scope.launch { pressProgressAnim.animateTo(1f, highlightSpec) }
    }

    fun onMove(position: Offset) {
        offsetJob?.cancel()
        offsetJob = scope.launch { offsetAnim.animateTo(position, offsetSpec) }
    }

    fun onRelease() {
        pressJob?.cancel()
        pressJob = scope.launch { pressProgressAnim.animateTo(0f, highlightSpec) }
    }
}

@Composable
fun rememberInteractiveHighlight(): InteractiveHighlightState {
    val scope = rememberCoroutineScope()
    return remember(scope) { InteractiveHighlightState(scope) }
}

fun Modifier.interactiveHighlight(
    state: InteractiveHighlightState
): Modifier = composed {
    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(INTERACTIVE_HIGHLIGHT_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val shaderBrush = remember(runtimeShader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runtimeShader != null) {
            ShaderBrush(runtimeShader)
        } else {
            null
        }
    }

    this
        .pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                state.onDown(down.position)
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                    if (change == null || !change.pressed) {
                        state.onRelease()
                        break
                    }
                    state.onMove(change.position)
                }
            }
        }
        .drawWithContent {
            drawContent()
            val progress = state.pressProgress
            if (progress <= 0.002f) return@drawWithContent

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runtimeShader != null && shaderBrush != null) {
                val glowColor = Color.White.copy(alpha = 0.15f * progress)
                val radius = (size.minDimension * 1.5f).coerceAtLeast(1f)
                val pos = state.offset
                runtimeShader.setFloatUniform("size", size.width, size.height)
                runtimeShader.setColorUniform(
                    "color",
                    android.graphics.Color.argb(
                        glowColor.alpha,
                        glowColor.red,
                        glowColor.green,
                        glowColor.blue
                    )
                )
                runtimeShader.setFloatUniform("radius", radius)
                runtimeShader.setFloatUniform("position", pos.x, pos.y)
                drawRect(color = Color.White.copy(alpha = 0.08f * progress))
                drawRect(brush = shaderBrush)
            } else {
                drawRect(color = Color.White.copy(alpha = 0.25f * progress))
            }
        }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. DampedDragAnimation — Zero-Lag snapTo() Drag + Exact 5 SpringSpecs Release
// ─────────────────────────────────────────────────────────────────────────────

@Stable
class DampedDragAnimation(
    initialValue: Float,
    private val scope: CoroutineScope
) {
    private val valueSpec = spring<Float>(dampingRatio = 0.72f, stiffness = 520f, visibilityThreshold = 0.001f)
    private val velocitySpec = spring<Float>(dampingRatio = 0.55f, stiffness = 340f, visibilityThreshold = 0.01f)
    private val pressProgressSpec = spring<Float>(dampingRatio = 0.78f, stiffness = 560f, visibilityThreshold = 0.001f)
    private val scaleXSpec = spring<Float>(dampingRatio = 0.62f, stiffness = 420f, visibilityThreshold = 0.001f)
    private val scaleYSpec = spring<Float>(dampingRatio = 0.68f, stiffness = 450f, visibilityThreshold = 0.001f)

    val valueAnim = Animatable(initialValue)
    val velocityAnim = Animatable(0f)
    val pressProgressAnim = Animatable(0f)
    val scaleXAnim = Animatable(1f)
    val scaleYAnim = Animatable(1f)

    var isDragging by mutableStateOf(false)
        private set

    var isSettlingFromTabGesture by mutableStateOf(false)
        private set

    /**
     * Live drag velocity in tab-units/sec (tracked without spawning competing animateTo coroutines).
     */
    var velocity by mutableFloatStateOf(0f)
        private set

    private var valueJob: Job? = null
    private var pressJob: Job? = null
    private var velocityJob: Job? = null

    val value: Float get() = valueAnim.value
    val pressProgress: Float get() = pressProgressAnim.value

    val jellyScaleX: Float
        get() {
            val base = lerp(1f, 1.20f, pressProgressAnim.value) * scaleXAnim.value
            val v = (if (isDragging) (velocity / 4f).coerceIn(-3f, 3f) else velocityAnim.value) / 10f
            return base / (1f - (0.75f * v).coerceIn(-0.2f, 0.2f))
        }

    val jellyScaleY: Float
        get() {
            val base = lerp(1f, 1.20f, pressProgressAnim.value) * scaleYAnim.value
            val v = (if (isDragging) (velocity / 4f).coerceIn(-3f, 3f) else velocityAnim.value) / 10f
            return base * (1f - (0.25f * v).coerceIn(-0.2f, 0.2f))
        }

    fun onPressStart(startValue: Float) {
        isDragging = true
        isSettlingFromTabGesture = true
        velocity = 0f
        valueJob?.cancel()
        pressJob?.cancel()
        velocityJob?.cancel()
        scope.launch { valueAnim.snapTo(startValue) }
        pressJob = scope.launch { pressProgressAnim.animateTo(1f, pressProgressSpec) }
        scope.launch { scaleXAnim.animateTo(1f, scaleXSpec) }
        scope.launch { scaleYAnim.animateTo(1f, scaleYSpec) }
    }

    /**
     * Zero-lag direct snapTo() during active drag (UNDISPATCHED runs synchronously on the current frame,
     * with no competing animateTo coroutines).
     */
    fun snapDragImmediate(targetFraction: Float, velocityTabsPerSec: Float) {
        velocity = velocityTabsPerSec.coerceIn(-12f, 12f)
        valueJob?.cancel()
        valueJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            valueAnim.snapTo(targetFraction)
        }
    }

    fun onRelease(targetIndex: Int, wasQuickTap: Boolean) {
        isDragging = false
        isSettlingFromTabGesture = true
        val delta = targetIndex.toFloat() - valueAnim.value
        val releaseDeformVelocity = if (wasQuickTap && abs(delta) >= 0.4f) {
            (delta * 1.35f).coerceIn(-2.4f, 2.4f)
        } else {
            (velocity / 4f).coerceIn(-2.8f, 2.8f)
        }
        velocity = 0f

        valueJob?.cancel()
        pressJob?.cancel()
        velocityJob?.cancel()

        // Snappy immediate spring release (0.72 / 520) — never waits for threshold
        valueJob = scope.launch {
            try {
                valueAnim.animateTo(targetIndex.toFloat(), valueSpec)
            } finally {
                if (!isDragging) {
                    isSettlingFromTabGesture = false
                }
            }
        }

        // Smooth velocity jelly recoil back to 0 (0.55 / 340)
        velocityJob = scope.launch {
            velocityAnim.snapTo(releaseDeformVelocity)
            velocityAnim.animateTo(0f, velocitySpec)
        }

        // Snappy pressProgress release (0.78 / 560)
        pressJob = scope.launch {
            pressProgressAnim.animateTo(0f, pressProgressSpec)
        }

        scope.launch { scaleXAnim.animateTo(1f, scaleXSpec) }
        scope.launch { scaleYAnim.animateTo(1f, scaleYSpec) }
    }

    fun syncFromExternalPagerSwipe(fraction: Float, deltaFraction: Float) {
        if (isDragging || isSettlingFromTabGesture) return
        valueJob?.cancel()
        velocityJob?.cancel()
        valueJob = scope.launch { valueAnim.snapTo(fraction) }
        val swipeVelocity = (deltaFraction * 18f).coerceIn(-2.5f, 2.5f)
        velocityJob = scope.launch {
            velocityAnim.snapTo(swipeVelocity)
            velocityAnim.animateTo(0f, velocitySpec)
        }
    }

    fun animateToTargetIfIdle(targetIndex: Int) {
        if (isDragging || isSettlingFromTabGesture) return
        val target = targetIndex.toFloat()
        if (abs(valueAnim.value - target) < 0.005f) return
        valueJob?.cancel()
        valueJob = scope.launch {
            valueAnim.animateTo(target, valueSpec)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. LiquidBottomTabs — Unclipped 1.20x Droplet + UP Delta + Flick Inertia
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (Int) -> Unit,
    tabsCount: Int,
    backdrop: Backdrop,
    pagerOffset: () -> Float = { selectedTabIndex().toFloat() },
    isPagerScrolling: () -> Boolean = { false },
    targetPage: () -> Int = selectedTabIndex,
    onDragFraction: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val currentSelectedIndex by rememberUpdatedState(selectedTabIndex)
    val currentTargetPage by rememberUpdatedState(targetPage)
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val currentOnDragFraction by rememberUpdatedState(onDragFraction)

    val safeTabsCount = tabsCount.coerceAtLeast(1)
    val maxIndex = (safeTabsCount - 1).toFloat()
    val dragAnim = remember(safeTabsCount) {
        DampedDragAnimation(currentSelectedIndex().toFloat().coerceIn(0f, maxIndex), scope)
    }
    val interactiveHighlight = rememberInteractiveHighlight()

    // Sync pill smoothly with HorizontalPager ONLY during active user pager swipes
    val livePagerFraction = pagerOffset().coerceIn(0f, maxIndex)
    val pagerScrolling = isPagerScrolling()
    var lastObservedPagerFraction by remember { mutableFloatStateOf(livePagerFraction) }

    LaunchedEffect(livePagerFraction, pagerScrolling) {
        val delta = livePagerFraction - lastObservedPagerFraction
        lastObservedPagerFraction = livePagerFraction
        if (pagerScrolling && !dragAnim.isDragging && !dragAnim.isSettlingFromTabGesture) {
            dragAnim.syncFromExternalPagerSwipe(livePagerFraction, delta)
        }
    }

    // Multi-tab target listener: tracks pagerState.targetPage cleanly when settled/jumping
    val liveTargetPage = currentTargetPage().coerceIn(0, safeTabsCount - 1)
    LaunchedEffect(liveTargetPage, pagerScrolling) {
        if (!pagerScrolling && !dragAnim.isDragging && !dragAnim.isSettlingFromTabGesture) {
            dragAnim.animateToTargetIfIdle(liveTargetPage)
        }
    }

    val barExportedBackdrop = rememberLayerBackdrop()
    val tabsRowBackdrop = rememberLayerBackdrop()
    val pillCombinedBackdrop = rememberCombinedBackdrop(barExportedBackdrop, tabsRowBackdrop)

    val barTint = if (isDark) Color(0xFF121626).copy(alpha = 0.45f) else Color(0xFFFAFAFA).copy(alpha = 0.45f)
    val baseContentColor = if (isDark) Color.White.copy(alpha = 0.88f) else Color(0xFF0F172A).copy(alpha = 0.86f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
    ) {
        val barWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val innerPaddingPx = with(density) { 4.dp.toPx() }
        val innerWidthPx = (barWidthPx - innerPaddingPx * 2f).coerceAtLeast(1f)
        val tabWidthDp = ((maxWidth - 8.dp) / safeTabsCount).coerceAtLeast(1.dp)
        val tabWidthPx = innerWidthPx / safeTabsCount
        val extraBarScalePx = with(density) { 16.dp.toPx() }

        val barPressProgress = dragAnim.pressProgress
        val barScale = 1f + (extraBarScalePx / barWidthPx) * barPressProgress

        // Outer container intentionally unclipped so 1.20x magnifying droplet + drop shadow float beyond 64dp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(safeTabsCount, tabWidthPx, innerPaddingPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startX = down.position.x
                        val tappedIndex = ((startX - innerPaddingPx) / tabWidthPx)
                            .toInt()
                            .coerceIn(0, safeTabsCount - 1)
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        var dragged = false
                        val startFraction = dragAnim.value.coerceIn(0f, maxIndex)
                        var currentFraction = startFraction

                        dragAnim.onPressStart(startFraction)
                        val touchSlop = viewConfiguration.touchSlop

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                // Exact #128 Section 4 UP-event final delta capture before stopping drag
                                if (change != null && dragged) {
                                    val finalDelta = change.positionChange()
                                    if (finalDelta != Offset.Zero) {
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        val finalFraction = ((change.position.x - innerPaddingPx) / tabWidthPx - 0.5f)
                                            .coerceIn(0f, maxIndex)
                                        currentFraction = finalFraction
                                        val finalVelTabs = (velocityTracker.calculateVelocity().x / tabWidthPx)
                                            .coerceIn(-12f, 12f)
                                        dragAnim.snapDragImmediate(finalFraction, finalVelTabs)
                                        currentOnDragFraction?.invoke(finalFraction)
                                    }
                                }

                                // Exact #128 Section 4 velocity inertia projection (`dragProgress + velocity * 0.06f`)
                                val target = if (dragged) {
                                    val velTabsPerSec = (velocityTracker.calculateVelocity().x / tabWidthPx)
                                        .coerceIn(-10f, 10f)
                                    val projected = currentFraction + velTabsPerSec * 0.06f
                                    projected.roundToInt().coerceIn(0, safeTabsCount - 1)
                                } else {
                                    tappedIndex
                                }
                                dragAnim.onRelease(targetIndex = target, wasQuickTap = !dragged)
                                if (target != currentSelectedIndex()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnTabSelected(target)
                                } else if (dragged) {
                                    currentOnTabSelected(target)
                                }
                                break
                            }

                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val totalDx = change.position.x - startX
                            if (!dragged && abs(totalDx) > touchSlop * 0.65f) {
                                dragged = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            if (dragged) {
                                change.consume()
                                val fingerFraction = ((change.position.x - innerPaddingPx) / tabWidthPx - 0.5f)
                                    .coerceIn(0f, maxIndex)
                                currentFraction = fingerFraction
                                val velTabsPerSec = (velocityTracker.calculateVelocity().x / tabWidthPx)
                                    .coerceIn(-12f, 12f)
                                dragAnim.snapDragImmediate(fingerFraction, velTabsPerSec)
                                currentOnDragFraction?.invoke(fingerFraction)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // Background capsule bar (Kyant0 AGSL Liquid Glass + clipped rim & touch highlight)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        effects = {
                            vibrancy()
                            blur(8.dp.toPx())
                            lens(
                                refractionHeight = 24.dp.toPx(),
                                refractionAmount = 24.dp.toPx()
                            )
                        },
                        highlight = {
                            Highlight(
                                width = 0.9.dp,
                                alpha = if (isDark) 0.72f else 0.96f
                            )
                        },
                        shadow = {
                            Shadow(
                                radius = 18.dp,
                                offset = DpOffset(0.dp, 6.dp),
                                color = if (isDark) Color.Black.copy(alpha = 0.44f) else Color(0xFF1E293B).copy(alpha = 0.12f)
                            )
                        },
                        layerBlock = {
                            scaleX = barScale
                            scaleY = barScale
                        },
                        exportedBackdrop = barExportedBackdrop,
                        onDrawSurface = {
                            drawRect(barTint)
                        }
                    )
                    .clip(CircleShape)
                    .border(0.85.dp, PermPalette.specularBorderBrush(isDark), CircleShape)
                    .interactiveHighlight(interactiveHighlight)
            )

            // Inner unclipped pill & tab container (4dp horizontal inset)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val pillFraction = dragAnim.value.coerceIn(0f, maxIndex)
                val pillTranslationX = pillFraction * tabWidthPx
                val p = dragAnim.pressProgress.coerceIn(0f, 1f)
                val isPressedOrDragging = p > 0.005f

                // Layer 1: Exact #128 idle pill fill `(White/Black @ 10%) * (1 - p)` BEHIND tab icons/labels
                if (p < 0.99f) {
                    val idleFill = (if (isDark) Color.White else Color.Black).copy(alpha = 0.10f * (1f - p))
                    Box(
                        modifier = Modifier
                            .width(tabWidthDp)
                            .height(56.dp)
                            .graphicsLayer {
                                translationX = pillTranslationX
                                scaleX = dragAnim.jellyScaleX
                                scaleY = dragAnim.jellyScaleY
                            }
                            .clip(CircleShape)
                            .background(idleFill, CircleShape)
                    )
                }

                // Layer 2: Base tab items row captured into nested tabsRowBackdrop
                CompositionLocalProvider(LocalContentColor provides baseContentColor) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .layerBackdrop(tabsRowBackdrop),
                        verticalAlignment = Alignment.CenterVertically,
                        content = content
                    )
                }

                // Layer 3: Unclipped 56dp magnifying 1.20x Liquid Glass droplet pill (skipped when idle!)
                if (isPressedOrDragging) {
                    Box(
                        modifier = Modifier
                            .width(tabWidthDp)
                            .height(56.dp)
                            .drawBackdrop(
                                backdrop = pillCombinedBackdrop,
                                shape = { CircleShape },
                                effects = {
                                    vibrancy()
                                    blur(5.dp.toPx() * (1f - p))
                                    lens(
                                        refractionHeight = 10.dp.toPx() * p,
                                        refractionAmount = 14.dp.toPx() * p
                                    )
                                    lens(
                                        refractionHeight = 18.dp.toPx() * p,
                                        refractionAmount = 18.dp.toPx() * p,
                                        chromaticAberration = true
                                    )
                                },
                                highlight = {
                                    Highlight.Default.copy(alpha = p)
                                },
                                shadow = {
                                    Shadow(radius = 8.dp * p, alpha = p)
                                },
                                innerShadow = {
                                    InnerShadow(alpha = p)
                                },
                                layerBlock = {
                                    translationX = pillTranslationX
                                    scaleX = dragAnim.jellyScaleX
                                    scaleY = dragAnim.jellyScaleY
                                    alpha = p.coerceIn(0f, 1f)
                                },
                                onDrawSurface = {
                                    // Exact #128 ultra-clear crystal lens tint while moving
                                    drawRect(Color.Black.copy(alpha = 0.03f * p))
                                }
                            )
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 5. SiblingLiquidBottomBar — Bi-Directional HorizontalPager + LiquidBottomTabs
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun SiblingLiquidBottomBar(
    pagerState: PagerState,
    items: List<NavDockItem>,
    backdrop: Backdrop,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val scope = rememberCoroutineScope()
    val maxIdx = (items.size - 1).coerceAtLeast(0).toFloat()
    var dragScrollJob by remember { mutableStateOf<Job?>(null) }

    val baseTextColor = if (isDark) Color.White.copy(alpha = 0.82f) else Color(0xFF0F172A).copy(alpha = 0.78f)
    val activeTextColor = PermPalette.navActiveContent(isDark)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = if (items.size >= 6) 10.dp else 16.dp)
            .padding(bottom = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        val liveFraction = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
            .coerceIn(0f, maxIdx)

        LiquidBottomTabs(
            selectedTabIndex = { pagerState.currentPage },
            onTabSelected = { targetIndex ->
                onSelectTab(targetIndex)
                dragScrollJob?.cancel()
                dragScrollJob = scope.launch {
                    pagerState.animateScrollToPage(targetIndex)
                }
            },
            tabsCount = items.size,
            backdrop = backdrop,
            pagerOffset = { liveFraction },
            isPagerScrolling = { pagerState.isScrollInProgress },
            targetPage = { pagerState.targetPage },
            onDragFraction = { fraction ->
                val (targetPage, offsetFraction) = dockProgressToPage(fraction, items.size)
                dragScrollJob?.cancel()
                dragScrollJob = scope.launch {
                    pagerState.scrollToPage(targetPage, offsetFraction)
                }
            }
        ) {
            items.forEachIndexed { index, item ->
                val proximity = (1f - abs(liveFraction - index)).coerceIn(0f, 1f)
                val itemTint = lerp(baseTextColor, activeTextColor, proximity)
                val isSelected = proximity > 0.5f

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = itemTint,
                                modifier = Modifier.size(20.dp)
                            )
                            if (item.badgeCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 6.dp, y = (-2).dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(PermPalette.error(isDark))
                                )
                            }
                        }
                        Text(
                            text = item.label,
                            color = itemTint,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 6. LiveStatusHaloPill — Exact 1400ms Breathing Halo Status Pill (#107 §5.3)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun LiveStatusHaloPill(
    text: String,
    active: Boolean,
    partial: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current

    val dotColor = when {
        active -> PermPalette.success(isDark)
        partial -> PermPalette.warning(isDark)
        else -> PermPalette.error(isDark)
    }
    val textColor = when {
        active -> PermPalette.successText(isDark)
        partial -> PermPalette.warningText(isDark)
        else -> PermPalette.errorText(isDark)
    }
    val containerColor = when {
        active -> PermPalette.successContainer(isDark)
        partial -> PermPalette.warningContainer(isDark)
        else -> PermPalette.errorContainer(isDark)
    }
    val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.85f)

    val transition = rememberInfiniteTransition(label = "liveStatusHalo")
    val haloScale by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 2.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "haloScale"
    )
    val haloAlpha by transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "haloAlpha"
    )

    val pillShape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .clip(pillShape)
            .background(containerColor, pillShape)
            .border(0.75.dp, borderColor, pillShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier.size(14.dp),
            contentAlignment = Alignment.Center
        ) {
            if (active || partial) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .graphicsLayer {
                            scaleX = haloScale
                            scaleY = haloScale
                            alpha = haloAlpha
                        }
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Text(
            text = text,
            color = textColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
