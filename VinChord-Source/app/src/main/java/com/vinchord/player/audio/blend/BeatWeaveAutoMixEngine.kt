package com.vinchord.player.audio.blend

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.vinchord.player.audio.VinChordLogger
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.CueUriCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.metrolist.beatweave.learned.LocalMixPlanner
import org.metrolist.beatweave.learned.LocalSongAnalysis
import org.metrolist.beatweave.learned.LocalSongAnalyzer
import org.metrolist.beatweave.learned.OrtBeatThisBackend
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Clean VinChord AutoMix v2 Brain powered by MIT-licensed BeatWeave (`analysis` + `learned-beats`,
 * zero GPL `rubberband`).
 *
 * Responsibilities:
 *  - Decodes mono 22,050 Hz PCM cleanly on a single-threaded bounded worker (`limitedParallelism(1)`).
 *  - Runs on-device Beat This! ONNX inference (`beat-this-small0.onnx`, SHA-256 verified) via
 *    `OrtBeatThisBackend` + `LocalSongAnalyzer` to extract true neural beat/downbeat grids and bars.
 *  - Calls `LocalMixPlanner.autoTransition(first, second, bars)` to produce bar-locked cues and
 *    exact crossfade spans — and honestly falls back to clean Equal-Power Crossfade when BeatWeave
 *    declines an unmixable pair or when the optional 9.5 MB model is not yet downloaded.
 *  - Strictly enforces Bit-Perfect / USB Exclusive isolation and same-album gapless preservation.
 */
