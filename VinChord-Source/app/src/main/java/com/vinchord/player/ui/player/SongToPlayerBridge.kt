package com.vinchord.player.ui.player

import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.vinchord.player.data.local.DiscMaterial
import com.vinchord.player.data.local.PlayerStageTheme
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.prefetchVinylArt
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.sin

@Immutable
data class SleeveFlightRequest(
    val artworkUri: String,
    val sourceRect: Rect,
    val sourceCornerDp: Float = 8f,
    val isClosing: Boolean = false,
    val id: Long = nextFlightId.incrementAndGet()
) {
    companion object {
        private val nextFlightId = AtomicLong(0L)
    }
}

private val AppleFluidOpenEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val AppleWeightedDockEasing = CubicBezierEasing(0.32f, 0.0f, 0.18f, 1.0f)
private val TuckDiscEasing = CubicBezierEasing(0.25f, 0.90f, 0.35f, 1.0f)

private const val STAGE_CORNER_DP = 4f
private const val MINI_CORNER_DP = 11f

/**
 * Single-Owner Apple-Fluid Hero Sleeve & Weighted Collapse Engine:
 * - Pre-warms `HERO_720` artwork immediately on tap (`prime`) so the flying sleeve and
 *   [PhysicalVinylStage] hand off with zero decode hitch.
 * - Uses shared GPU-cached [StageShadowTextures] matching [PhysicalVinylStage] pixel-for-pixel
 *   so the shadow lifts smoothly from 0 -> 1 without popping or running CPU `BlurMaskFilter`.
 */
