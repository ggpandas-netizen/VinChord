package com.vinchord.player

import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.BackupPlaylistRecord
import com.vinchord.player.library.BackupTrackStatsRecord
import com.vinchord.player.library.CueSheetParser
import com.vinchord.player.library.CueUriCodec
import com.vinchord.player.library.PlaylistPortabilityCodec
import com.vinchord.player.library.VinChordBackupCodec
import com.vinchord.player.library.VinChordBackupPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CueAndBackupTest {

    @Test
    fun parsesStandardCueSheetWith75FpsTimestamps() {
        val cue = """
            REM GENRE Jazz
            REM DATE 1959
            PERFORMER "Miles Davis"
            TITLE "Kind of Blue"
            FILE "Kind of Blue.flac" WAVE
              TRACK 01 AUDIO
                TITLE "So What"
                PERFORMER "Miles Davis"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Freddie Freeloader"
                INDEX 00 09:20:00
                INDEX 01 09:22:30
              TRACK 03 AUDIO
                TITLE "Blue in Green"
                INDEX 01 19:08:45
        """.trimIndent()

        val parsed = CueSheetParser.parse(cue)
        assertEquals("Kind of Blue", parsed.albumTitle)
        assertEquals("Miles Davis", parsed.albumPerformer)
        assertEquals("Jazz", parsed.genre)
        assertEquals(1959, parsed.year)
        assertEquals(3, parsed.tracks.size)

        assertEquals(0L, parsed.tracks[0].startMs)
        // 09:22:30 -> (9*60 + 22)*1000 + (30*1000)/75 = 562400 ms
        assertEquals(562_400L, parsed.tracks[0].endMs)
        assertEquals(562_400L, parsed.tracks[1].startMs)
        assertEquals("Miles Davis", parsed.tracks[1].performer)
        assertEquals(0L, parsed.tracks[2].endMs) // plays to end of file
    }

    @Test
    fun cueUriCodecRoundTripsWithoutBreakingBaseUri() {
        val base = "content://com.android.externalstorage.documents/document/primary%3AMusic%2Falbum.flac"
        val encoded = CueUriCodec.encode(base, trackNumber = 2, startMs = 562_400L, endMs = 1_148_600L)
        val parsed = CueUriCodec.parse(encoded)
        assertNotNull(parsed)
        assertEquals(base, parsed!!.baseUri)
        assertEquals(2, parsed.trackNumber)
        assertEquals(562_400L, parsed.startMs)
        assertEquals(1_148_600L, parsed.endMs)
        assertEquals(base, CueUriCodec.stripFragment(encoded))
    }

    @Test
    fun m3u8ExportAndSmartLibraryMatchWorksAcrossPaths() {
        val t1 = TrackEntity(
            id = 10L,
            contentUri = "content://media/10",
            filePath = "/storage/emulated/0/Music/01 So What.flac",
            title = "So What",
            artist = "Miles Davis",
            album = "Kind of Blue",
            durationMs = 562_000L
        )
        val t2 = TrackEntity(
            id = 11L,
            contentUri = "content://media/11",
            filePath = "/storage/emulated/0/Music/02 Blue in Green.flac",
            title = "Blue in Green",
            artist = "Miles Davis",
            album = "Kind of Blue",
            durationMs = 337_000L
        )
        val m3u = PlaylistPortabilityCodec.exportM3u8("Late Night Jazz", listOf(t1, t2))
        assertTrue(m3u.startsWith("#EXTM3U"))

        // Simulate imported playlist from desktop with Windows paths
        val desktopM3u = """
            #EXTM3U
            #PLAYLIST:Late Night Jazz
            #EXTINF:562,Miles Davis - So What
            D:\Music\Jazz\01 So What.flac
            #EXTINF:337,Miles Davis - Blue in Green
            D:\Music\Jazz\different_name.flac
        """.trimIndent()
        val (name, entries) = PlaylistPortabilityCodec.parseM3u8(desktopM3u)
        assertEquals("Late Night Jazz", name)
        assertEquals(2, entries.size)

        val matched = PlaylistPortabilityCodec.matchEntriesToLibrary(entries, listOf(t1, t2))
        assertEquals(listOf(10L, 11L), matched.map { it.id })
    }

    @Test
    fun vinbackupCodecRoundTripsPlaylistsAndStats() {
        val t = TrackEntity(
            id = 5L,
            contentUri = "content://media/5",
            filePath = "/Music/Track.flac",
            title = "Track One",
            artist = "Artist A",
            album = "Album A",
            isFavourite = true,
            playCount = 14
        )
        val ref = VinChordBackupCodec.refFromTrack(t)
        val payload = VinChordBackupPayload(
            playlists = listOf(BackupPlaylistRecord(name = "Audiophile Test", tracks = listOf(ref))),
            trackStats = listOf(BackupTrackStatsRecord(ref = ref, isFavourite = true, playCount = 14)),
            customEqPresetsJson = listOf("{\"name\":\"My Custom\"}")
        )
        val json = VinChordBackupCodec.encode(payload)
        val decoded = VinChordBackupCodec.decode(json)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.playlists.size)
        assertEquals("Audiophile Test", decoded.playlists.first().name)
        assertEquals(14, decoded.trackStats.first().playCount)
        assertEquals(1, decoded.customEqPresetsJson.size)
    }
}
