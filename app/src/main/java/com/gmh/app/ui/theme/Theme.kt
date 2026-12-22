package com.gmh.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.sakana.liquidglass.theme.LiquidGlassPalettes
import com.sakana.liquidglass.theme.LiquidGlassTheme

enum class ThemeMode { SYSTEM, DARK, LIGHT }

@Composable
fun GeminiHarnessTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    // Use Sakana palette (Mist Sea Teal + Koi Coral) with OLED pure black background in Dark mode
    val glassPalette = if (isDark) {
        LiquidGlassPalettes.SakanaDark.copy(
            background = Color(0xFF000000),
            secondaryBackground = Color(0xFF0A0C0F)
        )
    } else {
        LiquidGlassPalettes.SakanaLight
    }

    val m3Scheme = if (isDark) {
        darkColorScheme(
            primary = glassPalette.accent,
            onPrimary = Color.White,
            primaryContainer = glassPalette.accentSoftBg,
            onPrimaryContainer = glassPalette.accentSoftText,
            secondary = glassPalette.secondaryAccent,
            onSecondary = Color.White,
            background = glassPalette.background,
            onBackground = glassPalette.labelPrimary,
            surface = glassPalette.cardSurface,
            onSurface = glassPalette.labelPrimary,
            surfaceVariant = glassPalette.elevatedSurface,
            onSurfaceVariant = glassPalette.labelSecondary,
            outline = glassPalette.divider,
            error = glassPalette.destructive
        )
    } else {
        lightColorScheme(
            primary = glassPalette.accent,
            onPrimary = Color.White,
            primaryContainer = glassPalette.accentSoftBg,
            onPrimaryContainer = glassPalette.accentSoftText,
            secondary = glassPalette.secondaryAccent,
            onSecondary = Color.White,
            background = glassPalette.background,
            onBackground = glassPalette.labelPrimary,
            surface = glassPalette.cardSurface,
            onSurface = glassPalette.labelPrimary,
            surfaceVariant = glassPalette.elevatedSurface,
            onSurfaceVariant = glassPalette.labelSecondary,
            outline = glassPalette.divider,
            error = glassPalette.destructive
        )
    }

    LiquidGlassTheme(
        darkTheme = isDark,
        colors = glassPalette,
        configureSystemBars = true,
        provideStableStatusBarTop = true
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            content = content
        )
    }
}
