package com.sakana.liquidglass.shader

import android.graphics.RenderEffect
import android.os.Build
import com.kyant.backdrop.BackdropEffectScope
import kotlin.math.max
import kotlin.math.min

/**
 * Custom AGSL RuntimeShader powering the iOS 26 Liquid Glass sliding tab droplet lens:
 * - Vertical axis (Y): seamless dome profile (`6.75 * t * (1 - t)^2`, zero at `sd = 0`) so
 *   refracted top/bottom dock borders curve smoothly back to meet the unrefracted dock rim.
 * - Horizontal axis (X): convex droplet rim magnification (`-circleMap(1 - tX)`) so underlying
 *   tab icons curl and magnify organically as the oval glides across them.
 * - 7-band spectral chromatic aberration at rim edges.
 */
private const val NAV_PILL_HYBRID_LENS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float horizHeight;
uniform float horizAmount;
uniform float depthEffect;
uniform float chromaticAberration;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    return 1.0 - sqrt(max(0.0, 1.0 - x * x));
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    float maxH = max(refractionHeight, horizHeight);
    if (-sd >= maxH) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float tY = clamp(-sd / refractionHeight, 0.0, 1.0);
    float dY = (6.75 * tY * (1.0 - tY) * (1.0 - tY)) * refractionAmount;

    float tX = clamp(-sd / horizHeight, 0.0, 1.0);
    float dX = -circleMap(1.0 - tX) * horizAmount;

    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + float2(dX * grad.x, dY * grad.y);
    float edgeFactor = smoothstep(0.0, 1.0, 1.0 - min(tX, tY));
    float dispersionIntensity = chromaticAberration * edgeFactor * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = float2(dX * 0.32 * grad.x, dY * grad.y) * dispersionIntensity;

    half4 color = half4(0.0);

    half4 red = content.eval(refractedCoord + dispersedCoord);
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;

    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;

    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;

    half4 green = content.eval(refractedCoord);
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;

    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;

    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;

    half4 purple = content.eval(refractedCoord - dispersedCoord);
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;

    return color;
}
"""

/**
 * Applies the hybrid vertical-dome + horizontal-convex-droplet AGSL lens effect inside a
 * Kyant0 [BackdropEffectScope]. Safely no-ops below Android 13 (API 33 / Tiramisu).
 */
fun BackdropEffectScope.inwardPinchLens(
    refractionHeight: Float,
    refractionAmount: Float,
    horizHeight: Float,
    horizAmount: Float,
    depthEffect: Float = 0.35f,
    chromaticAberration: Float = 0.72f,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    if (refractionHeight <= 0.5f || refractionAmount <= 0.5f) return
    padding = max(padding, max(refractionAmount, horizAmount * 0.35f))
    val radius = min(size.width, size.height) * 0.5f
    val shader = obtainRuntimeShader("NavPillHybridLens", NAV_PILL_HYBRID_LENS_SHADER)
    shader.setFloatUniform("size", size.width, size.height)
    shader.setFloatUniform("offset", -padding, -padding)
    shader.setFloatUniform("cornerRadii", floatArrayOf(radius, radius, radius, radius))
    shader.setFloatUniform("refractionHeight", refractionHeight)
    shader.setFloatUniform("refractionAmount", refractionAmount)
    shader.setFloatUniform("horizHeight", horizHeight.coerceAtLeast(1f))
    shader.setFloatUniform("horizAmount", horizAmount.coerceAtLeast(0f))
    shader.setFloatUniform("depthEffect", depthEffect)
    shader.setFloatUniform("chromaticAberration", chromaticAberration)
    val lensEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
    renderEffect = renderEffect?.let { RenderEffect.createChainEffect(lensEffect, it) } ?: lensEffect
}
