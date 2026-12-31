package com.permguard.app.ui

import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.permguard.app.model.PermMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections

// ─────────────────────────────────────────────────────────────────────────────
// PermGuard 5.1 — Suite-Aligned Kyant0 AndroidLiquidGlass Backdrop & Glows
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Ambient silk-mesh backdrop captured behind all Bento cards & chrome (zero recursion).
 */
val LocalBgBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * Optional live scrolling page-content backdrop captured behind floating chrome.
 */
val LocalContentBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * Exact sibling NotifyBridge static 4-orb ambient canvas captured into [LocalBgBackdrop]
 * via a sibling `Modifier.layerBackdrop(bgBackdrop)` layer (zero animation/repaint overhead,
 * fills seamlessly edge-to-edge behind both status bar and navigation bar).
 */
@Composable
fun GlassCanvasBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val baseColor = if (isDark) Color(0xFF070A13) else Color(0xFFEDF2FC)
    val bgBackdrop = rememberLayerBackdrop()

    Box(modifier = modifier.fillMaxSize()) {
        // Static 4-orb sibling canvas captured into bgBackdrop (zero infinite repaint)
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .layerBackdrop(bgBackdrop)
                .background(baseColor)
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val c1 = Offset(w * 0.14f, h * 0.08f) // Top-Left
            val c2 = Offset(w * 0.90f, h * 0.26f) // Top-Right
            val c3 = Offset(w * 0.24f, h * 0.74f) // Bottom-Left
            val c4 = Offset(w * 0.84f, h * 0.86f) // Bottom-Right

            val orbs = if (isDark) {
                listOf(
                    Triple(Color(0x9E5B5EF4), c1, w * 0.78f), // 62% electric indigo
                    Triple(Color(0x880EA5E9), c2, w * 0.72f), // 53% sky blue
                    Triple(Color(0x7A7C3AED), c3, w * 0.84f), // 48% deep violet
                    Triple(Color(0x5C06B6D4), c4, w * 0.68f)  // 36% teal cyan
                )
            } else {
                listOf(
                    Triple(Color(0xFFB3C3FF), c1, w * 0.82f), // periwinkle indigo
                    Triple(Color(0xFFA0E4FF), c2, w * 0.76f), // luminous sky cyan
                    Triple(Color(0xFFD6C4FF), c3, w * 0.86f), // soft lavender violet
                    Triple(Color(0xFFA7F3E2), c4, w * 0.66f)  // fresh mint aqua
                )
            }

            orbs.forEach { (color, center, radius) ->
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color, Color.Transparent),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )
            }
        }

        CompositionLocalProvider(LocalBgBackdrop provides bgBackdrop) {
            Box(
                modifier = Modifier.fillMaxSize(),
                content = content
            )
        }
    }
}

/**
 * Soft dual-orb radial ambient glow cleanly contained inside the Overview Hero card's 24dp bounds,
 * enriching the glass surface without spilling outside or creating a viewport seam.
 */
@Composable
fun HeroAmbientGlowBox(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val primaryGlow = PermPalette.heroGlowPrimary(isDark).copy(alpha = if (isDark) 0.24f else 0.18f)
    val secondaryGlow = PermPalette.heroGlowSecondary(isDark).copy(alpha = if (isDark) 0.18f else 0.14f)
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .drawBehind {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@drawBehind
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryGlow, Color.Transparent),
                        center = Offset(w * 0.22f, h * 0.24f),
                        radius = w * 0.44f
                    ),
                    radius = w * 0.44f,
                    center = Offset(w * 0.22f, h * 0.24f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryGlow, Color.Transparent),
                        center = Offset(w * 0.82f, h * 0.78f),
                        radius = w * 0.42f
                    ),
                    radius = w * 0.42f,
                    center = Offset(w * 0.82f, h * 0.78f)
                )
            },
        content = content
    )
}

/**
 * Intentionally a no-op: OS window-level FLAG_BLUR_BEHIND lags behind Compose sheet swipe-down
 * animations on HyperOS / Android 17 SurfaceFlinger. Sheets instead rely on instant 120fps Compose scrims.
 */
@Composable
fun EnableSheetWindowBlur(blurRadius: Int = 48) {
    // No-op kept for source compatibility across all bottom sheet call sites.
}

// ─────────────────────────────────────────────────────────────────────────────
// PermGuard 5.1 — Suite-Aligned Liquid Glass Bento Primitives
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Signature 24dp 120fps Translucent Glass Bento card (exact sibling NotifyBridge recipe):
 * translucent `cardSurface` (`0xB8FFFFFF` Light / `0x94161D30` Dark) + top-down `glassSheenBrush`
 * + diagonal `specularBorderBrush` + subtle light elevation, with ZERO per-card AGSL blur passes
 * during LazyColumn scrolling so scrolling stays locked at 120fps.
 */
