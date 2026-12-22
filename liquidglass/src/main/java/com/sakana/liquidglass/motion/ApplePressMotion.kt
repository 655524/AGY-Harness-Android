package com.sakana.liquidglass.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * Restrained Apple-style spring press feedback returning the current animated scale [State].
 * Prefer reading `.value` inside `Modifier.graphicsLayer { ... }` to avoid recompositions.
 */
@Composable
fun rememberApplePressScaleState(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.965f,
): State<Float> {
    val isPressed by interactionSource.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.66f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "apple_press_scale",
    )
}

@Composable
fun rememberApplePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.965f,
): Float = rememberApplePressScaleState(interactionSource, pressedScale).value

/**
 * Optional CompositionLocal tracking the active list-item ID whose anchored morph popover
 * is currently expanded, allowing that item's trigger button (`•••`) to stay hidden cleanly.
 */
val LocalActiveMorphAnchorId = compositionLocalOf<String?> { null }

/**
 * Exact root-window bounds (in pixels) of a trigger button or row card so a Liquid Glass popover
 * can morph directly out of that exact trigger and collapse right back into it.
 */
data class AnchorBoundsPx(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

/**
 * Safely captures the live root-window bounds of any trigger button or row using
 * `positionInRoot()` + unclipped `size`, so scrollable or animated parent menus always report
 * exact pixel coordinates.
 */
fun LayoutCoordinates?.toAnchorBoundsPx(): AnchorBoundsPx? {
    val coords = this?.takeIf { it.isAttached } ?: return null
    val w = coords.size.width.toFloat()
    val h = coords.size.height.toFloat()
    if (w <= 0.5f || h <= 0.5f) return null
    val pos = coords.positionInRoot()
    return AnchorBoundsPx(
        left = pos.x,
        top = pos.y,
        width = w,
        height = h,
    )
}

enum class MorphIconMotion {
    OrbPulse,
    GearSpin,
    GlobeYaw,
    DotsSqueeze,
    PillPress,
}

enum class MorphTriggerStyle {
    CircleGlass,
    BareIcon,
    PillCapsule,
    RowCard,
}

/**
 * Bespoke liquid-physics `•••` icon that physically participates in the popover morph:
 * - Expand: outer dots rush inward and coalesce into a central bead, then dissolve.
 * - Collapse: waits until the collapsing droplet lands, then pops in and splits elastically back into 3 dots.
 */
@Composable
fun AnimatedLiquidDotsIcon(
    expanded: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    val coalesce = remember { Animatable(if (expanded) 1f else 0f) }
    val dotsAlpha = remember { Animatable(if (expanded) 0f else 1f) }
    var lastExpanded by remember { mutableStateOf(expanded) }
    LaunchedEffect(expanded) {
        if (expanded == lastExpanded) return@LaunchedEffect
        lastExpanded = expanded
        coroutineScope {
            if (expanded) {
                launch {
                    coalesce.animateTo(
                        targetValue = 0.62f,
                        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
                    )
                }
                launch {
                    delay(18L)
                    dotsAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                    )
                }
            } else {
                delay(140L)
                launch {
                    coalesce.snapTo(0.62f)
                    coalesce.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.54f,
                            stiffness = 360f,
                            visibilityThreshold = 0.002f,
                        ),
                    )
                }
                launch {
                    dotsAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 115, easing = LinearOutSlowInEasing),
                    )
                }
            }
        }
    }
    Canvas(modifier = modifier.size(size)) {
        val a = dotsAlpha.value.coerceIn(0f, 1f)
        if (a <= 0.004f) return@Canvas
        val c = coalesce.value
        val cPos = c.coerceIn(0f, 1f)
        val dim = min(this.size.width, this.size.height)
        val dotR = dim * 0.092f
        val baseSpacing = dim * 0.255f
        val spacing = baseSpacing * (1f - c)
        val centerR = dotR * (1f - 0.12f * cPos)
        val sideR = dotR * (1f - 0.24f * cPos)
        val pullX = -2.dp.toPx() * cPos
        val pullY = 2.5.dp.toPx() * cPos
        val cx = this.size.width * 0.5f + pullX
        val cy = this.size.height * 0.5f + pullY
        val drawColor = tint.copy(alpha = tint.alpha * a)
        drawCircle(color = drawColor, radius = sideR, center = Offset(cx - spacing, cy))
        drawCircle(color = drawColor, radius = sideR, center = Offset(cx + spacing, cy))
        drawCircle(color = drawColor, radius = centerR, center = Offset(cx, cy))
    }
}

/**
 * Hides a trigger button while its anchored Liquid Morph popover is expanding, open, or collapsing
 * back into a droplet, then springs it back in cleanly right as the droplet lands on the trigger.
 */
