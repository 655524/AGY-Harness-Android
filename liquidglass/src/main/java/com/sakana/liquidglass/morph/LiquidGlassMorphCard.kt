package com.sakana.liquidglass.morph

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.sakana.liquidglass.theme.LiquidGlassTheme
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * High-FPS (120Hz) GPU-accelerated Liquid Glass surface builder used by morphing buttons & popovers:
 * Keeps layout size, shape, AGSL RenderEffect, Highlight layer, and InnerShadow layer 100% STATIC
 * across animation frames while delegating all scale/translation/alpha motion to [layerBlock],
 * where `kyant0/backdrop`'s `InverseLayerScope` automatically keeps background refraction locked.
 */
@Composable
fun LiquidGlassMorphCard(
    backdrop: Backdrop?,
    shape: Shape,
    layerBlock: GraphicsLayerScope.() -> Unit,
    modifier: Modifier = Modifier,
    blurRadius: Dp = 13.dp,
    refractionHeight: Dp = 20.dp,
    refractionAmount: Dp = 36.dp,
    darkSurfaceAlpha: Float = 0.76f,
    lightSurfaceAlpha: Float = 0.78f,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LiquidGlassTheme.colors
    val isLightOrb = !colors.isDark && shape == CircleShape
    val surfaceTint = remember(colors.isDark, darkSurfaceAlpha, lightSurfaceAlpha, isLightOrb) {
        when {
            colors.isDark -> Color(0xFF141418).copy(alpha = darkSurfaceAlpha)
            isLightOrb -> Color(0xFFFDFDFF).copy(alpha = lightSurfaceAlpha.coerceAtLeast(0.65f))
            else -> Color(0xFFFDFDFF).copy(alpha = lightSurfaceAlpha)
        }
    }
    val topCausticSheen = remember(colors.isDark, isLightOrb) {
        if (isLightOrb) {
            Brush.linearGradient(
                0.00f to Color.White.copy(alpha = 0.28f),
                0.36f to Color.Transparent,
                0.78f to Color.Transparent,
                1.00f to Color.Black.copy(alpha = 0.035f),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        } else {
            Brush.verticalGradient(
                0.00f to Color.White.copy(alpha = if (colors.isDark) 0.048f else 0.17f),
                0.30f to Color.Transparent,
                0.80f to Color.Transparent,
                1.00f to if (colors.isDark) Color.White.copy(alpha = 0.018f) else Color.Black.copy(alpha = 0.025f),
            )
        }
    }
    val rimBrush = remember(colors.isDark, isLightOrb) {
        if (colors.isDark) {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.16f),
                    Color.White.copy(alpha = 0.045f),
                    Color.White.copy(alpha = 0.018f),
                    Color.White.copy(alpha = 0.10f),
                )
            )
        } else if (isLightOrb) {
            Brush.linearGradient(
                0.00f to Color.Black.copy(alpha = 0.13f),
                0.45f to Color.Black.copy(alpha = 0.17f),
                1.00f to Color.Black.copy(alpha = 0.24f),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        } else {
            Brush.linearGradient(
                0.00f to Color.Black.copy(alpha = 0.15f),
                0.50f to Color.Black.copy(alpha = 0.18f),
                1.00f to Color.Black.copy(alpha = 0.25f),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        }
    }

    val glassModifier = if (backdrop != null) {
        Modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    colorControls(
                        brightness = when {
                            colors.isDark -> 0.02f
                            isLightOrb -> 0.015f
                            else -> 0.02f
                        },
                        contrast = if (isLightOrb) 1.025f else 1.03f,
                        saturation = if (colors.isDark) 1.12f else 1.08f,
                    )
                    blur(blurRadius.toPx())
                    if (shape is CornerBasedShape) {
                        lens(
                            refractionHeight = refractionHeight.toPx(),
                            refractionAmount = refractionAmount.toPx(),
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    }
                },
                highlight = if (colors.isDark) {
                    {
                        Highlight(
                            width = 0.7.dp,
                            blurRadius = 0.55.dp,
                            alpha = 0.84f,
                            style = HighlightStyle.Default(
                                color = Color.White.copy(alpha = 0.20f),
                                blendMode = BlendMode.Plus,
                                angle = 45f,
                                falloff = 1.65f,
                            ),
                        )
                    }
                } else {
                    null
                },
                shadow = null,
                innerShadow = {
                    if (colors.isDark) {
                        InnerShadow(
                            radius = 9.5.dp,
                            offset = DpOffset(0.dp, 1.4.dp),
                            color = Color.White.copy(alpha = 0.04f),
                            blendMode = BlendMode.Plus,
                        )
                    } else if (isLightOrb) {
                        InnerShadow(
                            radius = 7.0.dp,
                            offset = DpOffset((-1.2).dp, (-1.2).dp),
                            color = Color.Black.copy(alpha = 0.055f),
                        )
                    } else {
                        InnerShadow(
                            radius = 9.5.dp,
                            offset = DpOffset(0.dp, 1.5.dp),
                            color = Color.Black.copy(alpha = 0.065f),
                        )
                    }
                },
                layerBlock = layerBlock,
                onDrawSurface = {
                    drawRect(surfaceTint)
                    drawRect(topCausticSheen)
                },
            )
            .clip(shape)
            .border(
                width = when {
                    isLightOrb -> 0.85.dp
                    !colors.isDark -> 0.85.dp
                    else -> 0.55.dp
                },
                brush = rimBrush,
                shape = shape,
            )
    } else {
        Modifier
            .graphicsLayer(layerBlock)
            .clip(shape)
            .background(
                when {
                    colors.isDark -> Color(0xE818181C)
                    isLightOrb -> Color(0xDCFDFDFF)
                    else -> Color(0xF0F8F8FC)
                }
            )
            .background(topCausticSheen)
            .border(
                width = when {
                    isLightOrb -> 0.85.dp
                    !colors.isDark -> 0.85.dp
                    else -> 0.55.dp
                },
                brush = rimBrush,
                shape = shape,
            )
    }

    Box(
        modifier = modifier.then(glassModifier),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/**
 * Zero-recomposition 120Hz Liquid Glass Morph Card:
 * - Reads animated shape & surface alpha strictly in Draw/GraphicsLayer phases via deferred lambdas.
 * - Keeps AGSL lens/blur `effects` strictly constant during morphing (no per-frame RenderEffect rebuilds),
 *   temporarily downshifting to 1-tap refraction (`chromaticAberration = false`) and lighter blur while
 *   [isActivelyMorphing] is true, then seamlessly restoring full chromatic dispersion + InnerShadow at rest.
 * - Uses pre-cached Brushes and Strokes in `onDrawSurface` for zero per-frame allocations.
 */
@Composable
fun LiquidGlassDynamicMorphCard(
    backdrop: Backdrop?,
    shapeProvider: () -> Shape,
    surfaceAlphaProvider: () -> Float,
    modifier: Modifier = Modifier,
    blurRadius: Dp = 13.dp,
    refractionHeight: Dp = 20.dp,
    refractionAmount: Dp = 36.dp,
    isLightOrb: Boolean = false,
    isActivelyMorphing: Boolean = false,
    morphSheenProgressProvider: (() -> Float)? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    layerBlock: GraphicsLayerScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LiquidGlassTheme.colors
    val isDark = colors.isDark
    val density = LocalDensity.current
    val surfaceBaseColor = remember(isDark, isLightOrb) {
        if (isDark) Color(0xFF141418) else Color(0xFFFDFDFF)
    }
    val topCausticSheen = remember(isDark, isLightOrb) {
        if (isDark) {
            Brush.verticalGradient(
                0.00f to Color.White.copy(alpha = 0.08f),
                0.18f to Color.Transparent,
                0.85f to Color.Transparent,
                1.00f to Color.Black.copy(alpha = 0.14f),
            )
        } else if (isLightOrb) {
            Brush.linearGradient(
                0.00f to Color.White.copy(alpha = 0.34f),
                0.38f to Color.Transparent,
                0.76f to Color.Transparent,
                1.00f to Color.Black.copy(alpha = 0.06f),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        } else {
            Brush.linearGradient(
                0.00f to Color.White.copy(alpha = 0.28f),
                0.28f to Color.Transparent,
                0.76f to Color.Transparent,
                1.00f to Color.Black.copy(alpha = 0.045f),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        }
    }
    val cachedSheenHighlightBrush = remember {
        Brush.linearGradient(
            0.00f to Color.White,
            0.55f to Color.White.copy(alpha = 0.32f),
            1.00f to Color.Transparent,
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    }
    val rimBrush = remember(isDark, isLightOrb) {
        if (isDark) {
            Brush.linearGradient(
                0.00f to Color.White.copy(alpha = 0.28f),
                0.30f to Color.White.copy(alpha = 0.08f),
                0.70f to Color.White.copy(alpha = 0.05f),
                1.00f to Color.White.copy(alpha = 0.16f),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        } else if (isLightOrb) {
            Brush.linearGradient(
                0.00f to Color.Black.copy(alpha = 0.13f),
                0.50f to Color.Black.copy(alpha = 0.16f),
                1.00f to Color.Black.copy(alpha = 0.22f),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        } else {
            Brush.linearGradient(
                0.00f to Color.Black.copy(alpha = 0.15f),
                0.50f to Color.Black.copy(alpha = 0.18f),
                1.00f to Color.Black.copy(alpha = 0.25f),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        }
    }
    val borderWidthDp = if (isLightOrb || !isDark) 0.85.dp else 0.55.dp
    val rimStrokePx = with(density) { borderWidthDp.toPx() }
    val rimStroke = remember(rimStrokePx) { Stroke(width = rimStrokePx) }
    val activeBlurDp = if (isActivelyMorphing) minOf(blurRadius, 7.5.dp) else blurRadius

    val glassModifier = if (backdrop != null) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shapeProvider() },
            effects = {
                vibrancy()
                colorControls(
                    brightness = when {
                        isDark -> 0.02f
                        isLightOrb -> 0.015f
                        else -> 0.02f
                    },
                    contrast = if (isLightOrb) 1.025f else 1.03f,
                    saturation = if (isDark) 1.12f else 1.08f,
                )
                blur(activeBlurDp.toPx())
                if (shapeProvider() is CornerBasedShape) {
                    lens(
                        refractionHeight = refractionHeight.toPx(),
                        refractionAmount = refractionAmount.toPx(),
                        depthEffect = true,
                        chromaticAberration = !isActivelyMorphing,
                    )
                }
            },
            highlight = if (isDark && !isActivelyMorphing) {
                {
                    Highlight(
                        width = 0.7.dp,
                        blurRadius = 0.55.dp,
                        alpha = 0.84f,
                        style = HighlightStyle.Default(
                            color = Color.White.copy(alpha = 0.20f),
                            blendMode = BlendMode.Plus,
                            angle = 45f,
                            falloff = 1.65f,
                        ),
                    )
                }
            } else {
                null
            },
            shadow = null,
            innerShadow = if (isActivelyMorphing) {
                null
            } else {
                {
                    if (isDark) {
                        InnerShadow(
                            radius = 9.5.dp,
                            offset = DpOffset(0.dp, 1.4.dp),
                            color = Color.White.copy(alpha = 0.04f),
                            blendMode = BlendMode.Plus,
                        )
                    } else if (isLightOrb) {
                        InnerShadow(
                            radius = 7.0.dp,
                            offset = DpOffset((-1.2).dp, (-1.2).dp),
                            color = Color.Black.copy(alpha = 0.055f),
                        )
                    } else {
                        InnerShadow(
                            radius = 9.5.dp,
                            offset = DpOffset(0.dp, 1.5.dp),
                            color = Color.Black.copy(alpha = 0.065f),
                        )
                    }
                }
            },
            layerBlock = layerBlock,
            onDrawSurface = {
                drawRect(surfaceBaseColor.copy(alpha = surfaceAlphaProvider().coerceIn(0f, 1f)))
                drawRect(topCausticSheen)
                if (morphSheenProgressProvider != null) {
                    val sheenT = morphSheenProgressProvider.invoke().coerceIn(0f, 1f)
                    val sheenEnergy = sin(sheenT * PI).toFloat()
                    if (sheenEnergy > 0.01f) {
                        drawRect(
                            brush = cachedSheenHighlightBrush,
                            alpha = (if (isDark) 0.09f else 0.14f) * sheenEnergy,
                        )
                    }
                }
                val shape = shapeProvider()
                if (shape is CornerBasedShape) {
                    val half = rimStrokePx * 0.5f
                    val maxR = (min(size.width, size.height) * 0.5f - half).coerceAtLeast(0f)
                    val cornerPx = shape.topStart.toPx(size, this).coerceAtMost(maxR)
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = Offset(half, half),
                        size = Size((size.width - rimStrokePx).coerceAtLeast(0f), (size.height - rimStrokePx).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = rimStroke,
                    )
                } else {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    drawOutline(
                        outline = outline,
                        brush = rimBrush,
                        style = rimStroke,
                    )
                }
            },
        )
    } else {
        val fallbackBg = when {
            isDark -> Color(0xE818181C)
            isLightOrb -> Color(0xDCFDFDFF)
            else -> Color(0xF0F8F8FC)
        }
        Modifier
            .graphicsLayer {
                layerBlock()
                shape = shapeProvider()
                clip = true
            }
            .drawBehind {
                drawRect(fallbackBg)
                drawRect(topCausticSheen)
                val shape = shapeProvider()
                if (shape is CornerBasedShape) {
                    val half = rimStrokePx * 0.5f
                    val maxR = (min(size.width, size.height) * 0.5f - half).coerceAtLeast(0f)
                    val cornerPx = shape.topStart.toPx(size, this).coerceAtMost(maxR)
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = Offset(half, half),
                        size = Size((size.width - rimStrokePx).coerceAtLeast(0f), (size.height - rimStrokePx).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = rimStroke,
                    )
                } else {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    drawOutline(
                        outline = outline,
                        brush = rimBrush,
                        style = rimStroke,
                    )
                }
            }
    }

    Box(
        modifier = modifier.then(glassModifier),
        contentAlignment = contentAlignment,
        content = content,
    )
}
