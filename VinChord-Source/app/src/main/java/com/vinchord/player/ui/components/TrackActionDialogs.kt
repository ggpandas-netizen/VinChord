package com.vinchord.player.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.TrackEntity
import androidx.compose.runtime.CompositionLocalProvider
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.RefreshRateManager
import com.vinchord.player.ui.theme.VinylSleeveShape
import coil3.compose.AsyncImage

/**
 * Shared Quiet-Glass Frosted Dialog Card matching the floating Navbar & Mini-Player aesthetic.
 * Renders as an in-window sibling overlay via [LocalFrostedOverlayHost] using [QuietGlassSurface]
 * so ONLY the card surface is frosted glass while the UI behind it stays 100% sharp.
 */
@Composable
fun FrostedGlassDialog(
    onDismissRequest: () -> Unit,
    alignment: Alignment = Alignment.Center,
    anchorBounds: Rect? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val scrimColor = if (isDark) Color.Black.copy(alpha = 0.44f) else Color.Black.copy(alpha = 0.22f)
    val host = LocalFrostedOverlayHost.current
    val callerHazeState = LocalQuietGlassHazeState.current
    val callerLiquidBackdrop = LocalLiquidGlassBackdrop.current
    val overlayId = remember { Any() }

    if (host != null) {
        val progress = remember(overlayId) { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val latestOnDismiss by rememberUpdatedState(onDismissRequest)
        var dismissing by remember(overlayId) { mutableStateOf(false) }

        val animatedDismiss: () -> Unit = {
            if (!dismissing) {
                dismissing = true
                scope.launch {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.90f, stiffness = 360f)
                    )
                    latestOnDismiss()
                }
            }
        }

        LaunchedEffect(overlayId) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
            )
        }

        BackHandler(enabled = !dismissing) { animatedDismiss() }
        SideEffect {
            host.upsert(overlayId) {
                val effectiveHaze = callerHazeState ?: LocalQuietGlassHazeState.current
                val effectiveLiquidBackdrop = callerLiquidBackdrop ?: LocalLiquidGlassBackdrop.current
                val p = progress.value
                CompositionLocalProvider(
                    LocalQuietGlassHazeState provides effectiveHaze,
                    LocalLiquidGlassBackdrop provides effectiveLiquidBackdrop
                ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scrimColor.copy(alpha = scrimColor.alpha * p.coerceIn(0f, 1f)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = animatedDismiss
                        )
                        .padding(horizontal = 18.dp, vertical = 28.dp),
                    contentAlignment = alignment
                ) {
                    val winW = constraints.maxWidth.coerceAtLeast(1).toFloat()
                    val winH = constraints.maxHeight.coerceAtLeast(1).toFloat()
                    val originX = anchorBounds?.let { (it.center.x / winW).coerceIn(0.10f, 0.90f) } ?: 0.5f
                    val originY = anchorBounds?.let { (it.center.y / winH).coerceIn(0.10f, 0.90f) }
                        ?: if (alignment == Alignment.BottomCenter) 0.92f else 0.5f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val clampedP = p.coerceIn(0f, 1.08f)
                                val s = 0.86f + 0.14f * clampedP
                                scaleX = s
                                scaleY = s
                                translationY = (1f - clampedP) * 12.dp.toPx()
                                alpha = p.coerceIn(0f, 1f)
                                transformOrigin = TransformOrigin(originX, originY)
                            }
                    ) {
                    QuietGlassSurface(
                        shape = RoundedCornerShape(24.dp),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            content = content
                        )
                    }
                    }
                }
                }
            }
        }
        DisposableEffect(overlayId) {
            onDispose { host.remove(overlayId) }
        }
    } else {
        // Fallback when no overlay host is present: crisp unblurred scrim + QuietGlass matte card
        val glassFill = if (isDark) Color(0xE823252A) else Color(0xF0F5F3EE)
        val glassBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFF161513).copy(alpha = 0.10f)
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val dialogView = androidx.compose.ui.platform.LocalView.current
            LaunchedEffect(dialogView) {
                (dialogView.parent as? DialogWindowProvider)?.window?.let { win ->
                    RefreshRateManager.applyToWindow(win)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismissRequest
                    )
                    .padding(horizontal = 18.dp, vertical = 24.dp),
                contentAlignment = alignment
            ) {
                QuietGlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    tintColor = glassFill,
                    fallbackColor = glassFill,
                    borderColor = glassBorder,
                    borderWidth = 0.85.dp,
                    shadowElevation = 16.dp,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        content = content
                    )
                }
            }
        }
    }
}

/**
 * Drop-in replacement for Material3 AlertDialog that renders inside [FrostedGlassDialog]
 * so every modal prompt across VinChord honors Frosted Glass and kyant0 Liquid Glass textures.
 */
