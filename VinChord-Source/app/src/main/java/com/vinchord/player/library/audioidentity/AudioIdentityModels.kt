package com.vinchord.player.library.audioidentity

import androidx.compose.runtime.Immutable

const val AUDIO_IDENTITY_ANALYSIS_VERSION = 1

enum class AudioContainerFormat(val label: String) {
    FLAC("FLAC"),
    WAV("WAV"),
    AIFF("AIFF"),
    MP4_M4A("MP4 / M4A"),
    MP3("MP3"),
    OGG("OGG"),
    APE("APE"),
    WAVPACK("WavPack"),
    DSF("DSF"),
    DFF("DFF"),
    WEBM_MKV("Matroska"),
    REMOTE_STREAM("Stream"),
    UNKNOWN("Unknown")
}

enum class AudioCodecId(val label: String, val encodingClass: EncodingClass) {
    FLAC("FLAC", EncodingClass.LOSSLESS),
    ALAC("ALAC", EncodingClass.LOSSLESS),
    PCM("PCM", EncodingClass.LOSSLESS),
    IEEE_FLOAT_PCM("PCM Float", EncodingClass.LOSSLESS),
    APE("Monkey's Audio", EncodingClass.LOSSLESS),
    WAVPACK("WavPack", EncodingClass.LOSSLESS),
    MP3("MP3", EncodingClass.LOSSY),
    AAC("AAC", EncodingClass.LOSSY),
    VORBIS("Vorbis", EncodingClass.LOSSY),
    OPUS("Opus", EncodingClass.LOSSY),
    DSD64("DSD64", EncodingClass.DSD),
    DSD128("DSD128", EncodingClass.DSD),
    DSD256("DSD256", EncodingClass.DSD),
    DSD512("DSD512", EncodingClass.DSD),
    DSD_OTHER("DSD", EncodingClass.DSD),
    UNKNOWN("Unknown", EncodingClass.UNKNOWN)
}

enum class EncodingClass(val label: String) {
    LOSSLESS("Lossless"),
    LOSSY("Lossy"),
    DSD("DSD"),
    UNKNOWN("Unknown")
}

enum class QualityClass(val label: String) {
    HI_RES("Hi-Res"),
    CD_QUALITY("CD Quality"),
    LOSSLESS("Lossless"),
    LOSSY("Lossy"),
    DSD("DSD"),
    UNKNOWN("Unknown")
}

enum class EncodingMode(val label: String) {
    CBR("CBR"),
    VBR("VBR"),
    ABR("ABR"),
    LOSSLESS_PACKED("Lossless"),
    UNCOMPRESSED_PCM("Uncompressed PCM"),
    DSD_1BIT("1-bit PDM"),
    UNKNOWN("Unknown")
}

enum class VerificationState(val label: String) {
    DECODER_VERIFIED("Decoder Verified"),
    HEADER_VERIFIED("Header Verified"),
    TRACK_METADATA_ONLY("Metadata Only"),
    CORRUPTED("Corrupted"),
    UNSUPPORTED("Unsupported"),
    UNVERIFIED("Unverified")
}

enum class ProvenanceConfidence(val label: String) {
    VERIFIED_SOURCE_METADATA("Verified Source Metadata"),
    CONTAINER_VERIFIED("Container Verified"),
    FORMAT_INFERRED("Format Inferred"),
    UNKNOWN_PROVENANCE("Unknown Provenance")
}

@Immutable
data class ExtractedCodecMetadata(
    val container: AudioContainerFormat = AudioContainerFormat.UNKNOWN,
    val codec: AudioCodecId = AudioCodecId.UNKNOWN,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channelCount: Int = 0,
    val channelLayoutLabel: String = "",
    val bitrateKbps: Int = 0,
    val encodingMode: EncodingMode = EncodingMode.UNKNOWN,
    val verificationState: VerificationState = VerificationState.UNVERIFIED,
    val provenanceConfidence: ProvenanceConfidence = ProvenanceConfidence.UNKNOWN_PROVENANCE,
    val suspiciousTranscodeFlag: Boolean = false,
    val codecSpecificNotes: String = ""
)

@Immutable
data class AudioIdentity(
    val mediaId: Long,
    val fileUri: String,
    val fileSizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
    val container: AudioContainerFormat = AudioContainerFormat.UNKNOWN,
    val codec: AudioCodecId = AudioCodecId.UNKNOWN,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channelCount: Int = 0,
    val channelLayoutLabel: String = "",
    val bitrateKbps: Int = 0,
    val encodingMode: EncodingMode = EncodingMode.UNKNOWN,
    val encodingClass: EncodingClass = EncodingClass.UNKNOWN,
    val qualityClass: QualityClass = QualityClass.UNKNOWN,
    val verificationState: VerificationState = VerificationState.UNVERIFIED,
    val provenanceConfidence: ProvenanceConfidence = ProvenanceConfidence.UNKNOWN_PROVENANCE,
    val suspiciousTranscodeFlag: Boolean = false,
    val codecSpecificNotes: String = "",
    val analysisVersion: Int = AUDIO_IDENTITY_ANALYSIS_VERSION
) {
    val isLosslessEncoding: Boolean
        get() = encodingClass == EncodingClass.LOSSLESS

    val formattedSampleRate: String
        get() = when {
            sampleRateHz >= 1_000_000 -> String.format("%.2f MHz", sampleRateHz / 1_000_000.0)
            sampleRateHz > 0 && sampleRateHz % 1000 == 0 -> "${sampleRateHz / 1000} kHz"
            sampleRateHz > 0 -> String.format("%.1f kHz", sampleRateHz / 1000.0)
            else -> "Unknown"
        }

    val formattedChannels: String
        get() = channelLayoutLabel.ifBlank {
            when (channelCount) {
                1 -> "Mono (1.0)"
                2 -> "Stereo (2.0)"
                6 -> "5.1 Surround"
                8 -> "7.1 Surround"
                in 3..16 -> "$channelCount ch"
                else -> "Unknown"
            }
        }
}

/**
 * Strictly separate playback & hardware output model.
 * Never overwrites [AudioIdentity] and never infers hardware output quality from source metadata.
 */
@Immutable
data class PlaybackOutputInfo(
    val sourceIdentity: AudioIdentity? = null,
    val decoderPcmSampleRateHz: Int = 0,
    val decoderPcmBitDepth: Int = 0,
    val outputSampleRateHz: Int = 0,
    val outputBitDepth: Int = 0,
    val isResampled: Boolean = false,
    val isBitPerfectVerified: Boolean = false,
    val dacDeviceLabel: String = "",
    val driverStateLabel: String = "",
    val dspSummary: String = ""
)
