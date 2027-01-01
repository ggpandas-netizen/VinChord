package com.vinchord.player.ui.components

import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.audioidentity.AudioBadgeKind
import com.vinchord.player.library.audioidentity.AudioIdentity
import com.vinchord.player.library.audioidentity.PlaybackOutputInfo
import com.vinchord.player.library.audioidentity.ResolvedAudioBadges
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.ui.draw.clip
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.UsbVolumePolicy
import com.vinchord.player.audio.spatial.SpatialFormatKind
import com.vinchord.player.audio.usb.NativeUsbAudioTransport
import com.vinchord.player.cloud.CloudCellularQuality
import com.vinchord.player.cloud.CloudTrackHelper
import com.vinchord.player.playback.AudioOutputStatus
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.vinchord.player.playback.AudioRouteKind
import com.vinchord.player.playback.BitPerfectStatus
import com.vinchord.player.playback.BluetoothCodecInspector
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import kotlin.math.roundToInt

val LocalAudioIdentities = compositionLocalOf<Map<Long, AudioIdentity>> { emptyMap() }

object AudioSignalColors {
    val BitPerfectGreen = Color(0xFF22C55E)
    val HiResGold = Color(0xFFEAB308)
    val AAudioBlue = Color(0xFF3B82F6)
    val AudioTrackOrange = Color(0xFFF97316)
    val OpenSlPurple = Color(0xFFA855F7)
    val SpatialAudioCyan = Color(0xFF0EA5E9)

    fun colorForDriverLabel(label: String, fallback: Color): Color {
        val lower = label.lowercase()
        return when {
            lower.contains("aaudio") -> AAudioBlue
            lower.contains("audiotrack") -> AudioTrackOrange
            lower.contains("opensl") -> OpenSlPurple
            lower.contains("usb exclusive") || lower.contains("bit-perfect") || lower.contains("bit perfect") -> BitPerfectGreen
            else -> fallback
        }
    }
}

/**
 * Custom VinChord-designed minimal vector audio quality badge row.
 * Understated, inline, and clean in both light and dark modes (zero glow, zero bright fills).
 */
@Composable
fun AudioQualityBadgeRow(
    badges: ResolvedAudioBadges,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    spatialFormat: SpatialFormatKind = SpatialFormatKind.NONE,
    spatialActive: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val primary = badges.primary
    if (primary == null && !spatialFormat.isSpatialOrSurround) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        modifier = modifier
    ) {
        if (primary != null) {
            AudioQualityBadgePill(
                kind = primary,
                compact = compact,
                onClick = onClick
            )
        }
        badges.secondary?.let { sec ->
            AudioQualityBadgePill(
                kind = sec,
                compact = compact,
                onClick = onClick
            )
        }
        if (spatialFormat.isSpatialOrSurround) {
            SpatialAudioBadgePill(
                format = spatialFormat,
                active = spatialActive,
                compact = compact,
                onClick = onClick
            )
        }
    }
}

/**
 * Original VinChord geometric Spatial Audio pill (zero third-party trademarks or logos).
 */
