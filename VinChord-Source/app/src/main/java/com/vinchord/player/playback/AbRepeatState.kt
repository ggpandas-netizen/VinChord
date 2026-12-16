package com.vinchord.player.playback

import androidx.compose.runtime.Immutable

/**
 * Pure, immutable state machine for A-B Repeat looping on the currently playing track.
 *
 * Cycle flow:
 * - Idle (`pointAMs == null`) -> tap sets Point A at current position.
 * - Point A set (`pointAMs != null, pointBMs == null`) -> tap sets Point B and activates looping.
 * - Looping (`pointAMs != null, pointBMs != null`) -> tap clears A-B repeat.
 *
 * Automatically resets whenever the active track changes.
 */
@Immutable
data class AbRepeatState(
    val trackId: Long? = null,
    val pointAMs: Long? = null,
    val pointBMs: Long? = null
) {
    val isActive: Boolean
        get() = pointAMs != null

    val isLooping: Boolean
        get() = pointAMs != null && pointBMs != null && pointBMs > pointAMs

    fun advance(
        currentTrackId: Long,
        currentPositionMs: Long,
        durationMs: Long
    ): AbRepeatState {
        val safePos = currentPositionMs.coerceAtLeast(0L)
        val safeDuration = durationMs.coerceAtLeast(0L)

        // Reset if track changed since Point A was set
        if (trackId != null && trackId != currentTrackId) {
            return AbRepeatState(
                trackId = currentTrackId,
                pointAMs = safePos,
                pointBMs = null
            )
        }

        return when {
            pointAMs == null -> {
                AbRepeatState(
                    trackId = currentTrackId,
                    pointAMs = safePos,
                    pointBMs = null
                )
            }

            pointBMs == null -> {
                val a = pointAMs
                val rawB = safePos
                val (startMs, endMs) = if (rawB >= a + MIN_LOOP_SPAN_MS) {
                    a to rawB
                } else if (rawB + MIN_LOOP_SPAN_MS <= a) {
                    // User scrubbed earlier than Point A before tapping B: swap cleanly
                    rawB to a
                } else {
                    // Ensure at least MIN_LOOP_SPAN_MS loop span
                    val clampedEnd = if (safeDuration > 0L) {
                        (a + MIN_LOOP_SPAN_MS).coerceAtMost(safeDuration)
                    } else {
                        a + MIN_LOOP_SPAN_MS
                    }
                    if (clampedEnd <= a) return AbRepeatState()
                    a to clampedEnd
                }
                AbRepeatState(
                    trackId = currentTrackId,
                    pointAMs = startMs,
                    pointBMs = endMs
                )
            }

            else -> AbRepeatState()
        }
    }

    fun clear(): AbRepeatState = AbRepeatState()

    fun onTrackChanged(newTrackId: Long?): AbRepeatState {
        if (trackId == null) return this
        if (newTrackId == null || newTrackId != trackId) return AbRepeatState()
        return this
    }

    fun shouldLoopBack(currentPositionMs: Long): Boolean {
        val b = pointBMs ?: return false
        val a = pointAMs ?: return false
        return b > a && currentPositionMs >= b
    }

    fun isApproachingLoopEnd(currentPositionMs: Long, windowMs: Long = 1_500L): Boolean {
        val b = pointBMs ?: return false
        val a = pointAMs ?: return false
        if (b <= a) return false
        val remaining = b - currentPositionMs
        return remaining in 0L..windowMs
    }

    fun formatCompactLabel(): String {
        val a = pointAMs ?: return "A-B"
        val b = pointBMs
        return if (b == null) {
            "A ${formatMs(a)} → Set B"
        } else {
            "A-B ${formatMs(a)}–${formatMs(b)}"
        }
    }

    companion object {
        const val MIN_LOOP_SPAN_MS: Long = 500L

        internal fun formatMs(ms: Long): String {
            val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            return "%d:%02d".format(minutes, seconds)
        }
    }
}
