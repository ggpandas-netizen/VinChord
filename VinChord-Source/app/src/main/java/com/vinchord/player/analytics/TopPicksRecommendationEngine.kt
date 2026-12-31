package com.vinchord.player.analytics

import com.vinchord.player.data.local.ListeningEventEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.ArtistMetadataParser
import com.vinchord.player.library.GenreMetadataParser
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Offline-first curated playlist & sequential playback engine inspired by YouTube Music's
 * automatic recommendation and Up Next chaining system.
 *
 * Instead of static shuffled lists, every playlist is sequenced track-by-track (T_k -> T_{k+1})
 * using:
 *  - Historical session co-play transitions (tracks/artists/genres played consecutively in sessions)
 *  - Completion vs. early-skip satisfaction ratio (< 30s skip damping)
 *  - Recency-weighted play frequency & local time-of-day context
 *  - Step-by-step BPM glide (gradual tempo transitions + half/double-time compatibility)
 *  - Canonical genre, language, and era continuity
 *  - Artist/album spacing and Anchor -> Flow -> Discovery pacing for seamless sequential playback
 */
data class RecommendedPick(
    val id: String,
    val badge: String,
    val kindLabel: String,
    val title: String,
    val subtitle: String,
    val artworkUri: String,
    val useAnimatedAbstract: Boolean,
    val paletteIndex: Int,
    val tracks: List<TrackEntity>
)

object TopPicksRecommendationEngine {

    private const val DAY_MS = 86_400_000.0
    private const val SESSION_GAP_MS = 20L * 60L * 1000L
    private const val SHORT_HALF_LIFE_DAYS = 7.0
    private const val LONG_HALF_LIFE_DAYS = 45.0
    private const val EARLY_SKIP_THRESHOLD_MS = 30_000L

    private data class TrackProfile(
        val track: TrackEntity,
        val artists: List<String>,
        val artistKeys: Set<String>,
        val primaryArtistKey: String,
        val genres: List<String>,
        val genreKeys: Set<String>,
        val languageKey: String,
        val bpm: Double,
        val shortMomentum: Double,
        val longAffinity: Double,
        val contextAffinity: Double,
        val skipPenalty: Double,
        val baseScore: Double
    )

    private data class TransitionGraph(
        val trackNext: Map<Long, Map<Long, Double>>,
        val artistNext: Map<String, Map<String, Double>>,
        val genreNext: Map<String, Map<String, Double>>
    )

