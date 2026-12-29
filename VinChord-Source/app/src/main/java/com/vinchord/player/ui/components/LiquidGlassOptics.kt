package com.vinchord.player.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import kotlin.math.min

/**
 * Physics-based AGSL RuntimeShader (Android 13+ / API 33+) for true Liquid Glass optics:
 * 1. Convex-squircle rounded-rectangle SDF edge refraction (Snell's law bend along perimeter).
 * 2. RGB Chromatic Dispersion (separate R/G/B refractive offsets + subtle spectral edge caustic).
 * 3. Pre-tint backdrop vibrancy boost so bright artwork stays luminous rather than smoky gray.
 * 4. Angle-fading diagonal Fresnel specular rim reacting to live device tilt.
 * 5. Automatic single-tap `fastMode` during interactive drag/fling transitions for locked 120Hz.
 */
private const val LIQUID_GLASS_AGSL_SHADER = """
    uniform shader content;
    uniform float2 resolution;
    uniform float cornerRadiusPx;
    uniform float rimWidthPx;
    uniform float refractionPx;
    uniform float dispersion;
    uniform float vibrancy;
    uniform float fresnelStrength;
    uniform float lightAngle;
    uniform float tintAlpha;
    uniform float3 tintRgb;
    uniform float fastMode;

    float sdRoundRect(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    }

    half3 applyVibrancy(half3 c, float vib) {
        half luma = dot(c, half3(0.299, 0.587, 0.114));
        return clamp(mix(half3(luma), c, half(vib)), half3(0.0), half3(1.0));
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = max(resolution * 0.5, float2(1.0));
        float r = clamp(cornerRadiusPx, 1.0, min(halfSize.x, halfSize.y));
        float2 p = fragCoord - halfSize;

        float d = sdRoundRect(p, halfSize, r);
        if (d > 1.5) {
            return content.eval(fragCoord);
        }

        float distIn = max(-d, 0.0);
        float rw = max(rimWidthPx, 4.0);
        float t = clamp(distIn / rw, 0.0, 1.0);
        float edgeSlope = pow(1.0 - t, 2.15);

        // Analytical finite-difference outward SDF normal
        float eps = 1.25;
        float dx = sdRoundRect(p + float2(eps, 0.0), halfSize, r) - sdRoundRect(p - float2(eps, 0.0), halfSize, r);
        float dy = sdRoundRect(p + float2(0.0, eps), halfSize, r) - sdRoundRect(p - float2(0.0, eps), halfSize, r);
        float2 grad = normalize(float2(dx, dy) + float2(1e-5));

        float2 maxCoord = max(resolution - float2(1.0), float2(1.0));
        half4 sampled;

        if (fastMode > 0.5 || edgeSlope < 0.008) {
            // Fast 1-tap path for flat interior pixels or active interactive swipe/scroll
            float2 coord = clamp(fragCoord - grad * edgeSlope * refractionPx * 0.65, float2(0.0), maxCoord);
            sampled = content.eval(coord);
        } else {
            // Full Snell's law rim refraction + RGB Chromatic Dispersion (rainbow lens effect)
            float2 refractVec = -grad * edgeSlope * refractionPx;
            float dispAmt = dispersion * 0.28;
            float2 cR = clamp(fragCoord + refractVec * (1.0 - dispAmt), float2(0.0), maxCoord);
            float2 cG = clamp(fragCoord + refractVec, float2(0.0), maxCoord);
            float2 cB = clamp(fragCoord + refractVec * (1.0 + dispAmt * 1.18), float2(0.0), maxCoord);

            half4 sR = content.eval(cR);
            half4 sG = content.eval(cG);
            half4 sB = content.eval(cB);
            sampled = half4(sR.r, sG.g, sB.b, sG.a);
        }

        half3 rgb = applyVibrancy(sampled.rgb, vibrancy);

        // Subtle prismatic rainbow caustic strictly along steepest curved edge
        if (fastMode < 0.5 && dispersion > 0.05) {
            float rimBand = smoothstep(rw * 0.52, 0.0, distIn) * smoothstep(0.0, 1.8, distIn);
            float ang = atan(grad.y, grad.x) + lightAngle;
            half3 spectrum = half3(0.5) + half3(0.5) * half3(
                cos(ang * 2.0),
                cos(ang * 2.0 + 2.094),
                cos(ang * 2.0 + 4.188)
            );
            rgb += spectrum * half(rimBand * dispersion * 0.11);
        }

        // Ultra-clear micro-tint (keeps center transparent instead of smoky gray)
        rgb = mix(rgb, half3(tintRgb), half(tintAlpha));

        // Opposing diagonal angle-fading Fresnel specular rim
        float2 lightDir = float2(cos(lightAngle), sin(lightAngle));
        float topSpec = pow(max(0.0, dot(-grad, lightDir)), 2.0);
        float botBounce = pow(max(0.0, dot(grad, lightDir)), 2.6) * 0.52;
        float rimLine = smoothstep(2.6, 0.0, distIn);
        float innerSheen = smoothstep(rw * 0.80, 0.0, distIn) * 0.08 * (topSpec + botBounce * 0.5);
        float fresnel = (rimLine * (0.14 + 0.86 * (topSpec + botBounce)) * 0.62 + innerSheen) * fresnelStrength;

        rgb = clamp(rgb + half3(fresnel), half3(0.0), half3(1.0));
        return half4(rgb, sampled.a);
    }
"""

