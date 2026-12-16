package com.vinchord.player.library.audioidentity

import android.content.Context
import android.net.Uri
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.CueUriCodec
import java.io.InputStream

/**
 * Header-only asynchronous inspector for local SAF/MediaStore URIs and remote stream metadata.
 * Reads at most 64 KB from the file header (never decodes the full file or downloads remote tracks).
 */
class AudioFileInspector(private val context: Context) {

    fun inspectTrack(track: TrackEntity): AudioIdentity {
        val uri = runCatching { Uri.parse(CueUriCodec.stripFragment(track.contentUri)) }.getOrNull()
        val scheme = uri?.scheme?.lowercase().orEmpty()

        // Remote streams: inspect available metadata without downloading the audio stream
        if (scheme == "http" || scheme == "https" || scheme == "rtsp") {
            return inspectRemoteMetadata(
                mediaId = track.id,
                streamUri = track.contentUri,
                codecName = track.codec,
                containerName = track.container,
                sampleRateHz = track.sampleRateHz,
                bitDepth = track.bitDepth,
                channelCount = track.channelCount,
                bitrateKbps = track.bitrateKbps
            )
        }

        val headerBytes = if (uri != null) readHeaderBytes(uri) else null
        val ext = track.filePath.substringAfterLast('.', "").lowercase()
        val extracted = if (headerBytes != null && headerBytes.isNotEmpty()) {
            val raw = CodecMetadataExtractor.extractFromHeaderBytes(
                bytes = headerBytes,
                fileSizeBytes = track.fileSizeBytes,
                hintExtension = ext
            )
            // Merge missing non-conflicting track metadata (e.g., M4A with moov atom at EOF)
            mergeFallbackTrackMetadata(raw, track)
        } else {
            extractFromTrackMetadataOnly(track)
        }

        return AudioQualityClassifier.classify(
            mediaId = track.id,
            fileUri = track.contentUri,
            fileSizeBytes = track.fileSizeBytes,
            lastModifiedMs = track.dateModified,
            extracted = extracted
        )
    }

    fun inspectRemoteMetadata(
        mediaId: Long,
        streamUri: String,
        codecName: String,
        containerName: String = "",
        sampleRateHz: Int = 0,
        bitDepth: Int = 0,
        channelCount: Int = 0,
        bitrateKbps: Int = 0
    ): AudioIdentity {
        val codec = parseCodecHint(codecName, containerName)
        val extracted = ExtractedCodecMetadata(
            container = AudioContainerFormat.REMOTE_STREAM,
            codec = codec,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            channelCount = channelCount,
            bitrateKbps = bitrateKbps,
            encodingMode = when (codec.encodingClass) {
                EncodingClass.LOSSLESS -> EncodingMode.LOSSLESS_PACKED
                EncodingClass.DSD -> EncodingMode.DSD_1BIT
                EncodingClass.LOSSY -> EncodingMode.VBR
                EncodingClass.UNKNOWN -> EncodingMode.UNKNOWN
            },
            verificationState = if (codec != AudioCodecId.UNKNOWN) {
                VerificationState.TRACK_METADATA_ONLY
            } else {
                VerificationState.UNVERIFIED
            },
            provenanceConfidence = if (codec != AudioCodecId.UNKNOWN) {
                ProvenanceConfidence.FORMAT_INFERRED
            } else {
                ProvenanceConfidence.UNKNOWN_PROVENANCE
            }
        )
        return AudioQualityClassifier.classify(
            mediaId = mediaId,
            fileUri = streamUri,
            fileSizeBytes = 0L,
            lastModifiedMs = 0L,
            extracted = extracted
        )
    }