@Composable
fun FrostedAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null
) {
    FrostedGlassDialog(onDismissRequest = onDismissRequest) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (title != null) {
                androidx.compose.material3.ProvideTextStyle(
                    MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                ) {
                    title()
                }
            }
            if (text != null) {
                androidx.compose.material3.ProvideTextStyle(
                    MaterialTheme.typography.bodyMedium
                ) {
                    text()
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

@Composable
fun TrackHoldMenuDialog(
    title: String,
    tracks: List<TrackEntity>,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditMetadata: ((TrackEntity) -> Unit)? = null,
    onEditArtwork: ((TrackEntity) -> Unit)? = null,
    onStartMultiSelect: (() -> Unit)? = null,
    onDeleteRequest: () -> Unit
) {
    val firstTrack = tracks.firstOrNull()
    val subtitle = if (tracks.size > 1) "${tracks.size} songs" else firstTrack?.artist.orEmpty()

    FrostedGlassDialog(
        onDismissRequest = onDismiss,
        alignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .shadow(
                        elevation = 6.dp,
                        shape = VinylSleeveShape,
                        ambientColor = Color.Black.copy(alpha = 0.22f),
                        spotColor = Color.Black.copy(alpha = 0.26f)
                    )
                    .clip(VinylSleeveShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val art = firstTrack?.displaySleeveUri.orEmpty()
                if (art.isNotBlank()) {
                    AsyncImage(
                        model = art,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = LocalVinylDynamicAccent.current,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
        )

        HoldMenuRow(icon = Icons.Default.SkipNext, label = "Play Next") {
            onDismiss()
            onPlayNext()
        }
        HoldMenuRow(icon = Icons.AutoMirrored.Filled.QueueMusic, label = "Add to Queue") {
            onDismiss()
            onAddToQueue()
        }
        HoldMenuRow(icon = Icons.AutoMirrored.Filled.PlaylistAdd, label = "Add to Playlist") {
            onDismiss()
            onAddToPlaylist()
        }
        if (onStartMultiSelect != null) {
            HoldMenuRow(icon = Icons.Default.CheckCircleOutline, label = "Select Multiple") {
                onDismiss()
                onStartMultiSelect()
            }
        }
        if (firstTrack != null && onEditMetadata != null) {
            HoldMenuRow(icon = Icons.Default.Edit, label = "Edit Metadata & Lyrics") {
                onDismiss()
                onEditMetadata(firstTrack)
            }
        }
        if (firstTrack != null && onEditArtwork != null) {
            HoldMenuRow(icon = Icons.Default.Album, label = "Edit Sleeve Artwork") {
                onDismiss()
                onEditArtwork(firstTrack)
            }
        }
        HoldMenuRow(
            icon = Icons.Default.DeleteOutline,
            label = "Delete",
            textColor = Color(0xFFC44536),
            iconTint = Color(0xFFC44536)
        ) {
            onDismiss()
            onDeleteRequest()
        }
    }
}

@Composable
private fun HoldMenuRow(
    icon: ImageVector,
    label: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.045f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = textColor
            )
        }
    }
}

@Composable
fun AddToPlaylistDialog(
    tracks: List<TrackEntity>,
    playlists: List<PlaylistEntity>,
    onSelectPlaylist: (Long) -> Unit,
    onDismiss: () -> Unit,
    onCreatePlaylistAndAdd: ((String, List<TrackEntity>) -> Unit)? = null
) {
    var creatingNew by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    FrostedGlassDialog(onDismissRequest = onDismiss) {
        Text(
            text = if (tracks.size == 1) "Add to Playlist" else "Add ${tracks.size} songs to Playlist",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )

        if (creatingNew && onCreatePlaylistAndAdd != null) {
            Spacer(modifier = Modifier.height(4.dp))
            FluidCursorOutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("Playlist name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { creatingNew = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Back") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        val trimmed = newName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreatePlaylistAndAdd(trimmed, tracks)
                            onDismiss()
                        }
                    },
                    enabled = newName.isNotBlank(), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Text("Create & Add")
                }
            }
        } else {
            if (onCreatePlaylistAndAdd != null) {
                OutlinedButton(
                    onClick = { creatingNew = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Create New Playlist")
                }
            }

            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet. Tap Create New Playlist above to make one right here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    playlists.forEach { pl ->
                        Surface(
                            onClick = {
                                onSelectPlaylist(pl.id)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.045f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = pl.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Close") }
            }
        }
    }
}

@Composable
fun TrackDeleteConfirmDialog(
    label: String,
    tracks: List<TrackEntity>,
    onDeleteFromLibrary: (List<TrackEntity>) -> Unit,
    onDeletePermanently: (List<TrackEntity>) -> Unit,
    onDismiss: () -> Unit
) {
    val count = tracks.size
    FrostedGlassDialog(onDismissRequest = onDismiss) {
        Text(
            text = if (count > 1) "Remove $count tracks?" else "Remove track?",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = if (count > 1) {
                "Choose whether to remove \"$label\" ($count tracks) from VinChord's library only or delete the audio files permanently from your device."
            } else {
                "Choose whether to remove \"$label\" from VinChord's library only or delete the audio file permanently from your device."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        OutlinedButton(
            onClick = {
                onDeleteFromLibrary(tracks)
                onDismiss()
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
        ) {
            Text("Remove from Library Only")
        }
        HoldToConfirmButton(
            idleLabel = "Hold to Delete Permanently",
            holdingLabel = "Keep holding…",
            confirmedLabel = "Deleting…",
            onConfirmed = {
                onDeletePermanently(tracks)
                onDismiss()
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
        }
    }
}