/**
 * Resolves a Compose [Shape] into a concrete corner radius in pixels for the SDF shader
 * and rim overlay (supports [CircleShape], [RoundedCornerShape], and generic fallbacks).
 */
internal fun resolveShapeCornerRadiusPx(
    shape: Shape,
    size: Size,
    density: androidx.compose.ui.unit.Density,
    fallbackDp: Dp = 18.dp
): Float {
    val maxRadius = min(size.width, size.height) * 0.5f
    if (maxRadius <= 0f) return 1f
    return when (shape) {
        CircleShape -> maxRadius
        is RoundedCornerShape -> {
            val topStartPx = shape.topStart.toPx(size, density)
            topStartPx.coerceIn(1f, maxRadius)
        }
        else -> with(density) { fallbackDp.toPx() }.coerceIn(1f, maxRadius)
    }
}

/**
 * GPU-accelerated Android 13+ (API 33+) AGSL Liquid Glass refraction & RGB chromatic dispersion
 * effect. Apply to a backdrop layer behind foreground icons/text so text stays 100% razor-sharp
 * while the glass surface bends and prismatically disperses the pixels behind it.
 *
 * Performance guarantees:
 * - RuntimeShader is allocated once and reused across frames.
 * - Uniform updates happen strictly in the Draw phase (`graphicsLayer`), causing zero recomposition.
 * - Automatically switches to 1-tap `fastMode` during interactive drag/fling gestures or low power.
 * - No-op on API 29-32 (pairs seamlessly with [liquidGlassRimOverlay]).
 */
fun Modifier.liquidGlassRefractionEffect(
    shape: Shape,
    refractionDp: Dp = 9.dp,
    rimWidthDp: Dp = 14.dp,
    dispersion: Float = 1.35f,
    vibrancy: Float = 1.24f,
    fresnelStrength: Float = 0.78f,
    tintColor: Color = Color.White,
    tintAlpha: Float = 0.03f,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return@composed this
    }
    val motionPrefs = LocalMotionPrefs.current
    val lowPower = motionPrefs.reduced || motionPrefs.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode
    if (lowPower) return@composed this

    val interactiveMotion = LocalQuietGlassInteractiveMotion.current
    val parallax = LocalParallaxTilt.current
    val density = LocalDensity.current

    val shader = remember {
        runCatching { RuntimeShader(LIQUID_GLASS_AGSL_SHADER) }.getOrNull()
    } ?: return@composed this

    this.graphicsLayer {
        val w = size.width
        val h = size.height
        if (w < 4f || h < 4f) return@graphicsLayer

        val cornerPx = resolveShapeCornerRadiusPx(shape, size, density)
        val refractionPx = with(density) { refractionDp.toPx() }
        val rimWidthPx = with(density) { rimWidthDp.toPx() }.coerceAtMost(min(w, h) * 0.48f)
        val tiltShift = (parallax?.tiltX ?: 0f) * 0.55f
        val lightAngle = 0.72f + tiltShift

        shader.setFloatUniform("resolution", w, h)
        shader.setFloatUniform("cornerRadiusPx", cornerPx)
        shader.setFloatUniform("rimWidthPx", rimWidthPx)
        shader.setFloatUniform("refractionPx", refractionPx)
        shader.setFloatUniform("dispersion", dispersion.coerceIn(0f, 2.5f))
        shader.setFloatUniform("vibrancy", vibrancy.coerceIn(0.9f, 1.6f))
        shader.setFloatUniform("fresnelStrength", fresnelStrength.coerceIn(0f, 1f))
        shader.setFloatUniform("lightAngle", lightAngle)
        shader.setFloatUniform("tintAlpha", tintAlpha.coerceIn(0f, 0.25f))
        shader.setFloatUniform("tintRgb", tintColor.red, tintColor.green, tintColor.blue)
        shader.setFloatUniform("fastMode", if (interactiveMotion) 1f else 0f)

        renderEffect = AndroidRenderEffect
            .createRuntimeShaderEffect(shader, "content")
            .asComposeRenderEffect()
    }
}