    private fun readHeaderBytes(uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            readUpTo(stream, MAX_HEADER_BYTES)
        }
    }.getOrNull()

    private fun readUpTo(input: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(maxBytes)
        var offset = 0
        while (offset < maxBytes) {
            val read = input.read(buffer, offset, maxBytes - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == maxBytes) buffer else buffer.copyOf(offset)
    }

    private fun mergeFallbackTrackMetadata(
        raw: ExtractedCodecMetadata,
        track: TrackEntity
    ): ExtractedCodecMetadata {
        val mergedCodec = if (raw.codec == AudioCodecId.UNKNOWN && raw.verificationState != VerificationState.CORRUPTED) {
            parseCodecHint(track.codec, track.container)
        } else raw.codec

        val mergedRate = if (raw.sampleRateHz > 0) raw.sampleRateHz else track.sampleRateHz
        val mergedDepth = if (raw.bitDepth > 0) raw.bitDepth else track.bitDepth
        val mergedCh = if (raw.channelCount > 0) raw.channelCount else track.channelCount
        val mergedBitrate = if (raw.bitrateKbps > 0) raw.bitrateKbps else track.bitrateKbps
        val mergedState = if (raw.codec == AudioCodecId.UNKNOWN && mergedCodec != AudioCodecId.UNKNOWN) {
            VerificationState.TRACK_METADATA_ONLY
        } else raw.verificationState

        return raw.copy(
            codec = mergedCodec,
            sampleRateHz = mergedRate,
            bitDepth = mergedDepth,
            channelCount = mergedCh,
            bitrateKbps = mergedBitrate,
            verificationState = mergedState
        )
    }

    private fun extractFromTrackMetadataOnly(track: TrackEntity): ExtractedCodecMetadata {
        val codec = parseCodecHint(track.codec, track.container)
        val container = parseContainerHint(track.container, track.codec)
        return ExtractedCodecMetadata(
            container = container,
            codec = codec,
            sampleRateHz = track.sampleRateHz,
            bitDepth = track.bitDepth,
            channelCount = track.channelCount,
            bitrateKbps = track.bitrateKbps,
            encodingMode = when (codec.encodingClass) {
                EncodingClass.LOSSLESS -> EncodingMode.LOSSLESS_PACKED
                EncodingClass.DSD -> EncodingMode.DSD_1BIT
                EncodingClass.LOSSY -> EncodingMode.CBR
                EncodingClass.UNKNOWN -> EncodingMode.UNKNOWN
            },
            verificationState = if (codec != AudioCodecId.UNKNOWN) VerificationState.TRACK_METADATA_ONLY else VerificationState.UNVERIFIED,
            provenanceConfidence = if (codec != AudioCodecId.UNKNOWN) ProvenanceConfidence.FORMAT_INFERRED else ProvenanceConfidence.UNKNOWN_PROVENANCE
        )
    }

    companion object {
        private const val MAX_HEADER_BYTES = 64 * 1024

        fun parseCodecHint(codecRaw: String, containerRaw: String): AudioCodecId {
            val c = codecRaw.lowercase().trim()
            val ct = containerRaw.lowercase().trim()
            return when {
                "dsd512" in c -> AudioCodecId.DSD512
                "dsd256" in c -> AudioCodecId.DSD256
                "dsd128" in c -> AudioCodecId.DSD128
                "dsd64" in c -> AudioCodecId.DSD64
                "dsd" in c || ct == "dsf" || ct == "dff" -> AudioCodecId.DSD_OTHER
                "flac" in c || ct == "flac" -> AudioCodecId.FLAC
                "alac" in c -> AudioCodecId.ALAC
                "ape" in c || "monkey" in c || ct == "ape" -> AudioCodecId.APE
                "wavpack" in c || "wv" == c || ct == "wv" -> AudioCodecId.WAVPACK
                "pcm" in c || ct == "wav" || ct == "aiff" || ct == "aif" -> AudioCodecId.PCM
                "opus" in c || ct == "opus" -> AudioCodecId.OPUS
                "vorbis" in c || ct == "ogg" -> AudioCodecId.VORBIS
                "aac" in c || "mp4a" in c || ct == "aac" -> AudioCodecId.AAC
                "mp3" in c || "mpeg" in c || ct == "mp3" -> AudioCodecId.MP3
                else -> AudioCodecId.UNKNOWN
            }
        }

        fun parseContainerHint(containerRaw: String, codecRaw: String): AudioContainerFormat {
            val ct = containerRaw.lowercase().trim()
            val c = codecRaw.lowercase().trim()
            return when {
                ct == "flac" || "flac" in c -> AudioContainerFormat.FLAC
                ct == "wav" -> AudioContainerFormat.WAV
                ct == "aiff" || ct == "aif" -> AudioContainerFormat.AIFF
                ct == "m4a" || ct == "mp4" || "alac" in c -> AudioContainerFormat.MP4_M4A
                ct == "mp3" -> AudioContainerFormat.MP3
                ct == "ogg" || ct == "opus" -> AudioContainerFormat.OGG
                ct == "ape" -> AudioContainerFormat.APE
                ct == "wv" || ct == "wavpack" -> AudioContainerFormat.WAVPACK
                ct == "dsf" -> AudioContainerFormat.DSF
                ct == "dff" -> AudioContainerFormat.DFF
                else -> AudioContainerFormat.UNKNOWN
            }
        }
    }
}
