package com.vinchord.player.ui.components

import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.theme.VinylSleeveShape
import com.vinchord.player.ui.theme.VinylSleeveCornerRadius
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.LocalVinylRailStartInset
import com.vinchord.player.ui.theme.floatingAlbumShadow
import androidx.compose.runtime.LaunchedEffect
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Uniform Album Detail view used identically across Home, Library, Search, and Cloud.
 * - Keeps VinChord's core theme backdrop (Ivory White / Dark / AMOLED — no ambient art gradient).
 * - Displays clean sleeve cover art (no vinyl disc peeking out).
 * - Always renders the full tracklist even when the album has only 1 track.
 * - Includes a built-in List <-> Sleeve Card display toggle for the album's tracks.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UnifiedAlbumDetailScreen(
    albumTitle: String,
    artistName: String,
    artworkUri: String,
    tracks: List<TrackEntity>,
    currentTrackId: Long? = null,
    yearLabel: String? = null,
    isCloudAlbum: Boolean = false,
    onBack: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onShuffleTracks: (List<TrackEntity>) -> Unit = { list ->
        if (list.isNotEmpty()) onPlayTracks(list.shuffled(), 0)
    },
    onToggleFavouriteAlbum: ((List<TrackEntity>) -> Unit)? = null,
    onDownloadAlbum: ((List<TrackEntity>) -> Unit)? = null,
    onAddAlbumToQueue: ((List<TrackEntity>) -> Unit)? = null,
    onHoldTrack: (TrackEntity) -> Unit = {},
    onHoldAlbum: (String, List<TrackEntity>) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val accent = LocalVinylDynamicAccent.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val railStartInset = LocalVinylRailStartInset.current

    LaunchedEffect(artworkUri) {
        if (artworkUri.isNotBlank()) {
            prefetchVinylArt(context, listOf(artworkUri), VinylArtBucket.HERO_720)
        }
    }

    val orderedTracks = remember(tracks) {
        tracks.sortedWith(
            compareBy<TrackEntity> { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                .thenBy { it.title.lowercase() }
        )
    }
    val allFav = remember(orderedTracks) {
        orderedTracks.isNotEmpty() && orderedTracks.all { it.isFavourite }
    }
    val resolvedYear = remember(yearLabel, orderedTracks) {
        yearLabel?.takeIf { it.isNotBlank() }
            ?: orderedTracks.firstOrNull { it.year > 0 }?.year?.toString()
    }
    val totalDurationLabel = remember(orderedTracks) {
        val totalSec = (orderedTracks.sumOf { it.durationMs } / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        if (mins >= 60L) "${mins / 60L}h ${mins % 60L}m" else "${mins.coerceAtLeast(1L)} min"
    }
    val metaLine = remember(resolvedYear, orderedTracks.size, totalDurationLabel) {
        buildList {
            add(if (orderedTracks.size == 1) "Single" else "Album")
            if (!resolvedYear.isNullOrBlank()) add(resolvedYear)
            add("${orderedTracks.size} ${if (orderedTracks.size == 1) "song" else "songs"}")
            add(totalDurationLabel)
        }.joinToString(" · ")
    }

    val pillSurface = if (isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f)
    val pillBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)

    val albumView = LocalView.current
    DisposableEffect(isDark) {
        val activity = generateSequence(albumView.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()
        val window = activity?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, albumView).isAppearanceLightStatusBars = !isDark
        }
        onDispose {}
    }

    val surfaceBg = MaterialTheme.colorScheme.background
    Surface(
        color = surfaceBg,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        RevampGlassBackdropHost(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = railStartInset),
            backdropContent = {
            LazyColumn(
                flingBehavior = rememberAppleFling(),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 0.dp, bottom = 165.dp)
            ) {
                // Full-bleed Album Cover directly underneath the floating Album Name pill
                item(key = "album_hero") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(390.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (artworkUri.isNotBlank()) {
                                AsyncImage(
                                    model = rememberVinylArtRequest(artworkUri, VinylArtBucket.HERO_720, VinylArtBucket.GRID_320),
                                    contentDescription = albumTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp)
                                        .align(Alignment.TopCenter)
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color.Black.copy(alpha = 0.50f),
                                                0.55f to Color.Black.copy(alpha = 0.18f),
                                                1.0f to Color.Transparent
                                            )
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.52f to Color.Transparent,
                                                0.78f to surfaceBg.copy(alpha = 0.72f),
                                                0.93f to surfaceBg.copy(alpha = 0.96f),
                                                1.0f to surfaceBg
                                            )
                                        )
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(72.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                        Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = albumTitle.ifBlank { "Unknown Album" },
                        fontFamily = LocalVinylFontRoles.current.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        lineHeight = 29.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (artworkUri.isNotBlank()) {
                                AsyncImage(
                                    model = rememberVinylArtRequest(artworkUri, VinylArtBucket.THUMB_160),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        Text(
                            text = artistName.ifBlank { "Unknown Artist" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Primary Play + Shuffle pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            onClick = { if (orderedTracks.isNotEmpty()) onPlayTracks(orderedTracks, 0) },
                            shape = RoundedCornerShape(14.dp),
                            color = pillSurface,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .border(0.75.dp, pillBorder, RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Play",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent
                                )
                            }
                        }

                        Surface(
                            onClick = { if (orderedTracks.isNotEmpty()) onShuffleTracks(orderedTracks) },
                            shape = RoundedCornerShape(14.dp),
                            color = pillSurface,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .border(0.75.dp, pillBorder, RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shuffle,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Shuffle",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent
                                )
                            }
                        }
                    }
                        }
                    }
                }

            if (orderedTracks.isEmpty()) {
                item(key = "album_empty") {
                    Text(
                        text = "No tracks found in this album.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp)
                    )
                }
            } else {
                // Clean Tracklist (always shown, even for 1-song albums) (matching Haunted reference: track number / play indicator, title, artist, duration, overflow)
                itemsIndexed(orderedTracks, key = { _, t -> "alb_track_${t.id}_${t.contentUri}" }) { idx, track ->
                    val isPlaying = currentTrackId != null && track.id == currentTrackId
                    val displayNumber = if (track.trackNumber > 0) track.trackNumber else idx + 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClick = { onPlayTracks(orderedTracks, idx) },
                                onLongClick = { onHoldTrack(track) }
                            )
                            .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.width(30.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isPlaying) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Playing",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text(
                                    text = displayNumber.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isPlaying) accent else MaterialTheme.colorScheme.onBackground,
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
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = formatAlbumTrackDuration(track.durationMs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = { onHoldTrack(track) },
                            modifier = Modifier.size(36.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Track options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            }

            },
            overlayContent = {
            // Pure floating transparent header: [<] Back · Compact [Album Name] pill · [⋯] Album Options
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .zIndex(4f)
                    .statusBarsPadding()
                    .padding(top = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)
                ) {
                    VinylBackButton(
                        onClick = onBack,
                        size = 42.dp,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                    QuietGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 5.dp,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(min = 142.dp, max = 212.dp)
                            .height(42.dp)
                    ) {
                        Text(
                            text = albumTitle.ifBlank { "Unknown Album" },
                            fontFamily = LocalVinylFontRoles.current.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )
                    }
                    VinylTopBarCircleButton(
                        onClick = { onHoldAlbum(albumTitle, orderedTracks) },
                        icon = Icons.Default.MoreHoriz,
                        contentDescription = "More album options",
                        size = 42.dp,
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                }
            }
            }
        )
    }
}

private fun formatAlbumTrackDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "$mins:${secs.toString().padStart(2, '0')}"
}
