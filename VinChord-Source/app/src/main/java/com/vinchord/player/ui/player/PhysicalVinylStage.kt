package com.vinchord.player.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import com.vinchord.player.data.local.PauseBehavior
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import com.vinchord.player.data.local.PlayerStageTheme
import com.vinchord.player.data.local.DiscMaterial
import com.vinchord.player.ui.components.LocalParallaxTilt
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.VinylCardboard
import com.vinchord.player.ui.theme.VinylCharcoal
import com.vinchord.player.ui.theme.VinylIvory
import com.vinchord.player.ui.theme.VinylSleeveShape
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs

internal const val STAGE_PAUSED_SCALE = 0.88f
internal const val STAGE_PLAYING_SCALE = 1.0f
internal const val STAGE_PAUSED_LIFT_DP = 4f
internal const val STAGE_PLAYING_LIFT_DP = -3f

// Refined iPhone-style 3D parallax calibration: subtle, cohesive, and unmistakable
private const val SLEEVE_PARALLAX_SHIFT_DP = 4.2f
private const val SLEEVE_PARALLAX_TILT_DEG = 2.6f
private const val DISC_PARALLAX_SHIFT_DP = 2.2f
private const val DISC_PARALLAX_TILT_DEG = 1.1f
private const val SHADOW_PARALLAX_SHIFT_DP = 4.5f
private const val STAGE_CAMERA_DISTANCE_FACTOR = 20f

internal fun stageSleeveScale(lift: Float): Float =
    lerp(STAGE_PAUSED_SCALE, STAGE_PLAYING_SCALE, lift)

internal fun stageSleeveOffsetYDp(lift: Float): Float =
    lerp(STAGE_PAUSED_LIFT_DP, STAGE_PLAYING_LIFT_DP, lift)

internal fun computeTintedShadowColor(stageAccent: Color, isDark: Boolean): Color {
    val baseCharcoal = if (isDark) Color(0xFF0A0604) else Color(0xFF24160C)
    return lerpColor(baseCharcoal, stageAccent, if (isDark) 0.14f else 0.22f)
}

