package com.vinchord.player

import com.vinchord.player.analytics.ListeningAnalyticsEngine
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.LocalMusicScanner
import com.vinchord.player.lyrics.LrcParser
import com.vinchord.player.lyrics.LyricsRepository
import com.vinchord.player.lyrics.LyricsSyncType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VinChordUnitTest {

    @Test
    fun lrcParser_parsesLineSyncedAndTracksActiveLine() {
        val raw = """
            [00:10.00]First line
            [00:25.50]Second line
            [00:40.00]Third line
        """.trimIndent()

        val parsed = LrcParser.parse(raw, null, source = "Test")
        assertEquals(LyricsSyncType.LINE_SYNCED, parsed.syncType)
        assertEquals(3, parsed.lines.size)
        assertEquals(0, LrcParser.activeLineIndex(parsed, 12_000L))
        assertEquals(1, LrcParser.activeLineIndex(parsed, 26_000L))
        assertEquals(2, LrcParser.activeLineIndex(parsed, 45_000L))
    }

    @Test
    fun lrcParser_parsesWordSyncedEnhancedLrc() {
        val raw = "[00:05.00]<00:05.00>Hello <00:05.50>vinyl <00:06.10>world"
        val parsed = LrcParser.parse(raw, null, source = "Enhanced")
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        assertEquals(1, parsed.lines.size)
        assertEquals(3, parsed.lines[0].words.size)
        assertEquals("Hello vinyl world", parsed.lines[0].text)
    }

    @Test
    fun lrcParser_handlesIndianScriptsPlainFallbackWithoutFakeTimestamps() {
        val devanagari = "तुम ही हो\nअब तुम ही हो"
        val parsed = LrcParser.parse(null, devanagari, source = "Plain")
        assertEquals(LyricsSyncType.PLAIN, parsed.syncType)
        assertEquals(2, parsed.lines.size)
        assertEquals(-1L, parsed.lines[0].timeMs)
        assertEquals(-1, LrcParser.activeLineIndex(parsed, 15_000L))
    }

    @Test
    fun analytics_enforcesMeaningfulPlayThreshold() {
        assertFalse(ListeningAnalyticsEngine.qualifiesAsMeaningfulPlay(10_000L, 180_000L))
        assertTrue(ListeningAnalyticsEngine.qualifiesAsMeaningfulPlay(30_000L, 180_000L))
        assertFalse(ListeningAnalyticsEngine.qualifiesAsMeaningfulPlay(12_000L, 40_000L))
        assertTrue(ListeningAnalyticsEngine.qualifiesAsMeaningfulPlay(20_000L, 40_000L))
    }

    @Test
    fun scanner_splitsFeaturedArtistCreditsCleanly() {
        val parsed = LocalMusicScanner.parseArtistCredits("Arijit Singh feat. Shreya Ghoshal")
        assertEquals("Arijit Singh", parsed.primaryArtist)
        assertEquals("Shreya Ghoshal", parsed.featuredArtists)
    }

    @Test
    fun scanner_dedupKeyMatchesMediaStoreAndSafCopiesOfSameFile() {
        val msTrack = TrackEntity(
            contentUri = "content://media/external/audio/media/42",
            filePath = "/storage/emulated/0/Music/Song.flac",
            title = "Song",
            fileSizeBytes = 24_500_000L
        )
        val safTrack = TrackEntity(
            contentUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/Song.flac",
            filePath = "Song.flac",
            title = "Song",
            fileSizeBytes = 24_500_000L
        )
        assertEquals(LocalMusicScanner.dedupKey(msTrack), LocalMusicScanner.dedupKey(safTrack))
    }

    @Test
    fun lrcParser_parseTtmlWordSynced() {
        val ttml = "<tt><body><div><p begin=\"00:05.00\" end=\"00:08.00\"><span begin=\"00:05.00\">Hello </span><span begin=\"00:06.20\">Vinyl</span></p></div></body></tt>"
        val parsed = LrcParser.parse(ttml, null, source = "lrc.red")
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        assertEquals(1, parsed.lines.size)
        assertEquals(2, parsed.lines[0].words.size)
        assertEquals("Khatth", LyricsRepository.primaryArtistToken("Khatth; Suparna"))
    }
}
