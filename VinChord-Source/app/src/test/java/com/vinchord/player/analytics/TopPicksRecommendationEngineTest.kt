package com.vinchord.player.analytics

import com.vinchord.player.data.local.ListeningEventEntity
import com.vinchord.player.data.local.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TopPicksRecommendationEngineTest {

    private fun track(
        id: Long,
        title: String = "Track $id",
        artist: String = "Artist $id",
        album: String = "Album $id",
        genre: String = "Indian Pop",
        language: String = "Hindi",
        year: Int = 2024,
        playCount: Int = 0,
        lastPlayedAt: Long = 0L,
        isFavourite: Boolean = false,
        artworkUri: String = "content://art/$id",
        durationMs: Long = 200_000L
    ) = TrackEntity(
        id = id,
        contentUri = "content://audio/$id",
        title = title,
        artist = artist,
        album = album,
        genre = genre,
        language = language,
        year = year,
        playCount = playCount,
        lastPlayedAt = lastPlayedAt,
        isFavourite = isFavourite,
        artworkUri = artworkUri,
        durationMs = durationMs
    )

    @Test
    fun splitsMultiTokenGenreCleanlyInsteadOfRawSemicolonString() {
        val now = 1_700_000_000_000L
        val tracks = listOf(
            track(1, artist = "Hansika Pareek", genre = "Indian Pop; Indian", playCount = 8, lastPlayedAt = now - 3_600_000L),
            track(2, artist = "Darshan Raval", genre = "Indian Pop; Indian", playCount = 5, lastPlayedAt = now - 7_200_000L),
            track(3, artist = "KhoslaRaghu", genre = "Indian Pop", playCount = 4, lastPlayedAt = now - 10_800_000L)
        )

        val picks = TopPicksRecommendationEngine.buildTopPicks(
            allTracks = tracks,
            habitRankedTracks = tracks,
            recentEvents = emptyList(),
            nowMs = now,
            localHourOfDay = 19,
            seed = 42
        )

        val genrePick = picks.firstOrNull { it.useAnimatedAbstract }
        assertNotNull(genrePick)
        assertFalse(genrePick!!.title.contains(";"))
        assertTrue(genrePick.title.contains("Indian Pop"))
    }

    @Test
    fun earlySkipsPenalizeTrackBelowCompletedHeavyRotationTrack() {
        val now = 1_700_000_000_000L
        val skippedTrack = track(1, title = "Skipped Often", artist = "Artist A", playCount = 2, lastPlayedAt = now - 1_000_000L)
        val completedTrack = track(2, title = "Played In Full", artist = "Artist B", playCount = 5, lastPlayedAt = now - 1_000_000L)

        val events = listOf(
            ListeningEventEntity(1, 1, "Skipped Often", "Artist A", "Album 1", "Indian Pop", now - 200_000L, 6_000L, false),
            ListeningEventEntity(2, 1, "Skipped Often", "Artist A", "Album 1", "Indian Pop", now - 150_000L, 8_000L, false),
            ListeningEventEntity(3, 1, "Skipped Often", "Artist A", "Album 1", "Indian Pop", now - 100_000L, 5_000L, false),
            ListeningEventEntity(4, 2, "Played In Full", "Artist B", "Album 2", "Indian Pop", now - 120_000L, 185_000L, true),
            ListeningEventEntity(5, 2, "Played In Full", "Artist B", "Album 2", "Indian Pop", now - 60_000L, 190_000L, true)
        )

        val picks = TopPicksRecommendationEngine.buildTopPicks(
            allTracks = listOf(skippedTrack, completedTrack),
            habitRankedTracks = listOf(completedTrack, skippedTrack),
            recentEvents = events,
            nowMs = now,
            localHourOfDay = 18,
            seed = 7
        )

        val heavyPick = picks.firstOrNull { !it.useAnimatedAbstract }
        assertNotNull(heavyPick)
        assertEquals("Played In Full", heavyPick!!.title)
    }

    @Test
    fun sequencesPlaylistUsingSessionCoPlayTransitionsAndSmoothBpmGlide() {
        val now = 1_700_000_000_000L
        val t1 = track(1, title = "Anchor Ballad", artist = "Artist A", genre = "Pop", playCount = 12, lastPlayedAt = now - 10_000L)
        val t2 = track(2, title = "Smooth Follow", artist = "Artist B", genre = "Pop", playCount = 4, lastPlayedAt = now - 50_000L)
        val t3 = track(3, title = "Jarring Club", artist = "Artist C", genre = "EDM", playCount = 6, lastPlayedAt = now - 80_000L)
        val bpms = mapOf(1L to 84.0, 2L to 89.0, 3L to 142.0)

        // User repeatedly played t2 right after t1 in the same listening session
        val events = listOf(
            ListeningEventEntity(1, 1, "Anchor Ballad", "Artist A", "Album 1", "Pop", now - 600_000L, 180_000L, true),
            ListeningEventEntity(2, 2, "Smooth Follow", "Artist B", "Album 2", "Pop", now - 400_000L, 180_000L, true),
            ListeningEventEntity(3, 1, "Anchor Ballad", "Artist A", "Album 1", "Pop", now - 2_600_000L, 180_000L, true),
            ListeningEventEntity(4, 2, "Smooth Follow", "Artist B", "Album 2", "Pop", now - 2_400_000L, 180_000L, true)
        )

        val picks = TopPicksRecommendationEngine.buildTopPicks(
            allTracks = listOf(t1, t2, t3),
            habitRankedTracks = listOf(t1, t3, t2),
            recentEvents = events,
            bpmProvider = { id -> bpms[id] ?: 0.0 },
            nowMs = now,
            localHourOfDay = 21,
            seed = 3
        )

        val spotlight = picks.firstOrNull { !it.useAnimatedAbstract }
        assertNotNull(spotlight)
        assertEquals(1L, spotlight!!.tracks[0].id)
        // t2 must immediately follow t1 due to session co-play + smooth BPM glide (84 -> 89 vs 84 -> 142)
        assertEquals(2L, spotlight.tracks[1].id)
    }

    @Test
    fun interleavesArtistsToPreventBackToBackMonotony() {
        val now = 1_700_000_000_000L
        val tracks = listOf(
            track(1, artist = "Arijit Singh", genre = "Bollywood", playCount = 20, lastPlayedAt = now - 1_000L),
            track(2, artist = "Arijit Singh", genre = "Bollywood", playCount = 19, lastPlayedAt = now - 2_000L),
            track(3, artist = "Arijit Singh", genre = "Bollywood", playCount = 18, lastPlayedAt = now - 3_000L),
            track(4, artist = "Shreya Ghoshal", genre = "Bollywood", playCount = 16, lastPlayedAt = now - 4_000L),
            track(5, artist = "Darshan Raval", genre = "Bollywood", playCount = 15, lastPlayedAt = now - 5_000L)
        )

        val picks = TopPicksRecommendationEngine.buildTopPicks(
            allTracks = tracks,
            habitRankedTracks = tracks,
            recentEvents = emptyList(),
            nowMs = now,
            localHourOfDay = 20,
            seed = 5
        )

        val curated = picks.firstOrNull { it.useAnimatedAbstract }
        assertNotNull(curated)
        val firstThreeArtists = curated!!.tracks.take(3).map { it.artist }
        assertFalse(firstThreeArtists.all { it == "Arijit Singh" })
    }

    @Test
    fun buildCuratedPlaylists_withLargeLibrary_neverViolatesTimSortContract() {
        val now = 1_798_730_000_000L
        val tracks = (1L..120L).map { id ->
            track(
                id = id,
                title = "Track $id",
                artist = "Artist ${(id % 12) + 1}",
                album = "Album ${(id % 20) + 1}",
                genre = if (id % 2L == 0L) "Indian Pop; Indian" else "Indie Rock",
                playCount = (id % 9).toInt(),
                lastPlayedAt = now - (id * 3_600_000L),
                isFavourite = id % 7L == 0L
            ).copy(artworkUri = "content://media/art/$id", dateAdded = now - (id * 86_400_000L))
        }
        val events = (1..80).map { idx ->
            PlayEventEntity(
                id = idx.toLong(),
                trackId = ((idx % 40) + 1).toLong(),
                startedAt = now - (80 - idx) * 240_000L,
                listenedMs = 180_000L,
                countedAsPlay = true
            )
        }
        for (seed in 0..9) {
            val picks = TopPicksRecommendationEngine.buildCuratedPlaylists(
                allTracks = tracks,
                recentEvents = events,
                seed = seed,
                nowMs = now,
                localHourOfDay = 20,
                bpmProvider = { id -> 90.0 + (id % 35) }
            )
            assertTrue(picks.isNotEmpty())
        }
    }
}
