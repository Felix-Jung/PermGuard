package com.permguard.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.model.PermMode

/**
 * PermGuard 5.1 Suite-Aligned 32-Token Dual-Theme Palette (exact parity with NotifyBridge sibling spec):
 * - Light: Porcelain Liquid Glass (`#F1F5FD` canvas, `0xB8FFFFFF` glass, `#4353E8` primary, `#0284C7` cyan)
 * - Dark: Obsidian Liquid Glass (`#080B14` canvas, `0x94161D30` obsidian glass, `#7075FF` primary, `#38BDF8` cyan, `0xEBFFFFFF` white CTA)
 */
object PermPalette {
    // Obsidian Liquid Glass (Dark)
    val ObsidianBg = Color(0xFF080B14)
    val CarbonSurface = Color(0x94161D30)
    val ElevatedCard = Color(0x94161D30)
    val ElevatedCardHigh = Color(0x8A1F2842)
    val HairlineBorder = Color.White.copy(alpha = 0.18f)
    val HairlineBorderSubtle = Color.White.copy(alpha = 0.10f)

    // Porcelain Liquid Glass (Light)
    val CeramicBg = Color(0xFFF1F5FD)
    val CeramicSurface = Color(0xB8FFFFFF)
    val CeramicCard = Color(0xB8FFFFFF)
    val CeramicCardHigh = Color(0x96FFFFFF)
    val CeramicBorder = Color(0xE6FFFFFF)

    // Primary Brand Accents
    val Accent = Color(0xFF7075FF)       // Dark primary
    val AccentLight = Color(0xFF4353E8)  // Light primary
    val AccentSoftDark = Color(0x66303B78)
    val AccentSoftLight = Color(0xC2E6ECFF)

    // High-contrast micro-action ink pills
    val DarkInkPillLight = Color(0xFF111827)
    val DarkInkPillDark = Color(0xFF1D2640)

    // Semantic Status Accents
    val Emerald = Color(0xFF10B981)
    val EmeraldBright = Color(0xFF34D399)
    val EmeraldDeep = Color(0xFF047857)

    val Cyan = Color(0xFF0284C7)
    val CyanBright = Color(0xFF38BDF8)
    val CyanDeep = Color(0xFF2D3BC9)

    val Amber = Color(0xFFD97706)
    val AmberBright = Color(0xFFFBBF24)
    val AmberDeep = Color(0xFFB45309)

    val Crimson = Color(0xFFE11D48)
    val CrimsonBright = Color(0xFFFB7185)
    val CrimsonDeep = Color(0xFFE11D48)

    val Violet = Color(0xFF7C3AED)
    val VioletBright = Color(0xFFC084FC)
    val VioletDeep = Color(0xFF6D28D9)

    val SlateMuted = Color(0xFF8392A7)

    // Text hierarchy
    val TextPrimaryDark = Color(0xFFF8FAFC)
    val TextSecondaryDark = Color(0xFFA2B0C6)
    val TextPrimaryLight = Color(0xFF0F172A)
    val TextSecondaryLight = Color(0xFF475569)

