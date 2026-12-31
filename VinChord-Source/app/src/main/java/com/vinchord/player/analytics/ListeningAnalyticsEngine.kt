package com.vinchord.player.analytics

import com.vinchord.player.data.local.AnalyticsDao
import com.vinchord.player.data.local.DailyListeningPoint
import com.vinchord.player.data.local.ListeningEventEntity
import com.vinchord.player.data.local.ListeningSessionEntity
import com.vinchord.player.data.local.RankedStat
import com.vinchord.player.data.local.TrackDao
import com.vinchord.player.data.local.TrackEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

data class ListeningStatsSnapshot(
    val totalListeningMs: Long = 0L,
    val totalPlays: Int = 0,
    val uniqueSongs: Int = 0,
    val uniqueArtists: Int = 0,
    val uniqueAlbums: Int = 0,
    val totalSessions: Int = 0,
    val longestSessionMs: Long = 0L,
    val maxDistinctInSession: Int = 0,
    val topTracks: List<RankedStat> = emptyList(),
    val topArtists: List<RankedStat> = emptyList(),
    val topAlbums: List<RankedStat> = emptyList(),
    val recentSessions: List<ListeningSessionEntity> = emptyList(),
    val recentEvents: List<ListeningEventEntity> = emptyList(),
    val dailyActivity: List<DailyListeningPoint> = emptyList()
)

