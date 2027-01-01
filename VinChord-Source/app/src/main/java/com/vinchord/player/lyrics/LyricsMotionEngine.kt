package com.vinchord.player.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.abs

@Immutable
data class TimedWordSpan(
    val startMs: Long,
    val endMs: Long,
    val startCharIndex: Int,
    val endCharIndex: Int,
    val text: String
)

@Immutable
data class TimedLyricLine(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<TimedWordSpan>,
    val agentId: String? = null,
    val agentRole: LyricAgentRole = LyricAgentRole.PRIMARY,
    val isBackgroundVocal: Boolean = false
)

@Immutable
data class LyricsTimeline(
    val syncType: LyricsSyncType,
    val syncOffsetMs: Long,
    val lines: List<TimedLyricLine>
)

@Immutable
data class LyricsTimelineFrame(
    val activeLineIndex: Int = -1,
    val activeWordIndex: Int = -1,
    val activeWordProgress: Float = 0f,
    val activeCharProgress: Float = 0f,
    val lineProgress: Float = 0f
)

/**
 * B. Lyrics Timeline Engine — Pure, deterministic, O(log N) timeline compiler & evaluator.
 * Precomputes word char ranges and end timestamps once off-frame so per-frame evaluation is allocation-free.
 */
object LyricsTimelineEngine {

    private const val DEFAULT_WORD_MS = 380L
    private const val DEFAULT_LINE_TAIL_MS = 4_000L

    fun compile(parsed: ParsedLyrics): LyricsTimeline {
        if (parsed.lines.isEmpty()) {
            return LyricsTimeline(parsed.syncType, parsed.syncOffsetMs, emptyList())
        }
        val compiled = ArrayList<TimedLyricLine>(parsed.lines.size)
        for (i in parsed.lines.indices) {
            val raw = parsed.lines[i]
            val nextLineStart = parsed.lines.getOrNull(i + 1)?.timeMs?.takeIf { it > raw.timeMs }
            val lineEnd = when {
                raw.endTimeMs > raw.timeMs -> raw.endTimeMs
                nextLineStart != null -> nextLineStart
                raw.timeMs >= 0L -> raw.timeMs + DEFAULT_LINE_TAIL_MS
                else -> -1L
            }

            if (parsed.syncType == LyricsSyncType.WORD_SYNCED && raw.words.isNotEmpty()) {
                val sb = StringBuilder()
                val spans = ArrayList<TimedWordSpan>(raw.words.size)
                for (wIdx in raw.words.indices) {
                    val w = raw.words[wIdx]
                    val startChar = sb.length
                    sb.append(w.text)
                    val endChar = sb.length
                    val nextWordStart = raw.words.getOrNull(wIdx + 1)?.timeMs?.takeIf { it > w.timeMs }
                    val wEnd = when {
                        w.endTimeMs > w.timeMs -> w.endTimeMs
                        nextWordStart != null -> nextWordStart
                        lineEnd > w.timeMs -> {
                            // Cap inferred last-word duration so inter-line silence never masquerades as a held note
                            val charCount = w.text.count { !it.isWhitespace() }.coerceAtLeast(1)
                            val inferredDur = (charCount * 95L).coerceIn(360L, 850L)
                            minOf(lineEnd, w.timeMs + inferredDur)
                        }
                        else -> w.timeMs + DEFAULT_WORD_MS
                    }
                    spans.add(
                        TimedWordSpan(
                            startMs = w.timeMs,
                            endMs = wEnd.coerceAtLeast(w.timeMs + 1L),
                            startCharIndex = startChar,
                            endCharIndex = endChar,
                            text = w.text
                        )
                    )
                }
                compiled.add(
                    TimedLyricLine(
                        index = i,
                        startMs = raw.timeMs,
                        endMs = lineEnd,
                        text = sb.toString(),
                        words = spans,
                        agentId = raw.agentId,
                        agentRole = raw.agentRole,
                        isBackgroundVocal = raw.isBackgroundVocal
                    )
                )
            } else {
                compiled.add(
                    TimedLyricLine(
                        index = i,
                        startMs = raw.timeMs,
                        endMs = lineEnd,
                        text = raw.text,
                        words = emptyList(),
                        agentId = raw.agentId,
                        agentRole = raw.agentRole,
                        isBackgroundVocal = raw.isBackgroundVocal
                    )
                )
            }
        }
        return LyricsTimeline(parsed.syncType, parsed.syncOffsetMs, compiled)
    }

