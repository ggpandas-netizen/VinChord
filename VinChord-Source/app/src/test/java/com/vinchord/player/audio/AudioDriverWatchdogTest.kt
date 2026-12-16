package com.vinchord.player.audio

import android.media.AudioFormat
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioDriverProfileCodec
import com.vinchord.player.audio.driver.DriverSampleFormat
import com.vinchord.player.audio.driver.DriverSampleRateMode
import com.vinchord.player.audio.driver.TriStateOption
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.playback.AudioRouteCapabilities
import com.vinchord.player.playback.HiResAudioPolicy
import com.vinchord.player.playback.AudioRouteKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDriverWatchdogTest {

    @Test
    fun fallbackLadderStepsDownSafelyFromUsbExclusiveToAudioTrack() {
        assertEquals(
            AudioOutputDriver.AAUDIO,
            AudioOutputDriver.nextSafeFallback(AudioOutputDriver.USB_EXCLUSIVE, isUsbRoute = true)
        )
        assertEquals(
            AudioOutputDriver.HI_RES,
            AudioOutputDriver.nextSafeFallback(AudioOutputDriver.AAUDIO, isUsbRoute = true)
        )
        assertEquals(
            AudioOutputDriver.AUDIO_TRACK,
            AudioOutputDriver.nextSafeFallback(AudioOutputDriver.HI_RES, isUsbRoute = false)
        )
        assertEquals(
            AudioOutputDriver.OPENSL_ES,
            AudioOutputDriver.nextSafeFallback(AudioOutputDriver.AUDIO_TRACK, isUsbRoute = false)
        )
        assertEquals(
            AudioOutputDriver.AUDIO_TRACK,
            AudioOutputDriver.nextSafeFallback(AudioOutputDriver.OPENSL_ES, isUsbRoute = false)
        )
    }

    @Test
    fun driverCapabilityFlagsMatchRealPlatformCapabilities() {
        assertTrue(AudioOutputDriver.USB_EXCLUSIVE.supportsBitPerfect)
        assertTrue(AudioOutputDriver.HI_RES.supportsBitPerfect)
        assertFalse(AudioOutputDriver.AUDIO_TRACK.supportsBitPerfect)
        assertFalse(AudioOutputDriver.OPENSL_ES.supportsBitPerfect)
        assertTrue(AudioOutputDriver.USB_EXCLUSIVE.requiresUsbRoute)
        assertFalse(AudioOutputDriver.AAUDIO.requiresUsbRoute)
    }

    @Test
    fun routeMaxCapabilitySummaryFormatsCleanlyWithoutCrowding() {
        val spark = AudioRouteCapabilities(
            routeKind = AudioRouteKind.USB_DAC,
            deviceLabel = "Audiocular Spark",
            isUsb = true,
            reportedSampleRatesHz = listOf(8_000, 16_000, 44_100, 48_000, 96_000, 192_000),
            reportedEncodings = listOf(
                AudioFormat.ENCODING_PCM_16BIT,
                AudioFormat.ENCODING_PCM_24BIT_PACKED,
                AudioFormat.ENCODING_PCM_32BIT
            )
        )
        assertEquals("Up to 32-bit / 192 kHz", spark.maxCapabilitySummary())

        val speaker = AudioRouteCapabilities(
            routeKind = AudioRouteKind.BUILTIN_SPEAKER,
            deviceLabel = "RMX3771",
            isUsb = false,
            reportedSampleRatesHz = listOf(44_100, 48_000),
            reportedEncodings = emptyList()
        )
        assertEquals("Up to 48 kHz", speaker.maxCapabilitySummary())

        val defaultProfile = AudioDriverProfile.defaultFor(AudioOutputDriver.USB_EXCLUSIVE)
        assertEquals(50, defaultProfile.bufferMs)
        assertTrue(defaultProfile.allowedSampleRatesHz.contains(192_000))
    }

    @Test
    fun driverProfileCodecRoundTripsAllCustomizations() {
        val original = AudioDriverProfile(
            driver = AudioOutputDriver.USB_EXCLUSIVE,
            sampleRateMode = DriverSampleRateMode.FIXED,
            fixedSampleRateHz = 192_000,
            allowedSampleRatesHz = setOf(44_100, 96_000, 192_000),
            baseRateSyncScaling = false,
            sampleFormat = DriverSampleFormat.PCM_24,
            pipeline64Bit = TriStateOption.ENABLE,
            bitPerfectMode = TriStateOption.ENABLE,
            bufferMs = 100,
            noEqTone = true,
            noHeadroomReduction = true,
            reconfigDelayMs = 250,
            releaseUsbWhilePaused = true,
            usbSampleRateQuirk = true
        )
        val encoded = AudioDriverProfileCodec.encode(original)
        val decoded = AudioDriverProfileCodec.decode(encoded, AudioOutputDriver.USB_EXCLUSIVE)
        assertEquals(original, decoded)
    }

    @Test
    fun resolveDriverSampleRateHonorsFixedFollowTrackAndBaseRateSyncScaling() {
        val dacRates = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)

        val fixedProfile = AudioDriverProfile(
            driver = AudioOutputDriver.HI_RES,
            sampleRateMode = DriverSampleRateMode.FIXED,
            fixedSampleRateHz = 96_000
        )
        assertEquals(96_000, HiResAudioPolicy.resolveDriverSampleRate(44_100, dacRates, fixedProfile, true))

        // Base-rate sync scaling: 44.1 kHz disallowed -> must scale to 88.2 kHz (44.1x2), NOT 48 kHz!
        val syncProfile = AudioDriverProfile(
            driver = AudioOutputDriver.USB_EXCLUSIVE,
            sampleRateMode = DriverSampleRateMode.FOLLOW_TRACK,
            allowedSampleRatesHz = setOf(48_000, 88_200, 96_000, 192_000),
            baseRateSyncScaling = true
        )
        assertEquals(88_200, HiResAudioPolicy.resolveDriverSampleRate(44_100, dacRates, syncProfile, true))
        assertEquals(96_000, HiResAudioPolicy.resolveDriverSampleRate(96_000, dacRates, syncProfile, true))
    }
}
