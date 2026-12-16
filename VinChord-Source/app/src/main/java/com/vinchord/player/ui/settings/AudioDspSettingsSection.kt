package com.vinchord.player.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vinchord.player.data.local.VinChordSettings
import com.vinchord.player.ui.components.VinChordSlider
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Modular Headphone Crossfeed (Bauer) settings block extracted from SettingsScreen
 * to keep Audio & Sound Shaping maintainable and independently readable.
 */
@Composable
fun HeadphoneCrossfeedSettingsBlock(
    settings: VinChordSettings,
    onCrossfeedEnabledChanged: (Boolean) -> Unit,
    onCrossfeedStrengthChanged: (Float) -> Unit
) {
    ToggleRow(
        title = "Headphone Crossfeed",
        subtitle = "Subtle Bauer low-frequency L/R blend to reduce IEM/headphone listening fatigue",
        checked = settings.crossfeedEnabled,
        onCheckedChange = onCrossfeedEnabledChanged
    )
    if (settings.crossfeedEnabled) {
        val cfPct = (settings.crossfeedStrength * 100f).roundToInt()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Crossfeed Strength", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "$cfPct%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            VinChordSlider(
                value = settings.crossfeedStrength.coerceIn(0f, 0.7f),
                onValueChange = onCrossfeedStrengthChanged,
                valueRange = 0f..0.7f
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    0.20f to "Subtle",
                    0.35f to "Studio",
                    0.55f to "Speaker"
                ).forEach { (presetVal, presetLabel) ->
                    val selected = abs(settings.crossfeedStrength - presetVal) < 0.03f
                    FilterChip(
                        selected = selected,
                        onClick = { onCrossfeedStrengthChanged(presetVal) },
                        label = { Text("$presetLabel ${(presetVal * 100f).roundToInt()}%") }
                    )
                }
            }
            Text(
                text = "Guided tip: Studio (35%) suits most IEMs; disable Crossfeed when attempting strict bit-perfect USB DAC playback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
