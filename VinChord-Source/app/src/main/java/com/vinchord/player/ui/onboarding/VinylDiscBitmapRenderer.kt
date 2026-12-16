package com.vinchord.player.ui.onboarding

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.vinchord.player.R
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.util.Random
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Shared offscreen high-resolution physical 12" LP vinyl texture generator matching VinChord's
 * in-app `PhysicalVinylStage` realism: 148 dual-bevel micro-grooves, authentic mastered track-band
 * silence rings, fine PVC micro-grain, glossy dead-wax run-out groove, and thick 180g beveled
 * outer catchlight. Cached once per process for 120Hz fluidity.
 */
object VinylDiscBitmapCache {
    @Volatile
    private var cachedVinylBitmap: ImageBitmap? = null

    @Volatile
    private var cachedLauncherDiscBitmap: ImageBitmap? = null

    /**
     * Decodes the exact shared 148-groove 180g VinChord vinyl disc used by the launcher icon
     * and Android 12+ system splash screen. Call on Dispatchers.Default during cold start
     * so frame 1 of VinChordRegularSplash has zero main-thread decode/allocation jitter.
     */
    fun getOrLoadLauncherDisc(context: Context): ImageBitmap? {
        cachedLauncherDiscBitmap?.let { return it }
        synchronized(this) {
            cachedLauncherDiscBitmap?.let { return it }
            val opts = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = runCatching {
                BitmapFactory.decodeResource(context.resources, R.drawable.ic_vinchord_vinyl_disc, opts)
            }.getOrNull() ?: return null
            val img = bmp.asImageBitmap()
            cachedLauncherDiscBitmap = img
            return img
        }
    }

    fun prewarmSplashAssets(context: Context) {
        getOrLoadLauncherDisc(context)
        getOrCreateVinylTexture(840)
    }