    fun buildTopPicks(
        allTracks: List<TrackEntity>,
        habitRankedTracks: List<TrackEntity>,
        recentEvents: List<ListeningEventEntity>,
        bpmProvider: (Long) -> Double = { 0.0 },
        nowMs: Long = System.currentTimeMillis(),
        localHourOfDay: Int = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY),
        seed: Int = 0
    ): List<RecommendedPick> {
        if (allTracks.isEmpty()) return emptyList()

        val rng = Random(seed)
        val trackById = allTracks.associateBy { it.id }

        // 1. Aggregate behavioral signals from listening events (completion, skips, recency, time-of-day)
        val trackShortMomentum = HashMap<Long, Double>()
        val trackLongAffinity = HashMap<Long, Double>()
        val trackContextAffinity = HashMap<Long, Double>()
        val trackCompleteCount = HashMap<Long, Int>()
        val trackEarlySkipCount = HashMap<Long, Int>()
        val artistAffinity = HashMap<String, Double>()
        val artistDisplay = HashMap<String, String>()
        val genreAffinity = HashMap<String, Double>()
        val genreDisplay = HashMap<String, String>()
        val contextGenreAffinity = HashMap<String, Double>()

        val ln2 = ln(2.0)
        val cal = Calendar.getInstance()
        var weightedBpmSum = 0.0
        var weightedBpmDenom = 0.0

        for (ev in recentEvents) {
            val ageDays = max(0.0, (nowMs - ev.startedAt) / DAY_MS)
            val shortDecay = exp(-ageDays * ln2 / SHORT_HALF_LIFE_DAYS)
            val longDecay = exp(-ageDays * ln2 / LONG_HALF_LIFE_DAYS)

            cal.timeInMillis = ev.startedAt
            val evHour = cal.get(Calendar.HOUR_OF_DAY)
            val hourDiff = min(abs(localHourOfDay - evHour), 24 - abs(localHourOfDay - evHour))
            val timeMultiplier = when {
                hourDiff <= 2 -> 1.45
                hourDiff <= 4 -> 1.18
                else -> 0.92
            }

            val track = trackById[ev.trackId]
            val durationMs = track?.durationMs ?: 0L
            val isFullListen = ev.countedAsPlay && durationMs > 0L && ev.elapsedMs >= (durationMs * 0.75).toLong()
            val isEarlySkip = !ev.countedAsPlay && ev.elapsedMs in 1L until EARLY_SKIP_THRESHOLD_MS

            if (isEarlySkip) {
                trackEarlySkipCount[ev.trackId] = (trackEarlySkipCount[ev.trackId] ?: 0) + 1
                continue
            }

            if (ev.countedAsPlay) {
                trackCompleteCount[ev.trackId] = (trackCompleteCount[ev.trackId] ?: 0) + 1
            }

            val qualityWeight = when {
                isFullListen -> 1.35
                ev.countedAsPlay -> 1.0
                else -> 0.30
            }

            val shortPts = shortDecay * qualityWeight * timeMultiplier
            val longPts = longDecay * qualityWeight
            trackShortMomentum[ev.trackId] = (trackShortMomentum[ev.trackId] ?: 0.0) + shortPts
            trackLongAffinity[ev.trackId] = (trackLongAffinity[ev.trackId] ?: 0.0) + longPts
            if (hourDiff <= 3) {
                trackContextAffinity[ev.trackId] = (trackContextAffinity[ev.trackId] ?: 0.0) + shortPts
            }

            val parsedArtists = if (track != null) {
                ArtistMetadataParser.parseArtists(track.artist, track.featuredArtists, track.albumArtist)
            } else {
                ArtistMetadataParser.parseArtists(ev.artist)
            }
            for (a in parsedArtists) {
                val key = ArtistMetadataParser.normalizeKey(a)
                artistDisplay.putIfAbsent(key, a)
                artistAffinity[key] = (artistAffinity[key] ?: 0.0) + (shortPts * 0.65 + longPts * 0.35)
            }

            val rawGenre = track?.genre?.ifBlank { ev.genre } ?: ev.genre
            val parsedGenres = GenreMetadataParser.parseGenres(rawGenre).filterNot { it == "Uncategorized" }
            for (g in parsedGenres) {
                val key = g.lowercase()
                genreDisplay.putIfAbsent(key, g)
                genreAffinity[key] = (genreAffinity[key] ?: 0.0) + (shortPts * 0.60 + longPts * 0.40)
                if (hourDiff <= 3) {
                    contextGenreAffinity[key] = (contextGenreAffinity[key] ?: 0.0) + shortPts
                }
            }

            val bpm = bpmProvider(ev.trackId)
            if (bpm in 45.0..210.0) {
                val w = shortPts * if (hourDiff <= 3) 1.3 else 1.0
                weightedBpmSum += bpm * w
                weightedBpmDenom += w
            }
        }

        // 2. Build historical session transition graph (A -> B within 20 min) for sequential playback
        val transitions = buildTransitionGraph(recentEvents, trackById, nowMs)

        // 3. Fold in enduring library signals (log-scaled play frequency, recency, favourites, rating)
        val habitRankBonusById = HashMap<Long, Double>(habitRankedTracks.size)
        habitRankedTracks.forEachIndexed { idx, t ->
            habitRankBonusById[t.id] = 1.5 / (1.0 + idx * 0.14)
        }

        for (t in allTracks) {
            val playFreq = ln(1.0 + t.playCount.coerceAtLeast(0).toDouble())
            val recencyBoost = if (t.lastPlayedAt > 0L) {
                val ageDays = max(0.0, (nowMs - t.lastPlayedAt) / DAY_MS)
                exp(-ageDays * ln2 / 14.0)
            } else 0.0
            val explicitBoost = (if (t.isFavourite) 2.2 else 0.0) + (t.rating.coerceIn(0, 5) * 0.45)
            val baseSignal = playFreq * 1.15 + recencyBoost * 1.10 + explicitBoost

            if (baseSignal > 0.0) {
                for (a in ArtistMetadataParser.parseArtists(t.artist, t.featuredArtists, t.albumArtist)) {
                    val key = ArtistMetadataParser.normalizeKey(a)
                    artistDisplay.putIfAbsent(key, a)
                    artistAffinity[key] = (artistAffinity[key] ?: 0.0) + baseSignal * 0.45
                }
                for (g in GenreMetadataParser.parseGenres(t.genre).filterNot { it == "Uncategorized" }) {
                    val key = g.lowercase()
                    genreDisplay.putIfAbsent(key, g)
                    genreAffinity[key] = (genreAffinity[key] ?: 0.0) + baseSignal * 0.35
                }
            }
        }

        val targetBpm = if (weightedBpmDenom > 0.0) weightedBpmSum / weightedBpmDenom else 0.0

        // 4. Construct track profiles
        val profiles = allTracks.map { t ->
            val artists = ArtistMetadataParser.parseArtists(t.artist, t.featuredArtists, t.albumArtist)
            val artistKeys = artists.map(ArtistMetadataParser::normalizeKey).toSet()
            val primaryArtistKey = artists.firstOrNull()?.let(ArtistMetadataParser::normalizeKey)
                ?: t.artist.trim().lowercase()
            val genres = GenreMetadataParser.parseGenres(t.genre).filterNot { it == "Uncategorized" }
            val genreKeys = genres.map { it.lowercase() }.toSet()
            val bpm = bpmProvider(t.id)

            val completes = (trackCompleteCount[t.id] ?: 0) + t.playCount.coerceAtLeast(0)
            val skips = trackEarlySkipCount[t.id] ?: 0
            val skipRatio = if (completes + skips > 0) skips.toDouble() / (completes + skips).toDouble() else 0.0
            val skipPenalty = (1.0 - skipRatio * 0.65).coerceIn(0.30, 1.0)

            val shortMom = (trackShortMomentum[t.id] ?: 0.0) + if (t.lastPlayedAt > 0L) {
                val ageDays = max(0.0, (nowMs - t.lastPlayedAt) / DAY_MS)
                exp(-ageDays * ln2 / SHORT_HALF_LIFE_DAYS) * (1.0 + ln(1.0 + t.playCount) * 0.45)
            } else 0.0

            val aScore = artistKeys.maxOfOrNull { artistAffinity[it] ?: 0.0 } ?: 0.0
            val gScore = genreKeys.maxOfOrNull { genreAffinity[it] ?: 0.0 } ?: 0.0
            val favScore = (if (t.isFavourite) 2.6 else 0.0) + (t.rating.coerceIn(0, 5) * 0.5)
            val habitScore = habitRankBonusById[t.id] ?: 0.0
            val tempoScore = if (targetBpm > 0.0 && bpm in 45.0..210.0) tempoCompatibility(bpm, targetBpm) * 0.9 else 0.0

            val longAff = (trackLongAffinity[t.id] ?: 0.0) +
                ln(1.0 + t.playCount.coerceAtLeast(0).toDouble()) * 1.4 +
                favScore +
                aScore * 0.28 +
                gScore * 0.18

            val ctxAff = (trackContextAffinity[t.id] ?: 0.0) +
                (genreKeys.maxOfOrNull { contextGenreAffinity[it] ?: 0.0 } ?: 0.0) * 0.25

            val base = (shortMom * 1.50 + longAff * 0.95 + ctxAff * 0.70 + habitScore + tempoScore) * skipPenalty

            TrackProfile(
                track = t,
                artists = artists,
                artistKeys = artistKeys,
                primaryArtistKey = primaryArtistKey,
                genres = genres,
                genreKeys = genreKeys,
                languageKey = t.language.trim().lowercase(),
                bpm = bpm,
                shortMomentum = shortMom * skipPenalty,
                longAffinity = longAff * skipPenalty,
                contextAffinity = ctxAff * skipPenalty,
                skipPenalty = skipPenalty,
                baseScore = base
            )
        }

        val picks = mutableListOf<RecommendedPick>()
        val usedSpotlightIds = HashSet<Long>()
        val usedGenreKeys = HashSet<String>()
        val basePalette = abs(seed)
        val daypart = daypartLabel(localHourOfDay)

        // ---------------------------------------------------------------------
        // SLOT 1 (Aurora Glass): Primary Curated Sequential Playlist
        // Anchored by your top time-of-day / canonical genre, chained track-to-track
        // ---------------------------------------------------------------------
        val rankedGenres = genreAffinity.entries
            .sortedByDescending { (key, total) -> total + (contextGenreAffinity[key] ?: 0.0) * 0.85 }

        val topGenreKey = rankedGenres.firstOrNull()?.key
        if (topGenreKey != null) {
            val topGenreName = genreDisplay[topGenreKey] ?: topGenreKey.replaceFirstChar { it.uppercase() }
            val genrePool = profiles.filter { topGenreKey in it.genreKeys }
            val anchor = genrePool.maxByOrNull { it.baseScore + it.contextAffinity * 0.8 + rng.nextDouble(0.0, 0.25) }
            if (anchor != null) {
                // Allow closely related library tracks as gentle bridges if genre pool is small
                val extendedPool = if (genrePool.size >= 12) genrePool else (genrePool + profiles).distinctBy { it.track.id }
                val queue = buildSequentialFlow(
                    anchor = anchor,
                    pool = extendedPool,
                    transitions = transitions,
                    maxSize = 25,
                    rng = rng
                )
                usedGenreKeys += topGenreKey
                val hasTimeContext = (contextGenreAffinity[topGenreKey] ?: 0.0) >= 0.8
                picks += RecommendedPick(
                    id = "curated_primary_${topGenreKey}_$seed",
                    badge = if (hasTimeContext) daypart else "For You",
                    kindLabel = "Curated Playlist",
                    title = if (hasTimeContext) "$daypart $topGenreName" else "$topGenreName Flow",
                    subtitle = formatArtistsSubtitle(queue),
                    artworkUri = "",
                    useAnimatedAbstract = true,
                    paletteIndex = basePalette,
                    tracks = queue
                )
            }
        }

        // ---------------------------------------------------------------------
        // SLOT 2 (Artwork): Spotlight Track + Automatic Up-Next Sequential Queue
        // ---------------------------------------------------------------------
        val topSpotlight = profiles
            .sortedByDescending { it.shortMomentum + it.baseScore * 0.35 }
            .take(10)
            .sortedByDescending { it.shortMomentum + rng.nextDouble(0.0, 0.40) }
            .firstOrNull { it.track.displaySleeveUri.isNotBlank() }
            ?: profiles.maxByOrNull { it.baseScore }

        if (topSpotlight != null) {
            usedSpotlightIds += topSpotlight.track.id
            val queue = buildSequentialFlow(
                anchor = topSpotlight,
                pool = profiles,
                transitions = transitions,
                maxSize = 20,
                rng = rng
            )
            picks += RecommendedPick(
                id = "curated_spotlight_${topSpotlight.track.id}_$seed",
                badge = if (topSpotlight.shortMomentum >= 1.2) "On Repeat" else "For You",
                kindLabel = "Start Playback",
                title = topSpotlight.track.title,
                subtitle = "${topSpotlight.track.artist} · ${topSpotlight.track.album}",
                artworkUri = topSpotlight.track.displaySleeveUri,
                useAnimatedAbstract = topSpotlight.track.displaySleeveUri.isBlank(),
                paletteIndex = basePalette + 1,
                tracks = queue
            )
        }

        // ---------------------------------------------------------------------
        // SLOT 3 (Aurora Glass): Artist-Anchored Sequential Playlist
        // Starts from your top artist and flows naturally into sonically adjacent tracks
        // ---------------------------------------------------------------------
        val rankedArtists = artistAffinity.entries
            .sortedByDescending { it.value }
            .map { it.key }
        val anchorArtistKey = rankedArtists.firstOrNull { key ->
            profiles.count { key in it.artistKeys } >= 2
        } ?: rankedArtists.firstOrNull()

        if (anchorArtistKey != null) {
            val anchorName = artistDisplay[anchorArtistKey] ?: anchorArtistKey
            val artistAnchor = profiles
                .filter { anchorArtistKey in it.artistKeys }
                .maxByOrNull { it.baseScore + rng.nextDouble(0.0, 0.30) }
            if (artistAnchor != null) {
                val queue = buildSequentialFlow(
                    anchor = artistAnchor,
                    pool = profiles,
                    transitions = transitions,
                    maxSize = 22,
                    rng = rng
                )
                picks += RecommendedPick(
                    id = "curated_artist_${anchorArtistKey}_$seed",
                    badge = "Curated",
                    kindLabel = "Curated Playlist",
                    title = "$anchorName & Similar",
                    subtitle = formatArtistsSubtitle(queue),
                    artworkUri = "",
                    useAnimatedAbstract = true,
                    paletteIndex = basePalette + 2,
                    tracks = queue
                )
            }
        }

        // ---------------------------------------------------------------------
        // SLOT 4 (Aurora Glass): Tempo-Matched Flow (when BeatWeave BPM is cached)
        // OR Secondary Canonical Genre Playlist
        // ---------------------------------------------------------------------
        val bpmProfiles = profiles.filter { it.bpm in 45.0..210.0 }
        val addedTempoFlow = if (bpmProfiles.size >= 4) {
            val refBpm = when {
                targetBpm in 45.0..210.0 -> targetBpm
                localHourOfDay in 22..23 || localHourOfDay in 0..5 -> 86.0
                localHourOfDay in 6..11 -> 114.0
                else -> bpmProfiles.map { it.bpm }.sorted()[bpmProfiles.size / 2]
            }
            val (tempoTitle, range) = when {
                refBpm < 98.0 -> "Chill Tempo" to (45.0..104.0)
                refBpm > 120.0 -> "Upbeat Tempo" to (115.0..210.0)
                else -> "Smooth Groove" to (92.0..124.0)
            }
            val tempoPool = bpmProfiles.filter { it.bpm in range }
            val tempoAnchor = tempoPool.maxByOrNull {
                it.baseScore + tempoCompatibility(it.bpm, refBpm) * 2.0 + rng.nextDouble(0.0, 0.25)
            }
            if (tempoPool.size >= 3 && tempoAnchor != null) {
                val queue = buildSequentialFlow(
                    anchor = tempoAnchor,
                    pool = tempoPool,
                    transitions = transitions,
                    maxSize = 20,
                    rng = rng
                )
                val avgBpm = queue.map { bpmProvider(it.id) }.filter { it in 45.0..210.0 }.average().toInt()
                picks += RecommendedPick(
                    id = "curated_tempo_${tempoTitle}_$seed",
                    badge = if (avgBpm > 0) "~$avgBpm BPM" else "Tempo",
                    kindLabel = "Curated Playlist",
                    title = tempoTitle,
                    subtitle = formatArtistsSubtitle(queue),
                    artworkUri = "",
                    useAnimatedAbstract = true,
                    paletteIndex = basePalette + 3,
                    tracks = queue
                )
                true
            } else false
        } else false

        if (!addedTempoFlow) {
            val secondGenreKey = rankedGenres.firstOrNull { it.key !in usedGenreKeys }?.key
            if (secondGenreKey != null) {
                val gName = genreDisplay[secondGenreKey] ?: secondGenreKey.replaceFirstChar { it.uppercase() }
                val gPool = profiles.filter { secondGenreKey in it.genreKeys }
                val gAnchor = gPool.maxByOrNull { it.baseScore + rng.nextDouble(0.0, 0.30) }
                if (gAnchor != null) {
                    val queue = buildSequentialFlow(
                        anchor = gAnchor,
                        pool = gPool,
                        transitions = transitions,
                        maxSize = 22,
                        rng = rng
                    )
                    usedGenreKeys += secondGenreKey
                    picks += RecommendedPick(
                        id = "curated_genre2_${secondGenreKey}_$seed",
                        badge = "Curated",
                        kindLabel = "Curated Playlist",
                        title = "$gName Essentials",
                        subtitle = formatArtistsSubtitle(queue),
                        artworkUri = "",
                        useAnimatedAbstract = true,
                        paletteIndex = basePalette + 3,
                        tracks = queue
                    )
                }
            }
        }

        // ---------------------------------------------------------------------
        // SLOT 5 (Artwork): Favourite / Fresh Spotlight + Sequential Up-Next Queue
        // ---------------------------------------------------------------------
        val secondSpotlight = profiles
            .filter { it.track.id !in usedSpotlightIds }
            .sortedByDescending { p ->
                val favBoost = if (p.track.isFavourite) 2.5 else 0.0
                val freshBoost = if (p.track.dateAdded > 0L) {
                    val addedDays = max(0.0, (nowMs - p.track.dateAdded) / DAY_MS)
                    if (addedDays <= 14.0) 1.4 else 0.0
                } else 0.0
                p.longAffinity + favBoost + freshBoost + rng.nextDouble(0.0, 0.60)
            }
            .firstOrNull { it.track.displaySleeveUri.isNotBlank() }

        if (secondSpotlight != null) {
            usedSpotlightIds += secondSpotlight.track.id
            val queue = buildSequentialFlow(
                anchor = secondSpotlight,
                pool = profiles,
                transitions = transitions,
                maxSize = 20,
                rng = rng
            )
            picks += RecommendedPick(
                id = "curated_spotlight2_${secondSpotlight.track.id}_$seed",
                badge = if (secondSpotlight.track.isFavourite) "Favourite" else "Up Next",
                kindLabel = "Start Playback",
                title = secondSpotlight.track.title,
                subtitle = "${secondSpotlight.track.artist} · ${secondSpotlight.track.album}",
                artworkUri = secondSpotlight.track.displaySleeveUri,
                useAnimatedAbstract = secondSpotlight.track.displaySleeveUri.isBlank(),
                paletteIndex = basePalette + 4,
                tracks = queue
            )
        }

        // ---------------------------------------------------------------------
        // SLOT 6 (Aurora Glass): Forgotten Gems Sequential Playlist
        // Starts from an underplayed track aligned with your taste, then chains smoothly
        // ---------------------------------------------------------------------
        val sortedPlays = allTracks.map { it.playCount }.sorted()
        val medianPlays = sortedPlays[sortedPlays.size / 2]
        val rediscoverPool = profiles.filter { p ->
            val stale = p.track.lastPlayedAt == 0L || (nowMs - p.track.lastPlayedAt) > (10L * 86_400_000L)
            (p.track.playCount <= medianPlays || stale) && p.skipPenalty >= 0.70
        }.ifEmpty { profiles }

        val gemAnchor = rediscoverPool.maxByOrNull { p ->
            val aAff = p.artistKeys.maxOfOrNull { artistAffinity[it] ?: 0.0 } ?: 0.0
            val gAff = p.genreKeys.maxOfOrNull { genreAffinity[it] ?: 0.0 } ?: 0.0
            val novelty = 1.6 / (1.0 + p.track.playCount.coerceAtLeast(0) * 0.6)
            (aAff * 0.55 + gAff * 0.35 + novelty) * p.skipPenalty + rng.nextDouble(0.0, 0.40)
        }
        if (gemAnchor != null) {
            val queue = buildSequentialFlow(
                anchor = gemAnchor,
                pool = rediscoverPool,
                transitions = transitions,
                maxSize = 20,
                rng = rng
            )
            picks += RecommendedPick(
                id = "curated_rediscover_$seed",
                badge = "Rediscover",
                kindLabel = "Curated Playlist",
                title = "Hidden Gems",
                subtitle = formatArtistsSubtitle(queue),
                artworkUri = "",
                useAnimatedAbstract = true,
                paletteIndex = basePalette + 5,
                tracks = queue
            )
        }

        return picks
    }

    /**
     * Learns real A -> B sequential listening transitions from chronological listening events
     * within the same listening session (20-minute window), weighted by recency.
     */
    private fun buildTransitionGraph(
        recentEvents: List<ListeningEventEntity>,
        trackById: Map<Long, TrackEntity>,
        nowMs: Long
    ): TransitionGraph {
        val completed = recentEvents
            .filter { it.countedAsPlay }
            .sortedBy { it.startedAt }
        if (completed.size < 2) {
            return TransitionGraph(emptyMap(), emptyMap(), emptyMap())
        }

        val trackNext = HashMap<Long, HashMap<Long, Double>>()
        val artistNext = HashMap<String, HashMap<String, Double>>()
        val genreNext = HashMap<String, HashMap<String, Double>>()
        val ln2 = ln(2.0)

        for (i in 0 until completed.lastIndex) {
            val prev = completed[i]
            val next = completed[i + 1]
            if (prev.trackId == next.trackId) continue
            val gapMs = next.startedAt - (prev.startedAt + prev.elapsedMs.coerceAtLeast(0L))
            if (gapMs < -60_000L || gapMs > SESSION_GAP_MS) continue

            val ageDays = max(0.0, (nowMs - next.startedAt) / DAY_MS)
            val weight = exp(-ageDays * ln2 / 21.0)

            trackNext.getOrPut(prev.trackId) { HashMap() }
                .merge(next.trackId, weight, Double::plus)

            val prevArtists = (trackById[prev.trackId]?.let {
                ArtistMetadataParser.parseArtists(it.artist, it.featuredArtists, it.albumArtist)
            } ?: ArtistMetadataParser.parseArtists(prev.artist)).map(ArtistMetadataParser::normalizeKey)
            val nextArtists = (trackById[next.trackId]?.let {
                ArtistMetadataParser.parseArtists(it.artist, it.featuredArtists, it.albumArtist)
            } ?: ArtistMetadataParser.parseArtists(next.artist)).map(ArtistMetadataParser::normalizeKey)

            for (pa in prevArtists) {
                val map = artistNext.getOrPut(pa) { HashMap() }
                for (na in nextArtists) {
                    map.merge(na, weight, Double::plus)
                }
            }

            val prevGenres = GenreMetadataParser.parseGenres(
                trackById[prev.trackId]?.genre?.ifBlank { prev.genre } ?: prev.genre
            ).filterNot { it == "Uncategorized" }.map { it.lowercase() }
            val nextGenres = GenreMetadataParser.parseGenres(
                trackById[next.trackId]?.genre?.ifBlank { next.genre } ?: next.genre
            ).filterNot { it == "Uncategorized" }.map { it.lowercase() }

            for (pg in prevGenres) {
                val map = genreNext.getOrPut(pg) { HashMap() }
                for (ng in nextGenres) {
                    map.merge(ng, weight, Double::plus)
                }
            }
        }

        return TransitionGraph(trackNext, artistNext, genreNext)
    }

    /**
     * Chain-based sequential playlist builder (YouTube Music Up-Next / Autoplay style).
     *
     * Each next track T_{k+1} is chosen specifically to flow smoothly from T_k:
     *  1. Historical session co-play transition affinity (T_k -> T_{k+1}, Artist_k -> Artist_{k+1}, Genre_k -> Genre_{k+1})
     *  2. Step-by-step BPM glide (gradual tempo progression vs. T_k, preventing jarring tempo jumps)
     *  3. Shared canonical genre, language, and release-era continuity
     *  4. Artist/album spacing so no artist repeats back-to-back
     *  5. Subtle Anchor -> Flow -> Discovery pacing (every 4th track gently favors a fitting lesser-played gem)
     */
    private fun buildSequentialFlow(
        anchor: TrackProfile,
        pool: List<TrackProfile>,
        transitions: TransitionGraph,
        maxSize: Int,
        rng: Random
    ): List<TrackEntity> {
        val remaining = pool.filter { it.track.id != anchor.track.id }.toMutableList()
        val ordered = ArrayList<TrackEntity>(min(maxSize, remaining.size + 1))
        ordered += anchor.track

        var current = anchor
        val recentArtists = ArrayDeque<String>(3).apply { addLast(anchor.primaryArtistKey) }
        var lastAlbum = anchor.track.album

        while (ordered.size < maxSize && remaining.isNotEmpty()) {
            val stepIndex = ordered.size
            // Every 4th slot gently opens a discovery window for well-matched lower-play tracks
            val isDiscoverySlot = stepIndex % 4 == 3

            var bestIdx = 0
            var bestScore = Double.NEGATIVE_INFINITY

            for (i in remaining.indices) {
                val cand = remaining[i]

                // 1. Learned session transition signal (strongest YouTube Music sequential cue)
                val directTrans = transitions.trackNext[current.track.id]?.get(cand.track.id) ?: 0.0
                val artistTrans = current.artistKeys.maxOfOrNull { pa ->
                    cand.artistKeys.maxOfOrNull { na -> transitions.artistNext[pa]?.get(na) ?: 0.0 } ?: 0.0
                } ?: 0.0
                val genreTrans = current.genreKeys.maxOfOrNull { pg ->
                    cand.genreKeys.maxOfOrNull { ng -> transitions.genreNext[pg]?.get(ng) ?: 0.0 } ?: 0.0
                } ?: 0.0
                val historyFlow = min(directTrans * 3.0, 4.5) + min(artistTrans * 1.1, 2.2) + min(genreTrans * 0.65, 1.5)

                // 2. Step-by-step BPM glide relative to the PREVIOUS track
                val bpmGlide = if (current.bpm in 45.0..210.0 && cand.bpm in 45.0..210.0) {
                    tempoGlideScore(current.bpm, cand.bpm) * 2.4
                } else 0.0

                // 3. Genre, language, and era continuity relative to the PREVIOUS track
                val sharedGenres = current.genreKeys.intersect(cand.genreKeys).size
                val genreContinuity = if (sharedGenres > 0) 1.55 + min(sharedGenres - 1, 2) * 0.35 else 0.0
                val langContinuity = if (current.languageKey.isNotBlank() && current.languageKey == cand.languageKey) 0.75 else 0.0
                val eraContinuity = if (current.track.year > 1950 && cand.track.year > 1950) {
                    val gap = abs(current.track.year - cand.track.year)
                    when {
                        gap <= 4 -> 0.55
                        gap <= 10 -> 0.25
                        else -> 0.0
                    }
                } else 0.0

                // 4. Collaborative artist bridge (shared featured artist without duplicating primary artist)
                val sharedCollab = current.artistKeys.intersect(cand.artistKeys).isNotEmpty() &&
                    cand.primaryArtistKey != current.primaryArtistKey
                val collabBridge = if (sharedCollab) 1.15 else 0.0

                // 5. Engagement quality + Anchor/Discovery pacing
                val engagement = if (isDiscoverySlot) {
                    val novelty = 1.4 / (1.0 + cand.track.playCount.coerceAtLeast(0) * 0.5)
                    (cand.baseScore * 0.35 + novelty) * cand.skipPenalty
                } else {
                    cand.baseScore * 0.55
                }

                // 6. Artist & album spacing penalties
                var spacing = 1.0
                if (cand.primaryArtistKey in recentArtists) spacing *= 0.35
                if (lastAlbum.isNotBlank() && cand.track.album.equals(lastAlbum, ignoreCase = true)) spacing *= 0.68

                val rawScore = (historyFlow + bpmGlide + genreContinuity + langContinuity + eraContinuity + collabBridge + engagement) *
                    cand.skipPenalty * spacing + rng.nextDouble(0.0, 0.25)

                if (rawScore > bestScore) {
                    bestScore = rawScore
                    bestIdx = i
                }
            }

            val next = remaining.removeAt(bestIdx)
            ordered += next.track
            current = next
            if (recentArtists.size >= 2) recentArtists.removeFirst()
            recentArtists.addLast(next.primaryArtistKey)
            lastAlbum = next.track.album
        }

        return ordered
    }

    /**
     * Step-by-step BPM glide score: rewards gradual transitions (<= 8 BPM delta),
     * tolerates smooth steps (<= 16 BPM) or harmonic half/double-time, and penalizes jarring jumps.
     */
    internal fun tempoGlideScore(prevBpm: Double, nextBpm: Double): Double {
        if (prevBpm <= 0.0 || nextBpm <= 0.0) return 0.0
        val delta = abs(prevBpm - nextBpm)
        val halfDoubleDelta = min(abs(prevBpm * 2.0 - nextBpm), abs(prevBpm - nextBpm * 2.0))
        return when {
            delta <= 8.0 -> 1.0
            delta <= 16.0 -> 0.72
            halfDoubleDelta <= 10.0 -> 0.68
            delta <= 26.0 -> 0.35
            else -> 0.05
        }
    }

    internal fun tempoCompatibility(bpmA: Double, bpmB: Double): Double {
        if (bpmA <= 0.0 || bpmB <= 0.0) return 0.0
        val directRatio = min(bpmA, bpmB) / max(bpmA, bpmB)
        val halfDoubleRatio = max(
            min(bpmA * 2.0, bpmB) / max(bpmA * 2.0, bpmB),
            min(bpmA, bpmB * 2.0) / max(bpmA, bpmB * 2.0)
        )
        val best = max(directRatio, halfDoubleRatio * 0.92)
        return when {
            best >= 0.92 -> 1.0
            best >= 0.85 -> 0.75
            best >= 0.75 -> 0.45
            else -> 0.15
        }
    }

    private fun daypartLabel(hour: Int): String = when (hour) {
        in 5..11 -> "Morning"
        in 12..16 -> "Afternoon"
        in 17..20 -> "Evening"
        else -> "Late Night"
    }

    private fun formatArtistsSubtitle(tracks: List<TrackEntity>): String {
        val names = tracks
            .flatMap { ArtistMetadataParser.parseArtists(it.artist, it.featuredArtists, it.albumArtist) }
            .distinctBy { it.lowercase() }
            .take(3)
        return when {
            names.isEmpty() -> "${tracks.size} curated tracks"
            tracks.size > names.size -> "${names.joinToString(", ")} & more"
            else -> names.joinToString(", ")
        }
    }
}
