package com.vinchord.player.playback

import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.audio.driver.TriStateOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Build 77 regression tests for [AudioOutputPolicyResolver] (Alternative 3A):
 * verifies strict separation of USB Exclusive transport, Strict Bit-Perfect DSP bypass,
 * and Android USB mixer Bit-Perfect Attempt.
 */
class AudioOutputPolicyResolverTest {

    private fun profile(
        driver: AudioOutputDriver,
        bpMode: TriStateOption = TriStateOption.AUTO,
        noEqTone: Boolean = false
    ) = AudioDriverProfile(
        driver = driver,
        bitPerfectMode = bpMode,
        noEqTone = noEqTone
    )

    @Test
    fun usbExclusiveWithStrictBitPerfectOffAllowsDspAndNeverReportsAndroidMixerBitPerfect() {
        val decision = AudioOutputPolicyResolver.resolve(
            AudioOutputPolicyInput(
                selectedRoute = AudioRouteKind.USB_DAC,
                selectedDriver = AudioOutputDriver.USB_EXCLUSIVE,
                driverProfile = profile(AudioOutputDriver.USB_EXCLUSIVE, TriStateOption.AUTO),
                globalStrictBitPerfect = false,
                effectiveAndroidOutputMode = AudioOutputMode.SYSTEM_DEFAULT,
                dacAttached = true,
                dacPermitted = true,
                androidSupportsBitPerfectMixer = true,
                routeSupportsBitPerfectMixer = true,
                dspHasActiveProcessing = true
            )
        )
        assertEquals(ResolvedAudioTransport.DIRECT_USB_EXCLUSIVE, decision.selectedTransport)
        assertTrue(decision.directUsbEligible)
        assertFalse(decision.bypassDsp)
        assertFalse(decision.requestAndroidMixerBitPerfect)
        assertFalse(decision.strictBitPerfectEffective)
        assertEquals("USB Exclusive · DSP Processing Active", decision.effectiveStatusLabel)
    }

    @Test
    fun usbExclusiveWithStrictBitPerfectOnBypassesDspAndStillNeverRequestsAndroidMixer() {
        val decision = AudioOutputPolicyResolver.resolve(
            AudioOutputPolicyInput(
                selectedRoute = AudioRouteKind.USB_DAC,
                selectedDriver = AudioOutputDriver.USB_EXCLUSIVE,
                driverProfile = profile(AudioOutputDriver.USB_EXCLUSIVE, TriStateOption.ENABLE),
                globalStrictBitPerfect = false,
                effectiveAndroidOutputMode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
                dacAttached = true,
                dacPermitted = true,
                androidSupportsBitPerfectMixer = true,
                routeSupportsBitPerfectMixer = true,
                dspHasActiveProcessing = false
            )
        )
        assertEquals(ResolvedAudioTransport.DIRECT_USB_EXCLUSIVE, decision.selectedTransport)
        assertTrue(decision.directUsbEligible)
        assertTrue(decision.bypassDsp)
        assertTrue(decision.strictBitPerfectEffective)
        // Android mixer is bypassed by Direct USB; must never be requested or claimed active
        assertFalse(decision.requestAndroidMixerBitPerfect)
        assertEquals("USB Exclusive · Strict Bit-Perfect", decision.effectiveStatusLabel)
    }

    @Test
    fun usbExclusiveProfileDisableOverridesGlobalStrictBitPerfect() {
        val decision = AudioOutputPolicyResolver.resolve(
            AudioOutputPolicyInput(
                selectedRoute = AudioRouteKind.USB_DAC,
                selectedDriver = AudioOutputDriver.USB_EXCLUSIVE,
                driverProfile = profile(AudioOutputDriver.USB_EXCLUSIVE, TriStateOption.DISABLE),
                globalStrictBitPerfect = true,
                effectiveAndroidOutputMode = AudioOutputMode.SYSTEM_DEFAULT,
                dacAttached = true,
                dacPermitted = true,
                dspHasActiveProcessing = true
            )
        )
        assertTrue(decision.directUsbEligible)
        assertFalse(decision.bypassDsp)
        assertFalse(decision.strictBitPerfectEffective)
        assertEquals("USB Exclusive · DSP Processing Active", decision.effectiveStatusLabel)
    }

