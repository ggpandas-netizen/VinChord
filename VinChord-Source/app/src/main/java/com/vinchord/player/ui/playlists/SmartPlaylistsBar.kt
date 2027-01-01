package com.vinchord.player.ui.playlists
import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.ui.draw.clip
import com.vinchord.player.ui.components.rememberAppleFling

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.SmartPlaylistDefinition
import com.vinchord.player.library.SmartPlaylistEngine
import com.vinchord.player.library.SmartPlaylistRule
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.formatDurationMs

@Composable
fun SmartPlaylistsBar(
    allTracks: List<TrackEntity>,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onShuffleTracks: (List<TrackEntity>) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    val definitions = remember { SmartPlaylistEngine.builtInDefinitions() }
    var activeSmartDef by remember { mutableStateOf<SmartPlaylistDefinition?>(null) }
    var showRuleFilterDialog by remember { mutableStateOf(false) }
    var customRule by remember { mutableStateOf(SmartPlaylistRule()) }

    LazyRow(
        flingBehavior = rememberAppleFling(),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(definitions, key = { it.id }) { def ->
            val count = remember(def, allTracks) {
                SmartPlaylistEngine.evaluate(def, allTracks).size
            }
            Surface(
                onClick = { activeSmartDef = def },
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.heightIn(min = 40.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${def.title} ($count)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1
                    )
                }
            }
        }
        item(key = "smart_custom_filter") {
            Surface(
                onClick = { showRuleFilterDialog = true },
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = 0.16f),
                modifier = Modifier.heightIn(min = 40.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Custom Smart Filter",
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Rule Filter",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        maxLines = 1
                    )
                }
            }
        }
    }

    val openedDef = activeSmartDef
    if (openedDef != null) {
        val matched = remember(openedDef, allTracks) {
            SmartPlaylistEngine.evaluate(openedDef, allTracks)
        }
        FrostedGlassDialog(onDismissRequest = { activeSmartDef = null }) {
            Text(
                text = openedDef.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${openedDef.subtitle} · ${matched.size} tracks",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (matched.isEmpty()) {
                Text(
                    text = "No matching tracks in your library yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onPlayTracks(matched, 0)
                            activeSmartDef = null
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play All")
                    }
                    OutlinedButton(
                        onClick = {
                            onShuffleTracks(matched)
                            activeSmartDef = null
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Shuffle")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                LazyColumn(
                    flingBehavior = rememberAppleFling(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(matched, key = { idx, t -> "sp1_${idx}_${t.id}" }) { idx, track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onPlayTracks(matched, idx)
                                    activeSmartDef = null
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = buildList {
                                    add(track.artist)
                                    if (track.rating > 0) add("${track.rating}★")
                                    if (track.sampleRateHz >= 1000) add("${track.sampleRateHz / 1000}kHz")
                                    if (track.codec.isNotBlank()) add(track.codec.uppercase())
                                }.joinToString(" · ")
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = formatDurationMs(track.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            TextButton(
                onClick = { activeSmartDef = null },
                modifier = Modifier.align(Alignment.End).vinylBouncyTouch(pressedScale = 0.94f)
            ) {
                Text("Close")
            }
        }
    }

    if (showRuleFilterDialog) {
        val filtered = remember(customRule, allTracks) {
            SmartPlaylistEngine.evaluateRule(customRule, allTracks)
        }
        FrostedGlassDialog(onDismissRequest = { showRuleFilterDialog = false }) {
            Text(
                text = "Smart Rule Filter",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${filtered.size} matching tracks",
                style = MaterialTheme.typography.labelLarge,
                color = accent
            )

            Text("Minimum Sample Rate", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Any", 48_000 to "48k+", 96_000 to "96k+", 192_000 to "192k+").forEach { (hz, label) ->
                    FilterChip(
                        selected = customRule.minSampleRateHz == hz,
                        onClick = { customRule = customRule.copy(minSampleRateHz = hz) },
                        label = { Text(label) }
                    )
                }
            }

            Text("Format / Codec", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("" to "Any", "FLAC" to "FLAC", "DSD" to "DSD", "ALAC" to "ALAC").forEach { (codec, label) ->
                    FilterChip(
                        selected = customRule.codecFilter == codec,
                        onClick = { customRule = customRule.copy(codecFilter = codec) },
                        label = { Text(label) }
                    )
                }
            }

            Text("Minimum Rating & Bit Depth", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = customRule.minBitDepth >= 24,
                    onClick = {
                        customRule = customRule.copy(minBitDepth = if (customRule.minBitDepth >= 24) 0 else 24)
                    },
                    label = { Text("24-bit+") }
                )
                listOf(0 to "Any ★", 3 to "3★+", 4 to "4★+", 5 to "5★").forEach { (stars, label) ->
                    FilterChip(
                        selected = customRule.minRating == stars,
                        onClick = { customRule = customRule.copy(minRating = stars) },
                        label = { Text(label) }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { customRule = SmartPlaylistRule() },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Text("Reset")
                }
                Button(
                    onClick = {
                        if (filtered.isNotEmpty()) {
                            onPlayTracks(filtered, 0)
                            showRuleFilterDialog = false
                        }
                    },
                    enabled = filtered.isNotEmpty(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Text("Play (${filtered.size})")
                }
            }
        }
    }
}

/**
 * Unified Smart Playlists frosted dialog triggered from the circular top-right sparkle button.
 * Keeps the Playlists sleeve stage completely clean while preserving every smart playlist & rule filter.
 */
@Composable
fun SmartPlaylistsSheetDialog(
    allTracks: List<TrackEntity>,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onShuffleTracks: (List<TrackEntity>) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalVinylDynamicAccent.current
    val definitions = remember { SmartPlaylistEngine.builtInDefinitions() }
    var activeSmartDef by remember { mutableStateOf<SmartPlaylistDefinition?>(null) }
    var showRuleFilterDialog by remember { mutableStateOf(false) }
    var customRule by remember { mutableStateOf(SmartPlaylistRule()) }

    if (activeSmartDef == null && !showRuleFilterDialog) {
        FrostedGlassDialog(onDismissRequest = onDismiss) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Smart Playlists",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "Auto-curated mixes updated from your library and listening activity.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyColumn(
                flingBehavior = rememberAppleFling(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(definitions, key = { it.id }) { def ->
                    val count = remember(def, allTracks) {
                        SmartPlaylistEngine.evaluate(def, allTracks).size
                    }
                    Surface(
                        onClick = { activeSmartDef = def },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = def.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = def.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                        }
                    }
                }
                item(key = "sheet_rule_filter") {
                    Surface(
                        onClick = { showRuleFilterDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        color = accent.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Custom Rule Filter",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                        }
                    }
                }
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End).vinylBouncyTouch(pressedScale = 0.94f)
            ) {
                Text("Close")
            }
        }
    }

    val openedDef = activeSmartDef
    if (openedDef != null) {
        val matched = remember(openedDef, allTracks) {
            SmartPlaylistEngine.evaluate(openedDef, allTracks)
        }
        FrostedGlassDialog(onDismissRequest = { activeSmartDef = null }) {
            Text(
                text = openedDef.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${openedDef.subtitle} · ${matched.size} tracks",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (matched.isEmpty()) {
                Text(
                    text = "No matching tracks in your library yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onPlayTracks(matched, 0)
                            activeSmartDef = null
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play All")
                    }
                    OutlinedButton(
                        onClick = {
                            onShuffleTracks(matched)
                            activeSmartDef = null
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Shuffle")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                LazyColumn(
                    flingBehavior = rememberAppleFling(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(matched, key = { idx, t -> "sp2_${idx}_${t.id}" }) { idx, track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onPlayTracks(matched, idx)
                                    activeSmartDef = null
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.bodyMedium,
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
                            Text(
                                text = formatDurationMs(track.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            TextButton(
                onClick = { activeSmartDef = null },
                modifier = Modifier.align(Alignment.End).vinylBouncyTouch(pressedScale = 0.94f)
            ) {
                Text("Back")
            }
        }
    }

    if (showRuleFilterDialog) {
        val filtered = remember(customRule, allTracks) {
            SmartPlaylistEngine.evaluateRule(customRule, allTracks)
        }
        FrostedGlassDialog(onDismissRequest = { showRuleFilterDialog = false }) {
            Text(
                text = "Smart Rule Filter",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${filtered.size} matching tracks",
                style = MaterialTheme.typography.labelLarge,
                color = accent
            )
            Text("Minimum Sample Rate", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Any", 48_000 to "48k+", 96_000 to "96k+", 192_000 to "192k+").forEach { (hz, label) ->
                    FilterChip(
                        selected = customRule.minSampleRateHz == hz,
                        onClick = { customRule = customRule.copy(minSampleRateHz = hz) },
                        label = { Text(label) }
                    )
                }
            }
            Text("Format / Codec", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("" to "Any", "FLAC" to "FLAC", "DSD" to "DSD", "ALAC" to "ALAC").forEach { (codec, label) ->
                    FilterChip(
                        selected = customRule.codecFilter == codec,
                        onClick = { customRule = customRule.copy(codecFilter = codec) },
                        label = { Text(label) }
                    )
                }
            }
            Text("Minimum Rating & Bit Depth", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = customRule.minBitDepth >= 24,
                    onClick = {
                        customRule = customRule.copy(minBitDepth = if (customRule.minBitDepth >= 24) 0 else 24)
                    },
                    label = { Text("24-bit+") }
                )
                listOf(0 to "Any ★", 3 to "3★+", 4 to "4★+", 5 to "5★").forEach { (stars, label) ->
                    FilterChip(
                        selected = customRule.minRating == stars,
                        onClick = { customRule = customRule.copy(minRating = stars) },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { customRule = SmartPlaylistRule() },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Text("Reset")
                }
                Button(
                    onClick = {
                        if (filtered.isNotEmpty()) {
                            onPlayTracks(filtered, 0)
                            showRuleFilterDialog = false
                            onDismiss()
                        }
                    },
                    enabled = filtered.isNotEmpty(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Text("Play (${filtered.size})")
                }
            }
        }
    }
}
