package com.sakana.liquidglass.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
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
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.sakana.liquidglass.shader.inwardPinchLens
import com.sakana.liquidglass.theme.LiquidGlassTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class GlassNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
)

/**
 * Floating iOS 26 Liquid Glass Pill Navigation Bar powered by Kyant0/AndroidLiquidGlass + custom
 * [inwardPinchLens] AGSL shader.
 *
 * Supports BOTH:
 * 1. Instant tap selection on any tab
 * 2. Press-and-drag scrubbing on the inner liquid-glass oval lens across tabs with continuous
 *    optical melt (frosted pill -> crystal magnifying lens), velocity-reactive liquid inertia,
 *    dynamic AGSL specular angle shimmer, spring physics, and crisp haptic ticks.
 *
 * Dual-layer optical architecture:
 * - Layer 1 (`navBarDockBackdrop`): frosted glass dock platform
 * - Layer 2: visible resting unselected icons & labels outside the lens
 * - Layer 3 (`navBarActiveIconsBackdrop`): offscreen-only vibrant [activeTint] icons & labels
 *   captured at full opacity while hidden at `alpha = 0.001f`, so the sliding glass droplet
 *   refracts ONLY pixels inside the lens into vibrant [activeTint] with rim chromatic dispersion.
 */
@Composable
fun LiquidGlassBottomNavBar(
    backdrop: Backdrop,
    items: List<GlassNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    darkUnderlayOverlap: Float = 0f,
    activeTint: Color = LiquidGlassTheme.colors.accent,
) {
    val colors = LiquidGlassTheme.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestSelected by rememberUpdatedState(selectedIndex)

    var isPressedOrDragging by remember { mutableStateOf(false) }
    var activePreviewIndex by remember(selectedIndex) { mutableIntStateOf(selectedIndex) }
    val pillFractionAnim = remember { Animatable(selectedIndex.toFloat()) }
    var isScrubbingPill by remember { mutableStateOf(false) }
    var livePillSlot by remember { mutableFloatStateOf(selectedIndex.toFloat()) }

    // Velocity-reactive liquid stretch & highlight shimmer (auto-settles when finger holds still)
    var rawDragVelocity by remember { mutableFloatStateOf(0f) }
    var dragMoveStamp by remember { mutableIntStateOf(0) }
    LaunchedEffect(dragMoveStamp, isPressedOrDragging) {
        if (!isPressedOrDragging) {
            rawDragVelocity = 0f
        } else if (abs(rawDragVelocity) > 0.01f) {
            delay(75L)
            rawDragVelocity = 0f
        }
    }
    val smoothVelocityState = animateFloatAsState(
        targetValue = if (isPressedOrDragging) rawDragVelocity else 0f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 300f),
        label = "nav_lens_velocity",
    )

    // Sync spring animation when tab changes externally (e.g., BackHandler or programmatic navigation)
    LaunchedEffect(selectedIndex) {
        if (!isPressedOrDragging) {
            activePreviewIndex = selectedIndex
            pillFractionAnim.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    // Continuous spring progress (0 = calm resting frosted capsule, 1 = overflowing crystal water droplet)
    val pressProgressState = animateFloatAsState(
        targetValue = if (isPressedOrDragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 340f),
        label = "nav_lens_press_progress",
    )

    // Smoothly adapts Light-Mode glass frosting when dark UI scrolls beneath the floating dock
    val smoothDarkOverlapState = animateFloatAsState(
        targetValue = if (colors.isDark) 0f else darkUnderlayOverlap.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160),
        label = "nav_dark_underlay_overlap",
    )
    val dockTopSheen = remember(colors.isDark) {
        if (colors.isDark) {
            Brush.verticalGradient(
                0.00f to Color.White.copy(alpha = 0.14f),
                0.24f to Color.White.copy(alpha = 0.04f),
                0.55f to Color.Transparent,
                0.86f to Color.Transparent,
                1.00f to Color.White.copy(alpha = 0.055f),
            )
        } else {
            Brush.verticalGradient(
                0.00f to Color.White.copy(alpha = 0.40f),
                0.26f to Color.White.copy(alpha = 0.08f),
                0.52f to Color.Transparent,
                0.84f to Color.Transparent,
                1.00f to Color.Black.copy(alpha = 0.055f),
            )
        }
    }
    val pillTopMeniscusBrush = remember {
        Brush.verticalGradient(
            0.00f to Color.White,
            0.14f to Color.Transparent,
            1.00f to Color.Transparent,
        )
    }
    val pillBottomMeniscusBrush = remember(colors.isDark) {
        val rimTint = if (colors.isDark) Color.White else Color.Black
        Brush.verticalGradient(
            0.00f to Color.Transparent,
            0.88f to Color.Transparent,
            1.00f to rimTint,
        )
    }

    val navHorizontalPad = if (items.size >= 4) 18.dp else 36.dp
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = navHorizontalPad, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        val navBarDockBackdrop = rememberLayerBackdrop {
            drawContent()
        }
        val navBarActiveIconsBackdrop = rememberLayerBackdrop {
            drawContent()
        }
        val pillLensBackdrop = rememberCombinedBackdrop(backdrop, navBarDockBackdrop, navBarActiveIconsBackdrop)

        // Outer wrapper intentionally NOT clipped so the active glass oval smoothly overflows
        // above & below the 64dp base glass platform when held/dragged.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Layer 1: Base floating Liquid Glass dock platform
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(navBarDockBackdrop)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        effects = {
                            vibrancy()
                            colorControls(
                                brightness = if (colors.isDark) {
                                    0.09f
                                } else {
                                    lerp(0.01f, 0.03f, smoothDarkOverlapState.value)
                                },
                                contrast = if (colors.isDark) 1.06f else 1.04f,
                                saturation = if (colors.isDark) 1.18f else 1.12f,
                            )
                            blur((if (colors.isDark) 2.2.dp else lerp(1.8f, 2.4f, smoothDarkOverlapState.value).dp).toPx())
                            lens(
                                refractionHeight = 15.dp.toPx(),
                                refractionAmount = (if (colors.isDark) 24.dp else 26.dp).toPx(),
                                depthEffect = true,
                                chromaticAberration = false,
                            )
                        },
                        highlight = {
                            if (colors.isDark) {
                                Highlight(
                                    width = 0.75.dp,
                                    blurRadius = 0.55.dp,
                                    alpha = 0.85f,
                                    style = HighlightStyle.Default(
                                        color = Color.White.copy(alpha = 0.24f),
                                        blendMode = BlendMode.Plus,
                                        angle = 45f,
                                        falloff = 1.65f,
                                    ),
                                )
                            } else {
                                Highlight(
                                    width = 0.85.dp,
                                    blurRadius = 0.65.dp,
                                    alpha = 0.86f,
                                    style = HighlightStyle.Default(
                                        color = Color.White.copy(alpha = 0.55f),
                                        blendMode = BlendMode.SrcOver,
                                        angle = 45f,
                                        falloff = 1.55f,
                                    ),
                                )
                            }
                        },
                        shadow = {
                            Shadow(
                                radius = 18.dp,
                                offset = DpOffset(0.dp, 6.dp),
                                color = Color.Black.copy(alpha = if (colors.isDark) 0.38f else 0.10f),
                            )
                        },
                        innerShadow = {
                            if (colors.isDark) {
                                InnerShadow(
                                    radius = 8.dp,
                                    offset = DpOffset(0.dp, 1.3.dp),
                                    color = Color.White.copy(alpha = 0.045f),
                                    blendMode = BlendMode.Plus,
                                )
                            } else {
                                InnerShadow(
                                    radius = 8.dp,
                                    offset = DpOffset(0.dp, 1.2.dp),
                                    color = Color.Black.copy(alpha = 0.055f),
                                )
                            }
                        },
                        onDrawSurface = {
                            val tint = if (colors.isDark) {
                                Color(0xFF3A3A42).copy(alpha = 0.30f)
                            } else {
                                Color.White.copy(alpha = lerp(0.18f, 0.24f, smoothDarkOverlapState.value))
                            }
                            drawRect(tint)
                            drawRect(dockTopSheen)
                        },
                    )
                    .clip(CircleShape)
                    .drawWithContent {
                        drawContent()
                        val p = pressProgressState.value
                        val strokePx = lerp(0.85f, 1.05f, p).dp.toPx()
                        val half = strokePx * 0.5f
                        val r = (size.height * 0.5f - half).coerceAtLeast(0f)
                        val rimBrush = if (colors.isDark) {
                            Brush.verticalGradient(
                                0.00f to Color.White.copy(alpha = lerp(0.32f, 0.42f, p)),
                                0.45f to Color.White.copy(alpha = lerp(0.10f, 0.16f, p)),
                                1.00f to Color.White.copy(alpha = lerp(0.22f, 0.30f, p)),
                            )
                        } else {
                            Brush.verticalGradient(
                                0.00f to Color.Black.copy(alpha = lerp(0.12f, 0.18f, p)),
                                0.50f to Color.Black.copy(alpha = lerp(0.08f, 0.14f, p)),
                                1.00f to Color.Black.copy(alpha = lerp(0.16f, 0.24f, p)),
                            )
                        }
                        drawRoundRect(
                            brush = rimBrush,
                            topLeft = Offset(half, half),
                            size = Size((size.width - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f)),
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = strokePx),
                        )
                    },
            )

            // Layer 2: Resting unselected tab icons & labels (visible outside the sliding glass oval)
            val restInkColor = if (colors.isDark) colors.labelSecondary else Color(0xFF141418)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = restInkColor,
                            modifier = Modifier.size(23.dp),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = item.label,
                            color = restInkColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Layer 3: Offscreen-only Accent active tab icons & labels
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.001f },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                        .layerBackdrop(navBarActiveIconsBackdrop),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEachIndexed { index, item ->
                        val isHovered = index == activePreviewIndex
                        val itemScaleState = animateFloatAsState(
                            targetValue = if (isHovered && isPressedOrDragging) 1.05f else 1.0f,
                            animationSpec = spring(dampingRatio = 0.60f, stiffness = Spring.StiffnessMedium),
                            label = "tab_item_scale",
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    val s = itemScaleState.value
                                    scaleX = s
                                    scaleY = s
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = item.selectedIcon,
                                contentDescription = null,
                                tint = activeTint,
                                modifier = Modifier.size(23.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = item.label,
                                color = activeTint,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Unclipped interactive layer ON TOP hosting the overflowing Liquid Glass magnifying lens pill
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
            ) {
                val count = items.size.coerceAtLeast(1)
                val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                val itemWidthPx = totalWidthPx / count

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(count, totalWidthPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startX = down.position.x
                                var totalDragX = 0f
                                var isScrubbing = false
                                var lastTickIdx = latestSelected
                                isPressedOrDragging = true
                                rawDragVelocity = 0f

                                val downTabIdx = (startX / itemWidthPx).toInt().coerceIn(0, count - 1)
                                if (downTabIdx != latestSelected) {
                                    activePreviewIndex = downTabIdx
                                    lastTickIdx = downTabIdx
                                    scope.launch {
                                        pillFractionAnim.animateTo(
                                            downTabIdx.toFloat(),
                                            spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                                        )
                                    }
                                }

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        val releaseSlot = if (isScrubbing) livePillSlot else pillFractionAnim.value
                                        val finalIdx = if (isScrubbing) {
                                            releaseSlot.roundToInt().coerceIn(0, count - 1)
                                        } else {
                                            (change.position.x / itemWidthPx).toInt().coerceIn(0, count - 1)
                                        }
                                        isPressedOrDragging = false
                                        rawDragVelocity = 0f
                                        activePreviewIndex = finalIdx
                                        if (finalIdx != latestSelected) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            latestOnSelect(finalIdx)
                                        }
                                        scope.launch {
                                            if (isScrubbing) {
                                                pillFractionAnim.snapTo(releaseSlot)
                                                isScrubbingPill = false
                                            }
                                            pillFractionAnim.animateTo(
                                                targetValue = finalIdx.toFloat(),
                                                animationSpec = spring(
                                                    dampingRatio = 0.70f,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            )
                                        }
                                        break
                                    }

                                    val delta = change.positionChange()
                                    totalDragX += abs(delta.x)
                                    if (!isScrubbing && totalDragX > 8f) {
                                        isScrubbing = true
                                        isScrubbingPill = true
                                    }
                                    if (isScrubbing) {
                                        change.consume()
                                        val velSample = (delta.x / itemWidthPx * 6.5f).coerceIn(-1f, 1f)
                                        rawDragVelocity = (rawDragVelocity * 0.65f + velSample * 0.35f).coerceIn(-1f, 1f)
                                        dragMoveStamp++

                                        val rawSlot = (change.position.x - itemWidthPx * 0.5f) / itemWidthPx
                                        val clampedSlot = rawSlot.coerceIn(-0.08f, (count - 1) + 0.08f)
                                        livePillSlot = clampedSlot

                                        val hoveredIdx = clampedSlot.roundToInt().coerceIn(0, count - 1)
                                        if (hoveredIdx != lastTickIdx) {
                                            lastTickIdx = hoveredIdx
                                            activePreviewIndex = hoveredIdx
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    // Sliding active Liquid Glass magnifying oval lens (0 recompositions at 120fps)
                    Box(
                        modifier = Modifier
                            .layout { measurable, _ ->
                                val slot = if (isScrubbingPill) livePillSlot else pillFractionAnim.value
                                val p = pressProgressState.value
                                val stretchFactor = abs(smoothVelocityState.value)
                                val sx = lerp(1.0f, 1.15f, p) * (1f + stretchFactor * 0.08f)
                                val sy = lerp(1.0f, 1.18f, p) * (1f - stretchFactor * 0.07f)
                                val pillW = (itemWidthPx * sx).roundToInt().coerceAtLeast(1)
                                val pillH = (trackHeightPx * sy).roundToInt().coerceAtLeast(1)
                                val placeable = measurable.measure(Constraints.fixed(pillW, pillH))
                                layout(0, 0) {
                                    val centerX = (slot + 0.5f) * itemWidthPx
                                    val x = (centerX - pillW * 0.5f).roundToInt()
                                    val y = ((trackHeightPx - pillH) * 0.5f).roundToInt()
                                    placeable.place(x, y)
                                }
                            }
                            .drawBackdrop(
                                backdrop = pillLensBackdrop,
                                shape = { CircleShape },
                                effects = {
                                    val p = pressProgressState.value
                                    vibrancy()
                                    colorControls(
                                        brightness = if (colors.isDark) {
                                            lerp(0.03f, 0.045f, p)
                                        } else {
                                            lerp(0.00f, 0.012f, p)
                                        },
                                        contrast = if (colors.isDark) {
                                            lerp(1.03f, 1.06f, p)
                                        } else {
                                            lerp(1.01f, 1.045f, p)
                                        },
                                        saturation = if (colors.isDark) {
                                            lerp(1.10f, 1.24f, p)
                                        } else {
                                            lerp(1.06f, 1.24f, p)
                                        },
                                    )
                                    if (p > 0.01f) {
                                        inwardPinchLens(
                                            refractionHeight = lerp(0f, 18.5f, p).dp.toPx(),
                                            refractionAmount = lerp(0f, 2.7f, p).dp.toPx(),
                                            horizHeight = lerp(0f, 12.0f, p).dp.toPx(),
                                            horizAmount = lerp(0f, 11.5f, p).dp.toPx(),
                                            depthEffect = 0.32f,
                                            chromaticAberration = 0.72f,
                                        )
                                    }
                                },
                                highlight = {
                                    val p = pressProgressState.value
                                    val dynamicHighlightAngle = 45f + smoothVelocityState.value * 24f
                                    if (colors.isDark) {
                                        Highlight(
                                            width = lerp(0.55f, 1.00f, p).dp,
                                            blurRadius = lerp(0.45f, 0.70f, p).dp,
                                            alpha = lerp(0.42f, 0.66f, p),
                                            style = HighlightStyle.Default(
                                                color = Color.White.copy(alpha = lerp(0.16f, 0.26f, p)),
                                                blendMode = BlendMode.Plus,
                                                angle = dynamicHighlightAngle,
                                                falloff = lerp(1.65f, 1.42f, p),
                                            ),
                                        )
                                    } else {
                                        Highlight(
                                            width = lerp(0.55f, 1.05f, p).dp,
                                            blurRadius = lerp(0.45f, 0.75f, p).dp,
                                            alpha = lerp(0.32f, 0.62f, p),
                                            style = HighlightStyle.Default(
                                                color = Color.White.copy(alpha = lerp(0.32f, 0.46f, p)),
                                                blendMode = BlendMode.SrcOver,
                                                angle = dynamicHighlightAngle,
                                                falloff = lerp(1.60f, 1.40f, p),
                                            ),
                                        )
                                    }
                                },
                                shadow = {
                                    val p = pressProgressState.value
                                    Shadow(
                                        radius = lerp(0f, 9.5f, p).dp,
                                        offset = DpOffset(0.dp, lerp(0f, 3.5f, p).dp),
                                        color = Color.Black.copy(alpha = if (colors.isDark) lerp(0f, 0.36f, p) else lerp(0f, 0.18f, p)),
                                    )
                                },
                                innerShadow = {
                                    val p = pressProgressState.value
                                    if (colors.isDark) {
                                        InnerShadow(
                                            radius = lerp(4.5f, 7.2f, p).dp,
                                            offset = DpOffset(0.dp, lerp(0.7f, 1.2f, p).dp),
                                            color = Color.White.copy(alpha = lerp(0.025f, 0.042f, p)),
                                            blendMode = BlendMode.Plus,
                                        )
                                    } else {
                                        InnerShadow(
                                            radius = lerp(3.5f, 6.5f, p).dp,
                                            offset = DpOffset(0.dp, lerp(0.5f, 1.1f, p).dp),
                                            color = Color.Black.copy(alpha = lerp(0.025f, 0.045f, p)),
                                        )
                                    }
                                },
                                onDrawSurface = {
                                    val p = pressProgressState.value
                                    if (colors.isDark) {
                                        drawRect(Color.White.copy(alpha = lerp(0.12f, 0.0f, p)))
                                    } else {
                                        drawRect(Color(0xFFD8DCE6).copy(alpha = lerp(0.34f, 0.0f, p)))
                                    }
                                    drawRect(
                                        brush = pillTopMeniscusBrush,
                                        alpha = if (colors.isDark) lerp(0.045f, 0.085f, p) else lerp(0.12f, 0.16f, p),
                                    )
                                    drawRect(
                                        brush = pillBottomMeniscusBrush,
                                        alpha = if (colors.isDark) lerp(0.02f, 0.04f, p) else lerp(0.015f, 0.03f, p),
                                    )
                                },
                            )
                            .clip(CircleShape)
                            .drawWithContent {
                                drawContent()
                                val p = pressProgressState.value
                                val strokePx = (if (colors.isDark) lerp(0.45f, 0.62f, p) else lerp(0.50f, 0.62f, p)).dp.toPx()
                                val half = strokePx * 0.5f
                                val r = (size.height * 0.5f - half).coerceAtLeast(0f)
                                val borderBrush = if (colors.isDark) {
                                    Brush.linearGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = lerp(0.12f, 0.24f, p)),
                                            Color.White.copy(alpha = lerp(0.03f, 0.08f, p)),
                                            Color.White.copy(alpha = 0.02f),
                                            Color.White.copy(alpha = lerp(0.06f, 0.16f, p)),
                                        )
                                    )
                                } else {
                                    Brush.linearGradient(
                                        0.00f to Color.White.copy(alpha = lerp(0.24f, 0.34f, p)),
                                        0.48f to Color.Black.copy(alpha = lerp(0.04f, 0.09f, p)),
                                        1.00f to Color.Black.copy(alpha = lerp(0.06f, 0.13f, p)),
                                        start = Offset.Zero,
                                        end = Offset.Infinite,
                                    )
                                }
                                drawRoundRect(
                                    brush = borderBrush,
                                    topLeft = Offset(half, half),
                                    size = Size((size.width - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f)),
                                    cornerRadius = CornerRadius(r, r),
                                    style = Stroke(width = strokePx),
                                )
                            },
                    )
                }
            }
        }
    }
}