@Composable
fun Modifier.morphTriggerVisibility(
    expanded: Boolean,
    iconMotion: MorphIconMotion = MorphIconMotion.OrbPulse,
): Modifier {
    val catchDelayMs = when (iconMotion) {
        MorphIconMotion.PillPress -> 325
        else -> 340
    }
    val triggerAlphaState = animateFloatAsState(
        targetValue = if (expanded) 0f else 1f,
        animationSpec = if (expanded) {
            tween(durationMillis = 42, easing = FastOutLinearInEasing)
        } else {
            tween(durationMillis = 105, delayMillis = catchDelayMs, easing = LinearOutSlowInEasing)
        },
        label = "morph_trigger_alpha",
    )
    val exitScaleX = when (iconMotion) {
        MorphIconMotion.DotsSqueeze -> 1.18f
        MorphIconMotion.PillPress -> 0.94f
        MorphIconMotion.GlobeYaw -> 0.84f
        else -> 0.78f
    }
    val exitScaleY = when (iconMotion) {
        MorphIconMotion.DotsSqueeze -> 0.68f
        MorphIconMotion.PillPress -> 0.86f
        MorphIconMotion.GlobeYaw -> 0.84f
        else -> 0.78f
    }
    val exitRotZ = when (iconMotion) {
        MorphIconMotion.GearSpin -> 34f
        MorphIconMotion.OrbPulse -> 12f
        else -> 0f
    }
    val catchStartRotZ = when (iconMotion) {
        MorphIconMotion.GearSpin -> -26f
        MorphIconMotion.OrbPulse -> -10f
        else -> 0f
    }
    val exitRotY = if (iconMotion == MorphIconMotion.GlobeYaw) 38f else 0f
    val catchStartRotY = if (iconMotion == MorphIconMotion.GlobeYaw) -30f else 0f

    val triggerScaleX = remember { Animatable(if (expanded) exitScaleX else 1f) }
    val triggerScaleY = remember { Animatable(if (expanded) exitScaleY else 1f) }
    val triggerRotZ = remember { Animatable(if (expanded) exitRotZ else 0f) }
    val triggerRotY = remember { Animatable(if (expanded) exitRotY else 0f) }
    var lastExpanded by remember { mutableStateOf(expanded) }

    LaunchedEffect(expanded) {
        if (expanded == lastExpanded) return@LaunchedEffect
        lastExpanded = expanded
        coroutineScope {
            if (expanded) {
                launch { triggerRotZ.animateTo(exitRotZ, tween(durationMillis = 45, easing = FastOutLinearInEasing)) }
                launch { triggerRotY.animateTo(exitRotY, tween(durationMillis = 45, easing = FastOutLinearInEasing)) }
                launch { triggerScaleX.animateTo(exitScaleX, tween(durationMillis = 45, easing = FastOutLinearInEasing)) }
                launch { triggerScaleY.animateTo(exitScaleY, tween(durationMillis = 45, easing = FastOutLinearInEasing)) }
            } else {
                delay(catchDelayMs.toLong())
                launch {
                    triggerRotZ.snapTo(catchStartRotZ)
                    triggerRotZ.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.64f, stiffness = 260f, visibilityThreshold = 0.05f),
                    )
                }
                launch {
                    triggerRotY.snapTo(catchStartRotY)
                    triggerRotY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.64f, stiffness = 260f, visibilityThreshold = 0.05f),
                    )
                }
                launch {
                    triggerScaleX.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.64f, stiffness = 280f, visibilityThreshold = 0.001f),
                    )
                }
                launch {
                    triggerScaleY.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.64f, stiffness = 280f, visibilityThreshold = 0.001f),
                    )
                }
            }
        }
    }
    return this.graphicsLayer {
        alpha = triggerAlphaState.value
        scaleX = triggerScaleX.value
        scaleY = triggerScaleY.value
        rotationZ = triggerRotZ.value
        rotationY = triggerRotY.value
        if (iconMotion == MorphIconMotion.GlobeYaw) {
            cameraDistance = 12f * this.density
        }
    }
}

/**
 * Consumes pointer events during [PointerEventPass.Initial] when a morphing panel is collapsing
 * or inactive so stray taps on a fading overlay can never accidentally click inner controls.
 */
fun Modifier.blockChildPointerEvents(blocked: Boolean): Modifier =
    if (!blocked) {
        this
    } else {
        this.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }

/**
 * Harmonious iOS 26 Liquid Glass popover axis shaping derived from a single spring `t`:
 * gentle organic vertical lead without extreme aspect distortion or dangling droplet neck.
 */
fun morphHeightProgress(t: Float, isExpanding: Boolean): Float {
    if (!isExpanding || t >= 1f) return t
    val c = t.coerceIn(0f, 1f)
    return lerp(c, 1f - (1f - c) * (1f - c), 0.16f)
}

fun morphWidthProgress(t: Float, isExpanding: Boolean): Float {
    if (!isExpanding || t >= 1f) return t
    val c = t.coerceIn(0f, 1f)
    return lerp(c * c, c, 0.72f)
}