@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(24.dp)
    val surfaceColor = PermPalette.card(isDark)
    val sheenBrush = remember(isDark) { PermPalette.glassSheenBrush(isDark) }
    val bevelBrush = remember(isDark) { PermPalette.specularBorderBrush(isDark) }
    val interactionSource = remember { MutableInteractionSource() }

    val glassModifier = modifier
        .let { base -> if (onClick != null) base.liquidPressScale(interactionSource) else base }
        .fillMaxWidth()
        .let { base ->
            if (!isDark) {
                base.shadow(
                    elevation = 6.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color(0xFF4353E8).copy(alpha = 0.07f),
                    spotColor = Color(0xFF1E293B).copy(alpha = 0.08f)
                )
            } else {
                base
            }
        }
        .clip(shape)
        .background(surfaceColor, shape)
        .background(sheenBrush, shape)
        .border(BorderStroke(1.dp, bevelBrush), shape)
        .let { base ->
            if (onClick != null) {
                base.clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = PermPalette.accent(isDark)),
                    onClick = onClick
                )
            } else {
                base
            }
        }

    Column(
        modifier = glassModifier.padding(contentPadding),
        content = content
    )
}

/**
 * 16dp recessed frosted glass well inside BentoCards (`innerSurface`: `0x96FFFFFF` / `0x8A1F2842`).
 */
@Composable
fun InsetTile(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(16.dp)
    val fillColor = PermPalette.cardHigh(isDark)
    val rimColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.82f)
    val interactionSource = remember { MutableInteractionSource() }

    val tileModifier = modifier
        .let { base -> if (onClick != null) base.liquidPressScale(interactionSource) else base }
        .clip(shape)
        .background(fillColor, shape)
        .border(0.8.dp, rimColor, shape)
        .let { base ->
            if (onClick != null) {
                base.clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = PermPalette.accent(isDark)),
                    onClick = onClick
                )
            } else {
                base
            }
        }
        .padding(contentPadding)

    Column(modifier = tileModifier, content = content)
}

/**
 * Crisp 999dp status/tag pill with exact sibling `0.75.dp` border (`White 85%` Light / `White 14%` Dark).
 */
@Composable
fun SoftPill(
    text: String,
    bg: Color,
    textColor: Color,
    leadingDot: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(999.dp)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.85f)
    val interactionSource = remember { MutableInteractionSource() }

    val pillModifier = modifier
        .let { base -> if (onClick != null) base.liquidPressScale(interactionSource) else base }
        .clip(shape)
        .background(bg, shape)
        .border(0.75.dp, borderColor, shape)
        .let { base ->
            if (onClick != null) {
                base.clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = textColor),
                    onClick = onClick
                )
            } else {
                base
            }
        }
        .padding(horizontal = 10.dp, vertical = 5.dp)

    Row(
        modifier = pillModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leadingDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(textColor)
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

/**
 * Soft tinted rounded-square icon container with glass rim.
 */
@Composable
fun TintedIconBox(
    icon: ImageVector,
    tint: Color,
    bg: Color,
    size: Dp = 36.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(cornerRadius)
    val rimColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.82f)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bg, shape)
            .border(0.85.dp, rimColor, shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

/**
 * Full-rounded 46dp primary CTA pill with sibling `liquidPressScale` bounce:
 * - Light: `#3F51E5` Cobalt-Indigo with pure white text
 * - Dark: `0xEBFFFFFF` (92% crisp white) with `#0B1020` ink text
 */
@Composable
fun PrimaryPillButton(
    text: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(999.dp)
    val fg = if (enabled) {
        PermPalette.primaryCtaText(isDark)
    } else {
        PermPalette.textSecondary(isDark).copy(alpha = 0.65f)
    }
    val bgColor = if (enabled) {
        PermPalette.primaryCtaBg(isDark)
    } else {
        PermPalette.cardHigh(isDark)
    }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .let { base -> if (enabled) base.liquidPressScale(interactionSource) else base }
            .height(46.dp)
            .let { base ->
                if (!isDark && enabled) {
                    base.shadow(
                        elevation = 6.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = Color(0xFF3F51E5).copy(alpha = 0.24f),
                        spotColor = Color(0xFF3F51E5).copy(alpha = 0.28f)
                    )
                } else {
                    base
                }
            }
            .clip(shape)
            .background(bgColor, shape)
            .border(
                width = 0.9.dp,
                color = when {
                    !enabled -> if (isDark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.65f)
                    isDark -> Color.White.copy(alpha = 0.95f)
                    else -> Color.White.copy(alpha = 0.28f)
                },
                shape = shape
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(color = fg),
                onClick = onClick
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(7.dp))
            }
            Text(
                text = text,
                color = fg,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Full-rounded 46dp 120fps translucent glass secondary CTA pill with `liquidPressScale` bounce.
 */
@Composable
fun SecondaryPillButton(
    text: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(999.dp)
    val fg = PermPalette.textPrimary(isDark)
    val surfaceTint = PermPalette.card(isDark)
    val sheenBrush = remember(isDark) { PermPalette.glassSheenBrush(isDark) }
    val bevelBrush = remember(isDark) { PermPalette.specularBorderBrush(isDark) }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .liquidPressScale(interactionSource)
            .height(46.dp)
            .let { base ->
                if (!isDark) {
                    base.shadow(
                        elevation = 4.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = Color(0xFF4353E8).copy(alpha = 0.06f),
                        spotColor = Color(0xFF1E293B).copy(alpha = 0.07f)
                    )
                } else {
                    base
                }
            }
            .clip(shape)
            .background(surfaceTint, shape)
            .background(sheenBrush, shape)
            .border(BorderStroke(1.dp, bevelBrush), shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = PermPalette.accent(isDark)),
                onClick = onClick
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(7.dp))
            }
            Text(
                text = text,
                color = fg,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Sibling Material 3 Switch matching exact `#107` section 4 colors:
 * checked `#FFFFFF` thumb / `primary` track (`#4353E8` Light / `#7075FF` Dark);
 * unchecked `#FFFFFF` Light / `#CBD5E1` Dark thumb, `#DCE2EE` Light / `#283044` Dark track.
 */
@Composable
fun IndigoSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)

    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = accent,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = if (isDark) Color(0xFFCBD5E1) else Color.White,
            uncheckedTrackColor = if (isDark) Color(0xFF283044) else Color(0xFFDCE2EE),
            uncheckedBorderColor = Color.Transparent
        )
    )
}

