package com.vinchord.player.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.ui.components.EditorialHeroScrollContainer
import com.vinchord.player.ui.components.QuietGlassSurface
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.VinylPageHeaderSpec
import com.vinchord.player.ui.components.rememberAppleFling
import com.vinchord.player.ui.components.appleBouncyOverscroll
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.VinylSleeveCornerRadius
import com.vinchord.player.ui.theme.VinylSleeveShape
import com.vinchord.player.ui.theme.floatingAlbumShadow
import com.vinchord.player.ui.theme.readableAccentOn
import com.vinchord.player.ui.theme.readableAccentOnGlass
import com.vinchord.player.ui.theme.tactileIconBounce

private enum class ArtistAlbumSortMode {
    RELEASE_YEAR,
    NAME
}

private data class ArtistLocalAlbumGroup(
    val albumName: String,
    val tracks: List<TrackEntity>,
    val artworkUri: String,
    val releaseYear: Int,
    val latestAdded: Long
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArtistLandingPageScrollView(
    artistKey: String,
    songs: List<TrackEntity>,
    currentTrackId: Long?,
    isPlaying: Boolean,
    headerContent: @Composable () -> Unit,
    heroBackdropUri: String = "",
    heroDisplayName: String = artistKey,
    overlayTopChrome: (@Composable BoxScope.() -> Unit)? = null,
    onPlaySongs: (List<TrackEntity>, Int) -> Unit,
    onHoldTrack: (TrackEntity) -> Unit,
    onSeeMoreSongs: () -> Unit,
    onOpenAlbum: (String, List<TrackEntity>) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    val isGlassmorphism = LocalGlassSurfaceStyle.current != GlassSurfaceStyle.MATERIAL
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val readableAccent = if (isGlassmorphism) {
        accent.readableAccentOnGlass(isDarkSurface = isDark)
    } else {
        accent.readableAccentOn(MaterialTheme.colorScheme.background)
    }
    val adaptive = LocalVinylAdaptiveLayout.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp

    var albumSortMode by remember(artistKey) { mutableStateOf(ArtistAlbumSortMode.RELEASE_YEAR) }

    // Group songs into columns of 5, up to 5 columns (25 songs max in carousel)
    val songColumns = remember(songs) {
        songs.take(25).chunked(5)
    }
    val hasMoreThan25Songs = songs.size > 25

    // Derive artist's local albums from library tracks
    val rawAlbums = remember(songs) {
        songs
            .groupBy { it.album.trim().ifBlank { "Single" } }
            .map { (albumName, albumTracks) ->
                val bestYear = albumTracks.maxOfOrNull { it.year } ?: 0
                val latestAdded = albumTracks.maxOfOrNull { it.dateAdded } ?: 0L
                val art = albumTracks.firstOrNull { it.displaySleeveUri.isNotBlank() }?.displaySleeveUri.orEmpty()
                ArtistLocalAlbumGroup(
                    albumName = albumName,
                    tracks = albumTracks.sortedWith(compareBy<TrackEntity> { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title.lowercase() }),
                    artworkUri = art,
                    releaseYear = bestYear,
                    latestAdded = latestAdded
                )
            }
    }

    val sortedAlbums = remember(rawAlbums, albumSortMode) {
        when (albumSortMode) {
            ArtistAlbumSortMode.RELEASE_YEAR -> rawAlbums.sortedWith(
                compareByDescending<ArtistLocalAlbumGroup> { it.releaseYear }
                    .thenByDescending { it.latestAdded }
                    .thenBy { it.albumName.lowercase() }
            )
            ArtistAlbumSortMode.NAME -> rawAlbums.sortedBy { it.albumName.lowercase() }
        }
    }

    val latestRelease = remember(rawAlbums) {
        rawAlbums.sortedWith(
            compareByDescending<ArtistLocalAlbumGroup> { it.releaseYear }
                .thenByDescending { it.latestAdded }
        ).firstOrNull()
    }

    val artistListState = rememberLazyListState()
    val surfaceBg = MaterialTheme.colorScheme.background
    EditorialHeroScrollContainer(
        listState = artistListState,
        heroArtworkUri = heroBackdropUri,
        heroContentDescription = heroDisplayName,
        heroAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize(),
        heroFallbackContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.20f),
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                surfaceBg
                            )
                        )
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                val initials = heroDisplayName
                    .split(" ", "-", "&", ",")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.first().uppercase() }
                    .ifBlank { heroDisplayName.take(2).uppercase() }
                Text(
                    text = initials,
                    fontFamily = LocalVinylFontRoles.current.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 84.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f),
                    modifier = Modifier.padding(top = 138.dp)
                )
            }
        },
        overlayTopChrome = {
            overlayTopChrome?.invoke(this)
        },
        scrollingContent = {
    LazyColumn(
        state = artistListState,
        flingBehavior = rememberAppleFling(),
        contentPadding = PaddingValues(bottom = if (adaptive.useNavRail) 128.dp else 172.dp),
        modifier = Modifier
            .fillMaxSize()
            .appleBouncyOverscroll()
    ) {
        item(key = "artist_hero_header") {
            headerContent()
        }

        // 1. SONGS SECTION — 5 songs per column, side-by-side up to 5 columns (25 songs), + "See More" pill only if > 25
        if (songs.isNotEmpty()) {
            item(key = "artist_songs_header") {
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Songs",
                        fontFamily = LocalVinylFontRoles.current.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (hasMoreThan25Songs) {
                        ArtistTactilePillButton(
                            label = "See More",
                            isGlassmorphism = isGlassmorphism,
                            accentColor = readableAccent,
                            onClick = onSeeMoreSongs
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            item(key = "artist_songs_columns") {
                val columnWidthDp = if (songColumns.size <= 1) {
                    (screenWidthDp - 40).coerceAtLeast(260).dp
                } else {
                    (screenWidthDp * 0.84f).coerceIn(272f, 360f).dp
                }

                LazyRow(
                    flingBehavior = rememberAppleFling(),
                    contentPadding = PaddingValues(horizontal = VinylPageHeaderSpec.HorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(songColumns.size, key = { colIdx -> "artist_song_col_$colIdx" }) { colIdx ->
                        val columnTracks = songColumns[colIdx]
                        Column(
                            modifier = Modifier.width(columnWidthDp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            columnTracks.forEachIndexed { rowIdx, track ->
                                val globalIdx = colIdx * 5 + rowIdx
                                val isCurrent = track.id == currentTrackId
                                ArtistCompactSongRow(
                                    track = track,
                                    isCurrent = isCurrent,
                                    isPlaying = isCurrent && isPlaying,
                                    accentColor = readableAccent,
                                    isDark = isDark,
                                    onClick = { onPlaySongs(songs, globalIdx) },
                                    onLongClick = { onHoldTrack(track) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. ALBUMS SECTION — belonging to this artist + circular Frosted Glass / Glassmorphism Up/Down sort toggle
        if (sortedAlbums.isNotEmpty()) {
            item(key = "artist_albums_header") {
                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Albums",
                        fontFamily = LocalVinylFontRoles.current.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (albumSortMode == ArtistAlbumSortMode.RELEASE_YEAR) "Year" else "Name",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        ArtistCircularSortButton(
                            isGlassmorphism = isGlassmorphism,
                            contentDescription = "Sort albums by name or release year",
                            onClick = {
                                albumSortMode = if (albumSortMode == ArtistAlbumSortMode.RELEASE_YEAR) {
                                    ArtistAlbumSortMode.NAME
                                } else {
                                    ArtistAlbumSortMode.RELEASE_YEAR
                                }
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            item(key = "artist_albums_shelf") {
                LazyRow(
                    flingBehavior = rememberAppleFling(),
                    contentPadding = PaddingValues(horizontal = VinylPageHeaderSpec.HorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(sortedAlbums, key = { "artist_album_${it.albumName}" }) { album ->
                        Column(
                            modifier = Modifier
                                .width(142.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenAlbum(album.albumName, album.tracks) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(142.dp)
                                    .floatingAlbumShadow(
                                        cornerRadius = VinylSleeveCornerRadius,
                                        isDark = isDark,
                                        elevationScale = 0.72f
                                    )
                                    .clip(VinylSleeveShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                if (album.artworkUri.isNotBlank()) {
                                    AsyncImage(
                                        model = rememberVinylArtRequest(album.artworkUri, VinylArtBucket.GRID_320),
                                        contentDescription = album.albumName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(7.dp))
                            Text(
                                text = album.albumName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            val meta = buildString {
                                if (album.releaseYear > 0) {
                                    append(album.releaseYear)
                                    append(" · ")
                                }
                                append("${album.tracks.size} ${if (album.tracks.size == 1) "track" else "tracks"}")
                            }
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 3. LATEST RELEASE SECTION — latest release of this artist present in the user's library
        if (latestRelease != null) {
            item(key = "artist_latest_release") {
                Spacer(modifier = Modifier.height(26.dp))
                Text(
                    text = "Latest Release",
                    fontFamily = LocalVinylFontRoles.current.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)
                )
                Spacer(modifier = Modifier.height(12.dp))

                val cardInteraction = remember { MutableInteractionSource() }
                val cardPressed by cardInteraction.collectIsPressedAsState()
                val playInteraction = remember { MutableInteractionSource() }
                val playPressed by playInteraction.collectIsPressedAsState()

                val cardContent: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(86.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (latestRelease.artworkUri.isNotBlank()) {
                                AsyncImage(
                                    model = rememberVinylArtRequest(latestRelease.artworkUri, VinylArtBucket.GRID_320),
                                    contentDescription = latestRelease.albumName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            val badge = if (latestRelease.releaseYear > 0) {
                                "${latestRelease.releaseYear} · ${if (latestRelease.tracks.size == 1) "Single" else "${latestRelease.tracks.size} Tracks"}"
                            } else {
                                if (latestRelease.tracks.size == 1) "Single" else "${latestRelease.tracks.size} Tracks"
                            }
                            Text(
                                text = badge.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = readableAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = latestRelease.albumName,
                                fontFamily = LocalVinylFontRoles.current.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            latestRelease.tracks.firstOrNull()?.let { sample ->
                                if (sample.title.isNotBlank() && !sample.title.equals(latestRelease.albumName, ignoreCase = true)) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = sample.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = { onPlaySongs(latestRelease.tracks, 0) },
                            interactionSource = playInteraction,
                            shape = CircleShape,
                            color = accent.copy(alpha = 0.16f),
                            modifier = Modifier
                                .size(42.dp)
                                .tactileIconBounce(pressed = playPressed, pressScale = 0.88f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Play latest release",
                                    tint = readableAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                if (isGlassmorphism) {
                    QuietGlassSurface(
                        shape = RoundedCornerShape(18.dp),
                        shadowElevation = 3.dp,
                        borderWidth = 0.85.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)
                            .tactileIconBounce(pressed = cardPressed, pressScale = 0.98f)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(
                                interactionSource = cardInteraction,
                                indication = LocalIndication.current,
                                onClick = { onOpenAlbum(latestRelease.albumName, latestRelease.tracks) }
                            )
                    ) {
                        cardContent()
                    }
                } else {
                    Surface(
                        onClick = { onOpenAlbum(latestRelease.albumName, latestRelease.tracks) },
                        interactionSource = cardInteraction,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)
                            .tactileIconBounce(pressed = cardPressed, pressScale = 0.98f)
                    ) {
                        cardContent()
                    }
                }
            }
        }
    }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistCompactSongRow(
    track: TrackEntity,
    isCurrent: Boolean,
    isPlaying: Boolean,
    accentColor: androidx.compose.ui.graphics.Color,
    isDark: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .floatingAlbumShadow(
                    cornerRadius = 8.dp,
                    isDark = isDark,
                    elevationScale = 0.5f
                )
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (track.displaySleeveUri.isNotBlank()) {
                AsyncImage(
                    model = rememberVinylArtRequest(track.displaySleeveUri, VinylArtBucket.THUMB_160),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrent) accentColor else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = buildString {
                if (track.album.isNotBlank()) append(track.album)
                if (track.durationMs > 0L) {
                    if (isNotEmpty()) append(" · ")
                    val totalSec = track.durationMs / 1000L
                    append("${totalSec / 60}:${"%02d".format(totalSec % 60)}")
                }
            }
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ArtistTactilePillButton(
    label: String,
    isGlassmorphism: Boolean,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    if (isGlassmorphism) {
        QuietGlassSurface(
            shape = RoundedCornerShape(999.dp),
            shadowElevation = 2.dp,
            borderWidth = 0.85.dp,
            contentColor = accentColor,
            modifier = Modifier
                .height(32.dp)
                .tactileIconBounce(pressed = pressed, pressScale = 0.92f)
                .clip(RoundedCornerShape(999.dp))
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    onClick = onClick
                )
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor
                )
            }
        }
    } else {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .height(32.dp)
                .tactileIconBounce(pressed = pressed, pressScale = 0.92f)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor
                )
            }
        }
    }
}

@Composable
private fun ArtistCircularSortButton(
    isGlassmorphism: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    if (isGlassmorphism) {
        QuietGlassSurface(
            shape = CircleShape,
            shadowElevation = 3.dp,
            borderWidth = 0.85.dp,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .size(36.dp)
                .tactileIconBounce(pressed = pressed, pressScale = 0.88f)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    onClick = onClick
                )
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = Icons.Default.SwapVert,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    } else {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .size(36.dp)
                .tactileIconBounce(pressed = pressed, pressScale = 0.88f)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = Icons.Default.SwapVert,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
