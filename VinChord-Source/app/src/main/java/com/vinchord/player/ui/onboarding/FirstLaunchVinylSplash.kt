package com.vinchord.player.ui.onboarding

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.PorterDuff
import android.graphics.Rect as AndroidRect
import android.graphics.RectF as AndroidRectF
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.SatoshiFontFamily
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private object FirstLaunchSplashSpec {
    // Master timeline (ms)
    const val TOTAL_DURATION_MS = 6600f
    const val FIRST_POP_START_MS = 140f
    const val FIRST_POP_DURATION_MS = 340f
    const val POP_START_MS = 1100f
    const val POP_STAGGER_MS = 100f
    const val POP_DURATION_MS = 300f

    const val SLEEVE_REVEAL_START_MS = 2750f
    const val SLEEVE_REVEAL_DURATION_MS = 380f
    const val SLEEVE_INITIAL_SCALE = 0.80f
    const val SLEEVE_REST_Y_FRAC = 0.76f
    const val SLEEVE_FINAL_Y_FRAC = 0.45f
    const val SLEEVE_WIDTH_FRAC = 0.34f
    const val SLEEVE_ASPECT = 0.96f
    const val SLEEVE_CORNER_FRAC = 0.08f
    const val SLEEVE_NOTCH_RADIUS_FRAC = 0.135f

    const val PULL_START_MS = 3600f
    const val PULL_STAGGER_MS = 45f
    const val PULL_DURATION_MS = 520f
    const val ENTRY_IMPACT_PROGRESS = 0.80f
    const val IMPACT_DECAY_MS = 240f
    const val FINAL_PULSE_MS = 420f

    const val SLEEVE_RISE_START_MS = 5200f
    const val SLEEVE_RISE_DURATION_MS = 680f
    const val WORDMARK_START_MS = 5450f
    const val WORDMARK_DURATION_MS = 420f
    const val EXIT_FADE_START_MS = 6200f
    const val EXIT_FADE_DURATION_MS = 300f

    // Vinyl appearance & motion
    const val SPIN_DEG_PER_SEC = 0f
    const val GROOVE_RING_COUNT = 24
    const val MOTION_BLUR_GHOSTS = 4
    const val GHOST_LAG_STEP = 0.052f
    const val TARGET_DIAMETER_SLEEVE_RATIO = 0.86f

    // Sleeve bounce impulses
    const val SQUASH_X_IMPULSE = 0.040f
    const val SQUASH_Y_IMPULSE = -0.050f
    const val SQUASH_X_MAX = 0.11f
    const val SQUASH_Y_MIN = -0.11f
    const val DIP_Y_DP = 4f
    const val FINAL_PULSE_SCALE = 0.075f

    // Easings
    val EASING_SLEEVE_REVEAL = CubicBezierEasing(0.16f, 0.88f, 0.28f, 1.0f)
    val EASING_SLEEVE_RISE = CubicBezierEasing(0.32f, 0.0f, 0.18f, 1.0f)
    val EASING_WORDMARK = CubicBezierEasing(0.20f, 0.85f, 0.30f, 1.0f)

    // Colors
    val BG_BLACK = Color(0xFF000000)
    val SLEEVE_FRONT = Color(0xFFF2EFE9)
    val SLEEVE_BACK = Color(0xFFD2CDC4)
    val SLEEVE_POCKET = Color(0xFF141414)
    val SLEEVE_RIM = Color(0xFFB5B0A6)
    val VINYL_BASE = Color(0xFF101012)
    val VINYL_INNER = Color(0xFF18181B)

    val LABEL_PALETTE = listOf(
        Color(0xFFDA603A), // Terracotta
        Color(0xFFE8B83E), // Mustard
        Color(0xFF609E7C), // Archival Sage
        Color(0xFF5286BC), // Cobalt Slate
        Color(0xFFC63842), // Crimson
        Color(0xFFE8E0CE), // Warm Cream
        Color(0xFFE08030), // Tangerine
        Color(0xFF8EA448), // Vintage Olive
        Color(0xFFB25E94), // Dusty Magenta
        Color(0xFF429C9A), // Petrol Teal
        Color(0xFFDA9C62), // Ochre Sand
        Color(0xFFA8483E), // Rust Clay
        Color(0xFF707CB6), // Periwinkle
        Color(0xFFD64E56)  // Coral Red
    )
}