/**
 * Frosted selectable Bento option pill with `liquidPressScale` tactile press bounce.
 */
@Composable
fun BentoSelectableOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val shape = RoundedCornerShape(14.dp)
    val interactionSource = remember { MutableInteractionSource() }

    val bg by animateColorAsState(
        targetValue = if (selected) PermPalette.accentSoft(isDark) else PermPalette.cardHigh(isDark),
        animationSpec = tween(160),
        label = "bentoOptBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            selected -> accent
            isDark -> Color.White.copy(alpha = 0.14f)
            else -> Color.White.copy(alpha = 0.85f)
        },
        animationSpec = tween(160),
        label = "bentoOptBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) PermPalette.onPrimaryContainer(isDark) else PermPalette.textSecondary(isDark),
        animationSpec = tween(160),
        label = "bentoOptText"
    )

    Box(
        modifier = modifier
            .liquidPressScale(interactionSource)
            .defaultMinSize(minHeight = 40.dp)
            .clip(shape)
            .background(bg, shape)
            .border(if (selected) 1.4.dp else 0.8.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = accent),
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Floating Real Liquid Glass Bottom Capsule Dock (Legacy / Non-Pager Wrapper)
// ─────────────────────────────────────────────────────────────────────────────

data class NavDockItem(
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0
)

/**
 * Floating 64dp Liquid Glass bottom capsule dock for non-Pager usages.
 * For HorizontalPager-synced draggable tabs, use [SiblingLiquidBottomBar] in `LiquidMotion.kt`.
 */
@Composable
fun PorcelainBottomDock(
    selectedIndex: Int,
    items: List<NavDockItem>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = LocalContentBackdrop.current ?: LocalBgBackdrop.current
) {
    val isDark = LocalIsDarkTheme.current
    val bgBackdrop = LocalBgBackdrop.current
    val effectiveBackdrop: Backdrop? = when {
        bgBackdrop != null && backdrop != null && backdrop !== bgBackdrop ->
            rememberCombinedBackdrop(bgBackdrop, backdrop)
        backdrop != null -> backdrop
        else -> bgBackdrop
    }

    if (effectiveBackdrop != null) {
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
            LiquidBottomTabs(
                selectedTabIndex = { selectedIndex },
                onTabSelected = onSelect,
                tabsCount = items.size,
                backdrop = effectiveBackdrop
            ) {
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val tint = if (selected) activeTextColor else baseTextColor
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
                                    tint = tint,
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
                                color = tint,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // Fallback when rendered outside GlassCanvasBackdrop (e.g. Previews)
    val haptic = LocalHapticFeedback.current
    val dockShape = RoundedCornerShape(999.dp)
    val activeContent = PermPalette.navActiveContent(isDark)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = if (items.size >= 6) 10.dp else 16.dp)
            .padding(bottom = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(dockShape)
                .background(PermPalette.navBarSurface(isDark), dockShape)
                .border(BorderStroke(1.dp, PermPalette.specularBorderBrush(isDark)), dockShape)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (items.size >= 6) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val contentColor = if (selected) activeContent else PermPalette.textSecondary(isDark)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clip(CircleShape)
                        .background(if (selected) PermPalette.navActivePill(isDark) else Color.Transparent, CircleShape)
                        .clickable {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(index)
                            }
                        },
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
                                tint = contentColor,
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
                            color = contentColor,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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

@Composable
fun QuietBottomBar(
    selectedIndex: Int,
    items: List<NavDockItem>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    PorcelainBottomDock(
        selectedIndex = selectedIndex,
        items = items,
        onSelect = onSelect,
        modifier = modifier
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// Animated Shield Emblem — Sculpted Jelly-Glass Indigo-to-Cyan Centerpiece
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun AnimatedShieldEmblem(
    active: Boolean,
    partial: Boolean = false,
    size: Dp = 96.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val targetTopColor = when {
        active -> Color(0xFF38BDF8)
        partial -> Color(0xFFFBBF24)
        isDark -> Color(0xFF6B7B95)
        else -> Color(0xFF94A3B8)
    }
    val targetMidColor = when {
        active -> Color(0xFF4353E8)
        partial -> Color(0xFFF59E0B)
        isDark -> Color(0xFF475569)
        else -> Color(0xFF64748B)
    }
    val targetBottomColor = when {
        active -> Color(0xFF5B4CFF)
        partial -> Color(0xFFD97706)
        isDark -> Color(0xFF334155)
        else -> Color(0xFF475569)
    }
    val targetRingColor = when {
        active && isDark -> Color(0xFF7075FF)
        active -> Color(0xFF4353E8)
        partial -> Color(0xFFF59E0B)
        isDark -> Color(0xFF6B7B95)
        else -> Color(0xFF8392A7)
    }

    val topColor by animateColorAsState(targetTopColor, tween(400), label = "shieldTop")
    val midColor by animateColorAsState(targetMidColor, tween(400), label = "shieldMid")
    val bottomColor by animateColorAsState(targetBottomColor, tween(400), label = "shieldBottom")
    val ringColor by animateColorAsState(targetRingColor, tween(400), label = "shieldRing")

    val isAnimated = active || partial
    val ripplePhase: Float
    val breathScale: Float
    val sheenPhase: Float
    if (isAnimated) {
        val infiniteTransition = rememberInfiniteTransition(label = "shieldAmbient")
        val animRipple by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shieldRipple"
        )
        val animBreath by infiniteTransition.animateFloat(
            initialValue = 0.988f,
            targetValue = 1.012f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "shieldBreath"
        )
        val animSheen by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shieldSheen"
        )
        ripplePhase = animRipple
        breathScale = animBreath
        sheenPhase = animSheen
    } else {
        ripplePhase = 0f
        breathScale = 1f
        sheenPhase = 1f
    }

    val tapScale = remember { Animatable(1f) }
    val tapRipple = remember { Animatable(0f) }
    val shieldPath = remember { Path() }
    val innerFacetPath = remember { Path() }
    val markPath = remember { Path() }

    val interactiveModifier = if (onClick != null) {
        modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch {
                        tapScale.snapTo(1f)
                        tapScale.animateTo(0.92f, tween(85, easing = FastOutSlowInEasing))
                        tapScale.animateTo(
                            1.04f,
                            spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                        tapScale.animateTo(
                            1f,
                            spring(
                                dampingRatio = 0.78f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                    scope.launch {
                        tapRipple.snapTo(0.01f)
                        tapRipple.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                        tapRipple.snapTo(0f)
                    }
                    onClick()
                }
            )
    } else {
        modifier.size(size)
    }

    Box(
        modifier = interactiveModifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val maxR = minDim * 0.49f

            if (active || partial) {
                val strokePx = (minDim * 0.014f).coerceAtLeast(1.dp.toPx())
                val phases = floatArrayOf(ripplePhase, (ripplePhase + 0.5f) % 1f)
                for (p in phases) {
                    val radius = maxR * (0.56f + 0.44f * p)
                    val fade = (1f - p) * (1f - p) * (if (isDark) 0.36f else 0.30f)
                    if (fade > 0.005f) {
                        drawCircle(
                            color = ringColor.copy(alpha = fade),
                            radius = radius,
                            center = Offset(cx, cy),
                            style = Stroke(width = strokePx)
                        )
                    }
                }
            }

            val scanP = tapRipple.value
            if (scanP > 0.005f) {
                val scanRadius = maxR * (0.50f + 0.50f * scanP)
                val scanAlpha = (1f - scanP) * (if (isDark) 0.55f else 0.45f)
                drawCircle(
                    color = ringColor.copy(alpha = scanAlpha),
                    radius = scanRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }

            val lensRadius = maxR * 0.76f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = if (isDark) 0.22f else 0.14f),
                        topColor.copy(alpha = if (isDark) 0.08f else 0.05f)
                    ),
                    center = Offset(cx - lensRadius * 0.2f, cy - lensRadius * 0.25f),
                    radius = lensRadius * 1.3f
                ),
                radius = lensRadius,
                center = Offset(cx, cy)
            )
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDark) 0.30f else 0.88f),
                        Color.White.copy(alpha = if (isDark) 0.06f else 0.18f),
                        topColor.copy(alpha = if (isDark) 0.28f else 0.24f)
                    ),
                    start = Offset(cx - lensRadius, cy - lensRadius),
                    end = Offset(cx + lensRadius, cy + lensRadius)
                ),
                radius = lensRadius,
                center = Offset(cx, cy),
                style = Stroke(width = (minDim * 0.014f).coerceAtLeast(0.9.dp.toPx()))
            )

            val combinedScale = (if (active || partial) breathScale else 1f) * tapScale.value
            scale(scale = combinedScale, pivot = Offset(cx, cy)) {
                val w = minDim * 0.48f
                val h = minDim * 0.57f
                val halfW = w / 2f
                val topY = cy - h * 0.50f
                val shoulderY = topY + h * 0.145f
                val flankEndY = topY + h * 0.50f
                val bottomY = topY + h * 0.99f

                shieldPath.reset()
                shieldPath.moveTo(cx, topY)
                shieldPath.lineTo(cx + halfW * 0.92f, shoulderY)
                shieldPath.quadraticTo(
                    cx + halfW, shoulderY + h * 0.015f,
                    cx + halfW, shoulderY + h * 0.06f
                )
                shieldPath.lineTo(cx + halfW, flankEndY)
                shieldPath.cubicTo(
                    cx + halfW, topY + h * 0.74f,
                    cx + halfW * 0.54f, topY + h * 0.90f,
                    cx, bottomY
                )
                shieldPath.cubicTo(
                    cx - halfW * 0.54f, topY + h * 0.90f,
                    cx - halfW, topY + h * 0.74f,
                    cx - halfW, flankEndY
                )
                shieldPath.lineTo(cx - halfW, shoulderY + h * 0.06f)
                shieldPath.quadraticTo(
                    cx - halfW, shoulderY + h * 0.015f,
                    cx - halfW * 0.92f, shoulderY
                )
                shieldPath.close()

                translate(left = 0f, top = (minDim * 0.022f).coerceAtMost(2.2.dp.toPx())) {
                    drawPath(
                        path = shieldPath,
                        color = bottomColor.copy(alpha = if (isDark) 0.34f else 0.24f)
                    )
                }

                // Exact sibling Violet-Indigo -> Cobalt -> Sky-Cyan diagonal jelly-glass gradient
                drawPath(
                    path = shieldPath,
                    brush = Brush.linearGradient(
                        colors = listOf(bottomColor, midColor, topColor),
                        start = Offset(cx - halfW, bottomY),
                        end = Offset(cx + halfW, topY)
                    )
                )

                clipPath(shieldPath) {
                    innerFacetPath.reset()
                    innerFacetPath.moveTo(cx, topY)
                    innerFacetPath.lineTo(cx - halfW, shoulderY)
                    innerFacetPath.lineTo(cx - halfW, bottomY)
                    innerFacetPath.lineTo(cx, bottomY)
                    innerFacetPath.close()
                    drawPath(
                        path = innerFacetPath,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.26f),
                                Color.White.copy(alpha = 0.04f)
                            ),
                            start = Offset(cx - halfW, topY),
                            end = Offset(cx, bottomY)
                        )
                    )

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.36f),
                                Color.Transparent
                            ),
                            center = Offset(cx - halfW * 0.25f, topY + h * 0.18f),
                            radius = w * 0.74f
                        ),
                        radius = w * 0.74f,
                        center = Offset(cx - halfW * 0.25f, topY + h * 0.18f)
                    )

                    if (sheenPhase <= 0.38f) {
                        val t = FastOutSlowInEasing.transform(sheenPhase / 0.38f)
                        val span = w * 2.4f
                        val bandX = (cx - w * 1.2f) + span * t
                        val bandHalf = w * 0.28f
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.32f),
                                    Color.Transparent
                                ),
                                start = Offset(bandX - bandHalf, topY - h * 0.1f),
                                end = Offset(bandX + bandHalf, bottomY + h * 0.1f)
                            ),
                            topLeft = Offset(cx - halfW, topY),
                            size = Size(w, h)
                        )
                    }
                }

                drawPath(
                    path = shieldPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.68f),
                            Color.White.copy(alpha = 0.18f),
                            Color.White.copy(alpha = 0.36f)
                        ),
                        start = Offset(cx - halfW, topY),
                        end = Offset(cx + halfW, bottomY)
                    ),
                    style = Stroke(
                        width = (minDim * 0.014f).coerceAtLeast(1.dp.toPx()),
                        join = StrokeJoin.Round
                    )
                )

                val markStroke = minDim * 0.038f
                when {
                    active -> {
                        markPath.reset()
                        markPath.moveTo(cx - minDim * 0.088f, cy + minDim * 0.008f)
                        markPath.lineTo(cx - minDim * 0.022f, cy + minDim * 0.072f)
                        markPath.lineTo(cx + minDim * 0.098f, cy - minDim * 0.056f)
                        drawPath(
                            path = markPath,
                            color = Color.White,
                            style = Stroke(
                                width = markStroke,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                    partial -> {
                        drawLine(
                            color = Color.White,
                            start = Offset(cx, cy - minDim * 0.088f),
                            end = Offset(cx, cy + minDim * 0.022f),
                            strokeWidth = markStroke,
                            cap = StrokeCap.Round
                        )
                        drawCircle(
                            color = Color.White,
                            radius = markStroke * 0.62f,
                            center = Offset(cx, cy + minDim * 0.088f)
                        )
                    }
                    else -> {
                        drawCircle(
                            color = Color.White,
                            radius = minDim * 0.044f,
                            center = Offset(cx, cy - minDim * 0.036f)
                        )
                        drawLine(
                            color = Color.White,
                            start = Offset(cx, cy + minDim * 0.002f),
                            end = Offset(cx, cy + minDim * 0.092f),
                            strokeWidth = markStroke,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Grouped Settings & Interactive Controls (Suite-Aligned Liquid Glass)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun GroupedSection(
    title: String? = null,
    footer: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current

    Column(modifier = modifier.fillMaxWidth()) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = PermPalette.textSecondary(isDark),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 7.dp)
            )
        }

        BentoCard(
            contentPadding = PaddingValues(0.dp),
            content = content
        )

        if (!footer.isNullOrBlank()) {
            Text(
                text = footer,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp
                ),
                color = PermPalette.textSecondary(isDark),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp)
            )
        }
    }
}

