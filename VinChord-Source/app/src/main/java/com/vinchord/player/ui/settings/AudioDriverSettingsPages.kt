package com.vinchord.player.ui.settings
import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.ui.draw.clip
import com.vinchord.player.ui.components.ToggleSquashSwitch

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.vinchord.player.ui.components.VinChordSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.vinchord.player.ui.components.FrostedGlassDialog
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material3.Checkbox
import com.vinchord.player.BuildConfig
import com.vinchord.player.VinChordApplication
import com.vinchord.player.audio.compatibility.DeviceCompatibilityManager
import com.vinchord.player.audio.compatibility.UsbExclusiveCompatibilityTier
import com.vinchord.player.audio.verification.DebugPcmTap
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.audio.driver.DriverSampleRateMode
import com.vinchord.player.audio.driver.DriverVolumeType
import com.vinchord.player.audio.driver.DsdOutputMode
import com.vinchord.player.audio.driver.TriStateOption
import com.vinchord.player.audio.pcm.DitherMode
import com.vinchord.player.audio.pcm.SrcQuality
import com.vinchord.player.data.local.VinChordSettings
import com.vinchord.player.playback.AudioOutputStatus
import com.vinchord.player.playback.AudioRouteKind
import kotlin.math.roundToInt
import com.vinchord.player.ui.theme.vinylSwitchColors

private enum class FeatureBadgeState { ENABLED, DISABLED, UNSUPPORTED }

