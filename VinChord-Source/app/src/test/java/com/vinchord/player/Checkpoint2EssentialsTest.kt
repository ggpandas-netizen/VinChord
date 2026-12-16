package com.vinchord.player

import com.vinchord.player.playback.MultiQueueCodec
import com.vinchord.player.playback.SavedQueueSlot
import com.vinchord.player.scrobble.PendingScrobble
import com.vinchord.player.scrobble.ScrobbleProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Checkpoint2EssentialsTest {

    @Test
    fun scrobbleThresholdMatchesLastFmAndListenBrainzSpec() {
        // Tracks under 30s never scrobble
        assertFalse(ScrobbleProtocol.shouldScrobble(playedMs = 25_000L, durationMs = 25_000L))
        // 3-minute track scrobbles at 50% (90s)
        assertFalse(ScrobbleProtocol.shouldScrobble(playedMs = 89_000L, durationMs = 180_000L))
        assertTrue(ScrobbleProtocol.shouldScrobble(playedMs = 90_000L, durationMs = 180_000L))
        // 12-minute track scrobbles at 4-minute cap (240s)
        assertFalse(ScrobbleProtocol.shouldScrobble(playedMs = 239_000L, durationMs = 720_000L))
        assertTrue(ScrobbleProtocol.shouldScrobble(playedMs = 240_000L, durationMs = 720_000L))
    }

    @Test
    fun listenBrainzPayloadAndLastFmSignatureAreDeterministic() {
        val item = PendingScrobble(
            artist = "Miles Davis",
            title = "So What",
            album = "Kind of Blue",
            durationSec = 562L,
            listenedAtEpochSec = 1_765_000_000L
        )
        val json = ScrobbleProtocol.buildListenBrainzPayload("single", listOf(item))
        assertTrue(json.contains("\"listen_type\":\"single\""))
        assertTrue(json.contains("\"artist_name\":\"Miles Davis\""))
        assertTrue(json.contains("\"track_name\":\"So What\""))

        val sig = ScrobbleProtocol.signLastFmParams(
            params = mapOf("method" to "track.scrobble", "api_key" to "abc", "artist" to "Miles Davis"),
            apiSecret = "secret123"
        )
        assertEquals(32, sig.length)
        assertTrue(sig.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun multiQueueCodecRoundTripsSavedQueueSlotsWithResumeState() {
        val slots = listOf(
            SavedQueueSlot(
                id = "q1",
                name = "Late Night Vinyl",
                trackIds = listOf(10L, 11L, 12L),
                activeIndex = 1,
                positionMs = 142_500L,
                updatedAtEpochMs = 1_765_000_000_000L
            ),
            SavedQueueSlot(
                id = "q2",
                name = "Commute Mix",
                trackIds = listOf(42L, 43L),
                activeIndex = 0,
                positionMs = 12_000L,
                updatedAtEpochMs = 1_765_000_100_000L
            )
        )
        val encoded = MultiQueueCodec.encode(slots)
        val decoded = MultiQueueCodec.decode(encoded)
        assertEquals(2, decoded.size)
        assertEquals("Late Night Vinyl", decoded[0].name)
        assertEquals(listOf(10L, 11L, 12L), decoded[0].trackIds)
        assertEquals(1, decoded[0].activeIndex)
        assertEquals(142_500L, decoded[0].positionMs)
    }
}