class ListeningAnalyticsEngine(
    private val analyticsDao: AnalyticsDao,
    private val trackDao: TrackDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var activeTrack: TrackEntity? = null
    private var activeStartedAt: Long = 0L
    private var accumulatedActiveMs: Long = 0L
    private var lastTickRealtimeMs: Long = 0L
    private var isPlayingNow: Boolean = false
    private var hasRecordedPlayForCurrentSpan: Boolean = false
    private var wasSeekedForCurrentSpan: Boolean = false
    private var hasMarkedRecentlyPlayedForSpan: Boolean = false

    fun observeStats(): Flow<ListeningStatsSnapshot> {
        val ninetyDaysAgo = System.currentTimeMillis() - 90L * 86_400_000L
        val totalsFlow = combine(
            analyticsDao.observeTotalListeningMs(),
            analyticsDao.observeTotalPlays(),
            analyticsDao.observeUniqueSongsCount(),
            analyticsDao.observeUniqueArtistsCount(),
            analyticsDao.observeUniqueAlbumsCount()
        ) { totalMs, plays, uniqueSongs, uniqueArtists, uniqueAlbums ->
            arrayOf(totalMs, plays.toLong(), uniqueSongs.toLong(), uniqueArtists.toLong(), uniqueAlbums.toLong())
        }

        val sessionFlow = combine(
            analyticsDao.observeSessionCount(),
            analyticsDao.observeLongestSessionMs(),
            analyticsDao.observeMaxDistinctInSession(),
            analyticsDao.observeRecentSessions(),
            analyticsDao.observeRecentEvents()
        ) { count, longest, maxDistinct, sessions, events ->
            SessionBundle(count, longest, maxDistinct, sessions, events)
        }

        val rankedFlow = combine(
            analyticsDao.observeTopTracks(),
            analyticsDao.observeTopArtists(),
            analyticsDao.observeTopAlbums(),
            analyticsDao.observeDailyActivity(ninetyDaysAgo)
        ) { tracks, artists, albums, daily ->
            RankedBundle(tracks, artists, albums, daily)
        }

        return combine(totalsFlow, sessionFlow, rankedFlow) { totals, sessions, ranked ->
            ListeningStatsSnapshot(
                totalListeningMs = totals[0],
                totalPlays = totals[1].toInt(),
                uniqueSongs = totals[2].toInt(),
                uniqueArtists = totals[3].toInt(),
                uniqueAlbums = totals[4].toInt(),
                totalSessions = sessions.count,
                longestSessionMs = sessions.longestMs,
                maxDistinctInSession = sessions.maxDistinct,
                topTracks = ranked.tracks,
                topArtists = ranked.artists,
                topAlbums = ranked.albums,
                recentSessions = sessions.recentSessions,
                recentEvents = sessions.recentEvents,
                dailyActivity = ranked.daily
            )
        }
    }

    @Synchronized
    fun onTrackChanged(newTrack: TrackEntity?, isPlaying: Boolean) {
        flushCurrentSpan()
        activeTrack = newTrack
        activeStartedAt = System.currentTimeMillis()
        accumulatedActiveMs = 0L
        hasRecordedPlayForCurrentSpan = false
        wasSeekedForCurrentSpan = false
        hasMarkedRecentlyPlayedForSpan = false
        isPlayingNow = isPlaying
        lastTickRealtimeMs = if (isPlaying) System.currentTimeMillis() else 0L
    }

    @Synchronized
    fun onUserSeeked() {
        if (!hasMarkedRecentlyPlayedForSpan) {
            wasSeekedForCurrentSpan = true
        }
    }

    private fun checkRecentlyPlayedThresholdLocked(track: TrackEntity, now: Long) {
        if (hasMarkedRecentlyPlayedForSpan || wasSeekedForCurrentSpan) return
        val dur = track.durationMs
        val thresholdMs = if (dur > 0L) (dur * 0.30).toLong().coerceAtLeast(3_000L) else 15_000L
        if (accumulatedActiveMs > thresholdMs) {
            hasMarkedRecentlyPlayedForSpan = true
            scope.launch {
                if (track.id < 0L) {
                    val existing = trackDao.getById(track.id)
                    if (existing == null) {
                        trackDao.insertTrack(
                            track.copy(
                                lastPlayedAt = now,
                                dateAdded = if (track.dateAdded > 0L) track.dateAdded else now
                            )
                        )
                    } else {
                        trackDao.touchLastPlayed(track.id, now)
                    }
                } else {
                    trackDao.touchLastPlayed(track.id, now)
                }
            }
        }
    }

    @Synchronized
    fun onIsPlayingChanged(isPlaying: Boolean) {
        val now = System.currentTimeMillis()
        if (isPlayingNow && lastTickRealtimeMs > 0L) {
            val delta = (now - lastTickRealtimeMs).coerceIn(0L, 120_000L)
            accumulatedActiveMs += delta
            activeTrack?.let { checkRecentlyPlayedThresholdLocked(it, now) }
        }
        isPlayingNow = isPlaying
        lastTickRealtimeMs = if (isPlaying) now else 0L
        if (!isPlaying) {
            flushCurrentSpan()
        }
    }

    @Synchronized
    fun onPlaybackHeartbeat() {
        val track = activeTrack ?: return
        if (!isPlayingNow) return
        val now = System.currentTimeMillis()
        if (lastTickRealtimeMs > 0L) {
            val delta = (now - lastTickRealtimeMs).coerceIn(0L, 15_000L)
            accumulatedActiveMs += delta
        }
        lastTickRealtimeMs = now
        checkRecentlyPlayedThresholdLocked(track, now)
    }

    @Synchronized
    fun flushCurrentSpan() {
        val track = activeTrack ?: return
        val now = System.currentTimeMillis()
        if (isPlayingNow && lastTickRealtimeMs > 0L) {
            val delta = (now - lastTickRealtimeMs).coerceIn(0L, 60_000L)
            accumulatedActiveMs += delta
            lastTickRealtimeMs = now
        }

        val elapsed = accumulatedActiveMs
        if (elapsed < MIN_LOGGABLE_MS) {
            accumulatedActiveMs = 0L
            return
        }

        val playThresholdMs = if (track.durationMs > 0L) (track.durationMs * 0.30).toLong().coerceAtLeast(3_000L) else 15_000L
        val qualifiesAsPlay = !hasRecordedPlayForCurrentSpan && !wasSeekedForCurrentSpan && elapsed > playThresholdMs
        if (qualifiesAsPlay) {
            hasRecordedPlayForCurrentSpan = true
        }
        val started = if (activeStartedAt > 0L) activeStartedAt else now - elapsed
        accumulatedActiveMs = 0L

        scope.launch {
            persistListeningSpan(track, started, now, elapsed, qualifiesAsPlay)
        }
    }

    private suspend fun persistListeningSpan(
        track: TrackEntity,
        startedAt: Long,
        endedAt: Long,
        elapsedMs: Long,
        countedAsPlay: Boolean
    ) {
        val latestSession = analyticsDao.getLatestSession()
        val sessionId = if (latestSession != null && (startedAt - latestSession.endedAt) <= SESSION_GAP_MS) {
            val updated = latestSession.copy(
                endedAt = maxOf(latestSession.endedAt, endedAt),
                totalDurationMs = latestSession.totalDurationMs + elapsedMs,
                trackCount = latestSession.trackCount + if (countedAsPlay) 1 else 0
            )
            analyticsDao.updateSession(updated)
            updated.id
        } else {
            analyticsDao.insertSession(
                ListeningSessionEntity(
                    startedAt = startedAt,
                    endedAt = endedAt,
                    totalDurationMs = elapsedMs,
                    trackCount = if (countedAsPlay) 1 else 0,
                    distinctTrackCount = if (countedAsPlay) 1 else 0
                )
            )
        }

        analyticsDao.insertEvent(
            ListeningEventEntity(
                trackId = track.id,
                trackTitle = track.title,
                artist = track.artist,
                album = track.album,
                genre = track.genre,
                sessionId = sessionId,
                startedAt = startedAt,
                elapsedMs = elapsedMs,
                countedAsPlay = countedAsPlay
            )
        )

        if (countedAsPlay) {
            if (track.id < 0L && trackDao.getById(track.id) == null) {
                trackDao.insertTrack(
                    track.copy(
                        lastPlayedAt = endedAt,
                        dateAdded = if (track.dateAdded > 0L) track.dateAdded else endedAt
                    )
                )
            }
            trackDao.incrementPlayCount(track.id, endedAt)
            val distinctCount = analyticsDao.getDistinctTrackIdsInSession(sessionId).size
            val refreshed = analyticsDao.getLatestSession()
            if (refreshed != null && refreshed.id == sessionId && refreshed.distinctTrackCount != distinctCount) {
                analyticsDao.updateSession(refreshed.copy(distinctTrackCount = distinctCount))
            }
        }
    }

    suspend fun clearAllStatistics() {
        analyticsDao.clearEvents()
        analyticsDao.clearSessions()
        trackDao.resetPlayCounts()
    }

    suspend fun exportHistoryJson(profileName: String): String {
        val events = analyticsDao.getAllEventsSnapshot()
        val root = JSONObject()
        root.put("profileName", profileName)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("eventCount", events.size)
        val arr = JSONArray()
        for (e in events) {
            arr.put(
                JSONObject().apply {
                    put("trackTitle", e.trackTitle)
                    put("artist", e.artist)
                    put("album", e.album)
                    put("startedAt", e.startedAt)
                    put("elapsedMs", e.elapsedMs)
                    put("countedAsPlay", e.countedAsPlay)
                }
            )
        }
        root.put("events", arr)
        return root.toString(2)
    }

    private data class SessionBundle(
        val count: Int,
        val longestMs: Long,
        val maxDistinct: Int,
        val recentSessions: List<ListeningSessionEntity>,
        val recentEvents: List<ListeningEventEntity>
    )

    private data class RankedBundle(
        val tracks: List<RankedStat>,
        val artists: List<RankedStat>,
        val albums: List<RankedStat>,
        val daily: List<DailyListeningPoint>
    )

    /**
     * Ranks tracks using learned listening habits (completion affinity, artist/genre preference,
     * recency-weighted play count, and time-of-day affinity). Strictly returns empty when the user
     * has no real listening history yet (no hardcoded suggestions).
     */
    fun rankByListeningHabits(
        allTracks: List<TrackEntity>,
        recentEvents: List<ListeningEventEntity>
    ): List<TrackEntity> {
        val playedTracks = allTracks.filter { it.playCount > 0 || it.lastPlayedAt > 0L }
        if (playedTracks.isEmpty() && recentEvents.isEmpty()) return emptyList()

        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val currentHour = cal.get(Calendar.HOUR_OF_DAY)
        val artistScore = HashMap<String, Double>()
        val genreScore = HashMap<String, Double>()
        val trackEventBonus = HashMap<Long, Double>()

        for (ev in recentEvents) {
            val ageDays = ((now - ev.startedAt).coerceAtLeast(0L) / 86_400_000.0)
            val recencyWeight = 1.0 / (1.0 + ageDays * 0.12)
            val isEarlySkip = !ev.countedAsPlay && ev.elapsedMs in 1L until PLAY_THRESHOLD_MS
            val completionWeight = when {
                ev.countedAsPlay -> 1.5
                isEarlySkip -> -0.35
                else -> 0.35
            }
            cal.timeInMillis = ev.startedAt
            val evHour = cal.get(Calendar.HOUR_OF_DAY)
            val hourDiff = minOf(kotlin.math.abs(currentHour - evHour), 24 - kotlin.math.abs(currentHour - evHour))
            val timeBonus = if (hourDiff <= 3) 1.3 else 1.0
            val pts = recencyWeight * completionWeight * timeBonus

            if (ev.artist.isNotBlank() && ev.artist != "Unknown Artist") {
                artistScore[ev.artist.lowercase()] = (artistScore[ev.artist.lowercase()] ?: 0.0) + pts
            }
            if (ev.genre.isNotBlank()) {
                genreScore[ev.genre.lowercase()] = (genreScore[ev.genre.lowercase()] ?: 0.0) + pts
            }
            trackEventBonus[ev.trackId] = (trackEventBonus[ev.trackId] ?: 0.0) + pts
        }

        return playedTracks.sortedByDescending { t ->
            val playBase = t.playCount * 2.5
            val recentBonus = trackEventBonus[t.id] ?: 0.0
            val aBonus = (artistScore[t.artist.lowercase()] ?: 0.0) * 0.35
            val gBonus = (genreScore[t.genre.lowercase()] ?: 0.0) * 0.2
            val favBonus = if (t.isFavourite) 1.5 else 0.0
            playBase + recentBonus + aBonus + gBonus + favBonus
        }
    }

    companion object {
        const val MIN_LOGGABLE_MS = 5_000L
        const val PLAY_THRESHOLD_MS = 30_000L
        const val SESSION_GAP_MS = 20L * 60L * 1000L

        fun qualifiesAsMeaningfulPlay(elapsedMs: Long, trackDurationMs: Long): Boolean {
            if (elapsedMs <= 0L) return false
            if (trackDurationMs <= 0L) return elapsedMs >= PLAY_THRESHOLD_MS
            val required = min(PLAY_THRESHOLD_MS, (trackDurationMs * 0.5).toLong().coerceAtLeast(5_000L))
            return elapsedMs >= required
        }
    }
}