    fun getOrCreateVinylTexture(sizePx: Int = 840): ImageBitmap {
        cachedVinylBitmap?.let { return it }
        synchronized(this) {
            cachedVinylBitmap?.let { return it }
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val c = AndroidCanvas(bmp)
            val cx = sizePx * 0.5f
            val cy = sizePx * 0.5f
            val radius = sizePx * 0.49f

            // 1. Rich 180g pressed-black PVC base radial gradient with tonal track-band depth
            val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, radius,
                    intArrayOf(
                        0xFF14151B.toInt(),
                        0xFF08090C.toInt(),
                        0xFF161820.toInt(),
                        0xFF0A0B0F.toInt(),
                        0xFF191B24.toInt(),
                        0xFF07080B.toInt(),
                        0xFF2B2E3A.toInt()
                    ),
                    floatArrayOf(0f, 0.38f, 0.56f, 0.72f, 0.87f, 0.965f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(cx, cy, radius, basePaint)

            // 2. 148 physical dual-bevel micro-grooves with realistic 12" LP inter-track silence bands
            val rng = Random(42L)
            val ridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
            }
            val troughPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.05f
            }

            // Smooth glossy silence bands between mastered LP tracks
            val silenceBands = listOf(0.545f..0.560f, 0.695f..0.710f, 0.842f..0.856f)
            val grooveCount = 148
            for (i in 0 until grooveCount) {
                val frac = 0.415f + (i.toFloat() / grooveCount) * 0.548f
                val r = radius * frac
                val inSilenceBand = silenceBands.any { frac in it }
                if (inSilenceBand) {
                    // Glossy dark un-modulated band between tracks
                    troughPaint.color = android.graphics.Color.argb(120, 4, 5, 8)
                    c.drawCircle(cx, cy, r, troughPaint)
                } else {
                    // Dark physical groove trough
                    val troughAlpha = 48 + rng.nextInt(42)
                    troughPaint.color = android.graphics.Color.argb(troughAlpha, 0, 0, 0)
                    c.drawCircle(cx, cy, r - 0.85f, troughPaint)

                    // Crisp micro-groove light ridge
                    val modulation = (sin(i * 0.55) * 0.5 + 0.5).toFloat()
                    val ridgeAlpha = (10 + rng.nextInt(15) + (modulation * 12f).toInt()).coerceAtMost(42)
                    ridgePaint.color = android.graphics.Color.argb(ridgeAlpha, 238, 242, 255)
                    ridgePaint.strokeWidth = 0.85f + (modulation * 0.35f)
                    c.drawCircle(cx, cy, r, ridgePaint)
                }
            }

            // Subtle glossy sheen ring along each inter-track silence band edge
            ridgePaint.strokeWidth = 1.4f
            for (band in silenceBands) {
                ridgePaint.color = android.graphics.Color.argb(24, 255, 255, 255)
                c.drawCircle(cx, cy, radius * band.start, ridgePaint)
                ridgePaint.color = android.graphics.Color.argb(18, 255, 255, 255)
                c.drawCircle(cx, cy, radius * band.endInclusive, ridgePaint)
            }

            // 3. Organic micro-groove specular arcs (makes rotation unmistakably physical)
            val arcRect = RectF()
            for (k in 0 until 44) {
                val r = radius * (0.42f + rng.nextFloat() * 0.53f)
                arcRect.set(cx - r, cy - r, cx + r, cy + r)
                val startDeg = rng.nextFloat() * 360f
                val sweepDeg = 8f + rng.nextFloat() * 20f
                ridgePaint.color = android.graphics.Color.argb(12 + rng.nextInt(18), 255, 255, 255)
                ridgePaint.strokeWidth = 1.0f
                c.drawArc(arcRect, startDeg, sweepDeg, false, ridgePaint)
            }

            // 4. Subtle analog PVC micro-grain specks
            val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (g in 0 until 380) {
                val a = rng.nextDouble() * Math.PI * 2.0
                val rr = radius * (0.40f + rng.nextFloat() * 0.56f)
                val gx = cx + (cos(a) * rr).toFloat()
                val gy = cy + (sin(a) * rr).toFloat()
                grainPaint.color = android.graphics.Color.argb(6 + rng.nextInt(12), 255, 255, 255)
                c.drawCircle(gx, gy, 0.65f + rng.nextFloat() * 0.5f, grainPaint)
            }

            // 5. Glossy dead-wax run-out zone + locked run-out groove
            ridgePaint.color = android.graphics.Color.argb(34, 255, 255, 255)
            ridgePaint.strokeWidth = 2.2f
            c.drawCircle(cx, cy, radius * 0.405f, ridgePaint)
            ridgePaint.color = android.graphics.Color.argb(24, 255, 255, 255)
            ridgePaint.strokeWidth = 1.1f
            c.drawCircle(cx, cy, radius * 0.376f, ridgePaint)

            // 6. Thick 180g beveled outer PVC lip (outer rim catchlight + inner lead-in bevel)
            ridgePaint.color = android.graphics.Color.argb(64, 255, 255, 255)
            ridgePaint.strokeWidth = 2.2f
            c.drawCircle(cx, cy, radius - 1.3f, ridgePaint)
            troughPaint.color = android.graphics.Color.argb(150, 0, 0, 0)
            troughPaint.strokeWidth = 2.6f
            c.drawCircle(cx, cy, radius - 3.8f, troughPaint)
            ridgePaint.color = android.graphics.Color.argb(26, 255, 255, 255)
            ridgePaint.strokeWidth = 1.2f
            c.drawCircle(cx, cy, radius * 0.968f, ridgePaint)

            val img = bmp.asImageBitmap()
            cachedVinylBitmap = img
            return img
        }
    }
}

