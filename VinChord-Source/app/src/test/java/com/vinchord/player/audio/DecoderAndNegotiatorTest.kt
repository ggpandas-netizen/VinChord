package com.vinchord.player.audio

import com.vinchord.player.audio.decoder.AudioCodec
import com.vinchord.player.audio.decoder.AudioContainer
import com.vinchord.player.audio.decoder.AudioDecoder
import com.vinchord.player.audio.decoder.AudioSource
import com.vinchord.player.audio.decoder.DecodeResult
import com.vinchord.player.audio.decoder.DecoderFactory
import com.vinchord.player.audio.decoder.DecoderInfo
import com.vinchord.player.audio.decoder.DecoderRegistry
import com.vinchord.player.audio.decoder.SeekResult
import com.vinchord.player.audio.dsp.AudioEngineConfig
import com.vinchord.player.audio.dsp.EqBandConfig
import com.vinchord.player.audio.output.OutputBackendType
import com.vinchord.player.audio.output.OutputNegotiator
import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.ChannelLayout
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.pipeline.GaplessCoordinator
import com.vinchord.player.playback.AudioOutputMode
import com.vinchord.player.playback.AudioRouteCapabilities
import com.vinchord.player.playback.AudioRouteKind
import com.vinchord.player.playback.ResamplingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoderAndNegotiatorTest {

    private class FakeDecoder(
        private val info: DecoderInfo,
        private val shouldFailOpen: Boolean = false
    ) : AudioDecoder {
        var closed = false
        override fun open(source: AudioSource): DecoderInfo {
            if (shouldFailOpen) throw IllegalStateException("Unsupported format")
            return info
        }
        override fun read(output: AudioBlock): DecodeResult = DecodeResult.EndOfStream
        override fun seekTo(positionUs: Long): SeekResult = SeekResult.Ok(positionUs)
        override fun flush() {}
        override fun getInfo(): DecoderInfo = info
        override fun isSeekable(): Boolean = true
        override fun close() { closed = true }
    }

    private fun sampleInfo(rate: Int = 96_000, fmt: PcmSampleFormat = PcmSampleFormat.PCM_24_PACKED) = DecoderInfo(
        codec = AudioCodec.FLAC,
        container = AudioContainer.FLAC,
        sampleRate = rate,
        channelCount = 2,
        channelLayout = ChannelLayout.STEREO,
        bitsPerSample = 24,
        decodedSampleFormat = fmt,
        durationUs = 180_000_000L,
        bitrate = 2_600_000L,
        isLossless = true,
        isNativeDecoder = true,
        decoderName = "TestDecoder"
    )

    @Test
    fun decoderRegistryFallsBackAndReportsReason() {
        val primary = object : DecoderFactory {
            override val name = "PrimaryBroken"
            override val priority = 10
            override fun supports(source: AudioSource) = true
            override fun create() = FakeDecoder(sampleInfo(), shouldFailOpen = true)
        }
        val secondary = object : DecoderFactory {
            override val name = "SecondaryGood"
            override val priority = 20
            override fun supports(source: AudioSource) = true
            override fun create() = FakeDecoder(sampleInfo(), shouldFailOpen = false)
        }
        val registry = DecoderRegistry(listOf(secondary, primary))
        val (sel, info) = registry.selectAndOpen(AudioSource("content://test.flac"))
        assertNotNull(sel.decoder)
        assertNotNull(info)
        assertTrue(sel.fallbackUsed)
        assertEquals("SecondaryGood", sel.selectedFactoryName)
        assertTrue(sel.reason.contains("PrimaryBroken"))
        sel.decoder?.close()
    }

    @Test
    fun outputNegotiatorDistinguishesDirectUsbExclusiveVsAndroidRouted() {
        val usbRoute = AudioRouteCapabilities(
            routeKind = AudioRouteKind.USB_DAC,
            deviceLabel = "Audiocular Spark",
            isUsb = true,
            reportedSampleRatesHz = listOf(44_100, 48_000, 96_000, 192_000)
        )
        val info = sampleInfo(rate = 96_000, fmt = PcmSampleFormat.PCM_24_PACKED)

        val androidDecision = OutputNegotiator.negotiate(
            decoderInfo = info,
            engineConfig = AudioEngineConfig(transparentBypass = true),
            route = usbRoute,
            requestedMode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.MATCH_OUTPUT_PREFERRED,
            directUsbClaimed = false
        )
        assertEquals(OutputBackendType.ANDROID_USB_ROUTED, androidDecision.backend)
        assertFalse(androidDecision.exclusiveTransportActive)
        assertEquals(96_000, androidDecision.selectedSampleRate)

        val directDecision = OutputNegotiator.negotiate(
            decoderInfo = info,
            engineConfig = AudioEngineConfig(transparentBypass = true),
            route = usbRoute,
            requestedMode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            directUsbClaimed = true
        )
        assertEquals(OutputBackendType.DIRECT_USB_EXCLUSIVE, directDecision.backend)
        assertTrue(directDecision.exclusiveTransportActive)
        assertTrue(directDecision.directIntegerPathPossible)
    }

    @Test
    fun outputNegotiatorSelectsFloat32WhenEqIsActive() {
        val info = sampleInfo(rate = 44_100, fmt = PcmSampleFormat.PCM_16)
        val decision = OutputNegotiator.negotiate(
            decoderInfo = info,
            engineConfig = AudioEngineConfig(parametricEqBands = listOf(EqBandConfig(1000.0, 4.0))),
            route = AudioRouteCapabilities(routeKind = AudioRouteKind.BUILTIN_SPEAKER),
            requestedMode = AudioOutputMode.BEST_EFFORT_HIRES,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE
        )
        assertTrue(decision.dspRequired)
        assertFalse(decision.directIntegerPathPossible)
        assertEquals(PcmSampleFormat.FLOAT_32, decision.selectedFormat?.sampleFormat)
    }

    @Test
    fun gaplessCoordinatorDetectsSeamlessVsReconfigHandover() {
        val sameFactory = object : DecoderFactory {
            override val name = "Same"
            override val priority = 10
            override fun supports(source: AudioSource) = true
            override fun create() = FakeDecoder(sampleInfo(rate = 44_100))
        }
        val coord = GaplessCoordinator(DecoderRegistry(listOf(sameFactory)))
        val preInfo = coord.preloadNext(AudioSource("content://next.flac"))
        assertNotNull(preInfo)

        val seamless = coord.handover(sampleInfo(rate = 44_100))
        assertTrue(seamless.seamless)
        seamless.nextDecoder?.close()

        coord.preloadNext(AudioSource("content://next2.flac"))
        val reconfig = coord.handover(sampleInfo(rate = 96_000))
        assertFalse(reconfig.seamless)
        reconfig.nextDecoder?.close()
    }
}
