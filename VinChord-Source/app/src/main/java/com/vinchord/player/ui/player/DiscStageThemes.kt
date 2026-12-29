package com.vinchord.player.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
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

// Mathematically calibrated for pivot (0.89W, 0.17W), disc center (0.454W, 0.50W), radius 0.42W:
// -4.5° -> dist/R = 1.15 (parked cleanly off outer edge on rest cradle)
// +5.5° -> dist/R = 0.93 (outer lead-in vinyl groove)
// +26.5° -> dist/R = 0.456 (outer edge of center artwork label, never crossing into label!)
private const val ARM_PARKED_DEG = -4.5f
private const val ARM_OUTER_GROOVE_DEG = 5.5f
private const val ARM_INNER_GROOVE_DEG = 26.5f
private const val SKIP_SETTLE_NANOS = 780_000_000L
private const val END_OF_TRACK_LIFT_THRESHOLD = 0.992f

private enum class TonearmMode {
    PARKED,
    SKIP_RETRACTING,
    SWINGING_TO_GROOVE,
    LOWERING,
    TRACKING,
    LIFTED_PAUSE,
    END_LIFTING
}

/**
 * Open Platter (Floating Spinning Disc) stage:
 * - Floating disc with layered ambient + contact drop shadow (zero flat border ring).
 * - Direct rotary scratch-seek gesture on the disc surface + tap-to-toggle playback.
 * - Physics-accurate, interruptible S-curved 3D chrome tonearm with detailed headshell,
 *   finger lift, cartridge, stylus needle, and groove-matched dual shadow.
 * - Sweeps strictly from outer vinyl rim (~0.93R) to center label edge (~0.456R),
 *   lifting automatically when the track or queue ends.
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
    anchors: DiscAnchors,
    discVisible: () -> Boolean,
    sleeveVisible: () -> Boolean,
    onPauseRequested: () -> Unit,
    onPlayRequested: () -> Unit,
    onVinylScrubDeltaMs: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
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

    val isAtTrackEnd = hasActiveTrack && playbackProgress >= END_OF_TRACK_LIFT_THRESHOLD
    val latestAtTrackEnd by rememberUpdatedState(isAtTrackEnd)

    // Subtle floating scale response between playing and paused
    val platterFloatScale by animateFloatAsState(
        targetValue = if (hasActiveTrack && (playWhenReady || isScratching || isScrubbing)) 1.0f else 0.965f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "openPlatterFloatScale"
    )

    // Interruptible tonearm kinematics state
    var armMode by remember {
        mutableStateOf(
            if (hasActiveTrack && playWhenReady && !isAtTrackEnd) TonearmMode.TRACKING else TonearmMode.PARKED
        )
    }
    var skipSettleUntilNs by remember { mutableLongStateOf(0L) }
    var armAngleDeg by remember {
        mutableFloatStateOf(
            if (hasActiveTrack && playWhenReady && !isAtTrackEnd) {
                ARM_OUTER_GROOVE_DEG + playbackProgress.coerceIn(0f, 1f) * (ARM_INNER_GROOVE_DEG - ARM_OUTER_GROOVE_DEG)
            } else {
                ARM_PARKED_DEG
            }
        )
    }
    var armAngVelDeg by remember { mutableFloatStateOf(0f) }
    var armLift by remember {
        mutableFloatStateOf(if (hasActiveTrack && playWhenReady && !isAtTrackEnd) 0f else 1f)
    }

    var initializedTrack by remember { mutableStateOf(false) }
    LaunchedEffect(trackId) {
        if (!initializedTrack) {
            initializedTrack = true
            return@LaunchedEffect
        }
        if (trackId != null) {
            // Immediately lift and retract to cradle, aborting any mid-flight swing or descent
            armMode = TonearmMode.SKIP_RETRACTING
            skipSettleUntilNs = System.nanoTime() + SKIP_SETTLE_NANOS
        } else {
            armMode = TonearmMode.PARKED
        }
    }

    LaunchedEffect(playWhenReady, hasActiveTrack, isAtTrackEnd) {
        if (!hasActiveTrack) {
            armMode = TonearmMode.PARKED
        } else if (isAtTrackEnd) {
            if (armMode != TonearmMode.SKIP_RETRACTING && armMode != TonearmMode.PARKED) {
                armMode = TonearmMode.END_LIFTING
            }
        } else if (!playWhenReady) {
            if (armMode != TonearmMode.SKIP_RETRACTING && armMode != TonearmMode.PARKED && armMode != TonearmMode.END_LIFTING) {
                armMode = TonearmMode.LIFTED_PAUSE
            }
        } else {
            if (armMode == TonearmMode.LIFTED_PAUSE || armMode == TonearmMode.PARKED || armMode == TonearmMode.END_LIFTING) {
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

                val clampedProg = latestProgress.coerceIn(0f, 1f)
                val targetGroove = ARM_OUTER_GROOVE_DEG + clampedProg * (ARM_INNER_GROOVE_DEG - ARM_OUTER_GROOVE_DEG)
                var desiredDeg = targetGroove
                var desiredLift = 0f

                when (armMode) {
                    TonearmMode.SKIP_RETRACTING -> {
                        desiredLift = 1f
                        desiredDeg = ARM_PARKED_DEG
                        if (nowNs >= skipSettleUntilNs) {
                            armMode = if (latestHasTrack && latestPlayWhenReady && !latestAtTrackEnd) {
                                TonearmMode.SWINGING_TO_GROOVE
                            } else {
                                TonearmMode.PARKED
                            }
                        }
                    }
                    TonearmMode.END_LIFTING -> {
                        // First lift stylus cleanly off the inner run-out groove, then return gently to rest cradle
                        desiredLift = 1f
                        desiredDeg = if (armLift > 0.72f) ARM_PARKED_DEG else ARM_INNER_GROOVE_DEG
                        if (armLift > 0.85f && abs(armAngleDeg - ARM_PARKED_DEG) < 1.2f) {
                            armMode = TonearmMode.PARKED
                        }
                    }
                    TonearmMode.PARKED -> {
                        desiredLift = 1f
                        desiredDeg = ARM_PARKED_DEG
                        if (latestHasTrack && latestPlayWhenReady && !latestAtTrackEnd && nowNs >= skipSettleUntilNs) {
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
                        desiredDeg = (targetGroove - 1.0f).coerceAtLeast(ARM_PARKED_DEG)
                    }
                    TonearmMode.TRACKING -> {
                        if (latestAtTrackEnd) {
                            armMode = TonearmMode.END_LIFTING
                            desiredLift = 1f
                            desiredDeg = ARM_INNER_GROOVE_DEG
                        } else {
                            desiredLift = 0f
                            val sway = if (latestPlayWhenReady && !latestScratching && !latestReducedMotion) {
                                sin(spin.angle * (PI / 180.0)).toFloat() * 0.20f
                            } else 0f
                            desiredDeg = (targetGroove + sway).coerceIn(ARM_OUTER_GROOVE_DEG, ARM_INNER_GROOVE_DEG)
                        }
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

    val stageVisAlpha = if (discVisible() && sleeveVisible()) 1f else 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        // 1. Multi-layer Floating Disc Ambient + Contact Drop Shadow (adapts to Light Ivory & Dark themes)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = stageVisAlpha }
        ) {
            val discRadius = (size.minDimension * 0.84f * 0.5f) * platterFloatScale
            val shiftX = -(size.minDimension * 0.84f) * 0.055f
            val cx = size.width * 0.5f + shiftX
            val cy = size.height * 0.5f
            val shadowTint = computeTintedShadowColor(accent, isDark)

            // Wide soft floating ambient shadow below disc
            val ambientOffsetY = 14.dp.toPx()
            val ambientRadius = discRadius * 1.16f
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to shadowTint.copy(alpha = if (isDark) 0.58f else 0.28f),
                    0.62f to shadowTint.copy(alpha = if (isDark) 0.34f else 0.16f),
                    0.85f to shadowTint.copy(alpha = if (isDark) 0.10f else 0.05f),
                    1.0f to Color.Transparent,
                    center = Offset(cx, cy + ambientOffsetY),
                    radius = ambientRadius
                ),
                radius = ambientRadius,
                center = Offset(cx, cy + ambientOffsetY)
            )

            // Tight grounded contact shadow directly beneath the vinyl rim
            val contactOffsetY = 5.dp.toPx()
            val contactRadius = discRadius * 1.035f
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to Color.Black.copy(alpha = if (isDark) 0.50f else 0.22f),
                    0.82f to Color.Black.copy(alpha = if (isDark) 0.26f else 0.12f),
                    1.0f to Color.Transparent,
                    center = Offset(cx, cy + contactOffsetY),
                    radius = contactRadius
                ),
                radius = contactRadius,
                center = Offset(cx, cy + contactOffsetY)
            )
        }

        // 2. Floating Spinning Platter (no flat border ring; captures anchors.stageCoords for MiniPlayer flight)
        Box(
            modifier = Modifier
                .fillMaxSize(0.84f)
                .graphicsLayer {
                    translationX = -size.width * 0.055f
                    scaleX = platterFloatScale
                    scaleY = platterFloatScale
                    alpha = stageVisAlpha
                }
                .onGloballyPositioned { anchors.stageCoords = it }
                .clip(CircleShape)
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

        // 3. Realistic 3D Chrome S-Curved Tonearm + Headshell + Stylus + Groove-Matched Dual Shadow
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = stageVisAlpha }
        ) {
            val pivotX = size.width * 0.89f
            val pivotY = size.height * 0.17f
            val armLen = size.height * 0.43f
            val bendX = -size.width * 0.075f
            val bendY = size.height * 0.58f

            // Rest cradle clip on right edge
            val cradleCenter = Offset(pivotX + 3.5.dp.toPx(), pivotY + armLen * 0.96f)
            drawCircle(
                color = Color.Black.copy(alpha = if (isDark) 0.35f else 0.18f),
                radius = 6.5.dp.toPx(),
                center = Offset(cradleCenter.x + 1.5.dp.toPx(), cradleCenter.y + 2.dp.toPx())
            )
            drawCircle(
                color = if (isDark) Color(0xFF2C2C35) else Color(0xFF4A4A55),
                radius = 5.5.dp.toPx(),
                center = cradleCenter
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.35f),
                radius = 5.5.dp.toPx(),
                center = cradleCenter,
                style = Stroke(width = 1.1.dp.toPx())
            )

            val lift = armLift.coerceIn(0f, 1f)
            val liftScale = 1f + lift * 0.042f

            // Groove-matched shadow tuning: darker/crisper on dark obsidian/splatter grooves, warmer on light wax
            val isLightDisc = discMaterial == DiscMaterial.SILVER_CD || discMaterial == DiscMaterial.GOLD_RECORD
            val shadowBaseAlpha = when {
                isDark -> 0.56f
                isLightDisc -> 0.30f
                else -> 0.44f
            }
            val contactShadowOffX = (1.8f + lift * 4.5f).dp.toPx()
            val contactShadowOffY = (2.6f + lift * 6.5f).dp.toPx()
            val ambientShadowOffX = (3.8f + lift * 10.0f).dp.toPx()
            val ambientShadowOffY = (5.2f + lift * 12.5f).dp.toPx()

            val tubePath = Path().apply {
                moveTo(0f, -15.dp.toPx())
                lineTo(0f, armLen)
                cubicTo(0f, armLen + 17.dp.toPx(), bendX * 0.45f, bendY - 6.dp.toPx(), bendX, bendY)
            }

            // A. Diffused Ambient Shadow (wide, softens as arm lifts off the groove texture)
            translate(left = pivotX + ambientShadowOffX, top = pivotY + ambientShadowOffY) {
                rotate(degrees = armAngleDeg, pivot = Offset.Zero) {
                    val ambColor = Color.Black.copy(alpha = (shadowBaseAlpha * 0.38f * (1f - lift * 0.35f)).coerceIn(0.06f, 0.32f))
                    drawPath(
                        path = tubePath,
                        color = ambColor,
                        style = Stroke(
                            width = (7.2f + lift * 4.5f).dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                    // Ambient headshell shadow
                    translate(left = bendX - 1.5.dp.toPx(), top = bendY + 3.dp.toPx()) {
                        rotate(degrees = 26f, pivot = Offset.Zero) {
                            drawRoundRect(
                                color = ambColor,
                                topLeft = Offset(-7.5.dp.toPx(), -9.dp.toPx()),
                                size = Size(15.dp.toPx(), 25.dp.toPx()),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            )
                        }
                    }
                }
            }

            // B. Crisp Contact Shadow (tracks close to vinyl grooves when stylus is lowered)
            translate(left = pivotX + contactShadowOffX, top = pivotY + contactShadowOffY) {
                rotate(degrees = armAngleDeg, pivot = Offset.Zero) {
                    val contactColor = Color.Black.copy(alpha = (shadowBaseAlpha * (1f - lift * 0.52f)).coerceIn(0.10f, 0.56f))
                    drawPath(
                        path = tubePath,
                        color = contactColor,
                        style = Stroke(
                            width = (4.4f + lift * 2.2f).dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                    // Contact headshell + stylus shadow on grooves
                    translate(left = bendX - 1.5.dp.toPx(), top = bendY + 3.dp.toPx()) {
                        rotate(degrees = 26f, pivot = Offset.Zero) {
                            drawRoundRect(
                                color = contactColor,
                                topLeft = Offset(-6.5.dp.toPx(), -8.5.dp.toPx()),
                                size = Size(13.dp.toPx(), 23.dp.toPx()),
                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                            )
                        }
                    }
                }
            }

            // C. Gimbal Base + Counterweight + 3D Chrome S-Tube + Detailed Headshell & Stylus
            translate(left = pivotX, top = pivotY) {
                // Gimbal base drop shadow
                drawCircle(
                    color = Color.Black.copy(alpha = if (isDark) 0.45f else 0.22f),
                    radius = 19.5.dp.toPx(),
                    center = Offset(2.dp.toPx(), 3.5.dp.toPx())
                )
                // Outer machined aluminum gimbal platter ring
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF5A5A66), Color(0xFF23232B)),
                        start = Offset(-18.dp.toPx(), -18.dp.toPx()),
                        end = Offset(18.dp.toPx(), 18.dp.toPx())
                    ),
                    radius = 18.5.dp.toPx(),
                    center = Offset.Zero
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.28f),
                    radius = 18.5.dp.toPx(),
                    center = Offset.Zero,
                    style = Stroke(width = 1.2.dp.toPx())
                )
                // Inner bearing collar
                drawCircle(color = Color(0xFF1A1A20), radius = 12.5.dp.toPx(), center = Offset.Zero)
                drawCircle(
                    color = Color.White.copy(alpha = 0.16f),
                    radius = 12.5.dp.toPx(),
                    center = Offset.Zero,
                    style = Stroke(width = 1.dp.toPx())
                )

                // Anti-skate dial nub at upper-right of gimbal
                drawCircle(
                    color = Color(0xFF3E3E4A),
                    radius = 3.8.dp.toPx(),
                    center = Offset(13.dp.toPx(), -11.dp.toPx())
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.35f),
                    radius = 3.8.dp.toPx(),
                    center = Offset(13.dp.toPx(), -11.dp.toPx()),
                    style = Stroke(width = 0.8.dp.toPx())
                )

                rotate(degrees = armAngleDeg, pivot = Offset.Zero) {
                    scale(scale = liftScale, pivot = Offset.Zero) {
                        // Graduated Brushed Tracking-Force Counterweight
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color(0xFF2C2C36), Color(0xFF71717F), Color(0xFF3A3A46)),
                                startX = -7.5.dp.toPx(),
                                endX = 7.5.dp.toPx()
                            ),
                            topLeft = Offset(-7.5.dp.toPx(), -32.dp.toPx()),
                            size = Size(15.dp.toPx(), 17.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                        // Fine calibrated gauge ring on counterweight
                        drawLine(
                            color = Color(0xFF18181D),
                            start = Offset(-7.dp.toPx(), -19.dp.toPx()),
                            end = Offset(7.dp.toPx(), -19.dp.toPx()),
                            strokeWidth = 1.4.dp.toPx()
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.28f),
                            topLeft = Offset(-7.5.dp.toPx(), -32.dp.toPx()),
                            size = Size(15.dp.toPx(), 17.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            style = Stroke(width = 0.9.dp.toPx())
                        )

                        // 3-Pass 3D Metallic Chrome S-Tube (high contrast on both Light Ivory & Dark themes)
                        // Pass 1: Dark brushed metallic edge contour
                        drawPath(
                            path = tubePath,
                            color = Color(0xFF3E3E48),
                            style = Stroke(
                                width = 5.0.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                        // Pass 2: Satin silver chrome tube body
                        drawPath(
                            path = tubePath,
                            color = Color(0xFFD6D6DE),
                            style = Stroke(
                                width = 3.4.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                        // Pass 3: Crisp upper-left specular chrome highlight ridge
                        translate(left = -0.6.dp.toPx(), top = -0.4.dp.toPx()) {
                            drawPath(
                                path = tubePath,
                                color = Color.White.copy(alpha = 0.82f),
                                style = Stroke(
                                    width = 1.15.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }

                        // Gimbal Pivot Cap & Bearing Screw
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFF9A9AA8), Color(0xFF3E3E48)),
                                center = Offset(-2.dp.toPx(), -2.dp.toPx()),
                                radius = 8.dp.toPx()
                            ),
                            radius = 7.5.dp.toPx(),
                            center = Offset.Zero
                        )
                        drawCircle(color = accent, radius = 2.6.dp.toPx(), center = Offset.Zero)

                        // Realistic Angled Cartridge Headshell + Finger Lift + Stylus Needle
                        translate(left = bendX - 1.5.dp.toPx(), top = bendY + 3.dp.toPx()) {
                            rotate(degrees = 26f, pivot = Offset.Zero) {
                                val engaged = lift < 0.16f

                                // Locking bayonet collar connecting tube to headshell
                                drawRoundRect(
                                    color = Color(0xFF71717E),
                                    topLeft = Offset(-3.2.dp.toPx(), -12.5.dp.toPx()),
                                    size = Size(6.4.dp.toPx(), 5.dp.toPx()),
                                    cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
                                )

                                // Curved metallic finger-lift tab extending cleanly to the right
                                val fingerLiftPath = Path().apply {
                                    moveTo(5.5.dp.toPx(), -3.dp.toPx())
                                    cubicTo(
                                        12.dp.toPx(), -3.dp.toPx(),
                                        14.dp.toPx(), 1.dp.toPx(),
                                        12.5.dp.toPx(), 6.dp.toPx()
                                    )
                                }
                                drawPath(
                                    path = fingerLiftPath,
                                    color = Color(0xFF3A3A44),
                                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                                )
                                drawPath(
                                    path = fingerLiftPath,
                                    color = Color(0xFFDCDCE4),
                                    style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round)
                                )

                                // Tapered cartridge body protruding slightly ahead of headshell
                                drawRoundRect(
                                    color = Color(0xFF272730),
                                    topLeft = Offset(-4.5.dp.toPx(), 8.dp.toPx()),
                                    size = Size(9.dp.toPx(), 8.5.dp.toPx()),
                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                                )

                                // Main Matte-Graphite & Brushed Headshell Body
                                drawRoundRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color(0xFF141418), Color(0xFF2C2C35), Color(0xFF16161B)),
                                        startX = -6.5.dp.toPx(),
                                        endX = 6.5.dp.toPx()
                                    ),
                                    topLeft = Offset(-6.5.dp.toPx(), -8.5.dp.toPx()),
                                    size = Size(13.dp.toPx(), 20.dp.toPx()),
                                    cornerRadius = CornerRadius(2.6.dp.toPx(), 2.6.dp.toPx())
                                )
                                drawRoundRect(
                                    color = if (engaged) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.35f),
                                    topLeft = Offset(-6.5.dp.toPx(), -8.5.dp.toPx()),
                                    size = Size(13.dp.toPx(), 20.dp.toPx()),
                                    cornerRadius = CornerRadius(2.6.dp.toPx(), 2.6.dp.toPx()),
                                    style = Stroke(width = 1.1.dp.toPx())
                                )

                                // Twin top cartridge mounting screws
                                drawCircle(color = Color(0xFFD4D4DC), radius = 1.25.dp.toPx(), center = Offset(-2.8.dp.toPx(), -1.5.dp.toPx()))
                                drawCircle(color = Color(0xFFD4D4DC), radius = 1.25.dp.toPx(), center = Offset(2.8.dp.toPx(), -1.5.dp.toPx()))

                                // Visible cantilever pin + diamond stylus needle tip
                                drawLine(
                                    color = Color(0xFFE4E4EC),
                                    start = Offset(0f, 14.dp.toPx()),
                                    end = Offset(0f, 19.5.dp.toPx()),
                                    strokeWidth = 1.3.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                                if (engaged) {
                                    drawCircle(
                                        color = accent.copy(alpha = 0.38f),
                                        radius = 4.2.dp.toPx(),
                                        center = Offset(0f, 19.8.dp.toPx())
                                    )
                                }
                                drawCircle(
                                    color = if (engaged) accent else Color(0xFFA1A1AA),
                                    radius = 1.8.dp.toPx(),
                                    center = Offset(0f, 19.8.dp.toPx())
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
 * Shared Top-Hinged Matte Clamshell + Transparent Polycarbonate Lid + Center-Artwork Optical CD:
 * - Soft-touch matte song-accent base chassis with dual machined top hinge barrels & molded circular CD bay.
 * - Subtly sharp architectural corners (5.dp on stage, 3.dp on MiniPlayer).
 * - Full metallic iridescent CD (Silver or Gold) with crisp circular album artwork in the center (50% diameter).
 * - Top-hinged transparent polycarbonate lid that closes flush (0°) when playing and swings open (+36°) when paused
 *   or swapping discs while the matte container stays completely stationary.
 */
