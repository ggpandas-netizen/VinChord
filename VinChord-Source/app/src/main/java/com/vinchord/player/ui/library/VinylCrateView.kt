package com.vinchord.player.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.vinchord.player.ui.theme.VinylSleeveShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.vinchord.player.ui.components.MinimalDotScrollbar
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.VinylCardboard
import coil3.compose.AsyncImage
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.prefetchVinylArt
import com.vinchord.player.ui.components.rememberVinylArtRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.vinchord.player.ui.player.LocalSongBridgeController
import com.vinchord.player.ui.components.QuietGlassDropdownPanel
import com.vinchord.player.ui.components.QuietGlassMenuRow

data class CrateRecordItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUri: String,
    val secondaryArtUris: List<String> = emptyList(),
    val isFolderStyle: Boolean = false,
    val year: String = "—",
    val albumOrCollection: String = "",
    val audioQuality: String = "",
    val durationLabel: String = "",
    val badgeText: String = "",
    val primaryActionLabel: String = "Play Song",
    val secondaryActionLabel: String? = null,
    val indexLetter: String = "#"
)

private val AppleCrateEase = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

/**
 * Clean-room Fixed-Horizon 3D Vinyl Crate matching the interactive HTML V-fan prototype:
 * - Renders only the ~7 visible sleeves around a continuous `scrollPos` float (no LazyColumn ramp).
 * - Fixed back horizon below the Library chips; exponential depth spacing packs back sleeves tight
 *   while opening the front sleeve tall & bold with bottom-pivoted `-rotationX` flared top edges.
 * - Tapping any sleeve parts the crate: upper sleeves glide into the back horizon, lower sleeves
 *   peek neatly at the bottom, and the tapped sleeve stands upright into a square spotlight hero.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VinylCrateView(
    items: List<CrateRecordItem>,
    listState: LazyListState,
    activeItemId: String?,
    reducedMotion: Boolean,
    isPlaying: Boolean = false,
    showAlphabetBubble: Boolean,
    onPlayItem: (Int) -> Unit,
    onOpenItemTracks: ((Int) -> Unit)? = null,
    onAddToPlaylist: (Int) -> Unit,
    onPlayNext: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onSpotlightProgressChanged: (Float) -> Unit = {},
    onAddToQueue: (Int) -> Unit = {},
    onLongPressItem: (Int) -> Unit = {},
    sharedArtModifier: @Composable (itemId: String) -> Modifier = { Modifier }
) {
    if (items.isEmpty()) return

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalVinylHapticsEnabled.current)
    val latestSpotlightCallback by rememberUpdatedState(onSpotlightProgressChanged)

    val maxScroll = (items.lastIndex).toFloat().coerceAtLeast(0f)
    // Start near index 2 (if available) so the crate opens with 4-5 sleeves already stacked in view
    val initialPos = minOf(2f, maxScroll)
    val scrollPos = remember(listState, items.size) {
        Animatable(initialPos.coerceIn(0f, maxScroll))
    }
    val smoothVelocity = remember { Animatable(0f) }
    var velDecayJob by remember { mutableStateOf<Job?>(null) }

    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    val morphProgress = remember { Animatable(0f) }
    val flipRotation = remember { Animatable(0f) }
    val entranceProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            entranceProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = AppleCrateEase)
            )
        } else {
            entranceProgress.snapTo(1f)
        }
    }
    var isFlipped by remember { mutableStateOf(false) }
    var morphJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(items.size) {
        if (scrollPos.value > maxScroll) {
            scrollPos.snapTo(maxScroll)
        }
        val sel = selectedIndex
        if (sel != null && sel >= items.size) {
            selectedIndex = null
            morphProgress.snapTo(0f)
        }
    }

    LaunchedEffect(morphProgress) {
        snapshotFlow { morphProgress.value.coerceIn(0f, 1f) }.collect { p ->
            latestSpotlightCallback(p)
        }
    }
    DisposableEffect(Unit) {
        onDispose { latestSpotlightCallback(0f) }
    }

    fun pushVelocity(v: Float) {
        if (reducedMotion || selectedIndex != null) return
        velDecayJob?.cancel()
        scope.launch {
            smoothVelocity.snapTo((smoothVelocity.value * 0.35f + v * 0.65f).coerceIn(-12f, 12f))
        }
        velDecayJob = scope.launch {
            delay(45)
            smoothVelocity.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 220f))
        }
    }

    fun openSpotlight(idx: Int) {
        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        selectedIndex = idx
        isFlipped = false
        morphJob?.cancel()
        morphJob = scope.launch {
            smoothVelocity.snapTo(0f)
            flipRotation.snapTo(0f)
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = if (reducedMotion) Motion.reduced() else Motion.sheet()
            )
        }
    }

    val songBridge = LocalSongBridgeController.current
    var spotlightSleeveBounds by remember { mutableStateOf<Rect?>(null) }

    fun closeSpotlight() {
        if (selectedIndex == null) return
        morphJob?.cancel()
        morphJob = scope.launch {
            if (isFlipped || flipRotation.value > 1f) {
                isFlipped = false
                flipRotation.animateTo(0f, if (reducedMotion) Motion.reduced() else Motion.sheet())
            }
            morphProgress.animateTo(
                targetValue = 0f,
                animationSpec = if (reducedMotion) Motion.reduced() else Motion.sheet()
            )
            if (morphProgress.value <= 0.01f) {
                selectedIndex = null
            }
        }
    }

    /**
     * Launches the Coordinate-Intelligent Sleeve Flight directly from the upright Spotlight sleeve
     * when the user taps Play, then silently resets Spotlight behind the opaque Player after landing.
     */
    fun launchFromSpotlight(idx: Int, artworkUri: String) {
        if (artworkUri.isNotBlank()) {
            prefetchVinylArt(context, listOf(artworkUri), VinylArtBucket.HERO_720)
        }
        songBridge?.prime(artworkUri, spotlightSleeveBounds, 14f)
        onPlayItem(idx)
        morphJob?.cancel()
        morphJob = scope.launch {
            delay(620L)
            isFlipped = false
            flipRotation.snapTo(0f)
            morphProgress.snapTo(0f)
            selectedIndex = null
        }
    }

    fun toggleFlip(target: Boolean) {
        if (morphProgress.value < 0.9f) return
        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        isFlipped = target
        scope.launch {
            flipRotation.animateTo(
                targetValue = if (target) 180f else 0f,
                animationSpec = if (reducedMotion) Motion.reduced() else Motion.sheet()
            )
        }
    }

    BackHandler(enabled = selectedIndex != null) {
        if (isFlipped) toggleFlip(false) else closeSpotlight()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = selectedIndex != null
            ) { closeSpotlight() }
    ) {
        val vpWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val vpHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // Adaptive sleeve & spotlight sizing across compact phones, tall phones, foldables, and tablets
        val sleeveSizeDp = (maxWidth - 88.dp).coerceIn(216.dp, 316.dp)
        val sleeveSizePx = with(density) { sleeveSizeDp.toPx() }
        val spotlightSizeDp = minOf(maxWidth * 0.74f, maxHeight * 0.42f).coerceIn(220.dp, 316.dp)
        val spotlightScale = (spotlightSizeDp.value / sleeveSizeDp.value).coerceIn(0.92f, 1.15f)

        // Exact 2.33x sleeve-height cameraDistance matching CSS 540px perspective on 232px sleeve
        val cameraDist = ((sleeveSizeDp.value * 2.33f) / 72f) * density.density
        val flipCameraDist = 15f * density.density

        // Fixed back horizon lifted upward to compensate for bottom-pivot 0.72x scale (eliminates top gap)
        val backHorizonYPx = -(sleeveSizePx * 0.23f) + with(density) { 10.dp.toPx() }
        val binVerticalSpanPx = (vpHeightPx * 0.56f).coerceAtLeast(sleeveSizePx * 1.10f)
        val heroTargetYPx = (vpHeightPx * 0.15f).coerceAtLeast(with(density) { 78.dp.toPx() })
        val lowerPeekBaseYPx = heroTargetYPx + with(density) { spotlightSizeDp.toPx() } + with(density) { 42.dp.toPx() }
        val lowerPeekStepPx = with(density) { 26.dp.toPx() }
        val dragPixelsPerCard = with(density) { 74.dp.toPx() }.coerceAtLeast(1f)

        val dragState = rememberDraggableState { deltaY ->
            if (selectedIndex != null) return@rememberDraggableState
            val deltaCards = -deltaY / dragPixelsPerCard
            pushVelocity(-deltaCards * 14f)
            scope.launch {
                scrollPos.snapTo((scrollPos.value + deltaCards).coerceIn(-0.15f, maxScroll + 0.15f))
            }
        }

        // Render ONLY the visible window around scrollPos (or around selectedIndex in spotlight)
        val visibleRange by remember(items.size) {
            derivedStateOf {
                val anchor = selectedIndex?.toFloat() ?: scrollPos.value
                val start = (floor(anchor).toInt() - 4).coerceAtLeast(0)
                val end = (ceil(anchor).toInt() + 4).coerceAtMost(items.lastIndex)
                start..end
            }
        }
        LaunchedEffect(visibleRange, items) {
            val aheadStart = (visibleRange.first - 2).coerceAtLeast(0)
            val aheadEnd = (visibleRange.last + 3).coerceAtMost(items.lastIndex)
            if (aheadStart <= aheadEnd) {
                val uris = (aheadStart..aheadEnd).mapNotNull { i -> items.getOrNull(i)?.artworkUri?.takeIf { it.isNotBlank() } }
                if (uris.isNotEmpty()) prefetchVinylArt(context, uris, VinylArtBucket.HERO_720)
            }
        }

        // Fixed-horizon 3D crate stage
        Box(
            modifier = Modifier
                .fillMaxSize()
                .draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    enabled = selectedIndex == null,
                    onDragStopped = { velPx ->
                        val velCards = (-velPx / dragPixelsPerCard) * 1.25f
                        scope.launch {
                            scrollPos.updateBounds(lowerBound = 0f, upperBound = maxScroll)
                            if (abs(velCards) > 0.25f) {
                                pushVelocity(velCards.coerceIn(-10f, 10f))
                                scrollPos.animateDecay(
                                    initialVelocity = velCards.coerceIn(-36f, 36f),
                                    animationSpec = exponentialDecay(frictionMultiplier = 0.88f)
                                )
                            } else {
                                val clamped = scrollPos.value.coerceIn(0f, maxScroll)
                                if (clamped != scrollPos.value) {
                                    scrollPos.animateTo(clamped, spring(dampingRatio = 0.86f, stiffness = 210f))
                                }
                            }
                            scrollPos.updateBounds(lowerBound = null, upperBound = null)
                        }
                    }
                ),
            contentAlignment = Alignment.TopCenter
        ) {
            for (idx in visibleRange) {
                key(items[idx].id) {
                    val item = items[idx]
                    val isSelected = selectedIndex == idx
                    val isPlayingThis = item.id == activeItemId
                    val showingBack by remember(isSelected) {
                        derivedStateOf { isSelected && flipRotation.value > 90f }
                    }
                    var showPlusMenu by remember(item.id) { mutableStateOf(false) }
                    var plusAnchorBounds by remember(item.id) { mutableStateOf<Rect?>(null) }

                    Box(
                        modifier = Modifier
                            .size(sleeveSizeDp)
                            .zIndex(if (isSelected) 100f else (10f + idx))
                            .onGloballyPositioned { coords ->
                                if (isSelected && morphProgress.value >= 0.85f && coords.isAttached) {
                                    spotlightSleeveBounds = coords.boundsInRoot()
                                }
                            }
                            .graphicsLayer {
                                val p = morphProgress.value.coerceIn(0f, 1f)
                                val eased = FastOutSlowInEasing.transform(p)
                                val sel = selectedIndex

                                // Compute resting V-fan crate transform from continuous scrollPos
                                val rel = idx - scrollPos.value // negative = back/up, 0..+1.5 = front/bottom
                                // Map rel in [-3.4 .. +1.6] -> norm in [0 .. 1.25]
                                val norm = ((rel + 3.2f) / 4.2f).coerceIn(0f, 1.32f)
                                val clamped = norm.coerceIn(0f, 1f)

                                // Exponential Y-depth: back 4 sleeves pack tightly (~26-52dp), front sleeve opens tall & bold!
                                val restY = backHorizonYPx + norm.pow(1.48f) * binVerticalSpanPx
                                // User-tuned 72% -> 100% pyramid taper
                                val restScale = lerp(0.72f, 1.00f, clamped.pow(1.08f))
                                // User-tuned -35 deg forward lean (-18 deg back -> -39 deg front + front flip)
                                val frontFlipExtra = if (norm > 0.85f) ((norm - 0.85f) * 34f).coerceIn(0f, 14f) else 0f
                                val velTilt = if (p <= 0.01f) smoothVelocity.value.coerceIn(-9f, 9f) else 0f
                                val restRotX = if (reducedMotion) 0f else -(18f + clamped * 21f + frontFlipExtra) + velTilt

                                val restAlpha = when {
                                    rel < -3.4f || rel > 2.35f -> 0f
                                    rel < -2.6f -> ((rel + 3.4f) / 0.8f).coerceIn(0f, 1f)
                                    rel > 1.75f -> ((2.35f - rel) / 0.6f).coerceIn(0f, 1f)
                                    else -> 1f
                                }

                                cameraDistance = cameraDist

                                if (sel == null || p <= 0.001f) {
                                    val ent = entranceProgress.value
                                    transformOrigin = TransformOrigin(0.5f, 1.0f)
                                    if (ent >= 0.999f || reducedMotion) {
                                        translationY = restY
                                        scaleX = restScale
                                        scaleY = restScale
                                        rotationX = restRotX
                                        alpha = restAlpha
                                        shadowElevation = (6.dp.toPx() + clamped * 10.dp.toPx()) * restAlpha
                                    } else {
                                        val focalIdx = initialPos.roundToInt()
                                        val dist = abs(idx - focalIdx)
                                        val startAt = (dist * 0.055f).coerceAtMost(0.22f)
                                        val ep = AppleCrateEase.transform(((ent - startAt) / (1f - startAt)).coerceIn(0f, 1f))
                                        val offsetY = if (idx <= focalIdx) 20.dp.toPx() else -16.dp.toPx()
                                        translationY = lerp(restY + offsetY, restY, ep)
                                        val s = lerp(restScale * 0.93f, restScale, ep)
                                        scaleX = s
                                        scaleY = s
                                        rotationX = lerp(restRotX * 0.72f, restRotX, ep)
                                        alpha = restAlpha * ep
                                        shadowElevation = (6.dp.toPx() + clamped * 10.dp.toPx()) * alpha
                                    }
                                    shape = VinylSleeveShape
                                    clip = true
                                } else if (idx == sel) {
                                    // Selected sleeve stands upright (rotationX -> 0) into centered square hero
                                    transformOrigin = TransformOrigin(0.5f, lerp(1.0f, 0.5f, eased))
                                    translationY = lerp(restY, heroTargetYPx, eased)
                                    val s = lerp(restScale, spotlightScale, eased)
                                    scaleX = s
                                    scaleY = s
                                    rotationX = lerp(restRotX, 0f, eased)
                                    alpha = 1f
                                    shadowElevation = lerp(12.dp.toPx(), 22.dp.toPx(), eased)
                                    shape = Motion.roundedCornerShape(lerp(6f, 14f, eased))
                                    clip = true
                                } else if (idx < sel) {
                                    // Sleeves ABOVE tapped record glide up into back horizon and fade out
                                    val beforeIdx = (sel - idx).coerceIn(1, 5)
                                    transformOrigin = TransformOrigin(0.5f, 1.0f)
                                    translationY = lerp(restY, backHorizonYPx - beforeIdx * 28.dp.toPx(), eased)
                                    val s = lerp(restScale, 0.66f, eased)
                                    scaleX = s
                                    scaleY = s
                                    rotationX = lerp(restRotX, -16f, eased)
                                    alpha = (restAlpha * (1f - eased * 1.45f)).coerceIn(0f, 1f)
                                    shadowElevation = 4.dp.toPx() * alpha
                                    shape = VinylSleeveShape
                                    clip = true
                                } else {
                                    // Sleeves BELOW tapped record drop neatly to peek at bottom with flared V-fan top edges
                                    val afterIdx = (idx - sel - 1).coerceIn(0, 4)
                                    transformOrigin = TransformOrigin(0.5f, 1.0f)
                                    translationY = lerp(restY, lowerPeekBaseYPx + afterIdx * lowerPeekStepPx, eased)
                                    val targetS = (0.90f + afterIdx * 0.04f).coerceAtMost(1.02f)
                                    val s = lerp(restScale, targetS, eased)
                                    scaleX = s
                                    scaleY = s
                                    rotationX = lerp(restRotX, -28f, eased)
                                    alpha = if (afterIdx <= 2) restAlpha.coerceAtLeast(eased) else (restAlpha * (1f - eased)).coerceIn(0f, 1f)
                                    shadowElevation = 12.dp.toPx() * alpha
                                    shape = VinylSleeveShape
                                    clip = true
                                }
                            }
                            .draggable(
                                orientation = Orientation.Vertical,
                                enabled = isSelected && !isFlipped,
                                state = rememberDraggableState { dy ->
                                    if (dy > 0f) {
                                        val nextP = (morphProgress.value - dy / (vpHeightPx * 0.32f)).coerceIn(0f, 1f)
                                        scope.launch { morphProgress.snapTo(nextP) }
                                    }
                                },
                                onDragStopped = { vy ->
                                    if (vy > 600f || morphProgress.value < 0.72f) {
                                        closeSpotlight()
                                    } else {
                                        scope.launch {
                                            morphProgress.animateTo(1f, if (reducedMotion) Motion.reduced() else Motion.sheet())
                                        }
                                    }
                                }
                            )
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (selectedIndex == null) {
                                        openSpotlight(idx)
                                    } else if (selectedIndex != idx) {
                                        closeSpotlight()
                                    }
                                },
                                onLongClick = {
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPressItem(idx)
                                }
                            )
                    ) {
                        // Inner 3D Y-flip container (front sleeve vs back-cover details)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(sharedArtModifier(item.id))
                                .graphicsLayer {
                                    val rotY = if (isSelected) flipRotation.value else 0f
                                    rotationY = rotY
                                    cameraDistance = flipCameraDist
                                }
                                .background(VinylCardboard)
                        ) {
                            if (!showingBack) {
                                // FRONT SLEEVE
                                if (item.artworkUri.isNotBlank()) {
                                    val req = rememberVinylArtRequest(item.artworkUri, VinylArtBucket.HERO_720, VinylArtBucket.GRID_320)
                                    AsyncImage(
                                        model = req,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(
                                                        MaterialTheme.colorScheme.surfaceVariant,
                                                        MaterialTheme.colorScheme.surface
                                                    )
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (item.isFolderStyle) Icons.Default.Folder else Icons.Default.MusicNote,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(48.dp)
                                        )
                                    }
                                }

                                // Subtle top sheen + bottom depth gradient so stacked sleeves separate crisply
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0f to Color.White.copy(alpha = 0.14f),
                                                0.06f to Color.Transparent,
                                                0.78f to Color.Transparent,
                                                1f to Color.Black.copy(alpha = 0.22f)
                                            )
                                        )
                                )

                                if (isPlayingThis) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(10.dp)
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.62f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (isPlaying) "Playing" else "Paused",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                // Now-playing badge when active in crate
                                if (isPlayingThis && !isSelected) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                    ) {
                                        Text(
                                            text = "PLAYING",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                // Spotlight Controls (+, i flip, centered Play circle, white PLAY pill)
                                val showSpotlightControls by remember(isSelected) {
                                    derivedStateOf { isSelected && morphProgress.value > 0.35f }
                                }
                                if (showSpotlightControls) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                alpha = ((morphProgress.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
                                            }
                                    ) {
                                        // Top-left "+" menu
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(10.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color.Black.copy(alpha = 0.52f),
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .onGloballyPositioned { coords ->
                                                        if (coords.isAttached) plusAnchorBounds = coords.boundsInRoot()
                                                    }
                                                    .clip(CircleShape)
                                                    .clickable { showPlusMenu = true }
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Default.Add,
                                                        contentDescription = "Add",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            QuietGlassDropdownPanel(
                                                expanded = showPlusMenu,
                                                anchorBounds = plusAnchorBounds,
                                                onDismissRequest = { showPlusMenu = false },
                                                menuWidth = 188.dp,
                                                alignEnd = false
                                            ) {
                                                QuietGlassMenuRow(
                                                    label = "Add to Playlist",
                                                    onClick = {
                                                        showPlusMenu = false
                                                        onAddToPlaylist(idx)
                                                    }
                                                )
                                                QuietGlassMenuRow(
                                                    label = "Play Next",
                                                    onClick = {
                                                        showPlusMenu = false
                                                        onPlayNext(idx)
                                                    }
                                                )
                                                QuietGlassMenuRow(
                                                    label = "Add to Queue",
                                                    onClick = {
                                                        showPlusMenu = false
                                                        onAddToQueue(idx)
                                                    }
                                                )
                                            }
                                        }

                                        // Top-right "i" flip-to-back button
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.52f),
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(10.dp)
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .clickable { toggleFlip(true) }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.Info,
                                                    contentDescription = "Sleeve Info",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        // Centered Play Circle
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.68f),
                                            shadowElevation = 8.dp,
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .size(62.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    launchFromSpotlight(idx, item.artworkUri)
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = "Play",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(34.dp)
                                                )
                                            }
                                        }

                                        // Crisp white PLAY SONG / PLAY ALBUM pill (+ optional Open Tracks action)
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(bottom = 16.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = Color.White,
                                                shadowElevation = 6.dp,
                                                modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable {
                                                    launchFromSpotlight(idx, item.artworkUri)
                                                }
                                            ) {
                                                Text(
                                                    text = item.primaryActionLabel.uppercase(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    letterSpacing = 0.8.sp,
                                                    color = Color(0xFF171513),
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                                )
                                            }
                                            if (onOpenItemTracks != null && !item.secondaryActionLabel.isNullOrBlank()) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = Color.Black.copy(alpha = 0.68f),
                                                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable {
                                                        closeSpotlight()
                                                        onOpenItemTracks(idx)
                                                    }
                                                ) {
                                                    Text(
                                                        text = item.secondaryActionLabel.uppercase(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                // BACK COVER (180-deg flipped metadata card)
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { rotationY = 180f }
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.title,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = item.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .clickable { toggleFlip(false) }
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Flip Back",
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (item.albumOrCollection.isNotBlank()) {
                                                BackMetaRow("Album", item.albumOrCollection)
                                            }
                                            if (item.year.isNotBlank() && item.year != "—") {
                                                BackMetaRow("Year", item.year)
                                            }
                                            if (item.audioQuality.isNotBlank()) {
                                                BackMetaRow("Format", item.audioQuality)
                                            }
                                            if (item.durationLabel.isNotBlank()) {
                                                BackMetaRow("Duration", item.durationLabel)
                                            }
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(999.dp))
                                                .clickable {
                                                    launchFromSpotlight(idx, item.artworkUri)
                                                }
                                        ) {
                                            Text(
                                                text = item.primaryActionLabel.uppercase(),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(vertical = 10.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Clean Spotlight Title Header (derivedStateOf + graphicsLayer = zero 120Hz crate recomposition!)
        val selItem = selectedIndex?.let { items.getOrNull(it) }
        val showSpotlightHeader by remember(selItem?.id) {
            derivedStateOf { selItem != null && morphProgress.value > 0.1f }
        }
        if (showSpotlightHeader && selItem != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp)
                    .align(Alignment.TopCenter)
                    .zIndex(120f)
                    .graphicsLayer {
                        val hAlpha = ((morphProgress.value - 0.15f) / 0.85f).coerceIn(0f, 1f)
                        alpha = hAlpha
                        translationY = (1f - hAlpha) * 14.dp.toPx()
                    }
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { closeSpotlight() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp)
                ) {
                    val crateFonts = LocalVinylFontRoles.current
                    Text(
                        text = selItem.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = crateFonts.songTitle),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = selItem.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = crateFonts.subtitle),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(modifier = Modifier.width(36.dp))
            }
        }

        // Right-edge Minimal Alphabet Dot Scrollbar isolated in its own scope (zero 120Hz sleeve recomposition!)
        if (selectedIndex == null && items.size > 5) {
            CrateDotScrollbarOverlay(
                scrollPosProvider = { scrollPos.value },
                items = items,
                showAlphabetBubble = showAlphabetBubble,
                onSeekToIndex = { targetIdx ->
                    scope.launch {
                        scrollPos.snapTo(targetIdx.coerceIn(0f, maxScroll))
                    }
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp, top = 20.dp, bottom = 120.dp)
                    .zIndex(90f)
            )
        }
    }
}

@Composable
private fun CrateDotScrollbarOverlay(
    scrollPosProvider: () -> Float,
    items: List<CrateRecordItem>,
    showAlphabetBubble: Boolean,
    onSeekToIndex: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    MinimalDotScrollbar(
        currentIndex = scrollPosProvider(),
        itemCount = items.size,
        onSeekToIndex = onSeekToIndex,
        labelForIndex = if (showAlphabetBubble) { idx ->
            items.getOrNull(idx)?.indexLetter ?: "#"
        } else null,
        modifier = modifier
    )
}

@Composable
private fun BackMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}
