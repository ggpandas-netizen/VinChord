package com.vinchord.player.ui.home

import com.vinchord.player.ui.components.LocalLiquidGlassBackdrop
import com.vinchord.player.ui.components.LocalQuietGlassHazeState
import androidx.compose.runtime.CompositionLocalProvider
import com.vinchord.player.ui.components.prefetchVinylArt
import com.vinchord.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.vinchord.player.ui.components.backdrop.backdrops.layerBackdrop
import com.vinchord.player.ui.components.VinylBackButton
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.zIndex
import com.vinchord.player.ui.components.MinimalDotScrollbar
import com.vinchord.player.ui.components.QuietGlassDropdownPanel
import com.vinchord.player.ui.components.QuietGlassSurface
import com.vinchord.player.ui.components.RevampGlassBackdropHost
import com.vinchord.player.ui.components.RevampSectionTopChrome
import com.vinchord.player.ui.components.appleBouncyOverscroll
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.HazeState
import com.vinchord.player.ui.components.liquidGlassRimOverlay
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.data.local.GlassSurfaceStyle
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shadow

import androidx.compose.runtime.snapshotFlow

import androidx.compose.foundation.lazy.rememberLazyListState

import com.vinchord.player.ui.components.PushPopPageHost

import android.content.Context
import android.util.LruCache
import androidx.compose.animation.Animatable as ColorAnimatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.palette.graphics.Palette
import com.vinchord.player.data.local.AlbumSummary
import com.vinchord.player.data.local.HomeCategory
import com.vinchord.player.data.local.PlaylistDao
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.vinchord.player.data.local.HeroCarouselMode
import com.vinchord.player.data.local.HeroCarouselStyle
import com.vinchord.player.ui.theme.PoppinsFontFamily
import com.vinchord.player.analytics.ListeningStatsSnapshot
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.player.VinylDiscCanvas
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.components.VinylPageHeaderSpec
import com.vinchord.player.ui.components.VinylUnifiedPageHeader
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.readableAccentOn
import com.vinchord.player.ui.theme.readableAccentOnGlass
import com.vinchord.player.ui.theme.vinylViewWaveIn
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.components.rememberAppleFling
import com.vinchord.player.ui.theme.VinylAccent
import com.vinchord.player.ui.theme.VinylSleeveCornerRadius
import com.vinchord.player.ui.theme.VinylSleeveShape
import com.vinchord.player.ui.theme.floatingAlbumShadow
import coil3.SingletonImageLoader
import coil3.toBitmap
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.SuccessResult
import coil3.request.allowHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.vinchord.player.ui.player.LocalSongBridgeController
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.UnifiedAlbumDetailScreen
import com.vinchord.player.ui.library.VinylCrateView
import com.vinchord.player.ui.library.CrateRecordItem
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import com.vinchord.player.ui.components.VinylProfileAvatarContent
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout
import com.vinchord.player.ui.theme.vinylSpringCardPress
import com.vinchord.player.ui.theme.LocalVinylRailStartInset
import androidx.compose.ui.graphics.graphicsLayer

private val HeroDualPaletteCache = LruCache<String, Pair<Color, Color>>(32)

