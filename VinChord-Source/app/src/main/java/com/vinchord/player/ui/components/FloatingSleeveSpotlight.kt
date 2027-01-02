package com.vinchord.player.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.vinylBouncyTouch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SpotlightLiftEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val SpotlightReturnEasing = CubicBezierEasing(0.25f, 0.90f, 0.35f, 1.0f)

@Immutable
data class SleeveSpotlightRequest(
    val track: TrackEntity,
    val queue: List<TrackEntity>,
    val index: Int,
    val sourceRect: Rect?,
    val sourceCornerDp: Float = 12f
)

@Stable
class SleeveSpotlightController(
    private val scope: CoroutineScope
) {
    var activeRequest by mutableStateOf<SleeveSpotlightRequest?>(null)
        private set

    var showingPlaylists by mutableStateOf(false)
        private set

    var feedbackMessage by mutableStateOf<String?>(null)
        private set

    /** 0f = resting in source tile slot, 1f = lifted in spotlight. */
    val liftProgress = Animatable(0f)

    /** 0f = main action pills, 1f = flipped in-place playlist folder pills. */
    val flipProgress = Animatable(0f)

    private var transitionJob: Job? = null
    private var flipJob: Job? = null
    private var toastJob: Job? = null

    val isOpen: Boolean
        get() = activeRequest != null

    fun open(
        track: TrackEntity,
        queue: List<TrackEntity>,
        index: Int,
        sourceRect: Rect?,
        sourceCornerDp: Float = 12f,
        reducedMotion: Boolean = false
    ) {
        transitionJob?.cancel()
        flipJob?.cancel()
        showingPlaylists = false
        activeRequest = SleeveSpotlightRequest(
            track = track,
            queue = queue,
            index = index,
            sourceRect = sourceRect,
            sourceCornerDp = sourceCornerDp
        )
        transitionJob = scope.launch {
            flipProgress.snapTo(0f)
            liftProgress.snapTo(0f)
            if (reducedMotion) {
                liftProgress.snapTo(1f)
            } else {
                withFrameNanos { }
                liftProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 330, easing = SpotlightLiftEasing)
                )
            }
        }
    }

    fun showPlaylists(reducedMotion: Boolean = false) {
        if (activeRequest == null || showingPlaylists) return
        showingPlaylists = true
        flipJob?.cancel()
        flipJob = scope.launch {
            if (reducedMotion) {
                flipProgress.snapTo(1f)
            } else {
                flipProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    fun showActions(reducedMotion: Boolean = false) {
        if (activeRequest == null || !showingPlaylists) return
        showingPlaylists = false
        flipJob?.cancel()
        flipJob = scope.launch {
            if (reducedMotion) {
                flipProgress.snapTo(0f)
            } else {
                flipProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    /** Interruptible smooth return to the origin slot (safe to invoke even mid-flight). */
    fun dismiss(reducedMotion: Boolean = false) {
        if (activeRequest == null) return
        transitionJob?.cancel()
        flipJob?.cancel()
        showingPlaylists = false
        transitionJob = scope.launch {
            if (reducedMotion) {
                liftProgress.snapTo(0f)
            } else {
                val remaining = liftProgress.value.coerceIn(0f, 1f)
                val duration = (120 + (160 * remaining)).toInt()
                liftProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = duration, easing = SpotlightReturnEasing)
                )
            }
            flipProgress.snapTo(0f)
            activeRequest = null
        }
    }

    /** Immediately clears spotlight after handing off the lifted sleeve Rect to SongBridgeController. */
    fun consumeForPlay() {
        transitionJob?.cancel()
        flipJob?.cancel()
        showingPlaylists = false
        activeRequest = null
        scope.launch {
            liftProgress.snapTo(0f)
            flipProgress.snapTo(0f)
        }
    }

    fun showFeedback(message: String) {
        toastJob?.cancel()
        feedbackMessage = message
        toastJob = scope.launch {
            delay(2100L)
            feedbackMessage = null
        }
    }
}

val LocalSleeveSpotlightController = staticCompositionLocalOf<SleeveSpotlightController?> { null }

/**
 * Floating Sleeve Spotlight overlay:
 * - Lifts the tapped song cover from its exact origin [Rect] while dimming the background.
 * - Cascades neutral monochrome Kyant0/Haze glass pills (`QuietGlassSurface`) in a waterfall.
 * - Flips the existing pill stack in place into playlist folders when "Add to Playlist" is tapped.
 * - Interruptibly returns the sleeve to its exact origin slot when tapping outside mid-flight.
 */
@Composable
fun FloatingSleeveSpotlightOverlay(
    controller: SleeveSpotlightController,
    playlists: List<PlaylistEntity>,
    onPlayFromSpotlight: (request: SleeveSpotlightRequest, liftedRect: Rect) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onAddToPlaylist: (playlistId: Long, trackId: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val request = controller.activeRequest
    val feedback = controller.feedbackMessage
    val motionPrefs = LocalMotionPrefs.current
    val reducedMotion = motionPrefs.reduced
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    if (request != null) {
        BackHandler(enabled = true) {
            if (controller.showingPlaylists) {
                controller.showActions(reducedMotion)
            } else {
                controller.dismiss(reducedMotion)
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .zIndex(850f)
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val isLandscape = maxWidth > maxHeight && maxHeight < 560.dp

        if (request != null) {
            val p = controller.liftProgress.value.coerceIn(0f, 1f)
            val sleeveDp = if (isLandscape) {
                (maxHeight * 0.48f).coerceIn(136.dp, 200.dp)
            } else {
                (maxWidth * 0.54f).coerceIn(168.dp, 224.dp)
            }
            val targetSizePx = with(density) { sleeveDp.toPx() }
            val targetLeftPx = if (isLandscape) {
                (widthPx * 0.27f - targetSizePx * 0.5f).coerceAtLeast(with(density) { 28.dp.toPx() })
            } else {
                (widthPx - targetSizePx) * 0.5f
            }
            val targetTopPx = if (isLandscape) {
                (heightPx - targetSizePx) * 0.44f
            } else {
                (heightPx * 0.14f).coerceAtLeast(with(density) { 78.dp.toPx() })
            }
            val liftedRect = Rect(
                left = targetLeftPx,
                top = targetTopPx,
                right = targetLeftPx + targetSizePx,
                bottom = targetTopPx + targetSizePx
            )

            val origin = request.sourceRect ?: Rect(
                left = targetLeftPx + targetSizePx * 0.12f,
                top = targetTopPx + targetSizePx * 0.18f,
                right = targetLeftPx + targetSizePx * 0.88f,
                bottom = targetTopPx + targetSizePx * 0.94f
            )

            val curLeft = origin.left + (liftedRect.left - origin.left) * p
            val curTop = origin.top + (liftedRect.top - origin.top) * p
            val curWidth = origin.width + (liftedRect.width - origin.width) * p
            val curHeight = origin.height + (liftedRect.height - origin.height) * p
            val scaleXRatio = if (targetSizePx > 0f) (curWidth / targetSizePx).coerceAtLeast(0.05f) else 1f
            val scaleYRatio = if (targetSizePx > 0f) (curHeight / targetSizePx).coerceAtLeast(0.05f) else 1f
            val targetCornerDp = 16f
            val curCornerDp = (request.sourceCornerDp + (targetCornerDp - request.sourceCornerDp) * p).dp

            // Dimmed background scrim — tap anywhere outside (even mid-flight) to return sleeve
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (p * 0.72f).coerceIn(0f, 0.72f) }
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { controller.dismiss(reducedMotion) }
                    )
            )

            // Lifted floating sleeve art (GPU-only transform from exact tile Rect to spotlight)
            val artRequest = rememberVinylArtRequest(
                uri = request.track.displaySleeveUri,
                bucket = VinylArtBucket.HERO_720,
                placeholderBucket = VinylArtBucket.GRID_320
            )
            Box(
                modifier = Modifier
                    .size(sleeveDp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f)
                        translationX = curLeft
                        translationY = curTop
                        scaleX = scaleXRatio
                        scaleY = scaleYRatio
                        shadowElevation = (24.dp.toPx() * p).coerceAtLeast(0f)
                        shape = RoundedCornerShape(curCornerDp)
                        clip = true
                    }
                    .background(if (isDark) Color(0xFF1A1C22) else Color(0xFFE7E4DC))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (p > 0.75f) {
                                controller.consumeForPlay()
                                onPlayFromSpotlight(request, liftedRect)
                            }
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (request.track.displaySleeveUri.isNotBlank()) {
                    AsyncImage(
                        model = artRequest,
                        contentDescription = request.track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            // Track title + artist + Waterfall Glass Pills (responsive portrait & landscape)
            val pillsAlpha = ((p - 0.28f) / 0.72f).coerceIn(0f, 1f)
            val metaOffsetY = with(density) { (12.dp.toPx() * (1f - pillsAlpha)) }

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.weight(0.95f))
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .widthIn(max = 360.dp)
                            .graphicsLayer {
                                alpha = pillsAlpha
                                translationY = metaOffsetY
                            },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        SpotlightTrackHeader(track = request.track)
                        Spacer(modifier = Modifier.height(14.dp))
                        SpotlightPillDeck(
                            request = request,
                            liftedRect = liftedRect,
                            controller = controller,
                            playlists = playlists,
                            reducedMotion = reducedMotion,
                            onPlayFromSpotlight = onPlayFromSpotlight,
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }
                }
            } else {
                val deckTopDp = with(density) { (liftedRect.bottom).toDp() } + 18.dp
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = deckTopDp, start = 28.dp, end = 28.dp)
                        .navigationBarsPadding()
                        .graphicsLayer {
                            alpha = pillsAlpha
                            translationY = metaOffsetY
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SpotlightTrackHeader(track = request.track)
                    Spacer(modifier = Modifier.height(18.dp))
                    Box(modifier = Modifier.widthIn(max = 340.dp)) {
                        SpotlightPillDeck(
                            request = request,
                            liftedRect = liftedRect,
                            controller = controller,
                            playlists = playlists,
                            reducedMotion = reducedMotion,
                            onPlayFromSpotlight = onPlayFromSpotlight,
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }
                }
            }
        }

        // Floating glass confirmation pill (stays visible briefly even after sleeve returns to slot)
        if (feedback != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 28.dp)
            ) {
                QuietGlassSurface(
                    shape = CircleShape,
                    darkSurfaceOverride = true,
                    shadowElevation = 6.dp,
                    borderWidth = 0.8.dp,
                    contentColor = Color(0xFFF6F7FB),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircleOutline,
                            contentDescription = null,
                            tint = Color(0xFFF6F7FB),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = feedback,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = Color(0xFFF6F7FB),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotlightTrackHeader(track: TrackEntity) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color(0xFFF7F8FC),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = track.artist.ifBlank { "Unknown Artist" },
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFF7F8FC).copy(alpha = 0.68f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SpotlightPillDeck(
    request: SleeveSpotlightRequest,
    liftedRect: Rect,
    controller: SleeveSpotlightController,
    playlists: List<PlaylistEntity>,
    reducedMotion: Boolean,
    onPlayFromSpotlight: (request: SleeveSpotlightRequest, liftedRect: Rect) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onAddToPlaylist: (playlistId: Long, trackId: Long) -> Unit
) {
    val flip = controller.flipProgress.value.coerceIn(0f, 1f)
    val showPlaylistFace = flip >= 0.5f
    val rotX = if (showPlaylistFace) (1f - flip) * -180f else flip * 180f
    val faceAlpha = if (showPlaylistFace) {
        ((flip - 0.5f) / 0.5f).coerceIn(0f, 1f)
    } else {
        ((0.5f - flip) / 0.5f).coerceIn(0f, 1f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                rotationX = rotX
                alpha = faceAlpha
                cameraDistance = 14f * density
            }
    ) {
        if (!showPlaylistFace) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SpotlightWaterfallGlassPill(
                    index = 0,
                    label = "Play",
                    icon = Icons.Filled.PlayArrow,
                    emphasize = true,
                    reducedMotion = reducedMotion,
                    onClick = {
                        controller.consumeForPlay()
                        onPlayFromSpotlight(request, liftedRect)
                    }
                )
                SpotlightWaterfallGlassPill(
                    index = 1,
                    label = "Play Next",
                    icon = Icons.Filled.SkipNext,
                    emphasize = false,
                    reducedMotion = reducedMotion,
                    onClick = {
                        onPlayNext(request.track)
                        controller.showFeedback("Playing next: ${request.track.title}")
                        controller.dismiss(reducedMotion)
                    }
                )
                SpotlightWaterfallGlassPill(
                    index = 2,
                    label = "Add to Queue",
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    emphasize = false,
                    reducedMotion = reducedMotion,
                    onClick = {
                        onAddToQueue(request.track)
                        controller.showFeedback("Added to queue")
                        controller.dismiss(reducedMotion)
                    }
                )
                SpotlightWaterfallGlassPill(
                    index = 3,
                    label = "Add to Playlist",
                    subtitle = if (playlists.isNotEmpty()) "${playlists.size}" else null,
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    emphasize = false,
                    reducedMotion = reducedMotion,
                    onClick = { controller.showPlaylists(reducedMotion) }
                )
            }
        } else {
            // In-place flipped playlist folder pills (scrollable if user has many playlists)
            Column(
                verticalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                SpotlightWaterfallGlassPill(
                    index = 0,
                    label = "Back to Options",
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    emphasize = false,
                    reducedMotion = reducedMotion,
                    onClick = { controller.showActions(reducedMotion) }
                )
                if (playlists.isEmpty()) {
                    QuietGlassSurface(
                        shape = CircleShape,
                        darkSurfaceOverride = true,
                        shadowElevation = 4.dp,
                        borderWidth = 0.8.dp,
                        contentColor = Color(0xFFF6F7FB).copy(alpha = 0.72f),
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No playlists yet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFF6F7FB).copy(alpha = 0.72f),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp)
                        )
                    }
                } else {
                    playlists.forEachIndexed { idx, playlist ->
                        SpotlightWaterfallGlassPill(
                            index = (idx + 1).coerceAtMost(6),
                            label = playlist.name,
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            emphasize = false,
                            reducedMotion = reducedMotion,
                            onClick = {
                                onAddToPlaylist(playlist.id, request.track.id)
                                controller.showFeedback("Added to ${playlist.name}")
                                controller.dismiss(reducedMotion)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotlightWaterfallGlassPill(
    index: Int,
    label: String,
    icon: ImageVector,
    emphasize: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null
) {
    val reveal = remember(index, label) { Animatable(if (reducedMotion) 1f else 0f) }
    val density = LocalDensity.current

    LaunchedEffect(index, label, reducedMotion) {
        if (reducedMotion) {
            reveal.snapTo(1f)
        } else {
            delay(45L * index)
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = SpotlightLiftEasing)
            )
        }
    }

    val interactionSource = remember { MutableInteractionSource() }
    val contentTint = Color(0xFFF6F7FB)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val r = reveal.value
                alpha = r
                translationY = with(density) { 14.dp.toPx() * (1f - r) }
                val s = 0.95f + 0.05f * r
                scaleX = s
                scaleY = s
            }
    ) {
        // Uses QuietGlassSurface so every pill is 100% compatible with Kyant0 Liquid Glass,
        // Haze 2.3.0 Frosted Glass, and Material fallback — neutral monochrome with zero tinting.
        QuietGlassSurface(
            shape = CircleShape,
            darkSurfaceOverride = true,
            shadowElevation = if (emphasize) 7.dp else 5.dp,
            borderWidth = if (emphasize) 1.0.dp else 0.8.dp,
            contentColor = contentTint,
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .vinylBouncyTouch(pressedScale = 0.96f)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentTint,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = contentTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (subtitle != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = contentTint.copy(alpha = 0.62f)
                    )
                }
            }
        }
    }
}