    // Exact 32-token accessors
    fun bg(isDark: Boolean): Color = if (isDark) ObsidianBg else CeramicBg
    fun surface(isDark: Boolean): Color = if (isDark) CarbonSurface else CeramicSurface
    fun card(isDark: Boolean): Color = if (isDark) ElevatedCard else CeramicCard
    fun cardHigh(isDark: Boolean): Color = if (isDark) ElevatedCardHigh else CeramicCardHigh
    fun dialogSurface(isDark: Boolean): Color = if (isDark) Color(0xFF131A2C) else Color(0xFFF6F9FF)
    fun dialogInputSurface(isDark: Boolean): Color = if (isDark) Color(0xFF1D2640) else Color(0xFFEAF0FB)
    fun border(isDark: Boolean): Color = if (isDark) HairlineBorder else CeramicBorder
    fun subtleDivider(isDark: Boolean): Color = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0x183B5BDB)

    fun accent(isDark: Boolean): Color = if (isDark) Accent else AccentLight
    fun onPrimary(): Color = Color.White
    fun accentSoft(isDark: Boolean): Color = if (isDark) AccentSoftDark else AccentSoftLight
    fun onPrimaryContainer(isDark: Boolean): Color = if (isDark) Color(0xFFD8DFFF) else Color(0xFF2D3BC9)
    fun accentCyan(isDark: Boolean): Color = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    fun accentCyanContainer(isDark: Boolean): Color = if (isDark) Color(0x520C3B5C) else Color(0xBDE0F4FF)

    fun textPrimary(isDark: Boolean): Color = if (isDark) TextPrimaryDark else TextPrimaryLight
    fun textSecondary(isDark: Boolean): Color = if (isDark) TextSecondaryDark else TextSecondaryLight
    fun mutedText(isDark: Boolean): Color = if (isDark) Color(0xFF6B7B95) else Color(0xFF8392A7)

    fun success(isDark: Boolean): Color = if (isDark) Color(0xFF34D399) else Color(0xFF10B981)
    fun successText(isDark: Boolean): Color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857)
    fun successContainer(isDark: Boolean): Color = if (isDark) Color(0x520B3B2E) else Color(0xCCF0FDF7)

    fun warning(isDark: Boolean): Color = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    fun warningText(isDark: Boolean): Color = if (isDark) Color(0xFFFDE68A) else Color(0xFFB45309)
    fun warningContainer(isDark: Boolean): Color = if (isDark) Color(0x52422E08) else Color(0xCCFFF8E6)

    fun error(isDark: Boolean): Color = if (isDark) Color(0xFFFB7185) else Color(0xFFE11D48)
    fun errorText(isDark: Boolean): Color = if (isDark) Color(0xFFFDA4AF) else Color(0xFFE11D48)
    fun errorContainer(isDark: Boolean): Color = if (isDark) Color(0x52451220) else Color(0xCCFFF0F3)

    fun navBarSurface(isDark: Boolean): Color = if (isDark) Color(0xAD151C2F) else Color(0xBAFFFFFF)
    fun navActivePill(isDark: Boolean): Color = if (isDark) Color(0x476366F1) else Color(0xCCECEFFF)
    fun navActiveContent(isDark: Boolean): Color = if (isDark) Color(0xFF7DD3FC) else Color(0xFF3F51E5)

    fun heroGlowPrimary(isDark: Boolean): Color = if (isDark) Color(0x4A6366F1) else Color(0x366366F1)
    fun heroGlowSecondary(isDark: Boolean): Color = if (isDark) Color(0x3638BDF8) else Color(0x2E38BDF8)

    fun darkInkPill(isDark: Boolean): Color = if (isDark) DarkInkPillDark else DarkInkPillLight
    fun primaryCtaBg(isDark: Boolean): Color = if (isDark) Color(0xEBFFFFFF) else Color(0xFF3F51E5)
    fun primaryCtaText(isDark: Boolean): Color = if (isDark) Color(0xFF0B1020) else Color.White

    /**
     * Crisp frosted sheet surface matching NotifyBridge dialogSurface with instant Compose scrim dismissal.
     */
    fun glassSheet(isDark: Boolean): Color =
        if (isDark) Color(0xFA131A2C) else Color(0xFAF6F9FF)

    /**
     * Sibling card glass sheen overlay: vertical [White 50% -> Transparent] Light / [White 10% -> Transparent] Dark.
     */
    fun glassSheenBrush(isDark: Boolean): Brush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isDark) 0.10f else 0.50f),
            Color.Transparent
        )
    )

    /**
     * Sibling diagonal specular card rim border (`Offset(600f, 600f)`).
     */
    fun specularBorderBrush(isDark: Boolean): Brush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(
                Color.White.copy(alpha = 0.28f),
                Color.White.copy(alpha = 0.08f),
                Color(0xFF7C8CFF).copy(alpha = 0.16f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.96f),
                Color.White.copy(alpha = 0.55f),
                Color(0xFFBAC8FF).copy(alpha = 0.42f)
            )
        },
        start = Offset.Zero,
        end = Offset(600f, 600f)
    )
}

