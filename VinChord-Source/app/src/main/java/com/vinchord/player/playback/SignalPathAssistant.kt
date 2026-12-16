package com.vinchord.player.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

enum class SignalPathVerdict {
    IDLE,
    BIT_PERFECT_ATTEMPT,
    HI_RES_ACTIVE,
    RESAMPLED_OR_LIMITED,
    STANDARD_SOURCE
}

@Immutable
data class SignalPathDiagnosis(
    val verdict: SignalPathVerdict,
    val headline: String,
    val explanation: String,
    val bottleneck: String? = null,
    val actionableFixes: List<String> = emptyList()
)

/**
 * Pure diagnostic assistant answering "Why isn't this hi-res?" honestly from live
 * [AudioOutputStatus] telemetry without making unverified hardware claims.
 */
object SignalPathAssistant {

    private val DSD_LABELS = setOf("DSD", "DSF", "DFF", "DSD64", "DSD128", "DSD256", "DSD512")

    fun analyze(status: AudioOutputStatus): SignalPathDiagnosis {
        val src = status.sourceFormat
        if (src.sampleRateHz <= 0 && src.codec.isBlank() && src.container.isBlank()) {
            return SignalPathDiagnosis(
                verdict = SignalPathVerdict.IDLE,
                headline = "No active track",
                explanation = "Play any track to inspect sample rate, bit depth, DSP stages, and output bottlenecks."
            )
        }

        val isDsdSource = src.codec.uppercase() in DSD_LABELS || src.container.uppercase() in DSD_LABELS
        val isHiResSource = isDsdSource || src.sampleRateHz > 48_000 || (src.bitDepth >= 24 && src.sampleRateHz >= 44_100)
        val dspActive = !status.activeDspSummary.startsWith("None", ignoreCase = true) &&
            !status.activeDspSummary.contains("Bypassed", ignoreCase = true) &&
            status.activeDspSummary.isNotBlank()
        val outRate = status.actualOutputSampleRateHz
        val downsampled = outRate > 0 && src.sampleRateHz > outRate

        // 1. Standard CD / lossy source
        if (!isHiResSource) {
            return SignalPathDiagnosis(
                verdict = SignalPathVerdict.STANDARD_SOURCE,
                headline = "Standard-resolution source (${src.displaySummary()})",
                explanation = "The file itself is 16-bit / ≤48 kHz. VinChord plays it cleanly without artificial upsampling.",
                bottleneck = if (status.route.routeKind == AudioRouteKind.BLUETOOTH) "Bluetooth wireless link" else null,
                actionableFixes = listOf(
                    "Play a 24-bit FLAC/ALAC/WAV or DSD master to exercise the Hi-Res path."
                )
            )
        }

        // 2. Bluetooth bottleneck on Hi-Res source
        if (status.route.routeKind == AudioRouteKind.BLUETOOTH) {
            val codecName = status.bluetoothCodecInfo?.codecName ?: "Bluetooth"
            return SignalPathDiagnosis(
                verdict = SignalPathVerdict.RESAMPLED_OR_LIMITED,
                headline = "Limited by $codecName wireless transport",
                explanation = "Your source is Hi-Res (${src.displaySummary()}), but Bluetooth compresses audio before reaching your headphones.",
                bottleneck = "$codecName wireless codec",
                actionableFixes = listOf(
                    "Use a wired USB DAC or 3.5 mm output for lossless Hi-Res playback.",
                    "If staying wireless, switch to LDAC (990 kbps) in Android Bluetooth settings if supported."
                )
            )
        }

        // 3. Active DSP preventing bit-perfect bypass
        if (dspActive && status.outputMode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
            return SignalPathDiagnosis(
                verdict = SignalPathVerdict.RESAMPLED_OR_LIMITED,
                headline = "DSP is active in the signal chain",
                explanation = "Active processing (${status.activeDspSummary}) modifies PCM samples, so strict bit-perfect bypass cannot engage.",
                bottleneck = status.activeDspSummary,
                actionableFixes = listOf(
                    "Disable EQ, Preamp, ReplayGain, and Crossfeed for a bit-perfect attempt where supported.",
                    "Or keep Float64 DSP active if you prefer your current headphone tuning."
                )
            )
        }

        // 4. Android mixer resampling a Hi-Res source down to 48 kHz
        if (downsampled) {
            val fixes = mutableListOf<String>()
            if (status.route.isUsb) {
                fixes.add("Try Audio Driver → USB Exclusive (Experimental) or Hi-Res Direct to attempt native ${src.sampleRateHz / 1000} kHz output.")
            } else {
                fixes.add("Connect a Hi-Res USB DAC to bypass the phone's 48 kHz Android AudioFlinger mixer.")
            }
            if (dspActive) {
                fixes.add("Turn off active DSP (${status.activeDspSummary}) to allow direct output where supported.")
            }
            return SignalPathDiagnosis(
                verdict = SignalPathVerdict.RESAMPLED_OR_LIMITED,
                headline = "Android mixer resampled ${src.sampleRateHz / 1000} kHz → ${outRate / 1000} kHz",
                explanation = "The current output route reported ${outRate / 1000} kHz instead of the source's ${src.sampleRateHz / 1000} kHz.",
                bottleneck = "OS mixer rate cap (${outRate / 1000} kHz)",
                actionableFixes = fixes
            )
        }

        // 5. Bit-perfect attempt active
        if (status.bitPerfectStatus == BitPerfectStatus.REQUESTED_AND_ACCEPTED
        ) {
            return SignalPathDiagnosis(
                verdict = SignalPathVerdict.BIT_PERFECT_ATTEMPT,
                headline = "Bit-perfect attempt active (${src.displaySummary()})",
                explanation = "DSP is bypassed and VinChord is sending native-rate audio to ${status.route.cleanDeviceName()}.",
                actionableFixes = emptyList()
            )
        }

        // 6. Hi-Res active (with or without Float64 DSP)
        val fixes = if (status.route.isUsb && !dspActive) {
            listOf("Enable Bit-Perfect output mode in Audio Driver settings to attempt direct hardware bypass where supported.")
        } else {
            emptyList()
        }
        return SignalPathDiagnosis(
            verdict = SignalPathVerdict.HI_RES_ACTIVE,
            headline = "Hi-Res path active (${src.displaySummary()})",
            explanation = if (dspActive) {
                "Running through VinChord's 64-bit Float64 DSP pipeline (${status.activeDspSummary}) at full source resolution."
            } else {
                "Playing at Hi-Res quality on ${status.route.cleanDeviceName()}."
            },
            actionableFixes = fixes
        )
    }
}

@Composable
fun SignalPathAssistantCard(
    status: AudioOutputStatus,
    modifier: Modifier = Modifier
) {
    val diagnosis = remember(status) { SignalPathAssistant.analyze(status) }
    val badgeColor = when (diagnosis.verdict) {
        SignalPathVerdict.BIT_PERFECT_ATTEMPT,
        SignalPathVerdict.HI_RES_ACTIVE -> MaterialTheme.colorScheme.primary
        SignalPathVerdict.RESAMPLED_OR_LIMITED -> MaterialTheme.colorScheme.tertiary
        SignalPathVerdict.STANDARD_SOURCE,
        SignalPathVerdict.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Why isn't this hi-res?",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeColor
                )
                diagnosis.bottleneck?.let { bn ->
                    Text(
                        text = bn,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = diagnosis.headline,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = diagnosis.explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            diagnosis.actionableFixes.forEach { fix ->
                Text(
                    text = "• $fix",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}