@Composable
fun SpatialAudioBadgePill(
    format: SpatialFormatKind,
    active: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    if (!format.isSpatialOrSurround) return
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tint = if (active) {
        if (isDark) AudioSignalColors.SpatialAudioCyan else Color(0xFF0369A1)
    } else {
        MaterialTheme.colorScheme.onBackground.copy(alpha = if (compact) 0.72f else 0.82f)
    }
    val fill = if (active) {
        AudioSignalColors.SpatialAudioCyan.copy(alpha = if (isDark) 0.16f else 0.12f)
    } else if (isDark) {
        Color.White.copy(alpha = 0.06f)
    } else {
        Color.Black.copy(alpha = 0.045f)
    }
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = RoundedCornerShape(50),
        color = fill,
        border = if (active) BorderStroke(0.8.dp, tint.copy(alpha = 0.45f)) else null,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            modifier = Modifier.padding(
                horizontal = if (compact) 6.dp else 10.dp,
                vertical = if (compact) 2.5.dp else 5.dp
            )
        ) {
            SpatialWaveVectorIcon(
                tint = tint,
                size = if (compact) 10.dp else 14.dp
            )
            Text(
                text = format.badgeLabel,
                fontFamily = LocalVinylFontRoles.current.uiText,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (compact) 9.sp else 11.5.sp,
                letterSpacing = 0.25.sp,
                color = tint,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SpatialWaveVectorIcon(
    tint: Color,
    size: Dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val strokeW = (w * 0.095f).coerceAtLeast(1.1f)
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round)
        // Center acoustic point
        drawCircle(color = tint, radius = w * 0.11f, center = Offset(cx, cy))
        // Inner symmetrical spatial arcs
        val innerR = w * 0.28f
        drawArc(
            color = tint,
            startAngle = -52f,
            sweepAngle = 104f,
            useCenter = false,
            topLeft = Offset(cx - innerR, cy - innerR),
            size = Size(innerR * 2f, innerR * 2f),
            style = stroke
        )
        drawArc(
            color = tint,
            startAngle = 128f,
            sweepAngle = 104f,
            useCenter = false,
            topLeft = Offset(cx - innerR, cy - innerR),
            size = Size(innerR * 2f, innerR * 2f),
            style = stroke
        )
        // Outer spatial field arcs
        val outerR = w * 0.45f
        drawArc(
            color = tint.copy(alpha = 0.78f),
            startAngle = -44f,
            sweepAngle = 88f,
            useCenter = false,
            topLeft = Offset(cx - outerR, cy - outerR),
            size = Size(outerR * 2f, outerR * 2f),
            style = stroke
        )
        drawArc(
            color = tint.copy(alpha = 0.78f),
            startAngle = 136f,
            sweepAngle = 88f,
            useCenter = false,
            topLeft = Offset(cx - outerR, cy - outerR),
            size = Size(outerR * 2f, outerR * 2f),
            style = stroke
        )
    }
}

