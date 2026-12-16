package com.vinchord.player.library

import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.network.VinChordHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3BAnd4Test {

    private fun sampleTracks(): List<TrackEntity> = listOf(
        TrackEntity(
            id = 1L,
            contentUri = "content://media/1",
            title = "Midnight Jazz",
            artist = "Miles",
            codec = "FLAC",
            container = "FLAC",
            sampleRateHz = 96_000,
            bitDepth = 24,
            year = 2022,
            playCount = 12,
            lastPlayedAt = 2000L,
            dateAdded = 100L,
            rating = 5
        ),
        TrackEntity(
            id = 2L,
            contentUri = "content://media/2",
            title = "DSD Master",
            artist = "Norah",
            codec = "DSD64",
            container = "DSF",
            sampleRateHz = 2_822_400,
            bitDepth = 1,
            year = 2019,
            playCount = 0,
            lastPlayedAt = 0L,
            dateAdded = 300L,
            rating = 4
        ),
        TrackEntity(
            id = 3L,
            contentUri = "content://media/3",
            title = "Standard Pop",
            artist = "Nova",
            codec = "MP3",
            container = "MP3",
            sampleRateHz = 44_100,
            bitDepth = 16,
            year = 2015,
            playCount = 30,
            lastPlayedAt = 5000L,
            dateAdded = 200L,
            rating = 2
        )
    )

    @Test
    fun smartPlaylists_builtInsEvaluateAccurately() {
        val tracks = sampleTracks()
        val defs = SmartPlaylistEngine.builtInDefinitions().associateBy { it.kind }

        val recent = SmartPlaylistEngine.evaluate(defs.getValue(SmartPlaylistKind.RECENTLY_ADDED), tracks)
        assertEquals(listOf(2L, 3L, 1L), recent.map { it.id })

        val mostPlayed = SmartPlaylistEngine.evaluate(defs.getValue(SmartPlaylistKind.MOST_PLAYED), tracks)
        assertEquals(listOf(3L, 1L), mostPlayed.map { it.id })

        val neverPlayed = SmartPlaylistEngine.evaluate(defs.getValue(SmartPlaylistKind.NEVER_PLAYED), tracks)
        assertEquals(listOf(2L), neverPlayed.map { it.id })

        val hiRes = SmartPlaylistEngine.evaluate(defs.getValue(SmartPlaylistKind.HI_RES_DSD), tracks)
        assertEquals(listOf(2L, 1L), hiRes.map { it.id })

        val topRated = SmartPlaylistEngine.evaluate(defs.getValue(SmartPlaylistKind.TOP_RATED), tracks)
        assertEquals(listOf(1L, 2L), topRated.map { it.id })
    }

    @Test
    fun smartPlaylists_customRuleFiltersBySampleRateCodecRatingAndYear() {
        val tracks = sampleTracks()

        val flacHigh = SmartPlaylistEngine.evaluateRule(
            SmartPlaylistRule(minSampleRateHz = 96_000, minBitDepth = 24, codecFilter = "FLAC", minRating = 5),
            tracks
        )
        assertEquals(listOf(1L), flacHigh.map { it.id })

        val dsdOnly = SmartPlaylistEngine.evaluateRule(
            SmartPlaylistRule(codecFilter = "DSD"),
            tracks
        )
        assertEquals(listOf(2L), dsdOnly.map { it.id })

        val yearRange = SmartPlaylistEngine.evaluateRule(
            SmartPlaylistRule(minYear = 2018, maxYear = 2020),
            tracks
        )
        assertEquals(listOf(2L), yearRange.map { it.id })
    }

    @Test
    fun httpClient_configuresSharedClientAndDerivedTimeouts() {
        val shared = VinChordHttpClient.shared
        assertEquals(15_000, shared.connectTimeoutMillis)
        assertEquals(20_000, shared.readTimeoutMillis)

        val longRead = VinChordHttpClient.withTimeouts(connectSeconds = 12, readSeconds = 30)
        assertEquals(12_000, longRead.connectTimeoutMillis)
        assertEquals(30_000, longRead.readTimeoutMillis)
        assertFalse(SmartPlaylistRule().hasAnyConstraint())
        assertTrue(SmartPlaylistRule(minRating = 4).hasAnyConstraint())
    }
}
