package com.vinchord.player.ui.settings
import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.components.FrostedAlertDialog
import androidx.compose.ui.draw.clip
import com.vinchord.player.ui.components.ToggleSquashSwitch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vinchord.player.audio.blend.BeatWeaveModelManager
import com.vinchord.player.audio.blend.BeatWeaveModelStatus
import com.vinchord.player.audio.blend.AutoMixPlannerEngine
import com.vinchord.player.audio.blend.BlendSettings
import com.vinchord.player.audio.blend.DjMixMode
import com.vinchord.player.audio.blend.FadeCurve
import com.vinchord.player.audio.blend.TransitionStyle
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.vinylSwitchColors
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.PaddingValues

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrossfadeSettingsPage(
    blend: BlendSettings,
    isBitPerfectPlaying: Boolean,
    modelManager: BeatWeaveModelManager? = null,
    onUpdate: (BlendSettings) -> Unit
) {
    var showCurvePicker by remember { mutableStateOf(false) }
    var showDurationPicker by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Show Bit-Perfect disclaimer ONLY when Bit-Perfect / USB Exclusive is actively playing
        if (isBitPerfectPlaying) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = LocalVinylDynamicAccent.current,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Bit-Perfect playback is currently active. Crossfade and AutoMix are bypassed to keep the bit-perfect path untouched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Enable crossfade / AutoMix
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Enable AutoMix & Crossfade", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                    Text(
                        text = if (blend.enabled) blend.style.label else "Gapless playback active",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ToggleSquashSwitch(
                    checked = blend.enabled,
                    onCheckedChange = { onUpdate(blend.copy(enabled = it)) }
                )
            }
        }

        // Transition Mode chips (Crossfade vs BeatWeave AutoMix DJ)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TransitionStyle.entries.forEach { st ->
                FilterChip(
                    selected = blend.style == st,
                    onClick = { onUpdate(blend.copy(style = st)) },
                    label = { Text(st.label) }
                )
            }
        }

        // BeatWeave Neural Beat Engine card (on-demand MIT Beat This! ONNX model)
        if (modelManager != null) {
            val modelStatus by modelManager.status.collectAsStateWithLifecycle()
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = LocalVinylDynamicAccent.current,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "BeatWeave Neural Beat Engine",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "On-device MIT Beat This! neural beat & downbeat detector (~9.5 MB). When installed, AutoMix aligns exact 4/8-bar phrasing; otherwise transitions use clean equal-power crossfade.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    when (val st = modelStatus) {
                        is BeatWeaveModelStatus.NotInstalled -> {
                            Button(
                                onClick = { scope.launch { modelManager.downloadSmallModel() } },
                                modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Download Beat This! Model (9.5 MB)")
                            }
                        }
                        is BeatWeaveModelStatus.Downloading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(
                                    progress = { st.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = st.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        is BeatWeaveModelStatus.Installed -> {
                            val mb = st.fileBytes / (1024f * 1024f)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = LocalVinylDynamicAccent.current,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Installed · %.1f MB · SHA-256 verified".format(mb),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                OutlinedButton(
                                    onClick = { modelManager.deleteModel() },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Remove", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        is BeatWeaveModelStatus.Error -> {
                            Text(
                                text = st.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Button(
                                onClick = { scope.launch { modelManager.downloadSmallModel() } },
                                modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Retry Model Download")
                            }
                        }
                    }
                }
            }
        }

        // User-selectable DJ Mix Style (when AutoMix DJ is selected)
        if (blend.style == TransitionStyle.DJ_SEAMLESS_BLEND) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Mix Planner Engine",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = blend.plannerEngine.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AutoMixPlannerEngine.entries.forEach { eng ->
                            FilterChip(
                                selected = blend.plannerEngine == eng,
                                onClick = { onUpdate(blend.copy(plannerEngine = eng)) },
                                label = { Text(eng.label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "AutoMix Style",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = blend.djMixMode.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val canonicalModes = listOf(
                            DjMixMode.AUTO_SMART,
                            DjMixMode.CLUB_BASS_SWAP,
                            DjMixMode.ECHO_OUT_DROP,
                            DjMixMode.HARMONIC_SMOOTH
                        )
                        val normalizedMode = when (blend.djMixMode) {
                            DjMixMode.VOCAL_SAFE_HANDOFF -> DjMixMode.AUTO_SMART
                            DjMixMode.FILTER_SWEEP_DROP -> DjMixMode.ECHO_OUT_DROP
                            else -> blend.djMixMode
                        }
                        canonicalModes.forEach { mode ->
                            FilterChip(
                                selected = normalizedMode == mode,
                                onClick = { onUpdate(blend.copy(djMixMode = mode)) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }
        }

        // Fade curve row + Live themed curve graph
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showCurvePicker = true },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Fade curve", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = blend.fadeCurve.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Change",
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalVinylDynamicAccent.current,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                CrossfadeCurveGraph(
                    curve = blend.fadeCurve,
                    durationMs = blend.durationMs
                )
            }
        }

        // Crossfade duration selector row
        Surface(
            onClick = { showDurationPicker = true },
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Fallback crossfade duration", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                    Text(
                        text = blend.durationLabel(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "Change",
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalVinylDynamicAccent.current,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Triggers & Session Control
        BlendToggleRow(
            title = "Crossfade on manual skip",
            subtitle = "Applies a quick overlap when you manually skip to the next track",
            checked = blend.crossfadeOnManualSkip,
            onCheckedChange = { onUpdate(blend.copy(crossfadeOnManualSkip = it)) }
        )
        BlendToggleRow(
            title = "Crossfade on auto-advance",
            subtitle = "Applies AutoMix or crossfade when a track ends naturally",
            checked = blend.crossfadeOnAutoAdvance,
            onCheckedChange = { onUpdate(blend.copy(crossfadeOnAutoAdvance = it)) }
        )
        BlendToggleRow(
            title = "Session control",
            subtitle = "Long-press the shuffle button to pause or resume AutoMix",
            checked = blend.sessionControlLongPressShuffle,
            onCheckedChange = { onUpdate(blend.copy(sessionControlLongPressShuffle = it)) }
        )
        BlendToggleRow(
            title = "Keep sequential albums gapless",
            subtitle = "Automatically preserves gapless transitions between consecutive tracks on the same album",
            checked = blend.keepSequentialAlbumGapless,
            onCheckedChange = { onUpdate(blend.copy(keepSequentialAlbumGapless = it)) }
        )

        // DJ DSP & Tempo Controls
        Text(
            text = "Transition DSP",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )

        BlendToggleRow(
            title = "64-bit LR4 bass swap & loudness match",
            subtitle = "Complementary Linkwitz-Riley crossover swaps sub-bass cleanly and balances RMS loudness",
            checked = blend.bassSwapEnabled && blend.loudnessMatchEnabled,
            onCheckedChange = { onUpdate(blend.copy(bassSwapEnabled = it, loudnessMatchEnabled = it)) }
        )
        BlendToggleRow(
            title = "Beat-locked tempo glide (±6%)",
            subtitle = "Gently glides incoming track tempo into its natural BPM when BeatWeave locks a beat grid",
            checked = blend.tempoMatchEnabled,
            onCheckedChange = { onUpdate(blend.copy(tempoMatchEnabled = it)) }
        )


    }

    if (showCurvePicker) {
        FrostedAlertDialog(
            onDismissRequest = { showCurvePicker = false },
            title = { Text("Fade curve") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FadeCurve.entries.forEach { c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onUpdate(blend.copy(fadeCurve = c))
                                    showCurvePicker = false
                                }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (blend.fadeCurve == c) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = LocalVinylDynamicAccent.current, modifier = Modifier.size(20.dp))
                            } else {
                                Spacer(modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(c.label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCurvePicker = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
            }
        )
    }

    if (showDurationPicker) {
        FrostedAlertDialog(
            onDismissRequest = { showDurationPicker = false },
            title = { Text("Crossfade duration") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    BlendSettings.DURATION_OPTIONS_MS.forEach { ms ->
                        val label = when (ms) {
                            750 -> "750 milliseconds"
                            1_000 -> "1 second"
                            else -> "${ms / 1000} seconds"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onUpdate(blend.copy(durationMs = ms))
                                    showDurationPicker = false
                                }
                                .padding(vertical = 11.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (blend.durationMs == ms) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = LocalVinylDynamicAccent.current, modifier = Modifier.size(20.dp))
                            } else {
                                Spacer(modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDurationPicker = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BlendToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ToggleSquashSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun CrossfadeCurveGraph(
    curve: FadeCurve,
    durationMs: Int
) {
    val outgoingColor = LocalVinylDynamicAccent.current
    val incomingColor = Color(0xFF2E8B7E)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(shape = CircleShape, color = outgoingColor, modifier = Modifier.size(8.dp)) {}
                        Text("Outgoing", style = MaterialTheme.typography.labelSmall, color = labelColor)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(shape = CircleShape, color = incomingColor, modifier = Modifier.size(8.dp)) {}
                        Text("Incoming", style = MaterialTheme.typography.labelSmall, color = labelColor)
                    }
                }
                Text(curve.label, style = MaterialTheme.typography.labelSmall, color = labelColor)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .height(124.dp)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text("100%", style = MaterialTheme.typography.labelSmall, color = labelColor)
                    Text("75%", style = MaterialTheme.typography.labelSmall, color = labelColor)
                    Text("50%", style = MaterialTheme.typography.labelSmall, color = labelColor)
                    Text("25%", style = MaterialTheme.typography.labelSmall, color = labelColor)
                    Text("0%", style = MaterialTheme.typography.labelSmall, color = labelColor)
                }

                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(124.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val padY = 6f
                    val plotH = (h - padY * 2f).coerceAtLeast(1f)

                    for (step in 0..4) {
                        val y = padY + plotH * (step / 4f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.2f
                        )
                    }

                    val outPath = Path()
                    val inPath = Path()
                    val samples = 64
                    for (i in 0..samples) {
                        val t = i / samples.toFloat()
                        val (outG, inG) = curve.evaluate(t)
                        val x = w * t
                        val yOut = padY + plotH * (1f - outG)
                        val yIn = padY + plotH * (1f - inG)
                        if (i == 0) {
                            outPath.moveTo(x, yOut)
                            inPath.moveTo(x, yIn)
                        } else {
                            outPath.lineTo(x, yOut)
                            inPath.lineTo(x, yIn)
                        }
                    }

                    drawPath(
                        path = outPath,
                        color = outgoingColor,
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = inPath,
                        color = incomingColor,
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 34.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val ticks = 4
                for (i in 0..ticks) {
                    val ms = (durationMs * i) / ticks
                    val txt = when {
                        ms == 0 -> "0ms"
                        ms < 1000 -> "${ms}ms"
                        ms % 1000 == 0 -> "${ms / 1000}s"
                        else -> "%.1fs".format(ms / 1000f)
                    }
                    Text(txt, style = MaterialTheme.typography.labelSmall, color = labelColor)
                }
            }
        }
    }
}