@Composable
fun PhysicalVinylStage(
    trackId: Long?,
    sleeveArtworkUri: String,
    labelArtworkUri: String,
    playWhenReady: Boolean,
    isScrubbing: Boolean,
    hasActiveTrack: Boolean,
    pauseBehavior: PauseBehavior,
    reducedMotion: Boolean,
    externalScrubRotationDeg: Float,
    spin: DiscSpinState,
    extractProgress: () -> Float,
    discVisible: () -> Boolean,
    anchors: DiscAnchors,
    onPauseRequested: () -> Unit,
    onPlayRequested: () -> Unit,
    onVerticalDragDelta: (Float) -> Unit = {},
    onVerticalDragStopped: (Float) -> Unit = {},
    sleeveFlightProgress: () -> Float = { 0f },
    sleeveVisible: () -> Boolean = { true },
    manualVinylScrubbing: Boolean = false,
    onVinylScrubDeltaMs: (Long) -> Unit = {},
    stageTheme: PlayerStageTheme = PlayerStageTheme.VINYL_SLEEVE,
    discMaterial: DiscMaterial = DiscMaterial.OBSIDIAN_VINYL,
    playbackProgress: Float = 0f,
    modifier: Modifier = Modifier
) {
    if (stageTheme == PlayerStageTheme.OPEN_PLATTER) {
        OpenPlatterStage(
            trackId = trackId,
            labelArtworkUri = labelArtworkUri.ifBlank { sleeveArtworkUri },
            playWhenReady = playWhenReady,
            isScrubbing = isScrubbing,
            hasActiveTrack = hasActiveTrack,
            playbackProgress = playbackProgress,
            discMaterial = discMaterial,
            reducedMotion = reducedMotion,
            spin = spin,
            anchors = anchors,
            discVisible = discVisible,
            sleeveVisible = sleeveVisible,
            onPauseRequested = onPauseRequested,
            onPlayRequested = onPlayRequested,
            onVinylScrubDeltaMs = onVinylScrubDeltaMs,
            modifier = modifier
        )
        return
    }
    if (stageTheme == PlayerStageTheme.OPTICAL_DECK) {
        OpticalDeckStage(
            trackId = trackId,
            labelArtworkUri = labelArtworkUri.ifBlank { sleeveArtworkUri },
            playWhenReady = playWhenReady,
            playbackProgress = playbackProgress,
            discMaterial = discMaterial,
            reducedMotion = reducedMotion,
            spin = spin,
            anchors = anchors,
            sleeveVisible = sleeveVisible,
            onPauseRequested = onPauseRequested,
            onPlayRequested = onPlayRequested,
            onVerticalDragDelta = onVerticalDragDelta,
            onVerticalDragStopped = onVerticalDragStopped,
            modifier = modifier
        )
        return
    }
    if (stageTheme == PlayerStageTheme.LIQUID_GLASS) {
        LiquidGlassStage(
            trackId = trackId,
            sleeveArtworkUri = sleeveArtworkUri,
            playWhenReady = playWhenReady,
            hasActiveTrack = hasActiveTrack,
            reducedMotion = reducedMotion,
            anchors = anchors,
            sleeveVisible = sleeveVisible,
            onPauseRequested = onPauseRequested,
            onPlayRequested = onPlayRequested,
            onVerticalDragDelta = onVerticalDragDelta,
            onVerticalDragStopped = onVerticalDragStopped,
            modifier = modifier
        )
        return
    }

    val scope = rememberCoroutineScope()
    var isDraggingDisc by remember { mutableStateOf(false) }

    LaunchedEffect(isDraggingDisc, isScrubbing) {
        spin.frozen = isDraggingDisc || isScrubbing
    }
    DisposableEffect(Unit) {
        onDispose { spin.frozen = false }
    }

    var lastExternalDeg by remember { mutableFloatStateOf(externalScrubRotationDeg) }
    LaunchedEffect(externalScrubRotationDeg) {
        val delta = externalScrubRotationDeg - lastExternalDeg
        lastExternalDeg = externalScrubRotationDeg
        if (abs(delta) > 0.01f) {
            spin.addAngle(delta)
        }
    }

    val keepExposed = playWhenReady || isScrubbing
    val baseExposeFraction = when {
        !hasActiveTrack -> 0f
        keepExposed -> 0.68f
        pauseBehavior == PauseBehavior.PARTIALLY_EXPOSED -> 0.30f
        else -> 0f
    }

    val songBridge = LocalSongBridgeController.current
    val liveExpose = remember { Animatable(baseExposeFraction) }
    var lastCommittedTrackId by remember { mutableStateOf(trackId) }

    val targetLift = if (hasActiveTrack && keepExposed) 1f else 0f
    val liftProgress = remember { Animatable(targetLift) }
    LaunchedEffect(targetLift, reducedMotion, songBridge?.isOpening) {
        if (songBridge?.usedBridgeForCurrentOpen == true && songBridge.isOpening) {
            // Keep stage pre-settled to target lift so SleeveFlightBridgeOverlay handoff is pixel-locked
            liftProgress.snapTo(targetLift)
        } else {
            liftProgress.animateTo(
                targetValue = targetLift,
                animationSpec = if (reducedMotion) Motion.reduced() else spring(dampingRatio = 0.72f, stiffness = 260f)
            )
        }
    }

    LaunchedEffect(trackId, baseExposeFraction, isDraggingDisc, reducedMotion) {
        if (isDraggingDisc) return@LaunchedEffect
        val trackChanged = trackId != null && lastCommittedTrackId != null && trackId != lastCommittedTrackId
        lastCommittedTrackId = trackId
        if (songBridge?.usedBridgeForCurrentOpen == true && (songBridge.isFlying || songBridge.discReveal.value < 0.99f)) {
            // Bridge owns the 2-beat reveal — keep liveExpose at target immediately so discReveal drives 0f -> baseExposeFraction
            liveExpose.snapTo(baseExposeFraction)
        } else if (trackChanged && !reducedMotion) {
            liveExpose.snapTo(0f)
            kotlinx.coroutines.delay(95)
            liveExpose.animateTo(
                targetValue = baseExposeFraction,
                animationSpec = Motion.sheet()
            )
        } else {
            liveExpose.animateTo(
                targetValue = baseExposeFraction,
                animationSpec = if (reducedMotion) Motion.reduced() else Motion.sheet()
            )
        }
    }

    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val sleeveSizeDp = STAGE_SLEEVE_DP.dp
    val discDiameterDp = STAGE_DISC_DP.dp
    val sleevePx = with(density) { sleeveSizeDp.toPx() }
    val discPx = with(density) { discDiameterDp.toPx() }
    val separationPx = with(density) { STAGE_SEPARATION_DP.dp.toPx() }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shadowTextures = remember { StageShadowTextures.obtain() }

    // Smoothly blend parallax in after a tap-to-play flight lands so there is zero position/tilt pop on handoff
    val parallaxWeight by animateFloatAsState(
        targetValue = if (songBridge?.isFlying == true || reducedMotion) 0f else 1f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "stageParallaxBlend"
    )

    // Keep previous non-blank sleeve URI painted underneath so cold disk decodes never flash bare cardboard
    var retainedSleeveUri by remember { mutableStateOf(sleeveArtworkUri) }
    LaunchedEffect(sleeveArtworkUri) {
        if (sleeveArtworkUri.isNotBlank() && sleeveArtworkUri != retainedSleeveUri) {
            retainedSleeveUri = sleeveArtworkUri
        }
    }

    fun currentExpose(): Float {
        val bridgeReveal = if (songBridge?.usedBridgeForCurrentOpen == true) songBridge.discReveal.value else 1f
        return (lerp(liveExpose.value, EXTRACT_FULL, extractProgress()) * bridgeReveal).coerceIn(0f, 1.18f)
    }

    fun discShiftPx(): Float = symmetricDiscShiftPx(currentExpose(), separationPx, sleevePx, discPx)

    fun sleeveShiftPx(): Float = symmetricSleeveShiftPx(currentExpose(), separationPx, sleevePx, discPx)

    fun sleeveFlightTranslationPx(): Float {
        val ft = FastOutSlowInEasing.transform(sleeveFlightProgress().coerceIn(0f, 1f))
        return -ft * screenWidthPx * 0.72f
    }

    fun sleeveFlightAlpha(): Float {
        val ft = FastOutSlowInEasing.transform(sleeveFlightProgress().coerceIn(0f, 1f))
        return (1f - ft * 1.18f).coerceIn(0f, 1f)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(sleeveSizeDp + 34.dp)
                .onGloballyPositioned { anchors.stageCoords = it }
                .pointerInput(hasActiveTrack, playWhenReady) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var totalX = 0f
                        var totalY = 0f
                        var axis = 0
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (axis == 1) {
                                    val v = liveExpose.value
                                    val targetAfterRelease = when {
                                        playWhenReady && v < 0.36f -> {
                                            onPauseRequested()
                                            if (pauseBehavior == PauseBehavior.PARTIALLY_EXPOSED) 0.30f else 0f
                                        }
                                        !playWhenReady && v > 0.34f -> {
                                            onPlayRequested()
                                            0.68f
                                        }
                                        else -> baseExposeFraction
                                    }
                                    isDraggingDisc = false
                                    scope.launch {
                                        liveExpose.animateTo(
                                            targetAfterRelease,
                                            if (reducedMotion) Motion.reduced() else Motion.sheet()
                                        )
                                    }
                                } else if (axis == 2) {
                                    onVerticalDragStopped(tracker.calculateVelocity().y)
                                }
                                break
                            }
                            val delta = change.position - change.previousPosition
                            tracker.addPosition(change.uptimeMillis, change.position)
                            if (axis == 0) {
                                totalX += delta.x
                                totalY += delta.y
                                if (abs(totalX) > slop || abs(totalY) > slop) {
                                    if (abs(totalX) > abs(totalY) * 1.15f && hasActiveTrack) {
                                        // Horizontal drag is exclusively disc push/pull to pause/play (no scratch-seek conflict)
                                        axis = 1
                                        isDraggingDisc = true
                                    } else {
                                        axis = 2
                                    }
                                }
                            }
                            if (axis == 1) {
                                change.consume()
                                val nextExp = (liveExpose.value + (delta.x * 0.90f) / (separationPx * 0.75f)).coerceIn(0f, 1.02f)
                                scope.launch(start = CoroutineStart.UNDISPATCHED) { liveExpose.snapTo(nextExp) }
                            } else if (axis == 2) {
                                change.consume()
                                onVerticalDragDelta(delta.y)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val rawStageAccent = LocalVinylDynamicAccent.current
            val stageAccent by animateColorAsState(
                targetValue = rawStageAccent,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                label = "stageShadowAccent"
            )
            val parallax = LocalParallaxTilt.current
            val bgLum = MaterialTheme.colorScheme.background.luminance()
            val isAmoled = bgLum < 0.015f
            val densityPx = density.density

            // GPU-only ambient halo + pre-baked dual-layer shadows (0 ms CPU blur per frame)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .requiredHeight(sleeveSizeDp + 104.dp)
            ) {
                val lift = liftProgress.value
                val clampedLift = lift.coerceIn(0f, 1f)
                val liftScale = stageSleeveScale(lift)
                val liftOffsetYPx = stageSleeveOffsetYDp(lift).dp.toPx()

                val cx = size.width / 2f
                val cy = size.height / 2f + liftOffsetYPx
                val scaledSleevePx = sleevePx * liftScale
                val scaledDiscPx = discPx * liftScale
                val dShift = discShiftPx() * liftScale
                val sShift = sleeveShiftPx() * liftScale + sleeveFlightTranslationPx()
                val sleeveAlpha = if (sleeveVisible()) sleeveFlightAlpha() else 0f

                val tx = (parallax?.tiltX ?: 0f) * parallaxWeight
                val ty = (parallax?.tiltY ?: 0f) * parallaxWeight
                val haloShiftX = tx * 8.dp.toPx()
                val haloShiftY = ty * 8.dp.toPx()
                // Shadow moves slightly opposite to the lifted sleeve for genuine physical 3D depth
                val sleeveShadowPxX = tx * SHADOW_PARALLAX_SHIFT_DP.dp.toPx()
                val sleeveShadowPxY = ty * SHADOW_PARALLAX_SHIFT_DP.dp.toPx()
                val discShadowPxX = tx * (SHADOW_PARALLAX_SHIFT_DP * 0.65f).dp.toPx()
                val discShadowPxY = ty * (SHADOW_PARALLAX_SHIFT_DP * 0.65f).dp.toPx()

                // Soft behind-the-sleeve ambient halo (strictly behind artwork; fades cleanly into #000000 on AMOLED)
                if (sleeveAlpha > 0.02f) {
                    val haloPeak = when {
                        isAmoled -> 0.14f
                        isDark -> 0.18f
                        else -> 0.11f
                    } * sleeveAlpha * lerp(0.78f, 1.0f, clampedLift)
                    val haloMid = haloPeak * 0.36f
                    val haloCenter = Offset(cx + sShift + haloShiftX, cy + haloShiftY)
                    val haloRadius = scaledSleevePx * 0.82f
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to stageAccent.copy(alpha = haloPeak),
                            0.48f to stageAccent.copy(alpha = haloMid),
                            1.0f to Color.Transparent,
                            center = haloCenter,
                            radius = haloRadius
                        ),
                        radius = haloRadius,
                        center = haloCenter
                    )
                }

                if (sleeveAlpha > 0.01f) {
                    val tintedShadow = computeTintedShadowColor(stageAccent, isDark)
                    val expose = currentExpose()
                    if (discVisible() && expose > 0.02f) {
                        val discShadowFade = ((expose - 0.02f) / 0.18f).coerceIn(0f, 1f) * sleeveAlpha
                        drawCachedDiscShadow(
                            shadows = shadowTextures,
                            centerX = cx + dShift,
                            centerY = cy,
                            discDiameterPx = scaledDiscPx,
                            lift = clampedLift,
                            strength = discShadowFade,
                            tintedShadow = tintedShadow,
                            isDark = isDark,
                            parallaxOffsetX = discShadowPxX,
                            parallaxOffsetY = discShadowPxY
                        )
                    }
                    drawCachedSleeveShadow(
                        shadows = shadowTextures,
                        centerX = cx + sShift,
                        centerY = cy,
                        sleeveSidePx = scaledSleevePx,
                        lift = clampedLift,
                        strength = sleeveAlpha,
                        tintedShadow = tintedShadow,
                        isDark = isDark,
                        parallaxOffsetX = sleeveShadowPxX,
                        parallaxOffsetY = sleeveShadowPxY
                    )
                }
            }

            // Spinning vinyl disc: 100% GPU translation + subtle cohesive 3D tilt (zero layout-phase offset jitter)
            Box(
                modifier = Modifier
                    .size(discDiameterDp)
                    .graphicsLayer {
                        val lift = liftProgress.value
                        val liftScale = stageSleeveScale(lift)
                        val tx = (parallax?.tiltX ?: 0f) * parallaxWeight
                        val ty = (parallax?.tiltY ?: 0f) * parallaxWeight
                        scaleX = liftScale
                        scaleY = liftScale
                        translationX = discShiftPx() * liftScale - tx * DISC_PARALLAX_SHIFT_DP * densityPx
                        translationY = stageSleeveOffsetYDp(lift) * densityPx - ty * DISC_PARALLAX_SHIFT_DP * densityPx
                        rotationY = -tx * DISC_PARALLAX_TILT_DEG
                        rotationX = ty * DISC_PARALLAX_TILT_DEG
                        cameraDistance = STAGE_CAMERA_DISTANCE_FACTOR * densityPx
                        alpha = if (discVisible()) 1f else 0f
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

            val sleeveRimBrush = remember(isDark, isAmoled) {
                if (isDark) {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isAmoled) 0.18f else 0.15f),
                            Color.White.copy(alpha = if (isAmoled) 0.06f else 0.04f)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.55f),
                            Color.Black.copy(alpha = 0.09f)
                        )
                    )
                }
            }

            // Album sleeve: 100% GPU translation + subtle iPhone-style 3D tilt & dynamic light sheen
            Box(
                modifier = Modifier
                    .size(sleeveSizeDp)
                    .graphicsLayer {
                        val lift = liftProgress.value
                        val liftScale = stageSleeveScale(lift)
                        val tx = (parallax?.tiltX ?: 0f) * parallaxWeight
                        val ty = (parallax?.tiltY ?: 0f) * parallaxWeight
                        scaleX = liftScale
                        scaleY = liftScale
                        translationX = sleeveShiftPx() * liftScale + sleeveFlightTranslationPx() - tx * SLEEVE_PARALLAX_SHIFT_DP * densityPx
                        translationY = stageSleeveOffsetYDp(lift) * densityPx - ty * SLEEVE_PARALLAX_SHIFT_DP * densityPx
                        rotationY = -tx * SLEEVE_PARALLAX_TILT_DEG
                        rotationX = ty * SLEEVE_PARALLAX_TILT_DEG
                        cameraDistance = STAGE_CAMERA_DISTANCE_FACTOR * densityPx
                        alpha = if (sleeveVisible()) sleeveFlightAlpha() else 0f
                    }
                    .clip(VinylSleeveShape)
                    .background(VinylCardboard)
                    .border(width = 0.85.dp, brush = sleeveRimBrush, shape = VinylSleeveShape)
            ) {
                // Keep prior artwork underneath during track switches so cold decodes never flash cardboard
                if (retainedSleeveUri.isNotBlank() && retainedSleeveUri != sleeveArtworkUri) {
                    val prevReq = rememberVinylArtRequest(retainedSleeveUri, VinylArtBucket.HERO_720, VinylArtBucket.GRID_320)
                    AsyncImage(
                        model = prevReq,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (sleeveArtworkUri.isNotBlank()) {
                    val sleeveReq = rememberVinylArtRequest(
                        uri = sleeveArtworkUri,
                        bucket = VinylArtBucket.HERO_720,
                        placeholderBucket = VinylArtBucket.GRID_320,
                        crossfadeMs = 150
                    )
                    AsyncImage(
                        model = sleeveReq,
                        contentDescription = "Album sleeve artwork",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    PlaceholderSleeveArt()
                }

                // Subtle iPhone-style specular light catch that glides across the sleeve with tilt
                if (!reducedMotion) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val tx = (parallax?.tiltX ?: 0f) * parallaxWeight
                        val ty = (parallax?.tiltY ?: 0f) * parallaxWeight
                        val tiltMag = (abs(tx) + abs(ty)).coerceIn(0f, 1.4f)
                        val basePeak = if (isDark) 0.065f else 0.10f
                        val dynamicPeak = (basePeak + tiltMag * 0.045f).coerceAtMost(if (isDark) 0.12f else 0.17f)
                        val highlightCenter = Offset(
                            x = size.width * (0.28f - tx * 0.32f),
                            y = size.height * (0.20f - ty * 0.32f)
                        )
                        drawRect(
                            brush = Brush.radialGradient(
                                0.0f to Color.White.copy(alpha = dynamicPeak),
                                0.45f to Color.White.copy(alpha = dynamicPeak * 0.25f),
                                1.0f to Color.Transparent,
                                center = highlightCenter,
                                radius = size.maxDimension * 0.92f
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VinylDiscCanvas(
    labelArtworkUri: String,
    rotationProvider: () -> Float,
    discMaterial: DiscMaterial = DiscMaterial.OBSIDIAN_VINYL,
    modifier: Modifier = Modifier
) {
    val dynamicAccent = LocalVinylDynamicAccent.current
    val labelRequest = if (labelArtworkUri.isNotBlank()) {
        rememberVinylArtRequest(labelArtworkUri, VinylArtBucket.THUMB_160, VinylArtBucket.GRID_320, crossfadeMs = 120)
    } else null

    // Outer container avoids redundant Modifier.shadow() since PhysicalVinylStage draws the GPU-cached disc shadow
    Box(
        modifier = modifier.clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        // Rotating vinyl grooves + selected DiscMaterial: recorded ONCE per (size, material, accent)
        // into a GPU GraphicsLayer so 120 Hz rotation issues 1 textured layer draw.
        androidx.compose.runtime.key(discMaterial, dynamicAccent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = rotationProvider() }
                    .drawWithCache {
                        val grooveLayer = obtainGraphicsLayer()
                        val radius = size.minDimension / 2f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val thinStroke = Stroke(width = 0.85f)
                        val gapStroke = Stroke(width = 2.2f)
                        val rimStroke = Stroke(width = 1.6f)

                        val baseBrush: Brush = when (discMaterial) {
                            DiscMaterial.OBSIDIAN_VINYL -> Brush.radialGradient(
                                0.0f to Color(0xFF1A1A1E),
                                0.65f to Color(0xFF0A0A09),
                                1.0f to Color(0xFF151518),
                                center = center,
                                radius = radius
                            )
                            DiscMaterial.ALBUM_WAX -> Brush.radialGradient(
                                0.0f to lerpColor(dynamicAccent, Color.White, 0.28f).copy(alpha = 0.94f),
                                0.62f to dynamicAccent.copy(alpha = 0.86f),
                                1.0f to lerpColor(dynamicAccent, Color(0xFF120E0C), 0.35f).copy(alpha = 0.92f),
                                center = center,
                                radius = radius
                            )
                            DiscMaterial.SPLATTER_PRESSING -> Brush.radialGradient(
                                0.0f to Color(0xFF1B1B20),
                                1.0f to Color(0xFF0C0C10),
                                center = center,
                                radius = radius
                            )
                            DiscMaterial.SILVER_CD -> Brush.radialGradient(
                                0.0f to Color(0xFFF4F4F5),
                                0.55f to Color(0xFFCBD5E1),
                                1.0f to Color(0xFF94A3B8),
                                center = center,
                                radius = radius
                            )
                            DiscMaterial.GOLD_RECORD -> Brush.radialGradient(
                                0.0f to Color(0xFFFEF08A),
                                0.55f to Color(0xFFCA8A04),
                                1.0f to Color(0xFF854D0E),
                                center = center,
                                radius = radius
                            )
                        }

                        val innerSheen = if (discMaterial == DiscMaterial.SILVER_CD) {
                            Brush.sweepGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.08f to Color(0xFF38BDF8).copy(alpha = 0.30f),
                                    0.16f to Color(0xFFF472B6).copy(alpha = 0.28f),
                                    0.24f to Color.Transparent,
                                    0.52f to Color.Transparent,
                                    0.60f to Color(0xFFFACC15).copy(alpha = 0.26f),
                                    0.68f to Color(0xFF34D399).copy(alpha = 0.24f),
                                    0.76f to Color.Transparent,
                                    1.00f to Color.Transparent
                                ),
                                center = center
                            )
                        } else {
                            Brush.sweepGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.10f to Color.White.copy(alpha = 0.11f),
                                    0.18f to Color.Transparent,
                                    0.52f to Color.Transparent,
                                    0.62f to Color.White.copy(alpha = 0.09f),
                                    0.70f to Color.Transparent,
                                    1.00f to Color.Transparent
                                ),
                                center = center
                            )
                        }

                        val grooveRadii = ArrayList<Float>(64)
                        val grooveAlphas = ArrayList<Float>(64)
                        val grooveIsGap = ArrayList<Boolean>(64)
                        var r = radius * 0.43f
                        val grooveEnd = radius * 0.95f
                        var step = 0
                        val grooveTint = if (discMaterial == DiscMaterial.SILVER_CD || discMaterial == DiscMaterial.GOLD_RECORD) {
                            Color.Black
                        } else {
                            Color.White
                        }
                        while (r < grooveEnd) {
                            val isTrackGap = (step == 14 || step == 30 || step == 46)
                            grooveRadii.add(r)
                            grooveIsGap.add(isTrackGap)
                            grooveAlphas.add(
                                when {
                                    isTrackGap -> 0.02f
                                    step % 6 == 0 -> 0.14f
                                    step % 3 == 0 -> 0.08f
                                    else -> 0.045f
                                }
                            )
                            r += 3.1f
                            step++
                        }
                        grooveLayer.record {
                            drawCircle(brush = baseBrush, radius = radius, center = center)
                            if (discMaterial == DiscMaterial.SPLATTER_PRESSING) {
                                val secondary = lerpColor(dynamicAccent, Color.White, 0.38f)
                                for (k in 0 until 16) {
                                    val ang = (k / 16.0) * (2.0 * PI) + (k % 3) * 0.16
                                    val startPt = Offset(
                                        center.x + (cos(ang) * radius * 0.41f).toFloat(),
                                        center.y + (sin(ang) * radius * 0.41f).toFloat()
                                    )
                                    val endPt = Offset(
                                        center.x + (cos(ang + 0.09) * radius * 0.96f).toFloat(),
                                        center.y + (sin(ang + 0.09) * radius * 0.96f).toFloat()
                                    )
                                    drawLine(
                                        color = if (k % 2 == 0) dynamicAccent.copy(alpha = 0.78f) else secondary.copy(alpha = 0.62f),
                                        start = startPt,
                                        end = endPt,
                                        strokeWidth = ((k % 3) * 2.5f + 3f).dp.toPx()
                                    )
                                }
                            }
                            for (i in grooveRadii.indices) {
                                drawCircle(
                                    color = grooveTint.copy(alpha = grooveAlphas[i]),
                                    radius = grooveRadii[i],
                                    center = center,
                                    style = if (grooveIsGap[i]) gapStroke else thinStroke
                                )
                            }
                            if (discMaterial == DiscMaterial.OBSIDIAN_VINYL) {
                                drawCircle(color = Color(0xFF151513), radius = radius * 0.43f, center = center)
                            }
                            drawCircle(brush = innerSheen, radius = radius * 0.93f, center = center)
                            drawCircle(
                                color = Color.White.copy(alpha = if (discMaterial == DiscMaterial.SILVER_CD) 0.35f else 0.18f),
                                radius = radius - 1.5f,
                                center = center,
                                style = rimStroke
                            )
                        }
                        onDrawBehind {
                            drawLayer(grooveLayer)
                        }
                    }
            )
        }

        // Stationary overhead light reflection cached in a GPU GraphicsLayer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val sheenLayer = obtainGraphicsLayer()
                    val radius = size.minDimension / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val staticSheen = Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.08f to Color.White.copy(alpha = 0.14f),
                            0.15f to Color.Transparent,
                            0.48f to Color.Transparent,
                            0.58f to Color.White.copy(alpha = 0.11f),
                            0.66f to Color.Transparent,
                            1.00f to Color.Transparent
                        ),
                        center = center
                    )
                    sheenLayer.record {
                        drawCircle(brush = staticSheen, radius = radius * 0.96f, center = center)
                    }
                    onDrawBehind {
                        drawLayer(sheenLayer)
                    }
                }
        )

        // Center label artwork: static clip & shadow on outer container, GPU-only rotation on inner image (zero flicker)
        Box(
            modifier = Modifier
                .fillMaxSize(0.39f)
                .aspectRatio(1f)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(LocalVinylDynamicAccent.current),
            contentAlignment = Alignment.Center
        ) {
            if (labelRequest != null) {
                AsyncImage(
                    model = labelRequest,
                    contentDescription = "Vinyl centre label",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = rotationProvider() }
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val ringStroke = Stroke(width = 1.5f)
                        onDrawBehind {
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.22f),
                                radius = size.minDimension * 0.48f,
                                style = ringStroke
                            )
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.35f),
                                radius = size.minDimension * 0.13f
                            )
                        }
                    }
            )
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(VinylIvory)
            )
        }
    }
}

@Composable
private fun PlaceholderSleeveArt() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFFE5E1D6), Color(0xFFD2CCC0))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "VINCHORD",
            style = MaterialTheme.typography.titleLarge,
            color = VinylCharcoal.copy(alpha = 0.45f)
        )
    }
}
