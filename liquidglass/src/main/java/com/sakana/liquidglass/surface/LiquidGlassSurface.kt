package com.sakana.liquidglass.surface

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.sakana.liquidglass.motion.rememberApplePressScaleState
import com.sakana.liquidglass.theme.LiquidGlassTheme
import com.sakana.liquidglass.theme.LocalStableStatusBarTop

/**
 * Core Liquid Glass container powered by Kyant0/AndroidLiquidGlass (`Backdrop`):
 * - With a live [backdrop]: renders true AGSL RuntimeShader SDF lens refraction (safely guarded
 *   for [CornerBasedShape]), chromatic dispersion, vibrancy, color luminance lift, Gaussian blur,
 *   directional AGSL specular rim [Highlight], sculpted concave [InnerShadow] meniscus,
 *   and touch-illuminated internal glass glow on clickable surfaces.
 * - Fallback when [backdrop] is `null`: multi-layered specular translucent surface.
 */
@Composable
fun LiquidGlassSurface(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    blurRadius: Dp = 6.dp,
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 24.dp,
    chromaticAberration: Boolean = true,
    strongTint: Boolean = false,
    crystalClear: Boolean = false,
    enableOuterShadow: Boolean = !crystalClear,
    highlightAngle: Float = 45f,
    elevation: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LiquidGlassTheme.colors
    val interactionSource = if (onClick != null) remember { MutableInteractionSource() } else null
    val isPressed = if (interactionSource != null) {
        interactionSource.collectIsPressedAsState().value
    } else {
        false
    }
    val pressScaleState = if (interactionSource != null) {
        rememberApplePressScaleState(interactionSource, pressedScale = 0.945f)
    } else {
        null
    }
    val pressGlowState = if (interactionSource != null) {
        animateFloatAsState(
            targetValue = if (isPressed) 1f else 0f,
            animationSpec = if (isPressed) {
                tween(durationMillis = 85, easing = FastOutSlowInEasing)
            } else {
                spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
            },
            label = "glass_press_glow",
        )
    } else {
        null
    }
    val scaleModifier = if (pressScaleState != null) {
        Modifier.graphicsLayer {
            val s = pressScaleState.value
            scaleX = s
            scaleY = s
        }
    } else {
        Modifier
    }
    val clickModifier = if (onClick != null && interactionSource != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
        )
    } else {
        Modifier
    }

    if (backdrop != null) {
        val isLightCrystal = !colors.isDark && crystalClear
        val surfaceTint = remember(colors.isDark, strongTint, crystalClear) {
            if (crystalClear) {
                if (colors.isDark) Color(0x20121216) else Color(0xA6FDFDFF)
            } else if (colors.isDark) {
                if (strongTint) Color(0x5A15151A) else Color(0x2C15151A)
            } else {
                if (strongTint) Color(0x88F4F5F8) else Color(0x7AEBEFF5)
            }
        }
        val topCausticSheen = remember(colors.isDark, crystalClear) {
            if (!colors.isDark && crystalClear) {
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
                    0.00f to Color.White.copy(
                        alpha = when {
                            colors.isDark && crystalClear -> 0.055f
                            colors.isDark -> 0.042f
                            else -> 0.24f
                        }
                    ),
                    0.34f to Color.Transparent,
                    0.80f to Color.Transparent,
                    1.00f to if (colors.isDark) {
                        Color.White.copy(alpha = if (crystalClear) 0.024f else 0.016f)
                    } else {
                        Color.Black.copy(alpha = 0.045f)
                    },
                )
            }
        }
        val crispBorder = remember(colors.isDark, crystalClear, strongTint) {
            if (colors.isDark) {
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (crystalClear) 0.17f else 0.14f),
                        Color.White.copy(alpha = 0.045f),
                        Color.White.copy(alpha = 0.018f),
                        Color.White.copy(alpha = if (crystalClear) 0.11f else 0.085f),
                    )
                )
            } else if (crystalClear) {
                Brush.linearGradient(
                    0.00f to Color.Black.copy(alpha = 0.13f),
                    0.45f to Color.Black.copy(alpha = 0.17f),
                    1.00f to Color.Black.copy(alpha = 0.24f),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                )
            } else {
                Brush.linearGradient(
                    0.00f to Color.Black.copy(alpha = 0.14f),
                    0.50f to Color.Black.copy(alpha = 0.17f),
                    1.00f to Color.Black.copy(alpha = 0.24f),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                )
            }
        }

        val backdropModifier = Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                colorControls(
                    brightness = if (colors.isDark) {
                        if (crystalClear) 0.03f else 0.02f
                    } else {
                        if (crystalClear) 0.015f else -0.01f
                    },
                    contrast = 1.025f,
                    saturation = if (colors.isDark) 1.12f else 1.08f,
                )
                blur(blurRadius.toPx())
                if (shape is CornerBasedShape) {
                    lens(
                        refractionHeight = refractionHeight.toPx(),
                        refractionAmount = refractionAmount.toPx(),
                        depthEffect = true,
                        chromaticAberration = chromaticAberration,
                    )
                }
            },
            highlight = if (isLightCrystal) {
                null
            } else {
                {
                    if (colors.isDark) {
                        Highlight(
                            width = if (crystalClear) 0.7.dp else 0.6.dp,
                            blurRadius = 0.55.dp,
                            alpha = (0.82f + 0.14f * (pressGlowState?.value ?: 0f)).coerceAtMost(0.96f),
                            style = HighlightStyle.Default(
                                color = Color.White.copy(
                                    alpha = ((if (crystalClear) 0.24f else 0.18f) + 0.14f * (pressGlowState?.value ?: 0f)).coerceAtMost(0.42f)
                                ),
                                blendMode = BlendMode.Plus,
                                angle = highlightAngle,
                                falloff = 1.65f,
                            ),
                        )
                    } else {
                        Highlight(
                            width = 0.65.dp,
                            blurRadius = 0.55.dp,
                            alpha = 0.90f,
                            style = HighlightStyle.Default(
                                color = Color.White.copy(alpha = 0.56f),
                                blendMode = BlendMode.SrcOver,
                                angle = highlightAngle,
                                falloff = 1.50f,
                            ),
                        )
                    }
                }
            },
            shadow = if (enableOuterShadow) {
                {
                    Shadow(
                        radius = elevation.coerceIn(8.dp, 18.dp),
                        offset = DpOffset(0.dp, 5.dp),
                        color = Color.Black.copy(alpha = if (colors.isDark) 0.34f else 0.11f),
                    )
                }
            } else {
                null
            },
            innerShadow = {
                if (colors.isDark) {
                    InnerShadow(
                        radius = if (crystalClear) 7.dp else 10.dp,
                        offset = DpOffset(0.dp, 1.2.dp),
                        color = Color.White.copy(
                            alpha = (if (crystalClear) 0.055f else 0.038f) + 0.04f * (pressGlowState?.value ?: 0f)
                        ),
                        blendMode = BlendMode.Plus,
                    )
                } else if (crystalClear) {
                    InnerShadow(
                        radius = 7.0.dp,
                        offset = DpOffset((-1.2).dp, (-1.2).dp),
                        color = Color.Black.copy(alpha = 0.055f),
                    )
                } else {
                    InnerShadow(
                        radius = 9.5.dp,
                        offset = DpOffset(0.dp, 1.5.dp),
                        color = Color.Black.copy(alpha = 0.075f),
                    )
                }
            },
            onDrawSurface = {
                drawRect(surfaceTint)
                drawRect(topCausticSheen)
                val glow = pressGlowState?.value ?: 0f
                if (glow > 0.005f) {
                    drawRect(Color.White.copy(alpha = (if (colors.isDark) 0.14f else 0.34f) * glow))
                }
            },
        )

        Box(
            modifier = modifier
                .then(scaleModifier)
                .then(backdropModifier)
                .clip(shape)
                .border(
                    width = when {
                        isLightCrystal -> 0.85.dp
                        !colors.isDark -> 0.8.dp
                        else -> 0.6.dp
                    },
                    brush = crispBorder,
                    shape = shape,
                )
                .then(clickModifier),
            content = content,
        )
    } else {
        val tintColor = if (strongTint) colors.glassTintStrong else colors.glassTint
        val isLightFallbackCircle = !colors.isDark && shape == CircleShape
        val borderBrush = remember(colors.isDark, isLightFallbackCircle) {
            if (colors.isDark) {
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.06f),
                        Color.White.copy(alpha = 0.02f),
                        Color.White.copy(alpha = 0.10f),
                    )
                )
            } else if (isLightFallbackCircle) {
                Brush.linearGradient(
                    0.00f to Color.Black.copy(alpha = 0.13f),
                    0.45f to Color.Black.copy(alpha = 0.17f),
                    1.00f to Color.Black.copy(alpha = 0.24f),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                )
            } else {
                Brush.linearGradient(
                    0.00f to Color.Black.copy(alpha = 0.14f),
                    0.50f to Color.Black.copy(alpha = 0.17f),
                    1.00f to Color.Black.copy(alpha = 0.24f),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                )
            }
        }
        val innerSheen = remember(colors.isDark, isLightFallbackCircle) {
            if (colors.isDark) {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.06f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.14f),
                    )
                )
            } else if (isLightFallbackCircle) {
                Brush.linearGradient(
                    0.00f to Color.White.copy(alpha = 0.28f),
                    0.38f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1.00f to Color.Black.copy(alpha = 0.03f),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                )
            } else {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.44f),
                        Color.White.copy(alpha = 0.08f),
                        Color.Black.copy(alpha = 0.045f),
                    )
                )
            }
        }

        Box(
            modifier = modifier
                .then(scaleModifier)
                .then(
                    if (enableOuterShadow) {
                        Modifier.shadow(
                            elevation = elevation,
                            shape = shape,
                            ambientColor = if (colors.isDark) Color.Black else Color.Black.copy(alpha = 0.14f),
                            spotColor = if (colors.isDark) Color.Black else Color.Black.copy(alpha = 0.16f),
                        )
                    } else {
                        Modifier
                    }
                )
                .clip(shape)
                .background(tintColor)
                .background(innerSheen)
                .then(
                    if (pressGlowState != null) {
                        Modifier.drawBehind {
                            val glow = pressGlowState.value
                            if (glow > 0.005f) {
                                drawRect(Color.White.copy(alpha = (if (colors.isDark) 0.12f else 0.26f) * glow))
                            }
                        }
                    } else {
                        Modifier
                    }
                )
                .border(width = if (colors.isDark) 0.6.dp else 0.85.dp, brush = borderBrush, shape = shape)
                .then(clickModifier),
            content = content,
        )
    }
}

