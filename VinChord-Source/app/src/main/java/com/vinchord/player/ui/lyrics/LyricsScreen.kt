package com.vinchord.player.ui.lyrics
import com.vinchord.player.ui.theme.rememberSmoothReadableAccent
import com.vinchord.player.ui.theme.rememberSmoothContrastColor
import com.vinchord.player.ui.components.QuietGlassSurface
import com.vinchord.player.ui.components.LocalQuietGlassHazeState
import com.vinchord.player.ui.components.LocalLiquidGlassBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawWithCache
import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.components.backdrop.backdrops.layerBackdrop
import com.vinchord.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import android.content.ContextWrapper
import android.app.Activity
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.vinchord.player.ui.components.rememberAppleFling
import com.vinchord.player.ui.components.appleBouncyOverscroll
import com.vinchord.player.ui.components.rememberLyricsFling
import com.vinchord.player.ui.theme.RefreshRateManager

import kotlinx.coroutines.flow.StateFlow
import com.vinchord.player.playback.PlaybackClockTick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vinchord.player.ui.theme.VinylSleeveShape
import androidx.compose.ui.geometry.Offset

import com.vinchord.player.ui.theme.Motion

import android.os.Build

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import androidx.compose.ui.graphics.asComposeRenderEffect

import androidx.compose.ui.graphics.CompositingStrategy

import androidx.compose.ui.graphics.BlendMode

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalUriHandler
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.components.MinimalGlowProgressBar
import kotlin.math.abs
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Download
import com.vinchord.player.lyrics.TimedWordSpan
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import com.vinchord.player.lyrics.AiTranslationConfig
import com.vinchord.player.lyrics.LyricsTranslationManager
import com.vinchord.player.ui.components.BrokenVinylEmptyIcon
import com.vinchord.player.ui.components.VinylSpinLoader
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Translate
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.data.local.TrackEntity
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import com.vinchord.player.lyrics.LyricsPlaybackClock
import com.vinchord.player.lyrics.LyricsTimeline
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.drawText
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFontFamilyResolver
import com.vinchord.player.lyrics.LyricsLetterWaveEngine
import androidx.compose.foundation.Canvas
import com.vinchord.player.lyrics.LyricLine
import com.vinchord.player.lyrics.LyricVocalRole
import com.vinchord.player.lyrics.LyricsExpressionAnalyzer
import com.vinchord.player.lyrics.LyricsTimelineEngine
import com.vinchord.player.lyrics.TimedLyricLine
import com.vinchord.player.lyrics.rememberLyricsPlaybackClock
import kotlinx.coroutines.delay
import com.vinchord.player.lyrics.LyricsCandidate
import com.vinchord.player.lyrics.LyricsSyncType
import com.vinchord.player.lyrics.ParsedLyrics
import androidx.compose.ui.draw.blur
import com.vinchord.player.data.local.LyricsColorMode
import com.vinchord.player.data.local.LyricsColorPalette
import com.vinchord.player.data.local.LyricsBackgroundStyle
import com.vinchord.player.data.local.LyricsAnimationStyle
import com.vinchord.player.data.local.LyricsDisplayMode
import com.vinchord.player.ui.components.FluidTypewriterLyricsText
import com.vinchord.player.data.local.LyricsAlignment
import com.vinchord.player.playback.PlaybackUiState
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylBackdropAccent
import com.vinchord.player.ui.theme.VinylCharcoal
import com.vinchord.player.ui.theme.VinylIvory
import com.vinchord.player.ui.theme.VinylMuted
import com.vinchord.player.ui.theme.VinylPill
import com.vinchord.player.ui.theme.formatDurationMs
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.displayCutoutPadding