/**
 * Universal API 29+ GPU-cached Fresnel & subtle rainbow prismatic rim overlay.
 * Drawn via [drawWithCache] with zero per-frame allocations so every device (API 29-37)
 * gets a crisp, luminous Liquid Glass edge with opposing diagonal specular highlights.
 */
fun Modifier.liquidGlassRimOverlay(
    shape: Shape,
    isDarkSurface: Boolean,
    rimWidth: Dp = 1.1.dp,
    rainbowIntensity: Float = 0.26f,
    enableSpecular: Boolean = true
): Modifier = composed {
    if (!enableSpecular) return@composed this
    val density = LocalDensity.current

    this.drawWithCache {
        val strokePx = with(density) { rimWidth.toPx() }.coerceAtLeast(1f)
        val inset = strokePx * 0.5f
        val drawSize = Size(
            (size.width - strokePx).coerceAtLeast(1f),
            (size.height - strokePx).coerceAtLeast(1f)
        )
        val cornerPx = (resolveShapeCornerRadiusPx(shape, size, density) - inset).coerceAtLeast(1f)
        val cornerRadius = CornerRadius(cornerPx, cornerPx)

        // Opposing diagonal Fresnel specular rim (top-left primary + bottom-right bounce)
        val topSpecAlpha = if (isDarkSurface) 0.52f else 0.90f
        val midSpecAlpha = if (isDarkSurface) 0.06f else 0.18f
        val botSpecAlpha = if (isDarkSurface) 0.28f else 0.45f
        val fresnelBrush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = topSpecAlpha),
                Color.White.copy(alpha = midSpecAlpha),
                Color.White.copy(alpha = midSpecAlpha * 0.6f),
                Color.White.copy(alpha = botSpecAlpha)
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height)
        )

        // Subtle chromatic dispersion rainbow sheen along the curved rim
        val rb = rainbowIntensity.coerceIn(0f, 0.55f)
        val prismaticBrush = if (rb > 0.01f) {
            Brush.sweepGradient(
                0.00f to Color(0xFF38BDF8).copy(alpha = rb * 0.55f),
                0.18f to Color(0xFFC084FC).copy(alpha = rb * 0.48f),
                0.35f to Color.Transparent,
                0.52f to Color(0xFFF472B6).copy(alpha = rb * 0.50f),
                0.68f to Color(0xFFFBBF24).copy(alpha = rb * 0.42f),
                0.84f to Color.Transparent,
                1.00f to Color(0xFF38BDF8).copy(alpha = rb * 0.55f),
                center = Offset(size.width * 0.5f, size.height * 0.5f)
            )
        } else {
            null
        }

        val strokeStyle = Stroke(width = strokePx)
        val innerStrokeStyle = Stroke(width = strokePx * 0.7f)

        onDrawWithContent {
            drawContent()
            if (prismaticBrush != null) {
                drawRoundRect(
                    brush = prismaticBrush,
                    topLeft = Offset(inset, inset),
                    size = drawSize,
                    cornerRadius = cornerRadius,
                    style = strokeStyle
                )
            }
            drawRoundRect(
                brush = fresnelBrush,
                topLeft = Offset(inset, inset),
                size = drawSize,
                cornerRadius = cornerRadius,
                style = innerStrokeStyle
            )
        }
    }
}
