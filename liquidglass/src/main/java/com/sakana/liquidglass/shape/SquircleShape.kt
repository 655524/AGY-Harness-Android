package com.sakana.liquidglass.shape

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

// Pre-cached RoundedCornerShape buckets (0.5dp resolution, 0..64dp -> 129 entries)
// Eliminates per-frame RoundedCornerShape allocations while staying 100% CornerBasedShape-compatible
// for Kyant0 backdrop lens() refraction during 120Hz morph animations.
private val CachedRoundedCornerShapes = Array(129) { idx ->
    RoundedCornerShape((idx * 0.5f).dp)
}

/**
 * Returns a pre-allocated [RoundedCornerShape] quantized to `0.5.dp` increments (`0..64.dp`),
 * avoiding per-frame GC allocations inside high-FPS `shapeProvider` draw lambdas.
 */
fun cachedRoundedCornerShape(radiusDp: Float): RoundedCornerShape {
    val idx = (radiusDp * 2f).roundToInt().coerceIn(0, CachedRoundedCornerShapes.lastIndex)
    return CachedRoundedCornerShapes[idx]
}

/**
 * Analytically exact Apple iOS G2-continuous smooth rounded rectangle (Squircle):
 * - C0 position, C1 tangent, and strict G2 curvature continuity (`kappa = 0` at straight edges,
 *   `kappa = 1/r` at central circular arc joins) matching iOS `CALayerCornerCurve.continuous`.
 * - Works cleanly with `.clip()`, `.border()`, and `.shadow()` on Android hardware layers.
 *
 * Note: Because [SquircleShape] is a custom [Outline.Generic] [Shape] rather than a
 * [androidx.compose.foundation.shape.CornerBasedShape], `LiquidGlassSurface` automatically guards
 * Kyant0 `lens()` refraction when this shape is supplied.
 */
class SquircleShape(
    private val cornerRadius: Dp,
    private val cornerSmoothing: Float = 0.65f,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) {
            return Outline.Rectangle(Rect(0f, 0f, w.coerceAtLeast(0f), h.coerceAtLeast(0f)))
        }
        val halfMin = min(w, h) * 0.5f
        val r = with(density) { cornerRadius.toPx() }.coerceIn(0f, halfMin)
        if (r <= 0.01f) {
            return Outline.Rectangle(Rect(0f, 0f, w, h))
        }
        val smoothing = cornerSmoothing.coerceIn(0f, 1f)
        val p = min(r * (1f + smoothing), halfMin)
        val effectiveSmoothing = ((p / r) - 1f).coerceIn(0f, 1f)
        if (effectiveSmoothing < 0.005f) {
            return Outline.Rounded(RoundRect(0f, 0f, w, h, r, r))
        }

        val alphaRad = (PI * 0.25 * effectiveSmoothing).toFloat()
        val halfAlpha = alphaRad * 0.5f
        val alphaDeg = 45f * effectiveSmoothing
        val betaDeg = 90f * (1f - effectiveSmoothing)

        val sinA = sin(alphaRad)
        val cosA = cos(alphaRad)
        val sinHalf = sin(halfAlpha)
        val cosHalf = cos(halfAlpha)
        val tanHalf = tan(halfAlpha)

        val dEdge = r * (1f - cosA)
        val dArc = r * (1f - sinA)
        val tInt = r * (1f - tanHalf)
        val g2Delta = (3f * r * sinHalf) / (4f * cosHalf * cosHalf * cosHalf)
        val t1 = min(tInt + g2Delta, p)

        val path = Path().apply {
            // Top straight edge -> Top-Right G2 continuous corner
            moveTo(p, 0f)
            lineTo(w - p, 0f)
            cubicTo(w - t1, 0f, w - tInt, 0f, w - dArc, dEdge)
            if (betaDeg > 0.05f) {
                arcTo(
                    rect = Rect(w - 2f * r, 0f, w, 2f * r),
                    startAngleDegrees = 270f + alphaDeg,
                    sweepAngleDegrees = betaDeg,
                    forceMoveTo = false,
                )
            }
            cubicTo(w, tInt, w, t1, w, p)

            // Right straight edge -> Bottom-Right G2 continuous corner
            lineTo(w, h - p)
            cubicTo(w, h - t1, w, h - tInt, w - dEdge, h - dArc)
            if (betaDeg > 0.05f) {
                arcTo(
                    rect = Rect(w - 2f * r, h - 2f * r, w, h),
                    startAngleDegrees = alphaDeg,
                    sweepAngleDegrees = betaDeg,
                    forceMoveTo = false,
                )
            }
            cubicTo(w - tInt, h, w - t1, h, w - p, h)

            // Bottom straight edge -> Bottom-Left G2 continuous corner
            lineTo(p, h)
            cubicTo(t1, h, tInt, h, dArc, h - dEdge)
            if (betaDeg > 0.05f) {
                arcTo(
                    rect = Rect(0f, h - 2f * r, 2f * r, h),
                    startAngleDegrees = 90f + alphaDeg,
                    sweepAngleDegrees = betaDeg,
                    forceMoveTo = false,
                )
            }
            cubicTo(0f, h - tInt, 0f, h - t1, 0f, h - p)

            // Left straight edge -> Top-Left G2 continuous corner
            lineTo(0f, p)
            cubicTo(0f, t1, 0f, tInt, dEdge, dArc)
            if (betaDeg > 0.05f) {
                arcTo(
                    rect = Rect(0f, 0f, 2f * r, 2f * r),
                    startAngleDegrees = 180f + alphaDeg,
                    sweepAngleDegrees = betaDeg,
                    forceMoveTo = false,
                )
            }
            cubicTo(tInt, 0f, t1, 0f, p, 0f)
            close()
        }
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SquircleShape) return false
        return cornerRadius == other.cornerRadius && cornerSmoothing == other.cornerSmoothing
    }

    override fun hashCode(): Int = 31 * cornerRadius.hashCode() + cornerSmoothing.hashCode()
}
