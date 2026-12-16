package com.vinchord.player.audio.dsp

import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.AudioBlockFlags
import com.vinchord.player.audio.pcm.PcmBuffer
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class DspEngineTest {

    @Test
    fun transparentBypassPreservesExactIntegerSamples() {
        val fmt16 = PcmFormat(44_100, 2, PcmSampleFormat.PCM_16)
        val src = AudioBlock(PcmBuffer(16, direct = false), fmt16)
        val dst = AudioBlock(PcmBuffer(16, direct = false), fmt16)

        val sb = src.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        sb.putShort(12345)
        sb.putShort(-23456)
        sb.putShort(1)
        sb.putShort(-1)
        src.setValidFrames(2)

        val engine = VinChordAudioEngine()
        engine.configure(
            AudioEngineConfig(
                transparentBypass = true,
                preampDb = 9f,
                parametricEqBands = listOf(EqBandConfig(1000.0, 6.0)),
                monoDownmix = true
            ),
            fmt16
        )
        val res = engine.process(src, dst)
        assertTrue(res.transparentPassthrough)
        assertTrue((dst.flags and AudioBlockFlags.TRANSPARENT_PASSTHROUGH) != 0)

        val db = dst.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(12345.toShort(), db.short)
        assertEquals((-23456).toShort(), db.short)
        assertEquals(1.toShort(), db.short)
        assertEquals((-1).toShort(), db.short)
    }

    @Test
    fun parametricEqBoostsTargetFrequencyCleanly() {
        val sr = 48_000
        val fmt = PcmFormat(sr, 2, PcmSampleFormat.FLOAT_32)
        val frames = 2048
        val src = AudioBlock(PcmBuffer(frames * 8, direct = false), fmt)
        val dst = AudioBlock(PcmBuffer(frames * 8, direct = false), fmt)

        val sb = src.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val s = (0.25 * sin(2.0 * PI * 1000.0 * i / sr)).toFloat()
            sb.putFloat(s)
            sb.putFloat(s)
        }
        src.setValidFrames(frames)

        val engine = VinChordAudioEngine()
        engine.configure(
            AudioEngineConfig(
                parametricEqBands = listOf(EqBandConfig(1000.0, 6.0, q = 1.4, type = BiquadFilterType.PEAKING)),
                limiterEnabled = false
            ),
            fmt
        )
        val res = engine.process(src, dst)
        assertFalse(res.transparentPassthrough)
        assertTrue("parametric_eq" in res.activeStages)

        val db = dst.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        var maxOut = 0f
        // Measure steady-state second half
        db.position((frames / 2) * 8)
        while (db.remaining() >= 4) {
            maxOut = maxOf(maxOut, abs(db.float))
        }
        // +6 dB (~2x) on 0.25 input -> ~0.50 peak
        assertTrue("Expected boosted peak near 0.50, got $maxOut", maxOut in 0.42f..0.58f)
    }

    @Test
    fun limiterProtectsAgainstHotPreampClipping() {
        val fmt = PcmFormat(48_000, 2, PcmSampleFormat.FLOAT_32)
        val frames = 64
        val src = AudioBlock(PcmBuffer(frames * 8, direct = false), fmt)
        val dst = AudioBlock(PcmBuffer(frames * 8, direct = false), fmt)

        val sb = src.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) {
            sb.putFloat(0.8f)
            sb.putFloat(-0.8f)
        }
        src.setValidFrames(frames)

        val engine = VinChordAudioEngine()
        engine.configure(AudioEngineConfig(preampDb = 12f, limiterEnabled = true), fmt)
        val res = engine.process(src, dst)
        assertTrue("limiter" in res.activeStages)
        assertTrue(engine.getTelemetry().limiterHits > 0L)

        val db = dst.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        while (db.remaining() >= 4) {
            assertTrue(abs(db.float) < 1.0f)
        }
    }
}
