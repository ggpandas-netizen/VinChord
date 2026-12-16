package com.vinchord.player

import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioDriverProfileCodec
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.audio.eq.AutoEqCatalog
import com.vinchord.player.audio.eq.AutoEqFormFactor
import com.vinchord.player.audio.eq.EqMode
import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.DitherMode
import com.vinchord.player.audio.pcm.PcmBuffer
import com.vinchord.player.audio.pcm.PcmConverter
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.pcm.SrcQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteOrder

class AutoEqAndDitherTest {

    @Test
    fun autoEqCatalogSearchesByModelBrandAndFormFactor() {
        val hexa = AutoEqCatalog.search("hexa", AutoEqFormFactor.IEM)
        assertEquals(1, hexa.size)
        assertEquals("Truthear", hexa.first().brand)

        val planars = AutoEqCatalog.search("", AutoEqFormFactor.PLANAR)
        assertTrue(planars.size >= 4)
        assertTrue(planars.all { it.formFactor == AutoEqFormFactor.PLANAR })

        val preset = hexa.first().toEqPreset()
        assertEquals(EqMode.PARAMETRIC, preset.mode)
        assertTrue(preset.parametricFilters.size >= 5)
    }

    @Test
    fun autoEqSuggestsMatchForConnectedBluetoothDeviceLabel() {
        val xm5 = AutoEqCatalog.suggestForDeviceName("WH-1000XM5")
        assertNotNull(xm5)
        assertEquals("Sony", xm5!!.brand)

        val buds = AutoEqCatalog.suggestForDeviceName("Samsung Galaxy Buds2 Pro")
        assertNotNull(buds)
        assertEquals("Samsung", buds!!.brand)
    }

    @Test
    fun noiseShapedDitherConvertsFloat64ToPcm16Cleanly() {
        val frames = 64
        val srcFmt = PcmFormat(sampleRateHz = 44_100, channelCount = 2, sampleFormat = PcmSampleFormat.FLOAT_64)
        val dstFmt = PcmFormat(sampleRateHz = 44_100, channelCount = 2, sampleFormat = PcmSampleFormat.PCM_16)
        val src = AudioBlock(PcmBuffer.allocateDirect(srcFmt.framesToBytes(frames)), srcFmt)
        val dst = AudioBlock(PcmBuffer.allocateDirect(dstFmt.framesToBytes(frames)), dstFmt)

        val sBuf = src.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames * 2) {
            sBuf.putDouble(0.25)
        }
        src.setValidFrames(frames)

        val outFrames = PcmConverter.convertBlock(
            src = src,
            dst = dst,
            applyTpdfDither = true,
            ditherMode = DitherMode.NOISE_SHAPED_TPDF
        )
        assertEquals(frames, outFrames)
        val dBuf = dst.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val firstSample = dBuf.short.toInt()
        // 0.25 * 32767 ≈ 8192 ± 2 LSB with noise-shaped TPDF dither
        assertTrue("Expected ~8192, got $firstSample", firstSample in 8188..8196)
    }

    @Test
    fun driverProfileCodecRoundTripsDitherAndResamplerQuality() {
        val original = AudioDriverProfile.defaultFor(AudioOutputDriver.HI_RES).copy(
            ditherMode = DitherMode.NOISE_SHAPED_TPDF,
            resamplerQuality = SrcQuality.STUDIO
        )
        val encoded = AudioDriverProfileCodec.encode(original)
        val decoded = AudioDriverProfileCodec.decode(encoded, AudioOutputDriver.HI_RES)
        assertEquals(DitherMode.NOISE_SHAPED_TPDF, decoded.ditherMode)
        assertEquals(SrcQuality.STUDIO, decoded.resamplerQuality)
    }
}
