package com.vinchord.player.ui.player
import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.foundation.interaction.MutableInteractionSource

import kotlinx.coroutines.flow.StateFlow
import com.vinchord.player.playback.PlaybackClockTick
import com.vinchord.player.ui.theme.VinylSleeveCornerRadius
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.vinchord.player.data.local.DiscMaterial
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.data.local.PlayerStageTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vinchord.player.playback.PlaybackUiState
import com.vinchord.player.ui.components.MorphingPlayPauseButton
import com.vinchord.player.ui.components.QuietGlassMode
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.ui.components.QuietGlassSurface
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.rememberVinylArtRequest
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.rememberUpdatedState
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.readableAccentOn
import com.vinchord.player.ui.theme.readableAccentOnGlass
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.formatDurationMs
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class MiniGestureLock { NONE, HORIZONTAL_SCRUB, VERTICAL_EXPAND }

/** Full-capsule pill matching navbar curvature, with compact 38dp rounded-square sleeve nested cleanly inside. */
val MINI_CAPSULE_CORNER_DP = 999.dp
val MINI_SLEEVE_CORNER_DP = 11.dp

@Composable
fun MiniPlayerBar(
    playbackState: PlaybackUiState,
    clockTickFlow: StateFlow<PlaybackClockTick>? = null,
    spin: DiscSpinState,
    discVisible: () -> Boolean,
    anchors: DiscAnchors,
    onExpand: () -> Unit,
    onExpandDrag: (Float) -> Unit,
    onExpandDragEnd: (Float) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    compactBetweenOrbs: Boolean = false,
    landingPulseTrigger: Int = 0,
    stageTheme: PlayerStageTheme = PlayerStageTheme.VINYL_SLEEVE,
    discMaterial: DiscMaterial = DiscMaterial.OBSIDIAN_VINYL,
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack
    val hasTrack = track != null
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    val motionPrefs = LocalMotionPrefs.current
    val reducedMotion = motionPrefs.reduced
    val lowPower = motionPrefs.lowPower || reducedMotion || LocalPowerRenderPolicy.current.isLowBatteryMode
    val density = LocalDensity.current
    val tracker = remember { VelocityTracker() }
    val latestDurationMs by rememberUpdatedState(playbackState.durationMs)
    val latestPositionMs by rememberUpdatedState(playbackState.positionMs)
    val latestClockTickFlow by rememberUpdatedState(clockTickFlow)
    val latestHapticsEnabled by rememberUpdatedState(hapticsEnabled)
    val latestOnSeekTo by rememberUpdatedState(onSeekTo)
    val latestOnExpandDrag by rememberUpdatedState(onExpandDrag)
    val latestOnExpandDragEnd by rememberUpdatedState(onExpandDragEnd)
    val clickInteraction = remember { MutableInteractionSource() }
    val isPressed by clickInteraction.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed && !lowPower) 0.985f else 1f,
        animationSpec = if (lowPower) Motion.reduced() else Motion.interactive(),
        label = "miniPressScale"
    )

    var gestureLock by remember { mutableStateOf(MiniGestureLock.NONE) }
    var totalDragX by remember { mutableFloatStateOf(0f) }
    var totalDragY by remember { mutableFloatStateOf(0f) }
    var previewSeekMs by remember { mutableLongStateOf(-1L) }
    var lastHapticBucket by remember { mutableLongStateOf(0L) }

    // Restrained weighted spring settle when the square sleeve lands from Full Player
    val landingScaleY = remember { Animatable(1f) }
    val landingShiftDp = remember { Animatable(0f) }
    LaunchedEffect(landingPulseTrigger) {
        if (landingPulseTrigger <= 0 || lowPower) return@LaunchedEffect
        val sJob = launch {
            landingScaleY.animateTo(0.955f, animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing))
            landingScaleY.animateTo(1f, animationSpec = Motion.miniSettle())
        }
        val yJob = launch {
            landingShiftDp.animateTo(3.2f, animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing))
            landingShiftDp.animateTo(0f, animationSpec = Motion.miniSettle())
        }
        sJob.join()
        yJob.join()
    }

    val horizontalThresholdPx = with(density) { 24.dp.toPx() }
    val verticalStartThresholdPx = with(density) { 14.dp.toPx() }
    val sleeveShape = remember { RoundedCornerShape(MINI_SLEEVE_CORNER_DP) }
    val sleeveReq = rememberVinylArtRequest(track?.displaySleeveUri.orEmpty(), VinylArtBucket.THUMB_160)

    QuietGlassSurface(
        shape = RoundedCornerShape(MINI_CAPSULE_CORNER_DP),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 12.dp,
        glassMode = QuietGlassMode.FROSTED_BLUR,
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .graphicsLayer {
                val sy = landingScaleY.value
                val dy = landingShiftDp.value
                val ps = pressScaleState.value
                if (sy != 1f || dy != 0f || ps != 1f) {
                    transformOrigin = if (sy != 1f || dy != 0f) TransformOrigin(0.5f, 1f) else TransformOrigin.Center
                    scaleY = sy * ps
                    scaleX = (1f + (1f - sy) * 0.35f) * ps
                    translationY = dy.dp.toPx()
                }
            }
            .then(
                if (hasTrack) {
                    Modifier.pointerInput(Unit) {
                        detectDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        gestureLock = MiniGestureLock.NONE
                        totalDragX = 0f
                        totalDragY = 0f
                        previewSeekMs = -1L
                        lastHapticBucket = (latestClockTickFlow?.value?.positionMs ?: latestPositionMs) / 2_500L
                    },
                    onDragEnd = {
                        when (gestureLock) {
                            MiniGestureLock.HORIZONTAL_SCRUB -> {
                                if (previewSeekMs >= 0L) {
                                    if (latestHapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnSeekTo(previewSeekMs)
                                }
                            }
                            MiniGestureLock.VERTICAL_EXPAND -> {
                                latestOnExpandDragEnd(tracker.calculateVelocity().y)
                            }
                            MiniGestureLock.NONE -> Unit
                        }
                        gestureLock = MiniGestureLock.NONE
                        previewSeekMs = -1L
                    },
                    onDragCancel = {
                        if (gestureLock == MiniGestureLock.VERTICAL_EXPAND) {
                            latestOnExpandDragEnd(0f)
                        }
                        gestureLock = MiniGestureLock.NONE
                        previewSeekMs = -1L
                    },
                    onDrag = { change, dragAmount ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        totalDragX += dragAmount.x
                        totalDragY += dragAmount.y

                        if (gestureLock == MiniGestureLock.NONE) {
                            if (abs(totalDragX) > horizontalThresholdPx && abs(totalDragX) > abs(totalDragY) * 1.35f) {
                                gestureLock = MiniGestureLock.HORIZONTAL_SCRUB
                                if (latestHapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (totalDragY < -verticalStartThresholdPx && abs(totalDragY) > abs(totalDragX) * 1.25f) {
                                gestureLock = MiniGestureLock.VERTICAL_EXPAND
                            }
                        }

                        if (gestureLock == MiniGestureLock.HORIZONTAL_SCRUB) {
                            change.consume()
                            val safeDur = latestDurationMs.coerceAtLeast(1L)
                            val deltaMs = (totalDragX * 140f).toLong()
                            val livePos = latestClockTickFlow?.value?.positionMs ?: latestPositionMs
                            val target = (livePos + deltaMs).coerceIn(0L, safeDur)
                            previewSeekMs = target
                            spin.addAngle(dragAmount.x * 0.65f)
                            val bucket = target / 2_500L
                            if (bucket != lastHapticBucket) {
                                lastHapticBucket = bucket
                                if (latestHapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        } else if (gestureLock == MiniGestureLock.VERTICAL_EXPAND) {
                            change.consume()
                            latestOnExpandDrag(dragAmount.y)
                        }
                    }
                        )
                    }
                } else {
                    Modifier
                }
            )
            .clip(RoundedCornerShape(MINI_CAPSULE_CORNER_DP))
            .clickable(
                enabled = hasTrack,
                interactionSource = clickInteraction,
                indication = null
            ) { onExpand() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 10.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Stage-aware 38dp MiniPlayer artwork socket (spinning vinyl disc / optical CD case / rounded-square sleeve)
            val socketShape = if (track == null) {
                sleeveShape
            } else {
                when (stageTheme) {
                    PlayerStageTheme.OPEN_PLATTER -> CircleShape
                    PlayerStageTheme.OPTICAL_DECK -> RoundedCornerShape(3.dp)
                    PlayerStageTheme.VINYL_SLEEVE,
                    PlayerStageTheme.LIQUID_GLASS -> sleeveShape
                }
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(socketShape)
                    .then(
                        if (track == null || stageTheme == PlayerStageTheme.VINYL_SLEEVE || stageTheme == PlayerStageTheme.LIQUID_GLASS) {
                            Modifier
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                .border(
                                    width = 0.75.dp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                    shape = socketShape
                                )
                        } else {
                            Modifier
                        }
                    )
                    .onGloballyPositioned { anchors.updateMini(it) },
                contentAlignment = Alignment.Center
            ) {
                if (track == null) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        modifier = Modifier.size(19.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = if (discVisible()) 1f else 0f },
                        contentAlignment = Alignment.Center
                    ) {
                        when (stageTheme) {
                            PlayerStageTheme.OPEN_PLATTER -> {
                                VinylDiscCanvas(
                                    labelArtworkUri = track.displayLabelUri.ifBlank { track.displaySleeveUri },
                                    rotationProvider = { spin.angle },
                                    discMaterial = discMaterial,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            PlayerStageTheme.OPTICAL_DECK -> {
                                OpticalJewelCaseSurface(
                                    artworkUri = track.displaySleeveUri,
                                    rotationProvider = { spin.opticalAngle },
                                    discMaterial = discMaterial,
                                    reducedMotion = reducedMotion,
                                    cornerRadiusDp = 3f,
                                    isMini = true,
                                    playWhenReady = playbackState.playWhenReady,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            PlayerStageTheme.VINYL_SLEEVE,
                            PlayerStageTheme.LIQUID_GLASS -> {
                                if (track.displaySleeveUri.isNotBlank()) {
                                    AsyncImage(
                                        model = sleeveReq,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = LocalVinylDynamicAccent.current,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            if (track == null) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Welcome to VinChord",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Start playing something",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (previewSeekMs >= 0L) {
                        Text(
                            text = "Seek to ${formatDurationMs(previewSeekMs)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = LocalVinylDynamicAccent.current,
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val miniAccent = LocalVinylDynamicAccent.current
                MorphingPlayPauseButton(
                    isPlaying = playbackState.playWhenReady,
                    accentColor = miniAccent,
                    onClick = onTogglePlayPause,
                    buttonSize = 38.dp,
                    iconSize = 18.dp,
                    reducedMotion = reducedMotion,
                    useUnifiedGlassShade = false
                )

                if (!compactBetweenOrbs) {
                    val isDarkMiniSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    val skipTint = if (LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM) {
                        miniAccent.readableAccentOnGlass(isDarkSurface = isDarkMiniSurface)
                    } else {
                        miniAccent.readableAccentOn(MaterialTheme.colorScheme.surface)
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(36.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Next",
                            tint = skipTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
