package com.sakana.liquidglass.controls

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.sakana.liquidglass.theme.LiquidGlassTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * iOS 26-style Draggable Liquid Glass Segmented Control:
 * Supports BOTH instant tap AND press-and-drag scrubbing across parallel options, with
 * scroll-safe gesture arbitration so vertical scrolling inside parent containers never misfires.
 */
@Composable
fun LiquidGlassSegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    fontSizeSp: Float = 13f,
    itemHeight: Dp = 34.dp,
    accentPill: Boolean = false,
    accentColor: Color = LiquidGlassTheme.colors.accent,
) {
    val colors = LiquidGlassTheme.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val count = items.size.coerceAtLeast(1)
    val safeSelected = selectedIndex.coerceIn(0, count - 1)
    val latestSelected by rememberUpdatedState(safeSelected)
    val latestOnSelect by rememberUpdatedState(onSelect)

    var isPressedOrDragging by remember { mutableStateOf(false) }
    var previewIndex by remember(safeSelected) { mutableIntStateOf(safeSelected) }
    val slideAnim = remember { Animatable(safeSelected.toFloat()) }

    var rawDragVelocity by remember { mutableFloatStateOf(0f) }
    var dragMoveStamp by remember { mutableIntStateOf(0) }
    LaunchedEffect(dragMoveStamp, isPressedOrDragging) {
        if (!isPressedOrDragging) {
            rawDragVelocity = 0f
        } else if (abs(rawDragVelocity) > 0.01f) {
            delay(70L)
            rawDragVelocity = 0f
        }
    }
    val smoothVelocityState = animateFloatAsState(
        targetValue = if (isPressedOrDragging) rawDragVelocity else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "seg_drag_velocity",
    )

    LaunchedEffect(safeSelected) {
        if (!isPressedOrDragging) {
            previewIndex = safeSelected
            slideAnim.animateTo(
                targetValue = safeSelected.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    val pressProgressState = animateFloatAsState(
        targetValue = if (isPressedOrDragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "seg_lens_press",
    )

    val trackShape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val pillShape = remember(cornerRadius) { RoundedCornerShape((cornerRadius - 2.5.dp).coerceAtLeast(8.dp)) }
    val trackBg = if (colors.isDark) Color.White.copy(alpha = 0.085f) else Color.Black.copy(alpha = 0.065f)
    val trackBorder = if (colors.isDark) Color.White.copy(alpha = 0.075f) else Color.Black.copy(alpha = 0.14f)

    // Outer Box is intentionally UNCLIPPED so the crystal glass pill smoothly overflows above/below when dragged
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(itemHeight + 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(trackShape)
                .background(trackBg)
                .border(0.65.dp, trackBorder, trackShape),
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
        ) {
            val itemWidthDp = maxWidth / count
            val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val itemWidthPx = totalWidthPx / count

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(count, totalWidthPx) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (down.isConsumed) return@awaitEachGesture
                            val startX = down.position.x
                            val startY = down.position.y
                            var isScrubbing = false
                            var cancelledByScroll = false
                            var movedPastSlop = false
                            var lastTickIdx = latestSelected
                            rawDragVelocity = 0f

                            val downIdx = (startX / itemWidthPx).toInt().coerceIn(0, count - 1)
                            if (downIdx == latestSelected) {
                                isPressedOrDragging = true
                            }

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        isPressedOrDragging = false
                                        rawDragVelocity = 0f
                                        if (!cancelledByScroll && !change.isConsumed) {
                                            val finalIdx = if (isScrubbing) {
                                                slideAnim.value.roundToInt().coerceIn(0, count - 1)
                                            } else if (!movedPastSlop) {
                                                (change.position.x / itemWidthPx).toInt().coerceIn(0, count - 1)
                                            } else {
                                                latestSelected
                                            }
                                            previewIndex = finalIdx
                                            if (finalIdx != latestSelected) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                latestOnSelect(finalIdx)
                                            }
                                            scope.launch {
                                                slideAnim.animateTo(
                                                    targetValue = finalIdx.toFloat(),
                                                    animationSpec = spring(
                                                        dampingRatio = 0.70f,
                                                        stiffness = Spring.StiffnessMediumLow,
                                                    ),
                                                )
                                            }
                                        } else {
                                            previewIndex = latestSelected
                                            scope.launch {
                                                slideAnim.animateTo(
                                                    targetValue = latestSelected.toFloat(),
                                                    animationSpec = spring(
                                                        dampingRatio = 0.72f,
                                                        stiffness = Spring.StiffnessMedium,
                                                    ),
                                                )
                                            }
                                        }
                                        break
                                    }

                                    val dx = change.position.x - startX
                                    val dy = change.position.y - startY
                                    if (!isScrubbing) {
                                        if (change.isConsumed || (abs(dy) > touchSlop * 0.65f && abs(dy) > abs(dx) * 1.05f)) {
                                            cancelledByScroll = true
                                            movedPastSlop = true
                                            isPressedOrDragging = false
                                            previewIndex = latestSelected
                                            scope.launch {
                                                slideAnim.animateTo(
                                                    targetValue = latestSelected.toFloat(),
                                                    animationSpec = spring(
                                                        dampingRatio = 0.72f,
                                                        stiffness = Spring.StiffnessMedium,
                                                    ),
                                                )
                                            }
                                            break
                                        }
                                        if (abs(dx) > touchSlop * 0.65f && abs(dx) > abs(dy) * 1.25f) {
                                            isScrubbing = true
                                            movedPastSlop = true
                                            isPressedOrDragging = true
                                        }
                                    }
                                    if (isScrubbing) {
                                        val delta = change.positionChange()
                                        change.consume()
                                        val velSample = (delta.x / itemWidthPx * 6.5f).coerceIn(-1f, 1f)
                                        rawDragVelocity = (rawDragVelocity * 0.65f + velSample * 0.35f).coerceIn(-1f, 1f)
                                        dragMoveStamp++

                                        val rawSlot = (change.position.x - itemWidthPx * 0.5f) / itemWidthPx
                                        val clampedSlot = rawSlot.coerceIn(-0.08f, (count - 1) + 0.08f)
                                        scope.launch { slideAnim.snapTo(clampedSlot) }

                                        val hoveredIdx = clampedSlot.roundToInt().coerceIn(0, count - 1)
                                        if (hoveredIdx != lastTickIdx) {
                                            lastTickIdx = hoveredIdx
                                            previewIndex = hoveredIdx
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                }
                            } finally {
                                isPressedOrDragging = false
                                rawDragVelocity = 0f
                            }
                        }
                    },
            ) {
                val pillAmbientColor = if (accentPill) accentColor.copy(alpha = 0.36f) else Color.Black.copy(alpha = 0.16f)
                val pillSpotColor = if (accentPill) accentColor.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.22f)
                Box(
                    modifier = Modifier
                        .offset { IntOffset((slideAnim.value * itemWidthPx).roundToInt(), 0) }
                        .width(itemWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val p = pressProgressState.value
                            val stretch = abs(smoothVelocityState.value)
                            scaleX = lerp(1.0f, 1.07f, p) * (1f + stretch * 0.055f)
                            scaleY = lerp(1.0f, 1.18f, p) * (1f - stretch * 0.032f)
                            shadowElevation = lerp(1.5f, 7.5f, p).dp.toPx()
                            shape = pillShape
                            ambientShadowColor = pillAmbientColor
                            spotShadowColor = pillSpotColor
                            clip = true
                        }
                        .drawBehind {
                            val p = pressProgressState.value
                            val fill = when {
                                accentPill -> accentColor.copy(alpha = lerp(0.96f, 0.72f, p))
                                colors.isDark -> Color.White.copy(alpha = lerp(0.20f, 0.13f, p))
                                else -> Color.White.copy(alpha = lerp(0.84f, 0.42f, p))
                            }
                            drawRect(fill)
                            drawRect(
                                Brush.verticalGradient(
                                    0.00f to Color.White.copy(
                                        alpha = when {
                                            accentPill -> lerp(0.20f, 0.36f, p)
                                            colors.isDark -> lerp(0.13f, 0.24f, p)
                                            else -> lerp(0.38f, 0.52f, p)
                                        }
                                    ),
                                    0.42f to Color.Transparent,
                                    0.82f to Color.Transparent,
                                    1.00f to if (colors.isDark || accentPill) {
                                        Color.White.copy(alpha = lerp(0.03f, 0.14f, p))
                                    } else {
                                        Color.Black.copy(alpha = lerp(0.03f, 0.07f, p))
                                    },
                                )
                            )
                            val rim = when {
                                accentPill -> Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = lerp(0.26f, 0.56f, p)),
                                        Color.White.copy(alpha = lerp(0.08f, 0.18f, p)),
                                        Color.White.copy(alpha = lerp(0.16f, 0.42f, p)),
                                    )
                                )
                                colors.isDark -> Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = lerp(0.20f, 0.44f, p)),
                                        Color.White.copy(alpha = lerp(0.06f, 0.14f, p)),
                                        Color.White.copy(alpha = lerp(0.12f, 0.30f, p)),
                                    )
                                )
                                else -> Brush.linearGradient(
                                    0.00f to Color.Black.copy(alpha = lerp(0.13f, 0.17f, p)),
                                    0.55f to Color.Black.copy(alpha = lerp(0.16f, 0.20f, p)),
                                    1.00f to Color.Black.copy(alpha = lerp(0.22f, 0.26f, p)),
                                    start = Offset.Zero,
                                    end = Offset.Infinite,
                                )
                            }
                            val outline = pillShape.createOutline(size, layoutDirection, this)
                            drawOutline(outline = outline, brush = rim, style = Stroke(width = lerp(0.7f, 1.05f, p).dp.toPx()))
                        },
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEachIndexed { idx, label ->
                        val selected = idx == previewIndex
                        val textColor by animateColorAsState(
                            targetValue = when {
                                selected && accentPill -> Color.White
                                selected -> colors.labelPrimary
                                else -> colors.labelSecondary
                            },
                            animationSpec = tween(160),
                            label = "seg_text_color",
                        )
                        val labelScaleState = animateFloatAsState(
                            targetValue = if (selected && isPressedOrDragging) 1.06f else 1.0f,
                            animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                            label = "seg_label_scale",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    val s = labelScaleState.value
                                    scaleX = s
                                    scaleY = s
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = textColor,
                                fontSize = fontSizeSp.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
