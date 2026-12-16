package com.vinchord.player

import com.vinchord.player.audio.decoder.DopReferencePacker
import com.vinchord.player.audio.decoder.DsdContainerKind
import com.vinchord.player.audio.decoder.DsdHeaderParser
import com.vinchord.player.audio.decoder.DsdStreamHeader
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioDriverProfileCodec
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.audio.driver.DsdOutputMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DsdEngineTest {

    @Test
    fun parsesSonyDsfV101HeaderCorrectly() {
        val buf = ByteBuffer.allocate(92).order(ByteOrder.LITTLE_ENDIAN)
        // 'DSD ' chunk (28 bytes)
        buf.put("DSD ".toByteArray(Charsets.US_ASCII))
        buf.putLong(28L)
        buf.putLong(4096L) // total file size
        buf.putLong(0L)    // metadata ptr
        // 'fmt ' chunk (52 bytes)
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putLong(52L)
        buf.putInt(1)          // format version
        buf.putInt(0)          // format ID = 0 (DSD raw)
        buf.putInt(2)          // channel type = stereo
        buf.putInt(2)          // channel num = 2
        buf.putInt(2_822_400)  // DSD64
        buf.putInt(1)          // LSB-first
        buf.putLong(2_822_400L) // 1 second
        buf.putInt(4096)       // block size per channel
        buf.putInt(0)          // reserved
        // 'data' chunk header (12 bytes)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putLong(705_612L)  // 12 + 705600 bytes

        val header = DsdHeaderParser.parseDsfHeader(buf.array())
        assertNotNull(header)
        assertEquals(DsdContainerKind.DSF, header!!.container)
        assertEquals(2_822_400, header.dsdSampleRateHz)
        assertEquals(2, header.channelCount)
        assertTrue(header.isLsbFirst)
        assertEquals(4096, header.blockSizePerChannel)
        assertEquals(92L, header.dataOffsetBytes)
        assertEquals(705_600L, header.dataSizeBytes)
        assertEquals(1_000_000L, header.durationUs)
        assertEquals(176_400, header.dopCarrierRateHz)

        val roundTrip = DsdStreamHeader.fromInitData(header.toInitData())
        assertNotNull(roundTrip)
        assertEquals(header.dsdSampleRateHz, roundTrip!!.dsdSampleRateHz)
        assertEquals(header.channelCount, roundTrip.channelCount)
        assertEquals(header.isLsbFirst, roundTrip.isLsbFirst)
    }

    @Test
    fun parsesPhilipsDsdiffHeaderCorrectly() {
        val buf = ByteBuffer.allocate(128).order(ByteOrder.BIG_ENDIAN)
        buf.put("FRM8".toByteArray(Charsets.US_ASCII))
        buf.putLong(116L)
        buf.put("DSD ".toByteArray(Charsets.US_ASCII))

        // PROP chunk: 'SND ' (4) + FS (16) + CHNL (14) + CMPR (16) = 50 bytes
        buf.put("PROP".toByteArray(Charsets.US_ASCII))
        buf.putLong(50L)
        buf.put("SND ".toByteArray(Charsets.US_ASCII))
        buf.put("FS  ".toByteArray(Charsets.US_ASCII))
        buf.putLong(4L)
        buf.putInt(5_644_800) // DSD128
        buf.put("CHNL".toByteArray(Charsets.US_ASCII))
        buf.putLong(2L)
        buf.putShort(2)
        buf.put("CMPR".toByteArray(Charsets.US_ASCII))
        buf.putLong(4L)
        buf.put("DSD ".toByteArray(Charsets.US_ASCII))

        // DSD sound data chunk
        buf.put("DSD ".toByteArray(Charsets.US_ASCII))
        buf.putLong(1_411_200L)

        val header = DsdHeaderParser.parseDffHeader(buf.array())
        assertNotNull(header)
        assertEquals(DsdContainerKind.DFF, header!!.container)
        assertEquals(5_644_800, header.dsdSampleRateHz)
        assertEquals(2, header.channelCount)
        assertEquals(false, header.isLsbFirst)
        assertEquals(352_800, header.dopCarrierRateHz)
    }

    @Test
    fun packsDop11FramesWithAlternatingMarkersAndLsbReversal() {
        // 2 DoP stereo frames = 8 interleaved DSD bytes:
        // Frame 0: L_hi=0x80(rev->0x01), R_hi=0x01(rev->0x80), L_lo=0xF0(rev->0x0F), R_lo=0x0F(rev->0xF0)
        // Frame 1: L_hi=0xAA(rev->0x55), R_hi=0x55(rev->0xAA), L_lo=0x00, R_lo=0xFF
        val input = byteArrayOf(
            0x80.toByte(), 0x01.toByte(), 0xF0.toByte(), 0x0F.toByte(),
            0xAA.toByte(), 0x55.toByte(), 0x00.toByte(), 0xFF.toByte()
        )
        val dop = DopReferencePacker.packDop24Le(input, channels = 2, isLsbFirst = true)
        assertEquals(12, dop.size) // 2 frames * 2 ch * 3 bytes

        // Frame 0 L: [low=0x0F, high=0x01, marker=0x05]
        assertEquals(0x0F.toByte(), dop[0])
        assertEquals(0x01.toByte(), dop[1])
        assertEquals(0x05.toByte(), dop[2])
        // Frame 0 R: [low=0xF0, high=0x80, marker=0x05]
        assertEquals(0xF0.toByte(), dop[3])
        assertEquals(0x80.toByte(), dop[4])
        assertEquals(0x05.toByte(), dop[5])
        // Frame 1 L: [low=0x00, high=0x55, marker=0xFA]
        assertEquals(0x00.toByte(), dop[6])
        assertEquals(0x55.toByte(), dop[7])
        assertEquals(0xFA.toByte(), dop[8])
        // Frame 1 R: [low=0xFF, high=0xAA, marker=0xFA]
        assertEquals(0xFF.toByte(), dop[9])
        assertEquals(0xAA.toByte(), dop[10])
        assertEquals(0xFA.toByte(), dop[11])
    }

    @Test
    fun driverProfileCodecRoundTripsDsdSettings() {
        val original = AudioDriverProfile.defaultFor(AudioOutputDriver.USB_EXCLUSIVE).copy(
            dsdOutputMode = DsdOutputMode.DOP_PREFERRED,
            dsdSacdGain6Db = false
        )
        val encoded = AudioDriverProfileCodec.encode(original)
        val decoded = AudioDriverProfileCodec.decode(encoded, AudioOutputDriver.USB_EXCLUSIVE)
        assertEquals(DsdOutputMode.DOP_PREFERRED, decoded.dsdOutputMode)
        assertEquals(false, decoded.dsdSacdGain6Db)
    }
}