@Composable
fun LyricsScreen(
    playbackState: PlaybackUiState,
    clockTickFlow: StateFlow<PlaybackClockTick>? = null,
    parsedLyrics: ParsedLyrics,
    candidates: List<LyricsCandidate>,
    fingerprintStatus: String?,
    intensity: Float,
    reducedMotion: Boolean,
    onClose: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFavourite: (TrackEntity) -> Unit,
    onAdjustSyncOffset: (Long) -> Unit,
    onSearchOnline: () -> Unit,
    onSelectCandidate: (LyricsCandidate) -> Unit,
    onImportLrc: () -> Unit,
    onIdentifyFingerprint: () -> Unit,
    onDownloadLyrics: () -> Unit = {},
    onHeaderDragDelta: (Float) -> Unit = {},
    onHeaderDragStopped: (Float) -> Unit = {},
    translationManager: LyricsTranslationManager? = null,
    preferredTranslationLanguage: String = "en",
    autoTranslateLyrics: Boolean = false,
    autoRomanizeLyrics: Boolean = false,
    aiTranslationConfig: AiTranslationConfig = AiTranslationConfig(),
    betterSyncedCandidate: LyricsCandidate? = null,
    onDismissBetterSynced: () -> Unit = {},
    isLoadingLyrics: Boolean = false,
    isSearchingCandidates: Boolean = false,
    lyricsDisplayMode: LyricsDisplayMode = LyricsDisplayMode.CLASSIC,
    onLyricsDisplayModeChanged: (LyricsDisplayMode) -> Unit = {},
    lyricsAnimationStyle: LyricsAnimationStyle = LyricsAnimationStyle.APPLE_SING,
    lyricsColorMode: LyricsColorMode = LyricsColorMode.MONOCHROME,
    lyricsColorPalette: LyricsColorPalette = LyricsColorPalette.ALBUM_TONAL,
    lyricsAlignment: LyricsAlignment = LyricsAlignment.LEFT,
    lyricsBackgroundStyle: LyricsBackgroundStyle = LyricsBackgroundStyle.ORIGINAL,
    lyricsBlurInactive: Boolean = true
) {
    val liveClock = clockTickFlow?.collectAsStateWithLifecycle()?.value
    val playbackState = if (liveClock != null) {
        playbackState.copy(
            positionMs = liveClock.positionMs,
            bufferedPositionMs = liveClock.bufferedPositionMs,
            durationMs = if (liveClock.durationMs > 0L) liveClock.durationMs else playbackState.durationMs
        )
    } else {
        playbackState
    }
    val track = playbackState.currentTrack
    val listState = rememberLazyListState()
    var showCandidateDialog by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    var sliderDragFraction by remember { mutableFloatStateOf(-1f) }

    // A. Single authoritative playback clock (native 60/90/120Hz frame-driven, freezes on pause, snaps on seek)
    val playbackClock = rememberLyricsPlaybackClock(
        trackId = track?.id ?: -1L,
        enginePositionMs = playbackState.positionMs,
        isPlaying = playbackState.isPlaying,
        playbackSpeed = playbackState.playbackSpeed,
        active = parsedLyrics.lines.isNotEmpty()
    )

    // B. Precompiled immutable timeline (compiled once per ParsedLyrics change, never per frame)
    val timeline = remember(parsedLyrics) { LyricsTimelineEngine.compile(parsedLyrics) }
    val translationScope = rememberCoroutineScope()
    val latestTrackId by rememberUpdatedState(track?.id)
    val latestLineCount by rememberUpdatedState(parsedLyrics.lines.size)

    var translationEnabled by remember(track?.id, autoTranslateLyrics) { mutableStateOf(autoTranslateLyrics) }
    var isTranslating by remember(track?.id, parsedLyrics.lines.size, preferredTranslationLanguage, aiTranslationConfig) { mutableStateOf(false) }
    var translatedMap by remember(track?.id, parsedLyrics.lines.size, preferredTranslationLanguage, aiTranslationConfig) { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var translationNote by remember(track?.id, parsedLyrics.lines.size, preferredTranslationLanguage, aiTranslationConfig) { mutableStateOf<String?>(null) }

    var romanizationEnabled by remember(track?.id, autoRomanizeLyrics) { mutableStateOf(autoRomanizeLyrics) }
    var isRomanizing by remember(track?.id, parsedLyrics.lines.size, aiTranslationConfig) { mutableStateOf(false) }
    var romanizedMap by remember(track?.id, parsedLyrics.lines.size, aiTranslationConfig) { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var romanizationNote by remember(track?.id, parsedLyrics.lines.size, aiTranslationConfig) { mutableStateOf<String?>(null) }

    val runTranslation: (Boolean) -> Unit = { forceRefresh ->
        val mgr = translationManager
        val expectedTid = track?.id
        val expectedCount = timeline.lines.size
        val titleSnap = track?.title.orEmpty()
        val artistSnap = track?.artist.orEmpty()
        if (mgr != null && expectedTid != null && expectedCount > 0 && !isTranslating) {
            translationScope.launch {
                isTranslating = true
                translationNote = null
                val result = mgr.translateLines(
                    trackId = expectedTid,
                    lines = timeline.lines.map { it.text },
                    targetLanguageCode = preferredTranslationLanguage,
                    aiConfig = aiTranslationConfig,
                    trackTitle = titleSnap,
                    trackArtist = artistSnap,
                    forceRefresh = forceRefresh
                )
                // Strict stale-result guard: never attach results after track switch
                if (latestTrackId == expectedTid && latestLineCount == expectedCount) {
                    result.onSuccess { res ->
                        translatedMap = res.translatedByIndex
                        translationNote = res.statusNote
                    }.onFailure { err ->
                        translationNote = err.message ?: "Translation unavailable offline"
                        translationEnabled = false
                    }
                    isTranslating = false
                }
            }
        }
    }

    val runRomanization: (Boolean) -> Unit = { forceRefresh ->
        val mgr = translationManager
        val expectedTid = track?.id
        val expectedCount = timeline.lines.size
        val titleSnap = track?.title.orEmpty()
        val artistSnap = track?.artist.orEmpty()
        if (mgr != null && expectedTid != null && expectedCount > 0 && !isRomanizing) {
            translationScope.launch {
                isRomanizing = true
                romanizationNote = null
                val result = mgr.romanizeLines(
                    trackId = expectedTid,
                    lines = timeline.lines.map { it.text },
                    aiConfig = aiTranslationConfig,
                    trackTitle = titleSnap,
                    trackArtist = artistSnap,
                    forceRefresh = forceRefresh
                )
                // Strict stale-result guard: never attach results after track switch
                if (latestTrackId == expectedTid && latestLineCount == expectedCount) {
                    result.onSuccess { res ->
                        romanizedMap = res.romanizedByIndex
                        romanizationNote = res.statusNote
                    }.onFailure { err ->
                        romanizationNote = err.message ?: "Romanization unavailable"
                        romanizationEnabled = false
                    }
                    isRomanizing = false
                }
            }
        }
    }

    LaunchedEffect(translationEnabled, track?.id, parsedLyrics.lines.size, preferredTranslationLanguage, aiTranslationConfig) {
        if (translationEnabled && translatedMap.isEmpty() && timeline.lines.isNotEmpty() && translationManager != null) {
            runTranslation(false)
        }
    }

    LaunchedEffect(romanizationEnabled, track?.id, parsedLyrics.lines.size, aiTranslationConfig) {
        if (romanizationEnabled && romanizedMap.isEmpty() && timeline.lines.isNotEmpty() && translationManager != null) {
            runRomanization(false)
        }
    }

    // Derived active line index — recomposes ONLY when active line changes, NEVER on every frame!
    val activeIndex by remember(timeline) {
        derivedStateOf {
            LyricsTimelineEngine.evaluate(timeline, playbackClock.positionMs).activeLineIndex
        }
    }
    // 380ms Apple-Music-style scroll lookahead so staggered per-line springs glide just before vocals land
    val scrollActiveIndex by remember(timeline) {
        derivedStateOf {
            LyricsTimelineEngine.evaluate(timeline, playbackClock.positionMs + 380L).activeLineIndex
        }
    }

    // E. Intelligent Continuous Lyrics Scroll Controller:
    // - Suspends auto-scroll through both finger drag AND inertial fling coasting so manual
    //   scrolling never fights auto-scroll; starts resume timer only after fling settles.
    // - Serializes auto-scroll animations via autoScrollJob so rapid vocal lines retarget cleanly.
    val hostView = androidx.compose.ui.platform.LocalView.current
    val isUserScrolling by listState.interactionSource.collectIsDraggedAsState()
    var manualScrollHold by remember { mutableStateOf(false) }
    var returnToCurrentTrigger by remember { mutableIntStateOf(0) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var lastAutoScrolledIndex by remember(timeline) { mutableStateOf(-1) }
    val scrollScope = rememberCoroutineScope()
    var autoScrollJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val isManualFlingOrDrag = isUserScrolling || (listState.isScrollInProgress && !isProgrammaticScroll)

    LaunchedEffect(isUserScrolling, listState.isScrollInProgress) {
        RefreshRateManager.voteInteractiveFrameRate(hostView, isUserScrolling || listState.isScrollInProgress)
    }

    LaunchedEffect(isManualFlingOrDrag) {
        if (isManualFlingOrDrag) {
            autoScrollJob?.cancel()
            isProgrammaticScroll = false
            manualScrollHold = true
        } else if (manualScrollHold) {
            delay(4_500L)
            manualScrollHold = false
        }
    }

    suspend fun scrollToReadingZone(targetIndex: Int, instantIfFar: Boolean = true) {
        if (targetIndex !in timeline.lines.indices) return
        val layoutInfo = listState.layoutInfo
        val viewportH = layoutInfo.viewportSize.height
        // Center horizontal focal band so live lyrics stay effortlessly anchored for focus & readability
        val readingAnchorPx = (viewportH * 0.42f).toInt().coerceAtLeast(116)

        isProgrammaticScroll = true
        try {
            val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            if (visibleItem != null && !reducedMotion) {
                val deltaPx = (visibleItem.offset - readingAnchorPx).toFloat()
                if (abs(deltaPx) > 2f) {
                    listState.animateScrollBy(
                        value = deltaPx,
                        animationSpec = Motion.lyricsScroll()
                    )
                }
            } else {
                val jumpDist = if (lastAutoScrolledIndex >= 0) abs(targetIndex - lastAutoScrolledIndex) else Int.MAX_VALUE
                if (reducedMotion || (instantIfFar && jumpDist > 16)) {
                    listState.scrollToItem(index = targetIndex, scrollOffset = -readingAnchorPx)
                } else {
                    listState.animateScrollToItem(index = targetIndex, scrollOffset = -readingAnchorPx)
                }
            }
            lastAutoScrolledIndex = targetIndex
        } finally {
            isProgrammaticScroll = false
        }
    }

    LaunchedEffect(scrollActiveIndex, manualScrollHold, returnToCurrentTrigger, timeline) {
        val target = if (scrollActiveIndex in timeline.lines.indices) scrollActiveIndex else activeIndex
        if (!manualScrollHold && target in timeline.lines.indices) {
            autoScrollJob?.cancel()
            isProgrammaticScroll = true
            autoScrollJob = scrollScope.launch {
                scrollToReadingZone(target, instantIfFar = returnToCurrentTrigger == 0)
            }
        }
    }

    val rootLyricsAdaptive = LocalVinylAdaptiveLayout.current
    val isDarkLyricsStageGlobal = lyricsBackgroundStyle != LyricsBackgroundStyle.SIMPLE
    val isAppDarkThemeGlobal = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val lyricsHostView = LocalView.current
    DisposableEffect(isDarkLyricsStageGlobal, isAppDarkThemeGlobal) {
        val activity = generateSequence(lyricsHostView.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()
        val window = activity?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, lyricsHostView).isAppearanceLightStatusBars = !isDarkLyricsStageGlobal
        }
        onDispose {
            if (window != null) {
                WindowCompat.getInsetsController(window, lyricsHostView).isAppearanceLightStatusBars = !isAppDarkThemeGlobal
            }
        }
    }

    // Dedicated Lyrics-local backdrop sources provided to ALL Lyrics children & dialogs
    // (portrait, dual-pane, and Select Matching Lyrics dialog) so Library never bleeds through.
    val lyricsHazeState = rememberHazeState()
    val lyricsLiquidBackdrop = rememberLayerBackdrop()
    val lyricsGlassStyle = LocalGlassSurfaceStyle.current
    val lyricsIsGlassmorphism = lyricsGlassStyle == GlassSurfaceStyle.GLASSMORPHISM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val lyricsIsFrosted = lyricsGlassStyle == GlassSurfaceStyle.FROSTED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    CompositionLocalProvider(
        LocalQuietGlassHazeState provides if (lyricsIsFrosted) lyricsHazeState else null,
        LocalLiquidGlassBackdrop provides if (lyricsIsGlassmorphism) lyricsLiquidBackdrop else null
    ) {
    if (rootLyricsAdaptive.useDualPaneLyrics) {
        val safeDuration = playbackState.durationMs.coerceAtLeast(1L)
        val liveFraction = (playbackState.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
        val displayFraction = if (sliderDragFraction >= 0f) sliderDragFraction else liveFraction
        val displayPosMs = (displayFraction * safeDuration).toLong()
        val isWideDualPane = !rootLyricsAdaptive.isShortLandscape
        val dualPaneGap = if (rootLyricsAdaptive.effectiveHingeGapDp > 0.dp) {
            rootLyricsAdaptive.effectiveHingeGapDp
        } else if (isWideDualPane) {
            22.dp
        } else {
            16.dp
        }

        val isCleanWhite = lyricsBackgroundStyle == LyricsBackgroundStyle.SIMPLE
        val effectiveBlurEnabled = lyricsBlurInactive && !isCleanWhite
        val cleanWhiteCanvas = Color(0xFFFAFAFA)
        val cleanWhiteInk = Color(0xFF141416)
        val dualStageBg = if (isCleanWhite) cleanWhiteCanvas else Color.Black
        val dualInk = if (isCleanWhite) VinylCharcoal else VinylIvory
        val dualPillBg = if (isCleanWhite) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.12f)
        val dualPillBgStrong = if (isCleanWhite) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.16f)
        val dualPillBorder = if (isCleanWhite) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.18f)
        val dualIsDark = !isCleanWhite
        val dualRawAccent = LocalVinylBackdropAccent.current
        val dualPrimaryWash by animateColorAsState(
            targetValue = dualRawAccent,
            animationSpec = tween(durationMillis = 520),
            label = "dualLyricsPrimaryWash"
        )
        val dualSecondaryTarget = remember(dualRawAccent, dualIsDark) {
            val companion = if (dualIsDark) Color(0xFF1F2A3C) else Color(0xFFDCE4F2)
            androidx.compose.ui.graphics.lerp(dualRawAccent, companion, if (dualIsDark) 0.42f else 0.52f)
        }
        val dualSecondaryWash by animateColorAsState(
            targetValue = dualSecondaryTarget,
            animationSpec = tween(durationMillis = 560),
            label = "dualLyricsSecondaryWash"
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(dualStageBg)
                .then(if (lyricsIsFrosted) Modifier.hazeSource(state = lyricsHazeState) else Modifier)
                .then(if (lyricsIsGlassmorphism) Modifier.layerBackdrop(lyricsLiquidBackdrop) else Modifier)
                .drawWithCache {
                    val gradHeight = (size.height * 0.72f).coerceAtLeast(300.dp.toPx())
                    val topAlpha = if (dualIsDark) 0.42f else 0.18f
                    val paneAlpha = if (dualIsDark) 0.30f else 0.14f
                    val maxDim = maxOf(size.width, gradHeight).coerceAtLeast(1f)
                    val studioWash = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to dualPrimaryWash.copy(alpha = topAlpha),
                            0.45f to dualSecondaryWash.copy(alpha = topAlpha * 0.72f),
                            0.85f to dualSecondaryWash.copy(alpha = topAlpha * 0.18f),
                            1.00f to Color.Transparent
                        ),
                        startY = 0f,
                        endY = gradHeight
                    )
                    val leftPaneGlow = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to dualPrimaryWash.copy(alpha = paneAlpha),
                            0.55f to dualPrimaryWash.copy(alpha = paneAlpha * 0.32f),
                            1.00f to Color.Transparent
                        ),
                        center = Offset(size.width * 0.22f, gradHeight * 0.30f),
                        radius = maxDim * 0.70f
                    )
                    val rightPaneGlow = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to dualSecondaryWash.copy(alpha = paneAlpha * 0.85f),
                            0.55f to dualSecondaryWash.copy(alpha = paneAlpha * 0.28f),
                            1.00f to Color.Transparent
                        ),
                        center = Offset(size.width * 0.80f, gradHeight * 0.42f),
                        radius = maxDim * 0.68f
                    )
                    val bottomFeather = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.58f to Color.Transparent,
                            0.86f to dualStageBg.copy(alpha = 0.72f),
                            1.00f to dualStageBg
                        ),
                        startY = 0f,
                        endY = gradHeight
                    )
                    onDrawBehind {
                        drawRect(color = dualStageBg)
                        drawRect(brush = studioWash, size = size.copy(height = gradHeight))
                        drawRect(brush = leftPaneGlow, size = size.copy(height = gradHeight))
                        drawRect(brush = rightPaneGlow, size = size.copy(height = gradHeight))
                        drawRect(brush = bottomFeather, size = size.copy(height = gradHeight))
                    }
                }
        ) {
            if (lyricsBackgroundStyle == LyricsBackgroundStyle.BLURRED_ART) {
                val artUri = playbackState.currentTrack?.displaySleeveUri.orEmpty()
                if (artUri.isNotBlank()) {
                    AsyncImage(
                        model = rememberVinylArtRequest(artUri, VinylArtBucket.THUMB_160),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(36.dp)
                            .graphicsLayer { alpha = 0.42f; scaleX = 1.15f; scaleY = 1.15f }
                    )
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.52f)))
                }
            }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(
                    horizontal = if (isWideDualPane) 24.dp else 16.dp,
                    vertical = if (isWideDualPane) 16.dp else 10.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(dualPaneGap)
        ) {
            // LEFT PANE: Compact Studio Deck (Back, Artwork, Title, Sync Offset, Seek & Transport)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (isCleanWhite) Color.Black.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.08f),
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight()
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { dy -> onHeaderDragDelta(dy) },
                        onDragStopped = { velocity -> onHeaderDragStopped(velocity) }
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Top bar: Back + Source + Favourite
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            onClick = onClose,
                            shape = RoundedCornerShape(16.dp),
                            color = if (isCleanWhite) Color.Black.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.14f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Close lyrics",
                                tint = dualInk,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp).size(18.dp)
                            )
                        }
                        Text(
                            text = parsedLyrics.source.ifBlank { "Lyrics" },
                            style = MaterialTheme.typography.labelSmall,
                            color = dualInk.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            textAlign = TextAlign.Center
                        )
                        IconButton(
                            onClick = onIdentifyFingerprint,
                            enabled = track != null,
                            modifier = Modifier.size(30.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fingerprint,
                                contentDescription = "Identify audio",
                                tint = dualInk,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Middle: Square Sleeve + Track Title/Artist + Sync Offset Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(when { isWideDualPane -> 112.dp; rootLyricsAdaptive.heightDp < 395 -> 60.dp; else -> 76.dp })
                                .shadow(10.dp, VinylSleeveShape)
                                .clip(VinylSleeveShape)
                                .background(Color(0xFF22201E)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!track?.displaySleeveUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = rememberVinylArtRequest(track!!.displaySleeveUri, if (isWideDualPane) VinylArtBucket.GRID_440 else VinylArtBucket.GRID_320, VinylArtBucket.THUMB_160),
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track?.title ?: "Lyrics",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = dualInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track?.artist.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = dualInk.copy(alpha = 0.70f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    onClick = { onAdjustSyncOffset(parsedLyrics.syncOffsetMs - 250L) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = dualPillBg
                                ) {
                                    Text(
                                        text = "-0.25s",
                                        color = dualInk,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                                Surface(
                                    onClick = { onAdjustSyncOffset(parsedLyrics.syncOffsetMs + 250L) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = dualPillBg
                                ) {
                                    Text(
                                        text = "+0.25s",
                                        color = dualInk,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bottom: Compact Progress + Transport
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        MinimalGlowProgressBar(
                            progress = displayFraction,
                            activeColor = dualInk,
                            trackColor = dualInk.copy(alpha = 0.22f),
                            glowColor = dualInk,
                            onValueChange = { next -> sliderDragFraction = next },
                            onValueChangeFinished = {
                                if (sliderDragFraction >= 0f) {
                                    onSeekTo((sliderDragFraction * safeDuration).toLong())
                                    sliderDragFraction = -1f
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(formatDurationMs(displayPosMs), color = dualInk.copy(alpha = 0.65f), style = MaterialTheme.typography.labelSmall)
                            Text("-${formatDurationMs((safeDuration - displayPosMs).coerceAtLeast(0L))}", color = dualInk.copy(alpha = 0.65f), style = MaterialTheme.typography.labelSmall)
                        }

                    }
                }
            }

            // RIGHT PANE: Full-Height Scrollable Lyrics Stage + Subtle Top-Right Action Pill
            Box(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
            ) {
                if (parsedLyrics.lines.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isLoadingLyrics) {
                            VinylSpinLoader(size = 42.dp)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Finding lyrics...",
                                color = dualInk.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            BrokenVinylEmptyIcon(
                                size = 54.dp,
                                discColor = dualPillBg,
                                strokeColor = dualInk.copy(alpha = 0.65f)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No lyrics found",
                                color = dualInk.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    onClick = {
                                        onSearchOnline()
                                        showCandidateDialog = true
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = dualPillBg,
                                    contentColor = dualInk
                                ) {
                                    Text("Search", modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp), style = MaterialTheme.typography.labelLarge)
                                }
                                Surface(
                                    onClick = onImportLrc,
                                    shape = RoundedCornerShape(999.dp),
                                    color = dualPillBg,
                                    contentColor = dualInk
                                ) {
                                    Text("Import LRC", modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp), style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                } else {
                    val hasRightCircularTools = translationManager != null && timeline.lines.isNotEmpty()
                    if (lyricsDisplayMode != LyricsDisplayMode.CLASSIC) {
                        KineticLyricsStage(
                            displayMode = lyricsDisplayMode,
                            timeline = timeline,
                            playbackClock = playbackClock,
                            activeIndex = activeIndex,
                            isPlaying = playbackState.isPlaying,
                            primaryInk = dualInk,
                            accentColor = LocalVinylDynamicAccent.current,
                            secondaryAccent = LocalVinylDynamicAccent.current,
                            fontFamily = MaterialTheme.typography.headlineMedium.fontFamily ?: androidx.compose.ui.text.font.FontFamily.SansSerif,
                            songTitle = track?.title.orEmpty(),
                            artistName = track?.artist.orEmpty(),
                            translatedMap = translatedMap,
                            romanizedMap = romanizedMap,
                            showTranslation = translationEnabled,
                            showRomanization = romanizationEnabled,
                            reducedMotion = reducedMotion,
                            onSeekTo = onSeekTo,
                            modifier = Modifier
                                .fillMaxSize()
                                .draggable(
                                    orientation = Orientation.Vertical,
                                    state = rememberDraggableState { dy -> onHeaderDragDelta(dy) },
                                    onDragStopped = { vy -> onHeaderDragStopped(vy) }
                                )
                        )
                    } else {
                    LazyColumn(
                        flingBehavior = rememberLyricsFling(),
                        state = listState,
                        contentPadding = PaddingValues(
                            start = if (isWideDualPane) 16.dp else 10.dp,
                            end = if (hasRightCircularTools) 58.dp else 12.dp,
                            top = if (isWideDualPane) 52.dp else 42.dp,
                            bottom = if (isWideDualPane) 56.dp else 44.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (isWideDualPane) 18.dp else 16.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                val edgeBrush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color.Transparent,
                                        0.10f to Color.Black,
                                        0.88f to Color.Black,
                                        1.00f to Color.Transparent
                                    ),
                                    startY = 0f,
                                    endY = size.height
                                )
                                drawRect(brush = edgeBrush, blendMode = BlendMode.DstIn)
                            }
                    ) {
                        itemsIndexed(
                            items = timeline.lines,
                            key = { idx, line -> "${idx}_${line.startMs}" },
                            contentType = { _, _ -> "lyric_line" }
                        ) { idx, timedLine ->
                            val isActive = idx == activeIndex
                            val isPast = activeIndex >= 0 && idx < activeIndex
                            val targetAlpha = when {
                                timeline.syncType == LyricsSyncType.PLAIN -> 0.88f
                                isActive -> 1.0f
                                isPast -> 0.28f
                                else -> 0.42f
                            }
                            val animAlpha by animateFloatAsState(
                                targetValue = targetAlpha,
                                animationSpec = tween(
                                    durationMillis = if (reducedMotion) 0 else if (isActive) 110 else 260,
                                    easing = FastOutSlowInEasing
                                ),
                                label = "lyricLineAlphaLand"
                            )
                            val landDist = if (activeIndex >= 0) abs(idx - activeIndex) else 99
                            val landBlurDp = when {
                                reducedMotion || manualScrollHold || timeline.syncType == LyricsSyncType.PLAIN || isActive -> 0f
                                landDist == 1 -> 1.4f
                                landDist == 2 -> 2.6f
                                else -> 3.8f
                            }
                            CoordinatedLyricLineRow(
                                timedLine = timedLine,
                                timeline = timeline,
                                playbackClock = playbackClock,
                                isActive = isActive,
                                activeLineIndex = activeIndex,
                                isWordSynced = timeline.syncType == LyricsSyncType.WORD_SYNCED && timedLine.words.isNotEmpty(),
                                lineAlphaProvider = { animAlpha },
                                depthBlurDp = if (effectiveBlurEnabled) landBlurDp else 0f,
                                romanizedText = if (romanizationEnabled) romanizedMap[idx] else null,
                                translatedText = if (translationEnabled) translatedMap[idx] else null,
                                accentColor = LocalVinylDynamicAccent.current,
                                reducedMotion = reducedMotion,
                                textColor = if (isCleanWhite) cleanWhiteInk else Color.White,
                                mutedWordColor = (if (isCleanWhite) cleanWhiteInk else Color.White).copy(alpha = if (isCleanWhite) 0.30f else 0.34f),
                                animationStyle = lyricsAnimationStyle,
                                colorMode = lyricsColorMode,
                                colorPalette = lyricsColorPalette,
                                lyricsAlignment = lyricsAlignment,
                                blurInactive = effectiveBlurEnabled,
                                onSeekTo = { if (timedLine.startMs >= 0L) onSeekTo(timedLine.startMs) }
                            )
                        }
                    }

                    }
                    // Quick Display Mode cycle pill (landscape)
                    Surface(
                        onClick = {
                            val entries = LyricsDisplayMode.entries
                            val next = entries[(entries.indexOf(lyricsDisplayMode) + 1) % entries.size]
                            onLyricsDisplayModeChanged(next)
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (isCleanWhite) Color.Black.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.40f),
                        contentColor = dualInk,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 6.dp, top = 2.dp)
                    ) {
                        Text(
                            text = lyricsDisplayMode.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = lyricsDisplayMode == LyricsDisplayMode.CLASSIC && manualScrollHold && activeIndex in timeline.lines.indices,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(180)),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    ) {
                        QuietGlassSurface(
                            shape = RoundedCornerShape(50),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .vinylBouncyTouch(pressedScale = 0.94f)
                                .clickable {
                                    isProgrammaticScroll = true
                                    manualScrollHold = false
                                    returnToCurrentTrigger += 1
                                }
                        ) {
                            Text(
                                text = "Return to current line",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = LocalVinylDynamicAccent.current,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                // Subtle top-right action pill (Search, Import LRC, Fingerprint)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isCleanWhite) Color.Black.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.35f),
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                onSearchOnline()
                                showCandidateDialog = true
                            },
                            modifier = Modifier.size(30.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Search lyrics", tint = dualInk, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = onImportLrc, modifier = Modifier.size(30.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                            Icon(Icons.Default.UploadFile, contentDescription = "Import LRC", tint = dualInk, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = onDownloadLyrics, enabled = track != null, modifier = Modifier.size(30.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                            Icon(Icons.Default.Download, contentDescription = "Download or save lyrics", tint = dualInk, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Right-side vertical circular buttons for Romanization & Translation (keeps lyrics style intact)
                if (translationManager != null && timeline.lines.isNotEmpty()) {
                    val trAccent = if (isCleanWhite) cleanWhiteInk else Color.White
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 4.dp)
                    ) {
                        // Circular Romanize button (Aa)
                        Surface(
                            onClick = { romanizationEnabled = !romanizationEnabled },
                            shape = CircleShape,
                            color = if (romanizationEnabled) trAccent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.12f),
                            border = BorderStroke(
                                width = 0.85.dp,
                                color = if (romanizationEnabled) trAccent.copy(alpha = 0.65f) else dualPillBorder
                            ),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isRomanizing) {
                                    VinylSpinLoader(size = 16.dp, accentColor = trAccent)
                                } else {
                                    Text(
                                        text = "Aa",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (romanizationEnabled) trAccent else dualInk.copy(alpha = 0.92f)
                                    )
                                }
                            }
                        }

                        // Circular Translate button
                        Surface(
                            onClick = { translationEnabled = !translationEnabled },
                            shape = CircleShape,
                            color = if (translationEnabled) trAccent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.12f),
                            border = BorderStroke(
                                width = 0.85.dp,
                                color = if (translationEnabled) trAccent.copy(alpha = 0.65f) else dualPillBorder
                            ),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isTranslating) {
                                    VinylSpinLoader(size = 16.dp, accentColor = trAccent)
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Translate,
                                        contentDescription = "Translate lyrics",
                                        tint = if (translationEnabled) trAccent else dualInk.copy(alpha = 0.92f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Circular Regenerate button when either layer is active
                        if ((translationEnabled || romanizationEnabled) && !isTranslating && !isRomanizing) {
                            Surface(
                                onClick = {
                                    if (translationEnabled) runTranslation(true)
                                    if (romanizationEnabled) runRomanization(true)
                                },
                                shape = CircleShape,
                                color = dualPillBg,
                                border = BorderStroke(0.75.dp, dualPillBorder),
                                modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Regenerate lyrics layers",
                                        tint = dualInk.copy(alpha = 0.86f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    } else {
        val density = LocalDensity.current
        var headerHeightPx by remember { mutableIntStateOf(0) }
        var bottomDockHeightPx by remember { mutableIntStateOf(0) }
        val topPaddingDp = with(density) { headerHeightPx.toDp() }.coerceAtLeast(94.dp)
        val bottomPaddingDp = with(density) { bottomDockHeightPx.toDp() }.coerceAtLeast(116.dp)

        val isCleanWhite = lyricsBackgroundStyle == LyricsBackgroundStyle.SIMPLE
        val effectiveBlurEnabled = lyricsBlurInactive && !isCleanWhite
        val cleanWhiteCanvas = Color(0xFFFAFAFA)
        val cleanWhiteInk = Color(0xFF141416)
        val stageBgColor = if (isCleanWhite) cleanWhiteCanvas else Color.Black
        val stageInk = if (isCleanWhite) VinylCharcoal else VinylIvory
        val stagePillBg = if (isCleanWhite) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.11f)
        val stagePillBgStrong = if (isCleanWhite) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.14f)
        val stageScrim = if (isCleanWhite) cleanWhiteCanvas else Color.Black
        val lyricsIsDark = !isCleanWhite
        val lyricsRawAccent = LocalVinylBackdropAccent.current
        val lyricsPrimaryWash by animateColorAsState(
            targetValue = lyricsRawAccent,
            animationSpec = tween(durationMillis = 520),
            label = "lyricsPrimaryWash"
        )
        val lyricsSecondaryTarget = remember(lyricsRawAccent, lyricsIsDark) {
            val companion = if (lyricsIsDark) Color(0xFF1F2A3C) else Color(0xFFDCE4F2)
            androidx.compose.ui.graphics.lerp(lyricsRawAccent, companion, if (lyricsIsDark) 0.42f else 0.52f)
        }
        val lyricsSecondaryWash by animateColorAsState(
            targetValue = lyricsSecondaryTarget,
            animationSpec = tween(durationMillis = 560),
            label = "lyricsSecondaryWash"
        )

        // Full-screen lyrics stage with 2-panel song-reactive accent blur
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(stageBgColor)
        ) {
            // 1. Full-bleed lyrics & particles canvas captured into Lyrics-local backdrop
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (lyricsIsFrosted) Modifier.hazeSource(state = lyricsHazeState) else Modifier)
                    .then(if (lyricsIsGlassmorphism) Modifier.layerBackdrop(lyricsLiquidBackdrop) else Modifier)
                    .drawWithCache {
                        val gradHeight = (size.height * 0.62f).coerceAtLeast(420.dp.toPx())
                        val topAlpha = if (lyricsIsDark) 0.44f else 0.20f
                        val midPeakAlpha = if (lyricsIsDark) 0.50f else 0.26f
                        val panePrimaryAlpha = if (lyricsIsDark) 0.34f else 0.16f
                        val paneSecondaryAlpha = if (lyricsIsDark) 0.28f else 0.14f
                        val maxDim = maxOf(size.width, gradHeight).coerceAtLeast(1f)
                        val studioWash = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to lyricsPrimaryWash.copy(alpha = topAlpha),
                                0.28f to lyricsPrimaryWash.copy(alpha = midPeakAlpha * 0.86f),
                                0.56f to lyricsSecondaryWash.copy(alpha = midPeakAlpha * 0.68f),
                                0.84f to lyricsSecondaryWash.copy(alpha = midPeakAlpha * 0.22f),
                                1.00f to Color.Transparent
                            ),
                            startY = 0f,
                            endY = gradHeight
                        )
                        val leftPaneGlow = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to lyricsPrimaryWash.copy(alpha = panePrimaryAlpha),
                                0.52f to lyricsPrimaryWash.copy(alpha = panePrimaryAlpha * 0.36f),
                                1.00f to Color.Transparent
                            ),
                            center = Offset(size.width * 0.18f, gradHeight * 0.28f),
                            radius = maxDim * 0.78f
                        )
                        val rightPaneGlow = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to lyricsSecondaryWash.copy(alpha = paneSecondaryAlpha),
                                0.52f to lyricsSecondaryWash.copy(alpha = paneSecondaryAlpha * 0.36f),
                                1.00f to Color.Transparent
                            ),
                            center = Offset(size.width * 0.84f, gradHeight * 0.44f),
                            radius = maxDim * 0.74f
                        )
                        val bottomFeather = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                0.56f to Color.Transparent,
                                0.84f to stageBgColor.copy(alpha = 0.70f),
                                1.00f to stageBgColor
                            ),
                            startY = 0f,
                            endY = gradHeight
                        )
                        onDrawBehind {
                            drawRect(color = stageBgColor)
                            drawRect(brush = studioWash, size = size.copy(height = gradHeight))
                            drawRect(brush = leftPaneGlow, size = size.copy(height = gradHeight))
                            drawRect(brush = rightPaneGlow, size = size.copy(height = gradHeight))
                            drawRect(brush = bottomFeather, size = size.copy(height = gradHeight))
                        }
                    }
            ) {
                if (lyricsBackgroundStyle == LyricsBackgroundStyle.BLURRED_ART) {
                    val artUri = playbackState.currentTrack?.displaySleeveUri.orEmpty()
                    if (artUri.isNotBlank()) {
                        AsyncImage(
                            model = rememberVinylArtRequest(artUri, VinylArtBucket.THUMB_160),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(36.dp)
                                .graphicsLayer { alpha = 0.44f; scaleX = 1.16f; scaleY = 1.16f }
                        )
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.50f)))
                    }
                }
                if (parsedLyrics.lines.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topPaddingDp + 16.dp, bottom = bottomPaddingDp + 16.dp, start = 32.dp, end = 32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isLoadingLyrics) {
                            VinylSpinLoader(size = 48.dp)
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Finding lyrics...",
                                color = stageInk.copy(alpha = 0.80f),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            BrokenVinylEmptyIcon(
                                size = 60.dp,
                                discColor = stagePillBg,
                                strokeColor = stageInk.copy(alpha = 0.65f)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "No lyrics found",
                                color = stageInk.copy(alpha = 0.86f),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Surface(
                                onClick = {
                                    onSearchOnline()
                                    showCandidateDialog = true
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = stagePillBgStrong,
                                contentColor = stageInk
                            ) {
                                Text("Search Multi-Source Lyrics", modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp), style = MaterialTheme.typography.labelLarge)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                onClick = onImportLrc,
                                shape = RoundedCornerShape(999.dp),
                                color = stagePillBg,
                                contentColor = stageInk.copy(alpha = 0.90f)
                            ) {
                                Text("Import Local .lrc / .ttml", modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp), style = MaterialTheme.typography.labelLarge)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                onClick = onIdentifyFingerprint,
                                shape = RoundedCornerShape(999.dp),
                                color = stagePillBg,
                                contentColor = stageInk.copy(alpha = 0.90f)
                            ) {
                                Text("Identify via Audio Fingerprint", modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                } else {
                    val lyricsAdaptive = LocalVinylAdaptiveLayout.current
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (lyricsAdaptive.useDualPaneLyrics && track != null) {
                            Column(
                                modifier = Modifier
                                    .weight(0.38f)
                                    .fillMaxHeight()
                                    .padding(start = 24.dp, end = 8.dp, top = topPaddingDp + 16.dp, bottom = bottomPaddingDp + 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = if (lyricsAdaptive.isShortLandscape) 140.dp else 220.dp)
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .shadow(18.dp, VinylSleeveShape)
                                        .clip(VinylSleeveShape)
                                        .background(Color(0xFF141414)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (track.displaySleeveUri.isNotBlank()) {
                                        AsyncImage(
                                            model = rememberVinylArtRequest(track.displaySleeveUri, VinylArtBucket.HERO_720, VinylArtBucket.GRID_320),
                                            contentDescription = track.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                if (!lyricsAdaptive.isShortLandscape) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = stageInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = track.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = stageInk.copy(alpha = 0.68f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(if (lyricsAdaptive.useDualPaneLyrics) 0.62f else 1f)
                                .fillMaxHeight()
                        ) {
                            if (lyricsDisplayMode != LyricsDisplayMode.CLASSIC) {
                                KineticLyricsStage(
                                    displayMode = lyricsDisplayMode,
                                    timeline = timeline,
                                    playbackClock = playbackClock,
                                    activeIndex = activeIndex,
                                    isPlaying = playbackState.isPlaying,
                                    primaryInk = if (isCleanWhite) cleanWhiteInk else Color.White,
                                    accentColor = LocalVinylDynamicAccent.current,
                                    secondaryAccent = LocalVinylDynamicAccent.current,
                                    fontFamily = MaterialTheme.typography.headlineMedium.fontFamily ?: androidx.compose.ui.text.font.FontFamily.SansSerif,
                                    songTitle = track?.title.orEmpty(),
                                    artistName = track?.artist.orEmpty(),
                                    translatedMap = translatedMap,
                                    romanizedMap = romanizedMap,
                                    showTranslation = translationEnabled,
                                    showRomanization = romanizationEnabled,
                                    reducedMotion = reducedMotion,
                                    onSeekTo = onSeekTo,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .draggable(
                                            orientation = Orientation.Vertical,
                                            state = rememberDraggableState { dy -> onHeaderDragDelta(dy) },
                                            onDragStopped = { vy -> onHeaderDragStopped(vy) }
                                        )
                                        .padding(bottom = bottomPaddingDp)
                                )
                            } else {
                            LazyColumn(
                                flingBehavior = rememberLyricsFling(),
                                state = listState,
                                contentPadding = PaddingValues(
                                    start = 24.dp,
                                    end = 24.dp,
                                    top = topPaddingDp + 38.dp,
                                    bottom = bottomPaddingDp + 48.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(30.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .appleBouncyOverscroll()
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                    .drawWithContent {
                                        drawContent()
                                        // 16-stop cubic smoothstep Apple Music viewport top/bottom edge feather mask
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0.00f to Color.Transparent,
                                                0.04f to Color.Black.copy(alpha = 0.049f),
                                                0.07f to Color.Black.copy(alpha = 0.175f),
                                                0.10f to Color.Black.copy(alpha = 0.450f),
                                                0.13f to Color.Black.copy(alpha = 0.741f),
                                                0.16f to Color.Black.copy(alpha = 0.951f),
                                                0.19f to Color.Black,
                                                0.82f to Color.Black,
                                                0.85f to Color.Black.copy(alpha = 0.951f),
                                                0.88f to Color.Black.copy(alpha = 0.741f),
                                                0.91f to Color.Black.copy(alpha = 0.450f),
                                                0.94f to Color.Black.copy(alpha = 0.175f),
                                                0.97f to Color.Black.copy(alpha = 0.049f),
                                                1.00f to Color.Transparent
                                            ),
                                            blendMode = BlendMode.DstIn
                                        )
                                    }
                            ) {
                                itemsIndexed(
                                    items = timeline.lines,
                                    key = { idx, line -> "${idx}_${line.startMs}" },
                                    contentType = { _, _ -> "lyric_line" }
                                ) { idx, timedLine ->
                                    val isActive = idx == activeIndex
                                    val isPast = activeIndex >= 0 && idx < activeIndex
                                    val dist = if (activeIndex >= 0) abs(idx - activeIndex) else 99
                                    // Apple Music Sing distance-aware opacity falloff
                                    val targetAlpha = when {
                                        timeline.syncType == LyricsSyncType.PLAIN -> 0.88f
                                        isActive -> 1.0f
                                        dist == 1 && !isPast -> 0.54f
                                        dist == 2 && !isPast -> 0.34f
                                        !isPast -> 0.20f
                                        dist == 1 -> 0.28f
                                        else -> 0.16f
                                    }
                                    val animAlpha by animateFloatAsState(
                                        targetValue = targetAlpha,
                                        animationSpec = tween(
                                            durationMillis = if (reducedMotion) 0 else if (isActive) 110 else 280,
                                            easing = FastOutSlowInEasing
                                        ),
                                        label = "lyricLineAlpha"
                                    )

                                    // Real Apple Music Gaussian depth-of-field blur on inactive lines
                                    val targetBlurDp = when {
                                        reducedMotion || manualScrollHold || timeline.syncType == LyricsSyncType.PLAIN || isActive -> 0f
                                        dist == 1 -> 1.6f
                                        dist == 2 -> 3.2f
                                        else -> 4.8f
                                    }
                                    CoordinatedLyricLineRow(
                                        timedLine = timedLine,
                                        timeline = timeline,
                                        playbackClock = playbackClock,
                                        isActive = isActive,
                                        activeLineIndex = activeIndex,
                                        isWordSynced = timeline.syncType == LyricsSyncType.WORD_SYNCED && timedLine.words.isNotEmpty(),
                                        lineAlphaProvider = { animAlpha },
                                        depthBlurDp = if (effectiveBlurEnabled) targetBlurDp else 0f,
                                        romanizedText = if (romanizationEnabled) romanizedMap[idx] else null,
                                        translatedText = if (translationEnabled) translatedMap[idx] else null,
                                        accentColor = LocalVinylDynamicAccent.current,
                                        reducedMotion = reducedMotion,
                                        textColor = if (isCleanWhite) cleanWhiteInk else Color.White,
                                        mutedWordColor = (if (isCleanWhite) cleanWhiteInk else Color.White).copy(alpha = if (isCleanWhite) 0.30f else 0.34f),
                                        animationStyle = lyricsAnimationStyle,
                                        colorMode = lyricsColorMode,
                                        colorPalette = lyricsColorPalette,
                                        lyricsAlignment = lyricsAlignment,
                                        blurInactive = effectiveBlurEnabled,
                                        onSeekTo = { if (timedLine.startMs >= 0L) onSeekTo(timedLine.startMs) }
                                    )
                                }
                            }

                            }

                            // Quick Display Mode switcher pill
                            Surface(
                                onClick = {
                                    val entries = LyricsDisplayMode.entries
                                    val next = entries[(entries.indexOf(lyricsDisplayMode) + 1) % entries.size]
                                    onLyricsDisplayModeChanged(next)
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = stagePillBgStrong,
                                contentColor = stageInk,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = topPaddingDp + 8.dp, end = 16.dp)
                            ) {
                                Text(
                                    text = lyricsDisplayMode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                )
                            }

                            // Floating Kyant0/Haze glass return-to-current-line pill when user manually scrolls away
                            androidx.compose.animation.AnimatedVisibility(
                                visible = lyricsDisplayMode == LyricsDisplayMode.CLASSIC && manualScrollHold && activeIndex in timeline.lines.indices,
                                enter = fadeIn(tween(180)),
                                exit = fadeOut(tween(180)),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .zIndex(4f)
                                    .padding(bottom = bottomPaddingDp + 14.dp)
                            ) {
                                QuietGlassSurface(
                                    shape = RoundedCornerShape(50),
                                    shadowElevation = 6.dp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .vinylBouncyTouch(pressedScale = 0.94f)
                                        .clickable {
                                            isProgrammaticScroll = true
                                            manualScrollHold = false
                                            returnToCurrentTrigger += 1
                                        }
                                ) {
                                    Text(
                                        text = "Return to current line",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = LocalVinylDynamicAccent.current,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Soft top depth shadow right under the floating Ivory card so lyrics feel like they glide inside it
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = (topPaddingDp - 24.dp).coerceAtLeast(0.dp))
                    .height(72.dp)
                    .zIndex(1f)
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to stageScrim.copy(alpha = 0.34f),
                                0.45f to stageScrim.copy(alpha = 0.16f),
                                1.0f to Color.Transparent
                            )
                        )
                    )
            )

            // 3. Blurred Frosted / kyant0 Glassmorphism Upper Window with theme & live contrast-aware texts
            val isDarkLyricsHeader = stageScrim.luminance() < 0.5f
            val headerRefSurface = if (isDarkLyricsHeader) Color(0xFF14161D) else Color(0xFFF5F3EC)
            val headerPrimaryInk = rememberSmoothContrastColor(
                target = if (isDarkLyricsHeader) Color(0xFFF6F7FB) else Color(0xFF141312),
                surface = headerRefSurface,
                minContrast = 7.0f
            )
            val headerSecondaryInk = rememberSmoothContrastColor(
                target = if (isDarkLyricsHeader) Color(0xFFC2C7D4) else Color(0xFF57534E),
                surface = headerRefSurface,
                minContrast = 4.5f
            )
            val headerAccentInk = rememberSmoothReadableAccent(
                accent = stageInk,
                surface = headerRefSurface,
                isGlass = true
            )
            val headerPillBg = if (isDarkLyricsHeader) {
                Color.White.copy(alpha = 0.14f)
            } else {
                Color.Black.copy(alpha = 0.08f)
            }

            val isGlassmorphismHeader = LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM
            val headerShape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
            val headerDragModifier = Modifier
                .fillMaxWidth()
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { dy -> onHeaderDragDelta(dy) },
                    onDragStopped = { velocity -> onHeaderDragStopped(velocity) }
                )

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .zIndex(2f)
                    .onGloballyPositioned { coords -> headerHeightPx = coords.size.height }
            ) {
                val headerInnerContent: @Composable () -> Unit = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                onClick = onClose,
                                shape = RoundedCornerShape(16.dp),
                                color = headerPillBg,
                                modifier = Modifier.vinylBouncyTouch(pressedScale = 0.90f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Close lyrics",
                                    tint = headerPrimaryInk,
                                    modifier = Modifier
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                        .size(20.dp)
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = track?.title ?: "Lyrics",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = headerPrimaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = track?.artist.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = headerSecondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        onSearchOnline()
                                        showCandidateDialog = true
                                    },
                                    modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                                ) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = "Search lyrics",
                                        tint = headerPrimaryInk,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = onIdentifyFingerprint,
                                    enabled = track != null,
                                    modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Fingerprint,
                                        contentDescription = "Identify audio",
                                        tint = headerPrimaryInk,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val attributionUrl = when {
                                parsedLyrics.attribution.contains("lrc.red", ignoreCase = true) -> "https://lrc.red"
                                parsedLyrics.attribution.contains("lastwave", ignoreCase = true) ||
                                    parsedLyrics.attribution.contains("clashgram", ignoreCase = true) -> "https://clashgram.org"
                                else -> null
                            }
                            Text(
                                text = buildString {
                                    append(parsedLyrics.source.ifBlank { "No lyrics loaded" })
                                    if (parsedLyrics.syncType == LyricsSyncType.WORD_SYNCED) append(" · Word Sync")
                                    else if (parsedLyrics.syncType == LyricsSyncType.LINE_SYNCED) append(" · Line Sync")
                                    else if (parsedLyrics.syncType == LyricsSyncType.PLAIN) append(" · Plain")
                                    if (parsedLyrics.attribution.isNotBlank()) append(" · ${parsedLyrics.attribution}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (attributionUrl != null) headerAccentInk else headerSecondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .then(
                                        if (attributionUrl != null) {
                                            Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                                                runCatching { uriHandler.openUri(attributionUrl) }
                                            }
                                        } else Modifier
                                    )
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "-0.25s",
                                    color = headerPrimaryInk,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onAdjustSyncOffset(parsedLyrics.syncOffsetMs - 250L) }
                                        .padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = "+0.25s",
                                    color = headerPrimaryInk,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onAdjustSyncOffset(parsedLyrics.syncOffsetMs + 250L) }
                                        .padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                                IconButton(onClick = onImportLrc, modifier = Modifier.size(28.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.UploadFile, contentDescription = "Import LRC", tint = headerPrimaryInk, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = onDownloadLyrics, enabled = track != null, modifier = Modifier.size(28.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.Download, contentDescription = "Download or save lyrics", tint = headerPrimaryInk, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                if (LocalGlassSurfaceStyle.current != GlassSurfaceStyle.MATERIAL) {
                    QuietGlassSurface(
                        shape = headerShape,
                        hazeState = if (lyricsIsFrosted) lyricsHazeState else null,
                        liquidBackdrop = if (lyricsIsGlassmorphism) lyricsLiquidBackdrop else null,
                        blurRadius = 22.dp,
                        tintColor = if (isDarkLyricsHeader) Color(0xFF14161D).copy(alpha = 0.52f) else Color(0xFFF6F4EE).copy(alpha = 0.72f),
                        fallbackColor = if (isDarkLyricsHeader) Color(0xFF14161D).copy(alpha = 0.86f) else Color(0xFFF5F3EC).copy(alpha = 0.92f),
                        borderColor = Color.Transparent,
                        borderWidth = 0.dp,
                        showBorder = false,
                        shadowElevation = 6.dp,
                        darkSurfaceOverride = isDarkLyricsHeader,
                        contentColor = headerPrimaryInk,
                        modifier = headerDragModifier
                    ) {
                        headerInnerContent()
                    }
                } else {
                    Surface(
                        shape = headerShape,
                        color = headerRefSurface,
                        contentColor = headerPrimaryInk,
                        shadowElevation = 6.dp,
                        modifier = headerDragModifier
                    ) {
                        headerInnerContent()
                    }
                }

                if (!fingerprintStatus.isNullOrBlank()) {
                    Text(
                        text = fingerprintStatus,
                        color = stageInk.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(stageScrim.copy(alpha = 0.94f))
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                    )
                }
                if (betterSyncedCandidate != null) {
                    val accent = if (isCleanWhite) cleanWhiteInk else Color.White
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isCleanWhite) Color(0xFFEEEEEE) else Color(0xFF141414),
                            contentColor = stageInk
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Synced lyrics via ${betterSyncedCandidate.provider}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = stageInk.copy(alpha = 0.88f)
                                )
                                Text(
                                    text = "Switch",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onSelectCandidate(betterSyncedCandidate) }
                                )
                                Text(
                                    text = "Keep",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = stageInk.copy(alpha = 0.56f),
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onDismissBetterSynced() }
                                )
                            }
                        }
                    }
                }
            }

            // 4. Minimal Floating Bottom Dock (Translation/Romanize pills + Progress bar ONLY; zero transport controls)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .zIndex(2f)
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.24f to stageScrim.copy(alpha = 0.88f),
                                0.55f to stageScrim.copy(alpha = 0.97f),
                                1.0f to stageScrim
                            )
                        )
                    )
                    .onGloballyPositioned { coords -> bottomDockHeightPx = coords.size.height }
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val safeDuration = playbackState.durationMs.coerceAtLeast(1L)
                val liveFraction = (playbackState.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                val displayFraction = if (sliderDragFraction >= 0f) sliderDragFraction else liveFraction
                val displayPosMs = (displayFraction * safeDuration).toLong()

                if (translationManager != null && timeline.lines.isNotEmpty()) {
                    val trAccent = if (isCleanWhite) cleanWhiteInk else Color.White
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Independent Romanization toggle
                            Surface(
                                onClick = { romanizationEnabled = !romanizationEnabled },
                                shape = RoundedCornerShape(999.dp),
                                color = if (romanizationEnabled) trAccent.copy(alpha = 0.22f)
                                else stagePillBg,
                                contentColor = if (romanizationEnabled) trAccent else stageInk
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    if (isRomanizing) {
                                        VinylSpinLoader(
                                            size = 14.dp,
                                            accentColor = trAccent
                                        )
                                    } else {
                                        Text(
                                            text = "Aa",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (romanizationEnabled) trAccent else stageInk.copy(alpha = 0.90f)
                                        )
                                    }
                                    Text(
                                        text = if (isRomanizing) "Romanizing..." else "Romanize",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (romanizationEnabled) trAccent else stageInk.copy(alpha = 0.92f)
                                    )
                                }
                            }

                            // Independent Translation toggle
                            Surface(
                                onClick = { translationEnabled = !translationEnabled },
                                shape = RoundedCornerShape(999.dp),
                                color = if (translationEnabled) trAccent.copy(alpha = 0.22f)
                                else stagePillBg,
                                contentColor = if (translationEnabled) trAccent else stageInk
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
                                ) {
                                    if (isTranslating) {
                                        VinylSpinLoader(
                                            size = 15.dp,
                                            accentColor = trAccent
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Translate,
                                            contentDescription = "Translate lyrics",
                                            tint = if (translationEnabled) trAccent else stageInk.copy(alpha = 0.90f),
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    Text(
                                        text = when {
                                            isTranslating -> "Translating..."
                                            translationEnabled -> "Translated · ${preferredTranslationLanguage.uppercase()}"
                                            else -> "Translate"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (translationEnabled) trAccent else stageInk.copy(alpha = 0.92f)
                                    )
                                }
                            }

                            // Quiet regenerate button when either layer is active
                            if ((translationEnabled || romanizationEnabled) && !isTranslating && !isRomanizing) {
                                Surface(
                                    onClick = {
                                        if (translationEnabled) runTranslation(true)
                                        if (romanizationEnabled) runRomanization(true)
                                    },
                                    shape = CircleShape,
                                    color = stagePillBg,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Regenerate lyrics layers",
                                            tint = stageInk.copy(alpha = 0.85f),
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }

                        val activeNote = listOfNotNull(
                            romanizationNote?.takeIf { romanizationEnabled || it.contains("AI key") },
                            translationNote?.takeIf { translationEnabled || it.startsWith("Offline") || it.contains("AI") }
                        ).joinToString(" · ")
                        if (activeNote.isNotBlank()) {
                            Text(
                                text = activeNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = stageInk.copy(alpha = 0.56f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }

                MinimalGlowProgressBar(
                    progress = displayFraction,
                    activeColor = stageInk,
                    trackColor = stageInk.copy(alpha = 0.20f),
                    glowColor = stageInk,
                    onValueChange = { next -> sliderDragFraction = next },
                    onValueChangeFinished = {
                        if (sliderDragFraction >= 0f) {
                            onSeekTo((sliderDragFraction * safeDuration).toLong())
                            sliderDragFraction = -1f
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatDurationMs(displayPosMs), color = stageInk.copy(alpha = 0.65f), style = MaterialTheme.typography.labelMedium)
                    Text("-${formatDurationMs((safeDuration - displayPosMs).coerceAtLeast(0L))}", color = stageInk.copy(alpha = 0.65f), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    if (showCandidateDialog) {
        FrostedGlassDialog(onDismissRequest = { showCandidateDialog = false }) {
            Text("Select Matching Lyrics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Box(modifier = Modifier.fillMaxWidth()) {
                if (isSearchingCandidates) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        VinylSpinLoader(size = 40.dp)
                        Text(
                            text = "Searching lyrics providers...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (candidates.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BrokenVinylEmptyIcon(size = 48.dp)
                        Text(
                            text = "No matching lyrics found.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        candidates.take(6).forEach { cand ->
                            Surface(
                                onClick = {
                                    onSelectCandidate(cand)
                                    showCandidateDialog = false
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(cand.trackName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${cand.artistName} · ${cand.provider} · ${if (cand.syncedLyrics.isNotBlank()) "Synced" else "Plain"} · ${cand.durationSec}s",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = { showCandidateDialog = false },
                    modifier = Modifier.vinylBouncyTouch()
                ) { Text("Close") }
            }
        }
    }
    }
}

/**
 * C. Word Highlight Renderer:
 * - Precomputes TextLayoutResult once per line (zero repeated text measurement during playback).
 * - Identical font size & line height across all states (zero vertical layout shifts).
 * - Draws continuous left-to-right (and RTL-aware) progressive illumination in draw phase via
 *   `drawWithContent` + `clipRect`, reading `playbackClock.positionMs` without recomposing the list.
 */
@Composable
internal fun CoordinatedLyricLineRow(
    timedLine: TimedLyricLine,
    timeline: LyricsTimeline,
    playbackClock: LyricsPlaybackClock,
    isActive: Boolean,
    isWordSynced: Boolean,
    lineAlphaProvider: () -> Float,
    depthBlurDp: Float = 0f,
    onSeekTo: () -> Unit,
    romanizedText: String? = null,
    translatedText: String? = null,
    accentColor: Color = LocalVinylDynamicAccent.current,
    reducedMotion: Boolean = false,
    textColor: Color = Color.White,
    mutedWordColor: Color = Color.White.copy(alpha = 0.34f),
    fontSizeSp: Float = 32f,
    lineHeightSp: Float = 40f,
    activeLineIndex: Int = -1,
    animationStyle: LyricsAnimationStyle = LyricsAnimationStyle.APPLE_SING,
    colorMode: LyricsColorMode = LyricsColorMode.MONOCHROME,
    colorPalette: LyricsColorPalette = LyricsColorPalette.ALBUM_TONAL,
    lyricsAlignment: LyricsAlignment = LyricsAlignment.LEFT,
    blurInactive: Boolean = true
) {
    val expression = remember(timedLine.text, timedLine.agentId, timedLine.agentRole, timedLine.isBackgroundVocal) {
        LyricsExpressionAnalyzer.classifyLine(
            LyricLine(
                timeMs = timedLine.startMs,
                endTimeMs = timedLine.endMs,
                text = timedLine.text,
                agentId = timedLine.agentId,
                agentRole = timedLine.agentRole,
                isBackgroundVocal = timedLine.isBackgroundVocal
            )
        )
    }
    val isBackingVocal = expression.role == LyricVocalRole.BACKING_VOCAL
    val isRightAligned = expression.isRightAligned
    val isChorusCentered = expression.isCentered
    val effectiveFontSizeSp = if (isBackingVocal) fontSizeSp * 0.68f else fontSizeSp
    val effectiveLineHeightSp = if (isBackingVocal) lineHeightSp * 0.72f else lineHeightSp
    val effectiveWeight = if (isBackingVocal) FontWeight.Bold else FontWeight.ExtraBold
    val effectiveTextAlign = when (lyricsAlignment) {
        LyricsAlignment.CENTER -> TextAlign.Center
        LyricsAlignment.RIGHT -> TextAlign.End
        LyricsAlignment.LEFT -> when {
            isChorusCentered -> TextAlign.Center
            isRightAligned -> TextAlign.End
            else -> TextAlign.Start
        }
    }
    val duetStartPad = if (lyricsAlignment == LyricsAlignment.LEFT && isRightAligned) 22.dp else if (lyricsAlignment == LyricsAlignment.LEFT && isChorusCentered) 8.dp else 0.dp
    val duetEndPad = if (lyricsAlignment == LyricsAlignment.LEFT && isChorusCentered) 8.dp else 0.dp
    val isLightCanvas = textColor.luminance() < 0.35f
    val safeRichAccent = if (isLightCanvas) {
        if (accentColor.luminance() > 0.42f) lerp(accentColor, Color(0xFF141416), 0.38f) else accentColor
    } else {
        if (accentColor.luminance() < 0.22f) lerp(accentColor, Color.White, 0.24f) else accentColor
    }
    val paletteBaseTrio = remember(colorPalette, safeRichAccent, isLightCanvas) {
        if (isLightCanvas) {
            when (colorPalette) {
                LyricsColorPalette.ALBUM_TONAL -> Triple(
                    lerp(safeRichAccent, Color(0xFF141416), 0.28f),
                    safeRichAccent,
                    lerp(safeRichAccent, Color(0xFF141416), 0.14f)
                )
                LyricsColorPalette.SOLAR_GOLD -> Triple(Color(0xFFB45309), Color(0xFFD97706), Color(0xFF92400E))
                LyricsColorPalette.OCEAN_MIST -> Triple(Color(0xFF0369A1), Color(0xFF0284C7), Color(0xFF0E7490))
                LyricsColorPalette.ROSE_VELVET -> Triple(Color(0xFFBE123C), Color(0xFFE11D48), Color(0xFF9F1239))
                LyricsColorPalette.EMERALD_GLOW -> Triple(Color(0xFF047857), Color(0xFF059669), Color(0xFF065F46))
                LyricsColorPalette.VIOLET_DUSK -> Triple(Color(0xFF6D28D9), Color(0xFF7C3AED), Color(0xFF5B21B6))
                LyricsColorPalette.SPECTRUM -> Triple(Color(0xFFDB2777), Color(0xFF2563EB), Color(0xFF059669))
            }
        } else {
            when (colorPalette) {
                LyricsColorPalette.ALBUM_TONAL -> Triple(
                    lerp(safeRichAccent, Color.White, 0.56f),
                    lerp(safeRichAccent, Color.White, 0.18f),
                    safeRichAccent
                )
                LyricsColorPalette.SOLAR_GOLD -> Triple(Color(0xFFFFF4C2), Color(0xFFFFD54F), Color(0xFFFFA726))
                LyricsColorPalette.OCEAN_MIST -> Triple(Color(0xFFCFFAFE), Color(0xFF67E8F9), Color(0xFF38BDF8))
                LyricsColorPalette.ROSE_VELVET -> Triple(Color(0xFFFFE4E6), Color(0xFFFDA4AF), Color(0xFFFB7185))
                LyricsColorPalette.EMERALD_GLOW -> Triple(Color(0xFFD1FAE5), Color(0xFF6EE7B7), Color(0xFF34D399))
                LyricsColorPalette.VIOLET_DUSK -> Triple(Color(0xFFEDE9FE), Color(0xFFC4B5FD), Color(0xFFA78BFA))
                LyricsColorPalette.SPECTRUM -> Triple(Color(0xFFF472B6), Color(0xFF60A5FA), Color(0xFF34D399))
            }
        }
    }
    val effectiveLitColor = when (colorMode) {
        LyricsColorMode.MONOCHROME -> textColor
        LyricsColorMode.ALBUM_ACCENT -> if (colorPalette == LyricsColorPalette.ALBUM_TONAL) safeRichAccent else paletteBaseTrio.second
        LyricsColorMode.LIVE_SWEEP -> paletteBaseTrio.second
    }
    val activeHighlightColor = when {
        animationStyle == LyricsAnimationStyle.AURORA_SWEEP || colorMode == LyricsColorMode.LIVE_SWEEP -> paletteBaseTrio.second
        else -> effectiveLitColor
    }
    val restingLineColor by animateColorAsState(
        targetValue = if (isActive) activeHighlightColor else textColor,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else if (isActive) 110 else 280,
            easing = FastOutSlowInEasing
        ),
        label = "lyricLineRestingColor"
    )
    val displayText = expression.displayText.ifBlank { timedLine.text.ifBlank { "···" } }
    val fontFamily = LocalVinylFontRoles.current.lyrics
    var layoutResult by remember(displayText) { mutableStateOf<TextLayoutResult?>(null) }

    // Apple Music asymmetric staggered spring cascade:
    // Lines above active clear immediately (0ms delay), while trailing lines cascade by rank (54ms/rank + 18ms)
    // on a liquid spring so lines physically breathe apart like water while scrolling.
    var prevActiveLineIdx by remember { mutableIntStateOf(activeLineIndex) }
    val cascadeOffsetDp = remember { Animatable(0f) }
    LaunchedEffect(activeLineIndex, reducedMotion) {
        val delta = activeLineIndex - prevActiveLineIdx
        prevActiveLineIdx = activeLineIndex
        if (!reducedMotion && activeLineIndex >= 0 && abs(delta) in 1..4) {
            val rank = (timedLine.index - activeLineIndex).coerceIn(-2, 6)
            if (rank > 0) {
                val direction = if (delta > 0) 1f else -1f
                val impulseDp = (9.5f + rank * 2.8f).coerceAtMost(22f) * direction
                cascadeOffsetDp.snapTo(impulseDp)
                delay((rank * 54L + 18L).coerceAtMost(260L))
                cascadeOffsetDp.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.76f, stiffness = 195f)
                )
            } else {
                cascadeOffsetDp.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 300f)
                )
            }
        } else if (cascadeOffsetDp.value != 0f) {
            cascadeOffsetDp.snapTo(0f)
        }
    }

    val effectiveDepthBlur = if (blurInactive) depthBlurDp else 0f
    val animBlurDpState = animateFloatAsState(
        targetValue = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !reducedMotion) effectiveDepthBlur else 0f,
        animationSpec = if (reducedMotion) Motion.reduced() else Motion.smooth(),
        label = "lyricDepthBlur"
    )
    val activeScaleTarget = when (animationStyle) {
        LyricsAnimationStyle.CINEMATIC_FOCUS -> 1.045f
        LyricsAnimationStyle.KINETIC_POP -> 1.02f
        else -> 1f
    }
    val inactiveScaleTarget = when (animationStyle) {
        LyricsAnimationStyle.CINEMATIC_FOCUS -> 0.94f
        else -> 0.955f
    }
    val animLineScaleState = animateFloatAsState(
        targetValue = if (reducedMotion) 1f else if (isActive) activeScaleTarget else inactiveScaleTarget,
        animationSpec = if (reducedMotion) Motion.reduced() else if (animationStyle == LyricsAnimationStyle.KINETIC_POP) {
            spring(dampingRatio = 0.62f, stiffness = 360f)
        } else {
            spring(dampingRatio = 0.84f, stiffness = 320f)
        },
        label = "lyricLineScale"
    )
    val kineticPopLiftDp = remember { Animatable(0f) }
    LaunchedEffect(isActive, animationStyle, reducedMotion) {
        if (isActive && animationStyle == LyricsAnimationStyle.KINETIC_POP && !reducedMotion) {
            kineticPopLiftDp.snapTo(12f)
            kineticPopLiftDp.animateTo(0f, spring(dampingRatio = 0.60f, stiffness = 340f))
        } else if (kineticPopLiftDp.value != 0f) {
            kineticPopLiftDp.snapTo(0f)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                clip = false
                alpha = lineAlphaProvider() * (if (isBackingVocal) 0.86f else 1f)
                val s = animLineScaleState.value
                scaleX = s
                scaleY = s
                translationY = (cascadeOffsetDp.value + kineticPopLiftDp.value).dp.toPx()
                transformOrigin = TransformOrigin(
                    when (effectiveTextAlign) {
                        TextAlign.Center -> 0.5f
                        TextAlign.End -> 1f
                        else -> 0f
                    },
                    0.5f
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val quantizedDp = (animBlurDpState.value * 2f).toInt() * 0.5f
                    renderEffect = if (quantizedDp > 0.25f) {
                        val px = quantizedDp.dp.toPx().coerceAtLeast(0.5f)
                        obtainCachedLyricBlurEffect(px)
                    } else {
                        null
                    }
                }
            }
            .padding(
                start = duetStartPad,
                end = duetEndPad,
                top = if (isBackingVocal) 0.dp else 4.dp,
                bottom = 4.dp
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = timedLine.startMs >= 0L,
                onClick = onSeekTo
            )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (isActive && !reducedMotion && (animationStyle == LyricsAnimationStyle.AURORA_SWEEP || (colorMode == LyricsColorMode.LIVE_SWEEP && animationStyle != LyricsAnimationStyle.TYPEWRITER && animationStyle != LyricsAnimationStyle.WATERFALL))) {
                // 120Hz Chronological Multi-Line Aurora / Live Color Sweep:
                // Sweeps strictly visual line 0 -> line 1 -> line 2 using onTextLayout metrics so wrapped lines never color simultaneously.
                Text(
                    text = displayText,
                    fontFamily = fontFamily,
                    color = Color.White,
                    fontSize = effectiveFontSizeSp.sp,
                    fontWeight = effectiveWeight,
                    letterSpacing = (-0.5).sp,
                    lineHeight = effectiveLineHeightSp.sp,
                    textAlign = effectiveTextAlign,
                    onTextLayout = { layoutResult = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val nowMs = playbackClock.positionMs + timeline.syncOffsetMs
                            val (c1, c2, c3) = if (colorPalette == LyricsColorPalette.SPECTRUM) {
                                val phase = ((nowMs % 4200L).toFloat() / 4200f) * 360f
                                Triple(
                                    Color.hsv(phase % 360f, 0.54f, 1f),
                                    Color.hsv((phase + 75f) % 360f, 0.58f, 1f),
                                    Color.hsv((phase + 150f) % 360f, 0.54f, 1f)
                                )
                            } else {
                                val pulse = (kotlin.math.sin((nowMs % 3600L).toFloat() / 3600f * (2f * kotlin.math.PI.toFloat())) * 0.5f + 0.5f)
                                Triple(
                                    lerp(paletteBaseTrio.first, paletteBaseTrio.second, pulse * 0.28f),
                                    lerp(paletteBaseTrio.second, paletteBaseTrio.first, pulse * 0.22f),
                                    lerp(paletteBaseTrio.third, paletteBaseTrio.second, pulse * 0.30f)
                                )
                            }

                            val layout = layoutResult
                            val maxLen = displayText.length.coerceAtLeast(1)
                            val w = size.width.coerceAtLeast(1f)

                            if (layout == null || animationStyle == LyricsAnimationStyle.CINEMATIC_FOCUS) {
                                drawRect(
                                    brush = Brush.horizontalGradient(listOf(c1, c2, c3), startX = 0f, endX = w),
                                    blendMode = BlendMode.SrcIn
                                )
                                return@drawWithContent
                            }

                            val frame = if (isWordSynced && timedLine.words.isNotEmpty()) {
                                LyricsTimelineEngine.evaluate(timeline, playbackClock.positionMs)
                            } else null

                            val charProgress: Float = if (frame != null && frame.activeLineIndex == timedLine.index) {
                                frame.activeCharProgress.coerceIn(0f, maxLen.toFloat())
                            } else {
                                val dur = (timedLine.endMs - timedLine.startMs).coerceAtLeast(320L).toFloat()
                                val prog = ((nowMs - timedLine.startMs).toFloat() / dur).coerceIn(0f, 1f)
                                prog * maxLen.toFloat()
                            }

                            val floorChar = charProgress.toInt().coerceIn(0, maxLen)
                            val frac = (charProgress - floorChar).coerceIn(0f, 1f)
                            val activeVisualLine = if (charProgress <= 0f) {
                                0
                            } else {
                                layout.getLineForOffset(floorChar.coerceIn(0, (maxLen - 1).coerceAtLeast(0)))
                            }
                            val featherPx = 22.dp.toPx()

                            for (vLine in 0 until layout.lineCount) {
                                val top = layout.getLineTop(vLine)
                                val bottom = layout.getLineBottom(vLine)
                                val lineTopLeft = Offset(0f, top)
                                val lineSize = androidx.compose.ui.geometry.Size(w, (bottom - top).coerceAtLeast(1f))

                                val lineLeft = layout.getLineLeft(vLine).coerceIn(0f, w)
                                val lineRight = layout.getLineRight(vLine).coerceIn(lineLeft + 1f, w.coerceAtLeast(lineLeft + 1f))
                                val lineWidth = (lineRight - lineLeft).coerceAtLeast(1f)

                                when {
                                    vLine < activeVisualLine -> {
                                        drawRect(
                                            brush = Brush.horizontalGradient(listOf(c1, c2, c3), startX = lineLeft, endX = lineRight),
                                            topLeft = lineTopLeft,
                                            size = lineSize,
                                            blendMode = BlendMode.SrcIn
                                        )
                                    }
                                    vLine > activeVisualLine -> {
                                        drawRect(
                                            color = mutedWordColor,
                                            topLeft = lineTopLeft,
                                            size = lineSize,
                                            blendMode = BlendMode.SrcIn
                                        )
                                    }
                                    else -> {
                                        val lineStart = layout.getLineStart(vLine)
                                        val lineEnd = layout.getLineEnd(vLine, visibleEnd = true).coerceAtLeast(lineStart)
                                        val isRtl = layout.getBidiRunDirection(lineStart.coerceIn(0, (maxLen - 1).coerceAtLeast(0))) == ResolvedTextDirection.Rtl

                                        val sweepX: Float = when {
                                            charProgress <= lineStart -> if (isRtl) lineRight else lineLeft
                                            charProgress >= lineEnd -> if (isRtl) lineLeft else lineRight
                                            else -> {
                                                val idx = floorChar.coerceIn(lineStart, (lineEnd - 1).coerceAtLeast(lineStart))
                                                val startX = layout.getHorizontalPosition(idx, usePrimaryDirection = true)
                                                val endX = layout.getHorizontalPosition((idx + 1).coerceAtMost(maxLen), usePrimaryDirection = true)
                                                startX + (endX - startX) * frac
                                            }
                                        }

                                        val lineBrush = if (!isRtl) {
                                            val leadStop = ((sweepX - lineLeft) / lineWidth).coerceIn(0.001f, 1f)
                                            val midStop = (leadStop * 0.55f).coerceIn(0f, leadStop)
                                            val featherStop = ((sweepX + featherPx - lineLeft) / lineWidth).coerceIn(leadStop, 1f)
                                            Brush.horizontalGradient(
                                                colorStops = arrayOf(
                                                    0f to c1,
                                                    midStop to c2,
                                                    leadStop to c3,
                                                    featherStop to mutedWordColor,
                                                    1f to mutedWordColor
                                                ),
                                                startX = lineLeft,
                                                endX = lineRight
                                            )
                                        } else {
                                            val leadStop = ((sweepX - lineLeft) / lineWidth).coerceIn(0f, 0.999f)
                                            val featherStop = ((sweepX - featherPx - lineLeft) / lineWidth).coerceIn(0f, leadStop)
                                            val midStop = (leadStop + (1f - leadStop) * 0.45f).coerceIn(leadStop, 1f)
                                            Brush.horizontalGradient(
                                                colorStops = arrayOf(
                                                    0f to mutedWordColor,
                                                    featherStop to mutedWordColor,
                                                    leadStop to c3,
                                                    midStop to c2,
                                                    1f to c1
                                                ),
                                                startX = lineLeft,
                                                endX = lineRight
                                            )
                                        }
                                        drawRect(
                                            brush = lineBrush,
                                            topLeft = lineTopLeft,
                                            size = lineSize,
                                            blendMode = BlendMode.SrcIn
                                        )
                                    }
                                }
                            }
                        }
                )
            } else if (isActive && !reducedMotion && animationStyle == LyricsAnimationStyle.TYPEWRITER) {
                // Silky fluid-caret Typewriter ink reveal with Hold + Soft Fade rest breathing
                FluidTypewriterLyricsText(
                    text = displayText,
                    lineStartMs = timedLine.startMs,
                    lineEndMs = timedLine.endMs,
                    words = timedLine.words,
                    playbackClock = playbackClock,
                    syncOffsetMs = timeline.syncOffsetMs,
                    fontFamily = fontFamily,
                    fontSizeSp = effectiveFontSizeSp,
                    lineHeightSp = effectiveLineHeightSp,
                    litColor = effectiveLitColor,
                    caretColor = accentColor,
                    mutedColor = mutedWordColor,
                    fontWeight = effectiveWeight,
                    textAlign = effectiveTextAlign,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (isActive && !reducedMotion && animationStyle == LyricsAnimationStyle.WATERFALL) {
                WaterfallLineSyncedText(
                    text = displayText,
                    lineStartMs = timedLine.startMs,
                    lineEndMs = timedLine.endMs,
                    playbackClock = playbackClock,
                    syncOffsetMs = timeline.syncOffsetMs,
                    fontFamily = fontFamily,
                    fontSizeSp = effectiveFontSizeSp,
                    lineHeightSp = effectiveLineHeightSp,
                    textColor = effectiveLitColor,
                    accentColor = accentColor,
                    mutedWordColor = mutedWordColor,
                    fontWeight = effectiveWeight,
                    textAlign = effectiveTextAlign,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (isActive && !reducedMotion && animationStyle == LyricsAnimationStyle.CINEMATIC_FOCUS) {
                Text(
                    text = displayText,
                    fontFamily = fontFamily,
                    color = effectiveLitColor,
                    fontSize = effectiveFontSizeSp.sp,
                    fontWeight = effectiveWeight,
                    letterSpacing = (-0.5).sp,
                    lineHeight = effectiveLineHeightSp.sp,
                    textAlign = effectiveTextAlign,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (isWordSynced && isActive && timedLine.words.isNotEmpty() && !reducedMotion) {
                BreathingKaraokeLine(
                    words = timedLine.words,
                    lineEndMs = timedLine.endMs,
                    playbackClock = playbackClock,
                    syncOffsetMs = timeline.syncOffsetMs,
                    fontFamily = fontFamily,
                    fontSizeSp = effectiveFontSizeSp,
                    lineHeightSp = effectiveLineHeightSp,
                    textColor = effectiveLitColor,
                    accentColor = accentColor,
                    mutedWordColor = mutedWordColor,
                    reducedMotion = reducedMotion,
                    fontWeight = effectiveWeight,
                    textAlign = effectiveTextAlign,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (isWordSynced && isActive) {
                // Unified 120Hz GPU Dual-Tone Liquid Sweep:
                // White body + Dynamic Accent leading head move together as one seamless gradient wave
                // with a soft feathered dissolve into muted unsung text (zero hard clip cuts or snaps).
                Text(
                    text = displayText,
                    fontFamily = fontFamily,
                    color = Color.White,
                    fontSize = fontSizeSp.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = lineHeightSp.sp,
                    onTextLayout = { layoutResult = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val layout = layoutResult ?: return@drawWithContent
                            val frame = LyricsTimelineEngine.evaluate(timeline, playbackClock.positionMs)
                            val maxLen = displayText.length
                            if (maxLen <= 0 || frame.activeLineIndex != timedLine.index) {
                                drawRect(color = mutedWordColor, blendMode = BlendMode.SrcIn)
                                return@drawWithContent
                            }

                            val activeWord = timedLine.words.getOrNull(frame.activeWordIndex)
                            val charProgress = frame.activeCharProgress.coerceIn(0f, maxLen.toFloat())
                            val floorChar = charProgress.toInt().coerceIn(0, maxLen)
                            val frac = (charProgress - floorChar).coerceIn(0f, 1f)

                            // Sustained-note vocal bloom: gently widens the dual-tone accent head on held words
                            val wordDurMs = if (activeWord != null) (activeWord.endMs - activeWord.startMs).coerceAtLeast(0L) else 0L
                            val sustainBoost = ((wordDurMs - 550L).coerceAtLeast(0L).toFloat() / 900f).coerceIn(0f, 1f)
                            val trailPx = (34.dp.toPx() + sustainBoost * 18.dp.toPx())
                            val featherPx = 20.dp.toPx()

                            val activeVisualLine = if (charProgress <= 0f) {
                                0
                            } else {
                                layout.getLineForOffset(floorChar.coerceIn(0, (maxLen - 1).coerceAtLeast(0)))
                            }

                            for (vLine in 0 until layout.lineCount) {
                                val top = layout.getLineTop(vLine)
                                val bottom = layout.getLineBottom(vLine)
                                val lineRectTopLeft = Offset(0f, top)
                                val lineRectSize = androidx.compose.ui.geometry.Size(size.width, (bottom - top).coerceAtLeast(1f))

                                when {
                                    vLine < activeVisualLine -> {
                                        drawRect(
                                            color = textColor,
                                            topLeft = lineRectTopLeft,
                                            size = lineRectSize,
                                            blendMode = BlendMode.SrcIn
                                        )
                                    }
                                    vLine > activeVisualLine -> {
                                        drawRect(
                                            color = mutedWordColor,
                                            topLeft = lineRectTopLeft,
                                            size = lineRectSize,
                                            blendMode = BlendMode.SrcIn
                                        )
                                    }
                                    else -> {
                                        val lineStart = layout.getLineStart(vLine)
                                        val lineEnd = layout.getLineEnd(vLine, visibleEnd = true)
                                        val isRtl = layout.getParagraphDirection(lineStart.coerceIn(0, (maxLen - 1).coerceAtLeast(0))) == ResolvedTextDirection.Rtl
                                        val c0 = floorChar.coerceIn(lineStart, lineEnd)
                                        val c1 = (c0 + 1).coerceIn(lineStart, lineEnd)
                                        val x0 = layout.getHorizontalPosition(c0, usePrimaryDirection = true)
                                        val x1 = layout.getHorizontalPosition(c1, usePrimaryDirection = true)
                                        val edgeX = (x0 + (x1 - x0) * frac).coerceIn(0f, size.width)
                                        val w = size.width.coerceAtLeast(1f)

                                        val brush = if (!isRtl) {
                                            val sWhiteEnd = ((edgeX - trailPx) / w).coerceIn(0f, 1f)
                                            val sAccentMid = ((edgeX - trailPx * 0.22f) / w).coerceIn(sWhiteEnd, 1f)
                                            val sHeadEdge = (edgeX / w).coerceIn(sAccentMid, 1f)
                                            val sMutedStart = ((edgeX + featherPx) / w).coerceIn(sHeadEdge, 1f)
                                            Brush.horizontalGradient(
                                                colorStops = arrayOf(
                                                    0f to textColor,
                                                    sWhiteEnd to textColor,
                                                    sAccentMid to accentColor,
                                                    sHeadEdge to accentColor,
                                                    sMutedStart to mutedWordColor,
                                                    1f to mutedWordColor
                                                ),
                                                startX = 0f,
                                                endX = w
                                            )
                                        } else {
                                            val sMutedEnd = ((edgeX - featherPx) / w).coerceIn(0f, 1f)
                                            val sHeadEdge = (edgeX / w).coerceIn(sMutedEnd, 1f)
                                            val sAccentMid = ((edgeX + trailPx * 0.22f) / w).coerceIn(sHeadEdge, 1f)
                                            val sWhiteStart = ((edgeX + trailPx) / w).coerceIn(sAccentMid, 1f)
                                            Brush.horizontalGradient(
                                                colorStops = arrayOf(
                                                    0f to mutedWordColor,
                                                    sMutedEnd to mutedWordColor,
                                                    sHeadEdge to accentColor,
                                                    sAccentMid to accentColor,
                                                    sWhiteStart to textColor,
                                                    1f to textColor
                                                ),
                                                startX = 0f,
                                                endX = w
                                            )
                                        }
                                        drawRect(
                                            brush = brush,
                                            topLeft = lineRectTopLeft,
                                            size = lineRectSize,
                                            blendMode = BlendMode.SrcIn
                                        )
                                    }
                                }
                            }
                        }
                )
            } else if (isActive && timeline.syncType == LyricsSyncType.LINE_SYNCED && !reducedMotion) {
                WaterfallLineSyncedText(
                    text = displayText,
                    lineStartMs = timedLine.startMs,
                    lineEndMs = timedLine.endMs,
                    playbackClock = playbackClock,
                    syncOffsetMs = timeline.syncOffsetMs,
                    fontFamily = fontFamily,
                    fontSizeSp = effectiveFontSizeSp,
                    lineHeightSp = effectiveLineHeightSp,
                    textColor = effectiveLitColor,
                    accentColor = accentColor,
                    mutedWordColor = mutedWordColor,
                    fontWeight = effectiveWeight,
                    textAlign = effectiveTextAlign,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = displayText,
                    fontFamily = fontFamily,
                    color = restingLineColor,
                    fontSize = effectiveFontSizeSp.sp,
                    fontWeight = effectiveWeight,
                    letterSpacing = (-0.5).sp,
                    lineHeight = effectiveLineHeightSp.sp,
                    textAlign = effectiveTextAlign,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        // Layer 2 (Display order): Romanization (smaller, quieter, collapses naturally when disabled/empty)
        if (!romanizedText.isNullOrBlank()) {
            Text(
                text = romanizedText,
                fontFamily = fontFamily,
                fontStyle = FontStyle.Italic,
                color = textColor.copy(alpha = if (isActive) 0.68f else 0.42f),
                fontSize = (fontSizeSp * 0.54f).sp,
                fontWeight = FontWeight.Normal,
                lineHeight = (lineHeightSp * 0.58f).sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp)
            )
        }
        // Layer 3 (Display order): Translation (smaller, quieter, collapses naturally when disabled/empty)
        if (!translatedText.isNullOrBlank()) {
            Text(
                text = translatedText,
                fontFamily = fontFamily,
                color = textColor.copy(alpha = if (isActive) 0.74f else 0.46f),
                fontSize = (fontSizeSp * 0.58f).sp,
                fontWeight = FontWeight.Medium,
                lineHeight = (lineHeightSp * 0.62f).sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
            )
        }
    }
}


/**
 * Groups consecutive syllable spans (that don't end with whitespace) into non-breaking word clusters
 * so FlowRow only wraps at real word boundaries while every syllable/word still lifts independently.
 */
private fun groupWordClusters(words: List<TimedWordSpan>): List<List<TimedWordSpan>> {
    if (words.isEmpty()) return emptyList()
    val clusters = ArrayList<MutableList<TimedWordSpan>>()
    var current = ArrayList<TimedWordSpan>()
    for (span in words) {
        current.add(span)
        if (span.text.endsWith(" ") || span.text.endsWith("\t") || span.text.endsWith("\n")) {
            clusters.add(current)
            current = ArrayList()
        }
    }
    if (current.isNotEmpty()) clusters.add(current)
    return clusters
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BreathingKaraokeLine(
    words: List<TimedWordSpan>,
    lineEndMs: Long,
    playbackClock: LyricsPlaybackClock,
    syncOffsetMs: Long = 0L,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    fontSizeSp: Float,
    lineHeightSp: Float,
    textColor: Color,
    accentColor: Color,
    mutedWordColor: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Bold,
    maxLiftDp: Float = 3.2f,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    textAlign: TextAlign = TextAlign.Start
) {
    val lineText = remember(words) { words.joinToString("") { it.text } }
    val effectiveLineEndMs = remember(words, lineEndMs) {
        val lastWordEnd = words.lastOrNull()?.endMs ?: 0L
        maxOf(lineEndMs, lastWordEnd)
    }
    var textLayout by remember(lineText, fontSizeSp, lineHeightSp, fontWeight, maxLines, softWrap, textAlign) {
        mutableStateOf<TextLayoutResult?>(null)
    }
    val waveData = remember(lineText, words, effectiveLineEndMs, textLayout) {
        textLayout?.let { layout ->
            LyricsLetterWaveEngine.buildFromTextLayout(
                text = lineText,
                words = words,
                lineEndMs = effectiveLineEndMs,
                layoutResult = layout
            )
        }
    }

    val fontFamilyResolver = LocalFontFamilyResolver.current
    val resolvedTypeface by remember(fontFamily, fontWeight) {
        fontFamilyResolver.resolve(fontFamily = fontFamily, fontWeight = fontWeight)
    }
    val nativeTypeface = (resolvedTypeface as? Typeface) ?: Typeface.DEFAULT_BOLD

    val density = LocalDensity.current
    val textSizePx = with(density) { fontSizeSp.sp.toPx() }
    // Tight centered feather strictly scoped to the active word (zero bleed into next unsung word)
    val featherPx = (textSizePx * 0.24f).coerceIn(with(density) { 6.dp.toPx() }, with(density) { 11.dp.toPx() })
    val isDarkSurface = textColor.luminance() > 0.5f

    // Pure luminous white vibrancy (zero artificial color stripe)
    val luminousWhite = textColor
    val glowColor = if (isDarkSurface) Color.White else textColor
    val normalGlowBlurPx = with(density) { (if (isDarkSurface) 10.dp else 6.dp).toPx() }
    val melismaGlowBlurPx = with(density) { (if (isDarkSurface) 15.dp else 9.dp).toPx() }
    val maxGlowScale = if (isDarkSurface) 0.54f else 0.18f

    // Reusable native Paint, per-word isolated shaders, and zero-allocation motion buffers
    val fgPaint = remember(nativeTypeface, textSizePx) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = nativeTypeface
            textSize = textSizePx
            letterSpacing = (-0.5f / fontSizeSp.coerceAtLeast(1f))
        }
    }
    val glowPaint = remember(nativeTypeface, textSizePx) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = nativeTypeface
            textSize = textSizePx
            letterSpacing = (-0.5f / fontSizeSp.coerceAtLeast(1f))
        }
    }
    val unitBufferSize = (waveData?.timeline?.units?.size ?: 1).coerceAtLeast(1)
    // Per-unit isolated LinearGradient & Matrix instances so HWUI RecordingCanvas never clobbers earlier words
    val unitSweepShaders = remember(luminousWhite, mutedWordColor, featherPx, unitBufferSize) {
        Array(unitBufferSize) {
            LinearGradient(
                -featherPx, 0f, featherPx, 0f,
                intArrayOf(luminousWhite.toArgb(), mutedWordColor.toArgb()),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }
    val unitShaderMatrices = remember(unitBufferSize) { Array(unitBufferSize) { Matrix() } }
    val wordMotionBuf = remember { FloatArray(4) }

    Text(
        text = lineText,
        fontFamily = fontFamily,
        color = if (textLayout == null || waveData == null) mutedWordColor else Color.Transparent,
        fontSize = fontSizeSp.sp,
        fontWeight = fontWeight,
        letterSpacing = (-0.5).sp,
        lineHeight = lineHeightSp.sp,
        maxLines = maxLines,
        softWrap = softWrap,
        textAlign = textAlign,
        onTextLayout = { textLayout = it },
        modifier = modifier.drawWithContent {
            val layout = textLayout
            val data = waveData
            if (layout == null || data == null) {
                drawContent()
                return@drawWithContent
            }
            val timeline = data.timeline
            val posMsExact = playbackClock.positionMsExact + syncOffsetMs.toDouble()

            if (reducedMotion || timeline.visibleGlyphCount == 0) {
                drawText(textLayoutResult = layout, color = luminousWhite)
                return@drawWithContent
            }

            if (data.isConnectedScript) {
                // Connected-script protection: preserve shaped text at original coordinates
                // with row-isolated progressive sweep and zero torn glyph transforms.
                val firstStart = timeline.units.firstOrNull()?.startMs ?: 0L
                val lastEnd = timeline.units.lastOrNull()?.endMs ?: effectiveLineEndMs
                val totalDur = (lastEnd - firstStart).coerceAtLeast(1L).toDouble()
                val lineP = ((posMsExact - firstStart.toDouble()) / totalDur).toFloat().coerceIn(0f, 1f)
                val rowCount = data.lineBounds.size.coerceAtLeast(1)

                drawText(textLayoutResult = layout, color = mutedWordColor)
                for (rIdx in data.lineBounds.indices) {
                    val lb = data.lineBounds[rIdx]
                    val rStart = rIdx.toFloat() / rowCount
                    val rEnd = (rIdx + 1).toFloat() / rowCount
                    val rowP = LyricsLetterWaveEngine.smoothstep(((lineP - rStart) / (rEnd - rStart)).coerceIn(0f, 1f))
                    val lineW = (lb.right - lb.left).coerceAtLeast(1f)
                    val edgeX = lb.left + lineW * rowP
                    if (edgeX > lb.left + 0.5f) {
                        clipRect(lb.left, lb.top, edgeX, lb.bottom) {
                            drawText(textLayoutResult = layout, color = luminousWhite)
                        }
                    }
                }
                return@drawWithContent
            }

            // Identify the last unit with visible glyphs so line-ending emphasis uses stricter gating
            var lastVisibleUnitIndex = -1
            for (i in timeline.units.lastIndex downTo 0) {
                if (timeline.units[i].glyphs.any { !it.isWhitespace && it.clusterText.isNotEmpty() && it.rightPx > it.leftPx }) {
                    lastVisibleUnitIndex = i
                    break
                }
            }

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas

                // PASS 1: Selective backlight glow — cohesive on normal words, proportional on genuinely held notes
                glowPaint.shader = null
                for (uIdx in timeline.units.indices) {
                    val u = timeline.units[uIdx]
                    if (posMsExact < u.startMs.toDouble()) continue

                    var visibleTotal = 0
                    var minL = Float.POSITIVE_INFINITY
                    var maxR = Float.NEGATIVE_INFINITY
                    for (g in u.glyphs) {
                        if (g.isWhitespace || g.clusterText.isEmpty() || g.rightPx <= g.leftPx) continue
                        visibleTotal++
                        if (g.leftPx < minL) minL = g.leftPx
                        if (g.rightPx > maxR) maxR = g.rightPx
                    }
                    if (visibleTotal <= 0 || !minL.isFinite()) continue

                    val melismaStrength = LyricsLetterWaveEngine.evaluateMelismaIntensity(
                        startMs = u.startMs,
                        endMs = u.endMs,
                        visibleCharCount = visibleTotal,
                        isLineEnding = (uIdx == lastVisibleUnitIndex)
                    )

                    if (melismaStrength <= 0.01f) {
                        LyricsLetterWaveEngine.evaluateNormalWordMotion(
                            positionMsExact = posMsExact,
                            wordStartMs = u.startMs,
                            wordEndMs = u.endMs,
                            fontSizePx = textSizePx,
                            outResult = wordMotionBuf
                        )
                        val lift = wordMotionBuf[0]
                        val scale = wordMotionBuf[1]
                        val glowStrength = wordMotionBuf[2]
                        if (glowStrength <= 0.03f) continue

                        val wordCenterX = (minL + maxR) * 0.5f
                        val alpha = (glowStrength * maxGlowScale).coerceIn(0f, 0.42f)
                        glowPaint.color = glowColor.copy(alpha = 0.01f).toArgb()
                        glowPaint.setShadowLayer(normalGlowBlurPx, 0f, 0f, glowColor.copy(alpha = alpha).toArgb())

                        for (g in u.glyphs) {
                            if (g.isWhitespace || g.clusterText.isEmpty() || g.rightPx <= g.leftPx) continue
                            nc.save()
                            nc.translate(0f, -lift)
                            if (scale > 1.0005f) {
                                nc.scale(scale, scale, wordCenterX, g.baselinePx)
                            }
                            nc.drawText(g.clusterText, g.leftPx, g.baselinePx, glowPaint)
                            nc.restore()
                        }
                    } else {
                        var visIdx = 0
                        for (g in u.glyphs) {
                            if (g.isWhitespace || g.clusterText.isEmpty() || g.rightPx <= g.leftPx) continue
                            val curVisIdx = visIdx++
                            LyricsLetterWaveEngine.evaluateMelismaGlyphMotion(
                                positionMsExact = posMsExact,
                                wordStartMs = u.startMs,
                                wordEndMs = u.endMs,
                                glyphStartFrac = g.progressStart,
                                glyphIndexInWord = curVisIdx,
                                wordGlyphCount = visibleTotal,
                                fontSizePx = textSizePx,
                                outResult = wordMotionBuf,
                                intensity = melismaStrength
                            )
                            val lift = wordMotionBuf[0]
                            val scale = wordMotionBuf[1]
                            val spreadX = wordMotionBuf[2]
                            val glowStrength = wordMotionBuf[3]
                            if (glowStrength <= 0.025f) continue

                            val alpha = (glowStrength * maxGlowScale).coerceIn(0f, 0.62f)
                            glowPaint.color = glowColor.copy(alpha = 0.01f).toArgb()
                            glowPaint.setShadowLayer(melismaGlowBlurPx, 0f, 0f, glowColor.copy(alpha = alpha).toArgb())

                            nc.save()
                            nc.translate(spreadX, -lift)
                            if (scale > 1.0005f) {
                                nc.scale(scale, scale, g.centerXPx, g.baselinePx)
                            }
                            nc.drawText(g.clusterText, g.leftPx, g.baselinePx, glowPaint)
                            nc.restore()
                        }
                    }
                }
                glowPaint.clearShadowLayer()

                // PASS 2: Crisp 120Hz per-word isolated foreground sweep (zero bleed into unsung words)
                val mutedArgb = mutedWordColor.toArgb()
                val luminousArgb = luminousWhite.toArgb()

                for (uIdx in timeline.units.indices) {
                    val u = timeline.units[uIdx]
                    var visibleTotal = 0
                    var minL = Float.POSITIVE_INFINITY
                    var maxR = Float.NEGATIVE_INFINITY
                    var minLine = Int.MAX_VALUE
                    var maxLine = Int.MIN_VALUE
                    for (g in u.glyphs) {
                        if (g.isWhitespace || g.clusterText.isEmpty() || g.rightPx <= g.leftPx) continue
                        visibleTotal++
                        if (g.leftPx < minL) minL = g.leftPx
                        if (g.rightPx > maxR) maxR = g.rightPx
                        if (g.lineIndex < minLine) minLine = g.lineIndex
                        if (g.lineIndex > maxLine) maxLine = g.lineIndex
                    }
                    if (visibleTotal <= 0 || !minL.isFinite()) continue

                    val unitStarted = posMsExact > u.startMs.toDouble()
                    val unitCompleted = posMsExact >= u.endMs.toDouble()
                    val isSingleRowWord = (minLine == maxLine)

                    if (!unitStarted) {
                        fgPaint.shader = null
                        fgPaint.color = mutedArgb
                        for (g in u.glyphs) {
                            if (g.isWhitespace || g.clusterText.isEmpty() || g.rightPx <= g.leftPx) continue
                            nc.drawText(g.clusterText, g.leftPx, g.baselinePx, fgPaint)
                        }
                        continue
                    }

                    val melismaStrength = LyricsLetterWaveEngine.evaluateMelismaIntensity(
                        startMs = u.startMs,
                        endMs = u.endMs,
                        visibleCharCount = visibleTotal,
                        isLineEnding = (uIdx == lastVisibleUnitIndex)
                    )

                    if (unitCompleted) {
                        fgPaint.shader = null
                        fgPaint.color = luminousArgb
                    } else if (isSingleRowWord) {
                        val sweepX = LyricsLetterWaveEngine.evaluateWordSweepX(
                            positionMsExact = posMsExact,
                            wordStartMs = u.startMs,
                            wordEndMs = u.endMs,
                            wordLeftPx = minL,
                            wordRightPx = maxR,
                            featherPx = featherPx
                        )
                        val sIdx = uIdx.coerceIn(0, unitSweepShaders.lastIndex)
                        val shader = unitSweepShaders[sIdx]
                        val matrix = unitShaderMatrices[sIdx]
                        fgPaint.color = android.graphics.Color.WHITE
                        matrix.setTranslate(sweepX, 0f)
                        shader.setLocalMatrix(matrix)
                        fgPaint.shader = shader
                    }

                    val uDur = (u.endMs - u.startMs).coerceAtLeast(1L).toDouble()
                    val uProg = ((posMsExact - u.startMs.toDouble()) / uDur).toFloat().coerceIn(0f, 1f)

                    if (melismaStrength <= 0.01f) {
                        LyricsLetterWaveEngine.evaluateNormalWordMotion(
                            positionMsExact = posMsExact,
                            wordStartMs = u.startMs,
                            wordEndMs = u.endMs,
                            fontSizePx = textSizePx,
                            outResult = wordMotionBuf
                        )
                        val wordLift = wordMotionBuf[0]
                        val wordScale = wordMotionBuf[1]
                        val wordCenterX = (minL + maxR) * 0.5f

                        for (g in u.glyphs) {
                            if (g.isWhitespace || g.clusterText.isEmpty() || g.rightPx <= g.leftPx) continue
                            if (!unitCompleted && !isSingleRowWord) {
                                val gFill = LyricsLetterWaveEngine.evaluateGlyphFill(uProg, g.progressStart, g.progressEnd)
                                fgPaint.shader = null
                                fgPaint.color = lerp(mutedWordColor, luminousWhite, gFill).toArgb()
                            }
                            nc.save()
                            if (wordLift > 0.01f) {
                                nc.translate(0f, -wordLift)
                            }
                            if (wordScale > 1.0005f) {
                                nc.scale(wordScale, wordScale, wordCenterX, g.baselinePx)
                            }
                            nc.drawText(g.clusterText, g.leftPx, g.baselinePx, fgPaint)
                            nc.restore()
                        }
                    } else {
                        var visIdx = 0
                        for (g in u.glyphs) {
                            if (g.isWhitespace || g.clusterText.isEmpty() || g.rightPx <= g.leftPx) continue
                            val curVisIdx = visIdx++
                            if (!unitCompleted && !isSingleRowWord) {
                                val gFill = LyricsLetterWaveEngine.evaluateGlyphFill(uProg, g.progressStart, g.progressEnd)
                                fgPaint.shader = null
                                fgPaint.color = lerp(mutedWordColor, luminousWhite, gFill).toArgb()
                            }
                            LyricsLetterWaveEngine.evaluateMelismaGlyphMotion(
                                positionMsExact = posMsExact,
                                wordStartMs = u.startMs,
                                wordEndMs = u.endMs,
                                glyphStartFrac = g.progressStart,
                                glyphIndexInWord = curVisIdx,
                                wordGlyphCount = visibleTotal,
                                fontSizePx = textSizePx,
                                outResult = wordMotionBuf,
                                intensity = melismaStrength
                            )
                            val lift = wordMotionBuf[0]
                            val scale = wordMotionBuf[1]
                            val spreadX = wordMotionBuf[2]

                            nc.save()
                            if (lift > 0.01f || abs(spreadX) > 0.01f) {
                                nc.translate(spreadX, -lift)
                            }
                            if (scale > 1.0005f) {
                                nc.scale(scale, scale, g.centerXPx, g.baselinePx)
                            }
                            nc.drawText(g.clusterText, g.leftPx, g.baselinePx, fgPaint)
                            nc.restore()
                        }
                    }
                }
            }
        }
    )
}

/**
 * 120Hz Downward Waterfall Glowing Fill for regular line-synced (.lrc) lyrics.
 * Cascades a soft luminous white-with-faint-tint fill top-to-bottom across wrapped visual rows
 * without distracting per-letter bounce or per-frame allocations.
 */
@Composable
private fun WaterfallLineSyncedText(
    text: String,
    lineStartMs: Long,
    lineEndMs: Long,
    playbackClock: LyricsPlaybackClock,
    syncOffsetMs: Long = 0L,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    fontSizeSp: Float,
    lineHeightSp: Float,
    textColor: Color,
    accentColor: Color,
    mutedWordColor: Color,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.ExtraBold,
    textAlign: TextAlign = TextAlign.Start
) {
    var textLayout by remember(text, fontSizeSp, lineHeightSp, fontWeight, textAlign) {
        mutableStateOf<TextLayoutResult?>(null)
    }
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val resolvedTypeface by remember(fontFamily, fontWeight) {
        fontFamilyResolver.resolve(fontFamily = fontFamily, fontWeight = fontWeight)
    }
    val nativeTypeface = (resolvedTypeface as? Typeface) ?: Typeface.DEFAULT_BOLD
    val density = LocalDensity.current
    val textSizePx = with(density) { fontSizeSp.sp.toPx() }
    val featherPx = with(density) { 16.dp.toPx() }
    val glowBlurPx = with(density) { 12.dp.toPx() }
    val isDarkSurface = textColor.luminance() > 0.5f

    val luminousWhite = textColor
    val edgeShimmerColor = textColor
    val glowColor = if (isDarkSurface) Color.White else textColor
    val glowAlpha = if (isDarkSurface) 0.36f else 0.14f

    val basePaint = remember(nativeTypeface, textSizePx, mutedWordColor) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = nativeTypeface
            textSize = textSizePx
            letterSpacing = (-0.5f / fontSizeSp.coerceAtLeast(1f))
            color = mutedWordColor.toArgb()
        }
    }
    val fillPaint = remember(nativeTypeface, textSizePx) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = nativeTypeface
            textSize = textSizePx
            letterSpacing = (-0.5f / fontSizeSp.coerceAtLeast(1f))
        }
    }
    val wfRowCount = (textLayout?.lineCount ?: 1).coerceAtLeast(1)
    val waterfallShaders = remember(luminousWhite, edgeShimmerColor, featherPx, wfRowCount) {
        Array(wfRowCount) {
            LinearGradient(
                0f, -featherPx, 0f, featherPx * 0.45f,
                intArrayOf(luminousWhite.toArgb(), edgeShimmerColor.toArgb(), android.graphics.Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }
    val waterfallMatrices = remember(wfRowCount) { Array(wfRowCount) { Matrix() } }

    Text(
        text = text,
        fontFamily = fontFamily,
        color = if (textLayout == null) mutedWordColor else Color.Transparent,
        fontSize = fontSizeSp.sp,
        fontWeight = fontWeight,
        letterSpacing = (-0.5).sp,
        lineHeight = lineHeightSp.sp,
        textAlign = textAlign,
        onTextLayout = { textLayout = it },
        modifier = modifier.drawWithContent {
            val layout = textLayout
            if (layout == null) {
                drawContent()
                return@drawWithContent
            }
            val rowCount = layout.lineCount.coerceAtLeast(1)
            val posMsExact = playbackClock.positionMsExact + syncOffsetMs.toDouble()

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas
                for (r in 0 until rowCount) {
                    val start = layout.getLineStart(r)
                    val end = layout.getLineEnd(r, visibleEnd = true)
                    if (end <= start) continue
                    val rowText = text.substring(start.coerceIn(0, text.length), end.coerceIn(0, text.length))
                    val left = layout.getLineLeft(r)
                    val top = layout.getLineTop(r)
                    val bottom = layout.getLineBottom(r)
                    val baseline = layout.getLineBaseline(r)

                    // 1. Calm muted base row
                    nc.drawText(rowText, left, baseline, basePaint)

                    // 2. Downward waterfall glowing fill
                    val rowFill = LyricsLetterWaveEngine.evaluateWaterfallRowFill(
                        positionMsExact = posMsExact,
                        lineStartMs = lineStartMs,
                        lineEndMs = lineEndMs,
                        rowIndex = r,
                        rowCount = rowCount
                    )
                    if (rowFill > 0.002f) {
                        if (rowFill >= 0.998f) {
                            fillPaint.shader = null
                            fillPaint.color = luminousWhite.toArgb()
                            fillPaint.setShadowLayer(glowBlurPx * 0.65f, 0f, 0f, glowColor.copy(alpha = glowAlpha * 0.55f).toArgb())
                            nc.drawText(rowText, left, baseline, fillPaint)
                            fillPaint.clearShadowLayer()
                        } else {
                            val fillY = top + (bottom - top) * rowFill
                            val sIdx = r.coerceIn(0, waterfallShaders.lastIndex)
                            val rowWfShader = waterfallShaders[sIdx]
                            val rowWfMatrix = waterfallMatrices[sIdx]
                            fillPaint.color = android.graphics.Color.WHITE
                            rowWfMatrix.setTranslate(0f, fillY)
                            rowWfShader.setLocalMatrix(rowWfMatrix)
                            fillPaint.shader = rowWfShader
                            fillPaint.setShadowLayer(glowBlurPx, 0f, 0f, glowColor.copy(alpha = glowAlpha).toArgb())
                            nc.drawText(rowText, left, baseline, fillPaint)
                            fillPaint.clearShadowLayer()
                        }
                    }
                }
            }
        }
    )
}

/**
 * Clean, calm 1-line live lyrics display for PlayerScreen.
 * Keeps playback distraction-free with a gentle fade between lines and full horizontal width.
 */
@Composable
internal fun SingleLineLiveLyricTicker(
    parsedLyrics: ParsedLyrics,
    currentLyricLine: String,
    trackId: Long,
    positionMs: Long,
    isPlaying: Boolean,
    playbackSpeed: Float = 1f,
    accentColor: Color = LocalVinylDynamicAccent.current,
    textColor: Color = MaterialTheme.colorScheme.onBackground,
    mutedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
    fontSizeSp: Float = 15.5f,
    placeholderText: String = "",
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val fontFamily = LocalVinylFontRoles.current.lyrics
    val timeline = remember(parsedLyrics) { LyricsTimelineEngine.compile(parsedLyrics) }
    val hasTimeline = timeline.lines.isNotEmpty() && parsedLyrics.syncType != LyricsSyncType.NONE
    val playbackClock = rememberLyricsPlaybackClock(
        trackId = trackId,
        enginePositionMs = positionMs,
        isPlaying = isPlaying,
        playbackSpeed = playbackSpeed,
        active = hasTimeline
    )
    val activeLineIndex by remember(timeline) {
        derivedStateOf {
            if (!hasTimeline) -1
            else LyricsTimelineEngine.evaluate(timeline, playbackClock.positionMs).activeLineIndex
        }
    }
    val activeTimedLine = if (activeLineIndex in timeline.lines.indices) timeline.lines[activeLineIndex] else null
    val displayLine = activeTimedLine?.text?.takeIf { it.isNotBlank() }
        ?: currentLyricLine.takeIf { it.isNotBlank() }
        ?: placeholderText
    val isLive = (activeTimedLine != null && activeTimedLine.text.isNotBlank()) || currentLyricLine.isNotBlank()

    AnimatedContent(
        targetState = activeLineIndex to displayLine,
        transitionSpec = {
            if (reducedMotion) {
                (fadeIn(tween(80)) togetherWith fadeOut(tween(80)))
                    .using(SizeTransform(clip = true))
            } else {
                val movingForward = targetState.first >= initialState.first || initialState.first < 0
                val enter = slideInVertically(
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                ) { h -> if (movingForward) (h * 0.85f).toInt() else -(h * 0.85f).toInt() } +
                    fadeIn(animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing))
                val exit = slideOutVertically(
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                ) { h -> if (movingForward) -(h * 0.85f).toInt() else (h * 0.85f).toInt() } +
                    fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
                (enter togetherWith exit).using(SizeTransform(clip = true))
            }
        },
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds(),
        label = "singleLineLiveLyricVerticalScroll"
    ) { (_, lineText) ->
        if (lineText.isNotBlank()) {
            val resolvedFontSp = if (isLive) fontSizeSp else (fontSizeSp - 2.5f).coerceAtLeast(12f)
            Text(
                text = lineText,
                fontFamily = fontFamily,
                fontWeight = if (isLive) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = resolvedFontSp.sp,
                lineHeight = (resolvedFontSp * 1.32f).sp,
                color = if (isLive) textColor else mutedColor,
                textAlign = TextAlign.Center,
                maxLines = 3,
                softWrap = true,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }
    }
}

private val LyricBlurEffectCache = HashMap<Int, androidx.compose.ui.graphics.RenderEffect>(32)

@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
private fun obtainCachedLyricBlurEffect(radiusPx: Float): androidx.compose.ui.graphics.RenderEffect {
    val bucketKey = (radiusPx * 2f).toInt().coerceAtLeast(1)
    LyricBlurEffectCache[bucketKey]?.let { return it }
    if (LyricBlurEffectCache.size >= 64) {
        LyricBlurEffectCache.clear()
    }
    val quantizedPx = bucketKey * 0.5f
    // DECAL fades out cleanly to transparency outside bounds so descenders
    // (g, y, p, q) never smear/stretch downward as vertical edge streaks.
    val created = AndroidRenderEffect
        .createBlurEffect(quantizedPx, quantizedPx, Shader.TileMode.DECAL)
        .asComposeRenderEffect()
    LyricBlurEffectCache[bucketKey] = created
    return created
}
