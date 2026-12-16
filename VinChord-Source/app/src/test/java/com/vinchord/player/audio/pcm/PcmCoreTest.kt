package com.vinchord.player.audio.pcm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteOrder

class PcmCoreTest {

    @Test
    fun pcmFormatCalculationsAreExact() {
        val fmt = PcmFormat(
            sampleRateHz = 96_000,
            channelCount = 2,
            sampleFormat = PcmSampleFormat.PCM_24_PACKED
        )
        assertEquals(6, fmt.bytesPerFrame)
        assertEquals(6000, fmt.framesToBytes(1000))
        assertEquals(1000, fmt.bytesToFrames(6000))
        assertEquals(10_000L, fmt.durationUs(960))
    }

    @Test
    fun bufferPoolIsBoundedAndTracksOwnership() {
        val pool = PcmBufferPool(bufferCapacityBytes = 4096, maxPoolSize = 2, direct = false)
        assertEquals(2, pool.availableCount())
        val b1 = pool.acquire()
        val b2 = pool.acquire()
        assertNotNull(b1)
        assertNotNull(b2)
        assertNull(pool.acquire())
        assertTrue(pool.release(b1!!))
        assertFalse(pool.release(b1)) // double release rejected
        assertNotNull(pool.acquire())
    }

    @Test
    fun pcm24PackedSignExtensionRoundTripsAccurately() {
        val fmt24 = PcmFormat(48_000, 2, PcmSampleFormat.PCM_24_PACKED)
        val fmtFloat = PcmFormat(48_000, 2, PcmSampleFormat.FLOAT_32)
        val src = AudioBlock(PcmBuffer(24, direct = false), fmt24)
        val mid = AudioBlock(PcmBuffer(32, direct = false), fmtFloat)
        val dst = AudioBlock(PcmBuffer(24, direct = false), fmt24)

        // Write -8388608 (full negative 24-bit) and +8388607 (full positive 24-bit)
        val b = src.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        b.clear()
        // -8388608 = 0x800000 -> LE: 0x00, 0x00, 0x80
        b.put(0x00); b.put(0x00); b.put(0x80.toByte())
        // +8388607 = 0x7FFFFF -> LE: 0xFF, 0xFF, 0x7F
        b.put(0xFF.toByte()); b.put(0xFF.toByte()); b.put(0x7F)
        src.setValidFrames(1)

        PcmConverter.convertBlock(src, mid)
        val mf = mid.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(-1.0f, mf.float, 1e-6f)
        assertEquals(1.0f, mf.float, 1e-5f)

        PcmConverter.convertBlock(mid, dst)
        val db = dst.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val l = (db.get().toInt() and 0xFF) or ((db.get().toInt() and 0xFF) shl 8) or (db.get().toInt() shl 16)
        val r = (db.get().toInt() and 0xFF) or ((db.get().toInt() and 0xFF) shl 8) or (db.get().toInt() shl 16)
        assertEquals(-8388608, l)
        assertEquals(8388607, r)
    }

    @Test
    fun floatSanitizerClampsNanInfAndClipping() {
        assertEquals(0f, PcmConverter.sanitizeFloat(Float.NaN), 0f)
        assertEquals(0f, PcmConverter.sanitizeFloat(Float.POSITIVE_INFINITY), 0f)
        assertEquals(1.0f, PcmConverter.sanitizeFloat(3.5f), 0f)
        assertEquals(-1.0f, PcmConverter.sanitizeFloat(-2.1f), 0f)
    }
}
