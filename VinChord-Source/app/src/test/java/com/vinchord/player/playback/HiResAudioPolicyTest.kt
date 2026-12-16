package com.vinchord.player.playback

import android.media.AudioFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HiResAudioPolicyTest {

    private val flac96k24 = AudioSourceFormat(
        container = "FLAC",
        codec = "FLAC",
        sampleRateHz = 96_000,
        bitDepth = 24,
        channelCount = 2,
        bitrateKbps = 2800
    )

    private val flac44k16 = AudioSourceFormat(
        container = "FLAC",
        codec = "FLAC",
        sampleRateHz = 44_100,
        bitDepth = 16,
        channelCount = 2,
        bitrateKbps = 920
    )

    private val usbDacWithBitPerfect = AudioRouteCapabilities(
        routeKind = AudioRouteKind.USB_DAC,
        deviceLabel = "USB Audio DAC",
        isUsb = true,
        reportedSampleRatesHz = listOf(44_100, 48_000, 96_000, 192_000),
        reportedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
        supportedMixerOptions = listOf(
            MixerAttributeOption(48_000, AudioFormat.ENCODING_PCM_16BIT, AudioFormat.CHANNEL_OUT_STEREO, isBitPerfect = false),
            MixerAttributeOption(96_000, AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.CHANNEL_OUT_STEREO, isBitPerfect = true),
            MixerAttributeOption(44_100, AudioFormat.ENCODING_PCM_16BIT, AudioFormat.CHANNEL_OUT_STEREO, isBitPerfect = true)
        )
    )

    @Test
    fun systemDefaultDoesNotRequestBitPerfect() {
        val decision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 34,
            mode = AudioOutputMode.SYSTEM_DEFAULT,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            source = flac96k24,
            route = usbDacWithBitPerfect,
            dspActive = false
        )
        assertNull(decision.chosenMixer)
        assertEquals(BitPerfectStatus.NOT_REQUESTED, decision.bitPerfectStatus)
        assertNull(decision.fallbackReason)
    }

    @Test
    fun preApi34ReportsUnavailableHonestyWithoutBitPerfectClaim() {
        val decision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 33,
            mode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            source = flac96k24,
            route = usbDacWithBitPerfect,
            dspActive = false
        )
        assertNull(decision.chosenMixer)
        assertEquals(BitPerfectStatus.UNAVAILABLE_ANDROID_VERSION, decision.bitPerfectStatus)
        assertNotNull(decision.fallbackReason)
    }

    @Test
    fun nonUsbRouteNeverRequestsBitPerfectMixer() {
        val speaker = AudioRouteCapabilities(
            routeKind = AudioRouteKind.BUILTIN_SPEAKER,
            deviceLabel = "Phone Speaker",
            isUsb = false,
            reportedSampleRatesHz = listOf(48_000)
        )
        val decision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 34,
            mode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            source = flac96k24,
            route = speaker,
            dspActive = false
        )
        assertNull(decision.chosenMixer)
        assertEquals(BitPerfectStatus.UNAVAILABLE_NON_USB_ROUTE, decision.bitPerfectStatus)
    }

    @Test
    fun api34UsbExactMatchSelectsBitPerfectMixer() {
        val decision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 34,
            mode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            source = flac96k24,
            route = usbDacWithBitPerfect,
            dspActive = false
        )
        assertNotNull(decision.chosenMixer)
        assertTrue(decision.chosenMixer!!.isBitPerfect)
        assertEquals(96_000, decision.chosenMixer!!.sampleRateHz)
        assertEquals(BitPerfectStatus.REQUESTED_AND_ACCEPTED, decision.bitPerfectStatus)
        assertNull(decision.fallbackReason)
    }

    @Test
    fun api34UsbMissingExactSampleRateFallsBackSafely() {
        val flac88k = flac96k24.copy(sampleRateHz = 88_200)
        val decision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 34,
            mode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            source = flac88k,
            route = usbDacWithBitPerfect,
            dspActive = false
        )
        assertEquals(BitPerfectStatus.REQUESTED_FALLBACK, decision.bitPerfectStatus)
        assertNotNull(decision.fallbackReason)
    }

    @Test
    fun activeDspBypassesBitPerfectMode() {
        val decision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 34,
            mode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            source = flac96k24,
            route = usbDacWithBitPerfect,
            dspActive = true
        )
        assertNull(decision.chosenMixer)
        assertEquals(BitPerfectStatus.BYPASSED_DSP_ACTIVE, decision.bitPerfectStatus)
        assertTrue(HiResAudioPolicy.isSampleAlteringDspActive(eqEnabled = true, playbackSpeed = 1.0f))
        assertTrue(HiResAudioPolicy.isSampleAlteringDspActive(eqEnabled = false, playbackSpeed = 1.25f))
        assertFalse(HiResAudioPolicy.isSampleAlteringDspActive(eqEnabled = false, playbackSpeed = 1.0f))
    }

    @Test
    fun nativeResamplingDoesNotUpsampleByDefault() {
        val nativeDecision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 34,
            mode = AudioOutputMode.BEST_EFFORT_HIRES,
            resamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
            source = flac44k16,
            route = usbDacWithBitPerfect,
            dspActive = false
        )
        assertTrue(nativeDecision.requestedFormatLabel.contains("44.1 kHz"))

        val optInDecision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 34,
            mode = AudioOutputMode.BEST_EFFORT_HIRES,
            resamplingPolicy = ResamplingPolicy.MATCH_OUTPUT_PREFERRED,
            source = flac44k16,
            route = usbDacWithBitPerfect,
            dspActive = false
        )
        assertTrue(optInDecision.requestedFormatLabel.contains("192 kHz"))
    }

    @Test
    fun diagnosticsOmitPersonalPathsAndIncludeVerificationDisclaimer() {
        val status = AudioOutputStatus(
            outputMode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            route = usbDacWithBitPerfect,
            sourceFormat = flac96k24
        )
        val diag = status.buildSafeDiagnostics(sdkInt = 34)
        assertTrue(diag.contains("Android cannot verify the final physical DAC signal."))
        assertFalse(diag.contains("/storage/"))
        assertFalse(diag.contains("content://"))
    }

    @Test
    fun bitPerfectAttemptLocksToNativeSourceRate() {
        val decision = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = 35,
            mode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
            resamplingPolicy = ResamplingPolicy.MATCH_OUTPUT_PREFERRED,
            source = flac44k16,
            route = usbDacWithBitPerfect,
            dspActive = false
        )
        assertTrue(decision.requestedFormatLabel.contains("44.1 kHz"))
        assertEquals(44_100, decision.chosenMixer?.sampleRateHz)
    }
}