@Composable
fun BitPerfectSettingsPage(
    settings: VinChordSettings,
    onGlobal64BitChanged: (Boolean) -> Unit,
    onGlobalFollowRateChanged: (Boolean) -> Unit,
    onGlobalStrictBitPerfectChanged: (Boolean) -> Unit,
    onOpenRouteDriver: (AudioRouteKind) -> Unit,
    onRestoreDefaults: () -> Unit
) {
    val routes = listOf(
        AudioRouteKind.USB_DAC,
        AudioRouteKind.WIRED_HEADSET,
        AudioRouteKind.BUILTIN_SPEAKER
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Each setting here can also be overridden individually inside its output driver. Tap any route below to switch its driver.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Status: ✓ enabled · ✕ disabled · ⊘ not supported by driver",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    // 1. 64-bit Audio Pipeline
    BitPerfectToggleCard(
        title = "64-bit Audio Pipeline",
        subtitle = "Enables Float64 internal processing from decoder to output for transparent headroom.",
        checked = settings.globalPipeline64Bit,
        onCheckedChange = onGlobal64BitChanged,
        routes = routes,
        settings = settings,
        badgeFor = { driver, profile ->
            if (!driver.supports64BitPipeline) FeatureBadgeState.UNSUPPORTED
            else when (profile.pipeline64Bit) {
                TriStateOption.ENABLE -> FeatureBadgeState.ENABLED
                TriStateOption.DISABLE -> FeatureBadgeState.DISABLED
                TriStateOption.AUTO -> if (settings.globalPipeline64Bit) FeatureBadgeState.ENABLED else FeatureBadgeState.DISABLED
            }
        },
        onOpenRouteDriver = onOpenRouteDriver
    )

    // 2. Follow Track Sample Rate
    BitPerfectToggleCard(
        title = "Follow Track Sample Rate",
        subtitle = "Matches each track's native sample rate against the driver's allowed list without unnecessary upsampling.",
        checked = settings.globalFollowTrackRate,
        onCheckedChange = onGlobalFollowRateChanged,
        routes = routes,
        settings = settings,
        badgeFor = { driver, profile ->
            if (!driver.supportsFollowTrackRate) FeatureBadgeState.UNSUPPORTED
            else if (profile.sampleRateMode == DriverSampleRateMode.FOLLOW_TRACK && settings.globalFollowTrackRate) {
                FeatureBadgeState.ENABLED
            } else {
                FeatureBadgeState.DISABLED
            }
        },
        onOpenRouteDriver = onOpenRouteDriver
    )

    // 3. Strict Bit-Perfect Path
    BitPerfectToggleCard(
        title = "Bit-Perfect Attempt (DSP Bypass)",
        subtitle = "DSP-bypass policy only: disables Equalizer, ReplayGain, and speed DSP on supported drivers. Independent of USB Exclusive transport (USB Exclusive can also run with DSP enabled when this is off).",
        checked = settings.globalStrictBitPerfect,
        onCheckedChange = onGlobalStrictBitPerfectChanged,
        routes = routes,
        settings = settings,
        badgeFor = { driver, profile ->
            if (!driver.supportsBitPerfect) FeatureBadgeState.UNSUPPORTED
            else when (profile.bitPerfectMode) {
                TriStateOption.ENABLE -> FeatureBadgeState.ENABLED
                TriStateOption.DISABLE -> FeatureBadgeState.DISABLED
                TriStateOption.AUTO -> if (settings.globalStrictBitPerfect) FeatureBadgeState.ENABLED else FeatureBadgeState.DISABLED
            }
        },
        onOpenRouteDriver = onOpenRouteDriver
    )

    OutlinedButton(
        onClick = onRestoreDefaults,
        modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
    ) {
        Text("Restore Bit-Perfect Attempt Defaults")
    }
}

@Composable
private fun BitPerfectToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    routes: List<AudioRouteKind>,
    settings: VinChordSettings,
    badgeFor: (AudioOutputDriver, AudioDriverProfile) -> FeatureBadgeState,
    onOpenRouteDriver: (AudioRouteKind) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ToggleSquashSwitch(checked = checked, onCheckedChange = onCheckedChange)
            }

            routes.forEach { route ->
                val driver = settings.driverForRoute(route)
                val profile = settings.profileForDriver(driver)
                val state = badgeFor(driver, profile)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenRouteDriver(route) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when (route) {
                            AudioRouteKind.USB_DAC -> Icons.Default.Usb
                            AudioRouteKind.WIRED_HEADSET -> Icons.Default.Headphones
                            else -> Icons.Default.Speaker
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${route.label} → ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = driver.label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = when (state) {
                            FeatureBadgeState.ENABLED -> Icons.Default.Check
                            FeatureBadgeState.DISABLED -> Icons.Default.Close
                            FeatureBadgeState.UNSUPPORTED -> Icons.Default.Block
                        },
                        contentDescription = state.name,
                        tint = when (state) {
                            FeatureBadgeState.ENABLED -> MaterialTheme.colorScheme.primary
                            FeatureBadgeState.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
                            FeatureBadgeState.UNSUPPORTED -> MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OutputDriverSettingsPage(
    settings: VinChordSettings,
    audioOutputStatus: AudioOutputStatus,
    selectedRoute: AudioRouteKind,
    onSelectRoute: (AudioRouteKind) -> Unit,
    onSelectDriver: (AudioRouteKind, AudioOutputDriver) -> Unit,
    onSaveProfile: (AudioDriverProfile) -> Unit,
    onRestoreDriverDefaults: (AudioOutputDriver) -> Unit,
    onRequestUsbPermission: () -> Unit,
    showRouteSelector: Boolean = true
) {
    val context = LocalContext.current
    val configurableRoutes = listOf(
        AudioRouteKind.USB_DAC,
        AudioRouteKind.WIRED_HEADSET,
        AudioRouteKind.BLUETOOTH,
        AudioRouteKind.BUILTIN_SPEAKER
    )

    val activeDriver = settings.driverForRoute(selectedRoute)
    val profile = settings.profileForDriver(activeDriver)
    val isCurrentRoute = audioOutputStatus.route.routeKind == selectedRoute

    if (showRouteSelector) {
    Text("Target Output Route", style = MaterialTheme.typography.titleMedium)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        configurableRoutes.forEach { route ->
            FilterChip(
                selected = selectedRoute == route,
                onClick = { onSelectRoute(route) },
                label = {
                    Text(
                        when (route) {
                            AudioRouteKind.USB_DAC -> "USB DAC"
                            AudioRouteKind.WIRED_HEADSET -> "Wired"
                            AudioRouteKind.BLUETOOTH -> "Bluetooth"
                            else -> "Speaker"
                        }
                    )
                }
            )
        }
    }
    }

    var showUsbHearingWarning by remember { mutableStateOf(false) }
    var acceptedRiskCheckbox by remember { mutableStateOf(false) }
    val isMediaTekHost = remember { DeviceCompatibilityManager.isMediaTekHost() }
    val appContainer = remember(context) { (context.applicationContext as? VinChordApplication)?.container }
    val safetyGuard = appContainer?.usbExclusiveSafetyGuard
    val hostProfile = remember(appContainer) { appContainer?.deviceCompatibilityManager?.currentHostProfile() }
    var rebootBlocks by remember(safetyGuard) { mutableStateOf(safetyGuard?.getRebootBlocks().orEmpty()) }
    var copiedReportNotice by remember { mutableStateOf(false) }
    var pcmTapState by remember { mutableStateOf(DebugPcmTap.snapshot()) }
    var copiedTapCmdNotice by remember { mutableStateOf(false) }
    val activeDac = appContainer?.usbDacManager?.discoveredDac?.value
    val activeDacVidPid = activeDac?.let { DeviceCompatibilityManager.formatDacKey(it.vendorId, it.productId) }
    val compatEval = remember(safetyGuard, hostProfile, activeDacVidPid, rebootBlocks) {
        if (safetyGuard != null && hostProfile != null) {
            safetyGuard.evaluateCompatibility(hostProfile, activeDacVidPid)
        } else null
    }

    Text("Output Driver", style = MaterialTheme.typography.titleMedium)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        AudioOutputDriver.entries.forEach { driver ->
            val enabled = !driver.requiresUsbRoute || selectedRoute == AudioRouteKind.USB_DAC
            FilterChip(
                selected = activeDriver == driver,
                enabled = enabled,
                onClick = {
                    if (driver == AudioOutputDriver.USB_EXCLUSIVE && activeDriver != AudioOutputDriver.USB_EXCLUSIVE) {
                        acceptedRiskCheckbox = false
                        showUsbHearingWarning = true
                    } else {
                        onSelectDriver(selectedRoute, driver)
                    }
                },
                label = { Text(driver.label) }
            )
        }
    }

    if (showUsbHearingWarning) {
        val requiresExtraConfirm = isMediaTekHost ||
            compatEval?.first == UsbExclusiveCompatibilityTier.REBOOT_BLOCKED
        FrostedGlassDialog(onDismissRequest = { showUsbHearingWarning = false }) {
            Text(
                text = "Experimental: USB Exclusive Mode",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "This is an experimental bit-perfect attempt where your phone's USB host supports it. Some phones may restart when opening a direct USB DAC or switching sample rates, and bypassing Android's mixer can cause a sudden volume jump. Lower your volume or remove earphones/IEMs before continuing.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (requiresExtraConfirm) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (compatEval?.first == UsbExclusiveCompatibilityTier.REBOOT_BLOCKED) {
                                "Reboot Breaker Active on This Device"
                            } else {
                                "MediaTek USB Stability Gate"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = compatEval?.second
                                ?: "Some MediaTek USB controllers can restart the phone during mid-session sample-rate switches. Fixed-Rate (96 kHz) locks the DAC once on plug-in. Android Hi-Res is recommended for everyday listening.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { acceptedRiskCheckbox = !acceptedRiskCheckbox },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = acceptedRiskCheckbox,
                        onCheckedChange = { acceptedRiskCheckbox = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "I understand this is experimental and my phone may restart.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        enabled = acceptedRiskCheckbox,
                        onClick = {
                            showUsbHearingWarning = false
                            val baseUsb = settings.profileForDriver(AudioOutputDriver.USB_EXCLUSIVE)
                            onSaveProfile(
                                baseUsb.copy(
                                    sampleRateMode = DriverSampleRateMode.FIXED,
                                    fixedSampleRateHz = 96_000,
                                    releaseUsbWhilePaused = false
                                )
                            )
                            onSelectDriver(selectedRoute, AudioOutputDriver.USB_EXCLUSIVE)
                        },
                        modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Enable Experimental Fixed-Rate (96 kHz)")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showUsbHearingWarning = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                            Text("Cancel")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            enabled = acceptedRiskCheckbox,
                            onClick = {
                                showUsbHearingWarning = false
                                onSelectDriver(selectedRoute, AudioOutputDriver.USB_EXCLUSIVE)
                            }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                        ) {
                            Text("Enable Follow Track")
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { showUsbHearingWarning = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            showUsbHearingWarning = false
                            onSelectDriver(selectedRoute, AudioOutputDriver.USB_EXCLUSIVE)
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Enable Experimental USB Exclusive")
                    }
                }
            }
        }
    }

    // Compact status card
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "${activeDriver.label} Output",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = activeDriver.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Status: ${if (isCurrentRoute) "Active (${audioOutputStatus.route.deviceLabel} · ${audioOutputStatus.route.maxCapabilitySummary()})" else "Inactive (route not connected)"}",
                style = MaterialTheme.typography.labelMedium,
                color = if (isCurrentRoute) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    // Reboot Breaker Banner (shown whenever a previous USB Exclusive session survived a phone reboot)
    if (rebootBlocks.isNotEmpty() && safetyGuard != null) {
        val latestBlock = rebootBlocks.last()
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "USB Exclusive Auto-Disabled After Device Reboot",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = latestBlock.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            safetyGuard.clearAllRebootBlocks()
                            rebootBlocks = emptyList()
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Clear Block")
                    }
                }
            }
        }
    }

    // Copy Compatibility Report & Debug PCM Tap (Phase 1 P0 Transparency & Proof)
    if (safetyGuard != null && hostProfile != null) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Device & DAC Compatibility",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Tier: ${compatEval?.first?.label ?: "Unknown"} · Kernel ${safetyGuard.currentKernelVersion()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val report = safetyGuard.buildCompatibilityReport(
                                appVersionName = BuildConfig.VERSION_NAME,
                                appVersionCode = BuildConfig.VERSION_CODE,
                                hostProfile = hostProfile,
                                dacName = activeDac?.productName ?: audioOutputStatus.route.deviceLabel,
                                dacVidPid = activeDacVidPid,
                                activeDriverLabel = activeDriver.label,
                                bitPerfectStatusLabel = audioOutputStatus.bitPerfectStatus.label,
                                sampleRateSummary = audioOutputStatus.route.maxCapabilitySummary()
                            )
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("VinChord Compatibility Report", report))
                            copiedReportNotice = true
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text(if (copiedReportNotice) "Copied Report ✓" else "Copy Compatibility Report")
                    }
                }
            }
        }
    }

    // Debug PCM Tap for external bit-for-bit ffmpeg / cmp verification
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DriverToggleRow(
                title = "Debug PCM Output Tap (Verification)",
                subtitle = "Dumps raw PCM bytes handed to AudioTrack/USB (capped at 64 MB) to verify bit-for-bit integrity with ffmpeg and cmp.",
                checked = pcmTapState.enabled,
                onCheckedChange = { enabled ->
                    pcmTapState = DebugPcmTap.setEnabled(enabled)
                    copiedTapCmdNotice = false
                }
            )
            if (pcmTapState.activeFileName.isNotEmpty()) {
                val kb = (pcmTapState.bytesCaptured / 1024L).coerceAtLeast(0L)
                Text(
                    text = "Capture: ${pcmTapState.activeFileName} (${kb} KB · ${pcmTapState.ffmpegFormat})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pcmTapState.verifyCommand.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("PCM Verify Command", pcmTapState.verifyCommand))
                                copiedTapCmdNotice = true
                            }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                        ) {
                            Text(if (copiedTapCmdNotice) "Copied Command ✓" else "Copy ffmpeg + cmp Cmd")
                        }
                    }
                    TextButton(
                        onClick = {
                            DebugPcmTap.clearCaptures()
                            pcmTapState = DebugPcmTap.snapshot()
                            copiedTapCmdNotice = false
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Clear")
                    }
                }
            }
        }
    }

    // MediaTek USB stability card with one-tap Developer Options shortcut (Build 265)
    if (activeDriver == AudioOutputDriver.USB_EXCLUSIVE && isMediaTekHost) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable {
                    runCatching {
                        val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(devIntent)
                    }.onFailure {
                        runCatching {
                            val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(fallback)
                        }
                    }
                }
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "MediaTek USB Stability Tip · Open Developer Options",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Keep Fixed-Rate Lock enabled to avoid mid-session rate switches. If using Follow Track, tap here and turn ON \"Disable USB audio routing\" so Android's USB audio driver does not conflict.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // Battery unrestricted prompt for USB Exclusive
    if (activeDriver == AudioOutputDriver.USB_EXCLUSIVE) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable {
                    runCatching {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                }
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Battery & Background Access Recommended",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Set VinChord battery usage to Unrestricted so USB DAC audio doesn't stutter when the screen turns off. Tap here to open App Info.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onRequestUsbPermission,
                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Text("Request Exclusive USB Permission")
                }
            }
        }
    }

    // Sample Rate Mode & Fixed Rate
    Text("Sample Rate", style = MaterialTheme.typography.titleMedium)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (activeDriver.supportsFollowTrackRate) {
            FilterChip(
                selected = profile.sampleRateMode == DriverSampleRateMode.FOLLOW_TRACK,
                onClick = { onSaveProfile(profile.copy(sampleRateMode = DriverSampleRateMode.FOLLOW_TRACK)) },
                label = { Text("Follow Track") }
            )
        }
        FilterChip(
            selected = profile.sampleRateMode == DriverSampleRateMode.AUTO,
            onClick = { onSaveProfile(profile.copy(sampleRateMode = DriverSampleRateMode.AUTO)) },
            label = { Text("Auto") }
        )
        AudioDriverProfile.STANDARD_RATES.forEach { rateHz ->
            val label = if (rateHz % 1000 == 0) "${rateHz / 1000} kHz" else String.format("%.1f kHz", rateHz / 1000.0)
            FilterChip(
                selected = profile.sampleRateMode == DriverSampleRateMode.FIXED && profile.fixedSampleRateHz == rateHz,
                onClick = {
                    onSaveProfile(
                        profile.copy(
                            sampleRateMode = DriverSampleRateMode.FIXED,
                            fixedSampleRateHz = rateHz
                        )
                    )
                },
                label = { Text(label) }
            )
        }
    }

    // Allowed Sample Rates + Base-Rate Sync Scaling (for Follow Track capable drivers)
    if (activeDriver.supportsFollowTrackRate) {
        Text("Allowed Sample Rates", style = MaterialTheme.typography.titleMedium)
        Text(
            text = "Rates ${activeDriver.label} may use when matching the track's native sample rate.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AudioDriverProfile.STANDARD_RATES.forEach { rateHz ->
                val label = if (rateHz % 1000 == 0) "${rateHz / 1000}" else String.format("%.1f", rateHz / 1000.0)
                val selected = profile.allowedSampleRatesHz.contains(rateHz)
                FilterChip(
                    selected = selected,
                    onClick = {
                        val next = profile.allowedSampleRatesHz.toMutableSet()
                        if (selected && next.size > 1) next.remove(rateHz) else next.add(rateHz)
                        onSaveProfile(profile.copy(allowedSampleRatesHz = next))
                    },
                    label = { Text("$label kHz") }
                )
            }
        }
        DriverToggleRow(
            title = "Base-Rate Synchronous Scaling",
            subtitle = "Prefer integer multiples of the source rate (44.1 / 48 kHz) when scaling",
            checked = profile.baseRateSyncScaling,
            onCheckedChange = { onSaveProfile(profile.copy(baseRateSyncScaling = it)) }
        )
    }

    // Sample Format
    Text("Sample Format", style = MaterialTheme.typography.titleMedium)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        profile.supportedFormats().forEach { fmt ->
            FilterChip(
                selected = profile.sampleFormat == fmt,
                onClick = { onSaveProfile(profile.copy(sampleFormat = fmt)) },
                label = { Text(fmt.label) }
            )
        }
    }

    // 64-bit Pipeline override
    Text("64-bit Audio Pipeline", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        TriStateOption.entries.forEach { opt ->
            FilterChip(
                selected = profile.pipeline64Bit == opt,
                onClick = { onSaveProfile(profile.copy(pipeline64Bit = opt)) },
                label = { Text(opt.label) }
            )
        }
    }

    // Bit-Perfect Mode override (supported drivers only)
    if (activeDriver.supportsBitPerfect) {
        Text("Bit-Perfect Mode", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            TriStateOption.entries.forEach { opt ->
                FilterChip(
                    selected = profile.bitPerfectMode == opt,
                    onClick = { onSaveProfile(profile.copy(bitPerfectMode = opt)) },
                    label = { Text(opt.label) }
                )
            }
        }
    }

    // Buffer Size
    Text("Buffer Size (${profile.bufferMs} ms)", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        AudioDriverProfile.BUFFER_PRESETS_MS.forEach { ms ->
            FilterChip(
                selected = profile.bufferMs == ms,
                onClick = { onSaveProfile(profile.copy(bufferMs = ms)) },
                label = { Text("${ms} ms") }
            )
        }
    }

    Text("Quantization Dither (DSP Active)", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        DitherMode.entries.forEach { dm ->
            FilterChip(
                selected = profile.ditherMode == dm,
                onClick = { onSaveProfile(profile.copy(ditherMode = dm)) },
                label = { Text(dm.label) }
            )
        }
    }

    Text("Polyphase Resampler Quality", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        SrcQuality.entries.forEach { q ->
            val qLabel = when (q) {
                SrcQuality.FAST -> "Fast (16-tap)"
                SrcQuality.HIGH -> "High (32-tap)"
                SrcQuality.STUDIO -> "Studio (64-tap)"
            }
            FilterChip(
                selected = profile.resamplerQuality == q,
                onClick = { onSaveProfile(profile.copy(resamplerQuality = q)) },
                label = { Text(qLabel) }
            )
        }
    }

    // USB Exclusive–only controls
    if (activeDriver == AudioOutputDriver.USB_EXCLUSIVE) {
        Text("Volume Type", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DriverVolumeType.entries.forEach { vt ->
                FilterChip(
                    selected = profile.volumeType == vt,
                    onClick = { onSaveProfile(profile.copy(volumeType = vt)) },
                    label = { Text(vt.label) }
                )
            }
        }
        DriverToggleRow(
            title = "100-Step Fine USB Volume",
            subtitle = "Bypasses Android's coarse 15-step volume for 1% precision on sensitive IEMs",
            checked = profile.fineVolumeEnabled,
            onCheckedChange = { onSaveProfile(profile.copy(fineVolumeEnabled = it)) }
        )
        if (profile.fineVolumeEnabled) {
            val fineDb = if (profile.fineVolumePercent <= 0) "Muted"
                else if (profile.fineVolumePercent >= 100) "0.0 dB (Unity)"
                else String.format("%.1f dB", (profile.fineVolumePercent - 100) * 0.45f)
            Text(
                text = "Fine USB DAC Level (${profile.fineVolumePercent}% · $fineDb)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            VinChordSlider(
                value = profile.fineVolumePercent.toFloat(),
                onValueChange = { onSaveProfile(profile.copy(fineVolumePercent = it.roundToInt().coerceIn(0, 100))) },
                valueRange = 0f..100f
            )
        }
        DriverToggleRow(
            title = "Safe USB Startup Volume Cap",
            subtitle = "Automatically clamps volume when a USB DAC attaches to protect your ears",
            checked = profile.safeStartupCapEnabled,
            onCheckedChange = { onSaveProfile(profile.copy(safeStartupCapEnabled = it)) }
        )
        if (profile.safeStartupCapEnabled) {
            Text(
                text = "Startup Volume Ceiling (${profile.safeStartupCapPercent}%)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            VinChordSlider(
                value = profile.safeStartupCapPercent.toFloat(),
                onValueChange = { onSaveProfile(profile.copy(safeStartupCapPercent = it.roundToInt().coerceIn(15, 80))) },
                valueRange = 15f..80f
            )
        }
        DriverToggleRow(
            title = "Synchronize Hardware Volume",
            subtitle = "Restores previously saved DAC hardware volume on connect",
            checked = profile.syncHardwareVolume,
            onCheckedChange = { onSaveProfile(profile.copy(syncHardwareVolume = it)) }
        )
        DriverToggleRow(
            title = "Restore Hardware Volume on Release",
            subtitle = "Restores USB DAC volume when exclusive access is released",
            checked = profile.restoreHardwareVolumeOnRelease,
            onCheckedChange = { onSaveProfile(profile.copy(restoreHardwareVolumeOnRelease = it)) }
        )

        Text(
            text = "Reconfiguration Delay (${if (profile.reconfigDelayMs == 0) "Default" else "${profile.reconfigDelayMs} ms"})",
            style = MaterialTheme.typography.titleMedium
        )
        VinChordSlider(
            value = profile.reconfigDelayMs.toFloat(),
            onValueChange = { onSaveProfile(profile.copy(reconfigDelayMs = it.roundToInt().coerceIn(0, 500))) },
            valueRange = 0f..500f
        )

        DriverToggleRow(
            title = "Release USB DAC while paused",
            subtitle = "Returns the USB DAC to Android while VinChord is paused or stopped",
            checked = profile.releaseUsbWhilePaused,
            onCheckedChange = { onSaveProfile(profile.copy(releaseUsbWhilePaused = it)) }
        )
        DriverToggleRow(
            title = "USB DAC Warmup on Startup",
            subtitle = "Sends brief silence on first playback for DACs that distort right after connect",
            checked = profile.usbStartupWarmup,
            onCheckedChange = { onSaveProfile(profile.copy(usbStartupWarmup = it)) }
        )
        DriverToggleRow(
            title = "USB DAC Format-Change Warmup",
            subtitle = "Applies brief silence after sample-rate or bit-depth switches",
            checked = profile.usbFormatChangeWarmup,
            onCheckedChange = { onSaveProfile(profile.copy(usbFormatChangeWarmup = it)) }
        )
        DriverToggleRow(
            title = "USB DAC Sample Rate Quirk",
            subtitle = "Sets sample rate after activating target alternate setting",
            checked = profile.usbSampleRateQuirk,
            onCheckedChange = { onSaveProfile(profile.copy(usbSampleRateQuirk = it)) }
        )

        Text("Native DSD / DoP Playback", style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            DsdOutputMode.entries.forEach { mode ->
                FilterChip(
                    selected = profile.dsdOutputMode == mode,
                    onClick = { onSaveProfile(profile.copy(dsdOutputMode = mode)) },
                    label = { Text(mode.label) }
                )
            }
        }
        DriverToggleRow(
            title = "SACD +6 dB Headroom Gain (DSD-to-PCM)",
            subtitle = "Matches SACD loudness to PCM when converting DSD via 64-bit FIR filter",
            checked = profile.dsdSacdGain6Db,
            onCheckedChange = { onSaveProfile(profile.copy(dsdSacdGain6Db = it)) }
        )
    }

    DriverToggleRow(
        title = "No Headroom Gain Reduction",
        subtitle = "Keep full digital gain without extra headroom attenuation",
        checked = profile.noHeadroomReduction,
        onCheckedChange = { onSaveProfile(profile.copy(noHeadroomReduction = it)) }
    )
    DriverToggleRow(
        title = "No EQ / Tone",
        subtitle = "Disable Equalizer and tone DSP specifically for ${activeDriver.label}",
        checked = profile.noEqTone,
        onCheckedChange = { onSaveProfile(profile.copy(noEqTone = it)) }
    )

    Spacer(Modifier.height(4.dp))
    OutlinedButton(
        onClick = { onRestoreDriverDefaults(activeDriver) },
        modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
    ) {
        Text("Restore ${activeDriver.label} Defaults")
    }
}

@Composable
private fun DriverToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ToggleSquashSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
