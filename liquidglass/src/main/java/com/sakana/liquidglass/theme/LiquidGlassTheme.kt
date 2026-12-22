package com.sakana.liquidglass.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/** Classic Apple iOS Accent Blue (Light / Dark) — used in AndroidReader. */
val AppleBlueLight = Color(0xFF007AFF)
val AppleBlueDark = Color(0xFF0A84FF)

/** Sakana Signature Palette — 雾海青 & 锦鲤珊瑚橙 — used in AI-Timetable. */
val MistSeaTeal = Color(0xFF4A777D)
val MistSeaTealDark = Color(0xFF6BA6AE)
val KoiCoral = Color(0xFFFF7868)
val KoiCoralDark = Color(0xFFFF8879)

/**
 * Decoupled color token set powering all Liquid Glass & Apple UI primitive components.
 * Apps can either use built-in [LiquidGlassPalettes] or build custom brand palettes via
 * [lightLiquidGlassColors] / [darkLiquidGlassColors].
 */
@Immutable
data class LiquidGlassColors(
    val isDark: Boolean,
    val background: Color,
    val secondaryBackground: Color,
    val cardSurface: Color,
    val elevatedSurface: Color,
    val divider: Color,
    val labelPrimary: Color,
    val labelSecondary: Color,
    val labelTertiary: Color,
    /** Primary accent tint for active nav pills, sliders, segmented controls, and primary CTAs. */
    val accent: Color,
    val accentSoftBg: Color,
    val accentSoftText: Color,
    /** Optional secondary accent (e.g. Koi Coral) for highlights & dual-tone pulse orbs. */
    val secondaryAccent: Color,
    val secondaryAccentSoftBg: Color,
    val destructive: Color,
    val success: Color,
    /** Fallback translucent surface tint when `backdrop == null`. */
    val glassTint: Color,
    val glassTintStrong: Color,
    val glassHighlightTop: Color,
    val glassHighlightBottom: Color,
    val glassActivePill: Color,
)

fun lightLiquidGlassColors(
    accent: Color = AppleBlueLight,
    accentSoftBg: Color = Color(0xFFE5F1FF),
    accentSoftText: Color = Color(0xFF006AE0),
    secondaryAccent: Color = KoiCoral,
    secondaryAccentSoftBg: Color = Color(0xFFFFECE9),
    background: Color = Color(0xFFF5F5F7),
): LiquidGlassColors = LiquidGlassColors(
    isDark = false,
    background = background,
    secondaryBackground = Color(0xFFFFFFFF),
    cardSurface = Color(0xFFFFFFFF),
    elevatedSurface = Color(0xFFEBEBF0),
    divider = Color(0xFFE2E2E7),
    labelPrimary = Color(0xFF111113),
    labelSecondary = Color(0xFF686870),
    labelTertiary = Color(0xFF9A9AA2),
    accent = accent,
    accentSoftBg = accentSoftBg,
    accentSoftText = accentSoftText,
    secondaryAccent = secondaryAccent,
    secondaryAccentSoftBg = secondaryAccentSoftBg,
    destructive = Color(0xFFFF3B30),
    success = Color(0xFF34C759),
    glassTint = Color(0xAEFFFFFF),
    glassTintStrong = Color(0xC8F8F8FA),
    glassHighlightTop = Color(0xEEFFFFFF),
    glassHighlightBottom = Color(0x30000000),
    glassActivePill = Color(0x18000000),
)

fun darkLiquidGlassColors(
    accent: Color = AppleBlueDark,
    accentSoftBg: Color = Color(0xFF133256),
    accentSoftText: Color = Color(0xFF54A8FF),
    secondaryAccent: Color = KoiCoralDark,
    secondaryAccentSoftBg: Color = Color(0xFF361D1B),
    background: Color = Color(0xFF000000),
): LiquidGlassColors = LiquidGlassColors(
    isDark = true,
    background = background,
    secondaryBackground = Color(0xFF111113),
    cardSurface = Color(0xFF1C1C1E),
    elevatedSurface = Color(0xFF2C2C2E),
    divider = Color(0xFF2C2C2E),
    labelPrimary = Color(0xFFFFFFFF),
    labelSecondary = Color(0xFF98989F),
    labelTertiary = Color(0xFF636366),
    accent = accent,
    accentSoftBg = accentSoftBg,
    accentSoftText = accentSoftText,
    secondaryAccent = secondaryAccent,
    secondaryAccentSoftBg = secondaryAccentSoftBg,
    destructive = Color(0xFFFF453A),
    success = Color(0xFF30D158),
    glassTint = Color(0xB81A1A1E),
    glassTintStrong = Color(0xCC1E1E23),
    glassHighlightTop = Color(0x52FFFFFF),
    glassHighlightBottom = Color(0x18FFFFFF),
    glassActivePill = Color(0x26FFFFFF),
)