@Composable
fun AudioQualityBadgePill(
    kind: AudioBadgeKind,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isHiRes = kind == AudioBadgeKind.HI_RES
    val fill = when {
        isHiRes -> AudioSignalColors.HiResGold.copy(alpha = if (isDark) 0.16f else 0.14f)
        isDark -> Color.White.copy(alpha = 0.06f)
        else -> Color.Black.copy(alpha = 0.045f)
    }
    val borderColor = when {
        isHiRes -> AudioSignalColors.HiResGold.copy(alpha = 0.55f)
        isDark -> Color.White.copy(alpha = 0.14f)
        else -> Color.Black.copy(alpha = 0.12f)
    }
    val contentTint = if (isHiRes) {
        if (isDark) AudioSignalColors.HiResGold else Color(0xFFB45309)
    } else {
        MaterialTheme.colorScheme.onBackground.copy(alpha = if (compact) 0.74f else 0.86f)
    }
    val shape = RoundedCornerShape(50)

    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = shape,
        color = if (borderColor == MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)) MaterialTheme.colorScheme.surfaceVariant else fill,
        border = null,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            modifier = Modifier.padding(
                horizontal = if (compact) 6.dp else 11.dp,
                vertical = if (compact) 2.5.dp else 5.dp
            )
        ) {
            AudioBadgeVectorIcon(
                kind = kind,
                tint = contentTint,
                size = if (compact) 10.dp else 14.dp
            )
            Text(
                text = kind.label,
                fontFamily = LocalVinylFontRoles.current.uiText,
                fontWeight = FontWeight.Medium,
                fontSize = if (compact) 9.5.sp else 12.sp,
                letterSpacing = 0.15.sp,
                color = contentTint,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AudioBadgeVectorIcon(
    kind: AudioBadgeKind,
    tint: Color,
    size: Dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val strokeW = (w * 0.095f).coerceAtLeast(1.1f)

        when (kind) {
            AudioBadgeKind.HI_RES -> {
                // 5-bar high-resolution precision waveform
                val heights = floatArrayOf(0.32f, 0.62f, 0.94f, 0.62f, 0.32f)
                val barW = (w * 0.105f).coerceAtLeast(1.1f)
                val gap = (w - barW * 5f) / 4f
                for (i in 0 until 5) {
                    val bh = h * heights[i]
                    val x = i * (barW + gap)
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(x, (h - bh) / 2f),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }

            AudioBadgeKind.LOSSLESS -> {
                // Stacked isometric layers icon (exact VinChord Lossless emblem)
                val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val topDiamond = Path().apply {
                    moveTo(cx, h * 0.12f)
                    lineTo(w * 0.90f, h * 0.36f)
                    lineTo(cx, h * 0.60f)
                    lineTo(w * 0.10f, h * 0.36f)
                    close()
                }
                val midLayer = Path().apply {
                    moveTo(w * 0.10f, h * 0.56f)
                    lineTo(cx, h * 0.78f)
                    lineTo(w * 0.90f, h * 0.56f)
                }
                val botLayer = Path().apply {
                    moveTo(w * 0.10f, h * 0.74f)
                    lineTo(cx, h * 0.94f)
                    lineTo(w * 0.90f, h * 0.74f)
                }
                drawPath(topDiamond, color = tint, style = stroke)
                drawPath(midLayer, color = tint, style = stroke)
                drawPath(botLayer, color = tint, style = stroke)
            }

            AudioBadgeKind.CD_QUALITY -> {
                // Concentric CD disc with spindle hole
                val stroke = Stroke(width = strokeW)
                drawCircle(color = tint, radius = w * 0.43f, center = Offset(cx, cy), style = stroke)
                drawCircle(color = tint, radius = w * 0.15f, center = Offset(cx, cy), style = stroke)
            }

            AudioBadgeKind.LOSSY -> {
                // Compact perceptual waveform bars
                val heights = floatArrayOf(0.24f, 0.52f, 0.74f, 0.44f, 0.24f)
                val barW = (w * 0.105f).coerceAtLeast(1.1f)
                val gap = (w - barW * 5f) / 4f
                for (i in 0 until 5) {
                    val bh = h * heights[i]
                    val x = i * (barW + gap)
                    drawRoundRect(
                        color = tint.copy(alpha = 0.85f),
                        topLeft = Offset(x, (h - bh) / 2f),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }

            AudioBadgeKind.DSD -> {
                // Pulse-density diamond dot matrix
                val r = (w * 0.068f).coerceAtLeast(0.95f)
                val coords = arrayOf(
                    0.50f to 0.14f,
                    0.32f to 0.32f, 0.50f to 0.32f, 0.68f to 0.32f,
                    0.14f to 0.50f, 0.32f to 0.50f, 0.50f to 0.50f, 0.68f to 0.50f, 0.86f to 0.50f,
                    0.32f to 0.68f, 0.50f to 0.68f, 0.68f to 0.68f,
                    0.50f to 0.86f
                )
                for ((fx, fy) in coords) {
                    drawCircle(color = tint, radius = r, center = Offset(w * fx, h * fy))
                }
            }
        }
    }
}

enum class SignalChainBadgeTier(val label: String) {
    BIT_PERFECT("BIT-PERFECT"),
    HI_RES_DIRECT("HI-RES DIRECT"),
    DSP_ACTIVE("64-BIT DSP"),
    BLUETOOTH("BLUETOOTH"),
    SYSTEM_MIXER("SYSTEM MIXER"),
    STANDARD("STANDARD")
}

object SignalChainClassifier {
    fun classify(
        outputInfo: PlaybackOutputInfo?,
        status: AudioOutputStatus?,
        isUsbExclusiveActive: Boolean
    ): SignalChainBadgeTier {
        val routeKind = status?.route?.routeKind ?: AudioRouteKind.UNKNOWN
        val isBluetooth = routeKind == AudioRouteKind.BLUETOOTH
        val volStr = status?.rawVolumeControlLabel.orEmpty()
        val swVolAttenuating = volStr.contains("SW Volume", ignoreCase = true) &&
            !volStr.contains("Unity", ignoreCase = true)
        val sourceRate = status?.sourceFormat?.sampleRateHz ?: 0
        val outRate = status?.actualOutputSampleRateHz ?: 0
        val rateMismatch = sourceRate > 0 && outRate > 0 && sourceRate != outRate
        val isResampled = outputInfo?.isResampled == true || rateMismatch

        val bpVerified = !isBluetooth && !isResampled && !swVolAttenuating && (
            outputInfo?.isBitPerfectVerified == true ||
                (isUsbExclusiveActive && (status?.activeDspSummary?.contains("Bypass", ignoreCase = true) == true)) ||
                status?.bitPerfectStatus == BitPerfectStatus.REQUESTED_AND_ACCEPTED
            )
        if (bpVerified) return SignalChainBadgeTier.BIT_PERFECT
        if (isBluetooth) return SignalChainBadgeTier.BLUETOOTH

        val dspActive = status?.activeDspSummary?.let {
            it.isNotBlank() && !it.equals("None", ignoreCase = true) && !it.contains("Bypass", ignoreCase = true)
        } == true
        if (dspActive) return SignalChainBadgeTier.DSP_ACTIVE

        val hiRes = (sourceRate > 48_000 || (status?.sourceFormat?.bitDepth ?: 0) >= 24) &&
            (routeKind == AudioRouteKind.USB_DAC || routeKind == AudioRouteKind.WIRED_HEADSET || routeKind == AudioRouteKind.LINE_OUT)
        return when {
            hiRes && !isResampled -> SignalChainBadgeTier.HI_RES_DIRECT
            isResampled -> SignalChainBadgeTier.SYSTEM_MIXER
            else -> SignalChainBadgeTier.STANDARD
        }
    }
}

/**
 * Tappable Audio Information panel showing a Live Real-Time Audio Signal Chain ("Bit-Exact Proof"),
 * inline Precision USB DAC Volume controls (when USB Exclusive is active), and verified Source File specs.
 */
@Composable
fun AudioIdentityInfoDialog(
    track: TrackEntity,
    identity: AudioIdentity?,
    outputInfo: PlaybackOutputInfo? = null,
    audioOutputStatus: AudioOutputStatus? = null,
    usbDriverProfile: AudioDriverProfile? = null,
    onUpdateUsbDriverProfile: ((AudioDriverProfile) -> Unit)? = null,
    isNetworkOnline: Boolean = true,
    bufferedPositionMs: Long = 0L,
    currentPositionMs: Long = 0L,
    isCloudDownloaded: Boolean = false,
    cloudCellularQuality: CloudCellularQuality = CloudCellularQuality.LOSSLESS,
    onDismiss: () -> Unit
) {
    val accent = LocalVinylDynamicAccent.current
    val usbActive = NativeUsbAudioTransport.isActive()
    val tier = SignalChainClassifier.classify(outputInfo, audioOutputStatus, usbActive)

    FrostedGlassDialog(onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(AudioSignalColors.BitPerfectGreen)
                )
                Text(
                    text = "Audio Signal Chain",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val isSpatialChain = audioOutputStatus?.spatialFormat?.isSpatialOrSurround == true &&
                tier != SignalChainBadgeTier.BIT_PERFECT
            val headerBadgeLabel = if (isSpatialChain) {
                audioOutputStatus!!.spatialFormat.badgeLabel
            } else {
                tier.label
            }
            val tierTint = when {
                isSpatialChain -> AudioSignalColors.SpatialAudioCyan
                tier == SignalChainBadgeTier.BIT_PERFECT -> AudioSignalColors.BitPerfectGreen
                tier == SignalChainBadgeTier.HI_RES_DIRECT -> AudioSignalColors.HiResGold
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val tierHighlighted = isSpatialChain ||
                tier == SignalChainBadgeTier.BIT_PERFECT ||
                tier == SignalChainBadgeTier.HI_RES_DIRECT
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (tierHighlighted) tierTint.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (tierHighlighted) tierTint.copy(alpha = 0.65f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)
                )
            ) {
                Text(
                    text = headerBadgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    color = tierTint,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 490.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val codecLabel = identity?.codec?.label?.takeIf { it != "Unknown" }
                ?: track.codec.ifBlank { "Unknown" }
            val containerLabel = identity?.container?.label?.takeIf { it != "Unknown" }
                ?: track.container.ifBlank { "Unknown" }
            val rateLabel = identity?.formattedSampleRate?.takeIf { it != "Unknown" }
                ?: if (track.sampleRateHz > 0) "${track.sampleRateHz} Hz" else "Unknown"
            val depthVal = identity?.bitDepth?.takeIf { it > 0 } ?: track.bitDepth
            val depthLabel = if (depthVal > 0) "$depthVal-bit" else "—"
            val chLabel = identity?.formattedChannels?.takeIf { it != "Unknown" }
                ?: if (track.channelCount == 1) "Mono (1.0)" else if (track.channelCount == 2) "Stereo (2.0)" else "${track.channelCount} ch"
            val brVal = identity?.bitrateKbps?.takeIf { it > 0 } ?: track.bitrateKbps

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            // ── 6-Stage Truthful Live Audio Signal Chain (Source -> Decoder -> Resampler -> DSP -> Output -> Output Device) ──
            val dialogContext = LocalContext.current
            var btPermGranted by remember {
                mutableStateOf(BluetoothCodecInspector.hasNearbyDevicesPermission(dialogContext))
            }
            val btPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                btPermGranted = granted
                if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:${dialogContext.packageName}")
                        }
                        dialogContext.startActivity(intent)
                    }
                }
            }

            fun fmtHz(hz: Int): String = when {
                hz <= 0 -> "Unknown"
                hz % 1000 == 0 -> "${hz / 1000} kHz"
                else -> String.format("%.1f kHz", hz / 1000.0)
            }

            val sourceRateHz = identity?.sampleRateHz?.takeIf { it > 0 }
                ?: audioOutputStatus?.sourceFormat?.sampleRateHz?.takeIf { it > 0 }
                ?: track.sampleRateHz
            val sourceRateStr = fmtHz(sourceRateHz)
            val routeKind = audioOutputStatus?.route?.routeKind ?: AudioRouteKind.UNKNOWN
            val isBluetoothRoute = routeKind == AudioRouteKind.BLUETOOTH
            val btInfo = audioOutputStatus?.bluetoothCodecInfo

            val actualOutRateHz = audioOutputStatus?.actualOutputSampleRateHz?.takeIf { it > 0 } ?: sourceRateHz
            val actualOutRateStr = fmtHz(actualOutRateHz)
            val actualOutBits = audioOutputStatus?.actualOutputBitDepth?.takeIf { it > 0 } ?: depthVal
            val actualOutEnc = audioOutputStatus?.actualOutputEncodingLabel.orEmpty()

            val deviceDeliveredRateHz = btInfo?.sampleRateHz?.takeIf { it > 0 } ?: actualOutRateHz
            val deviceDeliveredBits = btInfo?.bitsPerSample?.takeIf { it > 0 }
                ?: if (isBluetoothRoute && actualOutBits > 16) 16 else actualOutBits

            val isResamplingActive = (sourceRateHz > 0 && actualOutRateHz > 0 && sourceRateHz != actualOutRateHz) ||
                outputInfo?.isResampled == true

            val decoderName = when {
                codecLabel.contains("DSD", ignoreCase = true) -> "VinChord Native DSD Decoder"
                codecLabel.contains("ALAC", ignoreCase = true) -> "VinChord Native ALAC Decoder"
                else -> "Media3 / ExoPlayer Built-in Decoder"
            }

            val dspLabel = audioOutputStatus?.dspEngineSummary?.ifBlank { "VinChord Float64/Float32 Engine" }
                ?: "VinChord Float64/Float32 Engine"
            val dspActiveLine = audioOutputStatus?.activeDspSummary?.ifBlank { "None" }
                ?: outputInfo?.dspSummary?.ifBlank { "None" }
                ?: "None"
            val limiterHits = audioOutputStatus?.limiterHits ?: 0L
            val isBypassed = dspActiveLine.contains("Bypass", ignoreCase = true) ||
                tier == SignalChainBadgeTier.BIT_PERFECT
            val limiterLine = when {
                isBypassed -> "Limiter: Bypassed"
                limiterHits > 0L -> "Limiter: Engaged ($limiterHits peaks)"
                else -> "Headroom: 0.0 dB Clean"
            }
            val cleanVolLine = audioOutputStatus?.rawVolumeControlLabel?.ifBlank { "System Default" } ?: "System Default"

            val driverLabel = audioOutputStatus?.activeDriverLabel?.ifBlank { outputInfo?.driverStateLabel ?: "AudioTrack" }
                ?: outputInfo?.driverStateLabel?.ifBlank { "AudioTrack" }
                ?: "AudioTrack"
            val bufferMs = audioOutputStatus?.activeDriverBufferMs ?: 50

            val bitFlowLabel = when {
                depthVal > 0 && deviceDeliveredBits > 0 && depthVal != deviceDeliveredBits && isBluetoothRoute ->
                    "$depthVal-bit → $deviceDeliveredBits-bit"
                depthVal > 0 && actualOutBits > 0 && depthVal != actualOutBits ->
                    "$depthVal-bit → ${actualOutEnc.ifBlank { "$actualOutBits-bit" }}"
                actualOutEnc.isNotBlank() -> actualOutEnc
                actualOutBits > 0 -> "$actualOutBits-bit"
                else -> depthLabel
            }

            val routeName = audioOutputStatus?.route?.cleanDeviceName()?.ifBlank { outputInfo?.dacDeviceLabel ?: "Device Output" }
                ?: outputInfo?.dacDeviceLabel?.ifBlank { "Device Output" }
                ?: "Device Output"

            val isHiResTrack = sourceRateHz > 48_000 || depthVal >= 24
            val driverTint = AudioSignalColors.colorForDriverLabel(driverLabel, MaterialTheme.colorScheme.onBackground)
            val isBpActive = tier == SignalChainBadgeTier.BIT_PERFECT

            // 1. Track (Source)
            SignalChainHopRow(
                step = "1",
                title = if (isHiResTrack) "Track · Hi-Res Source" else "Track",
                detail = "$codecLabel ($containerLabel) · $chLabel${if (brVal > 0) " · $brVal kbps" else ""}",
                subDetail = "$sourceRateStr · $depthLabel · Gapless",
                accent = if (isHiResTrack) AudioSignalColors.HiResGold else accent,
                titleColor = if (isHiResTrack) AudioSignalColors.HiResGold else null,
                showConnector = true
            )

            // 2. Decoder
            SignalChainHopRow(
                step = "2",
                title = "Decoder",
                detail = decoderName,
                subDetail = "Decoded PCM at $sourceRateStr · $depthLabel",
                accent = accent,
                showConnector = true
            )

            // 3. Resampler
            SignalChainHopRow(
                step = "3",
                title = "Resampler",
                detail = if (isResamplingActive) {
                    "$sourceRateStr → $actualOutRateStr"
                } else {
                    "Bypassed · Native $sourceRateStr"
                },
                subDetail = if (isResamplingActive) "Android / Engine rate conversion active" else "No sample rate conversion",
                accent = if (isResamplingActive) AudioSignalColors.HiResGold else accent,
                showConnector = true
            )

            // 4. DSP & Volume
            SignalChainHopRow(
                step = "4",
                title = if (isBpActive) "DSP & Volume · Bit-Perfect" else "DSP & Volume",
                detail = "$actualOutRateStr · $dspLabel",
                subDetail = "EQ/DSP: $dspActiveLine · $limiterLine · Volume: $cleanVolLine",
                accent = if (isBpActive) AudioSignalColors.BitPerfectGreen else accent,
                titleColor = if (isBpActive) AudioSignalColors.BitPerfectGreen else null,
                highlightSub = !isBypassed && limiterHits > 0L,
                showConnector = true
            )

            // 5. Output Driver (what VinChord pushes to Android / DAC)
            SignalChainHopRow(
                step = "5",
                title = "Output",
                detail = "$driverLabel Output · $actualOutRateStr",
                subDetail = "Format: $bitFlowLabel · Buffer: ${bufferMs} ms",
                accent = driverTint,
                detailColor = driverTint,
                showConnector = true
            )

            // 6. Output Device (what the listening device actually receives & outputs)
            val deviceOutputDetail = buildList {
                add(routeName)
                if (deviceDeliveredRateHz > 0) add(fmtHz(deviceDeliveredRateHz))
                if (deviceDeliveredBits > 0) add("$deviceDeliveredBits-bit")
            }.joinToString(" · ")

            val deviceCodecSub = when {
                isBluetoothRoute && btInfo?.formatCodecLine() != null ->
                    "Codec: ${btInfo.formatCodecLine()} (${btInfo.transportLabel})"
                isBluetoothRoute && !btPermGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    "Bluetooth A2DP · Grant Nearby Devices permission to read active codec"
                isBluetoothRoute ->
                    "Bluetooth A2DP · Active output ${fmtHz(deviceDeliveredRateHz)} / ${if (deviceDeliveredBits > 0) "$deviceDeliveredBits-bit" else "16-bit"}"
                usbActive ->
                    "Direct USB Host (UAC) · Android system mixer bypassed"
                else ->
                    "${routeKind.label} · Receiving ${fmtHz(deviceDeliveredRateHz)}${if (deviceDeliveredBits > 0) " · $deviceDeliveredBits-bit" else ""}"
            }

            SignalChainHopRow(
                step = "6",
                title = "Output Device",
                detail = deviceOutputDetail,
                subDetail = deviceCodecSub,
                accent = if (isBpActive) AudioSignalColors.BitPerfectGreen else accent,
                showConnector = false
            )

            if (isBluetoothRoute && !btPermGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                OutlinedButton(
                    onClick = { btPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Text("Allow Nearby Devices for Live Bluetooth Codec", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (CloudTrackHelper.isCloudTrack(track)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                CloudStreamHealthSection(
                    track = track,
                    isNetworkOnline = isNetworkOnline,
                    bufferedPositionMs = bufferedPositionMs,
                    currentPositionMs = currentPositionMs,
                    isCloudDownloaded = isCloudDownloaded,
                    cloudCellularQuality = cloudCellularQuality
                )
            }

            // ── Inline Precision USB DAC Volume Control (when USB Exclusive is active) ──
            if (usbActive && usbDriverProfile != null && onUpdateUsbDriverProfile != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                val fineOn = usbDriverProfile.fineVolumeEnabled
                val finePct = usbDriverProfile.fineVolumePercent.coerceIn(0, 100)
                val dec = UsbVolumePolicy.resolveTargetVolumePercent(
                    systemPercent = finePct,
                    profile = usbDriverProfile.copy(fineVolumeEnabled = true),
                    isSessionStart = false
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Precision USB DAC Volume",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (fineOn) "100-Step Fine Mode · $finePct% (${dec.formatDbLabel()})"
                            else "Linked to Android volume (enable for 1% IEM steps)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ToggleSquashSwitch(
                        checked = fineOn,
                        onCheckedChange = { enabled ->
                            onUpdateUsbDriverProfile(usbDriverProfile.copy(fineVolumeEnabled = enabled))
                        }
                    )
                }
                if (fineOn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onUpdateUsbDriverProfile(
                                    usbDriverProfile.copy(fineVolumePercent = (finePct - 1).coerceIn(0, 100))
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                        ) {
                            Text("-1%", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                        VinChordSlider(
                            value = finePct.toFloat(),
                            onValueChange = { next ->
                                onUpdateUsbDriverProfile(
                                    usbDriverProfile.copy(fineVolumePercent = next.roundToInt().coerceIn(0, 100))
                                )
                            },
                            valueRange = 0f..100f,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                onUpdateUsbDriverProfile(
                                    usbDriverProfile.copy(fineVolumePercent = (finePct + 1).coerceIn(0, 100))
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                        ) {
                            Text("+1%", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // ── Verified File Metadata Details ──
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
            Text(
                text = "Verified File Details",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            AudioInfoRow("Encoding", identity?.encodingClass?.label ?: "Unknown")
            AudioInfoRow("Classification", identity?.qualityClass?.label ?: "Unknown")
            if (brVal > 0) {
                val modeSuffix = identity?.encodingMode?.label?.takeIf { it != "Unknown" }?.let { " ($it)" }.orEmpty()
                AudioInfoRow("Bitrate", "$brVal kbps$modeSuffix")
            }
            if (identity != null) {
                AudioInfoRow("Verification", identity.verificationState.label)
                AudioInfoRow("Provenance", identity.provenanceConfidence.label)
                if (identity.suspiciousTranscodeFlag && identity.codecSpecificNotes.isNotBlank()) {
                    Text(
                        text = "Note: ${identity.codecSpecificNotes}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (audioOutputStatus?.activeReplayGainDb != null) {
                AudioInfoRow(
                    "ReplayGain",
                    String.format("%+.2f dB", audioOutputStatus.activeReplayGainDb)
                )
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

@Composable
fun CloudStreamHealthSection(
    track: TrackEntity,
    isNetworkOnline: Boolean,
    bufferedPositionMs: Long,
    currentPositionMs: Long,
    isCloudDownloaded: Boolean,
    cloudCellularQuality: CloudCellularQuality
) {
    val serverName = CloudTrackHelper.serverNameFor(track)
    val protocol = CloudTrackHelper.protocolBadgeFor(track)
    val isLocalCached = isCloudDownloaded || track.contentUri.startsWith("file://", ignoreCase = true)
    val bufferAheadSec = ((bufferedPositionMs - currentPositionMs).coerceAtLeast(0L) / 1000L)
    val (healthDotColor, healthLabel) = when {
        isLocalCached -> AudioSignalColors.BitPerfectGreen to "Offline Copy · Playing locally"
        !isNetworkOnline && bufferAheadSec > 3L -> Color(0xFFF59E0B) to "Offline · ${bufferAheadSec}s preloaded"
        !isNetworkOnline -> Color(0xFFEF4444) to "Offline · Connection lost"
        bufferAheadSec >= 20L -> AudioSignalColors.BitPerfectGreen to "Healthy · ${bufferAheadSec}s buffered"
        bufferAheadSec > 0L -> Color(0xFF38BDF8) to "Streaming · ${bufferAheadSec}s buffered"
        else -> Color(0xFFF59E0B) to "Connecting to $serverName"
    }
    val modeLabel = when {
        isLocalCached -> "Downloaded Offline"
        cloudCellularQuality == CloudCellularQuality.LOSSLESS -> "Original Lossless"
        else -> "Wi-Fi Lossless / Cellular ${cloudCellularQuality.label}"
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(0.75.dp, healthDotColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(healthDotColor)
                )
                Text(
                    text = "Cloud Stream Health",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            AudioInfoRow("Cloud Source", "$serverName ($protocol)")
            AudioInfoRow("Stream Health", healthLabel)
            AudioInfoRow("Stream Mode", modeLabel)
        }
    }
}

@Composable
private fun SignalChainHopRow(
    step: String,
    title: String,
    detail: String,
    subDetail: String? = null,
    accent: Color,
    titleColor: Color? = null,
    detailColor: Color? = null,
    highlightSub: Boolean = false,
    showConnector: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(28.dp)
                .padding(top = 1.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = step,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
            }
            if (showConnector) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .width(1.5.dp)
                        .height(26.dp)
                        .background(accent.copy(alpha = 0.32f))
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (showConnector) 10.dp else 2.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (titleColor != null) FontWeight.SemiBold else FontWeight.Medium,
                color = titleColor ?: MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (detailColor != null) FontWeight.SemiBold else FontWeight.Medium,
                color = detailColor ?: MaterialTheme.colorScheme.onBackground,
                softWrap = true
            )
            if (!subDetail.isNullOrBlank()) {
                Text(
                    text = subDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (highlightSub) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    softWrap = true
                )
            }
        }
    }
}

@Composable
private fun AudioInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}