private data class CollageVinylSpec(
    val xFrac: Float,
    val yFrac: Float,
    val diameterFrac: Float,
    val maxDepthSoftness: Float,
    val initialPhaseDeg: Float
)

private val COLLAGE_VINYLS = listOf(
    CollageVinylSpec(0.38f, 0.13f, 0.28f, 0.55f, 12f),
    CollageVinylSpec(0.66f, 0.17f, 0.30f, 0.48f, 48f),
    CollageVinylSpec(0.22f, 0.23f, 0.32f, 0.42f, 92f),
    CollageVinylSpec(0.50f, 0.24f, 0.34f, 0.36f, 134f),
    CollageVinylSpec(0.80f, 0.29f, 0.36f, 0.30f, 176f),
    CollageVinylSpec(0.16f, 0.34f, 0.38f, 0.24f, 218f),
    CollageVinylSpec(0.60f, 0.34f, 0.40f, 0.18f, 255f),
    CollageVinylSpec(0.36f, 0.37f, 0.41f, 0.14f, 298f),
    CollageVinylSpec(0.82f, 0.43f, 0.43f, 0.10f, 332f),
    CollageVinylSpec(0.18f, 0.45f, 0.44f, 0.08f, 19f),
    CollageVinylSpec(0.54f, 0.44f, 0.46f, 0.05f, 64f),
    CollageVinylSpec(0.33f, 0.49f, 0.47f, 0.02f, 118f),
    CollageVinylSpec(0.68f, 0.51f, 0.49f, 0.00f, 162f),
    CollageVinylSpec(0.50f, 0.56f, 0.52f, 0.00f, 210f)
)

private data class SleeveKinematics(
    val alpha: Float,
    val centerY: Float,
    val scaleX: Float,
    val scaleY: Float
)

private fun springOvershoot(t: Float): Float {
    if (t <= 0f) return 0f
    if (t >= 1f) return 1f
    return (1f - exp(-6.4f * t) * cos(t * 2.5f * PI.toFloat())).coerceAtLeast(0f)
}

private fun computeSleeveKinematics(
    timeMs: Float,
    screenH: Float,
    dipYPx: Float
): SleeveKinematics {
    val appearRaw = ((timeMs - FirstLaunchSplashSpec.SLEEVE_REVEAL_START_MS) /
        FirstLaunchSplashSpec.SLEEVE_REVEAL_DURATION_MS).coerceIn(0f, 1f)
    val appear = FirstLaunchSplashSpec.EASING_SLEEVE_REVEAL.transform(appearRaw)
    val baseScale = FirstLaunchSplashSpec.SLEEVE_INITIAL_SCALE +
        (1f - FirstLaunchSplashSpec.SLEEVE_INITIAL_SCALE) * appear

    var squashX = 0f
    var squashY = 0f
    var dipY = 0f
    var finalPulse = 0f

    val count = COLLAGE_VINYLS.size
    for (i in 0 until count) {
        val order = (count - 1) - i
        val startT = FirstLaunchSplashSpec.PULL_START_MS + order * FirstLaunchSplashSpec.PULL_STAGGER_MS
        val enterT = startT + FirstLaunchSplashSpec.PULL_DURATION_MS * FirstLaunchSplashSpec.ENTRY_IMPACT_PROGRESS
        val dt = timeMs - enterT
        if (dt in 0f..FirstLaunchSplashSpec.IMPACT_DECAY_MS) {
            val p = dt / FirstLaunchSplashSpec.IMPACT_DECAY_MS
            val imp = sin(p * PI.toFloat()) * exp(-3.0f * p)
            squashX += FirstLaunchSplashSpec.SQUASH_X_IMPULSE * imp
            squashY += FirstLaunchSplashSpec.SQUASH_Y_IMPULSE * imp
            dipY += dipYPx * imp
        }
        if (i == 0 && dt in 0f..FirstLaunchSplashSpec.FINAL_PULSE_MS) {
            val p = dt / FirstLaunchSplashSpec.FINAL_PULSE_MS
            finalPulse = FirstLaunchSplashSpec.FINAL_PULSE_SCALE *
                sin(p * PI.toFloat()) * exp(-2.4f * p)
        }
    }

    val riseRaw = ((timeMs - FirstLaunchSplashSpec.SLEEVE_RISE_START_MS) /
        FirstLaunchSplashSpec.SLEEVE_RISE_DURATION_MS).coerceIn(0f, 1f)
    val rise = FirstLaunchSplashSpec.EASING_SLEEVE_RISE.transform(riseRaw)
    val yFrac = FirstLaunchSplashSpec.SLEEVE_REST_Y_FRAC +
        (FirstLaunchSplashSpec.SLEEVE_FINAL_Y_FRAC - FirstLaunchSplashSpec.SLEEVE_REST_Y_FRAC) * rise

    return SleeveKinematics(
        alpha = appear,
        centerY = screenH * yFrac + dipY,
        scaleX = baseScale + finalPulse + min(squashX, FirstLaunchSplashSpec.SQUASH_X_MAX),
        scaleY = baseScale + finalPulse + squashY.coerceAtLeast(FirstLaunchSplashSpec.SQUASH_Y_MIN)
    )
}

