package com.vinchord.player.ui.library

import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.theme.VinylSleeveShape
import com.vinchord.player.ui.components.ToggleSquashSwitch
import com.vinchord.player.ui.components.appleBouncyOverscroll
import com.vinchord.player.ui.components.rememberAppleFling
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import java.util.Locale
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.lazy.LazyRow
import android.net.Uri
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.contrastInkOnFill
import com.vinchord.player.ui.theme.readableAccentOn
import java.io.File

/**
 * Phase B — Directory-Grouped Library Search Results:
 * Displays every matching track grouped cleanly underneath its parent directory path header.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryDirectorySearchResults(
    query: String,
    allTracks: List<TrackEntity>,
    bottomPaddingDp: androidx.compose.ui.unit.Dp,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onHoldTrack: (TrackEntity) -> Unit,
    topPaddingDp: androidx.compose.ui.unit.Dp = 8.dp,
    currentTrackId: Long? = null,
    isPlaying: Boolean = false
) {
    val accent = LocalVinylDynamicAccent.current
    val grouped = remember(query, allTracks) {
        val q = query.trim().lowercase()
        if (q.isBlank()) emptyList()
        else {
            val hits = allTracks.filter { t ->
                t.title.lowercase().contains(q) ||
                    t.artist.lowercase().contains(q) ||
                    t.album.lowercase().contains(q) ||
                    t.folderPath.lowercase().contains(q) ||
                    t.filePath.lowercase().contains(q)
            }
            hits.groupBy { track ->
                val parentDir = track.folderPath.ifBlank {
                    runCatching { File(track.filePath).parent }.getOrNull().orEmpty()
                }.ifBlank { "Device Storage" }
                parentDir
            }.entries.sortedBy { it.key.lowercase() }
        }
    }

    if (grouped.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No songs or folders matching \"$query\"",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        flingBehavior = rememberAppleFling(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = topPaddingDp, bottom = bottomPaddingDp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxSize()
            .appleBouncyOverscroll()
    ) {
        grouped.forEach { (directoryPath, tracksInDir) ->
            item(key = "dir_hdr_$directoryPath") {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.12f),
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val safeDirAccent = accent.readableAccentOn(MaterialTheme.colorScheme.background)
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = safeDirAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = directoryPath,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = safeDirAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            items(tracksInDir, key = { "srch_${it.id}" }) { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .combinedClickable(
                            onClick = {
                                val idx = tracksInDir.indexOf(track).coerceAtLeast(0)
                                onPlayTracks(tracksInDir, idx)
                            },
                            onLongClick = { onHoldTrack(track) }
                        )
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(VinylSleeveShape)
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
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        if (track.id == currentTrackId) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.42f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlaying) "Playing" else "Paused",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} · ${track.album}",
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

/**
 * Minimalist VinChord Live Folder Filter Sheet:
 * Toggle individual local folders on/off to filter the Library live without rescanning.
 */
@Composable
fun LiveFolderFilterSheet(
    folders: List<Pair<String, Int>>,
    hiddenFolders: Set<String>,
    onToggleFolder: (String) -> Unit,
    onShowAll: () -> Unit,
    onDismiss: () -> Unit,
    skipShortTracks: Boolean = false,
    onToggleSkipShortTracks: (Boolean) -> Unit = {},
    showGridHideTextOption: Boolean = false,
    libraryGridHideText: Boolean = false,
    onToggleLibraryGridHideText: (Boolean) -> Unit = {},
    safFolderUris: List<String> = emptyList(),
    onChooseFolder: () -> Unit = {},
    onRemoveSafFolder: (String) -> Unit = {},
    onRescan: () -> Unit = {},
    isScanning: Boolean = false,
    totalLocalBytes: Long = 0L
) {
    val accent = LocalVinylDynamicAccent.current
    val storageLabel = remember(totalLocalBytes) {
        when {
            totalLocalBytes >= 1024L * 1024L * 1024L ->
                String.format(Locale.US, "%.2f GB", totalLocalBytes / (1024.0 * 1024.0 * 1024.0))
            totalLocalBytes >= 1024L * 1024L ->
                String.format(Locale.US, "%.1f MB", totalLocalBytes / (1024.0 * 1024.0))
            totalLocalBytes > 0L ->
                "${(totalLocalBytes / 1024L).coerceAtLeast(1L)} KB"
            else -> "0 MB"
        }
    }

    FrostedGlassDialog(
        onDismissRequest = onDismiss,
        alignment = Alignment.BottomCenter
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Local folders & scan",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (hiddenFolders.isNotEmpty()) {
                    TextButton(onClick = onShowAll, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                        Text("Show All")
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Skip short & system clips card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onToggleSkipShortTracks(!skipShortTracks) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Skip short & system clips",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Hide ringtones, alarms, voice notes & clips under 60s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ToggleSquashSwitch(
                        checked = skipShortTracks,
                        onCheckedChange = onToggleSkipShortTracks
                    )
                }
            }

            // Phase 4: Grid-only sharp-corner Art-Tile Wall toggle (hidden in List & 3D Crate views)
            if (showGridHideTextOption) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onToggleLibraryGridHideText(!libraryGridHideText) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Art-Tile Wall (Hide Text)",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Sharp-corner edge-to-edge album mosaic with hairline dividers",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ToggleSquashSwitch(
                            checked = libraryGridHideText,
                            onCheckedChange = onToggleLibraryGridHideText
                        )
                    }
                }
            }

            if (safFolderUris.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    flingBehavior = rememberAppleFling(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(safFolderUris, key = { it }) { uriStr ->
                        val shortName = Uri.parse(uriStr).lastPathSegment?.substringAfterLast(':') ?: uriStr
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = shortName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove folder",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .clickable { onRemoveSafFolder(uriStr) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onChooseFolder,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = accent.contrastInkOnFill()
                    ),
                    modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Choose folder", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        onRescan()
                        onDismiss()
                    },
                    enabled = !isScanning,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isScanning) "Scanning..." else "Rescan", maxLines = 1)
                }
            }

            if (folders.size > 1) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Visible folders",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyColumn(
                    flingBehavior = rememberAppleFling(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                ) {
                    items(folders, key = { it.first }) { (folderPath, count) ->
                        val enabled = folderPath !in hiddenFolders
                        val shortName = folderPath.substringAfterLast('/').ifBlank { folderPath }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onToggleFolder(folderPath) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = shortName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$folderPath · $count ${if (count == 1) "track" else "tracks"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            ToggleSquashSwitch(
                                checked = enabled,
                                onCheckedChange = { onToggleFolder(folderPath) }
                            )
                        }
                    }
                }
            }

            if (totalLocalBytes > 0L) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Space used by local songs: $storageLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
