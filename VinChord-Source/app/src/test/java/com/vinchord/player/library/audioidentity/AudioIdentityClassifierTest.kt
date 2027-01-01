package com.vinchord.player.library.audioidentity

import com.vinchord.player.audio.decoder.AudioCodec
import com.vinchord.player.audio.decoder.AudioContainer
import com.vinchord.player.audio.decoder.DecoderInfo
import com.vinchord.player.audio.pcm.ChannelLayout
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.playback.AudioOutputStatus
import com.vinchord.player.playback.BitPerfectStatus
import com.vinchord.player.playback.AudioSourceFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioIdentityClassifierTest {

    private fun buildFlacHeader(sampleRate: Int, channels: Int, bitDepth: Int, extraAscii: String = ""): ByteArray {
        val extra = extraAscii.toByteArray(Charsets.ISO_8859_1)
        val out = ByteArray(42 + extra.size)
        out[0] = 'f'.code.toByte(); out[1] = 'L'.code.toByte(); out[2] = 'a'.code.toByte(); out[3] = 'C'.code.toByte()
        out[4] = 0x00 // STREAMINFO
        out[7] = 34
        val chBits = (channels - 1) and 0x07
        val bpsBits = (bitDepth - 1) and 0x1F
        out[18] = ((sampleRate ushr 12) and 0xFF).toByte()
        out[19] = ((sampleRate ushr 4) and 0xFF).toByte()
        out[20] = (((sampleRate and 0x0F) shl 4) or (chBits shl 1) or (bpsBits ushr 4)).toByte()
        out[21] = ((bpsBits and 0x0F) shl 4).toByte()
        System.arraycopy(extra, 0, out, 42, extra.size)
        return out
    }

    private fun buildWavHeader(audioFormat: Int, channels: Int, sampleRate: Int, bitsPerSample: Int): ByteArray {
        val bb = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(Charsets.US_ASCII))
        bb.putInt(36)
        bb.put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.putInt(16)
        bb.putShort(audioFormat.toShort())
        bb.putShort(channels.toShort())
        bb.putInt(sampleRate)
        bb.putInt(sampleRate * channels * (bitsPerSample / 8))
        bb.putShort((channels * (bitsPerSample / 8)).toShort())
        bb.putShort(bitsPerSample.toShort())
        bb.put("data".toByteArray(Charsets.US_ASCII))
        bb.putInt(0)
        return bb.array()
    }

    private fun buildDsfHeader(channels: Int, sampleRate: Int): ByteArray {
        val bb = ByteBuffer.allocate(80).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("DSD ".toByteArray(Charsets.US_ASCII))
        bb.position(28)
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.position(52)
        bb.putInt(channels)
        bb.putInt(sampleRate)
        bb.putInt(1)
        return bb.array()
    }

    private fun buildMp3Header(bitrateIdx: Int, srIdx: Int = 0): ByteArray {
        // MPEG1 Layer III sync: 0xFF 0xFB
        val out = ByteArray(64)
        out[0] = 0xFF.toByte()
        out[1] = 0xFB.toByte()
        out[2] = (((bitrateIdx and 0x0F) shl 4) or ((srIdx and 0x03) shl 2)).toByte()
        out[3] = 0x00 // stereo
        return out
    }

    @Test
    fun flac16Bit44100_isCdQualityAndLossless() {
        val ext = CodecMetadataExtractor.extractFromHeaderBytes(buildFlacHeader(44100, 2, 16))
        val id = AudioQualityClassifier.classify(1L, "content://1", 30_000_000L, 100L, ext)
        assertEquals(AudioCodecId.FLAC, id.codec)
        assertEquals(EncodingClass.LOSSLESS, id.encodingClass)
        assertEquals(QualityClass.CD_QUALITY, id.qualityClass)
        assertEquals(AudioBadgeKind.CD_QUALITY, AudioBadgeResolver.resolve(id).primary)
    }

    @Test
    fun flac24Bit44100_isHiResAndLossless() {
        val ext = CodecMetadataExtractor.extractFromHeaderBytes(buildFlacHeader(44100, 2, 24))
        val id = AudioQualityClassifier.classify(2L, "content://2", 50_000_000L, 100L, ext)
        assertEquals(EncodingClass.LOSSLESS, id.encodingClass)
        assertEquals(QualityClass.HI_RES, id.qualityClass)
        val badges = AudioBadgeResolver.resolve(id, includeSecondary = true)
        assertEquals(AudioBadgeKind.HI_RES, badges.primary)
        assertEquals(AudioBadgeKind.LOSSLESS, badges.secondary)
    }

    @Test
    fun flac24Bit96000And192000_areHiRes() {
        val id96 = AudioQualityClassifier.classify(3L, "content://3", 80_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(buildFlacHeader(96000, 2, 24)))
        val id192 = AudioQualityClassifier.classify(4L, "content://4", 140_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(buildFlacHeader(192000, 2, 24)))
        assertEquals(QualityClass.HI_RES, id96.qualityClass)
        assertEquals(QualityClass.HI_RES, id192.qualityClass)
        assertTrue(id96.isLosslessEncoding && id192.isLosslessEncoding)
    }

    @Test
    fun flac16Bit96000_isHiRes() {
        val id = AudioQualityClassifier.classify(5L, "content://5", 60_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(buildFlacHeader(96000, 2, 16)))
        assertEquals(EncodingClass.LOSSLESS, id.encodingClass)
        assertEquals(QualityClass.HI_RES, id.qualityClass)
    }

    @Test
    fun flac16Bit48000_isLosslessNotHiResNotCd() {
        val id = AudioQualityClassifier.classify(6L, "content://6", 32_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(buildFlacHeader(48000, 2, 16)))
        assertEquals(EncodingClass.LOSSLESS, id.encodingClass)
        assertEquals(QualityClass.LOSSLESS, id.qualityClass)
    }

    @Test
    fun mp3_320And128_areLossy() {
        val ext320 = CodecMetadataExtractor.extractFromHeaderBytes(buildMp3Header(bitrateIdx = 14))
        val id320 = AudioQualityClassifier.classify(7L, "content://7", 8_000_000L, 100L, ext320)
        assertEquals(AudioCodecId.MP3, id320.codec)
        assertEquals(320, id320.bitrateKbps)
        assertEquals(QualityClass.LOSSY, id320.qualityClass)

        val ext128 = CodecMetadataExtractor.extractFromHeaderBytes(buildMp3Header(bitrateIdx = 9))
        val id128 = AudioQualityClassifier.classify(8L, "content://8", 3_000_000L, 100L, ext128)
        assertEquals(128, id128.bitrateKbps)
        assertEquals(QualityClass.LOSSY, id128.qualityClass)
    }

    @Test
    fun m4a_differentiatesAlacVsAac() {
        val alacBuf = ByteBuffer.allocate(96).order(ByteOrder.BIG_ENDIAN).apply {
            position(4); put("ftyp".toByteArray(Charsets.US_ASCII))
            position(20); put("alac".toByteArray(Charsets.US_ASCII))
            position(44); put("alac".toByteArray(Charsets.US_ASCII))
            putInt(52, 0)
            put(57, 24.toByte()) // bitDepth
            put(61, 2.toByte())  // channels
            putInt(72, 96000)    // sampleRate
        }.array()
        val alacId = AudioQualityClassifier.classify(9L, "content://9", 40_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(alacBuf))
        assertEquals(AudioCodecId.ALAC, alacId.codec)
        assertEquals(EncodingClass.LOSSLESS, alacId.encodingClass)
        assertEquals(QualityClass.HI_RES, alacId.qualityClass)

        val aacBuf = ByteBuffer.allocate(64).order(ByteOrder.BIG_ENDIAN).apply {
            position(4); put("ftyp".toByteArray(Charsets.US_ASCII))
            position(20); put("mp4a".toByteArray(Charsets.US_ASCII))
            putShort(40, 2)
            putInt(48, 44100 shl 16)
        }.array()
        val aacId = AudioQualityClassifier.classify(10L, "content://10", 6_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(aacBuf))
        assertEquals(AudioCodecId.AAC, aacId.codec)
        assertEquals(EncodingClass.LOSSY, aacId.encodingClass)
        assertEquals(QualityClass.LOSSY, aacId.qualityClass)
    }

    @Test
    fun wav_pcmVsNonPcm() {
        val pcmWav = AudioQualityClassifier.classify(11L, "content://11", 50_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(buildWavHeader(1, 2, 44100, 16)))
        assertEquals(AudioCodecId.PCM, pcmWav.codec)
        assertEquals(QualityClass.CD_QUALITY, pcmWav.qualityClass)

        // Non-PCM ADPCM WAV (format tag 0x0002) must NOT be treated as valid lossless PCM
        val adpcmWav = AudioQualityClassifier.classify(12L, "content://12", 10_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(buildWavHeader(2, 2, 44100, 4)))
        assertEquals(QualityClass.UNKNOWN, adpcmWav.qualityClass)
    }

    @Test
    fun dsd64AndDsd128_areClassifiedAsDsd() {
        val dsd64 = AudioQualityClassifier.classify(13L, "content://13", 120_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(buildDsfHeader(2, 2_822_400)))
        assertEquals(AudioCodecId.DSD64, dsd64.codec)
        assertEquals(EncodingClass.DSD, dsd64.encodingClass)
        assertEquals(QualityClass.DSD, dsd64.qualityClass)

        val dsd128 = AudioQualityClassifier.classify(14L, "content://14", 240_000_000L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(buildDsfHeader(2, 5_644_800)))
        assertEquals(AudioCodecId.DSD128, dsd128.codec)
        assertEquals(QualityClass.DSD, dsd128.qualityClass)
    }

    @Test
    fun corruptedAndIncompleteFiles_returnUnknown() {
        val corrupted = AudioQualityClassifier.classify(15L, "content://15", 100L, 100L, CodecMetadataExtractor.extractFromHeaderBytes(byteArrayOf(0x01, 0x02, 0x03)))
        assertEquals(QualityClass.UNKNOWN, corrupted.qualityClass)
        assertNull(AudioBadgeResolver.resolve(corrupted).primary)
    }

    @Test
    fun lossyToFlacTranscode_isNotPromotedToAuthenticHiRes() {
        val transcodeBytes = buildFlacHeader(96000, 2, 24, extraAscii = "LAME3.100 transcoded from mp3")
        val ext = CodecMetadataExtractor.extractFromHeaderBytes(transcodeBytes)
        val id = AudioQualityClassifier.classify(16L, "content://16", 60_000_000L, 100L, ext)
        assertTrue(id.suspiciousTranscodeFlag)
        assertEquals(ProvenanceConfidence.FORMAT_INFERRED, id.provenanceConfidence)
        assertEquals(QualityClass.LOSSLESS, id.qualityClass)
    }

    @Test
    fun playbackOutputInfo_doesNotOverwriteSourceAudioIdentity() {
        val sourceId = AudioQualityClassifier.classify(
            17L, "content://17", 80_000_000L, 100L,
            CodecMetadataExtractor.extractFromHeaderBytes(buildFlacHeader(96000, 2, 24))
        )
        val decoderInfo = DecoderInfo(
            codec = AudioCodec.FLAC,
            container = AudioContainer.FLAC,
            sampleRate = 96000,
            channelCount = 2,
            channelLayout = ChannelLayout.STEREO,
            bitsPerSample = 24,
            decodedSampleFormat = PcmSampleFormat.FLOAT_32,
            durationUs = 180_000_000L,
            bitrate = 2_900_000L,
            isLossless = true,
            isNativeDecoder = true,
            decoderName = "Media3FLAC"
        )
        val outputStatus = AudioOutputStatus(
            sourceFormat = AudioSourceFormat(sampleRateHz = 96000, bitDepth = 24),
            reportedOutputPathLabel = "Android Mixer (Resampled 48 kHz)",
            bitPerfectStatus = BitPerfectStatus.REQUESTED_FALLBACK
        )
        val outputInfo = DecoderMetadataProvider.buildPlaybackOutputInfo(outputStatus, sourceId, decoderInfo)
        assertEquals(QualityClass.HI_RES, outputInfo.sourceIdentity?.qualityClass)
        assertFalse(outputInfo.isBitPerfectVerified)
        assertTrue(outputInfo.isResampled)
    }
}
