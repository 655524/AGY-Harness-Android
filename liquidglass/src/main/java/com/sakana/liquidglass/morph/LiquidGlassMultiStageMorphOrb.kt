package com.sakana.liquidglass.morph

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.sakana.liquidglass.motion.blockChildPointerEvents
import com.sakana.liquidglass.motion.morphHeightProgress
import com.sakana.liquidglass.motion.morphWidthProgress
import com.sakana.liquidglass.motion.rememberApplePressScale
import com.sakana.liquidglass.shape.cachedRoundedCornerShape
import com.sakana.liquidglass.theme.LiquidGlassTheme
import kotlin.math.min

/**
 * Geometry definition for a single expanded panel stage of [LiquidGlassMultiStageMorphOrb].
 */
@Immutable
data class MorphOrbStageSpec(
    val width: Dp,
    val height: Dp,
    val cornerRadius: Dp = 28.dp,
    val endPadding: Dp = 16.dp,
    val bottomPadding: Dp = 14.dp,
    /** Initial uniform scale when expanding into this stage from the orb or another stage. */
    val enterInitialScale: Float = 0.68f,
)

/**
 * Crisp 3-line Apple Books floating orb menu glyph (extracted from AndroidReader).
 */
@Composable
fun AppleMenuOrbGlyph(
    color: Color = LiquidGlassTheme.colors.labelPrimary,
    modifier: Modifier = Modifier.size(21.dp),
) {
    Canvas(modifier = modifier) {
        val stroke = 2.0.dp.toPx()
        val w = size.width
        val h = size.height
        val ys = listOf(h * 0.24f, h * 0.50f, h * 0.76f)
        val widths = listOf(w * 0.72f, w * 0.86f, w * 0.62f)
        ys.forEachIndexed { idx, y ->
            val startX = (w - widths[idx]) * 0.5f
            drawLine(
                color = color,
                start = Offset(startX, y),
                end = Offset(startX + widths[idx], y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Generalized Apple Books-style BottomEnd Floating Liquid Glass Multi-Stage Morph Orb
 * (extracted & generalized from AndroidReader's `ReaderMorphGlassControl`):
 *
 * Smoothly morphs IN-PLACE at 120Hz (zero per-frame recomposition, single continuous spring with
 * seamless mid-flight interruption capture) between:
 * - Stage `0`: Resting crystal circular orb (`orbSize` x `orbSize`) with spring press scale
 * - Stage `1..N`: Arbitrary expanded Liquid Glass menu / settings / customize panels defined by [expandedStages]
 *
 * Example:
 * - Stage 0 -> Resting 50dp orb
 * - Stage 1 -> 252dp x 244dp Quick Action Popover (`expandedStages[0]`)
 * - Stage 2 -> Full-width x 440dp Theme & Settings Card (`expandedStages[1]`)
 */
@Composable
fun LiquidGlassMultiStageMorphOrb(
    currentStage: Int,
    backdrop: Backdrop?,
    expandedStages: List<MorphOrbStageSpec>,
    onOrbClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 50.dp,
    orbEndPadding: Dp = 20.dp,
    orbBottomPadding: Dp = 14.dp,
    orbContent: @Composable BoxScope.() -> Unit = { AppleMenuOrbGlyph() },
    stageContent: @Composable BoxScope.(stageIndex: Int) -> Unit,
) {
    val colors = LiquidGlassTheme.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val maxStage = expandedStages.size
    val targetStage = currentStage.coerceIn(0, maxStage)

    val buttonInteraction = remember { MutableInteractionSource() }
    val menuNoOpInteraction = remember { MutableInteractionSource() }
    val buttonPressScale = rememberApplePressScale(buttonInteraction, pressedScale = 0.90f)
    val latestPressScale = rememberUpdatedState(buttonPressScale)

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomEnd,
    ) {
        val maxAvailW = (maxWidth - 24.dp).coerceAtLeast(orbSize)

        fun stageWidth(vs: Int): Float = if (vs <= 0) {
            orbSize.value
        } else {
            expandedStages[vs - 1].width.coerceAtMost(maxAvailW).value
        }

        fun stageHeight(vs: Int): Float = if (vs <= 0) {
            orbSize.value
        } else {
            expandedStages[vs - 1].height.value
        }

        fun stageRadius(vs: Int): Float = if (vs <= 0) {
            orbSize.value * 0.5f
        } else {
            expandedStages[vs - 1].cornerRadius.value
        }

        fun stageEndPad(vs: Int): Float = if (vs <= 0) {
            orbEndPadding.value
        } else {
            expandedStages[vs - 1].endPadding.value
        }

        fun stageBottomPad(vs: Int): Float = if (vs <= 0) {
            orbBottomPadding.value
        } else {
            expandedStages[vs - 1].bottomPadding.value
        }

        var fromStage by remember { mutableIntStateOf(targetStage) }
        var toStage by remember { mutableIntStateOf(targetStage) }
        var startW by remember { mutableFloatStateOf(stageWidth(targetStage)) }
        var startH by remember { mutableFloatStateOf(stageHeight(targetStage)) }
        var startR by remember { mutableFloatStateOf(stageRadius(targetStage)) }
        var startEnd by remember { mutableFloatStateOf(stageEndPad(targetStage)) }
        var startBottom by remember { mutableFloatStateOf(stageBottomPad(targetStage)) }
        val progressAnim = remember { Animatable(1f) }
        var isMorphAnimating by remember { mutableStateOf(false) }
        val latestTargetStage = rememberUpdatedState(targetStage)

        LaunchedEffect(targetStage) {
            if (targetStage != toStage) {
                val curT = progressAnim.value
                val curClamped = curT.coerceIn(0f, 1f)
                startW = lerp(startW, stageWidth(toStage), curT).coerceAtLeast(orbSize.value)
                startH = lerp(startH, stageHeight(toStage), curT).coerceAtLeast(orbSize.value)
                startR = lerp(startR, stageRadius(toStage), curClamped)
                startEnd = lerp(startEnd, stageEndPad(toStage), curClamped)
                startBottom = lerp(startBottom, stageBottomPad(toStage), curClamped)
                fromStage = toStage
                toStage = targetStage
                progressAnim.snapTo(0f)
                val isExpanding = targetStage > fromStage
                isMorphAnimating = true
                try {
                    if (isExpanding) {
                        withFrameNanos { }
                    }
                    progressAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = if (isExpanding) 0.68f else 0.84f,
                            stiffness = if (isExpanding) 215f else 260f,
                            visibilityThreshold = 0.001f,
                        ),
                    )
                } finally {
                    isMorphAnimating = false
                }
                if (latestTargetStage.value == toStage) {
                    fromStage = toStage
                }
            }
        }

        val isRestingOrb = fromStage == 0 && toStage == 0
        val endW = stageWidth(toStage)
        val endH = stageHeight(toStage)
        val endR = stageRadius(toStage)
        val endPadVal = stageEndPad(toStage)
        val endBotVal = stageBottomPad(toStage)
        val driftYPx = with(density) { 10.dp.toPx() }
        val driftXPx = with(density) { 4.dp.toPx() }

        LiquidGlassDynamicMorphCard(
            backdrop = backdrop,
            shapeProvider = {
                if (isRestingOrb) {
                    CircleShape
                } else {
                    val t = progressAnim.value
                    val clampedT = t.coerceIn(0f, 1f)
                    val useFluid = fromStage == 0 && toStage > 0
                    val tx = if (useFluid) morphWidthProgress(t, true) else t
                    val ty = if (useFluid) morphHeightProgress(t, true) else t
                    val curW = if (fromStage == toStage) endW else lerp(startW, endW, tx).coerceAtLeast(orbSize.value)
                    val curH = if (fromStage == toStage) endH else lerp(startH, endH, ty).coerceAtLeast(orbSize.value)
                    val capsuleR = min(curW, curH) * 0.5f
                    val r = if (fromStage == toStage) {
                        endR
                    } else if (fromStage == 0 || toStage == 0) {
                        val openProgress = if (toStage == 0) 1f - clampedT else tx.coerceIn(0f, 1f)
                        val radiusBlend = ((openProgress - 0.18f) / 0.72f).coerceIn(0f, 1f)
                        val menuTargetR = if (toStage == 0) startR else endR
                        lerp(capsuleR, menuTargetR, radiusBlend)
                    } else {
                        lerp(startR, endR, clampedT)
                    }
                    cachedRoundedCornerShape(r)
                }
            },
            surfaceAlphaProvider = {
                val clampedT = progressAnim.value.coerceIn(0f, 1f)
                val glassMenuFactor = when {
                    fromStage == 0 && toStage == 0 -> 0f
                    fromStage == 0 && toStage > 0 -> clampedT
                    fromStage > 0 && toStage == 0 -> (1f - clampedT) * (1f - clampedT)
                    else -> 1f
                }
                if (colors.isDark) lerp(0.20f, 0.78f, glassMenuFactor) else lerp(0.22f, 0.80f, glassMenuFactor)
            },
            morphSheenProgressProvider = if (fromStage != toStage) {
                { progressAnim.value.coerceIn(0f, 1f) }
            } else {
                null
            },
            blurRadius = if (isRestingOrb) 2.8.dp else 13.2.dp,
            refractionHeight = if (isRestingOrb) 15.dp else 21.dp,
            refractionAmount = if (isRestingOrb) 28.dp else 37.dp,
            isLightOrb = isRestingOrb && !colors.isDark,
            isActivelyMorphing = isMorphAnimating,
            layerBlock = {
                if (isRestingOrb) {
                    val s = latestPressScale.value
                    scaleX = s
                    scaleY = s
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .layout { measurable, _ ->
                    val t = progressAnim.value
                    val clampedT = t.coerceIn(0f, 1f)
                    val useFluid = fromStage == 0 && toStage > 0
                    val tx = if (useFluid) morphWidthProgress(t, true) else t
                    val ty = if (useFluid) morphHeightProgress(t, true) else t
                    val curW = if (fromStage == toStage) endW else lerp(startW, endW, tx).coerceAtLeast(orbSize.value)
                    val curH = if (fromStage == toStage) endH else lerp(startH, endH, ty).coerceAtLeast(orbSize.value)
                    val curEnd = if (fromStage == toStage) endPadVal else lerp(startEnd, endPadVal, clampedT).coerceAtLeast(0f)
                    val curBot = if (fromStage == toStage) endBotVal else lerp(startBottom, endBotVal, clampedT).coerceAtLeast(0f)
                    val wPx = curW.dp.roundToPx().coerceAtLeast(1)
                    val hPx = curH.dp.roundToPx().coerceAtLeast(1)
                    val endPadPx = curEnd.dp.roundToPx()
                    val botPadPx = curBot.dp.roundToPx()
                    val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                    layout(wPx + endPadPx, hPx + botPadPx) {
                        placeable.place(0, 0)
                    }
                }
                .clickable(
                    interactionSource = if (targetStage == 0) buttonInteraction else menuNoOpInteraction,
                    indication = null,
                ) {
                    if (targetStage == 0) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOrbClick()
                    }
                },
        ) {
            // Stage 0: Resting Orb Glyph anchored at BottomEnd
            if (fromStage == 0 || toStage == 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(orbSize)
                        .graphicsLayer {
                            val rawT = progressAnim.value
                            val clampedT = rawT.coerceIn(0f, 1f)
                            alpha = when {
                                fromStage == 0 && toStage == 0 -> 1f
                                toStage == 0 -> ((clampedT - 0.56f) / 0.34f).coerceIn(0f, 1f)
                                else -> (1f - clampedT / 0.18f).coerceIn(0f, 1f)
                            }
                            val s = when {
                                fromStage == 0 && toStage == 0 -> 1f
                                toStage == 0 -> lerp(0.82f, 1f, rawT.coerceAtLeast(0f))
                                else -> lerp(1f, 0.86f, clampedT)
                            }
                            scaleX = s
                            scaleY = s
                        },
                    contentAlignment = Alignment.Center,
                    content = orbContent,
                )
            }

            // Expanded Stages 1..N (BottomEnd-pinned pre-layout, 0 per-frame recompositions)
            expandedStages.forEachIndexed { idx, spec ->
                val stageIdx = idx + 1
                if (fromStage == stageIdx || toStage == stageIdx) {
                    val stageW = spec.width.coerceAtMost(maxAvailW)
                    val stageH = spec.height
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .wrapContentSize(align = Alignment.BottomEnd, unbounded = true)
                            .size(width = stageW, height = stageH)
                            .blockChildPointerEvents(toStage != stageIdx)
                            .graphicsLayer {
                                val rawT = progressAnim.value
                                val clampedT = rawT.coerceIn(0f, 1f)
                                val useFluid = fromStage == 0 && toStage == stageIdx
                                val tx = if (useFluid) morphWidthProgress(rawT, true) else rawT
                                val ty = if (useFluid) morphHeightProgress(rawT, true) else rawT
                                val revealT = min(tx, ty).coerceIn(0f, 1f)
                                val collapseProgress = (clampedT / 0.34f).coerceIn(0f, 1f)
                                alpha = when {
                                    fromStage == stageIdx && toStage == stageIdx -> 1f
                                    toStage == stageIdx -> {
                                        val p = ((revealT - 0.10f) / 0.52f).coerceIn(0f, 1f)
                                        p * (2f - p)
                                    }
                                    else -> {
                                        val rem = 1f - collapseProgress
                                        rem * rem
                                    }
                                }
                                transformOrigin = TransformOrigin(1f, 1f)
                                scaleX = when {
                                    fromStage == stageIdx && toStage == stageIdx -> 1f
                                    toStage == stageIdx -> lerp(spec.enterInitialScale, 1f, tx)
                                    else -> lerp(1f, 0.90f, clampedT)
                                }
                                scaleY = when {
                                    fromStage == stageIdx && toStage == stageIdx -> 1f
                                    toStage == stageIdx -> lerp(spec.enterInitialScale, 1f, ty)
                                    else -> lerp(1f, 0.90f, clampedT)
                                }
                                val driftFactor = when {
                                    fromStage == stageIdx && toStage == stageIdx -> 0f
                                    toStage == stageIdx -> 1f - rawT
                                    else -> rawT
                                }
                                translationX = driftFactor * driftXPx
                                translationY = driftFactor * driftYPx
                            },
                    ) {
                        stageContent(stageIdx)
                    }
                }
            }
        }
    }
}