@Composable
fun OpticalJewelCaseSurface(
    artworkUri: String,
    rotationProvider: () -> Float,
    discMaterial: DiscMaterial,
    reducedMotion: Boolean = false,
    cornerRadiusDp: Float = 5f,
    isMini: Boolean = false,
    slideOffsetProvider: () -> Float = { 0f },
    playbackProgress: Float = 0f,
    playWhenReady: Boolean = false,
    lidOpenOverride: Boolean = false,
    showLaserSled: Boolean = false,
    modifier: Modifier = Modifier
) {
    val rawAccent = LocalVinylDynamicAccent.current
    val matteAccent by animateColorAsState(
        targetValue = rawAccent,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 420, easing = FastOutSlowInEasing),
        label = "opticalMatteAccent"
    )
    val parallax = LocalParallaxTilt.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val isLidOpen = !playWhenReady || lidOpenOverride
    val lidAngleDeg by animateFloatAsState(
        targetValue = if (isLidOpen) (if (isMini) 24f else 36f) else 0f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            spring(dampingRatio = 0.80f, stiffness = 210f)
        },
        label = "opticalLidAngle"
    )
    val lidOpenFrac = (lidAngleDeg / 36f).coerceIn(0f, 1f)

    val artRequest = if (artworkUri.isNotBlank()) {
        rememberVinylArtRequest(
            uri = artworkUri,
            bucket = if (isMini) VinylArtBucket.THUMB_160 else VinylArtBucket.GRID_320,
            placeholderBucket = if (isMini) null else VinylArtBucket.HERO_720,
            crossfadeMs = 120
        )
    } else null

    val caseShape = RoundedCornerShape(cornerRadiusDp.dp)
    val matteLight = lerpColor(matteAccent, Color.White, if (isDark) 0.16f else 0.24f)
    val matteMid = lerpColor(matteAccent, if (isDark) Color(0xFF18181D) else Color(0xFF2B2825), if (isDark) 0.18f else 0.08f)
    val matteDark = lerpColor(matteAccent, Color(0xFF100E0C), if (isDark) 0.48f else 0.34f)
    val matteBaseBrush = Brush.linearGradient(
        colors = listOf(matteLight, matteMid, matteDark)
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // 1. Stationary Matte Song-Accent Base Container
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(caseShape)
                .background(matteBaseBrush)
                .border(
                    width = if (isMini) 0.75.dp else 1.2.dp,
                    color = Color.White.copy(alpha = if (isDark) 0.16f else 0.28f),
                    shape = caseShape
                ),
            contentAlignment = Alignment.Center
        ) {
            // Matte subtle micro-grain bevel, dual top hinge barrels, recessed circular CD bay, status LED
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Soft matte inner top highlight & bottom lip depth
                drawLine(
                    color = Color.White.copy(alpha = 0.30f),
                    start = Offset(0f, 1.dp.toPx()),
                    end = Offset(w, 1.dp.toPx()),
                    strokeWidth = if (isMini) 0.8.dp.toPx() else 1.4.dp.toPx()
                )
                drawLine(
                    color = Color.Black.copy(alpha = 0.26f),
                    start = Offset(0f, h - 1.dp.toPx()),
                    end = Offset(w, h - 1.dp.toPx()),
                    strokeWidth = if (isMini) 1.dp.toPx() else 2.dp.toPx()
                )

                // Machined Dual Top Hinge Barrels (Clamshell top edge)
                if (!isMini) {
                    val hingeW = w * 0.125f
                    val hingeH = 7.5.dp.toPx()
                    val hingeInsetX = w * 0.165f
                    val hingeBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.58f),
                            Color(0xFFA0A4AF).copy(alpha = 0.50f),
                            Color(0xFF1E2026).copy(alpha = 0.62f)
                        ),
                        startY = 0f,
                        endY = hingeH
                    )
                    drawRoundRect(
                        brush = hingeBrush,
                        topLeft = Offset(hingeInsetX, 0f),
                        size = Size(hingeW, hingeH),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                    drawRoundRect(
                        brush = hingeBrush,
                        topLeft = Offset(w - hingeInsetX - hingeW, 0f),
                        size = Size(hingeW, hingeH),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }

                // Recessed circular disc tray bay molded into the matte base
                val wellCx = w * 0.5f
                val wellCy = h * (if (isMini) 0.50f else 0.52f)
                val wellR = minOf(w, h) * (if (isMini) 0.43f else 0.415f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.Black.copy(alpha = 0.24f),
                        0.76f to Color.Black.copy(alpha = 0.34f),
                        1.0f to Color.Black.copy(alpha = 0.48f),
                        center = Offset(wellCx, wellCy),
                        radius = wellR
                    ),
                    radius = wellR,
                    center = Offset(wellCx, wellCy)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f),
                    radius = wellR,
                    center = Offset(wellCx, wellCy),
                    style = Stroke(width = if (isMini) 0.6.dp.toPx() else 1.2.dp.toPx())
                )

                // Micro chassis status LED (bottom-right: green when playing, warm amber when paused)
                if (!isMini) {
                    val ledCenter = Offset(w - 14.dp.toPx(), h - 12.dp.toPx())
                    val ledColor = if (playWhenReady && !lidOpenOverride) Color(0xFF4ADE80) else Color(0xFFFBBF24)
                    drawCircle(color = ledColor.copy(alpha = 0.35f), radius = 5.5.dp.toPx(), center = ledCenter)
                    drawCircle(color = ledColor, radius = 2.6.dp.toPx(), center = ledCenter)
                }
            }

            // 2. Sliding & Spinning Optical CD seated inside the recessed matte well
            Box(
                modifier = Modifier
                    .fillMaxSize(if (isMini) 0.80f else 0.79f)
                    .padding(top = if (isMini) 0.dp else 6.dp)
                    .graphicsLayer {
                        val s = slideOffsetProvider()
                        if (s != 0f) {
                            translationX = s * size.width * 1.05f
                            rotationZ = s * 20f
                            alpha = (1f - abs(s) * 0.85f).coerceIn(0f, 1f)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .graphicsLayer {
                            rotationZ = rotationProvider() * 1.45f
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Full Reflective Silver or Gold Optical CD Base + Rainbow Diffraction + Micro-Pit Rings
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val isGold = discMaterial == DiscMaterial.GOLD_RECORD

                        val baseBrush = if (isGold) {
                            Brush.radialGradient(
                                0.0f to Color(0xFFFEF9C3),
                                0.36f to Color(0xFFFDE047),
                                0.68f to Color(0xFFEAB308),
                                0.90f to Color(0xFFA16207),
                                1.0f to Color(0xFFFEF08A),
                                center = center,
                                radius = r
                            )
                        } else {
                            Brush.radialGradient(
                                0.0f to Color(0xFFF8FAFC),
                                0.34f to Color(0xFFE2E8F0),
                                0.64f to Color(0xFFCBD5E1),
                                0.86f to Color(0xFF94A3B8),
                                0.96f to Color(0xFFE2E8F0),
                                1.0f to Color(0xFFF8FAFC),
                                center = center,
                                radius = r
                            )
                        }
                        drawCircle(brush = baseBrush, radius = r, center = center)

                        // Gyroscope / Parallax tilt-reactive iridescent rainbow diffraction band
                        val tx = if (reducedMotion || isMini) 0.18f else (parallax?.tiltX ?: 0.18f)
                        val ty = if (reducedMotion || isMini) 0.12f else (parallax?.tiltY ?: 0.12f)
                        val sheenAngle = (tx * 55f + ty * 28f) + if (isMini) 24f else 0f
                        rotate(degrees = sheenAngle, pivot = center) {
                            val rainbow = Brush.sweepGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.08f to Color(0xFF38BDF8).copy(alpha = 0.40f),
                                    0.16f to Color(0xFFF472B6).copy(alpha = 0.42f),
                                    0.24f to Color(0xFFFACC15).copy(alpha = 0.34f),
                                    0.32f to Color.Transparent,
                                    0.50f to Color.Transparent,
                                    0.58f to Color(0xFF34D399).copy(alpha = 0.36f),
                                    0.66f to Color(0xFFA78BFA).copy(alpha = 0.40f),
                                    0.74f to Color.Transparent,
                                    1.00f to Color.Transparent
                                ),
                                center = center
                            )
                            drawCircle(brush = rainbow, radius = r * 0.98f, center = center)
                        }

                        // Subtle concentric optical data-track rings
                        if (!isMini) {
                            for (ringFrac in listOf(0.56f, 0.66f, 0.76f, 0.85f, 0.93f)) {
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.24f),
                                    radius = r * ringFrac,
                                    center = center,
                                    style = Stroke(width = 0.75.dp.toPx())
                                )
                            }
                        }

                        // Outer chrome rim
                        drawCircle(
                            color = Color.White.copy(alpha = 0.72f),
                            radius = r - (if (isMini) 0.5.dp.toPx() else 1.2.dp.toPx()),
                            center = center,
                            style = Stroke(width = if (isMini) 0.9.dp.toPx() else 1.5.dp.toPx())
                        )
                    }

                    // Center Album Artwork — strictly 50% of CD diameter
                    Box(
                        modifier = Modifier
                            .fillMaxSize(0.50f)
                            .clip(CircleShape)
                            .border(
                                width = if (isMini) 0.7.dp else 1.4.dp,
                                color = Color.White.copy(alpha = 0.78f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (artRequest != null) {
                            AsyncImage(
                                model = artRequest,
                                contentDescription = "Optical disc center artwork",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(matteAccent)
                            )
                        }
                    }

                    // Transparent Polycarbonate Inner Clamping Ring + Dark Clamping Rosette Spindle
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        val center = Offset(size.width / 2f, size.height / 2f)

                        drawCircle(color = Color.White.copy(alpha = 0.26f), radius = r * 0.26f, center = center)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.75f),
                            radius = r * 0.26f,
                            center = center,
                            style = Stroke(width = if (isMini) 0.7.dp.toPx() else 1.15.dp.toPx())
                        )
                        drawCircle(color = Color(0xFF141418), radius = r * 0.14f, center = center)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.35f),
                            radius = r * 0.14f,
                            center = center,
                            style = Stroke(width = if (isMini) 0.5.dp.toPx() else 1.dp.toPx())
                        )
                        drawCircle(color = matteLight.copy(alpha = 0.92f), radius = r * 0.055f, center = center)
                    }
                }

                // 3. Gliding Radial Optical Laser Sled (full stage only)
                if (showLaserSled) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val railY = cy + r * 0.44f
                        val railStart = cx + r * 0.28f
                        val railEnd = cx + r * 0.88f

                        drawLine(
                            color = Color.Black.copy(alpha = 0.42f),
                            start = Offset(railStart, railY),
                            end = Offset(railEnd, railY),
                            strokeWidth = 3.8.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = Color.White.copy(alpha = 0.58f),
                            start = Offset(railStart, railY),
                            end = Offset(railEnd, railY),
                            strokeWidth = 1.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )

                        val lx = railStart + playbackProgress.coerceIn(0f, 1f) * (railEnd - railStart)
                        val activeLaser = playWhenReady && !lidOpenOverride
                        drawCircle(
                            color = Color(0xFFFF4D4F).copy(alpha = if (activeLaser) 0.48f else 0.14f),
                            radius = 6.dp.toPx(),
                            center = Offset(lx, railY)
                        )
                        drawCircle(
                            color = if (activeLaser) Color(0xFFFF4D4F) else Color(0xFF7F1D1D),
                            radius = 2.5.dp.toPx(),
                            center = Offset(lx, railY)
                        )
                    }
                }
            }

            // Soft dynamic shadow cast downward onto matte base when the top-hinged lid swings open
            if (lidOpenFrac > 0.01f && !isMini) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.24f * lidOpenFrac),
                            0.55f to Color.Black.copy(alpha = 0.08f * lidOpenFrac),
                            1.0f to Color.Transparent
                        ),
                        topLeft = Offset(0f, 12.dp.toPx() * lidOpenFrac),
                        size = Size(size.width, size.height * 0.86f)
                    )
                }
            }
        }

        // 4. Top-Hinged Transparent Polycarbonate Clamshell Lid (closes 0° when playing, lifts +36° when paused)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 0.02f)
                    rotationX = lidAngleDeg
                    cameraDistance = 14f * density
                }
                .clip(caseShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDark) 0.20f else 0.34f),
                            Color.White.copy(alpha = if (isDark) 0.06f else 0.11f),
                            Color.White.copy(alpha = 0.02f),
                            Color.White.copy(alpha = if (isDark) 0.14f else 0.24f)
                        )
                    )
                )
                .border(
                    width = if (isMini) 0.85.dp else 1.5.dp,
                    color = Color.White.copy(alpha = if (isDark) 0.38f else 0.62f),
                    shape = caseShape
                )
        ) {
            // Diagonal acrylic specular glass reflection streak + bottom thumb latch notch
            Canvas(modifier = Modifier.fillMaxSize()) {
                val shiftY = -12.dp.toPx() * lidOpenFrac
                val streakPath = Path().apply {
                    moveTo(size.width * 0.12f, 0f)
                    lineTo(size.width * 0.56f, 0f)
                    lineTo(0f, size.height * 0.66f + shiftY)
                    lineTo(0f, size.height * 0.24f + shiftY)
                    close()
                }
                drawPath(
                    path = streakPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDark) 0.15f else 0.32f),
                            Color.White.copy(alpha = 0.0f)
                        ),
                        start = Offset(size.width * 0.2f, 0f),
                        end = Offset(size.width * 0.38f, size.height * 0.58f)
                    )
                )

                // Centered bottom lid thumb-latch notch
                if (!isMini) {
                    val notchW = 36.dp.toPx()
                    val notchH = 4.5.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.55f),
                        topLeft = Offset((size.width - notchW) * 0.5f, size.height - notchH),
                        size = Size(notchW, notchH),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }
            }
        }
    }
}

