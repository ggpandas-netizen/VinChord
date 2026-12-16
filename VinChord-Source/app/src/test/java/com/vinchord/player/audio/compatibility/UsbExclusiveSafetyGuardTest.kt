package com.vinchord.player.audio.compatibility

import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.verification.DebugPcmTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer

class UsbExclusiveSafetyGuardTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun mtkHost() = HostDeviceProfile(
        apiLevel = 35,
        manufacturer = "realme",
        model = "RMX3771",
        primaryAbi = "arm64-v8a",
        socModel = "MT6877V",
        socFamily = SocFamily.MEDIATEK,
        supportsUsbPreferredMixerApi = true,
        supportsAAudioApi = true
    )

    @Test
    fun normalAppCrashWithoutRebootDoesNotBlockDac() {
        val dir = tempFolder.newFolder("safety_no_reboot")
        var bootCount = 42
        val guard = UsbExclusiveSafetyGuard(
            storageDir = dir,
            readBootCount = { bootCount },
            readBootId = { "boot-uuid-1" },
            readKernelVersion = { "5.10.198-android12" }
        )

        guard.markSessionOpen("3302:0d07", "Audiocular D07", "MT6877V")
        // App killed without reboot -> bootCount and bootId unchanged
        val triggered = guard.checkRebootBreakerOnStartup()
        assertNull(triggered)
        assertTrue(guard.getRebootBlocks().isEmpty())
    }

    @Test
    fun realRebootWhileMarkerOpenAutoBlocksExactDacSocKernelTuple() {
        val dir = tempFolder.newFolder("safety_reboot")
        var bootCount = 42
        var bootId = "boot-uuid-1"
        var kernel = "5.10.198-android12"
        val guard = UsbExclusiveSafetyGuard(
            storageDir = dir,
            readBootCount = { bootCount },
            readBootId = { bootId },
            readKernelVersion = { kernel }
        )

        guard.markSessionOpen("3302:0d07", "Audiocular D07", "MT6877V")

        // Simulate kernel panic + phone reboot
        bootCount = 43
        bootId = "boot-uuid-2"
        val block = guard.checkRebootBreakerOnStartup()
        assertNotNull(block)
        assertEquals("3302:0d07", block!!.dacKey)
        assertEquals("MT6877V", block.socModel)
        assertEquals("5.10.198-android12", block.kernelVersion)

        // Same DAC + SoC + kernel is now REBOOT_BLOCKED
        val (tierSame, _) = guard.evaluateCompatibility(mtkHost(), "3302:0d07", kernel)
        assertEquals(UsbExclusiveCompatibilityTier.REBOOT_BLOCKED, tierSame)

        // Different DAC or updated kernel is NOT blocked by the old reboot record
        val (tierOtherDac, _) = guard.evaluateCompatibility(mtkHost(), "1234:5678", kernel)
        assertEquals(UsbExclusiveCompatibilityTier.HIGH_RISK_MEDIATEK, tierOtherDac)

        val (tierNewKernel, _) = guard.evaluateCompatibility(mtkHost(), "3302:0d07", "6.1.75-android14")
        assertEquals(UsbExclusiveCompatibilityTier.HIGH_RISK_MEDIATEK, tierNewKernel)
    }

    @Test
    fun cleanClosePreventsRebootTrip() {
        val dir = tempFolder.newFolder("safety_clean_close")
        var bootCount = 10
        val guard = UsbExclusiveSafetyGuard(
            storageDir = dir,
            readBootCount = { bootCount },
            readBootId = { "boot-a" },
            readKernelVersion = { "5.10.198" }
        )

        guard.markSessionOpen("3302:0d07", "Audiocular D07", "MT6877V")
        guard.markSessionClosed()

        bootCount = 11
        assertNull(guard.checkRebootBreakerOnStartup())
        assertTrue(guard.getRebootBlocks().isEmpty())
    }

    @Test
    fun compatibilityReportContainsAllRequiredDiagnosticFields() {
        val dir = tempFolder.newFolder("safety_report")
        val guard = UsbExclusiveSafetyGuard(
            storageDir = dir,
            readBootCount = { 5 },
            readBootId = { "boot-x" },
            readKernelVersion = { "5.10.198-test" }
        )
        val report = guard.buildCompatibilityReport(
            appVersionName = "1.0.0-alpha.298",
            appVersionCode = 298,
            hostProfile = mtkHost(),
            dacName = "Audiocular D07",
            dacVidPid = "3302:0d07",
            activeDriverLabel = "Hi-Res",
            bitPerfectStatusLabel = "Bit-Perfect Attempt",
            sampleRateSummary = "48000 Hz / 24-bit",
            firmwareFingerprint = "RMX3771_14.0.0"
        )
        assertTrue(report.contains("MT6877V"))
        assertTrue(report.contains("5.10.198-test"))
        assertTrue(report.contains("RMX3771_14.0.0"))
        assertTrue(report.contains("3302:0d07"))
        assertTrue(report.contains("Hi-Res"))
        assertTrue(report.contains("High Risk (MediaTek USB Host)"))
    }

    @Test
    fun debugPcmTapWritesExactBytesAndRespectsCap() {
        val dir = tempFolder.newFolder("pcm_tap_test")
        DebugPcmTap.configureDirectoryForTest(dir, maxBytesCap = 16L)
        DebugPcmTap.setEnabled(true)

        val fmt = PcmFormat(sampleRateHz = 48_000, channelCount = 2, sampleFormat = PcmSampleFormat.PCM_32)
        val data = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
        val buf = ByteBuffer.wrap(data)
        DebugPcmTap.tapOutput(buf, fmt)
        // Original buffer position must remain untouched
        assertEquals(0, buf.position())
        assertEquals(12, buf.remaining())

        // Second write exceeds 16-byte cap -> clamps to 16 bytes and auto-disables
        DebugPcmTap.tapOutput(ByteBuffer.wrap(data), fmt)
        val snap = DebugPcmTap.snapshot()
        assertFalse(snap.enabled)
        assertEquals(16L, snap.bytesCaptured)
        assertEquals("s32le", snap.ffmpegFormat)
        assertTrue(snap.verifyCommand.contains("ffmpeg -i track.flac -f s32le -ar 48000 -ac 2 ref.raw"))

        DebugPcmTap.clearCaptures()
    }
}
