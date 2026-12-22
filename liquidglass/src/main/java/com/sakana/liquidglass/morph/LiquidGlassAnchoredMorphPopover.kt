package com.sakana.liquidglass.morph

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.sakana.liquidglass.motion.AnchorBoundsPx
import com.sakana.liquidglass.motion.MorphTriggerStyle
import com.sakana.liquidglass.motion.blockChildPointerEvents
import com.sakana.liquidglass.motion.morphHeightProgress
import com.sakana.liquidglass.motion.morphWidthProgress
import com.sakana.liquidglass.shape.cachedRoundedCornerShape
import com.sakana.liquidglass.theme.LiquidGlassTheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * iOS 26 Liquid Glass Anchored Popover:
 * - Clean single-bubble 120Hz expansion directly from the tapped button, pill, or row card [anchorBounds].
 * - Zero-recomposition layout/draw-phase spring animation with automatic IME & safe-area clamping.
 * - Smooth in-place size & position spring when [expandedWidth] / [expandedHeight] change while open
 *   (e.g., expanding an accordion submenu inside the same glass popover).
 */
@Composable
fun LiquidGlassAnchoredMorphPopover(
    visible: Boolean,
    anchorBounds: AnchorBoundsPx?,
    backdrop: Backdrop?,
    expandedWidth: Dp,
    expandedHeight: Dp,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    expandedCornerRadius: Dp = 28.dp,
    preferHorizontalCenter: Boolean = false,
    preferVerticalCenter: Boolean = false,
    dismissOnOutsideTap: Boolean = true,
    scrimAlphaBoost: Boolean = false,
    triggerStyle: MorphTriggerStyle = MorphTriggerStyle.CircleGlass,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LiquidGlassTheme.colors
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var latchedAnchor by remember { mutableStateOf(anchorBounds) }
    var lastOpenedAnchor by remember { mutableStateOf<AnchorBoundsPx?>(null) }
    if (visible && anchorBounds != null) {
        latchedAnchor = anchorBounds
    }

    val latestVisible = rememberUpdatedState(visible)
    var keepMounted by remember { mutableStateOf(visible) }
    var isMorphAnimating by remember { mutableStateOf(false) }
    if (visible && !keepMounted) {
        keepMounted = true
    }
    val progressAnim = remember { Animatable(if (visible) 1f else 0f) }

    LaunchedEffect(visible) {
        if (visible) {
            val cur = progressAnim.value
            val isFreshOpen = cur <= 0.05f || (anchorBounds != null && anchorBounds != lastOpenedAnchor && cur < 0.85f)
            if (isFreshOpen) {
                progressAnim.snapTo(0f)
            }
            lastOpenedAnchor = anchorBounds
            isMorphAnimating = true
            try {
                if (isFreshOpen) {
                    // Let the first mounted frame finish cold composition/layout before advancing spring clock
                    withFrameNanos { }
                }
                val expandSpec = if (triggerStyle == MorphTriggerStyle.RowCard) {
                    spring(dampingRatio = 0.74f, stiffness = 245f, visibilityThreshold = 0.001f)
                } else {
                    spring(dampingRatio = 0.78f, stiffness = 340f, visibilityThreshold = 0.001f)
                }
                progressAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = expandSpec,
                )
            } finally {
                isMorphAnimating = false
            }
        } else {
            keyboardController?.hide()
            if (keepMounted) {
                isMorphAnimating = true
                try {
                    val collapseSpec = if (triggerStyle == MorphTriggerStyle.RowCard) {
                        spring(dampingRatio = 0.86f, stiffness = 290f, visibilityThreshold = 0.001f)
                    } else {
                        spring(dampingRatio = 0.84f, stiffness = 220f, visibilityThreshold = 0.001f)
                    }
                    progressAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = collapseSpec,
                    )
                } finally {
                    isMorphAnimating = false
                }
                keepMounted = false
            }
        }
    }

    if (!keepMounted) return

    val statusBarTopPx = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
    val navBarBottomPx = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }
    val imeBottomPx = with(density) { WindowInsets.ime.asPaddingValues().calculateBottomPadding().toPx() }
    val scrimMaxAlpha = when {
        scrimAlphaBoost && colors.isDark -> 0.14f
        scrimAlphaBoost -> 0.05f
        else -> 0f
    }
    var hostOriginX by remember { mutableFloatStateOf(0f) }
    var hostOriginY by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                hostOriginX = p.x
                hostOriginY = p.y
            },
    ) {
        val rootWPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val rootHPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val edgePadPx = with(density) { 12.dp.toPx() }
        val topSafePx = statusBarTopPx + with(density) { 8.dp.toPx() }
        val bottomSafePx = max(navBarBottomPx, imeBottomPx) + with(density) { 14.dp.toPx() }

        val rawTargetWPx = min(with(density) { expandedWidth.toPx() }, rootWPx - edgePadPx * 2f).coerceAtLeast(120f)
        val rawTargetHPx = min(with(density) { expandedHeight.toPx() }, (rootHPx - topSafePx - bottomSafePx).coerceAtLeast(140f))

        val animatedTargetWPxState = animateFloatAsState(
            targetValue = rawTargetWPx,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 220f, visibilityThreshold = 0.5f),
            label = "popover_dynamic_w",
        )
        val animatedTargetHPxState = animateFloatAsState(
            targetValue = rawTargetHPx,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 220f, visibilityThreshold = 0.5f),
            label = "popover_dynamic_h",
        )
        val targetWPx = rawTargetWPx
        val targetHPx = rawTargetHPx

        val fallbackSizePx = with(density) { 36.dp.toPx() }
        val anchor = latchedAnchor?.let { raw ->
            AnchorBoundsPx(
                left = raw.left - hostOriginX,
                top = raw.top - hostOriginY,
                width = raw.width,
                height = raw.height,
            )
        } ?: AnchorBoundsPx(
            left = rootWPx - with(density) { 56.dp.toPx() },
            top = topSafePx + with(density) { 16.dp.toPx() },
            width = fallbackSizePx,
            height = fallbackSizePx,
        )
        val rawCx = anchor.left + anchor.width * 0.5f
        val rawCy = anchor.top + anchor.height * 0.5f
        val aW = anchor.width.coerceIn(with(density) { 28.dp.toPx() }, targetWPx)
        val aH = anchor.height.coerceIn(with(density) { 28.dp.toPx() }, targetHPx)
        val anchorCx = rawCx.coerceIn(edgePadPx + aW * 0.5f, (rootWPx - edgePadPx - aW * 0.5f).coerceAtLeast(edgePadPx))
        val anchorCy = rawCy.coerceIn(topSafePx + aH * 0.5f, (rootHPx - bottomSafePx - aH * 0.5f).coerceAtLeast(topSafePx))
        val aL = anchorCx - aW * 0.5f
        val aT = anchorCy - aH * 0.5f

        val targetLeft = when {
            preferHorizontalCenter -> {
                ((rootWPx - targetWPx) * 0.5f).coerceIn(edgePadPx, (rootWPx - targetWPx - edgePadPx).coerceAtLeast(edgePadPx))
            }
            triggerStyle == MorphTriggerStyle.RowCard -> {
                (anchorCx - targetWPx * 0.5f).coerceIn(edgePadPx, (rootWPx - targetWPx - edgePadPx).coerceAtLeast(edgePadPx))
            }
            else -> {
                val rawTargetLeft = aL + aW + with(density) { 10.dp.toPx() } - targetWPx
                rawTargetLeft.coerceIn(edgePadPx, (rootWPx - targetWPx - edgePadPx).coerceAtLeast(edgePadPx))
            }
        }

        val usableHPx = (rootHPx - topSafePx - bottomSafePx).coerceAtLeast(targetHPx)
        val maxTargetTop = (rootHPx - bottomSafePx - targetHPx).coerceAtLeast(topSafePx)
        val centeredTop = (topSafePx + (usableHPx - targetHPx) * 0.5f).coerceIn(topSafePx, maxTargetTop)
        val nearTopEdgePx = with(density) { 88.dp.toPx() }
        val targetTop = when {
            preferVerticalCenter -> centeredTop
            preferHorizontalCenter && (aT - topSafePx) > nearTopEdgePx -> {
                val minCoveringTop = (anchorCy - targetHPx * 0.86f).coerceIn(topSafePx, maxTargetTop)
                val maxCoveringTop = (anchorCy - targetHPx * 0.14f).coerceIn(topSafePx, maxTargetTop)
                if (minCoveringTop <= maxCoveringTop) {
                    centeredTop.coerceIn(minCoveringTop, maxCoveringTop)
                } else {
                    centeredTop
                }
            }
            else -> {
                val spaceBelow = (rootHPx - bottomSafePx) - aT
                val spaceAbove = (aT + aH) - topSafePx
                val openDownward = spaceBelow >= targetHPx || spaceBelow >= spaceAbove
                val verticalNudgePx = with(density) { 10.dp.toPx() }
                if (openDownward) {
                    (aT - verticalNudgePx).coerceIn(topSafePx, maxTargetTop)
                } else {
                    (aT + aH + verticalNudgePx - targetHPx).coerceIn(topSafePx, maxTargetTop)
                }
            }
        }

        val pivotX = if (triggerStyle == MorphTriggerStyle.RowCard) {
            0.5f
        } else {
            ((anchorCx - targetLeft) / targetWPx).coerceIn(0f, 1f)
        }
        val pivotY = ((anchorCy - targetTop) / targetHPx).coerceIn(0f, 1f)
        val contentAlign = when {
            triggerStyle == MorphTriggerStyle.RowCard || pivotX in 0.35f..0.65f -> {
                if (pivotY < 0.5f) Alignment.TopCenter else Alignment.BottomCenter
            }
            pivotX < 0.5f && pivotY < 0.5f -> Alignment.TopStart
            pivotX >= 0.5f && pivotY < 0.5f -> Alignment.TopEnd
            pivotX < 0.5f && pivotY >= 0.5f -> Alignment.BottomStart
            else -> Alignment.BottomEnd
        }

        val targetWDp = with(density) { targetWPx.toDp() }
        val targetHDp = with(density) { targetHPx.toDp() }
        val contentOrigin = TransformOrigin(pivotX, pivotY)

        // Tap-outside dismiss layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    if (scrimMaxAlpha > 0f) {
                        val a = scrimMaxAlpha * progressAnim.value.coerceIn(0f, 1f)
                        if (a > 0.002f) {
                            drawRect(Color.Black.copy(alpha = a))
                        }
                    }
                }
                .then(
                    if (visible) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { if (dismissOnOutsideTap) onDismiss() },
                        )
                    } else {
                        Modifier
                    }
                ),
        )

        val cardNoOpInteraction = remember { MutableInteractionSource() }
        val invDensity = 1f / density.density
        val effectiveStyle = when {
            triggerStyle == MorphTriggerStyle.CircleGlass && aW > aH * 1.45f -> MorphTriggerStyle.PillCapsule
            else -> triggerStyle
        }
        val startW = when (effectiveStyle) {
            MorphTriggerStyle.BareIcon -> with(density) { 48.dp.toPx() }.coerceAtMost(targetWPx)
            else -> aW
        }
        val startH = when (effectiveStyle) {
            MorphTriggerStyle.BareIcon -> with(density) { 34.dp.toPx() }.coerceAtMost(targetHPx)
            else -> aH
        }
        val startL = (anchorCx - startW * 0.5f).coerceIn(edgePadPx, (rootWPx - edgePadPx - startW).coerceAtLeast(edgePadPx))
        val startT = (anchorCy - startH * 0.5f).coerceIn(topSafePx, (rootHPx - bottomSafePx - startH).coerceAtLeast(topSafePx))
        val startContentScale = if (effectiveStyle == MorphTriggerStyle.BareIcon) 0.76f else 0.80f
        val rowCardDriftYPx = with(density) { (-12.dp).toPx() }
        val openNudgePx = with(density) { 10.dp.toPx() }

        fun resolveTargetLeft(curTargetW: Float): Float = when {
            preferHorizontalCenter -> {
                ((rootWPx - curTargetW) * 0.5f).coerceIn(edgePadPx, (rootWPx - curTargetW - edgePadPx).coerceAtLeast(edgePadPx))
            }
            triggerStyle == MorphTriggerStyle.RowCard -> {
                (anchorCx - curTargetW * 0.5f).coerceIn(edgePadPx, (rootWPx - curTargetW - edgePadPx).coerceAtLeast(edgePadPx))
            }
            else -> {
                val rawLeft = aL + aW + openNudgePx - curTargetW
                rawLeft.coerceIn(edgePadPx, (rootWPx - curTargetW - edgePadPx).coerceAtLeast(edgePadPx))
            }
        }

        fun resolveTargetTop(curTargetH: Float): Float {
            val curUsableH = (rootHPx - topSafePx - bottomSafePx).coerceAtLeast(curTargetH)
            val curMaxTop = (rootHPx - bottomSafePx - curTargetH).coerceAtLeast(topSafePx)
            val curCenteredTop = (topSafePx + (curUsableH - curTargetH) * 0.5f).coerceIn(topSafePx, curMaxTop)
            return when {
                preferVerticalCenter -> curCenteredTop
                preferHorizontalCenter && (aT - topSafePx) > nearTopEdgePx -> {
                    val minCoveringTop = (anchorCy - curTargetH * 0.86f).coerceIn(topSafePx, curMaxTop)
                    val maxCoveringTop = (anchorCy - curTargetH * 0.14f).coerceIn(topSafePx, curMaxTop)
                    if (minCoveringTop <= maxCoveringTop) {
                        curCenteredTop.coerceIn(minCoveringTop, maxCoveringTop)
                    } else {
                        curCenteredTop
                    }
                }
                else -> {
                    val spaceBelow = (rootHPx - bottomSafePx) - aT
                    val spaceAbove = (aT + aH) - topSafePx
                    val openDownward = spaceBelow >= curTargetH || spaceBelow >= spaceAbove
                    if (openDownward) {
                        (aT - openNudgePx).coerceIn(topSafePx, curMaxTop)
                    } else {
                        (aT + aH + openNudgePx - curTargetH).coerceIn(topSafePx, curMaxTop)
                    }
                }
            }
        }

        LiquidGlassDynamicMorphCard(
            backdrop = backdrop,
            shapeProvider = {
                val t = progressAnim.value
                val isExp = latestVisible.value
                val tx = morphWidthProgress(t, isExp)
                val ty = morphHeightProgress(t, isExp)
                val curTargetW = animatedTargetWPxState.value
                val curTargetH = animatedTargetHPxState.value
                val curWDp = lerp(startW, curTargetW, tx).coerceAtLeast(startW) * invDensity
                val curHDp = lerp(startH, curTargetH, ty).coerceAtLeast(startH) * invDensity
                val capsuleR = when (effectiveStyle) {
                    MorphTriggerStyle.RowCard -> min(min(curWDp, curHDp) * 0.5f, 14f)
                    else -> min(curWDp, curHDp) * 0.5f
                }
                val radiusBlend = ((t.coerceIn(0f, 1f) - 0.08f) / 0.58f).coerceIn(0f, 1f)
                cachedRoundedCornerShape(lerp(capsuleR, expandedCornerRadius.value, radiusBlend))
            },
            surfaceAlphaProvider = {
                val clampedT = progressAnim.value.coerceIn(0f, 1f)
                val factor = when {
                    effectiveStyle == MorphTriggerStyle.BareIcon -> clampedT * clampedT
                    latestVisible.value -> {
                        val p = (clampedT / 0.72f).coerceIn(0f, 1f)
                        p * (2f - p)
                    }
                    else -> clampedT * clampedT
                }
                val minAlpha = when (effectiveStyle) {
                    MorphTriggerStyle.BareIcon -> 0.04f
                    MorphTriggerStyle.RowCard -> 0.14f
                    else -> if (colors.isDark) 0.20f else 0.22f
                }
                if (colors.isDark) lerp(minAlpha, 0.78f, factor) else lerp(minAlpha, 0.80f, factor)
            },
            morphSheenProgressProvider = if (effectiveStyle == MorphTriggerStyle.RowCard) {
                null
            } else {
                { progressAnim.value.coerceIn(0f, 1f) }
            },
            blurRadius = 13.dp,
            refractionHeight = 16.dp,
            refractionAmount = 26.dp,
            isActivelyMorphing = isMorphAnimating,
            layerBlock = {
                val clampedT = progressAnim.value.coerceIn(0f, 1f)
                alpha = when (effectiveStyle) {
                    MorphTriggerStyle.BareIcon -> {
                        if (latestVisible.value) {
                            val p = ((clampedT - 0.04f) / 0.22f).coerceIn(0f, 1f)
                            p * p * (3f - 2f * p)
                        } else {
                            val p = ((clampedT - 0.08f) / 0.34f).coerceIn(0f, 1f)
                            p * p
                        }
                    }
                    MorphTriggerStyle.RowCard -> {
                        if (latestVisible.value) {
                            (clampedT / 0.14f).coerceIn(0f, 1f)
                        } else {
                            val p = (clampedT / 0.24f).coerceIn(0f, 1f)
                            p * p
                        }
                    }
                    else -> (clampedT / 0.06f).coerceIn(0f, 1f)
                }
            },
            modifier = Modifier
                .layout { measurable, _ ->
                    val t = progressAnim.value
                    val isExp = latestVisible.value
                    val tx = morphWidthProgress(t, isExp)
                    val ty = morphHeightProgress(t, isExp)
                    val curTargetW = animatedTargetWPxState.value
                    val curTargetH = animatedTargetHPxState.value
                    val curTargetLeft = resolveTargetLeft(curTargetW)
                    val curTargetTop = resolveTargetTop(curTargetH)
                    val wB = lerp(startW, curTargetW, tx).coerceAtLeast(startW)
                    val hB = lerp(startH, curTargetH, ty).coerceAtLeast(startH)
                    val bLeft = if (pivotX >= 0.5f) {
                        lerp(startL + startW, curTargetLeft + curTargetW, tx) - wB
                    } else {
                        lerp(startL, curTargetLeft, tx)
                    }
                    val bTop = if (pivotY >= 0.5f) {
                        lerp(startT + startH, curTargetTop + curTargetH, ty) - hB
                    } else {
                        lerp(startT, curTargetTop, ty)
                    }
                    val uWPx = wB.roundToInt().coerceAtLeast(1)
                    val uHPx = hB.roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(uWPx, uHPx))
                    layout(uWPx, uHPx) {
                        placeable.place(bLeft.roundToInt(), bTop.roundToInt())
                    }
                }
                .clickable(
                    enabled = visible,
                    interactionSource = cardNoOpInteraction,
                    indication = null,
                    onClick = {},
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .wrapContentSize(align = contentAlign, unbounded = true)
                    .size(width = targetWDp, height = targetHDp)
                    .blockChildPointerEvents(!visible)
                    .graphicsLayer {
                        val rawT = progressAnim.value
                        val clampedT = rawT.coerceIn(0f, 1f)
                        val isExp = latestVisible.value
                        val collapseProgress = ((1f - clampedT) / 0.38f).coerceIn(0f, 1f)
                        alpha = if (isExp) {
                            val p = ((clampedT - 0.06f) / 0.36f).coerceIn(0f, 1f)
                            p * (2f - p)
                        } else {
                            val rem = 1f - collapseProgress
                            rem * rem
                        }
                        transformOrigin = contentOrigin
                        val overshoot = if (isExp && rawT > 1f) (rawT - 1f) * 0.22f else 0f
                        if (effectiveStyle == MorphTriggerStyle.RowCard) {
                            scaleX = (if (isExp) lerp(0.92f, 1f, clampedT) else lerp(0.94f, 1f, clampedT)) + overshoot * 0.5f
                            scaleY = (if (isExp) lerp(0.84f, 1f, clampedT) else lerp(0.88f, 1f, clampedT)) + overshoot
                            translationY = rowCardDriftYPx * (1f - clampedT)
                        } else {
                            val uniformScale = if (isExp) {
                                lerp(startContentScale, 1f, clampedT) + overshoot
                            } else {
                                lerp(startContentScale + 0.04f, 1f, clampedT)
                            }
                            scaleX = uniformScale
                            scaleY = uniformScale
                        }
                    },
                content = content,
            )
        }
    }
}
