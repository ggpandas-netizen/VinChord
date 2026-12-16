package com.vinchord.player.library.audioidentity

import androidx.compose.runtime.Immutable
import com.vinchord.player.data.local.TrackEntity

enum class AudioBadgeKind(val label: String) {
    HI_RES("Hi-Res"),
    LOSSLESS("Lossless"),
    CD_QUALITY("CD"),
    LOSSY("Lossy"),
    DSD("DSD")
}

@Immutable
data class ResolvedAudioBadges(
    val primary: AudioBadgeKind? = null,
    val secondary: AudioBadgeKind? = null
) {
    val isEmpty: Boolean get() = primary == null
}

object AudioBadgeResolver {

    fun resolve(identity: AudioIdentity?, includeSecondary: Boolean = false): ResolvedAudioBadges {
        if (identity == null) return ResolvedAudioBadges()
        return when (identity.qualityClass) {
            QualityClass.HI_RES -> ResolvedAudioBadges(
                primary = AudioBadgeKind.HI_RES,
                secondary = if (includeSecondary && identity.isLosslessEncoding) AudioBadgeKind.LOSSLESS else null
            )
            QualityClass.CD_QUALITY -> ResolvedAudioBadges(
                primary = AudioBadgeKind.CD_QUALITY,
                secondary = if (includeSecondary && identity.isLosslessEncoding) AudioBadgeKind.LOSSLESS else null
            )
            QualityClass.LOSSLESS -> ResolvedAudioBadges(primary = AudioBadgeKind.LOSSLESS)
            QualityClass.LOSSY -> ResolvedAudioBadges(primary = AudioBadgeKind.LOSSY)
            QualityClass.DSD -> ResolvedAudioBadges(primary = AudioBadgeKind.DSD)
            QualityClass.UNKNOWN -> ResolvedAudioBadges()
        }
    }

    /**
     * Fast synchronous fallback classifier from [TrackEntity] fields so song rows never flicker
     * while async header verification completes and persists to Room.
     */
    fun resolveQuick(track: TrackEntity, cachedIdentity: AudioIdentity? = null, includeSecondary: Boolean = false): ResolvedAudioBadges {
        if (cachedIdentity != null) return resolve(cachedIdentity, includeSecondary)
        val codec = AudioFileInspector.parseCodecHint(track.codec, track.container)
        val container = AudioFileInspector.parseContainerHint(track.container, track.codec)
        val extracted = ExtractedCodecMetadata(
            container = container,
            codec = codec,
            sampleRateHz = track.sampleRateHz,
            bitDepth = track.bitDepth,
            channelCount = track.channelCount,
            bitrateKbps = track.bitrateKbps,
            verificationState = if (codec != AudioCodecId.UNKNOWN) VerificationState.HEADER_VERIFIED else VerificationState.UNVERIFIED,
            provenanceConfidence = ProvenanceConfidence.FORMAT_INFERRED
        )
        val classified = AudioQualityClassifier.classify(
            mediaId = track.id,
            fileUri = track.contentUri,
            fileSizeBytes = track.fileSizeBytes,
            lastModifiedMs = track.dateModified,
            extracted = extracted
        )
        return resolve(classified, includeSecondary)
    }
}
