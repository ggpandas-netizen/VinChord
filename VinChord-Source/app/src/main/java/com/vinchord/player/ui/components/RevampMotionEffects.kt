package com.vinchord.player.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.vinylBouncyTouch
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Single destination entry inside the vertically expanding Gooey Melt navigation orb stack.
 */
@Immutable
data class GooeyOrbItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val isSelected: Boolean = false
)

// AGSL shader for Effect #1 (Gooey Melt):
// Computes a true polynomial smooth-minimum (smin) metaball SDF across the anchor orb (orb0)
// and up to 5 emerging vertical nav orbs (orb1..orb5), producing a continuous liquid bridge
// with Fresnel specular rim lighting as orbs peel out of and melt back into the main orb.
private const val GOOEY_METABALL_ORB_AGSL = """
uniform float4 orb0;
uniform float4 orb1;
uniform float4 orb2;
uniform float4 orb3;
uniform float4 orb4;
uniform float4 orb5;
uniform float smoothK;
uniform float bridgeAlpha;
uniform float4 fillColor;
uniform float4 rimColor;

float sdCircle(float2 p, float4 o) {
    if (o.z <= 0.5 || o.w <= 0.001) return 1e5;
    return length(p - o.xy) - o.z;
}

float sminPoly(float a, float b, float k) {
    float h = max(k - abs(a - b), 0.0) / max(k, 1e-4);
    return min(a, b) - h * h * k * 0.25;
}

half4 main(float2 coord) {
    float d = sdCircle(coord, orb0);
    float k = max(smoothK, 1.0);
    d = sminPoly(d, sdCircle(coord, orb1), k);
    d = sminPoly(d, sdCircle(coord, orb2), k);
    d = sminPoly(d, sdCircle(coord, orb3), k);
    d = sminPoly(d, sdCircle(coord, orb4), k);
    d = sminPoly(d, sdCircle(coord, orb5), k);

    // Anti-aliased SDF edge (1.25px feather)
    float mask = clamp(0.5 - d / 1.5, 0.0, 1.0);
    if (mask <= 0.001) {
        return half4(0.0);
    }

    // Rim specular highlight near the SDF boundary (-2.2px..0px)
    float rim = smoothstep(-2.4, -0.35, d) * mask;
    half4 body = half4(fillColor.rgb * fillColor.a, fillColor.a);
    half4 spec = half4(rimColor.rgb * rimColor.a, rimColor.a) * half(rim);
    half4 outCol = (body + spec * half(0.75)) * half(mask * bridgeAlpha);
    return outCol;
}
"""

// AGSL shader for Effect #10 (Distortion Wave):
// Expands a radial optical shockwave outward from the tapped orb's coordinates,
// displacing pixels along the wavefront ring with subtle RGB chromatic dispersion
// and a soft iridescent crest highlight while live-revealing the target page inside.
private const val DISTORTION_WAVE_AGSL = """
uniform shader content;
uniform float2 resolution;
uniform float2 origin;
uniform float waveRadius;
uniform float bandWidth;
uniform float amplitude;
uniform float chromaticShift;
uniform float crestGlow;

half4 main(float2 coord) {
    float2 delta = coord - origin;
    float dist = length(delta);
    float2 dir = dist > 1e-4 ? (delta / dist) : float2(0.0, -1.0);

    float ringDist = dist - waveRadius;
    float normDist = ringDist / max(bandWidth, 1.0);
    float envelope = exp(-normDist * normDist * 2.2);

    // Smooth single-cycle optical ripple across the wavefront
    float wave = sin(normDist * 3.14159265) * envelope;
    float2 displaced = coord + dir * (wave * amplitude);

    // Subtle RGB chromatic dispersion along the radial wave normal
    float2 caOffset = dir * (envelope * chromaticShift);
    float2 safeR = clamp(displaced + caOffset, float2(0.0), resolution - float2(1.0));
    float2 safeG = clamp(displaced, float2(0.0), resolution - float2(1.0));
    float2 safeB = clamp(displaced - caOffset, float2(0.0), resolution - float2(1.0));

    half r = content.eval(safeR).r;
    half4 gSample = content.eval(safeG);
    half b = content.eval(safeB).b;

    half3 rgb = half3(r, gSample.g, b);
    // Crisp pearlescent wavefront crest highlight
    float crest = exp(-normDist * normDist * 14.0) * crestGlow;
    rgb += half3(crest * 0.92, crest * 0.96, crest * 1.05) * gSample.a;

    return half4(clamp(rgb, half3(0.0), half3(1.0)), gSample.a);
}
"""

