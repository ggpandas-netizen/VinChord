package com.vinchord.player.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vinchord.player.data.local.DiscMaterial
import com.vinchord.player.ui.components.LocalParallaxTilt
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.VinylIvory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sin

private const val ARM_PARKED_DEG = -4f
private const val ARM_OUTER_GROOVE_DEG = 14f
private const val ARM_INNER_GROOVE_DEG = 38f
private const val SKIP_SETTLE_NANOS = 780_000_000L

private enum class TonearmMode {
    PARKED,
    SKIP_RETRACTING,
    SWINGING_TO_GROOVE,
    LOWERING,
    TRACKING,
    LIFTED_PAUSE
}

/**
 * Open Platter (Pure Spinning Disc) stage:
 * - Full-stage rotating platter honoring the selected [DiscMaterial].
 * - Direct rotary scratch-seek gesture directly on the disc surface (no sleeve gesture conflict).
 * - Physics-accurate, interruptible S-curved tonearm: lifts & returns to its parked rest cradle
 *   whenever the user skips tracks, aborts mid-flight if the user skips again, and only drops
 *   smoothly back onto the groove once skipping stops.
 */
@Composable
internal fun OpenPlatterStage(
    trackId: Long?,
    labelArtworkUri: String,
    playWhenReady: Boolean,
    isScrubbing: Boolean,
    hasActiveTrack: Boolean,
    playbackProgress: Float,
    discMaterial: DiscMaterial,
    reducedMotion: Boolean,
    spin: DiscSpinState,
    onPauseRequested: () -> Unit,
    onPlayRequested: () -> Unit,
    onVinylScrubDeltaMs: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    val latestPlayWhenReady by rememberUpdatedState(playWhenReady)
    val latestProgress by rememberUpdatedState(playbackProgress.coerceIn(0f, 1f))
    val latestHasTrack by rememberUpdatedState(hasActiveTrack)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)

    var isScratching by remember { mutableStateOf(false) }
    val latestScratching by rememberUpdatedState(isScratching)

    LaunchedEffect(isScratching, isScrubbing) {
        spin.frozen = isScratching || isScrubbing
    }
    DisposableEffect(Unit) {
        onDispose { spin.frozen = false }
    }

    // Interruptible tonearm kinematics state
    var armMode by remember {
        mutableStateOf(
            if (hasActiveTrack && playWhenReady) TonearmMode.TRACKING else TonearmMode.PARKED
        )
    }
    var skipSettleUntilNs by remember { mutableLongStateOf(0L) }
    var armAngleDeg by remember {
        mutableFloatStateOf(
            if (hasActiveTrack && playWhenReady) {
                ARM_OUTER_GROOVE_DEG + playbackProgress.coerceIn(0f, 1f) * (ARM_INNER_GROOVE_DEG - ARM_OUTER_GROOVE_DEG)
            } else {
                ARM_PARKED_DEG
            }
        )
    }
    var armAngVelDeg by remember { mutableFloatStateOf(0f) }
    var armLift by remember {
        mutableFloatStateOf(if (hasActiveTrack && playWhenReady) 0f else 1f)
    }

    var initializedTrack by remember { mutableStateOf(false) }
    LaunchedEffect(trackId) {
        if (!initializedTrack) {
            initializedTrack = true
            return@LaunchedEffect
        }
        if (trackId != null) {
            // Immediately lift and retract to cradle, aborting any mid-flight swing or descent!
            armMode = TonearmMode.SKIP_RETRACTING
            skipSettleUntilNs = System.nanoTime() + SKIP_SETTLE_NANOS
        } else {
            armMode = TonearmMode.PARKED
        }
    }

    LaunchedEffect(playWhenReady, hasActiveTrack) {
        if (!hasActiveTrack) {
            armMode = TonearmMode.PARKED
        } else if (!playWhenReady) {
            if (armMode != TonearmMode.SKIP_RETRACTING && armMode != TonearmMode.PARKED) {
                armMode = TonearmMode.LIFTED_PAUSE
            }
        } else {
            if (armMode == TonearmMode.LIFTED_PAUSE || armMode == TonearmMode.PARKED) {
                if (System.nanoTime() >= skipSettleUntilNs) {
                    armMode = TonearmMode.SWINGING_TO_GROOVE
                }
            }
        }
    }

    // 60/120Hz critically-damped spring kinematics loop for tonearm
    LaunchedEffect(Unit) {
        var lastFrameNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                val dt = if (lastFrameNs == 0L) 0.016f else ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastFrameNs = nowNs

                val targetGroove = ARM_OUTER_GROOVE_DEG + latestProgress * (ARM_INNER_GROOVE_DEG - ARM_OUTER_GROOVE_DEG)
                var desiredDeg = targetGroove
                var desiredLift = 0f

                when (armMode) {
                    TonearmMode.SKIP_RETRACTING -> {
                        desiredLift = 1f
                        desiredDeg = ARM_PARKED_DEG
                        if (nowNs >= skipSettleUntilNs) {
                            armMode = if (latestHasTrack && latestPlayWhenReady) {
                                TonearmMode.SWINGING_TO_GROOVE
                            } else {
                                TonearmMode.PARKED
                            }
                        }
                    }
                    TonearmMode.PARKED -> {
                        desiredLift = 1f
                        desiredDeg = ARM_PARKED_DEG
                        if (latestHasTrack && latestPlayWhenReady && nowNs >= skipSettleUntilNs) {
                            armMode = TonearmMode.SWINGING_TO_GROOVE
                        }
                    }
                    TonearmMode.SWINGING_TO_GROOVE -> {
                        desiredLift = 1f
                        desiredDeg = targetGroove
                        if (abs(armAngleDeg - targetGroove) < 1.1f) {
                            armMode = TonearmMode.LOWERING
                        }
                    }
                    TonearmMode.LOWERING -> {
                        desiredLift = 0f
                        desiredDeg = targetGroove
                        if (armLift < 0.03f) {
                            armLift = 0f
                            armMode = TonearmMode.TRACKING
                        }
                    }
                    TonearmMode.LIFTED_PAUSE -> {
                        desiredLift = 0.85f
                        desiredDeg = (targetGroove - 1.2f).coerceAtLeast(ARM_PARKED_DEG)
                    }
                    TonearmMode.TRACKING -> {
                        desiredLift = 0f
                        val sway = if (latestPlayWhenReady && !latestScratching && !latestReducedMotion) {
                            sin(spin.angle * (PI / 180.0)).toFloat() * 0.22f
                        } else 0f
                        desiredDeg = targetGroove + sway
                    }
                }

                if (latestReducedMotion) {
                    armAngleDeg = desiredDeg
                    armAngVelDeg = 0f
                    armLift = desiredLift
                } else {
                    val kAng = if (armMode == TonearmMode.TRACKING && latestScratching) 180f else 64f
                    val dAng = if (armMode == TonearmMode.TRACKING && latestScratching) 24f else 14.5f
                    val accel = (desiredDeg - armAngleDeg) * kAng - armAngVelDeg * dAng
                    armAngVelDeg += accel * dt
                    armAngleDeg += armAngVelDeg * dt

                    val liftSpeed = if (desiredLift > armLift) 14f else 5.8f
                    armLift += (desiredLift - armLift) * (dt * liftSpeed).coerceIn(0f, 1f)
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        // Spinning Platter shifted subtly left to give the S-curved tonearm breathing room on the right
        Box(
            modifier = Modifier
                .fillMaxSize(0.84f)
                .graphicsLayer { translationX = -size.width * 0.055f }
                .clip(CircleShape)
                .background(Color(0xFF16161B))
                .border(1.5.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                .padding(5.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        var prevAngle = atan2(down.position.y - cy, down.position.x - cx)
                        var totalMoved = 0f
                        var scratchAccumDeg = 0f
                        var startedScratch = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            totalMoved += kotlin.math.hypot(dx, dy)

                            if (!startedScratch && totalMoved > 12f) {
                                startedScratch = true
                                isScratching = true
                            }
                            if (startedScratch) {
                                change.consume()
                                val curAngle = atan2(change.position.y - cy, change.position.x - cx)
                                var deltaRad = curAngle - prevAngle
                                if (deltaRad > PI) deltaRad -= (2.0 * PI).toFloat()
                                if (deltaRad < -PI) deltaRad += (2.0 * PI).toFloat()
                                prevAngle = curAngle
                                val deltaDeg = (deltaRad * 180.0 / PI).toFloat()
                                spin.addAngle(deltaDeg)
                                scratchAccumDeg += deltaDeg
                                if (abs(scratchAccumDeg) >= 2.5f) {
                                    onVinylScrubDeltaMs((scratchAccumDeg * 44f).toLong())
                                    scratchAccumDeg = 0f
                                }
                            }
                        }

                        if (startedScratch) {
                            if (abs(scratchAccumDeg) >= 0.5f) {
                                onVinylScrubDeltaMs((scratchAccumDeg * 44f).toLong())
                            }
                            isScratching = false
                        } else if (totalMoved < 12f) {
                            // Clean tap on disc toggles play/pause
                            if (latestPlayWhenReady) onPauseRequested() else onPlayRequested()
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            VinylDiscCanvas(
                labelArtworkUri = labelArtworkUri,
                rotationProvider = { spin.angle },
                discMaterial = discMaterial,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Physics-Accurate S-Curved Tonearm Overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pivotX = size.width * 0.89f
            val pivotY = size.height * 0.17f
            val armLen = size.height * 0.45f
            val bendX = -size.width * 0.082f
            val bendY = size.height * 0.61f

            // Rest cradle clip on right edge
            drawCircle(
                color = Color(0xFF27272F),
                radius = 5.5.dp.toPx(),
                center = Offset(pivotX + 4.dp.toPx(), pivotY + armLen * 0.96f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.24f),
                radius = 5.5.dp.toPx(),
                center = Offset(pivotX + 4.dp.toPx(), pivotY + armLen * 0.96f),
                style = Stroke(width = 1.2.dp.toPx())
            )

            val lift = armLift.coerceIn(0f, 1f)
            val shadowOff = (3.5f + lift * 10.5f).dp.toPx()
            val liftScale = 1f + lift * 0.045f

            val tubePath = Path().apply {
                moveTo(0f, -14.dp.toPx())
                lineTo(0f, armLen)
                cubicTo(0f, armLen + 18.dp.toPx(), bendX * 0.45f, bendY - 6.dp.toPx(), bendX, bendY)
            }

            // 1. Dynamic Drop Shadow (separates cleanly when stylus lifts off wax)
            translate(left = pivotX + shadowOff, top = pivotY + shadowOff) {
                rotate(degrees = armAngleDeg, pivot = Offset.Zero) {
                    drawPath(
                        path = tubePath,
                        color = Color.Black.copy(alpha = (0.46f - lift * 0.20f).coerceIn(0.12f, 0.5f)),
                        style = Stroke(
                            width = (5.5f + lift * 3f).dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }

            // 2. Gimbal Base + Counterweight + S-Curve Chrome Tube + Headshell
            translate(left = pivotX, top = pivotY) {
                drawCircle(color = Color(0xFF22222A), radius = 17.dp.toPx(), center = Offset.Zero)
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f),
                    radius = 17.dp.toPx(),
                    center = Offset.Zero,
                    style = Stroke(width = 1.4.dp.toPx())
                )

                rotate(degrees = armAngleDeg, pivot = Offset.Zero) {
                    scale(scale = liftScale, pivot = Offset.Zero) {
                        // Brushed counterweight
                        drawRoundRect(
                            color = Color(0xFF3F3F4A),
                            topLeft = Offset(-7.dp.toPx(), -30.dp.toPx()),
                            size = Size(14.dp.toPx(), 16.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.24f),
                            topLeft = Offset(-7.dp.toPx(), -30.dp.toPx()),
                            size = Size(14.dp.toPx(), 16.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx())
                        )

                        // S-curved metallic chrome tube
                        drawPath(
                            path = tubePath,
                            color = Color(0xFFE4E4E7),
                            style = Stroke(
                                width = 3.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )

                        // Gimbal cap
                        drawCircle(color = Color(0xFF52525B), radius = 7.dp.toPx(), center = Offset.Zero)
                        drawCircle(color = accent, radius = 3.dp.toPx(), center = Offset.Zero)

                        // Angled Cartridge Headshell + Stylus indicator
                        translate(left = bendX - 2.dp.toPx(), top = bendY + 3.dp.toPx()) {
                            rotate(degrees = 26f, pivot = Offset.Zero) {
                                val engaged = lift < 0.16f
                                drawRoundRect(
                                    color = Color(0xFF18181B),
                                    topLeft = Offset(-6.5.dp.toPx(), -9.dp.toPx()),
                                    size = Size(13.dp.toPx(), 22.dp.toPx()),
                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                )
                                drawRoundRect(
                                    color = if (engaged) accent else Color.White.copy(alpha = 0.45f),
                                    topLeft = Offset(-6.5.dp.toPx(), -9.dp.toPx()),
                                    size = Size(13.dp.toPx(), 22.dp.toPx()),
                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                    style = Stroke(width = 1.5.dp.toPx())
                                )
                                drawCircle(
                                    color = if (engaged) accent else Color(0xFF71717A),
                                    radius = 2.4.dp.toPx(),
                                    center = Offset(0f, 9.dp.toPx())
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Optical CD / MiniDisc Deck stage:
 * - Frosted translucent polycarbonate jewel case with ribbed spine.
 * - Gyroscope/tilt-reactive holographic iridescent rainbow sheen via [LocalParallaxTilt].
 * - Gliding radial optical laser sled tracking [playbackProgress] with glowing red diode.
 * - Slot-eject and spring-insert disc swap animation whenever [trackId] changes.
 */
@Composable
internal fun OpticalDeckStage(
    trackId: Long?,
    labelArtworkUri: String,
    playWhenReady: Boolean,
    playbackProgress: Float,
    discMaterial: DiscMaterial,
    reducedMotion: Boolean,
    spin: DiscSpinState,
    onPauseRequested: () -> Unit,
    onPlayRequested: () -> Unit,
    onVerticalDragDelta: (Float) -> Unit,
    onVerticalDragStopped: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    val parallax = LocalParallaxTilt.current
    val latestPlayWhenReady by rememberUpdatedState(playWhenReady)

    var displayedTrackId by remember { mutableStateOf(trackId) }
    var displayedArtUri by remember { mutableStateOf(labelArtworkUri) }
    val slideOffset = remember { Animatable(0f) }

    LaunchedEffect(trackId, labelArtworkUri) {
        if (trackId != displayedTrackId && !reducedMotion) {
            // Eject current disc out right slot
            slideOffset.animateTo(1.25f, animationSpec = tween(durationMillis = 220))
            displayedTrackId = trackId
            displayedArtUri = labelArtworkUri
            // Insert next disc from left slot with crisp metallic spring bounce
            slideOffset.snapTo(-1.18f)
            slideOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        } else {
            displayedTrackId = trackId
            displayedArtUri = labelArtworkUri
        }
    }

    val artRequest = if (displayedArtUri.isNotBlank()) {
        rememberVinylArtRequest(displayedArtUri, VinylArtBucket.GRID_320, VinylArtBucket.HERO_720, crossfadeMs = 140)
    } else null

    Box(
        modifier = modifier
            .fillMaxWidth(0.88f)
            .aspectRatio(1f)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.2.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, dragAmount -> onVerticalDragDelta(dragAmount) },
                    onDragEnd = { onVerticalDragStopped(0f) },
                    onDragCancel = { onVerticalDragStopped(0f) }
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (latestPlayWhenReady) onPauseRequested() else onPlayRequested()
            },
        contentAlignment = Alignment.Center
    ) {
        // Left polycarbonate jewel case spine
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxSize()
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val spineW = 14.dp.toPx()
                drawRect(
                    color = Color.White.copy(alpha = 0.09f),
                    topLeft = Offset.Zero,
                    size = Size(spineW, size.height)
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.16f),
                    start = Offset(spineW, 0f),
                    end = Offset(spineW, size.height),
                    strokeWidth = 1.dp.toPx()
                )
            }
        }

        // Sliding & Spinning Optical Disc
        Box(
            modifier = Modifier
                .fillMaxSize(0.82f)
                .padding(start = 10.dp)
                .graphicsLayer {
                    val s = slideOffset.value
                    translationX = s * size.width
                    rotationZ = s * 24f
                    alpha = (1f - abs(s) * 0.72f).coerceIn(0f, 1f)
                },
            contentAlignment = Alignment.Center
        ) {
            // Base spinning metallic CD + album tint ring
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                // Album artwork printed subtly under metallic sheen
                if (artRequest != null) {
                    AsyncImage(
                        model = artRequest,
                        contentDescription = "Optical disc art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                rotationZ = spin.angle * 1.45f
                                alpha = 0.42f
                            }
                    )
                }

                // Metallic disc surface + gyroscope-driven iridescent diffraction + clamping hub
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val isGold = discMaterial == DiscMaterial.GOLD_RECORD

                    val baseBrush = if (isGold) {
                        Brush.radialGradient(
                            0.0f to Color(0xFFFEF08A).copy(alpha = 0.72f),
                            0.55f to Color(0xFFEAB308).copy(alpha = 0.62f),
                            1.0f to Color(0xFFA16207).copy(alpha = 0.75f),
                            center = center,
                            radius = r
                        )
                    } else {
                        Brush.radialGradient(
                            0.0f to Color(0xFFF4F4F5).copy(alpha = 0.68f),
                            0.50f to Color(0xFFD4D4D8).copy(alpha = 0.56f),
                            0.88f to Color(0xFFA1A1AA).copy(alpha = 0.62f),
                            1.0f to Color(0xFFE4E4E7).copy(alpha = 0.75f),
                            center = center,
                            radius = r
                        )
                    }
                    drawCircle(brush = baseBrush, radius = r, center = center)

                    // Gyroscope / Parallax tilt-reactive iridescent rainbow diffraction band
                    val tx = if (reducedMotion) 0.15f else (parallax?.tiltX ?: 0.15f)
                    val ty = if (reducedMotion) 0.10f else (parallax?.tiltY ?: 0.10f)
                    val sheenAngle = (tx * 55f + ty * 28f)
                    rotate(degrees = sheenAngle, pivot = center) {
                        val rainbow = Brush.sweepGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                0.08f to Color(0xFF38BDF8).copy(alpha = 0.34f),
                                0.16f to Color(0xFFF472B6).copy(alpha = 0.36f),
                                0.24f to Color(0xFFFACC15).copy(alpha = 0.30f),
                                0.32f to Color.Transparent,
                                0.50f to Color.Transparent,
                                0.58f to Color(0xFF34D399).copy(alpha = 0.30f),
                                0.66f to Color(0xFFA78BFA).copy(alpha = 0.34f),
                                0.74f to Color.Transparent,
                                1.00f to Color.Transparent
                            ),
                            center = center
                        )
                        drawCircle(brush = rainbow, radius = r * 0.98f, center = center)
                    }

                    // Outer chrome rim
                    drawCircle(
                        color = Color.White.copy(alpha = 0.42f),
                        radius = r - 1.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )

                    // Inner clear polycarbonate clamping ring & spindle hole
                    drawCircle(color = Color.White.copy(alpha = 0.24f), radius = r * 0.30f, center = center)
                    drawCircle(
                        color = lerpColor(accent, Color.White, 0.3f).copy(alpha = 0.55f),
                        radius = r * 0.30f,
                        center = center,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                    drawCircle(color = Color(0xFF0B0B0E), radius = r * 0.14f, center = center)
                    drawCircle(color = VinylIvory.copy(alpha = 0.85f), radius = r * 0.055f, center = center)
                }
            }

            // Gliding Radial Optical Laser Sled
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val cx = size.width / 2f
                val cy = size.height / 2f
                val railY = cy + r * 0.42f
                val railStart = cx + r * 0.28f
                val railEnd = cx + r * 0.88f

                drawLine(
                    color = Color.White.copy(alpha = 0.26f),
                    start = Offset(railStart, railY),
                    end = Offset(railEnd, railY),
                    strokeWidth = 2.8.dp.toPx(),
                    cap = StrokeCap.Round
                )

                val lx = railStart + playbackProgress.coerceIn(0f, 1f) * (railEnd - railStart)
                drawCircle(
                    color = Color(0xFFFF4D4F).copy(alpha = if (playWhenReady) 0.42f else 0.12f),
                    radius = 6.dp.toPx(),
                    center = Offset(lx, railY)
                )
                drawCircle(
                    color = if (playWhenReady) Color(0xFFFF4D4F) else Color(0xFF7F1D1D),
                    radius = 2.6.dp.toPx(),
                    center = Offset(lx, railY)
                )
            }
        }
    }
}