/** Built-in curated presets extracted from AndroidReader & AI-Timetable. */
object LiquidGlassPalettes {
    val AppleLight: LiquidGlassColors = lightLiquidGlassColors()
    val AppleDark: LiquidGlassColors = darkLiquidGlassColors()

    val SakanaLight: LiquidGlassColors = lightLiquidGlassColors(
        accent = MistSeaTeal,
        accentSoftBg = Color(0xFFE4F0F2),
        accentSoftText = Color(0xFF396166),
        secondaryAccent = KoiCoral,
        secondaryAccentSoftBg = Color(0xFFFFECE9),
    )

    val SakanaDark: LiquidGlassColors = darkLiquidGlassColors(
        accent = MistSeaTealDark,
        accentSoftBg = Color(0xFF172C2F),
        accentSoftText = Color(0xFF84BFC7),
        secondaryAccent = KoiCoralDark,
        secondaryAccentSoftBg = Color(0xFF361D1B),
    )
}

val LocalLiquidGlassColors = staticCompositionLocalOf { LiquidGlassPalettes.AppleLight }

/**
 * Stable top status bar + display cutout height that does not collapse to `0.dp`
 * when immersive screens temporarily hide system bars.
 */
val LocalStableStatusBarTop = compositionLocalOf { 0.dp }

object LiquidGlassTheme {
    val colors: LiquidGlassColors
        @Composable get() = LocalLiquidGlassColors.current
}

/**
 * Computes and caches the maximum of live status bar inset and `getInsetsIgnoringVisibility`
 * (statusBars + displayCutout) per orientation, preventing header vertical jitter when returning
 * from fullscreen/immersive views (e.g. reader or WebView).
 */
@Composable
fun rememberStableStatusBarTop(): Dp {
    val hostView = LocalView.current
    val density = LocalDensity.current
    val orientation = LocalConfiguration.current.orientation
    val liveStatusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val ignoringVisStatusBarTop = remember(hostView, orientation, liveStatusBarTop) {
        val rootInsets = ViewCompat.getRootWindowInsets(hostView)
        val statusTopPx = rootInsets
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())
            ?.top ?: 0
        val cutoutTopPx = rootInsets
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.displayCutout())
            ?.top ?: 0
        val topPx = maxOf(statusTopPx, cutoutTopPx)
        if (topPx > 0) with(density) { topPx.toDp() } else 0.dp
    }
    var cachedStatusBarTop by remember(orientation) { mutableStateOf(0.dp) }
    val candidateStatusBarTop = maxOf(liveStatusBarTop, ignoringVisStatusBarTop)
    if (candidateStatusBarTop > 0.dp && cachedStatusBarTop != candidateStatusBarTop) {
        cachedStatusBarTop = candidateStatusBarTop
    }
    return if (candidateStatusBarTop > 0.dp) candidateStatusBarTop else cachedStatusBarTop
}

/**
 * Convenience wrapper creating a root [LayerBackdrop] pre-filled with [backgroundColor] so
 * transparent areas of your app shell never refract raw black pixels on Android AGSL layers.
 */
@Composable
fun rememberLiquidGlassBackdrop(
    backgroundColor: Color = LiquidGlassTheme.colors.background,
): LayerBackdrop = rememberLayerBackdrop {
    drawRect(backgroundColor)
    drawContent()
}

/**
 * Root provider for all `com.sakana.liquidglass` components.
 * Wrap your app or screen hierarchy in [LiquidGlassTheme] (alongside or inside your own MaterialTheme).
 */
@Composable
fun LiquidGlassTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    colors: LiquidGlassColors = if (darkTheme) LiquidGlassPalettes.AppleDark else LiquidGlassPalettes.AppleLight,
    configureSystemBars: Boolean = false,
    provideStableStatusBarTop: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (configureSystemBars) {
        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? Activity)?.window
                if (window != null) {
                    @Suppress("DEPRECATION")
                    window.statusBarColor = Color.Transparent.toArgb()
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = Color.Transparent.toArgb()
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !colors.isDark
                    controller.isAppearanceLightNavigationBars = !colors.isDark
                }
            }
        }
    }

    if (provideStableStatusBarTop) {
        val stableTop = rememberStableStatusBarTop()
        CompositionLocalProvider(
            LocalLiquidGlassColors provides colors,
            LocalStableStatusBarTop provides stableTop,
            content = content,
        )
    } else {
        CompositionLocalProvider(
            LocalLiquidGlassColors provides colors,
            content = content,
        )
    }
}
