package com.vinchord.player.audio

import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.PcmBuffer
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.usb.IsoSyncType
import com.vinchord.player.audio.usb.UacDescriptorParser
import com.vinchord.player.audio.usb.UacVersion
import com.vinchord.player.audio.usb.UsbFormatNegotiator
import com.vinchord.player.audio.verification.BitPerfectConfidence
import com.vinchord.player.audio.verification.PcmCaptureComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteOrder

class UsbAndVerificationTest {

    @Test
    fun parsesSyntheticUac1DescriptorsAndNegotiatesExactRate() {
        // Synthetic UAC1: AudioControl (iface 0) + AudioStreaming alt 1 (2ch, 24-bit packed, 44.1/48/96kHz, async iso OUT ep 0x01 + feedback IN 0x81)
        val raw = byteArrayOf(
            // Interface 0: AudioControl
            9, 0x04, 0, 0, 0, 0x01, 0x01, 0x00, 0,
            // CS_INTERFACE AC_HEADER bcdADC=0x0100
            9, 0x24, 0x01, 0x00, 0x01, 0x1E, 0x00, 0x01, 0x01,
            // CS_INTERFACE Feature Unit (id=2, 2-channel, one-byte mute+volume controls)
            10, 0x24, 0x06, 0x02, 0x01, 0x01, 0x03, 0x03, 0x03, 0x00,
            // Interface 1 Alt 1: AudioStreaming
            9, 0x04, 1, 1, 2, 0x01, 0x02, 0x00, 0,
            // CS_INTERFACE FORMAT_TYPE_I: 2ch, subslot=3, bits=24, 3 discrete rates (44100, 48000, 96000)
            17, 0x24, 0x02, 0x01, 2, 3, 24, 3,
            0x44, 0xAC.toByte(), 0x00, // 44100
            0x80.toByte(), 0xBB.toByte(), 0x00, // 48000
            0x00, 0x77, 0x01, // 96000
            // Isochronous Async OUT endpoint 0x01, maxPacket=582, interval=1
            7, 0x05, 0x01, 0x05, 0x46, 0x02, 0x01,
            // Isochronous Feedback IN endpoint 0x81
            7, 0x05, 0x81.toByte(), 0x11, 0x03, 0x00, 0x01
        )

        val caps = UacDescriptorParser.parse(raw)
        assertEquals(UacVersion.UAC1, caps.uacVersion)
        assertEquals(1, caps.featureUnits.size)
        assertTrue(caps.featureUnits.first().supportsVolume)
        assertEquals(1, caps.streamingAltSettings.size)

        val alt = caps.streamingAltSettings.first()
        assertEquals(2, alt.channels)
        assertEquals(3, alt.subslotSizeBytes)
        assertEquals(24, alt.bitResolution)
        assertEquals(listOf(44_100, 48_000, 96_000), alt.discreteSampleRatesHz)
        assertEquals(IsoSyncType.ASYNCHRONOUS, alt.syncType)
        assertEquals(0x81, alt.feedbackEndpointAddress)

        val ok = UsbFormatNegotiator.negotiate(
            source = PcmFormat(96_000, 2, PcmSampleFormat.PCM_24_PACKED),
            caps = caps,
            dspActive = false
        )
        assertTrue(ok.supported)
        assertTrue(ok.preservesIntegerSamples)
        assertFalse(ok.resamplingRequired)

        val unsupported = UsbFormatNegotiator.negotiate(
            source = PcmFormat(192_000, 2, PcmSampleFormat.PCM_24_PACKED),
            caps = caps
        )
        assertFalse(unsupported.supported)
    }

    @Test
    fun parsesSyntheticUac2ClockSourceAndHandlesMalformedDescriptorsSafely() {
        val uac2 = byteArrayOf(
            // Interface 0: AudioControl protocol 0x20 (UAC2)
            9, 0x04, 0, 0, 0, 0x01, 0x01, 0x20, 0,
            // CS_INTERFACE AC_HEADER bcdADC=0x0200
            9, 0x24, 0x01, 0x00, 0x02, 0x01, 0x20, 0x00, 0x00,
            // CS_INTERFACE Clock Source (id=41, attr=0x03, controls=0x03 read/write)
            8, 0x24, 0x0A, 41, 0x03, 0x03, 0x00, 0x00,
            // Interface 1 Alt 1: AudioStreaming UAC2
            9, 0x04, 1, 1, 1, 0x01, 0x02, 0x20, 0,
            // CS_INTERFACE AS_GENERAL (16 bytes, bNrChannels=2 at offset 10)
            16, 0x24, 0x01, 1, 0, 1, 1, 0, 0, 0, 2, 0, 0, 0, 0, 0,
            // CS_INTERFACE FORMAT_TYPE_I UAC2 (subslot=4, bits=32)
            6, 0x24, 0x02, 0x01, 4, 32,
            // Isochronous Async OUT endpoint 0x02
            7, 0x05, 0x02, 0x05, 0x00, 0x04, 0x01
        )
        val caps = UacDescriptorParser.parse(uac2)
        assertEquals(UacVersion.UAC2, caps.uacVersion)
        assertEquals(1, caps.clockSources.size)
        assertEquals(41, caps.clockSources.first().clockId)
        assertTrue(caps.clockSources.first().isFrequencyControllable)
        assertEquals(1, caps.streamingAltSettings.size)

        val neg = UsbFormatNegotiator.negotiate(
            source = PcmFormat(192_000, 2, PcmSampleFormat.PCM_32),
            caps = caps,
            uac2SupportedRatesHz = listOf(44_100, 48_000, 96_000, 192_000)
        )
        assertTrue(neg.supported)
        assertNotNull(neg.selectedClockSource)
        assertEquals(41, neg.selectedClockSource!!.clockId)

        // Malformed/truncated descriptors must never throw
        val malformed = byteArrayOf(0x01, 0x04, 0xFF.toByte(), 0x24)
        val safe = UacDescriptorParser.parse(malformed)
        assertTrue(safe.streamingAltSettings.isEmpty())
    }

    @Test
    fun captureComparatorVerifiesExactBitMatchAndDetectsSingleBitFlip() {
        val fmt = PcmFormat(48_000, 2, PcmSampleFormat.PCM_16)
        val ref = AudioBlock(PcmBuffer(64, direct = false), fmt)
        val cap = AudioBlock(PcmBuffer(64, direct = false), fmt)

        val rb = ref.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val cb = cap.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 16) {
            val l = (i * 1000 - 8000).toShort()
            val r = (8000 - i * 900).toShort()
            rb.putShort(l); rb.putShort(r)
            cb.putShort(l); cb.putShort(r)
        }
        ref.setValidFrames(16)
        cap.setValidFrames(16)

        val exact = PcmCaptureComparator.compare(ref, cap)
        assertEquals(BitPerfectConfidence.DIGITAL_CAPTURE_MATCHED, exact.confidence)
        assertEquals(0L, exact.mismatchSampleCount)

        // Flip 1 LSB in captured buffer
        cb.putShort(8, (cb.getShort(8) + 1).toShort())
        val mismatch = PcmCaptureComparator.compare(ref, cap)
        assertEquals(BitPerfectConfidence.BIT_PERFECT_UNVERIFIED, mismatch.confidence)
        assertEquals(1L, mismatch.mismatchSampleCount)
        assertEquals(2, mismatch.firstMismatchFrame)
    }
}
