package com.sakana.liquidglass.controls

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.sakana.liquidglass.theme.LiquidGlassTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * iOS 26-inspired Liquid Glass interactive scrubber:
 * - Track gently swells from [trackHeightRest] -> [trackHeightActive] while scrubbing.
 * - Glossy capsule thumb smoothly blooms into a translucent crystal glass droplet while dragged,
 *   revealing the glowing accent track right through the lens with a curved specular rim.
 * - Set [scrollSafe] = `true` when placed inside vertically scrollable sheets so vertical scroll
 *   gestures yield cleanly and grabbing away from the thumb fine-tunes relatively without jumping.
 */
@Composable
fun AppleSlimSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
    activeTrackColor: Color = LiquidGlassTheme.colors.accent,
    trackHeightRest: Dp = 4.2.dp,
    trackHeightActive: Dp = 6.2.dp,
    thumbWidth: Dp = 24.dp,
    thumbHeight: Dp = 16.dp,
    scrollSafe: Boolean = false,
) {
    val colors = LiquidGlassTheme.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val clamped = value.coerceIn(0f, 1f)
    var widthPx by remember { mutableFloatStateOf(1f) }
    var isInteracting by remember { mutableStateOf(false) }
    var isLocalDragging by remember { mutableStateOf(false) }
    var localDragValue by remember { mutableFloatStateOf(clamped) }
    val latestClamped by rememberUpdatedState(clamped)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val thumbWidthPx = with(density) { thumbWidth.toPx() }
    val thumbHitHalfPx = with(density) { 28.dp.toPx() }
    val offsetBlendDistPx = with(density) { 36.dp.toPx() }

    val displayValue = if (isLocalDragging) localDragValue else clamped

    val activeProgressState = animateFloatAsState(
        targetValue = if (isInteracting) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "slider_droplet_progress",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(scrollSafe, thumbWidthPx) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture

                    val travelPx = (widthPx - thumbWidthPx).coerceAtLeast(1f)
                    val startX = down.position.x
                    val startY = down.position.y
                    val startVal = latestClamped
                    val currentThumbCenterX = thumbWidthPx * 0.5f + startVal * travelPx
                    val initialThumbOffset = startX - currentThumbCenterX
                    val startedNearThumb = abs(initialThumbOffset) <= thumbHitHalfPx

                    var isDragging = false
                    var dragAnchorX = startX
                    var dragAnchorVal = startVal
                    var exceededSlop = false
                    var lastHitEdge = -1

                    fun emitNorm(rawNorm: Float) {
                        val next = rawNorm.coerceIn(0f, 1f)
                        localDragValue = next
                        val edge = when {
                            next <= 0.002f -> 0
                            next >= 0.998f -> 1
                            else -> -1
                        }
                        if (edge != -1 && edge != lastHitEdge) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        lastHitEdge = edge
                        latestOnChange(next)
                    }

                    fun computeDragNorm(x: Float): Float {
                        return if (!scrollSafe) {
                            (x - thumbWidthPx * 0.5f) / travelPx
                        } else if (startedNearThumb) {
                            val blend = (abs(x - startX) / offsetBlendDistPx).coerceIn(0f, 1f)
                            val targetCenterX = x - initialThumbOffset * (1f - blend)
                            (targetCenterX - thumbWidthPx * 0.5f) / travelPx
                        } else {
                            dragAnchorVal + (x - dragAnchorX) / travelPx
                        }
                    }

                    if (!scrollSafe && startedNearThumb) {
                        isInteracting = true
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break

                            if (!change.pressed) {
                                if (isDragging) {
                                    isInteracting = false
                                    isLocalDragging = false
                                    latestOnFinished()
                                } else if (!scrollSafe && !exceededSlop && !change.isConsumed) {
                                    emitNorm((change.position.x - thumbWidthPx * 0.5f) / travelPx)
                                    latestOnFinished()
                                    isInteracting = false
                                } else {
                                    isInteracting = false
                                }
                                break
                            }

                            if (!isDragging) {
                                if (change.isConsumed) {
                                    isInteracting = false
                                    break
                                }
                                val dx = change.position.x - startX
                                val dy = change.position.y - startY
                                val absDx = abs(dx)
                                val absDy = abs(dy)

                                val vertThreshold = if (scrollSafe) touchSlop * 0.55f else touchSlop * 0.85f
                                val horizThreshold = if (scrollSafe) {
                                    if (startedNearThumb) touchSlop * 0.65f else touchSlop * 1.10f
                                } else {
                                    touchSlop * 0.45f
                                }

                                if (absDy > vertThreshold && absDy >= absDx * (if (scrollSafe) 0.85f else 1.15f)) {
                                    exceededSlop = true
                                    isInteracting = false
                                    break
                                }

                                if (absDx > horizThreshold && absDx > absDy * (if (scrollSafe) 1.30f else 1.05f)) {
                                    exceededSlop = true
                                    isDragging = true
                                    isInteracting = true
                                    isLocalDragging = true
                                    dragAnchorX = change.position.x
                                    dragAnchorVal = startVal
                                    localDragValue = startVal
                                    change.consume()
                                    if (scrollSafe) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    emitNorm(computeDragNorm(change.position.x))
                                }
                            } else {
                                if (change.positionChange() != Offset.Zero) {
                                    change.consume()
                                    emitNorm(computeDragNorm(change.position.x))
                                }
                            }
                        }
                    } finally {
                        isInteracting = false
                        isLocalDragging = false
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val activeFillBrush = remember(activeTrackColor) {
            Brush.verticalGradient(
                0.0f to activeTrackColor.copy(alpha = 0.92f),
                0.45f to activeTrackColor,
                1.0f to activeTrackColor,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeightActive)
                .drawBehind {
                    val p = activeProgressState.value
                    val hPx = lerp(trackHeightRest.toPx(), trackHeightActive.toPx(), p)
                    val topY = (size.height - hPx) * 0.5f
                    val cr = CornerRadius(hPx * 0.5f, hPx * 0.5f)
                    val bgColor = if (colors.isDark) {
                        Color.White.copy(alpha = lerp(0.18f, 0.24f, p))
                    } else {
                        Color.Black.copy(alpha = lerp(0.12f, 0.16f, p))
                    }
                    drawRoundRect(color = bgColor, topLeft = Offset(0f, topY), size = Size(size.width, hPx), cornerRadius = cr)
                    val fillW = (size.width * displayValue.coerceAtLeast(0.006f)).coerceAtMost(size.width)
                    drawRoundRect(brush = activeFillBrush, topLeft = Offset(0f, topY), size = Size(fillW, hPx), cornerRadius = cr)
                },
        )
        val thumbAmbient = Color.Black.copy(alpha = if (colors.isDark) 0.45f else 0.18f)
        val thumbSpot = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.22f)
        Box(
            modifier = Modifier
                .offset {
                    val maxTravelPx = (widthPx - thumbWidthPx).coerceAtLeast(0f)
                    IntOffset((maxTravelPx * displayValue).roundToInt(), 0)
                }
                .size(width = thumbWidth, height = thumbHeight)
                .graphicsLayer {
                    val p = activeProgressState.value
                    scaleX = lerp(1.0f, 1.24f, p)
                    scaleY = lerp(1.0f, 1.30f, p)
                    shadowElevation = lerp(4.5f, 8.5f, p).dp.toPx()
                    shape = CircleShape
                    ambientShadowColor = thumbAmbient
                    spotShadowColor = thumbSpot
                    clip = true
                }
                .drawBehind {
                    val p = activeProgressState.value
                    val coreAlpha = if (colors.isDark) lerp(0.95f, 0.22f, p) else lerp(0.98f, 0.26f, p)
                    drawRect(Color.White.copy(alpha = coreAlpha))
                    drawRect(
                        Brush.verticalGradient(
                            0.00f to Color.White.copy(alpha = lerp(0.50f, 0.62f, p)),
                            0.38f to Color.Transparent,
                            0.78f to Color.Transparent,
                            1.00f to if (colors.isDark) {
                                Color.White.copy(alpha = lerp(0.12f, 0.28f, p))
                            } else {
                                Color.Black.copy(alpha = lerp(0.05f, 0.09f, p))
                            },
                        )
                    )
                    val rimBrush = Brush.linearGradient(
                        colors = if (colors.isDark) {
                            listOf(
                                Color.White.copy(alpha = lerp(0.36f, 0.62f, p)),
                                Color.White.copy(alpha = lerp(0.12f, 0.20f, p)),
                                Color.Black.copy(alpha = 0.18f),
                                Color.White.copy(alpha = lerp(0.22f, 0.44f, p)),
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.85f),
                                Color.White.copy(alpha = lerp(0.48f, 0.65f, p)),
                                Color.Black.copy(alpha = lerp(0.10f, 0.14f, p)),
                                Color.White.copy(alpha = lerp(0.65f, 0.78f, p)),
                            )
                        }
                    )
                    val outline = CircleShape.createOutline(size, layoutDirection, this)
                    drawOutline(outline = outline, brush = rimBrush, style = Stroke(width = lerp(0.7f, 1.25f, p).dp.toPx()))
                },
        )
    }
}