@Stable
class SongBridgeController(
    private val scope: CoroutineScope,
    private val appContext: Context? = null
) {
    private var primedRequest: SleeveFlightRequest? = null
    private var primedAtMs: Long = 0L
    private var flightJob: Job? = null

    var activeFlight by mutableStateOf<SleeveFlightRequest?>(null)
        private set

    /** True whenever the Player was opened or is being closed via the bridge. */
    var isPlayerActive by mutableStateOf(false)
        private set

    /** True while opening Beat 1 flight is running. */
    var isOpening by mutableStateOf(false)
        private set

    /** True while closing Beat 1 (disc tuck) or Beat 2 (square sleeve descent) is running. */
    var isClosing by mutableStateOf(false)
        private set

    /** True whenever SongBridgeController owns PlayerScreen opacity & resting lock (zero fighting with PlayerTransition). */
    val ownsVisualTransition: Boolean
        get() = isOpening || isClosing || activeFlight != null

    /** GPU Sleeve Flight progress (0f -> 1f for both opening Beat 1 and closing Beat 2). */
    val progress = Animatable(0f)

    /** Smooth Player surface opacity driven exclusively when ownsVisualTransition is true. */
    val surfaceAlpha = Animatable(1f)

    /** Beat 2 / Closing Beat 1 disc reveal (0f = disc tucked behind sleeve, 1f = disc emerged). */
    val discReveal = Animatable(1f)

    val isFlying: Boolean
        get() = activeFlight != null

    val usedBridgeForCurrentOpen: Boolean
        get() = isPlayerActive || activeFlight != null

    fun hasPrimedFlight(): Boolean =
        primedRequest != null && (SystemClock.uptimeMillis() - primedAtMs) <= 450L

    fun prime(artworkUri: String, sourceRect: Rect?, sourceCornerDp: Float = 8f) {
        if (artworkUri.isNotBlank()) {
            appContext?.let { ctx ->
                prefetchVinylArt(ctx, listOf(artworkUri), VinylArtBucket.HERO_720)
            }
        }
        if (sourceRect == null || sourceRect.width < 8f || sourceRect.height < 8f) {
            primedRequest = null
            return
        }
        primedRequest = SleeveFlightRequest(
            artworkUri = artworkUri,
            sourceRect = sourceRect,
            sourceCornerDp = sourceCornerDp,
            isClosing = false
        )
        primedAtMs = SystemClock.uptimeMillis()
    }

    /**
     * Launches the chained 2-beat Hero Sleeve Lift + Vinyl Emergence from either any primed
     * library item (Grid/List/Crate/Home/Playlists/Search) or the Mini-Player's square sleeve.
     * Returns true if the bridge took visual ownership of the open transition.
     */
    fun launchOpen(
        fallbackArtworkUri: String,
        fallbackMiniRect: Rect?,
        reducedMotion: Boolean
    ): Boolean {
        val ageMs = SystemClock.uptimeMillis() - primedAtMs
        val req = primedRequest?.takeIf { ageMs <= 450L }
            ?: fallbackMiniRect?.takeIf { it.width >= 8f && it.height >= 8f }?.let {
                SleeveFlightRequest(
                    artworkUri = fallbackArtworkUri,
                    sourceRect = it,
                    sourceCornerDp = MINI_CORNER_DP,
                    isClosing = false
                )
            }
        primedRequest = null
        flightJob?.cancel()
        isClosing = false
        isPlayerActive = true

        val uriToWarm = req?.artworkUri?.takeIf { it.isNotBlank() } ?: fallbackArtworkUri
        if (uriToWarm.isNotBlank()) {
            appContext?.let { ctx ->
                prefetchVinylArt(ctx, listOf(uriToWarm), VinylArtBucket.HERO_720)
            }
        }

        if (reducedMotion || req == null) {
            activeFlight = null
            isOpening = false
            flightJob = scope.launch {
                surfaceAlpha.snapTo(1f)
                discReveal.snapTo(1f)
            }
            return false
        }

        isOpening = true
        activeFlight = req
        flightJob = scope.launch {
            try {
                discReveal.snapTo(0f)
                surfaceAlpha.snapTo(0f)
                progress.snapTo(0f)

                // Let the lifted artwork lead for 40ms, then bloom PlayerScreen in around it
                val fadeJob = launch {
                    surfaceAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 240, delayMillis = 40, easing = AppleFluidOpenEasing)
                    )
                }
                // Beat 1: Critically-damped Apple-fluid hero sleeve flight to fixed LP sleeve destination
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.90f, stiffness = 340f)
                )
                fadeJob.join()

                // Pixel-locked handoff to PhysicalVinylStage hero sleeve
                if (activeFlight?.id == req.id) {
                    activeFlight = null
                }
                isOpening = false

                // Beat 2: Crisp settle beat (+45ms), then spinning vinyl disc glides out
                delay(45L)
                discReveal.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 290f)
                )
            } catch (_: CancellationException) {
                return@launch
            } finally {
                if (activeFlight?.id == req.id) {
                    activeFlight = null
                }
                isOpening = false
            }
        }
        return true
    }

    /**
     * Launches the chained 2-beat Weighted Collapse from Player -> Mini-Player.
     */
    fun launchCloseToMini(
        artworkUri: String,
        miniRect: Rect?,
        reducedMotion: Boolean,
        skipDiscTuck: Boolean = false,
        onFinished: () -> Unit = {}
    ) {
        flightJob?.cancel()
        isOpening = false
        isClosing = true
        isPlayerActive = true

        if (reducedMotion || miniRect == null || miniRect.width < 8f) {
            activeFlight = null
            isPlayerActive = false
            isClosing = false
            flightJob = scope.launch {
                surfaceAlpha.snapTo(0f)
                discReveal.snapTo(1f)
                onFinished()
            }
            return
        }

        val closeReq = SleeveFlightRequest(
            artworkUri = artworkUri,
            sourceRect = miniRect,
            sourceCornerDp = MINI_CORNER_DP,
            isClosing = true
        )
        flightJob = scope.launch {
            try {
                // Beat 1: Keep Player steady while the spinning vinyl disc tucks completely into its sleeve (Vinyl Sleeve only)
                activeFlight = null
                surfaceAlpha.snapTo(1f)
                if (!skipDiscTuck && discReveal.value > 0.02f) {
                    discReveal.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 150, easing = TuckDiscEasing)
                    )
                }
                // Beat 2: Instant pixel-locked takeover of the tucked square sleeve (stage disc & sleeve both hidden!)
                progress.snapTo(0f)
                activeFlight = closeReq
                val fadeJob = launch {
                    surfaceAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 200, easing = AppleWeightedDockEasing)
                    )
                }
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f)
                )
                fadeJob.join()
                if (activeFlight?.id == closeReq.id) {
                    activeFlight = null
                }
                isPlayerActive = false
                isClosing = false
                discReveal.snapTo(1f)
                onFinished()
            } catch (_: CancellationException) {
                return@launch
            } finally {
                if (activeFlight?.id == closeReq.id) {
                    activeFlight = null
                }
                if (isClosing && activeFlight == null) {
                    isClosing = false
                }
            }
        }
    }

    /** Yields visual ownership cleanly when the user grabs the sheet to scrub interactively. */
    fun cancelFlightOnly() {
        flightJob?.cancel()
        flightJob = null
        activeFlight = null
        isOpening = false
        isClosing = false
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            surfaceAlpha.snapTo(1f)
        }
    }

    /** 1:1 finger-driven vinyl disc tuck during the first 12% of an interactive swipe-down. */
    fun scrubDiscReveal(fraction: Float) {
        isPlayerActive = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            discReveal.snapTo(fraction.coerceIn(0f, 1f))
        }
    }

    /** Smoothly restores the vinyl disc reveal after an interactive drag settles back open. */
    fun restoreDiscReveal(reducedMotion: Boolean) {
        scope.launch {
            if (reducedMotion) {
                discReveal.snapTo(1f)
            } else {
                discReveal.animateTo(1f, animationSpec = spring(dampingRatio = 0.86f, stiffness = 290f))
            }
        }
    }

    fun cancel() {
        flightJob?.cancel()
        flightJob = null
        activeFlight = null
        isOpening = false
        isClosing = false
        isPlayerActive = false
        scope.launch {
            surfaceAlpha.snapTo(0f)
            discReveal.snapTo(1f)
        }
    }
}