private val PRIMARY_CONE_ANGLES = floatArrayOf(-38f, 142f)
private val WRAP_CONE_ANGLES = floatArrayOf(-12f, 168f)
private val STROKE_LABEL_OUTER = Stroke(width = 2.0f)
private val STROKE_LABEL_PRESS = Stroke(width = 1.9f)
private val STROKE_STAMPER_DARK = Stroke(width = 1.3f)
private val STROKE_STAMPER_LIGHT = Stroke(width = 0.9f)
private val STROKE_SPINDLE_RIM = Stroke(width = 1.6f)
private val VINCHORD_ACCENT_RED = Color(0xFFD93B48)
private val SPINDLE_HOLE_COLOR = Color(0xFF0A0B0E)

/**
 * Photorealistic floating vinyl record shared across Interactive Onboarding AND Regular Splash.
 * Value-based overload kept source-compatible for simple call sites.
 */
@Composable
fun PhotorealisticFloatingVinyl(
    rotationDeg: Float,
    centerLabelColor: Color,
    liftFraction: Float,
    isLightSurface: Boolean,
    modifier: Modifier = Modifier
) {
    PhotorealisticFloatingVinyl(
        rotationDegProvider = { rotationDeg },
        centerLabelColorProvider = { centerLabelColor },
        liftFractionProvider = { liftFraction },
        isLightSurface = isLightSurface,
        modifier = modifier
    )
}

/**
 * Zero-recomposition Draw-phase floating vinyl record: reads rotation, center label tint, and
 * tabletop lift exclusively inside Canvas draw scope for rock-solid 120 Hz fluidity and minimal
 * battery draw during drags, flicks, and continuous ambient spin.
 */