private val DistortionWaveEasing = CubicBezierEasing(0.18f, 0.88f, 0.24f, 1.0f)

/**
 * Vertically expanding Gooey Melt navigation orb stack (Effect #1).
 *
 * Renders a two-layer composite so icons never blur or smear during the melt:
 * - **Layer A (Melting Glass Body):** AGSL metaball SDF on API 33+ (or analytic Bezier metaball
 *   bridge on API 29–32) that stretches seamlessly out of the anchor orb and melts back in.
 * - **Layer B (Live Glass Orbs & Crisp Icons):** Real Haze / Kyant0 glass orbs + crisp icons that
 *   fade in cleanly once detached from the anchor orb, with optional side labels.
 */
@Composable
fun GooeyMeltOrbStack(
    expanded: Boolean,
    anchorCenterInRoot: Offset,
    items: List<GooeyOrbItem>,
    onSelect: (item: GooeyOrbItem, orbCenterInRoot: Offset) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 48.dp,
    orbSpacing: Dp = 12.dp,
    showLabels: Boolean = true
) {
    val motionPrefs = LocalMotionPrefs.current
    val lowPower = motionPrefs.reduced || motionPrefs.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode
    val surfaceStyle = LocalGlassSurfaceStyle.current
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val density = LocalDensity.current

    val expandProgress = remember { Animatable(0f) }
    LaunchedEffect(expanded, motionPrefs.reduced) {
        if (motionPrefs.reduced) {
            expandProgress.animateTo(
                targetValue = if (expanded) 1f else 0f,
                animationSpec = tween(durationMillis = 160)
            )
        } else {
            expandProgress.animateTo(
                targetValue = if (expanded) 1f else 0f,
                animationSpec = if (expanded) {
                    spring(
                        dampingRatio = 0.72f,
                        stiffness = 340f
                    )
                } else {
                    spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 460f
                    )
                }
            )
        }
    }

    val progress = expandProgress.value
    if (!expanded && progress <= 0.004f) return
    if (anchorCenterInRoot == Offset.Unspecified || items.isEmpty()) return

    val clampedItems = remember(items) { items.take(5) }
    val orbSizePx = with(density) { orbSize.toPx() }
    val orbRadiusPx = orbSizePx * 0.5f
    val stepPx = with(density) { (orbSize + orbSpacing).toPx() }

    val gooeyShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(GOOEY_METABALL_ORB_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val gooeyShaderBrush = remember(gooeyShader) {
        gooeyShader?.let { ShaderBrush(it) }
    }

    val fillColor = when (surfaceStyle) {
        GlassSurfaceStyle.GLASSMORPHISM -> if (isDarkSurface) Color(0xFF1F2330).copy(alpha = 0.78f) else Color(0xFFF7F5EF).copy(alpha = 0.80f)
        GlassSurfaceStyle.FROSTED -> if (isDarkSurface) Color(0xFF1B1E27).copy(alpha = 0.82f) else Color(0xFFF4F2EC).copy(alpha = 0.84f)
        GlassSurfaceStyle.MATERIAL -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
    }
    val rimColor = if (isDarkSurface) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.85f)

    var overlayRootOffset by remember { mutableStateOf(Offset.Zero) }
    val localAnchor = anchorCenterInRoot - overlayRootOffset

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                overlayRootOffset = coords.positionInRoot()
            }
    ) {
        // Scrim tap catcher to dismiss when tapping outside the orb stack
        if (expanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        // Compute per-orb staggered emergence positions
        val orbCenters = Array(clampedItems.size) { idx ->
            // Slight stagger so lower orbs peel out first, upper orbs stretch right behind them
            val staggerStart = idx * 0.055f
            val localT = ((progress - staggerStart) / (1f - staggerStart * 0.65f)).coerceIn(0f, 1.12f)
            val y = localAnchor.y - stepPx * (idx + 1) * localT
            Offset(localAnchor.x, y)
        }

        // Layer A: Gooey metaball liquid bridge (peaks while peeling/merging, fades softly as real glass orbs settle)
        val enterRamp = (progress / 0.14f).coerceIn(0f, 1f)
        val bridgeVisibility = if (surfaceStyle == GlassSurfaceStyle.MATERIAL) {
            progress.coerceIn(0f, 1f)
        } else {
            // Ramp in smoothly from 0 as orbs emerge, stay liquid during peel/merge, then soften to 0.22f
            // once detached so live Haze/Kyant0 glass refraction shines through each settled orb.
            val meltEnvelope = (1f - ((progress - 0.72f) / 0.28f).coerceIn(0f, 1f))
            enterRamp * max(meltEnvelope, 0.22f * progress.coerceIn(0f, 1f))
        }

        if (bridgeVisibility > 0.01f && !motionPrefs.reduced) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val smoothK = (orbRadiusPx * 0.92f * (1.15f - 0.35f * progress.coerceIn(0f, 1f)))
                    .coerceAtLeast(10f)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && gooeyShader != null && !lowPower) {
                    gooeyShader.setFloatUniform("orb0", localAnchor.x, localAnchor.y, orbRadiusPx * 0.96f, 1f)
                    for (slot in 0 until 5) {
                        val name = "orb${slot + 1}"
                        if (slot < orbCenters.size) {
                            val c = orbCenters[slot]
                            val rScale = (0.72f + 0.28f * progress.coerceIn(0f, 1f))
                            gooeyShader.setFloatUniform(name, c.x, c.y, orbRadiusPx * rScale, 1f)
                        } else {
                            gooeyShader.setFloatUniform(name, -1000f, -1000f, 0f, 0f)
                        }
                    }
                    gooeyShader.setFloatUniform("smoothK", smoothK)
                    gooeyShader.setFloatUniform("bridgeAlpha", bridgeVisibility)
                    gooeyShader.setFloatUniform("fillColor", fillColor.red, fillColor.green, fillColor.blue, fillColor.alpha)
                    gooeyShader.setFloatUniform("rimColor", rimColor.red, rimColor.green, rimColor.blue, rimColor.alpha)
                    gooeyShaderBrush?.let { drawRect(brush = it) }
                } else {
                    // API 29-32 & low-power analytic Bezier metaball bridge fallback
                    drawFallbackMetaballStack(
                        anchor = localAnchor,
                        orbs = orbCenters,
                        radius = orbRadiusPx * 0.94f,
                        fillColor = fillColor.copy(alpha = fillColor.alpha * bridgeVisibility),
                        rimColor = rimColor.copy(alpha = rimColor.alpha * bridgeVisibility * 0.55f)
                    )
                }
            }
        }

        // Layer B: Live glass orbs + crisp unblurred icons + side labels
        val liquidBackdrop = LocalLiquidGlassBackdrop.current
        val pageBgColor = MaterialTheme.colorScheme.background
        val primaryAccent = MaterialTheme.colorScheme.primary
        val defaultIconTint = if (isDarkSurface) Color(0xFFF6F7FB) else Color(0xFF141312)

        clampedItems.forEachIndexed { idx, item ->
            val center = orbCenters[idx]
            val itemAlpha = ((progress - idx * 0.04f) / 0.42f).coerceIn(0f, 1f)
            val orbScale = (0.68f + 0.32f * itemAlpha).coerceIn(0.68f, 1.04f)
            val topLeftX = (center.x - orbRadiusPx).roundToInt()
            val topLeftY = (center.y - orbRadiusPx).roundToInt()
            val interactionSource = remember(item.id) { MutableInteractionSource() }
            val press = rememberLiquidGlassPress(interactionSource)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset { IntOffset(topLeftX, topLeftY) }
                    .graphicsLayer {
                        alpha = itemAlpha
                        scaleX = orbScale
                        scaleY = orbScale
                    }
            ) {
                val iconTint = if (item.isSelected) primaryAccent else defaultIconTint
                val onOrbClick = {
                    onSelect(item, center + overlayRootOffset)
                }

                if (surfaceStyle == GlassSurfaceStyle.GLASSMORPHISM &&
                    liquidBackdrop != null &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(orbSize)
                            .vinylBouncyTouch(pressedScale = 0.88f)
                            .vinChordLiquidGlass(
                                shape = CircleShape,
                                page = liquidBackdrop,
                                isDarkSurface = isDarkSurface,
                                pageBgColor = pageBgColor,
                                lens = true,
                                rim = true,
                                press = press
                            )
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = onOrbClick
                            )
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = iconTint,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                } else {
                    QuietGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 6.dp,
                        borderWidth = if (item.isSelected) 1.25.dp else 0.8.dp,
                        borderColor = if (item.isSelected) primaryAccent.copy(alpha = 0.65f) else Color.Unspecified,
                        contentColor = iconTint,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(orbSize)
                            .vinylBouncyTouch(pressedScale = 0.88f)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = onOrbClick
                            )
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = iconTint,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                if (showLabels) {
                    val labelAlpha = ((progress - 0.35f - idx * 0.04f) / 0.45f).coerceIn(0f, 1f)
                    if (labelAlpha > 0.02f) {
                        QuietGlassSurface(
                            shape = RoundedCornerShape(14.dp),
                            shadowElevation = 4.dp,
                            borderWidth = 0.7.dp,
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(start = 10.dp)
                                .graphicsLayer {
                                    alpha = labelAlpha
                                    translationX = (1f - labelAlpha) * -12f
                                }
                                .vinylBouncyTouch(pressedScale = 0.94f)
                                .clickable(
                                    interactionSource = remember(item.id) { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onOrbClick
                                )
                        ) {
                            Text(
                                text = item.label,
                                fontSize = 12.5.sp,
                                fontWeight = if (item.isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (item.isSelected) primaryAccent else defaultIconTint,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Analytic Bezier metaball connector for API 29-32 / low-power devices so the gooey peel
 * silhouette stays smooth even without AGSL RuntimeShader support.
 */
private fun DrawScope.drawFallbackMetaballStack(
    anchor: Offset,
    orbs: Array<Offset>,
    radius: Float,
    fillColor: Color,
    rimColor: Color
) {
    val allPoints = Array(orbs.size + 1) { i -> if (i == 0) anchor else orbs[i - 1] }
    val bridgePath = Path()

    for (i in 0 until allPoints.size - 1) {
        val c1 = allPoints[i]
        val c2 = allPoints[i + 1]
        val d = hypot(c2.x - c1.x, c2.y - c1.y)
        val maxBridgeDist = radius * 2.75f
        if (d > 1f && d < maxBridgeDist) {
            val angleBetween = atan2(c2.y - c1.y, c2.x - c1.x)
            val spread = (PI * 0.42).toFloat()
            val u = if (d < radius * 2f) {
                acos(((d * d) / (2f * radius * d)).coerceIn(-1f, 1f))
            } else {
                0f
            }
            val a1 = angleBetween + u + (spread - u) * 0.55f
            val a2 = angleBetween - u - (spread - u) * 0.55f
            val a3 = angleBetween + PI.toFloat() - u - (spread - u) * 0.55f
            val a4 = angleBetween - PI.toFloat() + u + (spread - u) * 0.55f

            val p1 = Offset(c1.x + cos(a1) * radius, c1.y + sin(a1) * radius)
            val p2 = Offset(c1.x + cos(a2) * radius, c1.y + sin(a2) * radius)
            val p3 = Offset(c2.x + cos(a3) * radius, c2.y + sin(a3) * radius)
            val p4 = Offset(c2.x + cos(a4) * radius, c2.y + sin(a4) * radius)

            val handleLen = (d * 0.34f).coerceIn(radius * 0.25f, radius * 1.1f)
            val h1 = Offset(p1.x + cos(a1 - (PI * 0.5).toFloat()) * handleLen, p1.y + sin(a1 - (PI * 0.5).toFloat()) * handleLen)
            val h2 = Offset(p3.x + cos(a3 + (PI * 0.5).toFloat()) * handleLen, p3.y + sin(a3 + (PI * 0.5).toFloat()) * handleLen)
            val h3 = Offset(p4.x + cos(a4 - (PI * 0.5).toFloat()) * handleLen, p4.y + sin(a4 - (PI * 0.5).toFloat()) * handleLen)
            val h4 = Offset(p2.x + cos(a2 + (PI * 0.5).toFloat()) * handleLen, p2.y + sin(a2 + (PI * 0.5).toFloat()) * handleLen)

            bridgePath.reset()
            bridgePath.moveTo(p1.x, p1.y)
            bridgePath.cubicTo(h1.x, h1.y, h2.x, h2.y, p3.x, p3.y)
            bridgePath.lineTo(p4.x, p4.y)
            bridgePath.cubicTo(h3.x, h3.y, h4.x, h4.y, p2.x, p2.y)
            bridgePath.close()
            drawPath(path = bridgePath, color = fillColor)
        }
    }

    for (center in allPoints) {
        drawCircle(color = fillColor, radius = radius, center = center)
        drawCircle(color = rimColor, radius = radius - 0.75f, center = center, style = Stroke(width = 1.25f))
    }
}

/**
 * Live radial Distortion Wave page transition host (Effect #10).
 *
 * When [targetState] changes, the incoming page is revealed live inside an expanding circular
 * wavefront originating from [waveOriginInRoot] (typically the tapped nav orb's center).
 * - On Android 13+ (API 33+): an AGSL [RuntimeShader] attached via [RenderEffect] warps pixels
 *   radially across the moving ring with subtle RGB chromatic aberration and a pearlescent crest,
 *   then clears `renderEffect = null` immediately upon completion for zero idle GPU cost.
 * - On Android 10–12 (API 29–32): falls back cleanly to a circular reveal + iridescent ring glow.
 * - Rapid taps while a wave is mid-flight cleanly supersede the outgoing state with zero stuck layers.
 */
@Composable
fun <T> DistortionWaveTransitionHost(
    targetState: T,
    waveOriginInRoot: Offset?,
    modifier: Modifier = Modifier,
    durationMillis: Int = 520,
    content: @Composable (T) -> Unit
) {
    val motionPrefs = LocalMotionPrefs.current
    val lowPower = motionPrefs.reduced || motionPrefs.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode

    var displayedState by remember { mutableStateOf(targetState) }
    var outgoingState by remember { mutableStateOf<T?>(null) }
    var activeOriginInRoot by remember { mutableStateOf<Offset?>(null) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    var hostRootOffset by remember { mutableStateOf(Offset.Zero) }

    val waveProgress = remember { Animatable(1f) }
    val revealPath = remember { Path() }
    val distortionShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(DISTORTION_WAVE_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    LaunchedEffect(targetState) {
        if (targetState != displayedState) {
            outgoingState = displayedState
            displayedState = targetState
            activeOriginInRoot = waveOriginInRoot
            waveProgress.snapTo(0f)
            waveProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = if (motionPrefs.reduced) 180 else durationMillis,
                    easing = DistortionWaveEasing
                )
            )
            outgoingState = null
        }
    }

    val progress = waveProgress.value
    val isTransitioning = outgoingState != null && progress < 0.999f

    val localOrigin = remember(activeOriginInRoot, hostRootOffset, hostSize) {
        val raw = activeOriginInRoot?.let { it - hostRootOffset }
        if (raw != null && hostSize.width > 0 && hostSize.height > 0) {
            Offset(
                raw.x.coerceIn(0f, hostSize.width.toFloat()),
                raw.y.coerceIn(0f, hostSize.height.toFloat())
            )
        } else {
            // Default origin: bottom-left dock orb area
            Offset(hostSize.width * 0.14f, hostSize.height * 0.90f)
        }
    }

    val maxRadius = remember(localOrigin, hostSize) {
        val w = hostSize.width.toFloat().coerceAtLeast(1f)
        val h = hostSize.height.toFloat().coerceAtLeast(1f)
        val dTL = hypot(localOrigin.x, localOrigin.y)
        val dTR = hypot(w - localOrigin.x, localOrigin.y)
        val dBL = hypot(localOrigin.x, h - localOrigin.y)
        val dBR = hypot(w - localOrigin.x, h - localOrigin.y)
        max(max(dTL, dTR), max(dBL, dBR)) + 64f
    }

    val currentRadius = maxRadius * progress

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                hostSize = coords.size
                hostRootOffset = coords.positionInRoot()
            }
            .graphicsLayer {
                if (isTransitioning &&
                    !lowPower &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    distortionShader != null &&
                    hostSize.width > 0 &&
                    hostSize.height > 0
                ) {
                    // Fade distortion cleanly to 0 at start and end of wave
                    val envelope = sin(progress.coerceIn(0f, 1f) * PI).toFloat()
                    val bandWidth = (hostSize.width * 0.16f).coerceIn(72f, 220f)
                    val amplitude = (28f * envelope).coerceAtLeast(0f)
                    val chromatic = (9f * envelope).coerceAtLeast(0f)
                    val crest = (0.24f * envelope).coerceAtLeast(0f)

                    distortionShader.setFloatUniform("resolution", hostSize.width.toFloat(), hostSize.height.toFloat())
                    distortionShader.setFloatUniform("origin", localOrigin.x, localOrigin.y)
                    distortionShader.setFloatUniform("waveRadius", currentRadius)
                    distortionShader.setFloatUniform("bandWidth", bandWidth)
                    distortionShader.setFloatUniform("amplitude", amplitude)
                    distortionShader.setFloatUniform("chromaticShift", chromatic)
                    distortionShader.setFloatUniform("crestGlow", crest)

                    renderEffect = RenderEffect
                        .createRuntimeShaderEffect(distortionShader, "content")
                        .asComposeRenderEffect()
                } else {
                    renderEffect = null
                }
            }
    ) {
        // Render outgoing & incoming layers with stable key(state) so displayedState retains
        // scroll positions and internal rememberSaveable state when outgoingState unmounts.
        val prev = outgoingState
        val activeStates = if (isTransitioning && prev != null && prev != displayedState) {
            listOf(prev, displayedState)
        } else {
            listOf(displayedState)
        }

        activeStates.forEach { pageState ->
            val isIncoming = isTransitioning && pageState == displayedState
            key(pageState) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isIncoming && motionPrefs.reduced) {
                                Modifier.graphicsLayer { alpha = progress.coerceIn(0f, 1f) }
                            } else if (isIncoming) {
                                Modifier.drawWithContent {
                                    val r = currentRadius.coerceAtLeast(1f)
                                    revealPath.reset()
                                    revealPath.addOval(
                                        Rect(
                                            left = localOrigin.x - r,
                                            top = localOrigin.y - r,
                                            right = localOrigin.x + r,
                                            bottom = localOrigin.y + r
                                        )
                                    )
                                    clipPath(revealPath) {
                                        this@drawWithContent.drawContent()
                                    }

                                    // Subtle iridescent wavefront ring (API 29-32 & low-power fallback)
                                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || lowPower) {
                                        val ringAlpha = (sin(progress.coerceIn(0f, 1f) * PI).toFloat() * 0.42f)
                                        if (ringAlpha > 0.01f) {
                                            drawCircle(
                                                brush = Brush.radialGradient(
                                                    colors = listOf(
                                                        Color.Transparent,
                                                        Color(0xFFA8D8FF).copy(alpha = ringAlpha * 0.55f),
                                                        Color.White.copy(alpha = ringAlpha),
                                                        Color(0xFFFFC6F0).copy(alpha = ringAlpha * 0.45f),
                                                        Color.Transparent
                                                    ),
                                                    center = localOrigin,
                                                    radius = (r + 28f).coerceAtLeast(2f)
                                                ),
                                                radius = r,
                                                center = localOrigin,
                                                style = Stroke(width = 18f)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    content(pageState)
                }
            }
        }
    }
}