object ModeColors {
    val Allow = Color(0xFF10B981)
    val Foreground = Color(0xFF4353E8)
    val Ignore = Color(0xFFD97706)
    val Deny = Color(0xFFE11D48)
    val Fake = Color(0xFF7C3AED)
    val Default = Color(0xFF8392A7)

    fun colorFor(mode: PermMode): Color = when (mode) {
        PermMode.ALLOW -> Allow
        PermMode.FOREGROUND -> Foreground
        PermMode.IGNORE -> Ignore
        PermMode.DENY -> Deny
        PermMode.DEFAULT -> Default
    }

    fun pillBgFor(mode: PermMode, isDark: Boolean): Color = when (mode) {
        PermMode.ALLOW -> PermPalette.successContainer(isDark)
        PermMode.FOREGROUND -> PermPalette.accentSoft(isDark)
        PermMode.IGNORE -> PermPalette.warningContainer(isDark)
        PermMode.DENY -> PermPalette.errorContainer(isDark)
        PermMode.DEFAULT -> if (isDark) Color(0x521F2842) else Color(0xB8EAF0FB)
    }

    fun pillTextFor(mode: PermMode, isDark: Boolean): Color = when (mode) {
        PermMode.ALLOW -> PermPalette.successText(isDark)
        PermMode.FOREGROUND -> PermPalette.onPrimaryContainer(isDark)
        PermMode.IGNORE -> PermPalette.warningText(isDark)
        PermMode.DENY -> PermPalette.errorText(isDark)
        PermMode.DEFAULT -> PermPalette.textSecondary(isDark)
    }

    fun pillBgForAction(action: String, isDark: Boolean): Color = when (action.uppercase()) {
        "ALLOW" -> PermPalette.successContainer(isDark)
        "FG_BLOCK" -> PermPalette.accentSoft(isDark)
        "IGNORE" -> PermPalette.warningContainer(isDark)
        "DENY" -> PermPalette.errorContainer(isDark)
        "FAKE" -> if (isDark) Color(0x522E1C4D) else Color(0xCCF3E8FF)
        else -> if (isDark) Color(0x521F2842) else Color(0xB8EAF0FB)
    }

    fun pillTextForAction(action: String, isDark: Boolean): Color = when (action.uppercase()) {
        "ALLOW" -> PermPalette.successText(isDark)
        "FG_BLOCK" -> PermPalette.onPrimaryContainer(isDark)
        "IGNORE" -> PermPalette.warningText(isDark)
        "DENY" -> PermPalette.errorText(isDark)
        "FAKE" -> if (isDark) Color(0xFFC084FC) else Color(0xFF6D28D9)
        else -> PermPalette.textSecondary(isDark)
    }

    fun containerFor(mode: PermMode, isDark: Boolean): Color = pillBgFor(mode, isDark)

    fun textColorFor(mode: PermMode, isDark: Boolean): Color = pillTextFor(mode, isDark)

    fun readableAccent(color: Color, isDark: Boolean): Color {
        if (isDark) {
            return when (color) {
                PermPalette.Emerald, PermPalette.EmeraldDeep -> PermPalette.successText(true)
                PermPalette.Cyan, PermPalette.Accent, PermPalette.AccentLight -> PermPalette.onPrimaryContainer(true)
                PermPalette.Amber, PermPalette.AmberDeep -> PermPalette.warningText(true)
                PermPalette.Crimson, PermPalette.CrimsonDeep -> PermPalette.errorText(true)
                PermPalette.Violet, PermPalette.VioletDeep -> PermPalette.VioletBright
                PermPalette.SlateMuted -> PermPalette.TextSecondaryDark
                else -> color
            }
        }
        return when (color) {
            PermPalette.Emerald, PermPalette.EmeraldBright -> PermPalette.successText(false)
            PermPalette.Cyan, PermPalette.CyanBright, PermPalette.Accent -> PermPalette.AccentLight
            PermPalette.Amber, PermPalette.AmberBright -> PermPalette.warningText(false)
            PermPalette.Crimson, PermPalette.CrimsonBright -> PermPalette.errorText(false)
            PermPalette.Violet, PermPalette.VioletBright -> PermPalette.VioletDeep
            PermPalette.SlateMuted -> PermPalette.TextSecondaryLight
            else -> color
        }
    }

