package com.vinchord.player

import com.vinchord.player.audio.compatibility.CompatibilityProfileRegistry
import com.vinchord.player.audio.compatibility.DeviceCompatibilityManager
import com.vinchord.player.audio.compatibility.UsbCompatibilityProfileEntry
import com.vinchord.player.audio.compatibility.HostDeviceProfile
import com.vinchord.player.audio.compatibility.ProfileVerificationLevel
import com.vinchord.player.audio.compatibility.SocFamily
import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.PcmBuffer
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.pcm.PolyphaseFirResampler
import com.vinchord.player.audio.pcm.SrcQuality
import com.vinchord.player.audio.usb.DiscoveredUsbDac
import com.vinchord.player.audio.usb.UacDeviceCapabilities
import com.vinchord.player.audio.usb.UacVersion
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolyphaseResamplerAndCompatTest {

    @Test
    fun polyphaseResamplerPreservesBitExactBypassWhenRatesMatch() {
        val resampler = PolyphaseFirResampler(SrcQuality.HIGH)
        val fmt = PcmFormat(48_000, 2, PcmSampleFormat.PCM_16)
        val src = AudioBlock(PcmBuffer(256, direct = false), fmt)
        val dst = AudioBlock(PcmBuffer(256, direct = false), fmt)

        val sb = src.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        sb.clear()
        val expected = shortArrayOf(1000, -1000, 12345, -23456)
        expected.forEach { sb.putShort(it) }
        src.setValidFrames(2)

        val written = resampler.processBlock(src, dst, applyTpdfDither = false)
        assertEquals(2, written)
        val db = dst.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        db.position(0)
        expected.forEach { exp ->
            assertEquals(exp, db.short)
        }
    }

    @Test
    fun polyphaseResamplerValidatesAllEightStandardConversionPaths() {
        val paths = listOf(
            44_100 to 48_000,
            48_000 to 44_100,
            44_100 to 96_000,
            44_100 to 192_000,
            48_000 to 96_000,
            96_000 to 44_100,
            192_000 to 44_100,
            192_000 to 96_000
        )
        for ((inRate, outRate) in paths) {
            val resampler = PolyphaseFirResampler(SrcQuality.HIGH)
            val inFmt = PcmFormat(inRate, 2, PcmSampleFormat.FLOAT_32)
            val outFmt = PcmFormat(outRate, 2, PcmSampleFormat.FLOAT_32)
            val inFrames = 512
            val src = AudioBlock(PcmBuffer(inFrames * 8, direct = false), inFmt)
            val dstCap = ((inFrames.toLong() * outRate / inRate) + 128).toInt() * 8
            val dst = AudioBlock(PcmBuffer(dstCap, direct = false), outFmt)

            val sb = src.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
            sb.clear()
            for (f in 0 until inFrames) {
                val v = (0.5 * sin(2.0 * PI * 1_000.0 * f / inRate.toDouble())).toFloat()
                sb.putFloat(v)
                sb.putFloat(-v)
            }
            src.setValidFrames(inFrames)
            val produced = resampler.processBlock(src, dst, applyTpdfDither = false)
            val expectedApprox = (inFrames.toDouble() * outRate / inRate).toInt()
            assertTrue("Path $inRate->$outRate produced $produced vs expected ~$expectedApprox", abs(produced - expectedApprox) <= 4)

            // Verify EOS tail drain flushes remaining filter group delay cleanly
            val tailDst = AudioBlock(PcmBuffer(256 * 8, direct = false), outFmt)
            val tailFrames = resampler.drainTail(tailDst, applyTpdfDither = false)
            assertTrue("Path $inRate->$outRate EOS drain should emit tail frames", tailFrames > 0)
        }
    }

    @Test
    fun polyphaseResamplerProducesEquivalentOutputAcrossSingleSmallAndIrregularBlocks() {
        val inRate = 44_100
        val outRate = 48_000
        val totalInFrames = 512
        val signal = FloatArray(totalInFrames) { i ->
            (0.6 * sin(2.0 * PI * 1_000.0 * i / inRate.toDouble())).toFloat()
        }

        fun runChunked(chunkSizes: List<Int>): FloatArray {
            val resampler = PolyphaseFirResampler(SrcQuality.HIGH)
            val inFmt = PcmFormat(inRate, 1, PcmSampleFormat.FLOAT_32)
            val outFmt = PcmFormat(outRate, 1, PcmSampleFormat.FLOAT_32)
            val outList = ArrayList<Float>(700)
            var offset = 0
            var idx = 0
            while (offset < totalInFrames) {
                val n = minOf(chunkSizes[idx % chunkSizes.size], totalInFrames - offset)
                val src = AudioBlock(PcmBuffer(n * 4, direct = false), inFmt)
                val dst = AudioBlock(PcmBuffer((n * 2 + 64) * 4, direct = false), outFmt)
                val sb = src.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
                sb.clear()
                for (i in 0 until n) sb.putFloat(signal[offset + i])
                src.setValidFrames(n)
                val w = resampler.processBlock(src, dst, applyTpdfDither = false)
                val db = dst.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                db.position(0)
                repeat(w) { outList.add(db.float) }
                offset += n
                idx++
            }
            return outList.toFloatArray()
        }

        val single = runChunked(listOf(totalInFrames))
        val small = runChunked(listOf(64))
        val irregular = runChunked(listOf(37, 113, 29, 97, 236))

        assertEquals(single.size, small.size)
        assertEquals(single.size, irregular.size)
        for (i in single.indices) {
            assertTrue("Small block drift at $i", abs(single[i] - small[i]) < 1e-4f)
            assertTrue("Irregular block drift at $i", abs(single[i] - irregular[i]) < 1e-4f)
        }
    }

    @Test
    fun polyphaseResamplerAttenuatesAliasingOnDownsample() {
        val resampler = PolyphaseFirResampler(SrcQuality.HIGH)
        val inFmt = PcmFormat(96_000, 1, PcmSampleFormat.FLOAT_32)
        val outFmt = PcmFormat(44_100, 1, PcmSampleFormat.FLOAT_32)
        val src = AudioBlock(PcmBuffer(2048 * 4, direct = false), inFmt)
        val dst = AudioBlock(PcmBuffer(2048 * 4, direct = false), outFmt)

        val sb = src.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        sb.clear()
        for (f in 0 until 1024) {
            sb.putFloat((0.8 * sin(2.0 * PI * 35_000.0 * f / 96_000.0)).toFloat())
        }
        src.setValidFrames(1024)

        val outFrames = resampler.processBlock(src, dst, applyTpdfDither = false)
        assertTrue(outFrames > 400)
        val db = dst.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        db.position(0)
        var maxSteadyAmp = 0f
        for (i in 0 until outFrames) {
            val v = abs(db.float)
            if (i >= 32 && v > maxSteadyAmp) maxSteadyAmp = v
        }
        assertTrue("Expected strong anti-aliasing attenuation (<0.05), got $maxSteadyAmp", maxSteadyAmp < 0.05f)
    }

    @Test
    fun compatibilityManagerDistinguishesVerifiedDeviceFromHeuristicAndUsesRollingWindow() {
        var fakeNow = 10_000_000L
        val mgr = DeviceCompatibilityManager(context = null, nowMs = { fakeNow })
        val verifiedHost = HostDeviceProfile(
            apiLevel = 35,
            manufacturer = "realme",
            model = "RMX3771",
            primaryAbi = "arm64-v8a",
            socModel = "MT6877V",
            socFamily = SocFamily.MEDIATEK,
            supportsUsbPreferredMixerApi = true,
            supportsAAudioApi = true
        )
        val genericMtkHost = verifiedHost.copy(model = "OtherMTKPhone")
        val dac = DiscoveredUsbDac(
            deviceName = "/dev/bus/usb/001/002",
            productName = "Audiocular Spark",
            vendorId = 0x1234,
            productId = 0x5678,
            hasPermission = true,
            capabilities = UacDeviceCapabilities(uacVersion = UacVersion.UAC2)
        )

        val otherDacOnSamePhone = dac.copy(productName = "Generic Other UAC2 DAC", vendorId = 0x2222, productId = 0x3333)

        // Default registry does NOT falsely mark any DAC DEVICE_TESTED without exact verified VID/PID
        assertEquals(ProfileVerificationLevel.CONSERVATIVE_HEURISTIC, mgr.resolveUsbQuirks(dac, verifiedHost).verificationLevel)
        assertEquals(ProfileVerificationLevel.CONSERVATIVE_HEURISTIC, mgr.resolveUsbQuirks(otherDacOnSamePhone, verifiedHost).verificationLevel)

        // When an explicit declarative registry entry supplies exact host + VID/PID, ONLY that exact pair matches DEVICE_TESTED
        val customRegistry = listOf(
            UsbCompatibilityProfileEntry(
                profileId = "test_verified_exact_v1",
                revision = 1,
                verificationLevel = ProfileVerificationLevel.DEVICE_TESTED,
                hostModelExact = "RMX3771",
                hostSocFamily = SocFamily.MEDIATEK,
                dacVendorId = 0x1234,
                dacProductId = 0x5678,
                uacVersion = UacVersion.UAC2,
                minReconfigDelayMs = 35,
                coldStartSettleMs = 1_500,
                preferSingleAlt24Bit = true
            )
        ) + CompatibilityProfileRegistry.defaultEntries
        val customMgr = DeviceCompatibilityManager(context = null, profileEntries = customRegistry, nowMs = { fakeNow })
        assertEquals(ProfileVerificationLevel.DEVICE_TESTED, customMgr.resolveUsbQuirks(dac, verifiedHost).verificationLevel)
        assertEquals(ProfileVerificationLevel.CONSERVATIVE_HEURISTIC, customMgr.resolveUsbQuirks(otherDacOnSamePhone, verifiedHost).verificationLevel)
        assertEquals(ProfileVerificationLevel.CONSERVATIVE_HEURISTIC, customMgr.resolveUsbQuirks(dac, genericMtkHost).verificationLevel)

        // Per-rate failure isolation: 2 failures at 192 kHz do NOT taint 48 kHz
        repeat(2) {
            mgr.recordUsbFailure(0x1234, 0x5678, "err=110", sampleRateHz = 192_000)
            fakeNow += 1_000L
        }
        assertTrue(mgr.isSampleRateRecentlyFailed(0x1234, 0x5678, 192_000))
        assertFalse(mgr.isSampleRateRecentlyFailed(0x1234, 0x5678, 48_000))

        // Success at 48 kHz must NOT erase 192 kHz failure history
        mgr.recordUsbSuccess(0x1234, 0x5678, 48_000)
        assertTrue(mgr.isSampleRateRecentlyFailed(0x1234, 0x5678, 192_000))

        // After 25 hours, rolling per-rate window expires cleanly (no permanent blacklist)
        fakeNow += 25L * 60L * 60L * 1000L
        assertFalse(mgr.isSampleRateRecentlyFailed(0x1234, 0x5678, 192_000))
    }

    @Test
    fun compatibilityRegistryFallbackHonorsSuppliedCustomEntriesAndNeverPicksUnrelatedDevice() {
        val host = HostDeviceProfile(
            apiLevel = 34,
            manufacturer = "Google",
            model = "Pixel 8",
            primaryAbi = "arm64-v8a",
            socModel = "Tensor G3",
            socFamily = SocFamily.TENSOR,
            supportsUsbPreferredMixerApi = true,
            supportsAAudioApi = true
        )
        val dac = DiscoveredUsbDac(
            deviceName = "/dev/bus/usb/001/005",
            productName = "Unknown Test DAC",
            vendorId = 0x9999,
            productId = 0x8888,
            hasPermission = true,
            capabilities = UacDeviceCapabilities(uacVersion = UacVersion.UAC2)
        )
        val unrelatedDeviceEntry = UsbCompatibilityProfileEntry(
            profileId = "unrelated_vendor_exact_v1",
            revision = 1,
            verificationLevel = ProfileVerificationLevel.DEVICE_TESTED,
            hostModelExact = "OtherPhone",
            dacVendorId = 0x1111,
            dacProductId = 0x2222,
            uacVersion = UacVersion.UAC2,
            minReconfigDelayMs = 99
        )
        val matchingEntry = UsbCompatibilityProfileEntry(
            profileId = "custom_match_v1",
            revision = 1,
            verificationLevel = ProfileVerificationLevel.DEVICE_TESTED,
            dacVendorId = 0x9999,
            dacProductId = 0x8888,
            uacVersion = UacVersion.UAC2,
            minReconfigDelayMs = 20
        )
        val customGenericFallback = UsbCompatibilityProfileEntry(
            profileId = "custom_generic_fallback_v1",
            revision = 1,
            verificationLevel = ProfileVerificationLevel.GENERIC_FALLBACK,
            minReconfigDelayMs = 42,
            coldStartSettleMs = 800
        )

        // 1. Custom registry with a matching profile selects the matching profile
        val matched = CompatibilityProfileRegistry.resolveBestMatch(
            host, dac, listOf(unrelatedDeviceEntry, customGenericFallback, matchingEntry)
        )
        assertEquals("custom_match_v1", matched.profileId)

        // 2. Custom registry with no matching profile but a custom generic fallback selects that custom fallback
        val customFallback = CompatibilityProfileRegistry.resolveBestMatch(
            host, dac, listOf(unrelatedDeviceEntry, customGenericFallback)
        )
        assertEquals("custom_generic_fallback_v1", customFallback.profileId)
        assertEquals(42, customFallback.minReconfigDelayMs)

        // 3. Custom registry with no matching profile and no generic fallback NEVER picks unrelated device profile
        val safeWhenNoGeneric = CompatibilityProfileRegistry.resolveBestMatch(
            host, dac, listOf(unrelatedDeviceEntry)
        )
        assertEquals(CompatibilityProfileRegistry.safeGenericFallback.profileId, safeWhenNoGeneric.profileId)
        assertEquals(ProfileVerificationLevel.GENERIC_FALLBACK, safeWhenNoGeneric.verificationLevel)

        // 4. Empty custom registry deterministically returns safeGenericFallback
        val safeWhenEmpty = CompatibilityProfileRegistry.resolveBestMatch(host, dac, emptyList())
        assertEquals(CompatibilityProfileRegistry.safeGenericFallback.profileId, safeWhenEmpty.profileId)
    }
}