/**
 * Optical CD / MiniDisc Deck stage:
 * - Stationary top-hinged matte song-accent clamshell (5.dp subtly sharp corners).
 * - Transparent polycarbonate lid closes flush (0°) on play and lifts open (+36°) on pause.
 * - Center-artwork (50% diameter) iridescent optical CD swaps cleanly while the matte container stays stationary.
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
    anchors: DiscAnchors,
    sleeveVisible: () -> Boolean,
    onPauseRequested: () -> Unit,
    onPlayRequested: () -> Unit,
    onVerticalDragDelta: (Float) -> Unit,
    onVerticalDragStopped: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val latestPlayWhenReady by rememberUpdatedState(playWhenReady)

    var displayedTrackId by remember { mutableStateOf(trackId) }
    var displayedArtUri by remember { mutableStateOf(labelArtworkUri) }
    var isSwappingDisc by remember { mutableStateOf(false) }
    val slideOffset = remember { Animatable(0f) }

    LaunchedEffect(trackId, labelArtworkUri) {
        if (trackId != displayedTrackId && !reducedMotion) {
            // Keep matte container stationary: open top lid -> eject old disc -> insert new disc -> close lid
            isSwappingDisc = true
            kotlinx.coroutines.delay(140L)
            slideOffset.animateTo(1.25f, animationSpec = tween(durationMillis = 210))
            displayedTrackId = trackId
            displayedArtUri = labelArtworkUri
            slideOffset.snapTo(-1.18f)
            slideOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            kotlinx.coroutines.delay(90L)
            isSwappingDisc = false
        } else {
            displayedTrackId = trackId
            displayedArtUri = labelArtworkUri
            isSwappingDisc = false
        }
    }

    val caseVisAlpha = if (sleeveVisible()) 1f else 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        // Floating clamshell ambient + contact drop shadow (matches 5.dp subtly sharp corners)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = caseVisAlpha }
        ) {
            val side = size.minDimension * 0.86f
            val left = (size.width - side) * 0.5f
            val top = (size.height - side) * 0.5f
            val shadowTint = computeTintedShadowColor(accent, isDark)
            val corner = 5.dp.toPx()

            drawRoundRect(
                color = shadowTint.copy(alpha = if (isDark) 0.44f else 0.18f),
                topLeft = Offset(left - 2.dp.toPx(), top + 12.dp.toPx()),
                size = Size(side + 4.dp.toPx(), side + 4.dp.toPx()),
                cornerRadius = CornerRadius(corner + 3.dp.toPx(), corner + 3.dp.toPx())
            )
            drawRoundRect(
                color = Color.Black.copy(alpha = if (isDark) 0.36f else 0.14f),
                topLeft = Offset(left, top + 5.dp.toPx()),
                size = Size(side, side),
                cornerRadius = CornerRadius(corner, corner)
            )
        }

        // Stationary Top-Hinged Matte Clamshell + Spinning Center-Artwork CD
        OpticalJewelCaseSurface(
            artworkUri = displayedArtUri,
            rotationProvider = { spin.angle },
            discMaterial = discMaterial,
            reducedMotion = reducedMotion,
            cornerRadiusDp = 5f,
            isMini = false,
            slideOffsetProvider = { slideOffset.value },
            playbackProgress = playbackProgress,
            playWhenReady = playWhenReady,
            lidOpenOverride = isSwappingDisc,
            showLaserSled = true,
            modifier = Modifier
                .fillMaxSize(0.86f)
                .graphicsLayer { alpha = caseVisAlpha }
                .onGloballyPositioned { anchors.stageCoords = it }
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
                }
        )
    }
}