    fun colorForAction(action: String): Color = when (action.uppercase()) {
        "ALLOW" -> Allow
        "FG_BLOCK" -> Foreground
        "IGNORE" -> Ignore
        "DENY" -> Deny
        "FAKE" -> Fake
        else -> Default
    }

    fun labelForAction(action: String): String = when (action.uppercase()) {
        "ALLOW" -> "放行"
        "FG_BLOCK" -> "后台拦截"
        "IGNORE" -> "返回空"
        "DENY" -> "已拒绝"
        "FAKE" -> "伪装数据"
        else -> "已记录"
    }
}

val LocalIsDarkTheme = compositionLocalOf { false }

/**
 * Crisp tabular monospace style for metrics, timestamps, package IDs, and coordinates.
 */
val MonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum"
)

/**
 * Sibling suite typography scale: 30/36, 24/31, 19/26, 16/23, 15/22, 14/20, 13/18, 12/17, 11/15.
 */
val PermTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 23.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum"
    )
)

val PermShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val DarkColors = darkColorScheme(
    primary = PermPalette.Accent,
    onPrimary = Color.White,
    primaryContainer = PermPalette.AccentSoftDark,
    onPrimaryContainer = Color(0xFFD8DFFF),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF080B14),
    secondaryContainer = Color(0x520C3B5C),
    onSecondaryContainer = Color(0xFF7DD3FC),
    tertiary = PermPalette.VioletBright,
    onTertiary = Color(0xFF1F1147),
    error = Color(0xFFFB7185),
    onError = Color(0xFF451220),
    errorContainer = Color(0x52451220),
    onErrorContainer = Color(0xFFFDA4AF),
    background = PermPalette.ObsidianBg,
    onBackground = PermPalette.TextPrimaryDark,
    surface = Color(0xFF131A2C),
    onSurface = PermPalette.TextPrimaryDark,
    surfaceVariant = Color(0xFF1D2640),
    onSurfaceVariant = PermPalette.TextSecondaryDark,
    surfaceContainerLowest = Color(0xFF05070D),
    surfaceContainerLow = PermPalette.ObsidianBg,
    surfaceContainer = Color(0xFF131A2C),
    surfaceContainerHigh = Color(0xFF1D2640),
    surfaceContainerHighest = Color(0xFF283044),
    outline = Color.White.copy(alpha = 0.18f),
    outlineVariant = Color.White.copy(alpha = 0.10f)
)

private val LightColors = lightColorScheme(
    primary = PermPalette.AccentLight,
    onPrimary = Color.White,
    primaryContainer = PermPalette.AccentSoftLight,
    onPrimaryContainer = Color(0xFF2D3BC9),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xBDE0F4FF),
    onSecondaryContainer = Color(0xFF0369A1),
    tertiary = PermPalette.VioletDeep,
    onTertiary = Color.White,
    error = Color(0xFFE11D48),
    onError = Color.White,
    errorContainer = Color(0xCCFFF0F3),
    onErrorContainer = Color(0xFFE11D48),
    background = PermPalette.CeramicBg,
    onBackground = PermPalette.TextPrimaryLight,
    surface = Color(0xFFF6F9FF),
    onSurface = PermPalette.TextPrimaryLight,
    surfaceVariant = Color(0xFFEAF0FB),
    onSurfaceVariant = PermPalette.TextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6F9FF),
    surfaceContainer = Color(0xFFEAF0FB),
    surfaceContainerHigh = Color(0xFFE0E8F7),
    surfaceContainerHighest = Color(0xFFDCE2EE),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0x183B5BDB)
)

@Composable
fun PermGuardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = PermTypography,
            shapes = PermShapes,
            content = content
        )
    }
}
