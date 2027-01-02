package com.vinchord.player.ui.profile

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.ui.components.backdrop.backdrops.layerBackdrop
import com.vinchord.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.vinchord.player.analytics.ListeningStatsSnapshot
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.data.local.VinChordSettings
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.ui.components.LocalLiquidGlassBackdrop
import com.vinchord.player.ui.components.LocalQuietGlassHazeState
import com.vinchord.player.ui.components.RevampGlassBackdropHost
import com.vinchord.player.ui.components.appleBouncyOverscroll
import com.vinchord.player.ui.components.rememberAppleFling
import com.vinchord.player.ui.components.RevampSectionTopChrome
import com.vinchord.player.ui.components.VinylAvatarPickerDialog
import com.vinchord.player.ui.components.VinylProfileAvatarContent
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.vinylBouncyTouch
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun ProfileScreen(
    settings: VinChordSettings,
    stats: ListeningStatsSnapshot,
    exportMessage: String?,
    onUpdateProfile: (String, String) -> Unit,
    onPickAvatar: () -> Unit,
    onSelectBuiltInAvatar: (String) -> Unit = {},
    onClearStatistics: () -> Unit,
    onExportHistory: () -> Unit,
    onBack: () -> Unit = {}
) {
    var showEditDialog by remember { mutableStateOf(false) }
    var showAvatarPicker by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    RevampGlassBackdropHost(
        modifier = Modifier.fillMaxSize(),
        backdropContent = {
            LazyColumn(
                flingBehavior = rememberAppleFling(),
                modifier = Modifier
                    .fillMaxSize()
                    .appleBouncyOverscroll(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = statusBarTop + 62.dp,
                    bottom = 120.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                    // Profile identity header
                    item(key = "profile_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .vinylBouncyTouch(pressedScale = 0.92f, inScrollContainer = true)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { showAvatarPicker = true },
                                contentAlignment = Alignment.Center
                            ) {
                                VinylProfileAvatarContent(
                                    profileAvatarUri = settings.profileAvatarUri,
                                    profileName = settings.profileName,
                                    fallbackFontSize = 24.sp,
                                    fallbackIconSize = 28.dp
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(settings.profileName, style = MaterialTheme.typography.headlineMedium)
                                Text(
                                    text = settings.profileBio.ifBlank { "Personal offline music diary" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { showEditDialog = true },
                                modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f, inScrollContainer = true)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit profile")
                            }
                        }
                    }

                    if (stats.totalPlays == 0 && stats.totalListeningMs == 0L) {
                        item(key = "profile_fresh_diary") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Your Listening Diary Is Fresh", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "Play tracks for at least 30 seconds (or half of shorter tracks) to build your real offline listening stats, top records, and daily listening calendar.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "profile_stats_grid") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    StatTile("Listening Time", formatHoursMinutes(stats.totalListeningMs), Modifier.weight(1f))
                                    StatTile("Song Plays", stats.totalPlays.toString(), Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    StatTile("Unique Songs", stats.uniqueSongs.toString(), Modifier.weight(1f))
                                    StatTile("Artists Heard", stats.uniqueArtists.toString(), Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    StatTile("Longest Session", formatHoursMinutes(stats.longestSessionMs), Modifier.weight(1f))
                                    StatTile("Best Session Songs", "${stats.maxDistinctInSession} distinct", Modifier.weight(1f))
                                }
                            }
                        }

                        item(key = "profile_calendar") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Listening Calendar (Last 35 Days)", style = MaterialTheme.typography.titleLarge)
                                val todayEpoch = remember { System.currentTimeMillis() / 86_400_000L }
                                val dayMap = remember(stats.dailyActivity) { stats.dailyActivity.associateBy { it.dayEpoch } }
                                val maxMs = remember(stats.dailyActivity) {
                                    (stats.dailyActivity.maxOfOrNull { it.totalMs } ?: 1L).coerceAtLeast(1L)
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    for (week in 0 until 5) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                            for (day in 0 until 7) {
                                                val offsetFromToday = (4 - week) * 7 + (6 - day)
                                                val epoch = todayEpoch - offsetFromToday
                                                val entry = dayMap[epoch]
                                                val intensity = if (entry == null) 0f else (entry.totalMs.toFloat() / maxMs.toFloat()).coerceIn(0.2f, 1f)
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .aspectRatio(1f)
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(
                                                            if (intensity == 0f) MaterialTheme.colorScheme.surfaceVariant
                                                            else LocalVinylDynamicAccent.current.copy(alpha = intensity)
                                                        )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (stats.topTracks.isNotEmpty()) {
                            item(key = "profile_top_tracks") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Most Played Records", style = MaterialTheme.typography.titleLarge)
                                    stats.topTracks.take(5).forEachIndexed { idx, item ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${idx + 1}. ${item.label}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (item.secondaryLabel.isNotBlank()) {
                                                    Text(item.secondaryLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                            Text("${item.playCount} plays", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }

                        if (stats.topArtists.isNotEmpty()) {
                            item(key = "profile_top_artists") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Top Artists", style = MaterialTheme.typography.titleLarge)
                                    stats.topArtists.take(5).forEachIndexed { idx, item ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("${idx + 1}. ${item.label}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            Text("${item.playCount} plays · ${formatHoursMinutes(item.totalMs)}", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "profile_privacy_actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = onExportHistory,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .vinylBouncyTouch(pressedScale = 0.94f, inScrollContainer = true)
                                ) {
                                    Text("Export JSON", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { showResetConfirm = true },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .vinylBouncyTouch(pressedScale = 0.94f, inScrollContainer = true)
                                ) {
                                    Text("Reset Stats", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (!exportMessage.isNullOrBlank()) {
                                Text(exportMessage, style = MaterialTheme.typography.bodyMedium, color = LocalVinylDynamicAccent.current)
                            }
                            Spacer(modifier = Modifier.height(145.dp))
                        }
                    }
                }
        },
        overlayContent = {
            RevampSectionTopChrome(
                title = "Profile",
                onBack = onBack,
                showSearch = false,
                showActionRow = false,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 6.dp)
            )

            val localOverlayHaze = LocalQuietGlassHazeState.current ?: remember { HazeState() }
            if (showAvatarPicker) {
                VinylAvatarPickerDialog(
                    currentAvatarUri = settings.profileAvatarUri,
                    hazeState = localOverlayHaze,
                    onSelectBuiltIn = { builtInUri -> onSelectBuiltInAvatar(builtInUri) },
                    onPickFromGallery = onPickAvatar,
                    onDismiss = { showAvatarPicker = false }
                )
            }

        if (showEditDialog) {
            var name by remember(settings.profileName) { mutableStateOf(settings.profileName) }
            var bio by remember(settings.profileBio) { mutableStateOf(settings.profileBio) }
            FrostedGlassDialog(onDismissRequest = { showEditDialog = false }) {
                Text("Edit Listener Profile", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                FluidCursorOutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FluidCursorOutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it },
                    label = { Text("Short Bio") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { showEditDialog = false },
                        modifier = Modifier.vinylBouncyTouch()
                    ) { Text("Cancel") }
                    TextButton(
                        onClick = {
                            onUpdateProfile(name.trim(), bio.trim())
                            showEditDialog = false
                        },
                        modifier = Modifier.vinylBouncyTouch()
                    ) { Text("Save") }
                }
            }
        }

        if (showResetConfirm) {
            FrostedGlassDialog(onDismissRequest = { showResetConfirm = false }) {
                Text("Reset Listening Statistics?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "This clears your local listening history, sessions, and play counts. Your music files and playlists are unaffected.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { showResetConfirm = false },
                        modifier = Modifier.vinylBouncyTouch()
                    ) { Text("Cancel") }
                    TextButton(
                        onClick = {
                            onClearStatistics()
                            showResetConfirm = false
                        },
                        modifier = Modifier.vinylBouncyTouch()
                    ) { Text("Reset") }
                }
            }
        }
        }
    )
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun formatHoursMinutes(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val hrs = totalMin / 60L
    val mins = totalMin % 60L
    return if (hrs > 0L) "${hrs}h ${mins}m" else "${mins}m"
}