@Composable
fun FirstLaunchVinylSplash(
    reducedMotion: Boolean,
    allowBackDismiss: Boolean = false,
    onFinished: () -> Unit
) {
    BackHandler(enabled = allowBackDismiss) { onFinished() }
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    val elapsedMs = remember { mutableFloatStateOf(0f) }
    val splashContext = LocalContext.current
    val bootOrder = remember { (0 until 14).shuffled() }
    val bootDrawablesState = remember { mutableStateOf<List<Drawable?>>(List(14) { null }) }
    val labelBitmaps = remember { List(14) { Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888) } }
    val labelCanvases = remember(labelBitmaps) { labelBitmaps.map { AndroidCanvas(it) } }
    val labelSrcRect = remember { AndroidRect(0, 0, 96, 96) }
    val labelDstRectF = remember { AndroidRectF() }
    val labelBitmapPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG).apply {
            isFilterBitmap = true
            isDither = true
        }
    }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            bootOrder.map { assetIdx ->
                val assetPath = "boot_labels/boot_label_%02d.webp".format(assetIdx)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val src = ImageDecoder.createSource(splashContext.assets, assetPath)
                        val dr = ImageDecoder.decodeDrawable(src)
                        dr.setBounds(0, 0, 96, 96)
                        if (dr is AnimatedImageDrawable) {
                            dr.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                        }
                        dr
                    } else {
                        splashContext.assets.open(assetPath).use { stream ->
                            val bmp = BitmapFactory.decodeStream(stream)
                            if (bmp != null) {
                                BitmapDrawable(splashContext.resources, bmp).apply {
                                    setBounds(0, 0, 96, 96)
                                }
                            } else null
                        }
                    }
                }.getOrNull()
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            loaded.forEach { dr ->
                if (dr is AnimatedImageDrawable) dr.start()
            }
        }
        bootDrawablesState.value = loaded
    }

    DisposableEffect(Unit) {
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                bootDrawablesState.value.forEach { dr ->
                    if (dr is AnimatedImageDrawable) dr.stop()
                }
            }
            labelBitmaps.forEach { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }
    val powerPolicy = LocalPowerRenderPolicy.current
    val minFrameStepNanos = if (powerPolicy.discSpinMaxFps <= 30) 1_000_000_000L / 30L else 0L

    LaunchedEffect(reducedMotion, minFrameStepNanos) {
        if (reducedMotion) {
            elapsedMs.floatValue = 5900f
            delay(1100L)
            onFinished()
            return@LaunchedEffect
        }
        // Two warm-up frames for cold-start shader stability
        withFrameNanos { }
        withFrameNanos { }

        val startNanos = withFrameNanos { it }
        var lastEmitNanos = 0L
        var lastHapticOrder = -1
        val count = COLLAGE_VINYLS.size

        while (true) {
            val now = withFrameNanos { it }
            if (lastEmitNanos != 0L && (now - lastEmitNanos) < minFrameStepNanos) continue
            lastEmitNanos = now
            val ms = ((now - startNanos) / 1_000_000f)
            elapsedMs.floatValue = ms

            if (hapticsEnabled) {
                for (order in 0 until count) {
                    val enterT = FirstLaunchSplashSpec.PULL_START_MS +
                        order * FirstLaunchSplashSpec.PULL_STAGGER_MS +
                        FirstLaunchSplashSpec.PULL_DURATION_MS * FirstLaunchSplashSpec.ENTRY_IMPACT_PROGRESS
                    if (ms >= enterT && order > lastHapticOrder) {
                        lastHapticOrder = order
                        if (order == count - 1) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        } else if (order % 2 == 0) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                }
            }

            if (ms >= FirstLaunchSplashSpec.TOTAL_DURATION_MS) {
                break
            }
        }
        onFinished()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(FirstLaunchSplashSpec.BG_BLACK)
            .graphicsLayer {
                val exitRaw = ((elapsedMs.floatValue - FirstLaunchSplashSpec.EXIT_FADE_START_MS) /
                    FirstLaunchSplashSpec.EXIT_FADE_DURATION_MS).coerceIn(0f, 1f)
                alpha = 1f - exitRaw
            }
    ) {
        val density = LocalDensity.current
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        val dipYPx = with(density) { FirstLaunchSplashSpec.DIP_Y_DP.dp.toPx() }

        val sleeveWidthDp = maxWidth * FirstLaunchSplashSpec.SLEEVE_WIDTH_FRAC
        val sleeveHeightDp = sleeveWidthDp * FirstLaunchSplashSpec.SLEEVE_ASPECT
        val sleeveWidthPx = with(density) { sleeveWidthDp.toPx() }
        val sleeveHeightPx = with(density) { sleeveHeightDp.toPx() }

        // Pre-allocated reusable clip path, groove radius fractions & sheen brush stops (zero per-frame alloc)
        val labelClipPath = remember { Path() }
        val grooveFracs = remember {
            FloatArray(FirstLaunchSplashSpec.GROOVE_RING_COUNT) { idx ->
                0.40f + (idx.toFloat() / (FirstLaunchSplashSpec.GROOVE_RING_COUNT - 1)) * 0.55f
            }
        }
        val sheenStops = remember {
            arrayOf(
                0.00f to Color.Transparent,
                0.08f to Color.White.copy(alpha = 0.16f),
                0.16f to Color.Transparent,
                0.50f to Color.Transparent,
                0.58f to Color.White.copy(alpha = 0.13f),
                0.66f to Color.Transparent,
                1.00f to Color.Transparent
            )
        }

        // LAYER 1: Sleeve Back Panel (behind the vinyl records)
        Canvas(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(sleeveWidthDp, sleeveHeightDp)
                .graphicsLayer {
                    val kin = computeSleeveKinematics(elapsedMs.floatValue, screenH, dipYPx)
                    alpha = kin.alpha
                    scaleX = kin.scaleX
                    scaleY = kin.scaleY
                    translationY = kin.centerY - sleeveHeightPx / 2f
                }
        ) {
            val cr = min(size.width, size.height) * FirstLaunchSplashSpec.SLEEVE_CORNER_FRAC
            val lipRise = 4.dp.toPx()
            drawRoundRect(
                color = FirstLaunchSplashSpec.SLEEVE_BACK,
                topLeft = Offset(0f, -lipRise),
                size = Size(size.width, size.height + lipRise),
                cornerRadius = CornerRadius(cr, cr)
            )
            drawRoundRect(
                color = FirstLaunchSplashSpec.SLEEVE_POCKET,
                topLeft = Offset(4.dp.toPx(), 0f),
                size = Size(size.width - 8.dp.toPx(), 22.dp.toPx()),
                cornerRadius = CornerRadius(cr * 0.6f, cr * 0.6f)
            )
        }

        // LAYER 2: Scattered Full-Screen Vinyl Collage + Converging Motion-Blur Vortex
        Canvas(modifier = Modifier.fillMaxSize()) {
            val t = elapsedMs.floatValue
            val kin = computeSleeveKinematics(t, screenH, dipYPx)
            val sleeveCx = screenW * 0.5f
            val clipBottom = if (kin.alpha > 0.05f) {
                kin.centerY + (sleeveHeightPx * kin.scaleY) * 0.42f
            } else {
                screenH
            }

            clipRect(left = 0f, top = 0f, right = screenW, bottom = clipBottom) {
                val count = COLLAGE_VINYLS.size
                val targetDiam = sleeveWidthPx * FirstLaunchSplashSpec.TARGET_DIAMETER_SLEEVE_RATIO
                val targetY = kin.centerY + (sleeveHeightPx * kin.scaleY) * 0.08f

                for (i in 0 until count) {
                    val spec = COLLAGE_VINYLS[i]
                    val restX = screenW * spec.xFrac
                    val restY = screenH * spec.yFrac
                    val restDiam = screenW * spec.diameterFrac

                    val popScale: Float
                    val popAlpha: Float
                    if (i == 0) {
                        if (t < FirstLaunchSplashSpec.FIRST_POP_START_MS) continue
                        val pt0 = ((t - FirstLaunchSplashSpec.FIRST_POP_START_MS) /
                            FirstLaunchSplashSpec.FIRST_POP_DURATION_MS).coerceIn(0f, 1f)
                        popScale = springOvershoot(pt0)
                        popAlpha = (pt0 * 3.2f).coerceIn(0f, 1f)
                    } else {
                        val popStart = FirstLaunchSplashSpec.POP_START_MS +
                            (i - 1) * FirstLaunchSplashSpec.POP_STAGGER_MS
                        if (t < popStart) continue
                        val pt = ((t - popStart) / FirstLaunchSplashSpec.POP_DURATION_MS).coerceIn(0f, 1f)
                        popScale = springOvershoot(pt)
                        popAlpha = (pt * 3.5f).coerceIn(0f, 1f)
                    }

                    val order = (count - 1) - i
                    val pullStart = FirstLaunchSplashSpec.PULL_START_MS +
                        order * FirstLaunchSplashSpec.PULL_STAGGER_MS
                    val pullP = ((t - pullStart) / FirstLaunchSplashSpec.PULL_DURATION_MS).coerceIn(0f, 1f)
                    if (pullP >= 1f) continue

                    // Dynamic rack-focus depth softening: crisp while newest, softly recedes as newer discs pop in
                    val newerProgress = if (i < count - 1) {
                        val nextStart = FirstLaunchSplashSpec.POP_START_MS + i * FirstLaunchSplashSpec.POP_STAGGER_MS
                        ((t - nextStart) / 650f).coerceIn(0f, 1f)
                    } else 0f
                    val depthSoftness = spec.maxDepthSoftness * newerProgress

                    val easedX = pullP.pow(1.85f)
                    val easedY = pullP.pow(2.9f)
                    val curX = restX + (sleeveCx - restX) * easedX
                    val curY = restY + (targetY - restY) * easedY
                    val curDiam = (restDiam + (targetDiam - restDiam) * pullP.pow(1.5f)) * popScale

                    val speed = hypot(
                        1.85f * pullP.pow(0.85f) * (sleeveCx - restX),
                        2.9f * pullP.pow(1.9f) * (targetY - restY)
                    )
                    val labelColor = FirstLaunchSplashSpec.LABEL_PALETTE[i % FirstLaunchSplashSpec.LABEL_PALETTE.size]

                    // Soft layered drop shadow for 3D collage depth while resting
                    if (pullP < 0.22f && curDiam > 12f) {
                        val shAlpha = (1f - pullP / 0.22f) * popAlpha * 0.55f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.Black.copy(alpha = shAlpha), Color.Transparent),
                                center = Offset(curX, curY + curDiam * 0.05f),
                                radius = curDiam * 0.60f
                            ),
                            radius = curDiam * 0.60f,
                            center = Offset(curX, curY + curDiam * 0.05f)
                        )
                    }

                    // Heavy directional motion-blur ghosts trailing along converging pull curve
                    if (pullP > 0.06f && speed > 28f) {
                        val velFactor = (speed / 240f).coerceIn(0f, 1f)
                        for (g in FirstLaunchSplashSpec.MOTION_BLUR_GHOSTS downTo 1) {
                            val lagP = (pullP - g * FirstLaunchSplashSpec.GHOST_LAG_STEP).coerceAtLeast(0f)
                            val gx = restX + (sleeveCx - restX) * lagP.pow(1.85f)
                            val gy = restY + (targetY - restY) * lagP.pow(2.9f)
                            val gDiam = (restDiam + (targetDiam - restDiam) * lagP.pow(1.5f)) * popScale
                            val gAlpha = (0.34f - g * 0.068f) * velFactor * popAlpha
                            if (gAlpha > 0.015f && gDiam > 12f) {
                                drawProceduralVinyl(
                                    center = Offset(gx, gy),
                                    radius = gDiam / 2f,
                                    labelColor = labelColor,
                                    spinDeg = 0f,
                                    alpha = gAlpha,
                                    depthSoftness = (depthSoftness + 0.35f).coerceAtMost(0.85f),
                                    grooveFracs = grooveFracs,
                                    sheenStops = sheenStops,
                                    isGhost = true
                                )
                            }
                        }
                    }

                    if (curDiam > 12f) {
                        val labelDr = bootDrawablesState.value.getOrNull(i)
                        drawProceduralVinyl(
                            center = Offset(curX, curY),
                            radius = curDiam / 2f,
                            labelColor = labelColor,
                            spinDeg = 0f,
                            alpha = popAlpha * (1f - depthSoftness * 0.22f),
                            depthSoftness = depthSoftness,
                            grooveFracs = grooveFracs,
                            sheenStops = sheenStops,
                            isGhost = false,
                            labelDrawable = labelDr,
                            reusableClipPath = labelClipPath,
                            scratchBitmap = labelBitmaps.getOrNull(i),
                            scratchCanvas = labelCanvases.getOrNull(i),
                            labelSrcRect = labelSrcRect,
                            labelDstRectF = labelDstRectF,
                            labelPaint = labelBitmapPaint
                        )
                    }
                }
            }
        }

        // LAYER 3: Sleeve Front Panel (records slide BEHIND this into the pocket)
        Canvas(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(sleeveWidthDp, sleeveHeightDp)
                .graphicsLayer {
                    val kin = computeSleeveKinematics(elapsedMs.floatValue, screenH, dipYPx)
                    alpha = kin.alpha
                    scaleX = kin.scaleX
                    scaleY = kin.scaleY
                    translationY = kin.centerY - sleeveHeightPx / 2f
                    compositingStrategy = CompositingStrategy.Offscreen
                }
        ) {
            val cr = min(size.width, size.height) * FirstLaunchSplashSpec.SLEEVE_CORNER_FRAC
            val notchR = size.width * FirstLaunchSplashSpec.SLEEVE_NOTCH_RADIUS_FRAC
            val cx = size.width / 2f

            // Clean opaque off-white archival sleeve front
            drawRoundRect(
                color = FirstLaunchSplashSpec.SLEEVE_FRONT,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(cr, cr)
            )
            // Subtle paper edge highlight & border
            drawRoundRect(
                color = FirstLaunchSplashSpec.SLEEVE_RIM.copy(alpha = 0.45f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(cr, cr),
                style = Stroke(width = 1.dp.toPx())
            )
            // Semicircular thumb-notch cut out of top edge
            drawCircle(
                color = Color.Transparent,
                radius = notchR,
                center = Offset(cx, 0f),
                blendMode = BlendMode.Clear
            )
            // Subtle rim arc on the thumb-notch
            drawArc(
                color = FirstLaunchSplashSpec.SLEEVE_RIM.copy(alpha = 0.65f),
                startAngle = 8f,
                sweepAngle = 164f,
                useCenter = false,
                topLeft = Offset(cx - notchR, -notchR),
                size = Size(notchR * 2f, notchR * 2f),
                style = Stroke(width = 1.2.dp.toPx())
            )
        }

        // LAYER 4: Subtle "VINCHORD" wordmark during final centered hold
        Text(
            text = "VINCHORD",
            fontFamily = SatoshiFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            letterSpacing = 6.sp,
            color = FirstLaunchSplashSpec.SLEEVE_FRONT,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    val t = elapsedMs.floatValue
                    val kin = computeSleeveKinematics(t, screenH, dipYPx)
                    val wmRaw = ((t - FirstLaunchSplashSpec.WORDMARK_START_MS) /
                        FirstLaunchSplashSpec.WORDMARK_DURATION_MS).coerceIn(0f, 1f)
                    val wm = FirstLaunchSplashSpec.EASING_WORDMARK.transform(wmRaw)
                    alpha = wm
                    translationY = kin.centerY + sleeveHeightPx / 2f + 26.dp.toPx() + (1f - wm) * 12.dp.toPx()
                }
        )
    }
}

