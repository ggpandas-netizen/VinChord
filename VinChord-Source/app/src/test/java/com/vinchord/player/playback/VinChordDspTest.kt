package com.vinchord.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(UnstableApi::class)
class VinChordDspTest {

    @Test
    fun neutralDspConfigHasNoActiveProcessing() {
        val cfg = DspConfig()
        assertFalse(cfg.hasActiveProcessing())
        assertEquals(1.0f, cfg.combinedGainLinear(), 0.001f)
    }

    @Test
    fun bitPerfectBypassDisablesAllDspStages() {
        val cfg = DspConfig(
            bypassedForBitPerfect = true,
            preampDb = 6f,
            replayGainDb = -4f,
            balance = 0.5f,
            monoDownmix = true,
            swapChannels = true
        )
        assertFalse(cfg.hasActiveProcessing())
    }

    @Test
    fun softLimiterPreventsExceedingFullScale() {
        val belowKnee = VinChordDspAudioProcessor.softLimit(0.5f)
        assertEquals(0.5f, belowKnee, 0.0001f)

        val hotSignal = VinChordDspAudioProcessor.softLimit(2.5f)
        assertTrue(hotSignal < 1.0f)
        assertTrue(hotSignal > 0.89f)
    }

    @Test
    fun processorAccepts16Bit24Bit32BitAndFloatFormats() {
        val proc = VinChordDspAudioProcessor()
        val formats = listOf(
            AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT),
            AudioProcessor.AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT),
            AudioProcessor.AudioFormat(192_000, 2, C.ENCODING_PCM_32BIT),
            AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)
        )
        for (fmt in formats) {
            val out = proc.configure(fmt)
            assertNotEquals(AudioProcessor.AudioFormat.NOT_SET, out)
            assertEquals(fmt.encoding, out.encoding)
        }
    }

    @Test
    fun processorRoutes24BitPcmThroughEngineWithActiveGain() {
        val proc = VinChordDspAudioProcessor()
        val fmt = AudioProcessor.AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT)
        proc.configure(fmt)
        proc.flush()
        proc.updateConfig(DspConfig(preampDb = -6.0f, limiterEnabled = true))

        // 4 stereo frames of 24-bit packed PCM (3 bytes/sample * 2 ch * 4 frames = 24 bytes)
        val input = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        val sampleVal = 4_000_000 // ~0.477 full scale
        repeat(8) {
            input.put((sampleVal and 0xFF).toByte())
            input.put(((sampleVal ushr 8) and 0xFF).toByte())
            input.put(((sampleVal ushr 16) and 0xFF).toByte())
        }
        input.flip()

        proc.queueInput(input)
        val output = proc.output
        assertEquals(24, output.remaining())
        assertTrue(proc.activeEngineSummary().contains("24-bit PCM"))
    }

    @Test
    fun replayGainResolutionFollowsModeAndFallback() {
        val rg = ReplayGainInfo(trackGainDb = -6.5f, albumGainDb = -4.2f)
        assertEquals(null, rg.resolveGainDb(ReplayGainMode.OFF, fallbackDb = -2f))
        assertEquals(-6.5f, rg.resolveGainDb(ReplayGainMode.TRACK, fallbackDb = -2f))
        assertEquals(-4.2f, rg.resolveGainDb(ReplayGainMode.ALBUM, fallbackDb = -2f))

        val untagged = ReplayGainInfo()
        assertEquals(-2f, untagged.resolveGainDb(ReplayGainMode.TRACK, fallbackDb = -2f))
    }

    @Test
    fun replayGainDbParserHandlesStandardFormats() {
        assertEquals(-7.35f, ReplayGainReader.parseDb("-7.35 dB")!!, 0.001f)
        assertEquals(1.20f, ReplayGainReader.parseDb("+1.20dB")!!, 0.001f)
        assertEquals(null, ReplayGainReader.parseDb("invalid"))
    }

    @Test
    fun unknownSourceRateNeverSelects8kHzUsbMixer() {
        val route = AudioRouteCapabilities(
            routeKind = AudioRouteKind.USB_DAC,
            deviceLabel = "Audiocular Spark",
            isUsb = true,
            reportedSampleRatesHz = listOf(8_000, 16_000, 32_000, 44_100, 48_000, 96_000, 192_000),
            supportedMixerOptions = listOf(8_000, 16_000, 44_100, 48_000, 96_000, 192_000).map { sr ->
                MixerAttributeOption(sr, android.media.AudioFormat.ENCODING_PCM_32BIT, 12, isBitPerfect = false)
            }
        )
        val unknownDecision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 35,
            mode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            source = AudioSourceFormat(container = "FLAC", sampleRateHz = 0, bitDepth = 24, channelCount = 2),
            route = route,
            dspActive = false
        )
        assertEquals(null, unknownDecision.chosenMixer)

        val flac96Decision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 35,
            mode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            source = AudioSourceFormat(container = "FLAC", sampleRateHz = 96_000, bitDepth = 24, channelCount = 2),
            route = route,
            dspActive = false
        )
        assertEquals(96_000, flac96Decision.chosenMixer?.sampleRateHz)
    }
}
