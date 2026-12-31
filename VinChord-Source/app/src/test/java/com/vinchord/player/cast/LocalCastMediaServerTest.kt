package com.vinchord.player.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCastMediaServerTest {

    @Test
    fun parseRequestPath_validatesSessionTokenAndKind() {
        val validTrack = LocalCastMediaServer.parseRequestPath("/s/abc123/track/42", "abc123")
        assertEquals("track" to 42L, validTrack)

        val validArt = LocalCastMediaServer.parseRequestPath("/s/abc123/art/99", "abc123")
        assertEquals("art" to 99L, validArt)

        assertNull(LocalCastMediaServer.parseRequestPath("/s/wrong/track/42", "abc123"))
        assertNull(LocalCastMediaServer.parseRequestPath("/s/abc123/other/42", "abc123"))
        assertNull(LocalCastMediaServer.parseRequestPath("/s/abc123/track/notanumber", "abc123"))
    }

    @Test
    fun parseByteRange_handlesOpenEndedClosedAndSuffixRanges() {
        val closed = LocalCastMediaServer.parseByteRange("bytes=0-1023", 5000L)
        assertNotNull(closed)
        assertEquals(0L, closed!!.start)
        assertEquals(1023L, closed.end)
        assertTrue(closed.isPartial)

        val openEnded = LocalCastMediaServer.parseByteRange("bytes=1024-", 5000L)
        assertNotNull(openEnded)
        assertEquals(1024L, openEnded!!.start)
        assertEquals(4999L, openEnded.end)

        val suffix = LocalCastMediaServer.parseByteRange("bytes=-500", 5000L)
        assertNotNull(suffix)
        assertEquals(4500L, suffix!!.start)
        assertEquals(4999L, suffix.end)

        assertNull(LocalCastMediaServer.parseByteRange("bytes=6000-7000", 5000L))
        assertNull(LocalCastMediaServer.parseByteRange("bytes=500-100", 5000L))
    }

    @Test
    fun resolveAudioMimeType_mapsCommonHiResAndLossyFormats() {
        assertEquals("audio/flac", LocalCastMediaServer.resolveAudioMimeType("FLAC", "flac", "/music/song.flac", ""))
        assertEquals("audio/mpeg", LocalCastMediaServer.resolveAudioMimeType("MP3", "mp3", "/music/song.mp3", ""))
        assertEquals("audio/mp4", LocalCastMediaServer.resolveAudioMimeType("M4A", "aac", "/music/song.m4a", ""))
        assertEquals("audio/ogg", LocalCastMediaServer.resolveAudioMimeType("OGG", "opus", "/music/song.opus", ""))
        assertEquals("audio/wav", LocalCastMediaServer.resolveAudioMimeType("WAV", "pcm", "/music/song.wav", ""))
    }
}