    /**
     * O(log N) binary search for active line + continuous word progress at [rawPositionMs].
     * Never uses arbitrary UI animation timers; derived strictly from authoritative playback time.
     */
    fun evaluate(timeline: LyricsTimeline, rawPositionMs: Long): LyricsTimelineFrame {
        if (timeline.syncType != LyricsSyncType.LINE_SYNCED && timeline.syncType != LyricsSyncType.WORD_SYNCED) {
            return LyricsTimelineFrame()
        }
        val lines = timeline.lines
        if (lines.isEmpty()) return LyricsTimelineFrame()
        val pos = rawPositionMs + timeline.syncOffsetMs
        if (pos < lines[0].startMs) return LyricsTimelineFrame()

        // Binary search active line (last line with startMs <= pos)
        var lo = 0
        var hi = lines.lastIndex
        var activeLineIdx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].startMs <= pos) {
                activeLineIdx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        if (activeLineIdx < 0) return LyricsTimelineFrame()

        val line = lines[activeLineIdx]
        val lineDur = (line.endMs - line.startMs).coerceAtLeast(1L)
        val lineProgress = ((pos - line.startMs).toFloat() / lineDur.toFloat()).coerceIn(0f, 1f)

        if (timeline.syncType != LyricsSyncType.WORD_SYNCED || line.words.isEmpty()) {
            return LyricsTimelineFrame(
                activeLineIndex = activeLineIdx,
                activeWordIndex = -1,
                activeWordProgress = 0f,
                activeCharProgress = line.text.length * lineProgress,
                lineProgress = lineProgress
            )
        }

        // Binary search active word inside the active line
        val words = line.words
        if (pos < words[0].startMs) {
            return LyricsTimelineFrame(
                activeLineIndex = activeLineIdx,
                activeWordIndex = -1,
                activeWordProgress = 0f,
                activeCharProgress = 0f,
                lineProgress = lineProgress
            )
        }

        var wLo = 0
        var wHi = words.lastIndex
        var wIdx = 0
        while (wLo <= wHi) {
            val mid = (wLo + wHi) ushr 1
            if (words[mid].startMs <= pos) {
                wIdx = mid
                wLo = mid + 1
            } else {
                wHi = mid - 1
            }
        }

        val word = words[wIdx]
        val wordDur = (word.endMs - word.startMs).coerceAtLeast(1L)
        val wordProgress = ((pos - word.startMs).toFloat() / wordDur.toFloat()).coerceIn(0f, 1f)
        val charProgress = word.startCharIndex + (word.endCharIndex - word.startCharIndex) * wordProgress

        return LyricsTimelineFrame(
            activeLineIndex = activeLineIdx,
            activeWordIndex = wIdx,
            activeWordProgress = wordProgress,
            activeCharProgress = charProgress,
            lineProgress = lineProgress
        )
    }
}

/**
 * A. Authoritative Playback Clock for Lyrics Motion.
 * Anchors directly to the audio engine's authoritative [positionMs], [isPlaying], and [playbackSpeed].
 * Interpolates smoothly between polling ticks at the display's native refresh rate (60/90/120Hz) via
 * `withFrameNanos`, clamps max lead to 320 ms (prevents drift during buffering/stalls), freezes
 * instantaneously on pause, and re-anchors immediately on seek or track change.
 */
@Stable
class LyricsPlaybackClock {
    /** Read ONLY inside `derivedStateOf` or draw-phase lambdas to avoid full-list recomposition. */
    var positionMs by mutableLongStateOf(0L)
        internal set

