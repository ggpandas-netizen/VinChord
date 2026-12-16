package com.vinchord.player

import com.vinchord.player.cloud.CloudTrackHelper
import com.vinchord.player.data.local.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolishAndCloudParityTest {

    private fun localTrack(id: Long = 1L) = TrackEntity(
        id = id,
        contentUri = "content://media/external/audio/media/$id",
        title = "Local Song $id",
        artist = "Local Artist",
        folderPath = "/Music/Lossless"
    )

    private fun cloudTrack(id: Long = -101L, serverName: String = "NaviHome") = TrackEntity(
        id = id,
        contentUri = "https://music.example.com/rest/stream?id=$id",
        title = "Cloud Song $id",
        artist = "Cloud Artist",
        folderPath = "Cloud · $serverName"
    )

    @Test
    fun localTrack_isAlwaysPlayableEvenWhenOffline() {
        val local = localTrack(42L)
        assertTrue(
            CloudTrackHelper.isTrackPlayable(
                track = local,
                enabledServerNames = emptySet(),
                downloadedIds = emptySet(),
                isNetworkAvailable = false
            )
        )
    }

    @Test
    fun uncachedCloudTrack_isGreyedOutWhenServerDisconnectedOrOffline() {
        val cloud = cloudTrack(-201L, "NaviHome")
        assertFalse(
            CloudTrackHelper.isTrackPlayable(
                track = cloud,
                enabledServerNames = emptySet(),
                downloadedIds = emptySet(),
                isNetworkAvailable = true
            )
        )
        assertFalse(
            CloudTrackHelper.isTrackPlayable(
                track = cloud,
                enabledServerNames = setOf("NaviHome"),
                downloadedIds = emptySet(),
                isNetworkAvailable = false
            )
        )
        assertTrue(
            CloudTrackHelper.isTrackPlayable(
                track = cloud,
                enabledServerNames = setOf("NaviHome"),
                downloadedIds = emptySet(),
                isNetworkAvailable = true
            )
        )
    }

    @Test
    fun cachedCloudTrack_isUngreyedAndPlayableWhenCloudDisconnected() {
        val cached = cloudTrack(-301L, "NaviHome")
        assertTrue(
            CloudTrackHelper.isTrackPlayable(
                track = cached,
                enabledServerNames = emptySet(),
                downloadedIds = setOf(-301L),
                isNetworkAvailable = false
            )
        )
    }

    @Test
    fun filterPlayableQueue_keepsLocalAndCachedTracksAndSkipsDisconnectedCloudTracks() {
        val t1 = localTrack(1L)
        val t2 = cloudTrack(-10L, "NaviHome")
        val t3 = cloudTrack(-20L, "NaviHome")
        val mixed = listOf(t1, t2, t3)

        val result = CloudTrackHelper.filterPlayableQueue(
            tracks = mixed,
            startIndex = 2,
            enabledServerNames = emptySet(),
            downloadedIds = setOf(-20L),
            isNetworkAvailable = false
        )
        assertNotNull(result)
        assertEquals(listOf(1L, -20L), result!!.first.map { it.id })
        assertEquals(1, result.second)

        val allDisconnected = CloudTrackHelper.filterPlayableQueue(
            tracks = listOf(t2),
            startIndex = 0,
            enabledServerNames = emptySet(),
            downloadedIds = emptySet(),
            isNetworkAvailable = false
        )
        assertNull(allDisconnected)
    }
}
