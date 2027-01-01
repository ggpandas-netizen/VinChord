package com.vinchord.player

import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioDriverProfileCodec
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.audio.driver.UsbVolumePolicy
import com.vinchord.player.library.audioidentity.PlaybackOutputInfo
import com.vinchord.player.playback.AudioOutputStatus
import com.vinchord.player.playback.AudioRouteCapabilities
import com.vinchord.player.playback.AudioRouteKind
import com.vinchord.player.playback.AudioSourceFormat
import com.vinchord.player.playback.BitPerfectStatus
import com.vinchord.player.ui.components.SignalChainBadgeTier
import com.vinchord.player.ui.components.SignalChainClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiophilePolishTest {

    @Test
    fun usbSafeStartupCapClampsHighInitialVolumeOnSessionStart() {
        val profile = AudioDriverProfile.defaultFor(AudioOutputDriver.USB_EXCLUSIVE).copy(
            fineVolumeEnabled = false,
            safeStartupCapEnabled = true,
            safeStartupCapPercent = 35
        )
        val decision = UsbVolumePolicy.resolveTargetVolumePercent(
            systemPercent = 85,
            profile = profile,
            isSessionStart = true
        )
        assertEquals(35, decision.effectivePercent)
        assertTrue(decision.capApplied)
        assertFalse(decision.isFineMode)
    }

    @Test
    fun usbSafeStartupCapAllowsUserAdjustmentAfterSessionStart() {
        val profile = AudioDriverProfile.defaultFor(AudioOutputDriver.USB_EXCLUSIVE).copy(
            fineVolumeEnabled = false,
            safeStartupCapEnabled = true,
            safeStartupCapPercent = 35
        )
        val decision = UsbVolumePolicy.resolveTargetVolumePercent(
            systemPercent = 72,
            profile = profile,
            isSessionStart = false
        )
        assertEquals(72, decision.effectivePercent)
        assertFalse(decision.capApplied)
    }

    @Test
    fun usbFineVolumeModeUsesOnePercentPrecisionInsteadOfSystemVolume() {
        val profile = AudioDriverProfile.defaultFor(AudioOutputDriver.USB_EXCLUSIVE).copy(
            fineVolumeEnabled = true,
            fineVolumePercent = 27,
            safeStartupCapEnabled = true,
            safeStartupCapPercent = 40
        )
        val decision = UsbVolumePolicy.resolveTargetVolumePercent(
            systemPercent = 93,
            profile = profile,
            isSessionStart = true
        )
        assertEquals(27, decision.effectivePercent)
        assertFalse(decision.capApplied)
        assertTrue(decision.isFineMode)
    }

    @Test
    fun driverProfileCodecRoundTripsFineVolumeAndSafeStartupFields() {
        val original = AudioDriverProfile.defaultFor(AudioOutputDriver.USB_EXCLUSIVE).copy(
            fineVolumeEnabled = true,
            fineVolumePercent = 48,
            safeStartupCapEnabled = true,
            safeStartupCapPercent = 30
        )
        val encoded = AudioDriverProfileCodec.encode(original)
        val decoded = AudioDriverProfileCodec.decode(encoded, AudioOutputDriver.USB_EXCLUSIVE)
        assertEquals(true, decoded.fineVolumeEnabled)
        assertEquals(48, decoded.fineVolumePercent)
        assertEquals(true, decoded.safeStartupCapEnabled)
        assertEquals(30, decoded.safeStartupCapPercent)
    }

    @Test
    fun signalChainClassifierIdentifiesBitPerfectDspAndHiResDirect() {
        val bp = SignalChainClassifier.classify(
            outputInfo = PlaybackOutputInfo(isBitPerfectVerified = true),
            status = AudioOutputStatus(bitPerfectStatus = BitPerfectStatus.REQUESTED_AND_ACCEPTED),
            isUsbExclusiveActive = true
        )
        assertEquals(SignalChainBadgeTier.BIT_PERFECT, bp)

        val dsp = SignalChainClassifier.classify(
            outputInfo = PlaybackOutputInfo(isBitPerfectVerified = false),
            status = AudioOutputStatus(activeDspSummary = "Equalizer / FX"),
            isUsbExclusiveActive = false
        )
        assertEquals(SignalChainBadgeTier.DSP_ACTIVE, dsp)

        val hiRes = SignalChainClassifier.classify(
            outputInfo = PlaybackOutputInfo(isBitPerfectVerified = false, isResampled = false),
            status = AudioOutputStatus(
                route = AudioRouteCapabilities(
                    routeKind = AudioRouteKind.USB_DAC,
                    deviceLabel = "Test USB DAC",
                    isUsb = true
                ),
                activeDspSummary = "None",
                sourceFormat = AudioSourceFormat(sampleRateHz = 96_000, bitDepth = 24)
            ),
            isUsbExclusiveActive = false
        )
        assertEquals(SignalChainBadgeTier.HI_RES_DIRECT, hiRes)
    }
}
