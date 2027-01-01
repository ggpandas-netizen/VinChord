package com.vinchord.player.ui.components

import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.theme.VinylSleeveShape
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.MetadataEnrichmentService
import com.vinchord.player.library.OnlineMetadataCandidate
import com.vinchord.player.lyrics.LyricsCandidate
import com.vinchord.player.lyrics.LyricsRepository
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import com.vinchord.player.ui.theme.vinylSwitchColors

enum class TrackStudioTab(val label: String) {
    METADATA("Metadata"),
    ARTWORK("Artwork"),
    LYRICS("Lyrics")
}

data class TrackStudioSaveRequest(
    val updatedTrack: TrackEntity,
    val artworkJpegBytes: ByteArray?,
    val embedIntoFile: Boolean
)

@Composable
fun TrackMetadataEditorDialog(
    track: TrackEntity,
    initialTab: TrackStudioTab = TrackStudioTab.METADATA,
    metadataEnrichmentService: MetadataEnrichmentService,
    lyricsRepository: LyricsRepository,
    onPickImage: ((Uri) -> Unit) -> Unit,
    onPickLrcFile: ((Uri) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (TrackStudioSaveRequest) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTab by remember(track.id, initialTab) { mutableStateOf(initialTab) }

    // Metadata fields
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var albumArtist by remember(track.id) { mutableStateOf(track.albumArtist) }
    var genre by remember(track.id) { mutableStateOf(track.genre) }
    var yearText by remember(track.id) { mutableStateOf(if (track.year > 0) track.year.toString() else "") }
    var trackNumText by remember(track.id) { mutableStateOf(if (track.trackNumber > 0) track.trackNumber.toString() else "") }
    var composer by remember(track.id) { mutableStateOf(track.composer) }
    var lyricist by remember(track.id) { mutableStateOf(track.lyricist) }
    var lyrics by remember(track.id) { mutableStateOf(track.embeddedLyrics) }

    // Online metadata & artwork search state
    var searchingMeta by remember { mutableStateOf(false) }
    var metaResults by remember { mutableStateOf<List<OnlineMetadataCandidate>>(emptyList()) }
    var metaStatus by remember { mutableStateOf("") }

    // Artwork cropper state
    var pendingArtworkBytes by remember(track.id) { mutableStateOf<ByteArray?>(null) }
    var pendingArtworkPreview by remember(track.id) { mutableStateOf<Bitmap?>(null) }
    var cropSourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadingArtwork by remember { mutableStateOf(false) }

    // Online lyrics search state
    var searchingLyrics by remember { mutableStateOf(false) }
    var lyricsResults by remember { mutableStateOf<List<LyricsCandidate>>(emptyList()) }
    var lyricsStatus by remember { mutableStateOf("") }

    // Format support check for file embedding
    val detectedExt = remember(track.filePath) {
        track.filePath.substringAfterLast('.', "").lowercase()
    }
    val supportsFileEmbed = detectedExt in setOf("flac", "mp3", "m4a", "mp4", "aac", "alac")
    var embedIntoFile by remember(track.id) { mutableStateOf(supportsFileEmbed) }

    if (cropSourceBitmap != null) {
        SquareArtworkCropDialog(
            bitmap = cropSourceBitmap!!,
            onCancel = { cropSourceBitmap = null },
            onApply = { croppedBytes, croppedBmp ->
                pendingArtworkBytes = croppedBytes
                pendingArtworkPreview = croppedBmp
                cropSourceBitmap = null
            }
        )
    }

    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Track Studio", style = MaterialTheme.typography.titleLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TrackStudioTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        Surface(
                            onClick = { activeTab = tab },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (activeTab) {
                    TrackStudioTab.METADATA -> {
                        OutlinedButton(
                            onClick = {
                                searchingMeta = true
                                metaStatus = ""
                                scope.launch {
                                    val found = metadataEnrichmentService.searchAll(title, artist)
                                    metaResults = found
                                    metaStatus = if (found.isEmpty()) "No online matches found." else "${found.size} matches found — tap one to fill."
                                    searchingMeta = false
                                }
                            },
                            enabled = !searchingMeta,
                            modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                        ) {
                            if (searchingMeta) {
                                VinylSpinLoader(size = 18.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Searching iTunes, Deezer & MusicBrainz...")
                            } else {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Search Metadata Online")
                            }
                        }

                        if (metaStatus.isNotBlank()) {
                            Text(
                                text = metaStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (metaResults.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                metaResults.take(5).forEach { cand ->
                                    Surface(
                                        onClick = {
                                            if (cand.title.isNotBlank()) title = cand.title
                                            if (cand.artist.isNotBlank()) artist = cand.artist
                                            if (cand.album.isNotBlank()) album = cand.album
                                            if (cand.releaseDate.isNotBlank()) yearText = cand.releaseDate.filter { it.isDigit() }.take(4)
                                            if (cand.genre.isNotBlank()) genre = cand.genre
                                            if (cand.trackNumber > 0) trackNumText = cand.trackNumber.toString()
                                            metaStatus = "Applied from ${cand.source}"
                                            if (cand.coverArtUrl.isNotBlank()) {
                                                scope.launch {
                                                    val bytes = metadataEnrichmentService.downloadArtworkBytes(cand.coverArtUrl)
                                                    val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                                                    if (bmp != null) {
                                                        val sq = centerCropSquareJpeg(bmp)
                                                        pendingArtworkBytes = sq.first
                                                        pendingArtworkPreview = sq.second
                                                    }
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(VinylSleeveShape)
                                                    .background(MaterialTheme.colorScheme.surface),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (cand.coverArtUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = cand.coverArtUrl,
                                                        contentDescription = cand.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = cand.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = listOf(cand.artist, cand.album, cand.releaseDate)
                                                        .filter { it.isNotBlank() }
                                                        .joinToString(" · "),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = cand.source,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LocalVinylDynamicAccent.current
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        FluidCursorOutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        FluidCursorOutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        FluidCursorOutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        FluidCursorOutlinedTextField(value = albumArtist, onValueChange = { albumArtist = it }, label = { Text("Album Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FluidCursorOutlinedTextField(
                                value = yearText,
                                onValueChange = { yearText = it.filter { ch -> ch.isDigit() }.take(4) },
                                label = { Text("Year") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FluidCursorOutlinedTextField(
                                value = trackNumText,
                                onValueChange = { trackNumText = it.filter { ch -> ch.isDigit() }.take(3) },
                                label = { Text("Track #") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        FluidCursorOutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        FluidCursorOutlinedTextField(value = composer, onValueChange = { composer = it }, label = { Text("Composer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        FluidCursorOutlinedTextField(value = lyricist, onValueChange = { lyricist = it }, label = { Text("Lyricist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }

                    TrackStudioTab.ARTWORK -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                pendingArtworkPreview != null -> {
                                    Image(
                                        bitmap = pendingArtworkPreview!!.asImageBitmap(),
                                        contentDescription = "New Artwork",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                track.displaySleeveUri.isNotBlank() -> {
                                    AsyncImage(
                                        model = track.displaySleeveUri,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> {
                                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (loadingArtwork) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    VinylSpinLoader(size = 34.dp, accentColor = Color.White)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onPickImage { uri ->
                                        loadingArtwork = true
                                        scope.launch(Dispatchers.IO) {
                                            val bmp = runCatching {
                                                context.contentResolver.openInputStream(uri)?.use {
                                                    BitmapFactory.decodeStream(it)
                                                }
                                            }.getOrNull()
                                            withContext(Dispatchers.Main) {
                                                loadingArtwork = false
                                                if (bmp != null) cropSourceBitmap = bmp
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Gallery", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    searchingMeta = true
                                    metaStatus = ""
                                    scope.launch {
                                        val found = metadataEnrichmentService.searchAll(title, artist)
                                            .filter { it.coverArtUrl.isNotBlank() }
                                        metaResults = found
                                        metaStatus = if (found.isEmpty()) "No covers found online." else "Tap any cover to crop & apply."
                                        searchingMeta = false
                                    }
                                },
                                enabled = !searchingMeta,
                                modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Online", maxLines = 1)
                            }
                        }

                        if (pendingArtworkPreview != null) {
                            TextButton(
                                onClick = { cropSourceBitmap = pendingArtworkPreview },
                                modifier = Modifier.align(Alignment.End).vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Re-crop Artwork")
                            }
                        }

                        if (metaStatus.isNotBlank()) {
                            Text(metaStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        val artCandidates = metaResults.filter { it.coverArtUrl.isNotBlank() }
                        if (artCandidates.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                artCandidates.take(9).chunked(3).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { cand ->
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(1f)
                                                    .clip(VinylSleeveShape)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                                    .clickable {
                                                        loadingArtwork = true
                                                        scope.launch {
                                                            val bytes = metadataEnrichmentService.downloadArtworkBytes(cand.coverArtUrl)
                                                            val bmp = bytes?.let {
                                                                withContext(Dispatchers.Default) {
                                                                    BitmapFactory.decodeByteArray(it, 0, it.size)
                                                                }
                                                            }
                                                            loadingArtwork = false
                                                            if (bmp != null) {
                                                                cropSourceBitmap = bmp
                                                            } else {
                                                                metaStatus = "Could not load that cover."
                                                            }
                                                        }
                                                    }
                                            ) {
                                                AsyncImage(
                                                    model = cand.coverArtUrl,
                                                    contentDescription = cand.album,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Surface(
                                                    color = Color.Black.copy(alpha = 0.65f),
                                                    shape = RoundedCornerShape(4.dp),
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(4.dp)
                                                ) {
                                                    Text(
                                                        text = cand.source,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    TrackStudioTab.LYRICS -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    searchingLyrics = true
                                    lyricsStatus = ""
                                    scope.launch {
                                        val found = lyricsRepository.searchCandidatesOnline(title, artist)
                                        lyricsResults = found
                                        lyricsStatus = if (found.isEmpty()) "No online lyrics found." else "${found.size} results — tap to load."
                                        searchingLyrics = false
                                    }
                                },
                                enabled = !searchingLyrics,
                                modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                if (searchingLyrics) {
                                    VinylSpinLoader(size = 16.dp)
                                } else {
                                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text("Online", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    onPickLrcFile { uri ->
                                        scope.launch(Dispatchers.IO) {
                                            val raw = runCatching {
                                                context.contentResolver.openInputStream(uri)
                                                    ?.bufferedReader()
                                                    ?.use { it.readText() }
                                            }.getOrNull()
                                            withContext(Dispatchers.Main) {
                                                if (!raw.isNullOrBlank()) {
                                                    lyrics = raw.trim()
                                                    lyricsStatus = "Imported .lrc file — save with Embed enabled to write into song."
                                                } else {
                                                    lyricsStatus = "Selected file was empty or unreadable."
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Import .lrc", maxLines = 1)
                            }
                        }

                        if (lyricsStatus.isNotBlank()) {
                            Text(lyricsStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        if (lyricsResults.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                lyricsResults.take(5).forEach { cand ->
                                    val isSynced = cand.syncedLyrics.isNotBlank()
                                    Surface(
                                        onClick = {
                                            lyrics = if (isSynced) cand.syncedLyrics else cand.plainLyrics
                                            lyricsStatus = "Loaded ${if (isSynced) "synced LRC" else "plain"} lyrics from ${cand.provider}."
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = cand.trackName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${cand.artistName} · ${cand.provider}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isSynced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                                            ) {
                                                Text(
                                                    text = if (isSynced) "SYNCED" else "PLAIN",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isSynced) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        FluidCursorOutlinedTextField(
                            value = lyrics,
                            onValueChange = { lyrics = it },
                            label = { Text("Lyrics (.lrc synced or plain)") },
                            minLines = 6,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // File embedding toggle (shared across all 3 tabs)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Embed into audio file",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (supportsFileEmbed) {
                                    "Writes metadata, artwork & .lrc lyrics into .${detectedExt.uppercase()}"
                                } else {
                                    "Format .${detectedExt.uppercase().ifBlank { "AUDIO" }} saves in VinChord only"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        ToggleSquashSwitch(
                            checked = embedIntoFile && supportsFileEmbed,
                            onCheckedChange = { if (supportsFileEmbed) embedIntoFile = it },
                            enabled = supportsFileEmbed
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanArtist = artist.trim().ifBlank { "Unknown Artist" }
                    val updated = track.copy(
                        title = title.trim().ifBlank { track.title },
                        artist = cleanArtist,
                        singer = cleanArtist,
                        album = album.trim().ifBlank { "Unknown Album" },
                        albumArtist = albumArtist.trim(),
                        genre = genre.trim(),
                        year = yearText.toIntOrNull() ?: 0,
                        trackNumber = trackNumText.toIntOrNull() ?: 0,
                        composer = composer.trim(),
                        lyricist = lyricist.trim(),
                        embeddedLyrics = lyrics.trim(),
                        metadataSource = TrackEntity.METADATA_USER_EDITED
                    )
                    onSave(
                        TrackStudioSaveRequest(
                            updatedTrack = updated,
                            artworkJpegBytes = pendingArtworkBytes,
                            embedIntoFile = embedIntoFile && supportsFileEmbed
                        )
                    )
                }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
            ) {
                Text(if (embedIntoFile && supportsFileEmbed) "Save & Embed" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
        }
    )
}

@Composable
private fun SquareArtworkCropDialog(
    bitmap: Bitmap,
    onCancel: () -> Unit,
    onApply: (ByteArray, Bitmap) -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    FrostedAlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Crop Square Artwork") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Pinch to zoom and drag to frame the square sleeve cover.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .onSizeChanged { boxSize = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 4f)
                                val maxPanX = ((boxSize.width * (newScale - 1f)) / 2f).coerceAtLeast(0f)
                                val maxPanY = ((boxSize.height * (newScale - 1f)) / 2f).coerceAtLeast(0f)
                                scale = newScale
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                    y = (offset.y + pan.y).coerceIn(-maxPanY, maxPanY)
                                )
                            }
                        }
                        .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Crop Preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = renderCroppedSquareJpeg(bitmap, scale, offset, boxSize)
                    onApply(result.first, result.second)
                }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
            ) {
                Text("Apply Crop")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
        }
    )
}

private fun centerCropSquareJpeg(src: Bitmap, outSize: Int = 1000): Pair<ByteArray, Bitmap> {
    return renderCroppedSquareJpeg(src, 1f, Offset.Zero, IntSize(outSize, outSize), outSize)
}

private fun renderCroppedSquareJpeg(
    src: Bitmap,
    scale: Float,
    offset: Offset,
    viewport: IntSize,
    outSize: Int = 1000
): Pair<ByteArray, Bitmap> {
    val outBmp = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(outBmp)
    val vw = viewport.width.coerceAtLeast(1).toFloat()
    val vh = viewport.height.coerceAtLeast(1).toFloat()
    val baseScale = max(outSize.toFloat() / src.width.toFloat(), outSize.toFloat() / src.height.toFloat())
    val totalScale = baseScale * scale

    val dx = (outSize / 2f) + (offset.x / vw) * outSize - (src.width * totalScale) / 2f
    val dy = (outSize / 2f) + (offset.y / vh) * outSize - (src.height * totalScale) / 2f

    val matrix = Matrix().apply {
        postScale(totalScale, totalScale)
        postTranslate(dx, dy)
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    canvas.drawBitmap(src, matrix, paint)

    val stream = ByteArrayOutputStream()
    outBmp.compress(Bitmap.CompressFormat.JPEG, 92, stream)
    return stream.toByteArray() to outBmp
}