class BeatWeaveAutoMixEngine(
    context: Context,
    val modelManager: BeatWeaveModelManager
) {
    private val appContext = context.applicationContext

    @OptIn(ExperimentalCoroutinesApi::class)
    private val analyzerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    // Bounded LRU cache of full LocalSongAnalysis objects (max 12 tracks in RAM)
    private val analysisLock = Any()
    private val analysisCache = object : LinkedHashMap<Long, Pair<String, LocalSongAnalysis>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Pair<String, LocalSongAnalysis>>?): Boolean =
            size > 12
    }
    private val summaryCache = ConcurrentHashMap<Long, AutoMixTrackSummary>()
    private val inFlight = ConcurrentHashMap<Long, Deferred<LocalSongAnalysis?>>()

    @Volatile
    private var sharedBackend: OrtBeatThisBackend? = null
    private val backendLock = Any()

    private fun signatureFor(track: TrackEntity): String =
        "${track.id}:${track.durationMs}:${track.contentUri.hashCode()}"

    private fun getOrCreateBackend(): OrtBeatThisBackend? {
        val modelFile = modelManager.getVerifiedModelFile() ?: return null
        sharedBackend?.let { return it }
        synchronized(backendLock) {
            sharedBackend?.let { return it }
            return runCatching {
                OrtBeatThisBackend(modelFile, threads = 2).also { sharedBackend = it }
            }.onFailure { err ->
                VinChordLogger.log("AUTOMIX", "OrtBeatThisBackend init failed: ${err.message}")
            }.getOrNull()
        }
    }

    fun releaseBackend() {
        synchronized(backendLock) {
            runCatching { sharedBackend?.close() }
            sharedBackend = null
        }
    }

    fun getCachedAnalysis(track: TrackEntity): LocalSongAnalysis? {
        val sig = signatureFor(track)
        synchronized(analysisLock) {
            val pair = analysisCache[track.id] ?: return null
            return if (pair.first == sig) pair.second else null
        }
    }

    fun getSummary(trackId: Long): AutoMixTrackSummary? = summaryCache[trackId]

    /**
     * Triggers background BeatWeave neural analysis for [track] if the model is installed
     * and the track is not already cached. Cancellable and bounded to 1 worker thread.
     */
    fun prefetchTrackAnalysis(track: TrackEntity) {
        if (modelManager.getVerifiedModelFile() == null) return
        if (getCachedAnalysis(track) != null) return
        if (inFlight.containsKey(track.id)) return
        analyzerScope.async {
            analyzeTrackIfReady(track)
        }
    }

    suspend fun awaitAnalysesIfPending(
        outgoing: TrackEntity,
        incoming: TrackEntity,
        timeoutMs: Long = 700L
    ) {
        val j1 = inFlight[outgoing.id]
        val j2 = inFlight[incoming.id]
        if (j1 == null && j2 == null) return
        withTimeoutOrNull(timeoutMs) {
            runCatching { j1?.await() }
            runCatching { j2?.await() }
        }
    }

    suspend fun analyzeTrackIfReady(track: TrackEntity): LocalSongAnalysis? {
        getCachedAnalysis(track)?.let { return it }
        val backend = getOrCreateBackend() ?: return null
        val sig = signatureFor(track)
        val deferred = inFlight.computeIfAbsent(track.id) {
            analyzerScope.async {
                try {
                    val mono22k = decodeMono22050(track) ?: return@async null
                    val checkCancelled: () -> Unit = {
                        if (!coroutineContext[kotlinx.coroutines.Job]!!.isActive) {
                            throw CancellationException("BeatWeave analysis cancelled")
                        }
                    }
                    val analyzer = LocalSongAnalyzer(backend)
                    val analysis = analyzer.analyze(mono22k, cancellationCheck = checkCancelled)
                    synchronized(analysisLock) {
                        analysisCache[track.id] = sig to analysis
                    }
                    summaryCache[track.id] = AutoMixTrackSummary(
                        trackId = track.id,
                        bpm = analysis.audio.bpm,
                        keyLabel = analysis.audio.keyEstimate,
                        loudnessDb = analysis.audio.rmsDb,
                        beatCount = analysis.pulse.beats.size,
                        barCount = analysis.barTracking?.boundaries?.size ?: analysis.audio.downbeatSeconds.size
                    )
                    VinChordLogger.log(
                        "AUTOMIX",
                        "BeatWeave analyzed id=${track.id}: bpm=${"%.1f".format(analysis.audio.bpm)} " +
                            "key=${analysis.audio.keyEstimate} beats=${analysis.pulse.beats.size} " +
                            "bars=${analysis.barTracking?.boundaries?.size ?: analysis.audio.downbeatSeconds.size}"
                    )
                    analysis
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    VinChordLogger.log("AUTOMIX", "BeatWeave analysis skipped id=${track.id}: ${t.message}")
                    null
                } finally {
                    inFlight.remove(track.id)
                }
            }
        }
        return deferred.await()
    }

    /**
     * Plans a transition between [outgoing] and [incoming].
     * Strictly bypasses Bit-Perfect / USB Exclusive and same-album gapless sequences.
     * Uses BeatWeave `LocalMixPlanner.autoTransition` when both neural analyses are ready,
     * falling back cleanly to Equal-Power Crossfade if BeatWeave rejects the pair or model is absent.
     */
    fun planTransition(
        outgoing: TrackEntity,
        incoming: TrackEntity,
        settings: BlendSettings,
        driver: AudioOutputDriver,
        isBitPerfectActive: Boolean,
        isUsbExclusiveActive: Boolean,
        isReplayGainActive: Boolean = false,
        override: CollectionTransitionOverride = CollectionTransitionOverride.FOLLOW_GLOBAL
    ): AutoMixPlan {
        if (!BlendEligibility.isBlendAllowed(driver, isBitPerfectActive, isUsbExclusiveActive)) {
            return AutoMixPlan(
                kind = PlannedTransitionKind.BYPASS_BIT_PERFECT,
                reason = "Bypassed for Bit-Perfect / USB Exclusive"
            )
        }
        if (!settings.enabled || override == CollectionTransitionOverride.ALWAYS_GAPLESS) {
            return AutoMixPlan(
                kind = PlannedTransitionKind.GAPLESS_ALBUM,
                reason = "AutoMix disabled"
            )
        }

        val sameAlbumSeq = outgoing.album.isNotBlank() &&
            outgoing.album.equals(incoming.album, ignoreCase = true) &&
            (incoming.trackNumber == outgoing.trackNumber + 1 || outgoing.trackNumber == 0)
        if (sameAlbumSeq && settings.keepSequentialAlbumGapless && override != CollectionTransitionOverride.FORCE_BLEND) {
            return AutoMixPlan(
                kind = PlannedTransitionKind.GAPLESS_ALBUM,
                reason = "Same-album sequential gapless preserved"
            )
        }

        // Spotify MIXABILITY guard: skip mixing podcasts, spoken-word, or very short interludes
        if (override != CollectionTransitionOverride.FORCE_BLEND &&
            (!SpotifyMixPresets.isMixable(outgoing) || !SpotifyMixPresets.isMixable(incoming))
        ) {
            return AutoMixPlan(
                kind = PlannedTransitionKind.GAPLESS_ALBUM,
                reason = "Non-mixable spoken/short track preserved gapless"
            )
        }

        val outAnalysis = getCachedAnalysis(outgoing)
        val inAnalysis = getCachedAnalysis(incoming)

        val loudnessGain = if (settings.loudnessMatchEnabled && !isReplayGainActive && outAnalysis != null && inAnalysis != null) {
            val diffDb = (outAnalysis.audio.rmsDb - inAnalysis.audio.rmsDb).coerceIn(-5.0, 5.0)
            10.0.pow(diffDb / 20.0).toFloat().coerceIn(0.60f, 1.40f)
        } else 1.0f

        val wantsBeatWeave = settings.style == TransitionStyle.DJ_SEAMLESS_BLEND &&
            settings.djMixMode != DjMixMode.HARMONIC_SMOOTH &&
            outAnalysis != null && inAnalysis != null

        if (wantsBeatWeave) {
            // Engine 1 (Default): Spotify Mix Engine (8–16 bar downbeat-locked overlaps + Cytomic filter sweeps)
            if (settings.plannerEngine == AutoMixPlannerEngine.SPOTIFY_MIX) {
                val syn = SpotifyAutoMixPlanner.synthesize(
                    outAnalysis = outAnalysis,
                    inAnalysis = inAnalysis,
                    mode = settings.djMixMode,
                    tempoMatchEnabled = settings.tempoMatchEnabled
                )
                if (syn != null) {
                    val badge = "Spotify Mix · ${syn.bars}-Bar · ${syn.presetId.displayLabel} · ${syn.bpmInt} BPM"
                    VinChordLogger.log(
                        "AUTOMIX",
                        "SpotifyMix ACCEPTED: out=${outgoing.id}(cue=${syn.outgoingCueMs}ms) -> in=${incoming.id}(cue=${syn.incomingCueMs}ms) " +
                            "fade=${syn.fadeDurationMs}ms ratio=${"%.3f".format(syn.tempoRatio)} bars=${syn.bars} preset=${syn.presetId.name}"
                    )
                    return AutoMixPlan(
                        kind = PlannedTransitionKind.BEATWEAVE_BAR_BLEND,
                        outgoingCueMs = syn.outgoingCueMs,
                        incomingCueMs = syn.incomingCueMs,
                        fadeDurationMs = syn.fadeDurationMs,
                        tempoRatio = syn.tempoRatio,
                        loudnessGainLinear = loudnessGain,
                        useBassSwap = settings.bassSwapEnabled,
                        preset = syn.presetId,
                        badgeLabel = badge,
                        reason = syn.reason
                    )
                }
            }

            // Engine 2 (Selectable option & fallback): BeatWeave Classic LocalMixPlanner
            val targetBars = when (settings.djMixMode) {
                DjMixMode.ECHO_OUT_DROP, DjMixMode.FILTER_SWEEP_DROP -> listOf(4)
                DjMixMode.CLUB_BASS_SWAP -> listOf(8, 4)
                else -> listOf(8, 4)
            }
            for (bars in targetBars) {
                val localPlan = runCatching {
                    LocalMixPlanner.autoTransition(outAnalysis, inAnalysis, bars = bars)
                }.getOrNull()
                if (localPlan != null) {
                    val mp = localPlan.mixPlan
                    val outCueMs = (mp.startSeconds * 1000.0).toLong().coerceAtLeast(0L)
                    val inCueMs = (mp.second.at(mp.secondBeat) * 1000.0).toLong().coerceAtLeast(0L)
                    val fadeMs = ((mp.fadeEndSeconds - mp.startSeconds) * 1000.0)
                        .toInt()
                        .coerceIn(1_500, 24_000)

                    val rawRatio = if (settings.tempoMatchEnabled && inAnalysis.audio.bpm > 1.0 && outAnalysis.audio.bpm > 1.0) {
                        val b1 = outAnalysis.audio.bpm
                        val b2 = inAnalysis.audio.bpm
                        val candidates = listOf(b1 / b2, (b1 * 2.0) / b2, b1 / (b2 * 2.0))
                        val best = candidates.minByOrNull { abs(it - 1.0) } ?: 1.0
                        if (abs(best - 1.0) <= AutoMixEnvelope.MAX_TEMPO_SHIFT_RATIO) best.toFloat() else 1.0f
                    } else 1.0f

                    val presetId = SpotifyMixPresets.selectAutoMixPreset(
                        isBeatMatched = true,
                        mode = settings.djMixMode,
                        outgoingRmsDb = outAnalysis.audio.rmsDb,
                        incomingRmsDb = inAnalysis.audio.rmsDb,
                        outgoingCentroidHz = outAnalysis.audio.spectralCentroidHz,
                        incomingCentroidHz = inAnalysis.audio.spectralCentroidHz,
                        bars = bars
                    )
                    val bpmInt = outAnalysis.audio.bpm.roundToInt()
                    val badge = "BeatWeave · ${bars}-Bar · ${presetId.displayLabel} · ${bpmInt} BPM"
                    VinChordLogger.log(
                        "AUTOMIX",
                        "BeatWeave Classic ACCEPTED: out=${outgoing.id}(cue=${outCueMs}ms) -> in=${incoming.id}(cue=${inCueMs}ms) " +
                            "fade=${fadeMs}ms ratio=${"%.3f".format(rawRatio)} bars=$bars preset=${presetId.name}"
                    )
                    return AutoMixPlan(
                        kind = PlannedTransitionKind.BEATWEAVE_BAR_BLEND,
                        outgoingCueMs = outCueMs,
                        incomingCueMs = inCueMs,
                        fadeDurationMs = fadeMs,
                        tempoRatio = rawRatio,
                        loudnessGainLinear = loudnessGain,
                        useBassSwap = settings.bassSwapEnabled,
                        preset = presetId,
                        badgeLabel = badge,
                        reason = "BeatWeave Classic $bars-bar + ${presetId.displayLabel}"
                    )
                }
            }
            VinChordLogger.log("AUTOMIX", "AutoMix declined beatmatch (${outgoing.id} -> ${incoming.id}); using SimpleFade")
        }

        val fallbackMs = settings.durationMs.coerceIn(1_000, 12_000)
        val useSimpleFadeBassSwap = settings.style == TransitionStyle.DJ_SEAMLESS_BLEND && settings.bassSwapEnabled
        return AutoMixPlan(
            kind = PlannedTransitionKind.EQUAL_POWER_CROSSFADE,
            outgoingCueMs = (outgoing.durationMs - fallbackMs - 400L).coerceAtLeast(0L),
            incomingCueMs = 0L,
            fadeDurationMs = fallbackMs,
            tempoRatio = 1.0f,
            loudnessGainLinear = loudnessGain,
            useBassSwap = useSimpleFadeBassSwap,
            preset = MixPresetId.SIMPLE_FADE,
            badgeLabel = if (useSimpleFadeBassSwap) "SimpleFade" else "Crossfade",
            reason = if (useSimpleFadeBassSwap) "Spotify SimpleFade (S-curve + midpoint bass swap)" else "Clean Equal-Power Crossfade"
        )
    }

    /**
     * Returns the remaining duration window before EOF at which auto-advance should trigger.
     * Uses BeatWeave's planned outgoing cue when available; otherwise uses the user's crossfade duration.
     */
    fun recommendedTriggerRemainingMs(
        outgoing: TrackEntity,
        incoming: TrackEntity?,
        durationMs: Long,
        settings: BlendSettings
    ): Long {
        val baseFade = settings.durationMs.toLong().coerceIn(1_000L, 12_000L)
        if (settings.style != TransitionStyle.DJ_SEAMLESS_BLEND || incoming == null || durationMs < 20_000L) {
            return baseFade
        }
        val outA = getCachedAnalysis(outgoing)
        val inA = getCachedAnalysis(incoming)
        if (outA != null && inA != null) {
            if (settings.plannerEngine == AutoMixPlannerEngine.SPOTIFY_MIX) {
                val syn = SpotifyAutoMixPlanner.synthesize(outA, inA, settings.djMixMode, settings.tempoMatchEnabled)
                if (syn != null) {
                    return (durationMs - syn.outgoingCueMs).coerceIn(4_000L, 48_000L)
                }
            }
            val plan = runCatching { LocalMixPlanner.autoTransition(outA, inA, bars = 8) }.getOrNull()
                ?: runCatching { LocalMixPlanner.autoTransition(outA, inA, bars = 4) }.getOrNull()
            if (plan != null) {
                val cueMs = (plan.mixPlan.startSeconds * 1000.0).toLong()
                val rem = (durationMs - cueMs).coerceIn(3_000L, 42_000L)
                return rem
            }
        }
        return baseFade
    }

    /**
     * Analyzes playlist tracks via BeatWeave (when model installed) and orders them by BPM proximity.
     */
    suspend fun analyzeAndSortPlaylistForParty(
        tracks: List<TrackEntity>,
        onProgress: (PlaylistMixProgress) -> Unit
    ): PlaylistPartyMixResult = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext PlaylistPartyMixResult(emptyList(), 0, 0)
        for (i in tracks.indices) {
            coroutineContext.ensureActive()
            val t = tracks[i]
            val a = analyzeTrackIfReady(t)
            onProgress(
                PlaylistMixProgress(
                    completed = i + 1,
                    total = tracks.size,
                    currentTitle = t.title,
                    lastBpm = a?.audio?.bpm?.roundToInt() ?: 0,
                    lastKey = a?.audio?.keyEstimate.orEmpty()
                )
            )
        }
        val sorted = sortTracksForDjSet(tracks)
        var matches = 0
        for (i in 0 until sorted.lastIndex) {
            val s1 = summaryCache[sorted[i].id]
            val s2 = summaryCache[sorted[i + 1].id]
            if (s1 != null && s2 != null && s1.bpm > 40.0 && s2.bpm > 40.0) {
                val r = listOf(s1.bpm / s2.bpm, (s1.bpm * 2.0) / s2.bpm, s1.bpm / (s2.bpm * 2.0)).minOf { abs(it - 1.0) }
                if (r <= AutoMixEnvelope.MAX_TEMPO_SHIFT_RATIO) matches++
            }
        }
        PlaylistPartyMixResult(sorted, matches, (sorted.size - 1).coerceAtLeast(0))
    }

    fun sortTracksForDjSet(tracks: List<TrackEntity>, anchorFirstTrackId: Long? = null): List<TrackEntity> {
        return CamelotDjSorter.sortPlaylist(
            tracks = tracks,
            summaries = summaryCache,
            anchorFirstTrackId = anchorFirstTrackId
        )
    }

    /**
     * Decodes a track to mono 22,050 Hz FloatArray PCM (capped safely at 10 minutes to bound RAM)
     * preserving the untrimmed source clock as required by BeatWeave.
     */
    private fun decodeMono22050(track: TrackEntity): FloatArray? {
        val cleanUri = CueUriCodec.stripFragment(track.contentUri)
        if (cleanUri.isBlank() || cleanUri.startsWith("http://") || cleanUri.startsWith("https://")) {
            return null
        }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(appContext, Uri.parse(cleanUri), null)
            var audioIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                    audioIdx = i
                    format = f
                    break
                }
            }
            if (audioIdx < 0 || format == null) return null
            extractor.selectTrack(audioIdx)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val targetRate = 22_050
            val maxOutSamples = targetRate * 600 // 10 min cap (~52 MB max float buffer)
            val estSamples = ((track.durationMs.coerceIn(5_000L, 600_000L) * targetRate) / 1_000L).toInt()
            var out = FloatArray(estSamples.coerceIn(22_050, maxOutSamples))
            var written = 0

            val ratio = srcRate.toDouble() / targetRate.toDouble()
            var phase = 0.0
            var acc = 0.0
            var accCount = 0

            val info = MediaCodec.BufferInfo()
            var sawEos = false
            var done = false

            while (!done) {
                if (!sawEos) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sz = extractor.readSampleData(inBuf, 0)
                            if (sz < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawEos = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.order(ByteOrder.LITTLE_ENDIAN)
                        outBuf.position(info.offset)
                        val limit = info.offset + info.size
                        val frameBytes = channels * 2
                        while (outBuf.position() + frameBytes <= limit && written < maxOutSamples) {
                            var mono = 0.0
                            for (c in 0 until channels) {
                                mono += outBuf.short.toDouble() / 32768.0
                            }
                            mono /= channels.toDouble()
                            acc += mono
                            accCount++
                            phase += 1.0
                            while (phase >= ratio && written < maxOutSamples) {
                                if (written >= out.size) {
                                    out = out.copyOf((out.size * 3 / 2).coerceAtMost(maxOutSamples))
                                }
                                out[written++] = (acc / accCount.coerceAtLeast(1)).toFloat()
                                phase -= ratio
                                acc = 0.0
                                accCount = 0
                            }
                        }
                        if (written >= maxOutSamples) done = true
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && sawEos) {
                    done = true
                }
            }

            if (written < targetRate * 4) return null
            return if (written == out.size) out else out.copyOf(written)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