    @Test
    fun usbExclusiveWithoutDacRequiresFallbackAndIsNotDirectEligible() {
        val decision = AudioOutputPolicyResolver.resolve(
            AudioOutputPolicyInput(
                selectedRoute = AudioRouteKind.BUILTIN_SPEAKER,
                selectedDriver = AudioOutputDriver.USB_EXCLUSIVE,
                driverProfile = profile(AudioOutputDriver.USB_EXCLUSIVE),
                globalStrictBitPerfect = true,
                effectiveAndroidOutputMode = AudioOutputMode.SYSTEM_DEFAULT,
                dacAttached = false,
                dacPermitted = false
            )
        )
        assertFalse(decision.directUsbEligible)
        assertTrue(decision.requiresFallback)
        assertNotNull(decision.unsupportedReason)
    }

    @Test
    fun hiResWithAndroidBitPerfectAttemptRequestsMixerOnlyWhenSupported() {
        val supported = AudioOutputPolicyResolver.resolve(
            AudioOutputPolicyInput(
                selectedRoute = AudioRouteKind.USB_DAC,
                selectedDriver = AudioOutputDriver.HI_RES,
                driverProfile = profile(AudioOutputDriver.HI_RES, TriStateOption.AUTO),
                globalStrictBitPerfect = false,
                effectiveAndroidOutputMode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
                dacAttached = true,
                dacPermitted = true,
                androidSupportsBitPerfectMixer = true,
                routeSupportsBitPerfectMixer = true
            )
        )
        assertEquals(ResolvedAudioTransport.ANDROID_HIRES, supported.selectedTransport)
        assertFalse(supported.directUsbEligible)
        assertTrue(supported.bypassDsp)
        assertTrue(supported.requestAndroidMixerBitPerfect)
        assertEquals("Hi-Res · Android Mixer Bit-Perfect Requested", supported.effectiveStatusLabel)
        assertNull(supported.unsupportedReason)

        val unsupportedRoute = AudioOutputPolicyResolver.resolve(
            AudioOutputPolicyInput(
                selectedRoute = AudioRouteKind.USB_DAC,
                selectedDriver = AudioOutputDriver.HI_RES,
                driverProfile = profile(AudioOutputDriver.HI_RES, TriStateOption.AUTO),
                globalStrictBitPerfect = false,
                effectiveAndroidOutputMode = AudioOutputMode.BIT_PERFECT_ATTEMPT,
                dacAttached = true,
                dacPermitted = true,
                androidSupportsBitPerfectMixer = true,
                routeSupportsBitPerfectMixer = false
            )
        )
        assertFalse(unsupportedRoute.requestAndroidMixerBitPerfect)
        assertTrue(unsupportedRoute.requiresFallback)
        assertNotNull(unsupportedRoute.unsupportedReason)
    }

    @Test
    fun audioTrackNeverClaimsStrictBitPerfectWhenUnsupported() {
        val decision = AudioOutputPolicyResolver.resolve(
            AudioOutputPolicyInput(
                selectedRoute = AudioRouteKind.USB_DAC,
                selectedDriver = AudioOutputDriver.AUDIO_TRACK,
                driverProfile = profile(AudioOutputDriver.AUDIO_TRACK, TriStateOption.ENABLE),
                globalStrictBitPerfect = true,
                effectiveAndroidOutputMode = AudioOutputMode.SYSTEM_DEFAULT,
                dacAttached = true,
                dacPermitted = true,
                androidSupportsBitPerfectMixer = true,
                routeSupportsBitPerfectMixer = true
            )
        )
        assertEquals(ResolvedAudioTransport.ANDROID_AUDIOTRACK, decision.selectedTransport)
        assertFalse(decision.directUsbEligible)
        assertFalse(decision.strictBitPerfectSupported)
        assertFalse(decision.strictBitPerfectEffective)
        assertFalse(decision.requestAndroidMixerBitPerfect)
        assertEquals("AudioTrack · Strict Bit-Perfect Unsupported", decision.effectiveStatusLabel)
        assertNotNull(decision.unsupportedReason)
    }

    @Test
    fun audioTrackStandardOutputReportsStandardLabel() {
        val decision = AudioOutputPolicyResolver.resolve(
            AudioOutputPolicyInput(
                selectedRoute = AudioRouteKind.USB_DAC,
                selectedDriver = AudioOutputDriver.AUDIO_TRACK,
                driverProfile = profile(AudioOutputDriver.AUDIO_TRACK, TriStateOption.AUTO),
                globalStrictBitPerfect = false,
                effectiveAndroidOutputMode = AudioOutputMode.BEST_EFFORT_HIRES,
                dacAttached = true,
                dacPermitted = true
            )
        )
        assertEquals(ResolvedAudioTransport.ANDROID_AUDIOTRACK, decision.selectedTransport)
        assertFalse(decision.bypassDsp)
        assertEquals("AudioTrack · Standard Android Output", decision.effectiveStatusLabel)
    }
}