val LocalSongBridgeController = staticCompositionLocalOf<SongBridgeController?> { null }

/**
 * Single-Engine GPU Hero Sleeve Flight Overlay:
 * Runs 100% in GPU `graphicsLayer` + pre-baked [StageShadowTextures] (0 ms CPU blur per frame).
 */
@Composable
fun SleeveFlightBridgeOverlay(
    controller: SongBridgeController,
    anchors: DiscAnchors,
    isPlaying: Boolean = true,
    stageTheme: PlayerStageTheme = PlayerStageTheme.VINYL_SLEEVE,
    discMaterial: DiscMaterial = DiscMaterial.OBSIDIAN_VINYL,
    spin: DiscSpinState? = null,
    modifier: Modifier = Modifier
) {
    val req = controller.activeFlight ?: return
    val density = LocalDensity.current
    val rawStageAccent = LocalVinylDynamicAccent.current
    val stageAccent by animateColorAsState(
        targetValue = rawStageAccent,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "flightShadowAccent"
    )
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shadowTextures = remember { StageShadowTextures.obtain() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .zIndex(650f)
    ) {
        val screenW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val screenH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val sleeveSizePx = with(density) { STAGE_SLEEVE_DP.dp.toPx() }
        val openArcLiftPx = with(density) { 16.dp.toPx() }
        val closeArcDipPx = with(density) { 10.dp.toPx() }

        // Match stage's live geometry for a pixel-locked handoff across all PlayerStageThemes
        val stageLift = if (isPlaying) 1f else 0f
        val stageLiftScale = stageSleeveScale(stageLift)
        val stageRect = anchors.stage
        val validStageRect = stageRect?.takeIf { stageTheme != PlayerStageTheme.VINYL_SLEEVE && it.width >= 8f && it.height >= 8f }
        val useDirectStageRect = validStageRect != null
        val stageSidePx = if (validStageRect != null) {
            minOf(validStageRect.width, validStageRect.height)
        } else {
            sleeveSizePx * stageLiftScale
        }
        val stageLiftOffsetYPx = if (useDirectStageRect) 0f else with(density) { stageSleeveOffsetYDp(stageLift).dp.toPx() }

        val centerCx = stageRect?.center?.x ?: (screenW * 0.5f)
        val centerCy = (stageRect?.center?.y ?: (screenH * 0.275f)) + stageLiftOffsetYPx
        val extRect = req.sourceRect
        val extSide = minOf(extRect.width, extRect.height).coerceAtLeast(1f)
        val isClosing = req.isClosing

        val placeholderBucket = if (req.sourceRect.width <= 180f) VinylArtBucket.THUMB_160 else VinylArtBucket.GRID_320
        val imgRequest = rememberVinylArtRequest(
            uri = req.artworkUri,
            bucket = VinylArtBucket.HERO_720,
            placeholderBucket = placeholderBucket
        )

        // GPU-cached dual-layer tinted floating shadow matching PhysicalVinylStage pixel-for-pixel
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = controller.progress.value.coerceIn(0f, 1f)
            val arcSin = sin(p * PI).toFloat()

            val fromCx = if (isClosing) centerCx else extRect.center.x
            val fromCy = if (isClosing) centerCy else extRect.center.y
            val toCx = if (isClosing) extRect.center.x else centerCx
            val toCy = if (isClosing) extRect.center.y else centerCy

            val fromSide = if (isClosing) stageSidePx else extSide
            val toSide = if (isClosing) extSide else stageSidePx
            val depthBoost = if (isClosing) 1f else (1f + arcSin * 0.05f)
            val curSide = (lerp(fromSide, toSide, p) * depthBoost).coerceAtLeast(1f)
            val curCx = lerp(fromCx, toCx, p)
            val arcOffsetY = if (isClosing) arcSin * closeArcDipPx else -arcSin * openArcLiftPx
            val curCy = lerp(fromCy, toCy, p) + arcOffsetY

            // Smooth organic fade-in from 0 on open (no abrupt shadow pop on tap) and clean fade-out on close
            val easedP = FastOutSlowInEasing.transform(p)
            val shadowStrength = if (isClosing) {
                (1f - easedP * 0.92f).coerceIn(0f, 1f)
            } else {
                easedP.coerceIn(0f, 1f)
            }
            val shadowLift = if (isClosing) {
                lerp(stageLift, 0f, p)
            } else {
                (lerp(0.10f, stageLift, p) + arcSin * 0.18f).coerceIn(0f, 1f)
            }

            if (stageTheme == PlayerStageTheme.OPEN_PLATTER) {
                drawCachedDiscShadow(
                    shadows = shadowTextures,
                    centerX = curCx,
                    centerY = curCy,
                    discDiameterPx = curSide,
                    lift = shadowLift,
                    strength = shadowStrength,
                    tintedShadow = computeTintedShadowColor(stageAccent, isDark),
                    isDark = isDark
                )
            } else {
                drawCachedSleeveShadow(
                    shadows = shadowTextures,
                    centerX = curCx,
                    centerY = curCy,
                    sleeveSidePx = curSide,
                    lift = shadowLift,
                    strength = shadowStrength,
                    tintedShadow = computeTintedShadowColor(stageAccent, isDark),
                    isDark = isDark
                )
            }
        }

        Box(
            modifier = Modifier
                .size(STAGE_SLEEVE_DP.dp)
                .graphicsLayer {
                    val p = controller.progress.value.coerceIn(0f, 1f)
                    val arcSin = sin(p * PI).toFloat()

                    val fromCx = if (isClosing) centerCx else extRect.center.x
                    val fromCy = if (isClosing) centerCy else extRect.center.y
                    val toCx = if (isClosing) extRect.center.x else centerCx
                    val toCy = if (isClosing) extRect.center.y else centerCy

                    val fromSide = if (isClosing) stageSidePx else extSide
                    val toSide = if (isClosing) extSide else stageSidePx

                    val depthBoost = if (isClosing) 1f else (1f + arcSin * 0.05f)
                    val curSide = (lerp(fromSide, toSide, p) * depthBoost).coerceAtLeast(1f)
                    val uniformScale = curSide / sleeveSizePx

                    val curCx = lerp(fromCx, toCx, p)
                    val arcOffsetY = if (isClosing) arcSin * closeArcDipPx else -arcSin * openArcLiftPx
                    val curCy = lerp(fromCy, toCy, p) + arcOffsetY

                    transformOrigin = TransformOrigin(0f, 0f)
                    translationX = curCx - curSide * 0.5f
                    translationY = curCy - curSide * 0.5f
                    scaleX = uniformScale
                    scaleY = uniformScale
                    shadowElevation = 0f

                    val stageCornerTarget = when (stageTheme) {
                        PlayerStageTheme.OPEN_PLATTER -> STAGE_SLEEVE_DP * 0.5f
                        PlayerStageTheme.OPTICAL_DECK -> 5f
                        PlayerStageTheme.VINYL_SLEEVE,
                        PlayerStageTheme.LIQUID_GLASS -> STAGE_CORNER_DP
                    }
                    val miniCornerTarget = when (stageTheme) {
                        PlayerStageTheme.OPEN_PLATTER -> STAGE_SLEEVE_DP * 0.5f
                        PlayerStageTheme.OPTICAL_DECK -> 3f
                        PlayerStageTheme.VINYL_SLEEVE,
                        PlayerStageTheme.LIQUID_GLASS -> MINI_CORNER_DP
                    }
                    val openSourceCorner = if (stageTheme == PlayerStageTheme.OPEN_PLATTER && req.sourceCornerDp == MINI_CORNER_DP) {
                        STAGE_SLEEVE_DP * 0.5f
                    } else if (stageTheme == PlayerStageTheme.OPTICAL_DECK && req.sourceCornerDp == MINI_CORNER_DP) {
                        3f
                    } else {
                        req.sourceCornerDp
                    }
                    val fromCorner = if (isClosing) stageCornerTarget else openSourceCorner
                    val toCorner = if (isClosing) miniCornerTarget else stageCornerTarget
                    val visualCornerDp = lerp(fromCorner, toCorner, p)
                    val unscaledCornerDp = if (stageTheme == PlayerStageTheme.OPEN_PLATTER && (isClosing || openSourceCorner >= STAGE_SLEEVE_DP * 0.45f)) {
                        STAGE_SLEEVE_DP * 0.5f
                    } else {
                        (visualCornerDp / uniformScale.coerceAtLeast(0.12f)).coerceIn(4f, STAGE_SLEEVE_DP * 0.5f)
                    }
                    shape = Motion.roundedCornerShape(unscaledCornerDp)
                    clip = true
                }
                .then(
                    if (stageTheme == PlayerStageTheme.VINYL_SLEEVE || stageTheme == PlayerStageTheme.LIQUID_GLASS) {
                        Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            when (stageTheme) {
                PlayerStageTheme.OPEN_PLATTER -> {
                    VinylDiscCanvas(
                        labelArtworkUri = req.artworkUri,
                        rotationProvider = { spin?.angle ?: 0f },
                        discMaterial = discMaterial,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                PlayerStageTheme.OPTICAL_DECK -> {
                    OpticalJewelCaseSurface(
                        artworkUri = req.artworkUri,
                        rotationProvider = { spin?.opticalAngle ?: 0f },
                        discMaterial = discMaterial,
                        cornerRadiusDp = 5f,
                        isMini = false,
                        playWhenReady = isPlaying,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                PlayerStageTheme.VINYL_SLEEVE,
                PlayerStageTheme.LIQUID_GLASS -> {
                    if (req.artworkUri.isNotBlank()) {
                        AsyncImage(
                            model = imgRequest,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = LocalVinylDynamicAccent.current,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Continuous Square Sleeve Dock (1:1 Interactive Scrub):
 * Interpolates the single square album sleeve and its GPU-cached shadow directly between
 * Player's live stage anchor and Mini-Player's aligned square sleeve slot.
 */
@Composable
fun ScrubbableSleeveToDiscOverlay(
    artworkUri: String,
    collapseProgress: () -> Float,
    anchors: DiscAnchors,
    isPlaying: Boolean = true,
    stageTheme: PlayerStageTheme = PlayerStageTheme.VINYL_SLEEVE,
    discMaterial: DiscMaterial = DiscMaterial.OBSIDIAN_VINYL,
    spin: DiscSpinState? = null,
    modifier: Modifier = Modifier
) {
    val stageRect = anchors.stage ?: return
    val miniRect = anchors.mini ?: return
    if (stageRect.width < 8f || miniRect.width < 8f) return

    val density = LocalDensity.current
    val stageAccent = LocalVinylDynamicAccent.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sleeveSizePx = with(density) { STAGE_SLEEVE_DP.dp.toPx() }.coerceAtLeast(1f)
    val shadowTextures = remember { StageShadowTextures.obtain() }

    val stageLift = if (isPlaying) 1f else 0f
    val useDirectStageRect = stageTheme != PlayerStageTheme.VINYL_SLEEVE
    val stageSidePx = if (useDirectStageRect) minOf(stageRect.width, stageRect.height) else sleeveSizePx * stageSleeveScale(stageLift)
    val stageCenterCy = if (useDirectStageRect) stageRect.center.y else stageRect.center.y + with(density) { stageSleeveOffsetYDp(stageLift).dp.toPx() }

    val imgRequest = rememberVinylArtRequest(
        uri = artworkUri,
        bucket = VinylArtBucket.HERO_720,
        placeholderBucket = VinylArtBucket.THUMB_160
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(640f)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = collapseProgress().coerceIn(0f, 1f)
            val miniSide = minOf(miniRect.width, miniRect.height).coerceAtLeast(1f)
            val curSide = lerp(stageSidePx, miniSide, c).coerceAtLeast(1f)
            val curCx = lerp(stageRect.center.x, miniRect.center.x, c)
            val curCy = lerp(stageCenterCy, miniRect.center.y, c)
            val shadowStrength = (1f - c * 0.90f).coerceIn(0f, 1f)
            val shadowLift = lerp(stageLift, 0f, c)

            if (stageTheme == PlayerStageTheme.OPEN_PLATTER) {
                drawCachedDiscShadow(
                    shadows = shadowTextures,
                    centerX = curCx,
                    centerY = curCy,
                    discDiameterPx = curSide,
                    lift = shadowLift,
                    strength = shadowStrength,
                    tintedShadow = computeTintedShadowColor(stageAccent, isDark),
                    isDark = isDark
                )
            } else {
                drawCachedSleeveShadow(
                    shadows = shadowTextures,
                    centerX = curCx,
                    centerY = curCy,
                    sleeveSidePx = curSide,
                    lift = shadowLift,
                    strength = shadowStrength,
                    tintedShadow = computeTintedShadowColor(stageAccent, isDark),
                    isDark = isDark
                )
            }
        }

        Box(
            modifier = Modifier
                .size(STAGE_SLEEVE_DP.dp)
                .graphicsLayer {
                    val c = collapseProgress().coerceIn(0f, 1f)
                    val miniSide = minOf(miniRect.width, miniRect.height).coerceAtLeast(1f)
                    val curSide = lerp(stageSidePx, miniSide, c).coerceAtLeast(1f)
                    val uniformScale = curSide / sleeveSizePx
                    val curCx = lerp(stageRect.center.x, miniRect.center.x, c)
                    val curCy = lerp(stageCenterCy, miniRect.center.y, c)

                    transformOrigin = TransformOrigin(0f, 0f)
                    translationX = curCx - curSide * 0.5f
                    translationY = curCy - curSide * 0.5f
                    scaleX = uniformScale
                    scaleY = uniformScale
                    shadowElevation = 0f

                    val unscaledCornerDp = when (stageTheme) {
                        PlayerStageTheme.OPEN_PLATTER -> STAGE_SLEEVE_DP * 0.5f
                        PlayerStageTheme.OPTICAL_DECK -> {
                            val visualCornerDp = lerp(5f, 3f, c)
                            (visualCornerDp / uniformScale.coerceAtLeast(0.12f)).coerceIn(3f, STAGE_SLEEVE_DP * 0.5f)
                        }
                        PlayerStageTheme.VINYL_SLEEVE,
                        PlayerStageTheme.LIQUID_GLASS -> {
                            val visualCornerDp = lerp(STAGE_CORNER_DP, MINI_CORNER_DP, c)
                            (visualCornerDp / uniformScale.coerceAtLeast(0.12f)).coerceIn(4f, STAGE_SLEEVE_DP * 0.5f)
                        }
                    }
                    shape = Motion.roundedCornerShape(unscaledCornerDp)
                    clip = true
                }
                .then(
                    if (stageTheme == PlayerStageTheme.VINYL_SLEEVE || stageTheme == PlayerStageTheme.LIQUID_GLASS) {
                        Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            when (stageTheme) {
                PlayerStageTheme.OPEN_PLATTER -> {
                    VinylDiscCanvas(
                        labelArtworkUri = artworkUri,
                        rotationProvider = { spin?.angle ?: 0f },
                        discMaterial = discMaterial,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                PlayerStageTheme.OPTICAL_DECK -> {
                    OpticalJewelCaseSurface(
                        artworkUri = artworkUri,
                        rotationProvider = { spin?.opticalAngle ?: 0f },
                        discMaterial = discMaterial,
                        cornerRadiusDp = 5f,
                        isMini = false,
                        playWhenReady = isPlaying,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                PlayerStageTheme.VINYL_SLEEVE,
                PlayerStageTheme.LIQUID_GLASS -> {
                    if (artworkUri.isNotBlank()) {
                        AsyncImage(
                            model = imgRequest,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = LocalVinylDynamicAccent.current,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
            }
        }
    }
}
