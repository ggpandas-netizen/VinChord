package com.vinchord.player.ui.eq

import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.components.FrostedAlertDialog
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.HazeState
import com.vinchord.player.ui.theme.RefreshRateManager
import com.vinchord.player.ui.components.LocalQuietGlassHazeState
import com.vinchord.player.ui.components.LocalLiquidGlassBackdrop
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.vinchord.player.ui.components.backdrop.backdrops.layerBackdrop
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.CompositionLocalProvider
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import com.vinchord.player.ui.components.ToggleSquashSwitch
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vinchord.player.VinChordApplication
import com.vinchord.player.audio.dsp.BiquadFilterType
import com.vinchord.player.audio.eq.AutoEqCatalog
import com.vinchord.player.audio.eq.AutoEqFormFactor
import com.vinchord.player.audio.eq.EqImportOutcome
import com.vinchord.player.audio.eq.EqMode
import com.vinchord.player.audio.eq.EqPreset
import com.vinchord.player.audio.eq.EqPresetCategory
import com.vinchord.player.audio.eq.EqPresetCodec
import com.vinchord.player.audio.eq.EqPresetFilter
import com.vinchord.player.audio.eq.EqStudioConstants
import com.vinchord.player.audio.eq.HeadphoneProfile
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.playback.AudioOutputMode
import com.vinchord.player.playback.AudioOutputStatus
import com.vinchord.player.playback.BitPerfectStatus
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.theme.VinylSleeveShape
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.vinylSpringPopIn
import com.vinchord.player.ui.theme.vinylSwitchColors
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private enum class EqStudioTab(val label: String) {
    EQUALIZER("Equalizer"),
    PRESETS("Presets"),
    IMPORT_EXPORT("Import/Export"),
    HEADPHONES("Headphones")
}

private enum class EqExportFormat(val label: String, val extension: String, val mimeType: String) {
    VINEQ("Native .vineq", "vineq", "application/json"),
    AUTOEQ_GRAPHIC("AutoEQ GraphicEQ (.txt)", "txt", "text/plain"),
    EQUALIZER_APO("Equalizer APO PEQ (.txt)", "txt", "text/plain")
}