private fun DrawScope.drawProceduralVinyl(
    center: Offset,
    radius: Float,
    labelColor: Color,
    spinDeg: Float,
    alpha: Float,
    depthSoftness: Float,
    grooveFracs: FloatArray,
    sheenStops: Array<Pair<Float, Color>>,
    isGhost: Boolean,
    labelDrawable: Drawable? = null,
    reusableClipPath: Path? = null,
    scratchBitmap: Bitmap? = null,
    scratchCanvas: AndroidCanvas? = null,
    labelSrcRect: AndroidRect? = null,
    labelDstRectF: AndroidRectF? = null,
    labelPaint: AndroidPaint? = null
) {
    if (radius <= 1f) return
    // Subtle outer halo simulating depth-of-field edge bloom on far/softened discs
    if (depthSoftness > 0.08f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    FirstLaunchSplashSpec.VINYL_INNER.copy(alpha = alpha * 0.45f),
                    Color.Transparent
                ),
                center = center,
                radius = radius * (1.03f + depthSoftness * 0.08f)
            ),
            radius = radius * (1.03f + depthSoftness * 0.08f),
            center = center
        )
    }

    // Core black vinyl disc
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                FirstLaunchSplashSpec.VINYL_INNER.copy(alpha = alpha),
                FirstLaunchSplashSpec.VINYL_BASE.copy(alpha = alpha)
            ),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )

    // 24 concentric groove rings (skipped on faint motion-blur ghosts for 120fps headroom)
    if (!isGhost) {
        val grooveBaseAlpha = alpha * (1f - depthSoftness * 0.55f)
        val strokeW = (radius * 0.0085f).coerceAtLeast(0.65f)
        for (idx in grooveFracs.indices) {
            val ringAlpha = if (idx % 3 == 0) 0.075f else 0.040f
            drawCircle(
                color = Color.White.copy(alpha = ringAlpha * grooveBaseAlpha),
                radius = radius * grooveFracs[idx],
                center = center,
                style = Stroke(width = strokeW)
            )
        }

        // Diagonal dual-lobe sweepGradient sheen anchored to studio overhead light
        rotate(degrees = -40f, pivot = center) {
            drawCircle(
                brush = Brush.sweepGradient(colorStops = sheenStops, center = center),
                radius = radius * 0.96f,
                center = center,
                alpha = alpha * (1f - depthSoftness * 0.4f)
            )
        }

        // Crisp outer rim highlight
        drawCircle(
            color = Color.White.copy(alpha = 0.14f * grooveBaseAlpha),
            radius = radius * 0.985f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
    }

    // Stationary center label featuring realistic looping bokeh/music WebP artwork (zero spin)
    val labelR = radius * 0.40f
    if (!isGhost && labelDrawable != null && labelR > 4f) {
        val clipCircle = (reusableClipPath ?: Path()).apply {
            reset()
            addOval(
                androidx.compose.ui.geometry.Rect(
                    left = center.x - labelR,
                    top = center.y - labelR,
                    right = center.x + labelR,
                    bottom = center.y + labelR
                )
            )
        }
        clipPath(clipCircle) {
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                val alphaInt = (alpha.coerceIn(0f, 1f) * 255f).toInt()
                if (scratchBitmap != null && !scratchBitmap.isRecycled && scratchCanvas != null && labelSrcRect != null && labelDstRectF != null && labelPaint != null) {
                    // Render current GIF/WebP frame at exact integer (0,0,96,96) to eliminate HWUI sub-pixel/scale shaking
                    scratchCanvas.drawColor(0, PorterDuff.Mode.CLEAR)
                    labelDrawable.setBounds(0, 0, 96, 96)
                    labelDrawable.alpha = 255
                    labelDrawable.draw(scratchCanvas)
                    // Blit with sub-pixel RectF + GPU bilinear filtering so label stays rock-steady inside the vinyl
                    labelDstRectF.set(center.x - labelR, center.y - labelR, center.x + labelR, center.y + labelR)
                    labelPaint.alpha = alphaInt
                    native.drawBitmap(scratchBitmap, labelSrcRect, labelDstRectF, labelPaint)
                } else {
                    native.save()
                    val scale = (labelR * 2f) / 96f
                    native.translate(center.x - labelR, center.y - labelR)
                    native.scale(scale, scale)
                    labelDrawable.alpha = alphaInt
                    labelDrawable.draw(native)
                    native.restore()
                }
            }
        }
        drawCircle(
            color = Color.White.copy(alpha = 0.22f * alpha),
            radius = labelR,
            center = center,
            style = Stroke(width = 0.85.dp.toPx())
        )
    } else {
        drawCircle(
            color = labelColor.copy(alpha = alpha),
            radius = labelR,
            center = center
        )
    }

    // Dark center spindle hole + micro rim
    val holeR = radius * 0.062f
    drawCircle(
        color = Color.Black.copy(alpha = alpha),
        radius = holeR,
        center = center
    )
    if (!isGhost) {
        drawCircle(
            color = Color.White.copy(alpha = 0.22f * alpha),
            radius = holeR,
            center = center,
            style = Stroke(width = 0.8f)
        )
    }
}
