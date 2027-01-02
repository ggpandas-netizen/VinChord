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
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.graphics.layer.drawLayer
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
import kotlin.math.cos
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
    val stageReady = discVisible() && sleeveVisible()
    val latestStageReady by rememberUpdatedState(stageReady)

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

    val shadowTextures = remember { StageShadowTextures.obtain() }
    val platterLiftState = animateFloatAsState(
        targetValue = if (hasActiveTrack && (playWhenReady || isScratching || isScrubbing)) 1f else 0f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.78f, stiffness = 240f),
        label = "openPlatterFloatLift"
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
                        if (latestStageReady && latestHasTrack && latestPlayWhenReady && !latestAtTrackEnd && nowNs >= skipSettleUntilNs) {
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

                if (!latestStageReady && !latestReducedMotion) {
                    // Hold tonearm cleanly parked in its cradle while the disc is in mid-flight
                    armMode = TonearmMode.PARKED
                    armAngleDeg = ARM_PARKED_DEG
                    armAngVelDeg = 0f
                    armLift = 1f
                } else if (latestReducedMotion) {
                    armAngleDeg = desiredDeg
                    armAngVelDeg = 0f
                    armLift = desiredLift
                } else {
                    val kAng = if (armMode == TonearmMode.TRACKING && latestScratching) 180f else 52f
                    val dAng = if (armMode == TonearmMode.TRACKING && latestScratching) 24f else 13.4f
                    // Subtle organic groove eccentricity micro-sway when tracking a spinning vinyl record
                    val grooveMicroSway = if (armMode == TonearmMode.TRACKING && latestPlayWhenReady && !latestScratching) {
                        kotlin.math.sin((nowNs / 1_000_000_000.0) * 3.49).toFloat() * 0.18f
                    } else 0f
                    desiredDeg += grooveMicroSway
                    val accel = (desiredDeg - armAngleDeg) * kAng - armAngVelDeg * dAng
                    armAngVelDeg += accel * dt
                    armAngleDeg += armAngVelDeg * dt

                    val liftSpeed = if (desiredLift > armLift) 14f else 5.8f
                    armLift += (desiredLift - armLift) * (dt * liftSpeed).coerceIn(0f, 1f)
                }
            }
        }
    }

    val stageVisAlpha = if (stageReady) 1f else 0f

    // Smoothly choreograph the tonearm entrance/exit during Mini-Player <-> Full Player disc flight:
    // While the disc is flying (!stageReady), keep the tonearm tucked off-stage in its rest cradle.
    // The moment the flying disc lands on the platter (stageReady -> true), glide the pivot assembly
    // in smoothly from the right edge (340ms), pause 140ms so the user sees it arrive cleanly, and
    // let the physics spring swing the stylus naturally onto the spinning groove.
    LaunchedEffect(stageReady, reducedMotion) {
        if (!stageReady && !reducedMotion) {
            armMode = TonearmMode.PARKED
            armAngleDeg = ARM_PARKED_DEG
            armAngVelDeg = 0f
            armLift = 1f
        } else if (stageReady && !reducedMotion) {
            skipSettleUntilNs = maxOf(skipSettleUntilNs, System.nanoTime() + 140_000_000L)
        }
    }
    val tonearmReveal by animateFloatAsState(
        targetValue = if (stageReady) 1f else 0f,
        animationSpec = when {
            reducedMotion -> tween(0)
            stageReady -> tween(durationMillis = 340, easing = FastOutSlowInEasing)
            else -> tween(durationMillis = 150, easing = FastOutSlowInEasing)
        },
        label = "tonearmFlightEntrance"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        // 1. GPU-Cached Floating Disc Ambient + Contact Drop Shadow (zero CPU blur per frame)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = stageVisAlpha }
        ) {
            val lift = platterLiftState.value
            val floatScale = lerp(0.965f, 1.0f, lift)
            val discDiameter = size.minDimension * 0.84f * floatScale
            val shiftX = -(size.minDimension * 0.84f) * 0.055f
            val liftOffsetY = lerp(2.5.dp.toPx(), -2.5.dp.toPx(), lift)
            drawCachedDiscShadow(
                shadows = shadowTextures,
                centerX = size.width * 0.5f + shiftX,
                centerY = size.height * 0.5f + liftOffsetY,
                discDiameterPx = discDiameter,
                lift = lift,
                strength = 1f,
                tintedShadow = computeTintedShadowColor(accent, isDark),
                isDark = isDark
            )
        }

        // 2. Floating Spinning Platter (no flat border ring; captures anchors.stageCoords for MiniPlayer flight)
        Box(
            modifier = Modifier
                .fillMaxSize(0.84f)
                .graphicsLayer {
                    val lift = platterLiftState.value
                    val floatScale = lerp(0.965f, 1.0f, lift)
                    translationX = -size.width * 0.055f
                    translationY = lerp(2.5.dp.toPx(), -2.5.dp.toPx(), lift)
                    scaleX = floatScale
                    scaleY = floatScale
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
                .graphicsLayer {
                    val r = tonearmReveal
                    alpha = r
                    translationX = lerp(22.dp.toPx(), 0f, r)
                    val s = lerp(0.95f, 1f, r)
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.89f, 0.17f)
                }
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
                        // Machined Knurled Stainless-Steel Counterweight
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.00f to Color(0xFF23262E),
                                    0.22f to Color(0xFF6B7280),
                                    0.46f to Color(0xFFBCC3CF),
                                    0.72f to Color(0xFF525866),
                                    1.00f to Color(0xFF1E2027)
                                ),
                                startX = -8.dp.toPx(),
                                endX = 8.dp.toPx()
                            ),
                            topLeft = Offset(-8.dp.toPx(), -33.dp.toPx()),
                            size = Size(16.dp.toPx(), 18.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                        // Fine knurled steel rings on counterweight
                        for (ringIdx in 0..3) {
                            val ry = (-30f + ringIdx * 3.8f).dp.toPx()
                            drawLine(
                                color = Color(0xFF15171C).copy(alpha = 0.65f),
                                start = Offset(-7.4.dp.toPx(), ry),
                                end = Offset(7.4.dp.toPx(), ry),
                                strokeWidth = 0.9.dp.toPx()
                            )
                            drawLine(
                                color = Color.White.copy(alpha = 0.22f),
                                start = Offset(-7.4.dp.toPx(), ry + 0.8.dp.toPx()),
                                end = Offset(7.4.dp.toPx(), ry + 0.8.dp.toPx()),
                                strokeWidth = 0.6.dp.toPx()
                            )
                        }
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.26f),
                            topLeft = Offset(-8.dp.toPx(), -33.dp.toPx()),
                            size = Size(16.dp.toPx(), 18.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            style = Stroke(width = 0.85.dp.toPx())
                        )

                        // 4-Pass Machined Brushed Stainless-Steel S-Tube (anisotropic metallic sheen)
                        val steelGradient = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.00f to Color(0xFF59606D),
                                0.18f to Color(0xFFB5BDC9),
                                0.36f to Color(0xFFEDF1F7),
                                0.56f to Color(0xFF8C94A2),
                                0.78f to Color(0xFFD2D8E2),
                                1.00f to Color(0xFF4B515E)
                            ),
                            start = Offset(-18.dp.toPx(), 0f),
                            end = Offset(18.dp.toPx(), bendY + 8.dp.toPx())
                        )
                        // Pass 1: Deep gunmetal shadow underside contour
                        translate(left = 0.65.dp.toPx(), top = 0.55.dp.toPx()) {
                            drawPath(
                                path = tubePath,
                                color = Color(0xFF1F222A),
                                style = Stroke(
                                    width = 5.4.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                        // Pass 2: Dark brushed steel rim
                        drawPath(
                            path = tubePath,
                            color = Color(0xFF3A3F4B),
                            style = Stroke(
                                width = 4.9.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                        // Pass 3: Anisotropic brushed stainless-steel cylindrical body
                        drawPath(
                            path = tubePath,
                            brush = steelGradient,
                            style = Stroke(
                                width = 3.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                        // Pass 4: Razor-sharp brushed steel specular highlight ridge
                        translate(left = -0.65.dp.toPx(), top = -0.45.dp.toPx()) {
                            drawPath(
                                path = tubePath,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.85f),
                                        Color(0xFFDCE4F0).copy(alpha = 0.52f),
                                        Color.White.copy(alpha = 0.90f)
                                    ),
                                    start = Offset(0f, 0f),
                                    end = Offset(0f, bendY)
                                ),
                                style = Stroke(
                                    width = 1.05.dp.toPx(),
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
 * Shared Top-Hinged Matte Clamshell + Transparent Polycarbonate Lid + Photorealistic Optical CD:
 * - Inspired by real hi-fi portable CD decks (Moondrop Discdream 2 Ultra, FiiO DM13, KM5 CP1).
 * - Multi-stepped recessed circular compartment with directional top-left inner wall shadow,
 *   bottom-right rim catch-light, machined finger-scoop cutout, dark optical pickup floor,
 *   and cast shadow beneath the hovering CD.
 * - Split-layer CD optics: rotating 50%-diameter center artwork & 3-detent spindle under a
 *   world-light-anchored anisotropic conic specular & gyroscope-reactive holographic diffraction layer.
 * - Top-hinged transparent polycarbonate lid with wall-thickness bevel & inner clamp ring
 *   that closes flush (0°) on play and opens (+36°) on pause or disc swap.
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
    val lidAngleState = animateFloatAsState(
        targetValue = if (isLidOpen) (if (isMini) 24f else 36f) else 0f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            spring(dampingRatio = 0.82f, stiffness = 200f)
        },
        label = "opticalLidAngle"
    )

    val artRequest = if (artworkUri.isNotBlank()) {
        rememberVinylArtRequest(
            uri = artworkUri,
            bucket = if (isMini) VinylArtBucket.THUMB_160 else VinylArtBucket.GRID_320,
            placeholderBucket = if (isMini) null else VinylArtBucket.HERO_720,
            crossfadeMs = 120
        )
    } else null

    val caseShape = RoundedCornerShape(cornerRadiusDp.dp)
    val matteLight = lerpColor(matteAccent, Color.White, if (isDark) 0.14f else 0.22f)
    val matteMid = lerpColor(matteAccent, if (isDark) Color(0xFF1A1A20) else Color(0xFF2E2A26), if (isDark) 0.22f else 0.10f)
    val matteDark = lerpColor(matteAccent, Color(0xFF0E0D0C), if (isDark) 0.52f else 0.36f)
    val matteBaseBrush = Brush.linearGradient(
        colors = listOf(matteLight, matteMid, matteDark)
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // 1. Stationary Matte Song-Accent Chassis Base + Deep Recessed Mechanical Compartment
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(caseShape)
                .background(matteBaseBrush)
                .border(
                    width = if (isMini) 0.75.dp else 1.25.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDark) 0.26f else 0.44f),
                            Color.Black.copy(alpha = if (isDark) 0.45f else 0.26f)
                        )
                    ),
                    shape = caseShape
                ),
            contentAlignment = Alignment.Center
        ) {
            // Directional Recessed Compartment Depth, Finger-Scoop Cutout, Pickup Floor, Top Hinges & LED
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Outer chassis chamfer highlights
                drawLine(
                    color = Color.White.copy(alpha = 0.34f),
                    start = Offset(0f, 1.dp.toPx()),
                    end = Offset(w, 1.dp.toPx()),
                    strokeWidth = if (isMini) 0.8.dp.toPx() else 1.5.dp.toPx()
                )
                drawLine(
                    color = Color.Black.copy(alpha = 0.30f),
                    start = Offset(0f, h - 1.dp.toPx()),
                    end = Offset(w, h - 1.dp.toPx()),
                    strokeWidth = if (isMini) 1.dp.toPx() else 2.2.dp.toPx()
                )

                // Machined Dual Top Hinge Barrels (Clamshell top edge)
                if (!isMini) {
                    val hingeW = w * 0.125f
                    val hingeH = 8.dp.toPx()
                    val hingeInsetX = w * 0.165f
                    val hingeBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.62f),
                            Color(0xFFA0A4AF).copy(alpha = 0.52f),
                            Color(0xFF181A20).copy(alpha = 0.68f)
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

                // Multi-Step Deep Recessed Circular Compartment
                val wellCx = w * 0.5f
                val wellCy = h * (if (isMini) 0.50f else 0.52f)
                val wellR = minOf(w, h) * (if (isMini) 0.435f else 0.422f)
                val wellCenter = Offset(wellCx, wellCy)

                // Step A: Machined Thumb Finger-Scoop Cutout at 10:30 o'clock (Moondrop Discdream style)
                if (!isMini) {
                    val scoopAngle = -132.0 * (PI / 180.0)
                    val scoopCx = wellCx + (wellR * 0.96f * cos(scoopAngle)).toFloat()
                    val scoopCy = wellCy + (wellR * 0.96f * sin(scoopAngle)).toFloat()
                    val scoopR = wellR * 0.175f
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.52f),
                                Color(0xFF1A191B).copy(alpha = 0.34f),
                                Color.White.copy(alpha = 0.22f)
                            ),
                            start = Offset(scoopCx - scoopR, scoopCy - scoopR),
                            end = Offset(scoopCx + scoopR, scoopCy + scoopR)
                        ),
                        radius = scoopR,
                        center = Offset(scoopCx, scoopCy)
                    )
                }

                // Step B: Outer Chamfered Lip (dark top-left edge -> bright bottom-right catch-light)
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.56f),
                            Color.Black.copy(alpha = 0.14f),
                            Color.White.copy(alpha = 0.42f)
                        ),
                        start = Offset(wellCx - wellR, wellCy - wellR),
                        end = Offset(wellCx + wellR, wellCy + wellR)
                    ),
                    radius = wellR + (if (isMini) 0.9.dp.toPx() else 2.6.dp.toPx()),
                    center = wellCenter,
                    style = Stroke(width = if (isMini) 1.2.dp.toPx() else 3.2.dp.toPx())
                )

                // Step C: Deep Recessed Mechanical Floor (dark charcoal-tinted matte cavity)
                val floorColor = lerpColor(Color(0xFF141316), matteDark, 0.28f)
                drawCircle(
                    color = floorColor,
                    radius = wellR,
                    center = wellCenter
                )

                // Step D: Directional Top-Left Inner Cavity Wall Shadow (creates unmistakable 8mm depth!)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.00f to Color.Transparent,
                        0.72f to Color.Black.copy(alpha = 0.16f),
                        0.90f to Color.Black.copy(alpha = 0.54f),
                        1.00f to Color.Black.copy(alpha = 0.78f),
                        center = Offset(wellCx + wellR * 0.10f, wellCy + wellR * 0.12f),
                        radius = wellR * 1.04f
                    ),
                    radius = wellR,
                    center = wellCenter
                )

                // Step E: Recessed Optical Pickup Cutout Window on lower-right floor (visible through gap & inner hub)
                if (!isMini) {
                    val slotLeft = wellCx + wellR * 0.14f
                    val slotTop = wellCy + wellR * 0.24f
                    val slotW = wellR * 0.68f
                    val slotH = wellR * 0.26f
                    drawRoundRect(
                        color = Color(0xFF09090C),
                        topLeft = Offset(slotLeft, slotTop),
                        size = Size(slotW, slotH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.14f),
                        topLeft = Offset(slotLeft, slotTop),
                        size = Size(slotW, slotH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        style = Stroke(width = 0.9.dp.toPx())
                    )
                }

                // Step F: Directional Cast Shadow of the Hovering CD onto the Recessed Compartment Floor
                val cdRadius = wellR * 0.925f
                val cdShadowOffX = if (isMini) 0.8.dp.toPx() else 2.6.dp.toPx()
                val cdShadowOffY = if (isMini) 1.2.dp.toPx() else 4.2.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.Black.copy(alpha = 0.62f),
                        0.84f to Color.Black.copy(alpha = 0.42f),
                        1.0f to Color.Transparent,
                        center = Offset(wellCx + cdShadowOffX, wellCy + cdShadowOffY),
                        radius = cdRadius * 1.06f
                    ),
                    radius = cdRadius * 1.06f,
                    center = Offset(wellCx + cdShadowOffX, wellCy + cdShadowOffY)
                )

                // Micro chassis status LED (bottom-right: green playing, warm amber paused)
                if (!isMini) {
                    val ledCenter = Offset(w - 14.dp.toPx(), h - 12.dp.toPx())
                    val ledColor = if (playWhenReady && !lidOpenOverride) Color(0xFF4ADE80) else Color(0xFFFBBF24)
                    drawCircle(color = ledColor.copy(alpha = 0.36f), radius = 5.5.dp.toPx(), center = ledCenter)
                    drawCircle(color = ledColor, radius = 2.6.dp.toPx(), center = ledCenter)
                }
            }

            // 2. Hovering Optical CD seated inside the recessed cavity (sized slightly smaller than wellR for realistic rim gap!)
            Box(
                modifier = Modifier
                    .fillMaxSize(if (isMini) 0.78f else 0.77f)
                    .padding(top = if (isMini) 0.dp else 6.dp)
                    .graphicsLayer {
                        val s = slideOffsetProvider()
                        if (s != 0f) {
                            translationX = s * size.width * 1.08f
                            rotationZ = s * 20f
                            alpha = (1f - abs(s) * 0.85f).coerceIn(0f, 1f)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                // 2A. ROTATING LAYER: Base disc backing + 50% Center Artwork + 3-detent spindle bearings
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .graphicsLayer {
                            rotationZ = rotationProvider()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // GPU-cached metallic disc backing + fine micro-grooves
                    androidx.compose.runtime.key(discMaterial, isMini) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithCache {
                                    val cdLayer = obtainGraphicsLayer()
                                    val r = size.minDimension / 2f
                                    val center = Offset(size.width / 2f, size.height / 2f)
                                    val isGold = discMaterial == DiscMaterial.GOLD_RECORD

                                    val backingBrush = if (isGold) {
                                        Brush.radialGradient(
                                            0.0f to Color(0xFFFEF08A),
                                            0.55f to Color(0xFFD9A324),
                                            0.90f to Color(0xFFB47B14),
                                            1.0f to Color(0xFFFDE047),
                                            center = center,
                                            radius = r
                                        )
                                    } else {
                                        Brush.radialGradient(
                                            0.0f to Color(0xFFE5E9F0),
                                            0.55f to Color(0xFFD0D7E2),
                                            0.90f to Color(0xFFB4BDCB),
                                            1.0f to Color(0xFFEFF3F8),
                                            center = center,
                                            radius = r
                                        )
                                    }

                                    cdLayer.record {
                                        drawCircle(brush = backingBrush, radius = r, center = center)
                                        // Subtle data track zone micro-rings
                                        if (!isMini) {
                                            for (ringFrac in listOf(0.42f, 0.51f, 0.60f, 0.70f, 0.80f, 0.90f)) {
                                                drawCircle(
                                                    color = Color.White.copy(alpha = 0.22f),
                                                    radius = r * ringFrac,
                                                    center = center,
                                                    style = Stroke(width = 0.65.dp.toPx())
                                                )
                                            }
                                            // Lead-out mirror band near rim
                                            drawCircle(
                                                color = Color.Black.copy(alpha = 0.10f),
                                                radius = r * 0.955f,
                                                center = center,
                                                style = Stroke(width = 1.dp.toPx())
                                            )
                                        }
                                    }
                                    onDrawBehind { drawLayer(cdLayer) }
                                }
                        )
                    }

                    // Center Album Artwork — strictly 35% of CD diameter
                    Box(
                        modifier = Modifier
                            .fillMaxSize(0.35f)
                            .clip(CircleShape)
                            .border(
                                width = if (isMini) 0.7.dp else 1.25.dp,
                                color = Color.White.copy(alpha = 0.82f),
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

                    // Rotating 3-detent clamping ball bearings on the spindle hub
                    if (!isMini) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2f
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val detentR = r * 0.125f
                            for (k in 0..2) {
                                val ang = (k * 120.0) * (PI / 180.0)
                                val bx = cx + (detentR * cos(ang)).toFloat()
                                val by = cy + (detentR * sin(ang)).toFloat()
                                drawCircle(color = Color(0xFFE2E8F0), radius = 1.7.dp.toPx(), center = Offset(bx, by))
                            }
                        }
                    }
                }

                // 2B. FIXED WORLD-LIGHT LAYER (does NOT rotate rigidly with disc!):
                // Real anisotropic conic metallic specular + holographic diffraction + clear inner hub + spindle cap
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                ) {
                    val r = size.minDimension / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val tx = if (reducedMotion || isMini) 0.12f else (parallax?.tiltX ?: 0.12f)
                    val ty = if (reducedMotion || isMini) 0.08f else (parallax?.tiltY ?: 0.08f)
                    val lightAngle = (tx * 42f + ty * 24f) - 34f

                    // Anisotropic brushed-aluminum conic specular cones (two opposing bright light wedges)
                    rotate(degrees = lightAngle, pivot = center) {
                        val anisotropicSpecular = Brush.sweepGradient(
                            colorStops = arrayOf(
                                0.00f to Color.White.copy(alpha = 0.56f),
                                0.07f to Color.White.copy(alpha = 0.12f),
                                0.22f to Color(0xFF1E293B).copy(alpha = 0.22f),
                                0.36f to Color.White.copy(alpha = 0.10f),
                                0.50f to Color.White.copy(alpha = 0.52f),
                                0.58f to Color.White.copy(alpha = 0.10f),
                                0.74f to Color(0xFF1E293B).copy(alpha = 0.24f),
                                0.88f to Color.White.copy(alpha = 0.14f),
                                1.00f to Color.White.copy(alpha = 0.56f)
                            ),
                            center = center
                        )
                        // Draw specular across the full exposed reflective optical ring (0.35R..1.0R)
                        drawCircle(
                            brush = anisotropicSpecular,
                            radius = r * 0.675f,
                            center = center,
                            style = Stroke(width = r * 0.65f)
                        )

                        // Holographic optical diffraction bands hugging the bright specular cones
                        val diffraction = Brush.sweepGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                0.04f to Color(0xFF38BDF8).copy(alpha = 0.38f),
                                0.09f to Color(0xFFF472B6).copy(alpha = 0.42f),
                                0.14f to Color(0xFFFACC15).copy(alpha = 0.32f),
                                0.19f to Color.Transparent,
                                0.50f to Color.Transparent,
                                0.54f to Color(0xFF34D399).copy(alpha = 0.34f),
                                0.59f to Color(0xFFA78BFA).copy(alpha = 0.40f),
                                0.64f to Color(0xFFFB923C).copy(alpha = 0.28f),
                                0.69f to Color.Transparent,
                                1.00f to Color.Transparent
                            ),
                            center = center
                        )
                        drawCircle(
                            brush = diffraction,
                            radius = r * 0.675f,
                            center = center,
                            style = Stroke(width = r * 0.63f)
                        )
                    }

                    // Crisp polycarbonate outer rim edge (bright top-left, dark bottom-right refraction)
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.88f),
                                Color.White.copy(alpha = 0.25f),
                                Color.Black.copy(alpha = 0.35f)
                            ),
                            start = Offset(center.x - r, center.y - r),
                            end = Offset(center.x + r, center.y + r)
                        ),
                        radius = r - (if (isMini) 0.5.dp.toPx() else 1.2.dp.toPx()),
                        center = center,
                        style = Stroke(width = if (isMini) 1.dp.toPx() else 1.8.dp.toPx())
                    )

                    // Inner clear polycarbonate clamping hub + molded stacking ridge + machined dark spindle
                    drawCircle(
                        color = Color(0xFF121216).copy(alpha = 0.38f),
                        radius = r * 0.215f,
                        center = center
                    )
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0.22f)),
                            start = Offset(center.x - r * 0.215f, center.y - r * 0.215f),
                            end = Offset(center.x + r * 0.215f, center.y + r * 0.215f)
                        ),
                        radius = r * 0.215f,
                        center = center,
                        style = Stroke(width = if (isMini) 0.7.dp.toPx() else 1.25.dp.toPx())
                    )
                    // Raised polycarbonate stacking ring
                    if (!isMini) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.40f),
                            radius = r * 0.175f,
                            center = center,
                            style = Stroke(width = 0.85.dp.toPx())
                        )
                    }
                    // Machined dark gunmetal spindle hub
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF4B4B56), Color(0xFF18181D), Color(0xFF0A0A0C)),
                            center = Offset(center.x - r * 0.025f, center.y - r * 0.025f),
                            radius = r * 0.125f
                        ),
                        radius = r * 0.125f,
                        center = center
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.36f),
                        radius = r * 0.125f,
                        center = center,
                        style = Stroke(width = if (isMini) 0.5.dp.toPx() else 0.95.dp.toPx())
                    )
                    drawCircle(color = matteLight.copy(alpha = 0.90f), radius = r * 0.046f, center = center)
                }

                // 2C. Gliding Radial Optical Laser Sled (full stage only)
                if (showLaserSled) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val railY = cy + r * 0.44f
                        val railStart = cx + r * 0.28f
                        val railEnd = cx + r * 0.88f

                        drawLine(
                            color = Color.Black.copy(alpha = 0.45f),
                            start = Offset(railStart, railY),
                            end = Offset(railEnd, railY),
                            strokeWidth = 3.6.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = Color.White.copy(alpha = 0.56f),
                            start = Offset(railStart, railY),
                            end = Offset(railEnd, railY),
                            strokeWidth = 1.3.dp.toPx(),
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
                            radius = 2.4.dp.toPx(),
                            center = Offset(lx, railY)
                        )
                    }
                }
            }

            // Soft dynamic shadow cast downward onto matte base when the top-hinged lid swings open (draw-phase only)
            if (!isMini) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val lidOpenFrac = (lidAngleState.value / 36f).coerceIn(0f, 1f)
                    if (lidOpenFrac > 0.005f) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.26f * lidOpenFrac),
                                0.55f to Color.Black.copy(alpha = 0.08f * lidOpenFrac),
                                1.0f to Color.Transparent
                            ),
                            topLeft = Offset(0f, 12.dp.toPx() * lidOpenFrac),
                            size = Size(size.width, size.height * 0.86f)
                        )
                    }
                }
            }
        }

        // 3. Top-Hinged Optical-Grade Polycarbonate Clamshell Lid
        // Crystal-clear interior (zero milky wash), real Fresnel edge refraction, and feathered tilt/hinge light sweep
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 0.02f)
                    rotationX = lidAngleState.value
                    cameraDistance = 14f * density
                }
                .clip(caseShape)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val lidOpenFrac = (lidAngleState.value / 36f).coerceIn(0f, 1f)
                val tx = if (reducedMotion || isMini) 0f else (parallax?.tiltX ?: 0f)
                val ty = if (reducedMotion || isMini) 0f else (parallax?.tiltY ?: 0f)

                // A. Ultra-subtle optical glass Fresnel tint (crystal clear in center, faint cool catch near top/bottom edges)
                val topFresnelAlpha = (if (isDark) 0.08f else 0.13f) + lidOpenFrac * 0.06f
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to Color.White.copy(alpha = topFresnelAlpha),
                        0.16f to Color.White.copy(alpha = 0.015f),
                        0.84f to Color.Transparent,
                        1.00f to Color(0xFFE2E8F0).copy(alpha = if (isDark) 0.07f else 0.10f)
                    )
                )

                // B. Soft Feathered Environmental Window/Sky Reflection (smooth bell-curve gradient, ZERO hard triangle edges)
                // Glides organically across the polycarbonate surface as the lid opens or phone tilts
                val sweepShiftX = (tx * w * 0.24f) + (lidOpenFrac * w * 0.08f)
                val sweepShiftY = (ty * h * 0.22f) - (lidOpenFrac * h * 0.26f)
                val peakAlpha = (if (isDark) 0.13f else 0.20f) + lidOpenFrac * 0.05f
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.18f to Color.Transparent,
                            0.30f to Color.White.copy(alpha = peakAlpha * 0.42f),
                            0.38f to Color.White.copy(alpha = peakAlpha),
                            0.46f to Color.White.copy(alpha = peakAlpha * 0.26f),
                            0.55f to Color.Transparent,
                            0.74f to Color.Transparent,
                            0.81f to Color.White.copy(alpha = peakAlpha * 0.32f),
                            0.88f to Color.Transparent,
                            1.00f to Color.Transparent
                        ),
                        start = Offset(-w * 0.12f + sweepShiftX, -h * 0.08f + sweepShiftY),
                        end = Offset(w * 0.96f + sweepShiftX, h * 0.98f + sweepShiftY)
                    )
                )

                // C. Subtle grazing-angle rim glow near bottom edge when lid tilts up toward overhead light
                if (lidOpenFrac > 0.02f && !isMini) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.72f to Color.Transparent,
                            0.94f to Color.White.copy(alpha = 0.14f * lidOpenFrac),
                            1.00f to Color.White.copy(alpha = 0.34f * lidOpenFrac)
                        )
                    )
                }

                // D. Physical Polycarbonate Wall-Thickness Internal Refraction & Crisp Outer Chamfer
                val outerCorner = CornerRadius(cornerRadiusDp.dp.toPx(), cornerRadiusDp.dp.toPx())
                // Outer directional refractive rim (bright top-left catch-light -> dark bottom-right acrylic edge)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to Color.White.copy(alpha = if (isDark) 0.56f else 0.84f),
                            0.32f to Color.White.copy(alpha = if (isDark) 0.22f else 0.36f),
                            0.68f to Color.Black.copy(alpha = if (isDark) 0.26f else 0.16f),
                            1.00f to Color.Black.copy(alpha = if (isDark) 0.44f else 0.28f)
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    ),
                    cornerRadius = outerCorner,
                    style = Stroke(width = if (isMini) 0.9.dp.toPx() else 1.6.dp.toPx())
                )

                if (!isMini) {
                    // Secondary internal-reflection glass thickness wall (2.8dp inset, shifts subtly with tilt/lid)
                    val inset = 2.8.dp.toPx()
                    val innerOffY = lidOpenFrac * 1.4.dp.toPx()
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFE0F2FE).copy(alpha = if (isDark) 0.16f else 0.30f),
                                Color.White.copy(alpha = 0.05f),
                                Color.White.copy(alpha = if (isDark) 0.14f else 0.26f)
                            ),
                            start = Offset(inset, inset + innerOffY),
                            end = Offset(w - inset, h - inset)
                        ),
                        topLeft = Offset(inset, inset + innerOffY),
                        size = Size(w - inset * 2f, (h - inset * 2f - innerOffY).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        style = Stroke(width = 0.85.dp.toPx())
                    )

                    // Subtle molded circular magnetic clamp ring in the lid center (barely-there clear refraction)
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.12f else 0.22f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.10f)
                            ),
                            start = Offset(w * 0.40f, h * 0.42f),
                            end = Offset(w * 0.60f, h * 0.62f)
                        ),
                        radius = size.minDimension * 0.115f,
                        center = Offset(w * 0.5f, h * 0.52f),
                        style = Stroke(width = 0.9.dp.toPx())
                    )

                    // Subtle etched acrylic bottom lift tab (translucent ridge, not solid white bar)
                    val notchW = 32.dp.toPx()
                    val notchH = 3.2.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.54f),
                                Color.White.copy(alpha = 0.16f)
                            ),
                            startY = h - notchH - 1.5.dp.toPx(),
                            endY = h - 1.5.dp.toPx()
                        ),
                        topLeft = Offset((w - notchW) * 0.5f, h - notchH - 1.5.dp.toPx()),
                        size = Size(notchW, notchH),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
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
    val rawAccent = LocalVinylDynamicAccent.current
    val accent by animateColorAsState(
        targetValue = rawAccent,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 360, easing = FastOutSlowInEasing),
        label = "opticalShadowAccent"
    )
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shadowTextures = remember { StageShadowTextures.obtain() }
    val parallax = LocalParallaxTilt.current
    val songBridge = LocalSongBridgeController.current
    val latestPlayWhenReady by rememberUpdatedState(playWhenReady)

    val floatLiftState = animateFloatAsState(
        targetValue = if (playWhenReady) 1f else 0f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.78f, stiffness = 240f),
        label = "opticalFloatLift"
    )
    val parallaxWeightState = animateFloatAsState(
        targetValue = if (songBridge?.isFlying == true || reducedMotion) 0f else 1f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "opticalParallaxBlend"
    )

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
        // Soft GPU-Blurred Floating Ambient + Contact Drop Shadow (matches PhysicalVinylStage flagship float)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = caseVisAlpha }
        ) {
            val lift = floatLiftState.value
            val floatScale = lerp(0.965f, 1.0f, lift)
            val side = size.minDimension * 0.86f * floatScale
            val liftOffsetY = lerp(3.dp.toPx(), -3.dp.toPx(), lift)
            val pw = parallaxWeightState.value
            val pShiftX = (parallax?.tiltX ?: 0f) * -4.2.dp.toPx() * pw
            val pShiftY = (parallax?.tiltY ?: 0f) * -4.2.dp.toPx() * pw

            drawCachedSleeveShadow(
                shadows = shadowTextures,
                centerX = size.width * 0.5f,
                centerY = size.height * 0.5f + liftOffsetY,
                sleeveSidePx = side,
                lift = lift,
                strength = 1f,
                tintedShadow = computeTintedShadowColor(accent, isDark),
                isDark = isDark,
                parallaxOffsetX = pShiftX,
                parallaxOffsetY = pShiftY
            )
        }

        // Floating Top-Hinged Matte Clamshell + Glitch-Free Spinning Center-Artwork CD
        OpticalJewelCaseSurface(
            artworkUri = displayedArtUri,
            rotationProvider = { spin.opticalAngle },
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
                .graphicsLayer {
                    val lift = floatLiftState.value
                    val floatScale = lerp(0.965f, 1.0f, lift)
                    val pw = parallaxWeightState.value
                    scaleX = floatScale
                    scaleY = floatScale
                    translationX = (parallax?.tiltX ?: 0f) * 3.2.dp.toPx() * pw
                    translationY = lerp(3.dp.toPx(), -3.dp.toPx(), lift) + (parallax?.tiltY ?: 0f) * 3.2.dp.toPx() * pw
                    rotationY = (parallax?.tiltX ?: 0f) * 2.2f * pw
                    rotationX = (parallax?.tiltY ?: 0f) * -2.2f * pw
                    cameraDistance = 20f * density
                    alpha = caseVisAlpha
                }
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
