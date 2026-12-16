package com.vinchord.player.lyrics

import androidx.compose.runtime.Immutable

enum class LyricVocalRole {
    PRIMARY,
    DUET_SECONDARY,
    BACKING_VOCAL
}

@Immutable
data class LyricLineExpression(
    val role: LyricVocalRole,
    val displayText: String,
    val isRightAligned: Boolean
)

/**
 * Pure analyzer for expressive word-synced lyrics rendering:
 * - Instrumental interlude dot progress (`>= 5 s` gaps before intro or between lines)
 * - Backing vocal detection (`(...)`, `（...）`)
 * - Duet secondary vocalist alignment (`[V2]`, `v2:`, `B:`)
 * - Held-word emphasis (`>= 900 ms` sustained syllables/words)
 */
object LyricsExpressionAnalyzer {

    const val DEFAULT_INTERLUDE_GAP_MS: Long = 5_000L
    const val HELD_WORD_THRESHOLD_MS: Long = 900L

    private val duetPrefixRegex = Regex("""^(?:\[?v2]?|b\s*:|duet\s*:)\s*""", RegexOption.IGNORE_CASE)

    fun classifyLine(line: LyricLine): LyricLineExpression {
        val trimmed = line.text.trim()
        if (trimmed.isEmpty()) {
            return LyricLineExpression(LyricVocalRole.PRIMARY, "", isRightAligned = false)
        }
        val isBacking = (trimmed.startsWith("(") && trimmed.endsWith(")")) ||
            (trimmed.startsWith("（") && trimmed.endsWith("）"))
        if (isBacking) {
            return LyricLineExpression(
                role = LyricVocalRole.BACKING_VOCAL,
                displayText = trimmed,
                isRightAligned = false
            )
        }
        val duetMatch = duetPrefixRegex.find(trimmed)
        if (duetMatch != null) {
            val cleaned = trimmed.removeRange(duetMatch.range).trim()
            return LyricLineExpression(
                role = LyricVocalRole.DUET_SECONDARY,
                displayText = cleaned.ifEmpty { trimmed },
                isRightAligned = true
            )
        }
        return LyricLineExpression(
            role = LyricVocalRole.PRIMARY,
            displayText = trimmed,
            isRightAligned = false
        )
    }

    /**
     * Returns `0f..1f` interlude progress when [positionMs] falls inside an instrumental
     * gap of at least [minGapMs] before the first lyric line or between consecutive lines;
     * returns `null` when vocals are active.
     */
    fun interludeProgress(
        lines: List<LyricLine>,
        positionMs: Long,
        minGapMs: Long = DEFAULT_INTERLUDE_GAP_MS
    ): Float? {
        if (lines.isEmpty() || positionMs < 0L) return null

        val firstStart = lines.first().timeMs
        if (firstStart >= minGapMs && positionMs < firstStart) {
            return (positionMs.toFloat() / firstStart.toFloat()).coerceIn(0f, 1f)
        }

        for (i in 0 until lines.lastIndex) {
            val cur = lines[i]
            val next = lines[i + 1]
            val curEnd = when {
                cur.endTimeMs > cur.timeMs -> cur.endTimeMs
                cur.words.isNotEmpty() -> cur.words.last().let { w ->
                    if (w.endTimeMs > w.timeMs) w.endTimeMs else w.timeMs + 800L
                }
                else -> cur.timeMs + 2_500L
            }
            val gap = next.timeMs - curEnd
            if (gap >= minGapMs && positionMs in curEnd until next.timeMs) {
                return ((positionMs - curEnd).toFloat() / gap.toFloat()).coerceIn(0f, 1f)
            }
        }
        return null
    }

    /**
     * Returns true when a timed word is held long enough (>= 900 ms) to warrant
     * subtle sustained-word scale/glow emphasis.
     */
    fun isHeldWord(word: LyricWord, nextWordStartMs: Long = -1L): Boolean {
        val endMs = when {
            word.endTimeMs > word.timeMs -> word.endTimeMs
            nextWordStartMs > word.timeMs -> nextWordStartMs
            else -> return false
        }
        return (endMs - word.timeMs) >= HELD_WORD_THRESHOLD_MS
    }
}