@Composable
fun HairlineDivider(
    startIndent: Dp = 16.dp,
    endIndent: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent, end = endIndent),
        thickness = 0.75.dp,
        color = PermPalette.subtleDivider(isDark)
    )
}

@Composable
fun SettingsRow(
    title: String,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    trailingText: String? = null,
    trailingColor: Color? = null,
    showChevron: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val isDark = LocalIsDarkTheme.current
    val rowModifier = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = 52.dp)
        .let { base ->
            if (onClick != null) {
                base.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = PermPalette.accent(isDark)),
                    onClick = onClick
                )
            } else {
                base
            }
        }
        .padding(horizontal = 16.dp, vertical = 12.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = PermPalette.textSecondary(isDark),
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = PermPalette.textPrimary(isDark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!trailingText.isNullOrBlank() || showChevron) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!trailingText.isNullOrBlank()) {
                    Text(
                        text = trailingText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = trailingColor ?: PermPalette.textSecondary(isDark),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (showChevron) {
                    Icon(
                        imageVector = PermIcons.ChevronRight,
                        contentDescription = null,
                        tint = PermPalette.textSecondary(isDark).copy(alpha = 0.55f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 54.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = PermPalette.accent(isDark)),
                onClick = { onCheckedChange(!checked) }
            )
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = PermPalette.textPrimary(isDark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IndigoSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

/**
 * 120fps frosted glass capsule search bar matching NotifyBridge translucent glass style.
 */
@Composable
fun CleanSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(15.dp)
    val surfaceTint = PermPalette.card(isDark)
    val sheenBrush = remember(isDark) { PermPalette.glassSheenBrush(isDark) }
    val bevelBrush = remember(isDark) { PermPalette.specularBorderBrush(isDark) }

    val barModifier = modifier
        .fillMaxWidth()
        .height(44.dp)
        .clip(shape)
        .background(surfaceTint, shape)
        .background(sheenBrush, shape)
        .border(BorderStroke(1.dp, bevelBrush), shape)

    Row(
        modifier = barModifier.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = PermIcons.Search,
            contentDescription = null,
            tint = PermPalette.textSecondary(isDark),
            modifier = Modifier.size(18.dp)
        )

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = PermPalette.textPrimary(isDark)
                ),
                cursorBrush = SolidColor(PermPalette.accent(isDark)),
                modifier = Modifier.fillMaxWidth()
            )
        }

        AnimatedVisibility(
            visible = value.isNotEmpty(),
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(120))
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(PermPalette.dialogInputSurface(isDark))
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PermIcons.Close,
                    contentDescription = "清空",
                    tint = PermPalette.textSecondary(isDark),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

/**
 * Filter pill with `liquidPressScale`: solid primary pill when selected; frosted glass pill when unselected.
 */
@Composable
fun QuietChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val shape = RoundedCornerShape(999.dp)
    val interactionSource = remember { MutableInteractionSource() }

    val bgColor by animateColorAsState(
        targetValue = if (selected) accent else PermPalette.card(isDark),
        animationSpec = tween(150),
        label = "quietChipBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            selected -> accent
            isDark -> Color.White.copy(alpha = 0.14f)
            else -> Color.White.copy(alpha = 0.85f)
        },
        animationSpec = tween(150),
        label = "quietChipBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.White else PermPalette.textSecondary(isDark),
        animationSpec = tween(150),
        label = "quietChipText"
    )

    Box(
        modifier = modifier
            .liquidPressScale(interactionSource)
            .clip(shape)
            .background(bgColor, shape)
            .border(0.85.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = if (selected) Color.White else accent),
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun ModeValueBadge(
    mode: PermMode,
    textOverride: String? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    SoftPill(
        text = textOverride ?: mode.label,
        bg = ModeColors.pillBgFor(mode, isDark),
        textColor = ModeColors.pillTextFor(mode, isDark),
        leadingDot = mode != PermMode.DEFAULT,
        modifier = modifier
    )
}

private data class ModeOptionSpec(
    val mode: PermMode,
    val title: String,
    val explanation: String
)

private val PLAIN_MODE_OPTIONS = listOf(
    ModeOptionSpec(PermMode.DEFAULT, "默认", "跟随系统原设置，不干预"),
    ModeOptionSpec(PermMode.ALLOW, "允许", "本软件放行，未授权仍会弹窗"),
    ModeOptionSpec(PermMode.FOREGROUND, "仅前台", "切后台自动拦截，未授权仍会弹窗"),
    ModeOptionSpec(PermMode.IGNORE, "返回空", "给空数据防闪退（推荐）"),
    ModeOptionSpec(PermMode.DENY, "拒绝", "彻底拒绝并撤回系统授权")
)

/**
 * Self-evident 5-mode vertical picker bottom sheet with frosted glass container
 * and real Android 12+ hardware compositor backdrop blur.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModeOptionSheet(
    title: String,
    subtitle: String? = null,
    runtimeStatusText: String? = null,
    currentMode: PermMode,
    onSelectMode: (PermMode) -> Unit,
    extraActionLabel: String? = null,
    extraActionDestructive: Boolean = false,
    onExtraAction: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accent = PermPalette.accent(isDark)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        scrimColor = Color(0xFF060A14).copy(alpha = if (isDark) 0.52f else 0.24f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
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
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark)
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }
                if (!runtimeStatusText.isNullOrBlank()) {
                    Text(
                        text = runtimeStatusText,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = PermPalette.textSecondary(isDark).copy(alpha = 0.88f)
                    )
                }
            }

            BentoCard(contentPadding = PaddingValues(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PLAIN_MODE_OPTIONS.forEach { option ->
                        val isSelected = option.mode == currentMode
                        val rowShape = RoundedCornerShape(14.dp)
                        val rowInteraction = remember { MutableInteractionSource() }
                        val rowBg = if (isSelected) PermPalette.accentSoft(isDark) else PermPalette.cardHigh(isDark)
                        val rowBorder = when {
                            isSelected -> accent
                            isDark -> Color.White.copy(alpha = 0.10f)
                            else -> Color.White.copy(alpha = 0.78f)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidPressScale(rowInteraction)
                                .clip(rowShape)
                                .background(rowBg, rowShape)
                                .border(if (isSelected) 1.4.dp else 0.8.dp, rowBorder, rowShape)
                                .clickable(
                                    interactionSource = rowInteraction,
                                    indication = ripple(color = accent),
                                    onClick = {
                                        onSelectMode(option.mode)
                                        onDismiss()
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(ModeColors.pillTextFor(option.mode, isDark))
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isSelected) PermPalette.onPrimaryContainer(isDark) else PermPalette.textPrimary(isDark)
                                )
                                Text(
                                    text = option.explanation,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                    color = PermPalette.textSecondary(isDark)
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = PermIcons.Check,
                                    contentDescription = "已选择",
                                    tint = accent,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (!extraActionLabel.isNullOrBlank() && onExtraAction != null) {
                val actionColor = if (extraActionDestructive) {
                    PermPalette.errorText(isDark)
                } else {
                    accent
                }
                BentoCard(
                    onClick = {
                        onExtraAction()
                        onDismiss()
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = extraActionLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = actionColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// AppIconBadge & LRU-cached rememberAppIconBitmap — 120fps smooth app icons
// ─────────────────────────────────────────────────────────────────────────────

private object AppIconMemoryCache {
    private val cache = object : LruCache<String, ImageBitmap>(180) {}
    private val missing: MutableSet<String> = Collections.synchronizedSet(HashSet())

    fun get(pkg: String): ImageBitmap? = cache.get(pkg)
    fun isMissing(pkg: String): Boolean = missing.contains(pkg)
    fun put(pkg: String, bitmap: ImageBitmap) {
        missing.remove(pkg)
        cache.put(pkg, bitmap)
    }

    fun markMissing(pkg: String) {
        missing.add(pkg)
    }
}

@Composable
fun rememberAppIconBitmap(pkg: String): ImageBitmap? {
    val context = LocalContext.current
    val cached = remember(pkg) { AppIconMemoryCache.get(pkg) }
    val state = produceState(initialValue = pkg to cached, key1 = pkg) {
        val hit = AppIconMemoryCache.get(pkg)
        value = pkg to hit
        if (hit != null || pkg.isBlank() || AppIconMemoryCache.isMissing(pkg)) return@produceState
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(pkg)
                drawable.toBitmap(width = 96, height = 96).asImageBitmap()
            }.getOrNull()
        }
        if (loaded != null) {
            AppIconMemoryCache.put(pkg, loaded)
            value = pkg to loaded
        } else {
            AppIconMemoryCache.markMissing(pkg)
        }
    }
    return cached ?: state.value.takeIf { it.first == pkg }?.second
}

@Composable
fun AppIconBadge(
    pkg: String,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val iconBitmap = rememberAppIconBitmap(pkg)
    val squircle = RoundedCornerShape(size * 0.27f)
    val rimColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.85f)
    val fallbackBg = PermPalette.cardHigh(isDark)

    Box(
        modifier = modifier
            .size(size)
            .clip(squircle)
            .background(fallbackBg, squircle)
            .border(0.8.dp, rimColor, squircle),
        contentAlignment = Alignment.Center
    ) {
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap,
                contentDescription = pkg,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val glyph = remember(pkg) {
                pkg.substringAfterLast('.').firstOrNull()?.uppercaseChar()?.toString() ?: "A"
            }
            Text(
                text = glyph,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = (size.value * 0.38f).sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = PermPalette.accent(isDark),
                maxLines = 1
            )
        }
    }
}

@Composable
fun EmptyStatePanel(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        TintedIconBox(
            icon = icon,
            tint = accent,
            bg = PermPalette.accentSoft(isDark),
            size = 54.dp,
            cornerRadius = 16.dp
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = PermPalette.textPrimary(isDark),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = PermPalette.textSecondary(isDark),
            textAlign = TextAlign.Center
        )

        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            PrimaryPillButton(
                text = actionLabel,
                onClick = onAction,
                modifier = Modifier.width(160.dp)
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Backward-Compatible Aliases (Suite-Aligned)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accentColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    BentoCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
fun FloatingNavDock(
    selectedIndex: Int,
    items: List<NavDockItem>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    PorcelainBottomDock(
        selectedIndex = selectedIndex,
        items = items,
        onSelect = onSelect,
        modifier = modifier
    )
}

private val ORDERED_MODES = listOf(
    PermMode.DEFAULT,
    PermMode.ALLOW,
    PermMode.FOREGROUND,
    PermMode.IGNORE,
    PermMode.DENY
)

@Composable
fun ModeSegmentedBar(
    selected: PermMode,
    onSelect: (PermMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val haptic = LocalHapticFeedback.current
    val selectedIndex = ORDERED_MODES.indexOf(selected).coerceAtLeast(0)

    val trackShape = RoundedCornerShape(12.dp)
    val thumbShape = RoundedCornerShape(10.dp)
    val trackFill = PermPalette.cardHigh(isDark)
    val trackRim = if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.82f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(trackShape)
            .background(trackFill, trackShape)
            .border(0.8.dp, trackRim, trackShape)
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / ORDERED_MODES.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
            label = "segOffset"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(thumbShape)
                .background(
                    if (isDark) PermPalette.accentSoft(true) else Color.White.copy(alpha = 0.92f),
                    thumbShape
                )
                .border(
                    width = 0.9.dp,
                    color = if (isDark) PermPalette.accent(true).copy(alpha = 0.50f) else Color.White,
                    shape = thumbShape
                )
        )

        Row(modifier = Modifier.fillMaxSize()) {
            ORDERED_MODES.forEach { mode ->
                val isSelected = mode == selected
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
                                    onSelect(mode)
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.shortLabel,
                        color = if (isSelected) {
                            PermPalette.onPrimaryContainer(isDark)
                        } else {
                            PermPalette.textSecondary(isDark)
                        },
                        fontSize = 11.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    leadingDot: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val textColor = ModeColors.readableAccent(color, isDark)
    SoftPill(
        text = text,
        bg = color.copy(alpha = if (isDark) 0.16f else 0.12f),
        textColor = textColor,
        leadingDot = leadingDot,
        modifier = modifier
    )
}

@Composable
fun PrivacyScoreRing(
    score: Int,
    subtitle: String,
    activeColor: Color = PermPalette.AccentLight,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val clamped = score.coerceIn(0, 100)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped / 100f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "scoreProgress"
    )
    val trackColor = PermPalette.cardHigh(isDark)

    Box(
        modifier = modifier.defaultMinSize(minWidth = 96.dp, minHeight = 96.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = size.minDimension * 0.08f
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = animatedProgress * 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = clamped.toString(),
                style = MaterialTheme.typography.headlineMedium,
                color = PermPalette.textPrimary(isDark)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = PermPalette.textSecondary(isDark)
            )
        }
    }
}

@Composable
fun PulseDot(
    color: Color,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.size(10.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (active) color else color.copy(alpha = 0.45f))
        )
    }
}

@Composable
fun SectionTitle(
    title: String,
    trailing: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = PermPalette.textPrimary(isDark),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!trailing.isNullOrBlank()) {
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.labelMedium,
                    color = PermPalette.textSecondary(isDark)
                )
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = PermPalette.accent(isDark),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun SearchPillField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    CleanSearchBar(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        modifier = modifier
    )
}

@Composable
fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accentColor: Color = PermPalette.AccentLight,
    leadingIcon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    QuietChip(
        label = label,
        selected = selected,
        onClick = onClick,
        modifier = modifier
    )
}