@Composable
fun PhotorealisticFloatingVinyl(
    rotationDegProvider: () -> Float,
    centerLabelColorProvider: () -> Color,
    liftFractionProvider: () -> Float,
    isLightSurface: Boolean,
    modifier: Modifier = Modifier
) {
    val vinylTexture = remember { VinylDiscBitmapCache.getOrCreateVinylTexture(840) }

    Canvas(modifier = modifier) {
        val rotationDeg = rotationDegProvider()
        val centerLabelColor = centerLabelColorProvider()
        val liftFraction = liftFractionProvider().coerceIn(0f, 1.2f)

        val diameter = size.minDimension
        val radius = diameter * 0.49f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val center = Offset(cx, cy)

        // 1. Two-layer physical tabletop shadow:
        //    (a) Wide ambient floating shadow that expands & softens as the disc slides/lifts
        val ambOffsetY = (14f + liftFraction * 22f) * density
        val ambRadius = radius * (1.07f + liftFraction * 0.08f)
        val ambAlpha = if (isLightSurface) 0.24f else 0.54f
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to Color.Black.copy(alpha = ambAlpha),
                0.60f to Color.Black.copy(alpha = ambAlpha * 0.46f),
                0.86f to Color.Black.copy(alpha = ambAlpha * 0.12f),
                1.0f to Color.Transparent,
                center = Offset(cx, cy + ambOffsetY),
                radius = ambRadius
            ),
            radius = ambRadius,
            center = Offset(cx, cy + ambOffsetY)
        )

        //    (b) Tight contact shadow right beneath the vinyl's edge for grounded tabletop physicality
        val conOffsetY = (4f + liftFraction * 8f) * density
        val conRadius = radius * (1.015f + liftFraction * 0.015f)
        val conAlpha = (if (isLightSurface) 0.30f else 0.68f) * (1f - liftFraction * 0.30f)
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to Color.Black.copy(alpha = conAlpha),
                0.76f to Color.Black.copy(alpha = conAlpha * 0.60f),
                1.0f to Color.Transparent,
                center = Offset(cx, cy + conOffsetY),
                radius = conRadius
            ),
            radius = conRadius,
            center = Offset(cx, cy + conOffsetY)
        )

        // 2. Rotating offscreen 12" LP micro-grooved vinyl texture + color-matched matte paper label
        val dstSize = diameter.roundToInt().coerceAtLeast(1)
        val dstLeft = ((size.width - dstSize) * 0.5f).roundToInt()
        val dstTop = ((size.height - dstSize) * 0.5f).roundToInt()

        rotate(degrees = rotationDeg, pivot = center) {
            drawImage(
                image = vinylTexture,
                dstOffset = IntOffset(dstLeft, dstTop),
                dstSize = IntSize(dstSize, dstSize)
            )

            // Color-matched matte paper center label
            val labelR = radius * 0.342f
            val isLightLabel = centerLabelColor.luminance() > 0.55f
            val hiCol = Color(
                red = (centerLabelColor.red + 0.08f).coerceAtMost(1f),
                green = (centerLabelColor.green + 0.08f).coerceAtMost(1f),
                blue = (centerLabelColor.blue + 0.08f).coerceAtMost(1f),
                alpha = 1f
            )
            val loCol = Color(
                red = (centerLabelColor.red - 0.12f).coerceAtLeast(0f),
                green = (centerLabelColor.green - 0.12f).coerceAtLeast(0f),
                blue = (centerLabelColor.blue - 0.12f).coerceAtLeast(0f),
                alpha = 1f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to hiCol,
                    0.55f to centerLabelColor,
                    1.0f to loCol,
                    center = Offset(cx - labelR * 0.22f, cy - labelR * 0.22f),
                    radius = labelR * 1.18f
                ),
                radius = labelR,
                center = center
            )

            // Crisp recessed paper edge ring around the label
            drawCircle(
                color = Color.Black.copy(alpha = 0.28f),
                radius = labelR,
                center = center,
                style = STROKE_LABEL_OUTER
            )

            // Crisp paper press ring
            drawCircle(
                color = if (isLightLabel) VINCHORD_ACCENT_RED.copy(alpha = 0.56f) else Color.White.copy(alpha = 0.34f),
                radius = labelR * 0.86f,
                center = center,
                style = STROKE_LABEL_PRESS
            )

            // Subtle stamper press indentation ring on the paper label
            drawCircle(
                color = Color.Black.copy(alpha = 0.14f),
                radius = labelR * 0.54f,
                center = center,
                style = STROKE_STAMPER_DARK
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = labelR * 0.525f,
                center = center,
                style = STROKE_STAMPER_LIGHT
            )

            // Registration notch (rotates cleanly with disc axis)
            val notchW = labelR * 0.085f
            val notchH = labelR * 0.21f
            drawRoundRect(
                color = if (isLightLabel) VINCHORD_ACCENT_RED else Color.White.copy(alpha = 0.88f),
                topLeft = Offset(cx - notchW * 0.5f, cy - labelR * 0.74f),
                size = Size(notchW, notchH),
                cornerRadius = CornerRadius(notchW * 0.5f, notchW * 0.5f)
            )

            // Brushed metal spindle collar + center spindle hole
            drawCircle(color = Color.Black.copy(alpha = 0.42f), radius = radius * 0.058f, center = center)
            drawCircle(color = SPINDLE_HOLE_COLOR, radius = radius * 0.041f, center = center)
            drawCircle(
                color = Color.White.copy(alpha = 0.36f),
                radius = radius * 0.041f,
                center = center,
                style = STROKE_SPINDLE_RIM
            )
        }

        // 3. Physically-fixed dual anisotropic vinyl specular light cones (stay locked to room lighting!)
        for (i in PRIMARY_CONE_ANGLES.indices) {
            rotate(degrees = PRIMARY_CONE_ANGLES[i], pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.06f to Color.White.copy(alpha = 0.16f),
                        0.12f to Color.White.copy(alpha = 0.06f),
                        0.19f to Color.Transparent,
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = 68f,
                    useCenter = true,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2f, radius * 2f)
                )
            }
        }
        // Soft secondary wrap-around sheen for realistic PVC curvature
        for (i in WRAP_CONE_ANGLES.indices) {
            rotate(degrees = WRAP_CONE_ANGLES[i], pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.09f to Color.White.copy(alpha = 0.06f),
                        0.18f to Color.Transparent,
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = 64f,
                    useCenter = true,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2f, radius * 2f)
                )
            }
        }
    }
}