    /**
     * Sub-millisecond choreographer-locked playback position for butter-smooth 120Hz/144Hz canvas rendering.
     * Avoids 1ms integer quantization and MediaController binder poll jitter between display vsync frames.
     */
    var positionMsExact by mutableDoubleStateOf(0.0)
        internal set

    internal var anchorPosMs: Long = 0L
    internal var anchorWallNanos: Long = 0L
    internal var anchorTrackId: Long = -1L

    fun syncAnchor(trackId: Long, enginePosMs: Long, isPlaying: Boolean) {
        val now = System.nanoTime()
        val isTrackSwitch = trackId != anchorTrackId
        val isSeekJump = abs(enginePosMs - positionMs) > 420L
        anchorTrackId = trackId
        anchorWallNanos = now
        if (isTrackSwitch || isSeekJump || !isPlaying) {
            anchorPosMs = enginePosMs
            positionMs = enginePosMs
            positionMsExact = enginePosMs.toDouble()
        } else if (enginePosMs >= positionMs) {
            anchorPosMs = enginePosMs
            positionMs = enginePosMs
            if (enginePosMs.toDouble() > positionMsExact) {
                positionMsExact = enginePosMs.toDouble()
            }
        } else {
            // Engine poll arrived slightly behind our smooth interpolated frame (MediaController jitter):
            // keep anchor monotonic when within 140ms so 120Hz lyrics never freeze or stutter.
            anchorPosMs = if (positionMs - enginePosMs <= 140L) positionMs else enginePosMs
        }
    }
}

@Composable
fun rememberLyricsPlaybackClock(
    trackId: Long,
    enginePositionMs: Long,
    isPlaying: Boolean,
    playbackSpeed: Float,
    active: Boolean = true
): LyricsPlaybackClock {
    val clock = remember { LyricsPlaybackClock() }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(trackId, enginePositionMs, isPlaying) {
        clock.syncAnchor(trackId, enginePositionMs, isPlaying)
    }

    LaunchedEffect(lifecycleOwner, active, isPlaying, playbackSpeed, trackId) {
        if (!active || !isPlaying) return@LaunchedEffect
        val speed = playbackSpeed.coerceIn(0.25f, 3.0f).toDouble()
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var prevFrameNanos = 0L
            while (true) {
                withFrameNanos { frameTimeNanos ->
                    // 120Hz/144Hz Choreographer vsync delta with phase-locked drift convergence
                    val dtMs = if (prevFrameNanos == 0L) {
                        0.0
                    } else {
                        ((frameTimeNanos - prevFrameNanos) / 1_000_000.0).coerceIn(0.0, 50.0)
                    }
                    prevFrameNanos = frameTimeNanos

                    val wallElapsedMs = ((System.nanoTime() - clock.anchorWallNanos) / 1_000_000.0 * speed)
                        .coerceIn(0.0, 520.0)
                    // 38ms visual-anticipation lead compensates for Media3 binder poll + AudioTrack HAL + display vsync
                    // so word-sync syllables light up right on the vocal beat rather than trailing behind.
                    val visualLeadMs = 38.0 * speed
                    val targetExact = clock.anchorPosMs.toDouble() + wallElapsedMs + visualLeadMs
                    val stepped = clock.positionMsExact + dtMs * speed
                    val errorMs = targetExact - stepped

                    // Tight phase-lock (32% per frame) keeps word-sync crisp without snapping or micro-stutter
                    val nextExact = when {
                        abs(errorMs) > 160.0 -> targetExact
                        else -> stepped + errorMs * 0.32
                    }
                    if (nextExact >= clock.positionMsExact) {
                        clock.positionMsExact = nextExact
                        val nextLong = nextExact.toLong()
                        if (nextLong >= clock.positionMs) {
                            clock.positionMs = nextLong
                        }
                    }
                }
            }
        }
    }

    return clock
}