/**
 * Circular Liquid Glass icon button with true spherical lens refraction & tactile press illumination.
 */
@Composable
fun LiquidGlassCircleButton(
    backdrop: Backdrop?,
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    crystalClear: Boolean = false,
    iconTint: Color = LiquidGlassTheme.colors.labelPrimary,
) {
    LiquidGlassSurface(
        backdrop = backdrop,
        shape = CircleShape,
        blurRadius = if (crystalClear) 2.8.dp else 4.5.dp,
        refractionHeight = if (crystalClear) 15.dp else 11.dp,
        refractionAmount = if (crystalClear) 28.dp else 20.dp,
        chromaticAberration = true,
        crystalClear = crystalClear,
        elevation = 8.dp,
        onClick = onClick,
        modifier = modifier.size(size),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier
                .size(iconSize)
                .align(Alignment.Center),
        )
    }
}

/**
 * Floating iOS 26-style Liquid Glass capsule toast pill (extracted from AndroidReader & AI-Timetable).
 */
@Composable
fun LiquidGlassToastPill(
    message: String,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color = LiquidGlassTheme.colors.accent,
) {
    val colors = LiquidGlassTheme.colors
    LiquidGlassSurface(
        backdrop = backdrop,
        shape = CircleShape,
        strongTint = true,
        elevation = 14.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = message,
                color = colors.labelPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Drop-in top-aligned host animating [LiquidGlassToastPill] below the stable status bar inset.
 */
@Composable
fun BoxScope.LiquidGlassToastHost(
    message: String?,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color = LiquidGlassTheme.colors.accent,
    extraTopPadding: Dp = 10.dp,
) {
    val stableStatusBarTop = LocalStableStatusBarTop.current
    AnimatedVisibility(
        visible = message != null,
        enter = slideInVertically { -it } + fadeIn(tween(180)),
        exit = slideOutVertically { -it } + fadeOut(tween(150)),
        modifier = modifier
            .align(Alignment.TopCenter)
            .padding(top = stableStatusBarTop + extraTopPadding, start = 20.dp, end = 20.dp),
    ) {
        LiquidGlassToastPill(
            message = message.orEmpty(),
            backdrop = backdrop,
            icon = icon,
            iconTint = iconTint,
        )
    }
}
