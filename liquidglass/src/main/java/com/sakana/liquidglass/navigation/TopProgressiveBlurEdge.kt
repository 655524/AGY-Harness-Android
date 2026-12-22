package com.sakana.liquidglass.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.sakana.liquidglass.theme.LiquidGlassTheme
import com.sakana.liquidglass.theme.LocalStableStatusBarTop

/**
 * iOS 26-style seamless Progressive Variable Blur at the top edge (status bar + soft feather zone).
 * Stacks 3 smoothly alpha-masked RenderEffect blur bands (`7.dp -> 15.dp -> 24.dp`) via Offscreen
 * [BlendMode.DstIn] masking so scrolled content melts naturally into creamy blur behind the status bar.
 */
@Composable
fun TopProgressiveBlurEdge(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    extraFeatherHeight: Dp = 24.dp,
    tintColor: Color = LiquidGlassTheme.colors.background,
) {
    val colors = LiquidGlassTheme.colors
    val liveStatusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val stableStatusBarHeight = LocalStableStatusBarTop.current
    val statusBarHeight = if (stableStatusBarHeight > 0.dp) stableStatusBarHeight else liveStatusBarHeight
    val totalHeight = statusBarHeight + extraFeatherHeight

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight),
    ) {
        // Band 1: Full height gentle blur (7dp) fading smoothly to zero
        ProgressiveBlurBand(
            backdrop = backdrop,
            blurRadius = 7.dp,
            height = totalHeight,
            maskStops = arrayOf(
                0.00f to Color.Black,
                0.50f to Color.Black,
                0.76f to Color.Black.copy(alpha = 0.48f),
                1.00f to Color.Transparent,
            ),
        )

        // Band 2: Upper 82% medium creamy blur (15dp) fading smoothly
        ProgressiveBlurBand(
            backdrop = backdrop,
            blurRadius = 15.dp,
            height = totalHeight * 0.82f,
            maskStops = arrayOf(
                0.00f to Color.Black,
                0.46f to Color.Black,
                0.74f to Color.Black.copy(alpha = 0.42f),
                1.00f to Color.Transparent,
            ),
        )

        // Band 3: Status-bar zone dense blur (24dp) melting seamlessly into band 2
        ProgressiveBlurBand(
            backdrop = backdrop,
            blurRadius = 24.dp,
            height = totalHeight * 0.64f,
            maskStops = arrayOf(
                0.00f to Color.Black,
                0.48f to Color.Black,
                0.78f to Color.Black.copy(alpha = 0.32f),
                1.00f to Color.Transparent,
            ),
        )

        // Subtle atmospheric top tint keeping status bar clock & icons readable over any scrolled art
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to tintColor.copy(alpha = if (colors.isDark) 0.52f else 0.44f),
                        0.52f to tintColor.copy(alpha = if (colors.isDark) 0.22f else 0.18f),
                        0.82f to tintColor.copy(alpha = if (colors.isDark) 0.05f else 0.04f),
                        1.00f to Color.Transparent,
                    )
                ),
        )
    }
}

@Composable
private fun ProgressiveBlurBand(
    backdrop: Backdrop,
    blurRadius: Dp,
    height: Dp,
    maskStops: Array<Pair<Float, Color>>,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(colorStops = maskStops),
                    blendMode = BlendMode.DstIn,
                )
            }
            .drawPlainBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                effects = {
                    blur(blurRadius.toPx())
                },
            ),
    )
}
