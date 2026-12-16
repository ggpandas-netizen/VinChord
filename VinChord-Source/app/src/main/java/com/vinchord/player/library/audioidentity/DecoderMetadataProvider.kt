package com.vinchord.player.library.audioidentity

import com.vinchord.player.audio.decoder.AudioCodec
import com.vinchord.player.audio.decoder.AudioContainer
import com.vinchord.player.audio.decoder.DecoderInfo
import com.vinchord.player.playback.AudioOutputStatus
import com.vinchord.player.playback.BitPerfectStatus

/**
 * Unified metadata contract bridging existing decoders ([DecoderInfo]) and playback output
 * telemetry ([AudioOutputStatus]) without duplicating or replacing any decoder implementation.
 * Strictly separates parsed source metadata, decoder-confirmed properties, playback PCM output,
 * and hardware DAC output.
 */
data class UnifiedAudioMetadataContract(
    val parsedSource: AudioIdentity?,
    val decoderConfirmed: ExtractedCodecMetadata?,
    val playbackOutput: PlaybackOutputInfo
)

object DecoderMetadataProvider {

    fun fromDecoderInfo(info: DecoderInfo): ExtractedCodecMetadata {
        val codec = when (info.codec) {
            AudioCodec.FLAC -> AudioCodecId.FLAC
            AudioCodec.ALAC -> AudioCodecId.ALAC
            AudioCodec.PCM_WAV, AudioCodec.PCM_AIFF -> AudioCodecId.PCM
            AudioCodec.MP3 -> AudioCodecId.MP3
            AudioCodec.AAC -> AudioCodecId.AAC
            AudioCodec.VORBIS -> AudioCodecId.VORBIS
            AudioCodec.OPUS -> AudioCodecId.OPUS
            AudioCodec.UNKNOWN -> AudioCodecId.UNKNOWN
        }
        val container = when (info.container) {
            AudioContainer.FLAC -> AudioContainerFormat.FLAC
            AudioContainer.WAV -> AudioContainerFormat.WAV
            AudioContainer.AIFF -> AudioContainerFormat.AIFF
            AudioContainer.MP3 -> AudioContainerFormat.MP3
            AudioContainer.MP4_M4A -> AudioContainerFormat.MP4_M4A
            AudioContainer.OGG -> AudioContainerFormat.OGG
            AudioContainer.UNKNOWN -> AudioContainerFormat.UNKNOWN
        }
        return ExtractedCodecMetadata(
            container = container,
            codec = codec,
            sampleRateHz = info.sampleRate,
            bitDepth = info.bitsPerSample ?: 0,
            channelCount = info.channelCount,
            channelLayoutLabel = info.channelLayout.name,
            bitrateKbps = ((info.bitrate ?: 0L) / 1000L).toInt(),
            encodingMode = if (info.isLossless) EncodingMode.LOSSLESS_PACKED else EncodingMode.VBR,
            verificationState = VerificationState.DECODER_VERIFIED,
            provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA,
            codecSpecificNotes = "Decoder: ${info.decoderName}"
        )
    }

    /**
     * Builds a strictly separate [PlaybackOutputInfo] from live [AudioOutputStatus].
     * Only marks [PlaybackOutputInfo.isBitPerfectVerified] = true when the complete path is verified.
     */
    fun buildPlaybackOutputInfo(
        outputStatus: AudioOutputStatus,
        sourceIdentity: AudioIdentity?,
        decoderInfo: DecoderInfo? = null
    ): PlaybackOutputInfo {
        val isBpVerified = outputStatus.bitPerfectStatus == BitPerfectStatus.REQUESTED_AND_ACCEPTED
        val decoderSr = decoderInfo?.sampleRate ?: outputStatus.sourceFormat.sampleRateHz
        val decoderBits = decoderInfo?.bitsPerSample ?: outputStatus.sourceFormat.bitDepth
        val outSr = outputStatus.sourceFormat.sampleRateHz
        val outBits = outputStatus.sourceFormat.bitDepth
        val resampled = !isBpVerified &&
            outputStatus.reportedOutputPathLabel.contains("Resampl", ignoreCase = true)

        return PlaybackOutputInfo(
            sourceIdentity = sourceIdentity,
            decoderPcmSampleRateHz = decoderSr,
            decoderPcmBitDepth = decoderBits,
            outputSampleRateHz = outSr,
            outputBitDepth = outBits,
            isResampled = resampled,
            isBitPerfectVerified = isBpVerified,
            dacDeviceLabel = outputStatus.route.deviceLabel,
            driverStateLabel = outputStatus.activeDriverLabel.ifBlank { outputStatus.reportedOutputPathLabel },
            dspSummary = outputStatus.activeDspSummary
        )
    }
}