@Composable
fun EqStudioDialog(
    track: TrackEntity?,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    audioOutputStatus: AudioOutputStatus,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appContainer = remember(context) {
        (context.applicationContext as VinChordApplication).container
    }
    val repo = appContainer.eqStudioRepository
    val eqState by repo.state.collectAsStateWithLifecycle()
    val accent = LocalVinylDynamicAccent.current
    val scope = rememberCoroutineScope()

    val isBitPerfectBypassed = audioOutputStatus.bitPerfectStatus == BitPerfectStatus.REQUESTED_AND_ACCEPTED ||
        audioOutputStatus.outputMode == AudioOutputMode.BIT_PERFECT_ATTEMPT
    val isSpatialBypassed = audioOutputStatus.spatialBypassActive && !isBitPerfectBypassed
    var activeTab by remember { mutableStateOf(EqStudioTab.EQUALIZER) }
    var presetFilter by remember { mutableStateOf("All") }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    // Dialog states
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var savePresetName by remember { mutableStateOf("") }
    var pendingImport by remember { mutableStateOf<EqImportOutcome?>(null) }
    var importEditName by remember { mutableStateOf("") }
    var selectedExportFormat by remember { mutableStateOf(EqExportFormat.VINEQ) }
    var showAddHeadphoneDialog by remember { mutableStateOf(false) }
    var hpBrand by remember { mutableStateOf("") }
    var hpModel by remember { mutableStateOf("") }
    var hpNotes by remember { mutableStateOf("") }
    var autoEqQuery by remember { mutableStateOf("") }
    var autoEqFactor by remember { mutableStateOf(AutoEqFormFactor.ALL) }

    // SAF Import Launcher
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }.getOrNull()
                }
                if (raw == null) {
                    pendingImport = EqImportOutcome.Failure("Could not read selected file.")
                } else {
                    val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "Imported Preset"
                    val outcome = repo.parseImportBytes(raw, fileName)
                    pendingImport = outcome
                    if (outcome is EqImportOutcome.Success) {
                        importEditName = outcome.preset.name
                    }
                }
            }
        }
    }

    // SAF Export Launcher
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            val preset = eqState.activePreset
            val fmt = selectedExportFormat
            scope.launch {
                val content = withContext(Dispatchers.Default) {
                    when (fmt) {
                        EqExportFormat.VINEQ -> EqPresetCodec.exportVineqJson(preset)
                        EqExportFormat.AUTOEQ_GRAPHIC -> EqPresetCodec.exportAutoEqGraphicTxt(preset)
                        EqExportFormat.EQUALIZER_APO -> EqPresetCodec.exportEqualizerApoTxt(preset)
                    }
                }
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(content.toByteArray(Charsets.UTF_8))
                        }
                        true
                    }.getOrDefault(false)
                }
                statusBanner = if (ok) "Exported ${preset.name} (${fmt.label})" else "Export failed"
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val eqDialogView = LocalView.current
        LaunchedEffect(eqDialogView) {
            (eqDialogView.parent as? DialogWindowProvider)?.window?.let { win ->
                RefreshRateManager.applyToWindow(win)
            }
        }
        val eqHazeState = remember { HazeState() }
        val eqLiquidBackdrop = rememberLayerBackdrop()
        val isEqGlass = LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        CompositionLocalProvider(
            LocalQuietGlassHazeState provides eqHazeState,
            LocalLiquidGlassBackdrop provides if (isEqGlass) eqLiquidBackdrop else null
        ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .fillMaxSize()
                .vinylSpringPopIn(initialScale = 0.96f)
                .hazeSource(state = eqHazeState)
                .then(if (isEqGlass) Modifier.layerBackdrop(eqLiquidBackdrop) else Modifier)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "EQ Studio",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "64-bit RBJ Biquad Engine · ${eqState.activePreset.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                            Icon(Icons.Default.Close, contentDescription = "Close EQ Studio")
                        }
                    }

                    // Single-row segmented tab strip
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            EqStudioTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                Surface(
                                    onClick = { activeTab = tab },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) accent else Color.Transparent,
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
                                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Player-Centric Live Now Playing Audition Strip
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(VinylSleeveShape)
                                    .background(MaterialTheme.colorScheme.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!track?.displaySleeveUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = rememberVinylArtRequest(track!!.displaySleeveUri, VinylArtBucket.THUMB_160),
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track?.title ?: "No active track",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        isBitPerfectBypassed -> "Bit-Perfect Active · DSP Strictly Bypassed"
                                        isSpatialBypassed -> "Spatial Audio (${audioOutputStatus.spatialFormat.badgeLabel}) · Native Pass-Through"
                                        else -> "${audioOutputStatus.requestedFormatLabel} · ${if (eqState.enabled) "64-bit DSP Active" else "EQ Bypassed"}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isBitPerfectBypassed) MaterialTheme.colorScheme.error else accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                onClick = onTogglePlayPause,
                                shape = CircleShape,
                                color = accent,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (isBitPerfectBypassed) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Bit-Perfect Mode is bypassing EQ, Bass & Treble so PCM samples remain untouched. Switch to 64-bit DSP to hear live EQ adjustments.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            appContainer.preferencesRepository.setGlobalStrictBitPerfect(false)
                                            appContainer.preferencesRepository.setAudioOutputMode(AudioOutputMode.SYSTEM_DEFAULT)
                                            statusBanner = "Switched to 64-bit DSP · EQ Studio is now live"
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    Text("Switch to 64-bit DSP Mode")
                                }
                            }
                        }
                    } else if (isSpatialBypassed) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = accent.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Spatial Audio smart bypass is active for this ${audioOutputStatus.spatialFormat.detailLabel} track. Stereo tracks will automatically use your EQ Studio preset.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    statusBanner?.let { msg ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = accent.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(msg, style = MaterialTheme.typography.labelMedium, color = accent, modifier = Modifier.weight(1f))
                                IconButton(onClick = { statusBanner = null }, modifier = Modifier.size(22.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = accent, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }

                    when (activeTab) {
                        EqStudioTab.EQUALIZER -> {
                            val preset = eqState.activePreset
                            val interactive = !isBitPerfectBypassed

                            // Master Enable + Mode Switcher + Actions
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            ToggleSquashSwitch(
                                                checked = eqState.enabled,
                                                onCheckedChange = repo::setEnabled,
                                                enabled = interactive
                                            )
                                            Text(
                                                text = if (eqState.enabled && !isBitPerfectBypassed) "Equalizer Active" else "Equalizer Off",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            IconButton(onClick = { repo.resetActiveToFlat(); statusBanner = "Reset EQ to Flat (0.0 dB)" }, enabled = interactive, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                                Icon(Icons.Default.Refresh, contentDescription = "Reset")
                                            }
                                            IconButton(onClick = {
                                                savePresetName = if (preset.isFactory) "${preset.name} Custom" else preset.name
                                                showSavePresetDialog = true
                                            }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                                Icon(Icons.Default.Save, contentDescription = "Save Preset")
                                            }
                                        }
                                    }

                                    // Mode selector: Tone (Bass/Treble), 10-Band, 15-Band, 31-Band, Parametric
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        EqMode.entries.forEach { m ->
                                            FilterChip(
                                                selected = preset.mode == m,
                                                onClick = { repo.updateLivePreset(preset.copy(mode = m)) },
                                                label = { Text(m.label, maxLines = 1) }
                                            )
                                        }
                                    }

                                    // Preamp Glowing Hairline Control + Auto-Headroom badge
                                    val recPreamp = EqStudioConstants.computeRecommendedPreampDb(
                                        if (preset.mode == EqMode.PARAMETRIC) preset.parametricFilters.filter { it.enabled }.map { it.gainDb } else preset.bands31,
                                        preset.bassDb,
                                        preset.trebleDb
                                    )
                                    val headroomSafe = preset.preampDb <= recPreamp + 0.3
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text("Preamp", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        HairlineHorizontalFader(
                                            value = preset.preampDb.toFloat(),
                                            valueRange = -12f..12f,
                                            accentColor = accent,
                                            enabled = interactive,
                                            onValueChange = { v -> repo.updateLivePreset(preset.copy(preampDb = v.toDouble())) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%+.1f dB", preset.preampDb),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (headroomSafe) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                                        )
                                    }
                                    if (!headroomSafe && interactive) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Headroom warning · Recommended preamp ${String.format(Locale.US, "%+.1f dB", recPreamp)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                onClick = {
                                                    repo.updateLivePreset(preset.copy(preampDb = recPreamp))
                                                    statusBanner = "Auto-Headroom applied (${String.format(Locale.US, "%+.1f dB", recPreamp)})"
                                                }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                            ) {
                                                Text("Auto-Trim")
                                            }
                                        }
                                    }
                                }
                            }

                            // Live Logarithmic Frequency Response Graph (20 Hz -> 20 kHz)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("FREQUENCY RESPONSE (20 Hz – 20 kHz)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = preset.mode.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accent
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    FrequencyResponseGraph(
                                        preset = preset,
                                        enabled = eqState.enabled && !isBitPerfectBypassed,
                                        accentColor = accent,
                                        gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(116.dp)
                                    )
                                }
                            }

                            // Everyday Listener Tone Controls (Bass & Treble glowing hairline controls)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("Tone Controls · 64-bit Shelving (Bass 110 Hz · Treble 6.5 kHz)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text("Bass", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(46.dp))
                                        HairlineHorizontalFader(
                                            value = preset.bassDb.toFloat(),
                                            valueRange = -12f..12f,
                                            accentColor = accent,
                                            enabled = interactive,
                                            onValueChange = { v -> repo.updateLivePreset(preset.copy(bassDb = v.toDouble())) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(String.format(Locale.US, "%+.1f dB", preset.bassDb), style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace))
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text("Treble", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(46.dp))
                                        HairlineHorizontalFader(
                                            value = preset.trebleDb.toFloat(),
                                            valueRange = -12f..12f,
                                            accentColor = accent,
                                            enabled = interactive,
                                            onValueChange = { v -> repo.updateLivePreset(preset.copy(trebleDb = v.toDouble())) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(String.format(Locale.US, "%+.1f dB", preset.trebleDb), style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace))
                                    }
                                }
                            }

                            // Graphic Band Faders (10 / 15 / 31-Band) OR Parametric Filter Editor
                            when (preset.mode) {
                                EqMode.SIMPLE_TONE -> Unit
                                EqMode.GRAPHIC_10, EqMode.GRAPHIC_15, EqMode.GRAPHIC_31 -> {
                                    val (freqs, indices) = when (preset.mode) {
                                        EqMode.GRAPHIC_10 -> EqStudioConstants.ISO_10_FREQS to EqStudioConstants.ISO_10_INDICES_IN_31
                                        EqMode.GRAPHIC_15 -> EqStudioConstants.ISO_15_FREQS to EqStudioConstants.ISO_15_INDICES_IN_31
                                        else -> EqStudioConstants.ISO_31_FREQS to (0 until 31).toList()
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .horizontalScroll(rememberScrollState())
                                                .padding(horizontal = 12.dp, vertical = 14.dp),
                                            horizontalArrangement = Arrangement.spacedBy(if (preset.mode == EqMode.GRAPHIC_31) 10.dp else 14.dp)
                                        ) {
                                            freqs.forEachIndexed { i, hz ->
                                                val idx31 = indices[i]
                                                val gain = preset.bands31.getOrElse(idx31) { 0.0 }
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.width(34.dp)
                                                ) {
                                                    Text(
                                                        text = String.format(Locale.US, "%+.1f", gain),
                                                        fontSize = 9.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                    HairlineVerticalFader(
                                                        value = gain.toFloat(),
                                                        valueRange = -12f..12f,
                                                        accentColor = accent,
                                                        enabled = interactive,
                                                        onValueChange = { newVal ->
                                                            val nextBands = preset.bands31.toMutableList()
                                                            while (nextBands.size < 31) nextBands.add(0.0)
                                                            nextBands[idx31] = (newVal * 10f).roundToInt() / 10.0
                                                            repo.updateLivePreset(preset.copy(bands31 = nextBands))
                                                        },
                                                        modifier = Modifier.height(132.dp)
                                                    )
                                                    Text(
                                                        text = formatHz(hz),
                                                        fontSize = 9.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                EqMode.PARAMETRIC -> {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "Parametric Filters (${preset.parametricFilters.size})",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                TextButton(
                                                    onClick = {
                                                        val next = preset.parametricFilters + EqPresetFilter(1000.0, 0.0, 1.0, BiquadFilterType.PEAKING, true)
                                                        repo.updateLivePreset(preset.copy(parametricFilters = next))
                                                    },
                                                    enabled = interactive && preset.parametricFilters.size < 20, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                                ) {
                                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Add Filter", maxLines = 1, softWrap = false)
                                                }
                                            }
                                            if (preset.parametricFilters.isEmpty()) {
                                                Text("No parametric filters yet. Tap Add Filter or import an Equalizer APO file.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            preset.parametricFilters.forEachIndexed { idx, flt ->
                                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        FilterChip(
                                                            selected = flt.enabled,
                                                            onClick = {
                                                                val next = preset.parametricFilters.toMutableList()
                                                                next[idx] = flt.copy(enabled = !flt.enabled)
                                                                repo.updateLivePreset(preset.copy(parametricFilters = next))
                                                            },
                                                            label = { Text(if (flt.enabled) "ON" else "OFF", maxLines = 1) }
                                                        )
                                                        FilterChip(
                                                            selected = true,
                                                            onClick = {
                                                                val types = BiquadFilterType.entries
                                                                val nextType = types[(types.indexOf(flt.type) + 1) % types.size]
                                                                val next = preset.parametricFilters.toMutableList()
                                                                next[idx] = flt.copy(type = nextType)
                                                                repo.updateLivePreset(preset.copy(parametricFilters = next))
                                                            },
                                                            label = { Text(shortFilterCode(flt.type), maxLines = 1) }
                                                        )
                                                        Text(
                                                            text = "${formatHz(flt.frequencyHz)} Hz · Q ${String.format(Locale.US, "%.2f", flt.q)}",
                                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Text(
                                                            text = String.format(Locale.US, "%+.1f dB", flt.gainDb),
                                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        IconButton(
                                                            onClick = {
                                                                val next = preset.parametricFilters.toMutableList().apply { removeAt(idx) }
                                                                repo.updateLivePreset(preset.copy(parametricFilters = next))
                                                            },
                                                            modifier = Modifier.size(28.dp).vinylBouncyTouch(pressedScale = 0.88f)
                                                        ) {
                                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove filter", modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                    HairlineHorizontalFader(
                                                        value = flt.gainDb.toFloat(),
                                                        valueRange = -12f..12f,
                                                        accentColor = accent,
                                                        enabled = interactive && flt.enabled,
                                                        onValueChange = { g ->
                                                            val next = preset.parametricFilters.toMutableList()
                                                            next[idx] = flt.copy(gainDb = (g * 10f).roundToInt() / 10.0)
                                                            repo.updateLivePreset(preset.copy(parametricFilters = next))
                                                        },
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                                if (idx < preset.parametricFilters.lastIndex) {
                                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        EqStudioTab.PRESETS -> {
                            val categories = listOf("All", "Factory", "My Presets", "Imported", "Headphone Profiles", "Favourites")
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                categories.forEach { cat ->
                                    FilterChip(
                                        selected = presetFilter == cat,
                                        onClick = { presetFilter = cat },
                                        label = { Text(cat, maxLines = 1) }
                                    )
                                }
                            }
                            val filtered = eqState.presets.filter { p ->
                                when (presetFilter) {
                                    "All" -> true
                                    "Favourites" -> p.isFavourite
                                    "Factory" -> p.category == EqPresetCategory.FACTORY
                                    "My Presets" -> p.category == EqPresetCategory.USER
                                    "Imported" -> p.category == EqPresetCategory.IMPORTED
                                    "Headphone Profiles" -> p.category == EqPresetCategory.HEADPHONE
                                    else -> true
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    filtered.forEachIndexed { idx, p ->
                                        val isActive = p.id == eqState.activePreset.id
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    repo.selectPreset(p.id, manualOverride = true)
                                                    activeTab = EqStudioTab.EQUALIZER
                                                    statusBanner = "Applied ${p.name}"
                                                }
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text(
                                                        text = p.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isActive) accent else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (p.isFactory) {
                                                        Icon(Icons.Default.Lock, contentDescription = "Factory", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                                                    }
                                                }
                                                Text(
                                                    text = "${p.mode.label} · Preamp ${String.format(Locale.US, "%+.1f dB", p.preampDb)}${if (p.headphoneModel.isNotBlank()) " · ${p.headphoneManufacturer} ${p.headphoneModel}" else ""}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(onClick = { repo.toggleFavourite(p.id) }, modifier = Modifier.size(32.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                Icon(
                                                    imageVector = if (p.isFavourite) Icons.Default.Star else Icons.Default.StarBorder,
                                                    contentDescription = "Favourite",
                                                    tint = if (p.isFavourite) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(onClick = { repo.duplicatePreset(p); statusBanner = "Duplicated ${p.name}" }, modifier = Modifier.size(32.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate", modifier = Modifier.size(16.dp))
                                            }
                                            if (!p.isFactory) {
                                                IconButton(onClick = { repo.deletePreset(p.id); statusBanner = "Deleted ${p.name}" }, modifier = Modifier.size(32.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(17.dp))
                                                }
                                            }
                                        }
                                        if (idx < filtered.lastIndex) {
                                            HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                                        }
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { repo.restoreFactoryPresets(); statusBanner = "Restored factory presets" },
                                modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Text("Restore Factory Presets")
                            }
                        }

                        EqStudioTab.IMPORT_EXPORT -> {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("Import Preset", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "Supports native .vineq, AutoEQ GraphicEQ (.txt with logarithmic frequency interpolation), Equalizer APO ParametricEQ (.txt), and Poweramp JSON (.json).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                                        modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                    ) {
                                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Choose Preset File (SAF)")
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("Export Active Preset (${eqState.activePreset.name})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        EqExportFormat.entries.forEach { fmt ->
                                            FilterChip(
                                                selected = selectedExportFormat == fmt,
                                                onClick = { selectedExportFormat = fmt },
                                                label = { Text(fmt.label, maxLines = 1) }
                                            )
                                        }
                                    }
                                    val safeFileName = eqState.activePreset.name.replace(Regex("[^A-Za-z0-9._-]+"), "_") + "." + selectedExportFormat.extension
                                    Text("File preview: $safeFileName", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    OutlinedButton(
                                        onClick = { exportLauncher.launch(safeFileName) },
                                        modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                    ) {
                                        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Export via Android SAF")
                                    }
                                }
                            }
                        }

                        EqStudioTab.HEADPHONES -> {
                            val suggestedEntry = remember(eqState.activeDeviceLabel) {
                                AutoEqCatalog.suggestForDeviceName(eqState.activeDeviceLabel)
                            }
                            if (suggestedEntry != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = accent.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Matched Connected Device",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = accent
                                            )
                                            Text(
                                                text = "${suggestedEntry.displayName} · ${suggestedEntry.targetCurve}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                repo.commitImportedPreset(suggestedEntry.toEqPreset(), activateImmediately = true)
                                                statusBanner = "Applied AutoEQ: ${suggestedEntry.displayName}"
                                            }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                        ) {
                                            Text("Apply")
                                        }
                                    }
                                }
                            }

                            Text(
                                text = "Built-In AutoEQ Catalog (${AutoEqCatalog.entries.size} Headphones & IEMs)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            FluidCursorOutlinedTextField(
                                value = autoEqQuery,
                                onValueChange = { autoEqQuery = it },
                                placeholder = { Text("Search IEM or headphone (e.g. Hexa, HD 600, XM5)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AutoEqFormFactor.entries.forEach { factor ->
                                    FilterChip(
                                        selected = autoEqFactor == factor,
                                        onClick = { autoEqFactor = factor },
                                        label = { Text(factor.label) }
                                    )
                                }
                            }
                            val allCatalogMatches = remember(autoEqQuery, autoEqFactor) {
                                AutoEqCatalog.search(autoEqQuery, autoEqFactor)
                            }
                            val catalogMatches = remember(allCatalogMatches) {
                                allCatalogMatches.take(30)
                            }
                            if (allCatalogMatches.size > catalogMatches.size) {
                                Text(
                                    text = "Showing ${catalogMatches.size} of ${allCatalogMatches.size} models — type a brand or model to filter",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    if (catalogMatches.isEmpty()) {
                                        Text(
                                            text = "No built-in match for '$autoEqQuery'. You can also import any AutoEQ .txt or APO file in the Import/Export tab.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    } else {
                                        catalogMatches.forEachIndexed { idx, entry ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        repo.commitImportedPreset(entry.toEqPreset(), activateImmediately = true)
                                                        statusBanner = "Applied AutoEQ: ${entry.displayName}"
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = entry.displayName,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Text(
                                                        text = "${entry.formFactor.label} · ${entry.targetCurve} · Preamp ${String.format("%.1f dB", entry.preampDb)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                TextButton(
                                                    onClick = {
                                                        repo.commitImportedPreset(entry.toEqPreset(), activateImmediately = true)
                                                        statusBanner = "Applied AutoEQ: ${entry.displayName}"
                                                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                                ) {
                                                    Text("Apply")
                                                }
                                            }
                                            if (idx < catalogMatches.lastIndex) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            Text(
                                text = "Your Saved Headphone Profiles",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            OutlinedButton(
                                onClick = {
                                    hpBrand = ""
                                    hpModel = ""
                                    hpNotes = ""
                                    showAddHeadphoneDialog = true
                                },
                                modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Icon(Icons.Default.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Add Headphone Profile (Bind Active Preset & Route)")
                            }

                            if (eqState.headphoneProfiles.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No saved headphone profiles yet. Add one to bind a preset to your current USB DAC, Wired, or Bluetooth route for automatic switching.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column {
                                        eqState.headphoneProfiles.forEachIndexed { idx, prof ->
                                            val linkedPreset = eqState.presets.firstOrNull { it.id == prof.defaultPresetId }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        linkedPreset?.let {
                                                            repo.selectPreset(it.id, manualOverride = true)
                                                            statusBanner = "Activated ${prof.manufacturer} ${prof.model}"
                                                        }
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text("${prof.manufacturer} ${prof.model}".trim(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                    Text(
                                                        text = "${linkedPreset?.name ?: "Unlinked"} · ${prof.boundRouteKind?.label ?: "Manual"}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                ToggleSquashSwitch(
                                                    checked = prof.autoSwitchEnabled,
                                                    onCheckedChange = { auto -> repo.saveHeadphoneProfile(prof.copy(autoSwitchEnabled = auto)) }
                                                )
                                                IconButton(onClick = { repo.deleteHeadphoneProfile(prof.id) }, modifier = Modifier.size(30.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete profile", modifier = Modifier.size(17.dp))
                                                }
                                            }
                                            if (idx < eqState.headphoneProfiles.lastIndex) {
                                                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    // Save Preset Dialog
    if (showSavePresetDialog) {
        FrostedAlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text("Save EQ Preset") },
            text = {
                FluidCursorOutlinedTextField(
                    value = savePresetName,
                    onValueChange = { savePresetName = it },
                    label = { Text("Preset Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    repo.saveAsNewPreset(savePresetName)
                    showSavePresetDialog = false
                    statusBanner = "Saved \"$savePresetName\" to My Presets"
                }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSavePresetDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") } }
        )
    }

    // Import Confirmation / Error Dialog
    val imp = pendingImport
    if (imp != null) {
        FrostedAlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(if (imp is EqImportOutcome.Success) "Confirm EQ Import" else "Import Failed") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (imp) {
                        is EqImportOutcome.Failure -> {
                            Text(imp.reason, style = MaterialTheme.typography.bodyMedium)
                        }
                        is EqImportOutcome.Success -> {
                            Text("Detected: ${imp.detectedFormat}", style = MaterialTheme.typography.labelMedium, color = accent)
                            Text("Mode: ${imp.preset.mode.label} · Preamp ${String.format(Locale.US, "%+.1f dB", imp.preset.preampDb)}", style = MaterialTheme.typography.bodySmall)
                            imp.warnings.forEach { w ->
                                Text("• $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FluidCursorOutlinedTextField(
                                value = importEditName,
                                onValueChange = { importEditName = it },
                                label = { Text("Preset Name") },
                                singleLine = true
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (imp is EqImportOutcome.Success) {
                    TextButton(onClick = {
                        repo.commitImportedPreset(imp.preset.copy(name = importEditName.ifBlank { imp.preset.name }), activateImmediately = true)
                        pendingImport = null
                        activeTab = EqStudioTab.EQUALIZER
                        statusBanner = "Imported & applied \"$importEditName\""
                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Import & Apply") }
                } else {
                    TextButton(onClick = { pendingImport = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("OK") }
                }
            },
            dismissButton = {
                if (imp is EqImportOutcome.Success) {
                    TextButton(onClick = { pendingImport = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
                }
            }
        )
    }

    // Add Headphone Profile Dialog
    if (showAddHeadphoneDialog) {
        FrostedAlertDialog(
            onDismissRequest = { showAddHeadphoneDialog = false },
            title = { Text("New Headphone Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FluidCursorOutlinedTextField(value = hpBrand, onValueChange = { hpBrand = it }, label = { Text("Manufacturer (e.g. Sennheiser)") }, singleLine = true)
                    FluidCursorOutlinedTextField(value = hpModel, onValueChange = { hpModel = it }, label = { Text("Model (e.g. HD 560S)") }, singleLine = true)
                    FluidCursorOutlinedTextField(value = hpNotes, onValueChange = { hpNotes = it }, label = { Text("Notes (optional)") }, singleLine = true)
                    Text(
                        text = "Binds preset “${eqState.activePreset.name}” to current route: ${audioOutputStatus.route.routeKind.label} (${audioOutputStatus.route.deviceLabel}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (hpBrand.isNotBlank() || hpModel.isNotBlank()) {
                        repo.saveHeadphoneProfile(
                            HeadphoneProfile(
                                id = "",
                                manufacturer = hpBrand.trim(),
                                model = hpModel.trim(),
                                notes = hpNotes.trim(),
                                defaultPresetId = eqState.activePreset.id,
                                boundRouteKind = audioOutputStatus.route.routeKind,
                                boundDeviceId = audioOutputStatus.route.deviceLabel,
                                boundDeviceLabel = audioOutputStatus.route.deviceLabel,
                                autoSwitchEnabled = true
                            )
                        )
                        showAddHeadphoneDialog = false
                        statusBanner = "Saved headphone profile"
                    }
                }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Save Profile") }
            },
            dismissButton = { TextButton(onClick = { showAddHeadphoneDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") } }
        )
    }
}

/**
 * VinChord Signature Vertical Hairline Glow Fader:
 * Ultra-thin rail + bipolar 0 dB fill + glowing accent tip + tactile thumb that fades out 700ms after release.
 */
@Composable
private fun HairlineVerticalFader(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isTouched by remember { mutableStateOf(false) }
    var touchReleaseToken by remember { mutableStateOf(0) }
    var showThumb by remember { mutableStateOf(false) }

    LaunchedEffect(isTouched, touchReleaseToken) {
        if (isTouched) {
            showThumb = true
        } else if (touchReleaseToken > 0) {
            delay(700L)
            showThumb = false
        }
    }

    val thumbAlpha by animateFloatAsState(
        targetValue = if (showThumb && enabled) 1f else 0f,
        animationSpec = tween(240),
        label = "eqVThumbAlpha"
    )
    val railColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.16f else 0.08f)
    val activeCol = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    val thumbBg = MaterialTheme.colorScheme.onBackground

    fun updateFromY(yPx: Float, heightPx: Float) {
        val pad = 12f
        val usable = (heightPx - pad * 2f).coerceAtLeast(1f)
        val frac = ((yPx - pad) / usable).coerceIn(0f, 1f)
        val next = valueRange.endInclusive - frac * (valueRange.endInclusive - valueRange.start)
        onValueChange(next.coerceIn(valueRange.start, valueRange.endInclusive))
    }

    Canvas(
        modifier = modifier
            .width(28.dp)
            .pointerInput(enabled, valueRange) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = { offset ->
                        isTouched = true
                        updateFromY(offset.y, size.height.toFloat())
                        tryAwaitRelease()
                        isTouched = false
                        touchReleaseToken++
                    }
                )
            }
            .pointerInput(enabled, valueRange) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        isTouched = true
                        updateFromY(offset.y, size.height.toFloat())
                    },
                    onDragEnd = {
                        isTouched = false
                        touchReleaseToken++
                    },
                    onDragCancel = {
                        isTouched = false
                        touchReleaseToken++
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        updateFromY(change.position.y, size.height.toFloat())
                    }
                )
            }
    ) {
        val cx = size.width / 2f
        val pad = 6.dp.toPx()
        val usable = (size.height - pad * 2f).coerceAtLeast(1f)
        val frac = ((valueRange.endInclusive - value) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
        val tipY = pad + frac * usable
        val zeroY = pad + 0.5f * usable

        // Hairline rail + 0 dB tick
        drawLine(railColor, Offset(cx, pad), Offset(cx, size.height - pad), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(railColor, Offset(cx - 4.dp.toPx(), zeroY), Offset(cx + 4.dp.toPx(), zeroY), strokeWidth = 1.dp.toPx())

        // Active bipolar hairline fill
        drawLine(activeCol, Offset(cx, zeroY), Offset(cx, tipY), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)

        // Glowing tip aura
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(activeCol.copy(alpha = 0.65f), activeCol.copy(alpha = 0f)),
                center = Offset(cx, tipY),
                radius = 12.dp.toPx()
            ),
            radius = 12.dp.toPx(),
            center = Offset(cx, tipY)
        )
        drawCircle(color = activeCol, radius = 3.dp.toPx(), center = Offset(cx, tipY))

        // Auto-fading tactile thumb button
        if (thumbAlpha > 0.01f) {
            val r = (4.dp + 3.5.dp * thumbAlpha).toPx()
            drawCircle(color = thumbBg.copy(alpha = thumbAlpha), radius = r, center = Offset(cx, tipY))
            drawCircle(color = activeCol.copy(alpha = thumbAlpha), radius = r, center = Offset(cx, tipY), style = Stroke(width = 2.dp.toPx()))
        }
    }
}

/**
 * VinChord Signature Horizontal Hairline Glow Fader (Preamp, Bass, Treble, Parametric Gain).
 */
@Composable
private fun HairlineHorizontalFader(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isTouched by remember { mutableStateOf(false) }
    var touchReleaseToken by remember { mutableStateOf(0) }
    var showThumb by remember { mutableStateOf(false) }

    LaunchedEffect(isTouched, touchReleaseToken) {
        if (isTouched) {
            showThumb = true
        } else if (touchReleaseToken > 0) {
            delay(700L)
            showThumb = false
        }
    }

    val thumbAlpha by animateFloatAsState(
        targetValue = if (showThumb && enabled) 1f else 0f,
        animationSpec = tween(240),
        label = "eqHThumbAlpha"
    )
    val railColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.16f else 0.08f)
    val activeCol = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    val thumbBg = MaterialTheme.colorScheme.onBackground

    fun updateFromX(xPx: Float, widthPx: Float) {
        val pad = 12f
        val usable = (widthPx - pad * 2f).coerceAtLeast(1f)
        val frac = ((xPx - pad) / usable).coerceIn(0f, 1f)
        val next = valueRange.start + frac * (valueRange.endInclusive - valueRange.start)
        onValueChange(((next * 10f).roundToInt() / 10f).coerceIn(valueRange.start, valueRange.endInclusive))
    }

    Canvas(
        modifier = modifier
            .height(26.dp)
            .pointerInput(enabled, valueRange) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = { offset ->
                        isTouched = true
                        updateFromX(offset.x, size.width.toFloat())
                        tryAwaitRelease()
                        isTouched = false
                        touchReleaseToken++
                    }
                )
            }
            .pointerInput(enabled, valueRange) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        isTouched = true
                        updateFromX(offset.x, size.width.toFloat())
                    },
                    onDragEnd = {
                        isTouched = false
                        touchReleaseToken++
                    },
                    onDragCancel = {
                        isTouched = false
                        touchReleaseToken++
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        updateFromX(change.position.x, size.width.toFloat())
                    }
                )
            }
    ) {
        val cy = size.height / 2f
        val pad = 6.dp.toPx()
        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
        val frac = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
        val tipX = pad + frac * usable
        val zeroX = pad + 0.5f * usable

        drawLine(railColor, Offset(pad, cy), Offset(size.width - pad, cy), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(railColor, Offset(zeroX, cy - 4.dp.toPx()), Offset(zeroX, cy + 4.dp.toPx()), strokeWidth = 1.dp.toPx())
        drawLine(activeCol, Offset(zeroX, cy), Offset(tipX, cy), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(activeCol.copy(alpha = 0.65f), activeCol.copy(alpha = 0f)),
                center = Offset(tipX, cy),
                radius = 12.dp.toPx()
            ),
            radius = 12.dp.toPx(),
            center = Offset(tipX, cy)
        )
        drawCircle(color = activeCol, radius = 3.dp.toPx(), center = Offset(tipX, cy))

        if (thumbAlpha > 0.01f) {
            val r = (4.dp + 3.5.dp * thumbAlpha).toPx()
            drawCircle(color = thumbBg.copy(alpha = thumbAlpha), radius = r, center = Offset(tipX, cy))
            drawCircle(color = activeCol.copy(alpha = thumbAlpha), radius = r, center = Offset(tipX, cy), style = Stroke(width = 2.dp.toPx()))
        }
    }
}

@Composable
private fun FrequencyResponseGraph(
    preset: EqPreset,
    enabled: Boolean,
    accentColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier
) {
    val lineColor = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val zeroY = h / 2f
        val minLog = log10(20.0)
        val maxLog = log10(20000.0)

        // Horizontal grid lines (+6, 0, -6 dB)
        listOf(0.25f, 0.5f, 0.75f).forEach { yFrac ->
            drawLine(gridColor, Offset(0f, h * yFrac), Offset(w, h * yFrac), strokeWidth = if (yFrac == 0.5f) 1.2.dp.toPx() else 0.7.dp.toPx())
        }
        // Logarithmic vertical grid lines
        listOf(31.5, 63.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0).forEach { f ->
            val x = (((log10(f) - minLog) / (maxLog - minLog)) * w).toFloat()
            drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 0.7.dp.toPx())
        }

        val bands = if (enabled) EqPresetCodec.toDspBands(preset) else emptyList()
        val linePath = Path()
        val fillPath = Path()
        val steps = 72
        for (i in 0..steps) {
            val frac = i.toFloat() / steps.toFloat()
            val freq = 10.0.pow(minLog + frac * (maxLog - minLog))
            val clampedDb = EqPresetCodec.evaluateMagnitudeDb(bands, freq, 48_000.0).coerceIn(-12.0, 12.0)
            val x = frac * w
            val y = (((12.0 - clampedDb) / 24.0) * h).toFloat()
            if (i == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(0f, zeroY)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, zeroY)
        fillPath.close()

        drawPath(path = fillPath, color = lineColor.copy(alpha = 0.14f))
        drawPath(path = linePath, color = lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun formatHz(hz: Double): String = when {
    hz >= 1000.0 -> {
        val k = hz / 1000.0
        if (k == k.toLong().toDouble()) "${k.toLong()}k" else String.format(Locale.US, "%.1fk", k)
    }
    hz == hz.toLong().toDouble() -> hz.toLong().toString()
    else -> String.format(Locale.US, "%.1f", hz)
}

private fun shortFilterCode(type: BiquadFilterType): String = when (type) {
    BiquadFilterType.PEAKING -> "PK"
    BiquadFilterType.LOW_SHELF -> "LSC"
    BiquadFilterType.HIGH_SHELF -> "HSC"
    BiquadFilterType.LOW_PASS -> "LPQ"
    BiquadFilterType.HIGH_PASS -> "HPQ"
}