private fun tuneWashColor(rgb: Int, minSat: Float, maxSat: Float, minVal: Float, maxVal: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(rgb, hsv)
    hsv[1] = hsv[1].coerceIn(minSat, maxSat)
    hsv[2] = hsv[2].coerceIn(minVal, maxVal)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private fun deriveCompanionWash(primary: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.rgb(
            (primary.red * 255f).toInt(),
            (primary.green * 255f).toInt(),
            (primary.blue * 255f).toInt()
        ),
        hsv
    )
    hsv[0] = (hsv[0] + 22f) % 360f
    hsv[1] = (hsv[1] * 0.85f).coerceIn(0.28f, 0.86f)
    hsv[2] = (hsv[2] * 0.72f).coerceIn(0.24f, 0.68f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private suspend fun extractHeroDualWashColors(
    context: Context,
    artworkUri: String,
    fallback: Color
): Pair<Color, Color> {
    val fallbackPair = fallback to deriveCompanionWash(fallback)
    if (artworkUri.isBlank()) return fallbackPair
    HeroDualPaletteCache.get(artworkUri)?.let { return it }

    val extracted = withContext(Dispatchers.IO) {
        runCatching {
            val req = ImageRequest.Builder(context)
                .data(artworkUri)
                .size(64)
                .allowHardware(false)
                .build()
            val result = SingletonImageLoader.get(context).execute(req)
            val bmp = (result as? SuccessResult)?.image?.toBitmap()
                ?: return@runCatching fallbackPair
            val palette = Palette.from(bmp).maximumColorCount(16).generate()
            val dom = palette.dominantSwatch
            val primaryRgb = when {
                palette.darkVibrantSwatch?.rgb != null -> palette.darkVibrantSwatch!!.rgb
                dom != null && dom.hsl[1] >= 0.18f -> dom.rgb
                palette.vibrantSwatch?.rgb != null -> palette.vibrantSwatch!!.rgb
                dom != null -> dom.rgb
                palette.mutedSwatch?.rgb != null -> palette.mutedSwatch!!.rgb
                else -> null
            }
            val primary = if (primaryRgb != null) {
                tuneWashColor(primaryRgb, 0.44f, 0.92f, 0.36f, 0.76f)
            } else {
                fallback
            }
            val secondaryRgb = listOfNotNull(
                palette.vibrantSwatch?.rgb,
                palette.darkMutedSwatch?.rgb,
                palette.mutedSwatch?.rgb,
                palette.lightVibrantSwatch?.rgb
            ).firstOrNull { it != primaryRgb }
            val secondary = if (secondaryRgb != null) {
                tuneWashColor(secondaryRgb, 0.34f, 0.86f, 0.26f, 0.66f)
            } else {
                deriveCompanionWash(primary)
            }
            primary to secondary
        }.getOrDefault(fallbackPair)
    }
    HeroDualPaletteCache.put(artworkUri, extracted)
    return extracted
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    allTracks: List<TrackEntity>,
    recentlyPlayed: List<TrackEntity>,
    habitRankedTracks: List<TrackEntity>,
    recentlyAdded: List<TrackEntity>,
    favourites: List<TrackEntity>,
    albums: List<AlbumSummary>,
    playlists: List<PlaylistEntity>,
    homeCategories: List<HomeCategory>,
    profileName: String,
    profileAvatarUri: String,
    reducedMotion: Boolean,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenAlbums: () -> Unit = {},
    onOpenProfile: () -> Unit,
    onOpenSettings: ((Offset?) -> Unit)? = null,
    onHoldTracks: (String, List<TrackEntity>) -> Unit = { _, _ -> },
    currentTrack: TrackEntity? = null,
    heroCarouselMode: HeroCarouselMode = HeroCarouselMode.RECENTLY_PLAYED,
    heroCarouselStyle: HeroCarouselStyle = HeroCarouselStyle.AMBIENT_WASH,
    heroCarouselAutoSlide: Boolean = true,
    heroPinnedPlaylistId: Long = -1L,
    showListeningJourneyBanners: Boolean = true,
    listeningStats: ListeningStatsSnapshot = ListeningStatsSnapshot(),
    playlistDao: PlaylistDao? = null,
    onHeroCarouselModeChanged: (HeroCarouselMode) -> Unit = {},
    onHeroPinnedPlaylistChanged: (Long) -> Unit = {},
    onShowListeningJourneyBannersChanged: (Boolean) -> Unit = {},
    bpmProvider: (Long) -> Double = { 0.0 }
) {
    val pinnedPlaylistTracks by remember(playlistDao, heroPinnedPlaylistId) {
        if (playlistDao != null && heroPinnedPlaylistId > 0L) {
            playlistDao.observeTracksForPlaylist(heroPinnedPlaylistId)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val leastHeardTracks = remember(allTracks) {
        allTracks.sortedWith(compareBy<TrackEntity> { it.playCount }.thenBy { it.lastPlayedAt }).take(20)
    }
    val forYouTracks = remember(favourites, recentlyPlayed, leastHeardTracks, allTracks) {
        val mix = LinkedHashMap<Long, TrackEntity>()
        favourites.take(4).forEach { mix[it.id] = it }
        recentlyPlayed.take(4).forEach { mix.putIfAbsent(it.id, it) }
        leastHeardTracks.take(4).forEach { mix.putIfAbsent(it.id, it) }
        if (mix.size < 8) allTracks.take(10).forEach { mix.putIfAbsent(it.id, it) }
        mix.values.toList().take(12)
    }

    val heroSourceTracks = remember(
        heroCarouselMode, recentlyPlayed, currentTrack, recentlyAdded, favourites,
        leastHeardTracks, forYouTracks, pinnedPlaylistTracks, allTracks
    ) {
        when (heroCarouselMode) {
            HeroCarouselMode.RECENTLY_PLAYED -> recentlyPlayed
            HeroCarouselMode.NOW_PLAYING -> {
                val list = buildList {
                    if (currentTrack != null) add(currentTrack)
                    recentlyPlayed.filter { it.id != currentTrack?.id }.forEach { add(it) }
                }
                list.ifEmpty { allTracks.take(10) }
            }
            HeroCarouselMode.NEWLY_ADDED -> recentlyAdded
            HeroCarouselMode.FAVOURITES -> favourites
            HeroCarouselMode.LEAST_HEARD -> leastHeardTracks
            HeroCarouselMode.FOR_YOU -> forYouTracks
            HeroCarouselMode.PINNED_PLAYLIST -> pinnedPlaylistTracks.ifEmpty { recentlyPlayed }
        }
    }
    val heroVinyls = remember(heroSourceTracks) { heroSourceTracks.take(10) }
    val pinnedPlaylistName = remember(playlists, heroPinnedPlaylistId) {
        playlists.firstOrNull { it.id == heroPinnedPlaylistId }?.name
    }
    val heroHeaderTitle = when (heroCarouselMode) {
        HeroCarouselMode.PINNED_PLAYLIST -> pinnedPlaylistName ?: "Pinned Playlist"
        else -> heroCarouselMode.title
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    val homeScrollState = rememberScrollState()
    var expandedCategory by remember { mutableStateOf<HomeCategory?>(null) }
    var openedAlbum by remember { mutableStateOf<AlbumSummary?>(null) }

    val homeRoute: HomeNavRoute = when {
        openedAlbum != null -> HomeNavRoute.Album(openedAlbum!!, expandedCategory)
        expandedCategory != null -> HomeNavRoute.Category(expandedCategory!!)
        else -> HomeNavRoute.Main
    }

    PushPopPageHost(
        targetState = homeRoute,
        depthOf = { route ->
            when (route) {
                HomeNavRoute.Main -> 0
                is HomeNavRoute.Category -> 1
                is HomeNavRoute.Album -> if (route.fromCategory != null) 2 else 1
            }
        },
        onPop = { poppedTo ->
            when (poppedTo) {
                HomeNavRoute.Main -> {
                    openedAlbum = null
                    expandedCategory = null
                }
                is HomeNavRoute.Category -> {
                    openedAlbum = null
                    expandedCategory = poppedTo.category
                }
                is HomeNavRoute.Album -> {
                    openedAlbum = poppedTo.album
                    expandedCategory = poppedTo.fromCategory
                }
            }
        },
        reducedMotion = reducedMotion
    ) { route ->
    if (route is HomeNavRoute.Album) {
        val activeOpenedAlbum = route.album
        val albumTracks = remember(allTracks, activeOpenedAlbum.album) {
            allTracks.filter { it.album == activeOpenedAlbum.album }
        }
        Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        UnifiedAlbumDetailScreen(
            albumTitle = activeOpenedAlbum.album,
            artistName = activeOpenedAlbum.artist,
            artworkUri = activeOpenedAlbum.sampleArtworkUri.ifBlank {
                albumTracks.firstOrNull()?.displaySleeveUri.orEmpty()
            },
            tracks = albumTracks,
            currentTrackId = currentTrack?.id,
            onBack = { openedAlbum = null },
            onPlayTracks = onPlayTracks,
            onHoldTrack = { tr ->
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onHoldTracks(tr.title, listOf(tr))
            },
            onHoldAlbum = { title, list ->
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onHoldTracks(title, list)
            }
        )
        }
    } else if (route is HomeNavRoute.Category) {
        val activeCat = route.category
        Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        HomeCategoryFullView(
            category = activeCat,
            allTracks = allTracks,
            habitRankedTracks = habitRankedTracks,
            recentlyAdded = recentlyAdded,
            favourites = favourites,
            albums = albums,
            isDark = isDark,
            onBack = { expandedCategory = null },
            onOpenAlbum = { alb -> openedAlbum = alb },
            onPlayTracks = onPlayTracks,
            onHoldTracks = { title, list ->
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onHoldTracks(title, list)
            }
        )
        }
    } else {
    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        val homeScreenAdaptive = LocalVinylAdaptiveLayout.current
        val railStartInset = LocalVinylRailStartInset.current
        val isFullScreenHeroLand = homeScreenAdaptive.isShortLandscape && heroVinyls.isNotEmpty()
        val heroVisThresholdPx = with(LocalDensity.current) { 270.dp.toPx() }
        val isHeroVisible by remember(heroVisThresholdPx) {
            derivedStateOf { homeScrollState.value < heroVisThresholdPx }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .appleBouncyOverscroll()
                .verticalScroll(homeScrollState, flingBehavior = rememberAppleFling())
                .padding(
                    top = 0.dp,
                    bottom = homeScreenAdaptive.contentBottomPaddingDp
                )
        ) {
            if (heroVinyls.isEmpty()) {
                if (!isFullScreenHeroLand) {
                    Spacer(modifier = Modifier.statusBarsPadding().height(12.dp))
                    VinylUnifiedPageHeader(
                        title = heroHeaderTitle,
                        profileName = profileName,
                        profileAvatarUri = profileAvatarUri,
                        onOpenProfile = onOpenProfile,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.padding(
                            start = railStartInset + VinylPageHeaderSpec.HorizontalPadding,
                            end = VinylPageHeaderSpec.HorizontalPadding
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
                val heroEmptyAdaptive = LocalVinylAdaptiveLayout.current
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .then(if (heroEmptyAdaptive.useNavRail) Modifier.widthIn(max = 460.dp).fillMaxWidth() else Modifier.fillMaxWidth())
                        .padding(start = railStartInset + 14.dp, end = 14.dp)
                        .height(if (heroEmptyAdaptive.isShortLandscape) 108.dp else 148.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Play songs to update this category",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                WideEditorialHeroCarousel(
                    heroVinyls = heroVinyls,
                    heroHeaderTitle = heroHeaderTitle,
                    heroCarouselMode = heroCarouselMode,
                    heroCarouselStyle = heroCarouselStyle,
                    heroCarouselAutoSlide = heroCarouselAutoSlide,
                    heroPinnedPlaylistId = heroPinnedPlaylistId,
                    isDark = isDark,
                    reducedMotion = reducedMotion,
                    isHeroVisible = isHeroVisible,
                    isParentScrolling = { homeScrollState.isScrollInProgress },
                    profileName = profileName,
                    profileAvatarUri = profileAvatarUri,
                    onOpenProfile = onOpenProfile,
                    onOpenSettings = onOpenSettings,
                    onPlayIndex = { idx -> onPlayTracks(heroSourceTracks, idx) },
                    onHoldTrack = { track ->
                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onHoldTracks(track.title, listOf(track))
                    }
                )
            }

            // Recently Added directly below Hero Carousel
            if (recentlyAdded.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                Column(modifier = Modifier.fillMaxWidth().padding(start = railStartInset)) {
                    RecentlyAddedHomeSection(
                        recentlyAdded = recentlyAdded,
                        onSeeAllClick = { expandedCategory = HomeCategory.RECENTLY_ADDED },
                        onPlayTracks = onPlayTracks,
                        onHoldTracks = { title, list ->
                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onHoldTracks(title, list)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Customizable Home Categories (offset by railStartInset so shelves never collide with floating rail)
            Column(modifier = Modifier.fillMaxWidth().padding(start = railStartInset)) {
            homeCategories.forEach { category ->
                when (category) {
                    HomeCategory.MOST_PLAYED -> {
                        // Replaced by habit-learning Top Picks for You section directly below Hero Carousel
                    }

                    HomeCategory.ALBUMS -> {
                        if (albums.isEmpty()) {
                            HomeEmptyCategorySection(title = category.title)
                        } else {
                            HomeAlbumRowSection(
                                title = category.title,
                                albums = albums.take(12),
                                isDark = isDark,
                                onSeeAllClick = { onOpenAlbums() },
                                onAlbumClick = { album ->
                                    openedAlbum = album
                                },
                                onAlbumLongClick = { album ->
                                    val subset = allTracks.filter { it.album == album.album }
                                    if (subset.isNotEmpty()) {
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onHoldTracks(album.album, subset)
                                    }
                                }
                            )
                        }
                    }

                    HomeCategory.PLAYLISTS -> {
                        if (playlists.isNotEmpty()) {
                            HomePlaylistRowSection(
                                title = category.title,
                                playlists = playlists,
                                isDark = isDark,
                                onSeeAllClick = { onOpenPlaylists() },
                                onPlaylistClick = { onOpenPlaylists() }
                            )
                        }
                    }

                    HomeCategory.RECENTLY_ADDED -> {
                        if (recentlyAdded.isEmpty()) {
                            HomeEmptyCategorySection(title = category.title)
                        } else {
                            HomeTrackRowSection(
                                title = category.title,
                                tracks = recentlyAdded.take(12),
                                isDark = isDark,
                                onSeeAllClick = { expandedCategory = HomeCategory.RECENTLY_ADDED },
                                onTrackClick = { idx -> onPlayTracks(recentlyAdded, idx) },
                                onTrackLongClick = { track ->
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onHoldTracks(track.title, listOf(track))
                                }
                            )
                        }
                    }

                    HomeCategory.FAVOURITES -> {
                        if (favourites.isEmpty()) {
                            HomeEmptyCategorySection(title = category.title)
                        } else {
                            HomeTrackRowSection(
                                title = category.title,
                                tracks = favourites.take(12),
                                isDark = isDark,
                                onSeeAllClick = { expandedCategory = HomeCategory.FAVOURITES },
                                onTrackClick = { idx -> onPlayTracks(favourites, idx) },
                                onTrackLongClick = { track ->
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onHoldTracks(track.title, listOf(track))
                                }
                            )
                        }
                    }
                }
            }
            if (allTracks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                TopPicksForYouSection(
                    allTracks = allTracks,
                    habitRankedTracks = habitRankedTracks,
                    playlists = playlists,
                    reducedMotion = reducedMotion,
                    isHomeScrolling = { homeScrollState.isScrollInProgress },
                    onPlayTracks = onPlayTracks,
                    onHoldTracks = { title, list ->
                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onHoldTracks(title, list)
                    },
                    recentEvents = listeningStats.recentEvents,
                    bpmProvider = bpmProvider
                )
            }
            }
        }
    }
    }
    }
}

@Composable
private fun homeUniformSleeveSizeDp(): Dp {
    val adaptive = LocalVinylAdaptiveLayout.current
    return when {
        adaptive.isUltraTabletLandscape -> 156.dp
        adaptive.isTabletExpanded -> 144.dp
        adaptive.useNavRail -> 132.dp
        else -> 124.dp
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WideEditorialHeroCarousel(
    heroVinyls: List<TrackEntity>,
    heroHeaderTitle: String,
    heroCarouselMode: HeroCarouselMode,
    heroCarouselStyle: HeroCarouselStyle,
    heroCarouselAutoSlide: Boolean,
    heroPinnedPlaylistId: Long,
    isDark: Boolean,
    reducedMotion: Boolean,
    isHeroVisible: Boolean,
    isParentScrolling: () -> Boolean = { false },
    profileName: String = "",
    profileAvatarUri: String = "",
    onOpenProfile: () -> Unit = {},
    onOpenSettings: ((Offset?) -> Unit)? = null,
    onPlayIndex: (Int) -> Unit,
    onHoldTrack: (TrackEntity) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val powerPolicy = LocalPowerRenderPolicy.current
    val targetSpinFps = powerPolicy.discSpinMaxFps.coerceIn(15, 60)
    val minSpinFrameStepNanos = (1_000_000_000L / targetSpinFps) - 1_500_000L
    val heroActionLabel = if (heroHeaderTitle.equals("Recently Played", ignoreCase = true)) "Play again" else "Play"
    val fontRoles = LocalVinylFontRoles.current

    val loopCount = if (heroVinyls.size > 1) heroVinyls.size * 400 else 1
    val startPage = remember(heroVinyls.size) {
        if (heroVinyls.size > 1) {
            val mid = loopCount / 2
            mid - (mid % heroVinyls.size)
        } else 0
    }
    val pagerState = rememberPagerState(initialPage = startPage, pageCount = { loopCount })
    val isUserDragging by pagerState.interactionSource.collectIsDraggedAsState()

    // Reset cleanly to index 0 when the user changes Hero Carousel Mode or pinned playlist
    LaunchedEffect(heroCarouselMode, heroPinnedPlaylistId, heroVinyls.size) {
        if (heroVinyls.isNotEmpty() && pagerState.currentPage != startPage) {
            runCatching { pagerState.scrollToPage(startPage) }
        }
    }

    val activeRealIdx by remember(heroVinyls.size) {
        derivedStateOf {
            if (heroVinyls.isEmpty()) 0
            else ((pagerState.currentPage % heroVinyls.size) + heroVinyls.size) % heroVinyls.size
        }
    }
    val activeTrack = heroVinyls[activeRealIdx]

    // Continuous dual-pane RGB ambient lighting: smoothly morphs primary & secondary cover tones
    val washColor = remember { ColorAnimatable(VinylAccent) }
    val secondaryWashColor = remember { ColorAnimatable(deriveCompanionWash(VinylAccent)) }
    LaunchedEffect(activeTrack.displaySleeveUri) {
        val (primaryExtracted, secondaryExtracted) = extractHeroDualWashColors(
            context = context,
            artworkUri = activeTrack.displaySleeveUri,
            fallback = VinylAccent
        )
        val spec = tween<Color>(durationMillis = if (reducedMotion) 0 else 780, easing = FastOutSlowInEasing)
        launch { washColor.animateTo(targetValue = primaryExtracted, animationSpec = spec) }
        launch { secondaryWashColor.animateTo(targetValue = secondaryExtracted, animationSpec = spec) }
    }

    // Smooth auto-carousel: respects Auto-Slide toggle and pauses during user drags.
    // Deliberately does NOT key on pagerState.currentPage so animateScrollToPage is never
    // cancelled mid-flight when currentPage flips at the 50% scroll midpoint.
    LaunchedEffect(
        lifecycleOwner,
        heroVinyls.size,
        heroCarouselAutoSlide,
        reducedMotion,
        isHeroVisible,
        isUserDragging
    ) {
        if (!heroCarouselAutoSlide || heroVinyls.size <= 1 || reducedMotion || !isHeroVisible || isUserDragging) {
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(4_000L)
                if (!isUserDragging && !pagerState.isScrollInProgress && !isParentScrolling()) {
                    val settled = pagerState.settledPage
                    val nextPage = if (settled + 1 < loopCount - 2) {
                        settled + 1
                    } else {
                        val realNext = ((settled + 1) % heroVinyls.size + heroVinyls.size) % heroVinyls.size
                        runCatching { pagerState.scrollToPage(startPage + realNext) }
                        continue
                    }
                    runCatching {
                        pagerState.animateScrollToPage(
                            page = nextPage,
                            animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing)
                        )
                    }
                }
            }
        }
    }

    val heroSpinAngle = remember { mutableFloatStateOf(0f) }
    val needsSpinningDisc = heroCarouselStyle != HeroCarouselStyle.FULL_BLEED_SPOTLIGHT
    LaunchedEffect(lifecycleOwner, reducedMotion, isHeroVisible, needsSpinningDisc, minSpinFrameStepNanos) {
        if (reducedMotion || !isHeroVisible || !needsSpinningDisc) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastTickNanos = 0L
            while (true) {
                val now = withFrameNanos { it }
                if (lastTickNanos == 0L) {
                    lastTickNanos = now
                    continue
                }
                val elapsed = now - lastTickNanos
                if (elapsed < minSpinFrameStepNanos) continue
                lastTickNanos = now
                if (!pagerState.isScrollInProgress && !isParentScrolling()) {
                    val dtSec = (elapsed / 1_000_000_000f).coerceIn(0f, 0.067f)
                    heroSpinAngle.floatValue = (heroSpinAngle.floatValue + dtSec * 30f) % 360f
                }
            }
        }
    }

    val heroAdaptive = LocalVinylAdaptiveLayout.current
    val railStartInset = LocalVinylRailStartInset.current
    val uniformSleeve = homeUniformSleeveSizeDp()
    val bgColor = MaterialTheme.colorScheme.background
    val peakAlpha = if (isDark) 0.42f else 0.28f
    val softMidAlpha = if (isDark) 0.22f else 0.14f
    val fullScreenHeroHeight = (heroAdaptive.heightDp - 24).coerceIn(300, 460).dp
    val pagerHeight = when {
        heroAdaptive.isShortLandscape -> fullScreenHeroHeight
        heroCarouselStyle == HeroCarouselStyle.FULL_BLEED_SPOTLIGHT -> 186.dp
        heroCarouselStyle == HeroCarouselStyle.FLOATING_CARD -> 178.dp
        heroCarouselStyle == HeroCarouselStyle.AMBIENT_WASH || heroCarouselStyle == HeroCarouselStyle.BLURRED_ART -> 192.dp
        else -> 166.dp
    }

    val showAtmosphericBackdrop =
        heroCarouselStyle == HeroCarouselStyle.AMBIENT_WASH ||
        heroCarouselStyle == HeroCarouselStyle.BLURRED_ART

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
    ) {
        val heroGlassStyleForBackdrop = LocalGlassSurfaceStyle.current
        val heroIsFrosted = heroGlassStyleForBackdrop == GlassSurfaceStyle.FROSTED &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val heroIsGlassmorphism = heroGlassStyleForBackdrop == GlassSurfaceStyle.GLASSMORPHISM &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val heroBackdropHazeState = remember { HazeState() }
        val heroLiquidBackdrop = rememberLayerBackdrop()

        // Sibling 1a: Ambient Wash 2-panel gradient captured into live Haze + Kyant0 backdrop for floating Home header orbs
        if (heroCarouselStyle == HeroCarouselStyle.AMBIENT_WASH) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(if (heroIsFrosted) Modifier.hazeSource(state = heroBackdropHazeState) else Modifier)
                    .then(if (heroIsGlassmorphism) Modifier.layerBackdrop(heroLiquidBackdrop) else Modifier)
                    .drawWithCache {
                        val c1 = washColor.value
                        val c2 = secondaryWashColor.value
                        val topAlpha = if (isDark) 0.68f else 0.26f
                        val midPeakAlpha = if (isDark) 0.76f else 0.34f
                        val panePrimaryAlpha = if (isDark) 0.46f else 0.22f
                        val paneSecondaryAlpha = if (isDark) 0.38f else 0.18f
                        val maxDim = maxOf(size.width, size.height).coerceAtLeast(1f)

                        // Dual-pane vertical studio wash: rich atmospheric upper stage melting smoothly into deep background
                        val studioWash = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to c1.copy(alpha = topAlpha),
                                0.28f to c1.copy(alpha = midPeakAlpha * 0.92f),
                                0.54f to c2.copy(alpha = midPeakAlpha * 0.76f),
                                0.76f to c2.copy(alpha = topAlpha * 0.36f),
                                0.91f to c2.copy(alpha = topAlpha * 0.10f),
                                1.00f to Color.Transparent
                            ),
                            startY = 0f,
                            endY = size.height
                        )
                        // Left/upper pane luminous glow pool
                        val leftPaneGlow = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to c1.copy(alpha = panePrimaryAlpha),
                                0.50f to c1.copy(alpha = panePrimaryAlpha * 0.42f),
                                1.00f to Color.Transparent
                            ),
                            center = Offset(size.width * 0.22f, size.height * 0.28f),
                            radius = maxDim * 0.78f
                        )
                        // Right/mid pane complementary atmospheric pool
                        val rightPaneGlow = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to c2.copy(alpha = paneSecondaryAlpha),
                                0.52f to c2.copy(alpha = paneSecondaryAlpha * 0.38f),
                                1.00f to Color.Transparent
                            ),
                            center = Offset(size.width * 0.84f, size.height * 0.44f),
                            radius = maxDim * 0.74f
                        )
                        // Smooth lower-pane theatrical falloff directly into page background
                        val bottomFeather = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                0.68f to Color.Transparent,
                                0.88f to bgColor.copy(alpha = 0.68f),
                                1.00f to bgColor
                            ),
                            startY = 0f,
                            endY = size.height
                        )
                        onDrawBehind {
                            drawRect(brush = studioWash)
                            drawRect(brush = leftPaneGlow)
                            drawRect(brush = rightPaneGlow)
                            drawRect(brush = bottomFeather)
                        }
                    }
            )
        }

        // Sibling 1b: Blurred Album Art full-bleed backdrop (spans softly behind header + hero and dissolves into background)
        if (heroCarouselStyle == HeroCarouselStyle.BLURRED_ART) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(if (heroIsFrosted) Modifier.hazeSource(state = heroBackdropHazeState) else Modifier)
                    .then(if (heroIsGlassmorphism) Modifier.layerBackdrop(heroLiquidBackdrop) else Modifier)
            ) {
                Crossfade(
                    targetState = activeTrack.displaySleeveUri,
                    animationSpec = tween(durationMillis = if (reducedMotion) 0 else 600),
                    label = "heroBlurredArtBackdrop"
                ) { uri ->
                    if (uri.isNotBlank()) {
                        val blurReq = remember(uri) {
                            ImageRequest.Builder(context)
                                .data(uri)
                                .size(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 240 else 48)
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = blurReq,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        Modifier.blur(26.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(washColor.value.copy(alpha = peakAlpha))
                        )
                    }
                }
                // Adaptive readability scrim + seamless top/bottom feather into page background
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val scrim = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.00f to bgColor.copy(alpha = if (isDark) 0.52f else 0.34f),
                                    0.35f to bgColor.copy(alpha = if (isDark) 0.38f else 0.26f),
                                    0.68f to bgColor.copy(alpha = if (isDark) 0.56f else 0.44f),
                                    0.90f to bgColor.copy(alpha = 0.90f),
                                    1.00f to bgColor
                                ),
                                startY = 0f,
                                endY = size.height
                            )
                            onDrawBehind { drawRect(brush = scrim) }
                        }
                )
            }
        }

        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
            // Integrated top header so Ambient Wash & Blurred Album Art flow continuously behind it and the status bar
            if (!heroAdaptive.isShortLandscape) {
                Spacer(modifier = Modifier.height(12.dp))
                CompositionLocalProvider(
                    LocalQuietGlassHazeState provides if (showAtmosphericBackdrop) heroBackdropHazeState else LocalQuietGlassHazeState.current,
                    LocalLiquidGlassBackdrop provides if (showAtmosphericBackdrop && heroIsGlassmorphism) heroLiquidBackdrop else LocalLiquidGlassBackdrop.current
                ) {
                    VinylUnifiedPageHeader(
                        title = heroHeaderTitle,
                        profileName = profileName,
                        profileAvatarUri = profileAvatarUri,
                        onOpenProfile = onOpenProfile,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.padding(
                            start = railStartInset + VinylPageHeaderSpec.HorizontalPadding,
                            end = VinylPageHeaderSpec.HorizontalPadding
                        )
                    )
                }
                Spacer(modifier = Modifier.height(if (showAtmosphericBackdrop) 8.dp else 10.dp))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pagerHeight)
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { virtualPage ->
                    val realIdx = ((virtualPage % heroVinyls.size) + heroVinyls.size) % heroVinyls.size
                    val track = heroVinyls[realIdx]
                    val isCurrentPage by remember(virtualPage) {
                        derivedStateOf { pagerState.currentPage == virtualPage }
                    }

                    val sleeveReq = remember(track.displaySleeveUri) {
                        if (track.displaySleeveUri.isNotBlank()) {
                            ImageRequest.Builder(context)
                                .data(track.displaySleeveUri)
                                .size(if (heroCarouselStyle == HeroCarouselStyle.FULL_BLEED_SPOTLIGHT) 720 else 360)
                                .crossfade(false)
                                .build()
                        } else null
                    }

                    if (heroCarouselStyle == HeroCarouselStyle.FULL_BLEED_SPOTLIGHT && !heroAdaptive.isShortLandscape) {
                        // 4. Full-Bleed Spotlight Card
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = railStartInset + 20.dp,
                                    end = 20.dp,
                                    top = 4.dp,
                                    bottom = 12.dp
                                )
                                .floatingAlbumShadow(cornerRadius = 18.dp, isDark = isDark)
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .combinedClickable(
                                    onClick = { onPlayIndex(realIdx) },
                                    onLongClick = { onHoldTrack(track) }
                                )
                        ) {
                            if (sleeveReq != null) {
                                AsyncImage(
                                    model = sleeveReq,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(washColor.value.copy(alpha = 0.6f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(44.dp)
                                    )
                                }
                            }
                            // Bottom cinematic scrim for crisp white typography
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.00f to Color.Transparent,
                                                0.36f to Color.Black.copy(alpha = 0.14f),
                                                0.74f to Color.Black.copy(alpha = 0.64f),
                                                1.00f to Color.Black.copy(alpha = 0.84f)
                                            )
                                        )
                                    )
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        fontFamily = fontRoles.songTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = if (fontRoles.songTitle == PoppinsFontFamily) 17.sp else 18.sp,
                                        lineHeight = 22.sp,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (track.artist.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = track.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.82f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { onPlayIndex(realIdx) },
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xFF141414).copy(alpha = 0.86f),
                                    contentColor = Color.White,
                                    border = androidx.compose.foundation.BorderStroke(
                                        0.75.dp,
                                        Color.White.copy(alpha = 0.18f)
                                    )
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = washColor.value,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = heroActionLabel,
                                            fontFamily = fontRoles.uiText,
                                            fontSize = if (fontRoles.uiText == PoppinsFontFamily) 12.sp else 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = if (fontRoles.uiText == PoppinsFontFamily) (-0.15).sp else 0.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Vinyl + Sleeve Editorial Stage (used by Ambient Wash, Blurred Art, Floating Card, Studio Minimal)
                        val isCardMode = heroCarouselStyle == HeroCarouselStyle.FLOATING_CARD && !heroAdaptive.isShortLandscape
                        val sleeveSizeDp = when {
                            heroAdaptive.isShortLandscape -> 144.dp
                            isCardMode -> (uniformSleeve - 6.dp).coerceAtLeast(116.dp)
                            else -> uniformSleeve
                        }
                        val discSizeDp = sleeveSizeDp - 6.dp
                        val discOffsetDp = if (heroAdaptive.isShortLandscape) 90.dp else (sleeveSizeDp * 0.56f)
                        val stageWidthDp = discOffsetDp + discSizeDp

                        val stageRowContent: @Composable () -> Unit = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (heroAdaptive.isShortLandscape) 24.dp else 14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                // Left: Clean floating LP sleeve + spinning vinyl pulled out right
                                Box(
                                    modifier = Modifier
                                        .width(stageWidthDp)
                                        .height(sleeveSizeDp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .graphicsLayer { translationX = discOffsetDp.toPx() }
                                            .size(discSizeDp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        VinylDiscCanvas(
                                            labelArtworkUri = track.displayLabelUri,
                                            rotationProvider = { if (isCurrentPage) heroSpinAngle.floatValue else 0f },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(sleeveSizeDp)
                                            .floatingAlbumShadow(
                                                cornerRadius = VinylSleeveCornerRadius,
                                                isDark = isDark,
                                                elevationScale = if (isCardMode) 0.7f else 0.9f
                                            )
                                            .clip(VinylSleeveShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .border(
                                                width = 0.6.dp,
                                                color = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
                                                shape = VinylSleeveShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (sleeveReq != null) {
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
                                                modifier = Modifier.size(36.dp)
                                            )
                                        }
                                        // Subtle tactile LP spine crease on left & jacket opening shadow on right
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .drawWithCache {
                                                    val spineX = 5.dp.toPx()
                                                    val spineW = 1.dp.toPx()
                                                    val pocketW = 4.dp.toPx()
                                                    val pocketBrush = Brush.horizontalGradient(
                                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.24f)),
                                                        startX = size.width - pocketW,
                                                        endX = size.width
                                                    )
                                                    onDrawBehind {
                                                        drawLine(
                                                            color = Color.White.copy(alpha = 0.14f),
                                                            start = Offset(spineX, 0f),
                                                            end = Offset(spineX, size.height),
                                                            strokeWidth = spineW
                                                        )
                                                        drawRect(
                                                            brush = pocketBrush,
                                                            topLeft = Offset(size.width - pocketW, 0f),
                                                            size = androidx.compose.ui.geometry.Size(pocketW, size.height)
                                                        )
                                                    }
                                                }
                                        )
                                    }
                                }

                                // Right: Adaptive high-contrast editorial hierarchy — always readable over any artwork wash
                                val useLightHeroInk = when (heroCarouselStyle) {
                                    HeroCarouselStyle.BLURRED_ART -> {
                                        val compositeBackdrop = lerp(
                                            washColor.value,
                                            bgColor,
                                            if (isDark) 0.40f else 0.28f
                                        )
                                        compositeBackdrop.luminance() < 0.46f
                                    }
                                    HeroCarouselStyle.AMBIENT_WASH -> {
                                        val compositeBackdrop = lerp(bgColor, washColor.value, peakAlpha * 0.65f)
                                        compositeBackdrop.luminance() < 0.44f
                                    }
                                    else -> isDark
                                }
                                val heroTitleColor = if (heroCarouselStyle == HeroCarouselStyle.BLURRED_ART || heroCarouselStyle == HeroCarouselStyle.AMBIENT_WASH) {
                                    if (useLightHeroInk) Color(0xFFFDFBF7) else Color(0xFF141414)
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                }
                                val heroArtistColor = if (heroCarouselStyle == HeroCarouselStyle.BLURRED_ART || heroCarouselStyle == HeroCarouselStyle.AMBIENT_WASH) {
                                    if (useLightHeroInk) Color(0xFFFDFBF7).copy(alpha = 0.86f) else Color(0xFF141414).copy(alpha = 0.78f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                val heroTextShadow = if (heroCarouselStyle == HeroCarouselStyle.BLURRED_ART) {
                                    if (useLightHeroInk) {
                                        Shadow(color = Color.Black.copy(alpha = 0.46f), offset = Offset(0f, 1.5f), blurRadius = 8f)
                                    } else {
                                        Shadow(color = Color.White.copy(alpha = 0.60f), offset = Offset(0f, 1f), blurRadius = 6f)
                                    }
                                } else null

                                Column(
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.Start,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(sleeveSizeDp)
                                ) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = fontRoles.songTitle,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = if (fontRoles.songTitle == PoppinsFontFamily) 18.sp else 19.5.sp,
                                            lineHeight = if (fontRoles.songTitle == PoppinsFontFamily) 22.sp else 23.5.sp,
                                            letterSpacing = if (fontRoles.songTitle == PoppinsFontFamily) (-0.25).sp else 0.sp,
                                            shadow = heroTextShadow
                                        ),
                                        color = heroTitleColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (track.artist.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = track.artist,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = if (heroCarouselStyle == HeroCarouselStyle.BLURRED_ART) FontWeight.Medium else FontWeight.Normal,
                                                shadow = heroTextShadow
                                            ),
                                            color = heroArtistColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    val heroGlassStyle = LocalGlassSurfaceStyle.current
                                    val pillShape = RoundedCornerShape(50)
                                    if (heroGlassStyle == GlassSurfaceStyle.GLASSMORPHISM) {
                                        val glassAccentFg = washColor.value.readableAccentOnGlass(
                                            isDarkSurface = isDark || useLightHeroInk,
                                            minContrast = 4.8f
                                        )
                                        QuietGlassSurface(
                                            shape = pillShape,
                                            hazeState = if (heroCarouselStyle == HeroCarouselStyle.BLURRED_ART) heroBackdropHazeState else null,
                                            liquidBackdrop = if (heroCarouselStyle == HeroCarouselStyle.BLURRED_ART) heroLiquidBackdrop else null,
                                            shadowElevation = 4.dp,
                                            borderWidth = 0.85.dp,
                                            contentColor = glassAccentFg,
                                            modifier = Modifier.clickable { onPlayIndex(realIdx) }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = null,
                                                    tint = glassAccentFg,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = heroActionLabel,
                                                    fontFamily = fontRoles.uiText,
                                                    fontSize = if (fontRoles.uiText == PoppinsFontFamily) 12.2.sp else 13.2.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    letterSpacing = if (fontRoles.uiText == PoppinsFontFamily) (-0.2).sp else 0.sp,
                                                    color = glassAccentFg,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    } else {
                                        val pillBg = if (isDark) Color.White.copy(alpha = 0.94f) else Color(0xFF141414)
                                        val pillFg = if (isDark) Color(0xFF121212) else Color.White
                                        val safeIconAccent = washColor.value.readableAccentOn(pillBg, minContrast = 3.8f)
                                        Surface(
                                            onClick = { onPlayIndex(realIdx) },
                                            shape = pillShape,
                                            color = pillBg,
                                            contentColor = pillFg
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = null,
                                                    tint = safeIconAccent,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = heroActionLabel,
                                                    fontFamily = fontRoles.uiText,
                                                    fontSize = if (fontRoles.uiText == PoppinsFontFamily) 12.2.sp else 13.2.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    letterSpacing = if (fontRoles.uiText == PoppinsFontFamily) (-0.2).sp else 0.sp,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }

                                // Wide Tablet Right Companion Card — omitted on phones
                                if (((heroAdaptive.useNavRail && !heroAdaptive.isShortLandscape) || heroAdaptive.isLargeTabletPortrait) && heroVinyls.size > 1) {
                                    if (heroAdaptive.isHorizontalFoldable) {
                                        Spacer(modifier = Modifier.width(heroAdaptive.effectiveHingeGapDp))
                                    }
                                    val nextIdx = (realIdx + 1) % heroVinyls.size
                                    val nextTrack = heroVinyls[nextIdx]
                                    Surface(
                                        onClick = { onPlayIndex(nextIdx) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.72f else 0.80f),
                                        modifier = Modifier
                                            .widthIn(min = if (heroAdaptive.isUltraTabletLandscape) 210.dp else 176.dp, max = if (heroAdaptive.isUltraTabletLandscape) 276.dp else 230.dp)
                                            .align(Alignment.CenterVertically)
                                            .vinylSpringCardPress()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(VinylSleeveShape)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (nextTrack.displaySleeveUri.isNotBlank()) {
                                                    AsyncImage(
                                                        model = rememberVinylArtRequest(nextTrack.displaySleeveUri, VinylArtBucket.THUMB_160),
                                                        contentDescription = nextTrack.title,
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
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "UP NEXT",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = LocalVinylDynamicAccent.current,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = nextTrack.title,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (nextTrack.artist.isNotBlank()) {
                                                    Text(
                                                        text = nextTrack.artist,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isCardMode) {
                            // 3. Floating Matte Card
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        start = railStartInset + 16.dp,
                                        end = 16.dp,
                                        top = 6.dp,
                                        bottom = 14.dp
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (isDark) MaterialTheme.colorScheme.surface else Color(0xFFFAF8F3),
                                    shadowElevation = if (isDark) 8.dp else 5.dp,
                                    border = androidx.compose.foundation.BorderStroke(
                                        width = 0.75.dp,
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.28f else 0.45f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {},
                                            onLongClick = { onHoldTrack(track) }
                                        )
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                                        stageRowContent()
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {},
                                        onLongClick = { onHoldTrack(track) }
                                    )
                                    .padding(
                                        start = railStartInset + 20.dp,
                                        end = 20.dp,
                                        top = if (heroAdaptive.isShortLandscape) 44.dp else 10.dp,
                                        bottom = if (heroAdaptive.isShortLandscape) 30.dp else if (showAtmosphericBackdrop) 30.dp else 16.dp
                                    ),
                                verticalArrangement = Arrangement.Center
                            ) {
                                stageRowContent()
                            }
                        }
                    }
                }

                // Stationary Header ("Recently played" + Profile icon) & bottom scroll cue in Short Landscape
                if (heroAdaptive.isShortLandscape) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(start = railStartInset + 14.dp, end = 14.dp, top = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = heroHeaderTitle,
                            fontFamily = fontRoles.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onOpenProfile() },
                            contentAlignment = Alignment.Center
                        ) {
                            VinylProfileAvatarContent(
                                profileAvatarUri = profileAvatarUri,
                                profileName = profileName,
                                fallbackFontSize = 14.sp,
                                fallbackIconSize = 18.dp
                            )
                        }
                    }
                    Text(
                        text = "↓ Scroll for Albums & Categories",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = railStartInset + 14.dp, bottom = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeEmptyCategorySection(title: String) {
    val emptyAdaptive = LocalVinylAdaptiveLayout.current
    Column(modifier = Modifier.padding(bottom = 22.dp)) {
        Text(
            text = title,
            fontFamily = LocalVinylFontRoles.current.title,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .then(if (emptyAdaptive.useNavRail) Modifier.widthIn(max = 460.dp).fillMaxWidth() else Modifier.fillMaxWidth())
                .padding(horizontal = 14.dp)
        ) {
            Text(
                text = "Play songs to update this category",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeTrackRowSection(
    title: String,
    tracks: List<TrackEntity>,
    isDark: Boolean,
    onSeeAllClick: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onTrackLongClick: (TrackEntity) -> Unit
) {
    val rowCtx = LocalContext.current
    Column(modifier = Modifier.padding(bottom = 22.dp)) {
        HomeSectionHeaderRow(title = title, onClick = onSeeAllClick)
        LazyRow(
            flingBehavior = rememberAppleFling(),
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(
                items = tracks,
                key = { _, t -> "${title}_${t.id}" },
                contentType = { _, _ -> "home_track" }
            ) { idx, track ->
                val songBridge = LocalSongBridgeController.current
                var cardBounds by remember(track.id) { mutableStateOf<Rect?>(null) }
                    val shelfCardWidth = homeUniformSleeveSizeDp()
                    Column(
                        modifier = Modifier
                            .width(shelfCardWidth)
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    songBridge?.prime(track.displaySleeveUri, cardBounds, VinylSleeveCornerRadius.value)
                                    onTrackClick(idx)
                                },
                                onLongClick = { onTrackLongClick(track) }
                            )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .onGloballyPositioned { coords ->
                                if (coords.isAttached) cardBounds = coords.boundsInRoot()
                            }
                            .floatingAlbumShadow(cornerRadius = VinylSleeveCornerRadius, isDark = isDark)
                            .clip(VinylSleeveShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(
                                width = 0.5.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f),
                                shape = VinylSleeveShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (track.displaySleeveUri.isNotBlank()) {
                            val rowReq = rememberVinylArtRequest(track.displaySleeveUri, VinylArtBucket.GRID_320)
                            AsyncImage(
                                model = rowReq,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = LocalVinylDynamicAccent.current)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeAlbumRowSection(
    title: String,
    albums: List<AlbumSummary>,
    isDark: Boolean,
    onSeeAllClick: () -> Unit,
    onAlbumClick: (AlbumSummary) -> Unit,
    onAlbumLongClick: (AlbumSummary) -> Unit
) {
    val rowCtx = LocalContext.current
    Column(modifier = Modifier.padding(bottom = 22.dp)) {
        HomeSectionHeaderRow(title = title, onClick = onSeeAllClick)
        LazyRow(
            flingBehavior = rememberAppleFling(),
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = albums,
                key = { "home_alb_${it.album}_${it.artist}" },
                contentType = { "home_album" }
            ) { album ->
                val uniformAlbumWidth = homeUniformSleeveSizeDp()
                Column(
                    modifier = Modifier
                        .width(uniformAlbumWidth)
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onAlbumClick(album) },
                            onLongClick = { onAlbumLongClick(album) }
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .floatingAlbumShadow(cornerRadius = VinylSleeveCornerRadius, isDark = isDark)
                            .clip(VinylSleeveShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(
                                width = 0.5.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f),
                                shape = VinylSleeveShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (album.sampleArtworkUri.isNotBlank()) {
                            val rowReq = rememberVinylArtRequest(album.sampleArtworkUri, VinylArtBucket.GRID_320, VinylArtBucket.THUMB_160)
                            AsyncImage(
                                model = rowReq,
                                contentDescription = album.album,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = LocalVinylDynamicAccent.current)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = album.album,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${album.artist} · ${album.trackCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HomePlaylistRowSection(
    title: String,
    playlists: List<PlaylistEntity>,
    isDark: Boolean,
    onSeeAllClick: () -> Unit,
    onPlaylistClick: (PlaylistEntity) -> Unit
) {
    val rowCtx = LocalContext.current
    Column(modifier = Modifier.padding(bottom = 22.dp)) {
        HomeSectionHeaderRow(title = title, onClick = onSeeAllClick)
        LazyRow(
            flingBehavior = rememberAppleFling(),
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = playlists,
                key = { "home_pl_${it.id}" },
                contentType = { "home_playlist" }
            ) { pl ->
                val uniformPlaylistWidth = homeUniformSleeveSizeDp()
                Column(
                    modifier = Modifier
                        .width(uniformPlaylistWidth)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onPlaylistClick(pl) }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .floatingAlbumShadow(cornerRadius = VinylSleeveCornerRadius, isDark = isDark)
                            .clip(VinylSleeveShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(
                                width = 0.5.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f),
                                shape = VinylSleeveShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (pl.customCoverUri.isNotBlank()) {
                            val plReq = remember(pl.customCoverUri) {
                                ImageRequest.Builder(rowCtx).data(pl.customCoverUri).size(300).crossfade(false).build()
                            }
                            AsyncImage(
                                model = plReq,
                                contentDescription = pl.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Default.QueueMusic, contentDescription = null, tint = LocalVinylDynamicAccent.current, modifier = Modifier.size(30.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = pl.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}


@Composable
private fun HomeSectionHeaderRow(
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            fontFamily = LocalVinylFontRoles.current.title,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = MaterialTheme.colorScheme.onBackground
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "See all $title",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeCategoryFullView(
    category: HomeCategory,
    allTracks: List<TrackEntity>,
    habitRankedTracks: List<TrackEntity>,
    recentlyAdded: List<TrackEntity>,
    favourites: List<TrackEntity>,
    albums: List<AlbumSummary>,
    isDark: Boolean,
    onBack: () -> Unit,
    onOpenAlbum: (AlbumSummary) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onHoldTracks: (String, List<TrackEntity>) -> Unit
) {
    val ctx = LocalContext.current
    // 0 = Sleeve Grid, 1 = List, 2 = 3D Crate
    var albumViewModeIdx by rememberSaveable { mutableStateOf(0) }
    val crateListState = rememberLazyListState()
    val albumCrateItems = remember(albums, allTracks) {
        albums.map { alb ->
            val subset = allTracks.filter { it.album == alb.album }
            val sample = subset.firstOrNull()
            val durMs = subset.sumOf { it.durationMs }
            val mins = (durMs / 60_000L).coerceAtLeast(1L)
            CrateRecordItem(
                id = "home_alb_${alb.album}",
                title = alb.album,
                subtitle = "${alb.artist} · ${alb.trackCount} ${if (alb.trackCount == 1) "song" else "songs"}",
                artworkUri = alb.sampleArtworkUri.ifBlank { sample?.displaySleeveUri.orEmpty() },
                year = sample?.year?.takeIf { it > 0 }?.toString().orEmpty(),
                albumOrCollection = "${alb.trackCount} ${if (alb.trackCount == 1) "Track" else "Tracks"}",
                audioQuality = sample?.codec?.takeIf { it.isNotBlank() } ?: "LOSSLESS",
                durationLabel = "$mins min",
                badgeText = "ALBUM",
                primaryActionLabel = "Open Album",
                secondaryActionLabel = "Play Album"
            )
        }
    }
    if (category != HomeCategory.ALBUMS) {
        val baseTracks = when (category) {
            HomeCategory.MOST_PLAYED -> habitRankedTracks
            HomeCategory.RECENTLY_ADDED -> recentlyAdded
            HomeCategory.FAVOURITES -> favourites
            else -> allTracks
        }
        // 0 = Newest to Oldest, 1 = Oldest to Newest, 2 = A–Z
        var sortMode by rememberSaveable(category.name) { mutableStateOf(0) }
        // 0 = List, 1 = Grid (2-col), 2 = Grid (3-col), 3 = Art-Tile Wall
        var viewMode by rememberSaveable(category.name) { mutableStateOf(0) }
        var searchExpanded by remember { mutableStateOf(false) }
        var searchQuery by remember { mutableStateOf("") }
        var showOptionsMenu by remember { mutableStateOf(false) }
        var optionsAnchorBounds by remember { mutableStateOf<Rect?>(null) }
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val headerTopPad = statusBarTop + 114.dp
        val accent = LocalVinylDynamicAccent.current

        val displayedTracks = remember(baseTracks, sortMode, searchQuery) {
            val filtered = if (searchQuery.isBlank()) baseTracks else {
                val q = searchQuery.trim().lowercase()
                baseTracks.filter {
                    it.title.lowercase().contains(q) ||
                        it.artist.lowercase().contains(q) ||
                        it.album.lowercase().contains(q)
                }
            }
            when (sortMode) {
                1 -> filtered.sortedBy { it.dateAdded }
                2 -> filtered.sortedBy { it.title.lowercase() }
                else -> filtered.sortedByDescending { it.dateAdded }
            }
        }
        val sortShort = when (sortMode) {
            1 -> "Oldest"
            2 -> "A–Z"
            else -> "Newest"
        }
        val leftSummary = "${displayedTracks.size} ${if (displayedTracks.size == 1) "song" else "songs"} · $sortShort"
        val listState = rememberLazyListState()
        val gridState = rememberLazyGridState()
        val songBridge = LocalSongBridgeController.current

        RevampGlassBackdropHost(
            modifier = Modifier.fillMaxSize(),
            backdropContent = {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (viewMode == 0) {
                        LazyColumn(
                            state = listState,
                            flingBehavior = rememberAppleFling(),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = headerTopPad, bottom = 165.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .appleBouncyOverscroll()
                        ) {
                            itemsIndexed(displayedTracks, key = { _, t -> "rev_list_${category.name}_${t.id}" }) { idx, track ->
                                var artBounds by remember(track.id) { mutableStateOf<Rect?>(null) }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .combinedClickable(
                                            onClick = {
                                                songBridge?.prime(track.displaySleeveUri, artBounds, VinylSleeveCornerRadius.value)
                                                onPlayTracks(displayedTracks, idx)
                                            },
                                            onLongClick = { onHoldTracks(track.title, listOf(track)) }
                                        )
                                        .padding(vertical = 6.dp, horizontal = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .onGloballyPositioned { coords ->
                                                if (coords.isAttached) artBounds = coords.boundsInRoot()
                                            }
                                            .clip(VinylSleeveShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (track.displaySleeveUri.isNotBlank()) {
                                            val req = rememberVinylArtRequest(track.displaySleeveUri, VinylArtBucket.THUMB_160)
                                            AsyncImage(
                                                model = req,
                                                contentDescription = track.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = track.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        if (displayedTracks.size > 6) {
                            MinimalDotScrollbar(
                                listState = listState,
                                itemCount = displayedTracks.size,
                                labelForIndex = if (sortMode == 2) { idx ->
                                    val ch = displayedTracks.getOrNull(idx)?.title?.trim()?.firstOrNull()?.uppercaseChar()
                                    if (ch != null && ch in 'A'..'Z') ch.toString() else "#"
                                } else null,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(top = headerTopPad + 8.dp, bottom = 148.dp, end = 4.dp)
                            )
                        }
                    } else {
                        val cols = if (viewMode == 1) 2 else 3
                        val isArtWall = viewMode == 3
                        val hPad = if (isArtWall) 1.dp else 14.dp
                        val gap = if (isArtWall) 1.dp else 10.dp
                        val corner = if (isArtWall) 0.dp else VinylSleeveCornerRadius
                        LazyVerticalGrid(
                            state = gridState,
                            flingBehavior = rememberAppleFling(),
                            columns = GridCells.Fixed(cols),
                            contentPadding = PaddingValues(start = hPad, end = hPad, top = headerTopPad, bottom = 165.dp),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                            verticalArrangement = Arrangement.spacedBy(if (isArtWall) 1.dp else 12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .appleBouncyOverscroll()
                        ) {
                            itemsIndexed(displayedTracks, key = { _, t -> "rev_grid_${category.name}_${t.id}" }) { idx, track ->
                                var artBounds by remember(track.id) { mutableStateOf<Rect?>(null) }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(corner))
                                        .combinedClickable(
                                            onClick = {
                                                songBridge?.prime(track.displaySleeveUri, artBounds, corner.value)
                                                onPlayTracks(displayedTracks, idx)
                                            },
                                            onLongClick = { onHoldTracks(track.title, listOf(track)) }
                                        )
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .onGloballyPositioned { coords ->
                                                if (coords.isAttached) artBounds = coords.boundsInRoot()
                                            }
                                            .clip(RoundedCornerShape(corner))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (track.displaySleeveUri.isNotBlank()) {
                                            val req = rememberVinylArtRequest(track.displaySleeveUri, VinylArtBucket.GRID_320, VinylArtBucket.THUMB_160)
                                            AsyncImage(
                                                model = req,
                                                contentDescription = track.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
                                        }
                                    }
                                    if (!isArtWall) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = track.title,
                                            style = if (cols >= 3) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = track.artist,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        if (displayedTracks.size > 6) {
                            MinimalDotScrollbar(
                                gridState = gridState,
                                itemCount = displayedTracks.size,
                                columns = cols,
                                labelForIndex = if (sortMode == 2) { idx ->
                                    val ch = displayedTracks.getOrNull(idx)?.title?.trim()?.firstOrNull()?.uppercaseChar()
                                    if (ch != null && ch in 'A'..'Z') ch.toString() else "#"
                                } else null,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(top = headerTopPad + 8.dp, bottom = 148.dp, end = 4.dp)
                            )
                        }
                    }
                }
            },
            overlayContent = {
                RevampSectionTopChrome(
                    title = category.title,
                    onBack = {
                        if (searchExpanded) {
                            searchExpanded = false
                            searchQuery = ""
                        } else {
                            onBack()
                        }
                    },
                    showSearch = true,
                    searchExpanded = searchExpanded,
                    searchQuery = searchQuery,
                    searchPlaceholder = "Find in ${category.title}...",
                    onExpandSearch = { searchExpanded = true },
                    onCollapseSearch = {
                        searchExpanded = false
                        searchQuery = ""
                    },
                    onQueryChange = { searchQuery = it },
                    showActionRow = true,
                    showPlayShuffle = true,
                    leftPillText = leftSummary,
                    hasTracks = displayedTracks.isNotEmpty(),
                    onPlayAll = { if (displayedTracks.isNotEmpty()) onPlayTracks(displayedTracks, 0) },
                    onShuffleAll = { if (displayedTracks.isNotEmpty()) onPlayTracks(displayedTracks.shuffled(), 0) },
                    showMoreButton = true,
                    onMoreClick = { showOptionsMenu = true },
                    onMoreAnchorPositioned = { optionsAnchorBounds = it },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .zIndex(4f)
                        .statusBarsPadding()
                        .padding(top = 6.dp)
                )

                QuietGlassDropdownPanel(
                    expanded = showOptionsMenu,
                    anchorBounds = optionsAnchorBounds,
                    onDismissRequest = { showOptionsMenu = false },
                    menuWidth = 224.dp,
                    alignEnd = false
                ) {
                    Text(
                        text = "VIEW",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                    listOf(
                        0 to "List",
                        1 to "Grid (2 Columns)",
                        2 to "Grid (3 Columns)",
                        3 to "Art-Tile Wall"
                    ).forEach { (id, label) ->
                        val selected = viewMode == id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewMode = id
                                    showOptionsMenu = false
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) accent else MaterialTheme.colorScheme.onSurface
                            )
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "SORT BY",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                    listOf(
                        0 to "Newest to Oldest",
                        1 to "Oldest to Newest",
                        2 to "A–Z (Title)"
                    ).forEach { (id, label) ->
                        val selected = sortMode == id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    sortMode = id
                                    showOptionsMenu = false
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) accent else MaterialTheme.colorScheme.onSurface
                            )
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        )
        return
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VinylBackButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 6.dp, end = 10.dp)
                    )
                    Text(
                        text = category.title,
                        fontFamily = LocalVinylFontRoles.current.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                if (category == HomeCategory.ALBUMS) {
                    Surface(
                        onClick = { albumViewModeIdx = (albumViewModeIdx + 1) % 3 },
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = when (albumViewModeIdx) {
                                    1 -> Icons.AutoMirrored.Filled.FormatListBulleted
                                    2 -> Icons.Default.ViewCarousel
                                    else -> Icons.Default.GridView
                                },
                                contentDescription = "Switch album view",
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when (albumViewModeIdx) {
                                    1 -> "List"
                                    2 -> "Crate"
                                    else -> "Grid"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            }

            if (category == HomeCategory.ALBUMS) {
                AnimatedContent(
                    targetState = albumViewModeIdx,
                    transitionSpec = {
                        val enterScale = if (targetState > initialState) 0.95f else 1.035f
                        (fadeIn(tween(240, delayMillis = 120, easing = FastOutSlowInEasing)) +
                            scaleIn(initialScale = enterScale, animationSpec = Motion.viewModeSpring()))
                            .togetherWith(fadeOut(tween(120, easing = FastOutSlowInEasing)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "homeAlbumsViewMorph",
                    modifier = Modifier.fillMaxSize()
                ) { targetAlbumMode ->
                if (targetAlbumMode == 2) {
                    VinylCrateView(
                        items = albumCrateItems,
                        listState = crateListState,
                        activeItemId = null,
                        reducedMotion = false,
                        showAlphabetBubble = true,
                        onPlayItem = { idx ->
                            val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                            onOpenAlbum(alb)
                        },
                        onOpenItemTracks = { idx ->
                            val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                            onOpenAlbum(alb)
                        },
                        onAddToPlaylist = { idx ->
                            val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                            val subset = allTracks.filter { it.album == alb.album }
                            if (subset.isNotEmpty()) onHoldTracks(alb.album, subset)
                        },
                        onPlayNext = { idx ->
                            val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                            val subset = allTracks.filter { it.album == alb.album }
                            if (subset.isNotEmpty()) onHoldTracks(alb.album, subset)
                        },
                        onAddToQueue = { idx ->
                            val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                            val subset = allTracks.filter { it.album == alb.album }
                            if (subset.isNotEmpty()) onHoldTracks(alb.album, subset)
                        },
                        onLongPressItem = { idx ->
                            val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                            val subset = allTracks.filter { it.album == alb.album }
                            if (subset.isNotEmpty()) onHoldTracks(alb.album, subset)
                        },
                        onSpotlightProgressChanged = {}
                    )
                } else if (targetAlbumMode == 1) {
                    LazyColumn(
                        flingBehavior = rememberAppleFling(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 165.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(albums, key = { idx, it -> "full_alb_list_${idx}_${it.album}_${it.artist}" }) { idx, album ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .vinylViewWaveIn(idx, targetAlbumMode)
                                    .clip(RoundedCornerShape(12.dp))
                                    .combinedClickable(
                                        onClick = { onOpenAlbum(album) },
                                        onLongClick = {
                                            val subset = allTracks.filter { it.album == album.album }
                                            if (subset.isNotEmpty()) onHoldTracks(album.album, subset)
                                        }
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(VinylSleeveShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(
                                            width = 0.5.dp,
                                            color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f),
                                            shape = VinylSleeveShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (album.sampleArtworkUri.isNotBlank()) {
                                        AsyncImage(
                                            model = rememberVinylArtRequest(album.sampleArtworkUri, VinylArtBucket.THUMB_160),
                                            contentDescription = album.album,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = LocalVinylDynamicAccent.current)
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = album.album,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${album.artist} · ${album.trackCount} ${if (album.trackCount == 1) "song" else "songs"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                LazyVerticalGrid(
                    flingBehavior = rememberAppleFling(),
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 165.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(albums, key = { idx, it -> "full_alb_${idx}_${it.album}_${it.artist}" }) { idx, album ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .vinylViewWaveIn(idx, targetAlbumMode)
                                .combinedClickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onOpenAlbum(album) },
                                    onLongClick = {
                                        val subset = allTracks.filter { it.album == album.album }
                                        if (subset.isNotEmpty()) onHoldTracks(album.album, subset)
                                    }
                                )
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .floatingAlbumShadow(cornerRadius = VinylSleeveCornerRadius, isDark = isDark)
                                    .clip(VinylSleeveShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .border(
                                        width = 0.5.dp,
                                        color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f),
                                        shape = VinylSleeveShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (album.sampleArtworkUri.isNotBlank()) {
                                    val req = rememberVinylArtRequest(album.sampleArtworkUri, VinylArtBucket.GRID_320, VinylArtBucket.THUMB_160)
                                    AsyncImage(
                                        model = req,
                                        contentDescription = album.album,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = LocalVinylDynamicAccent.current)
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = album.album,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${album.artist} · ${album.trackCount}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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


private sealed interface HomeNavRoute {
    data object Main : HomeNavRoute
    data class Category(val category: HomeCategory) : HomeNavRoute
    data class Album(val album: AlbumSummary, val fromCategory: HomeCategory? = null) : HomeNavRoute
}
