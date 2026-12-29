package com.vinchord.player.lyrics

import androidx.compose.runtime.Immutable

enum class LyricVocalRole {
    PRIMARY,
    DUET_SECONDARY,
    CHORUS_GROUP,
    BACKING_VOCAL
}

@Immutable
data class LyricLineExpression(
    val role: LyricVocalRole,
    val displayText: String,
    val isRightAligned: Boolean,
    val isCentered: Boolean = false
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

    private val primaryPrefixRegex = Regex("""^(?:\[?v1]\s*|v1\s*:)\s*""", RegexOption.IGNORE_CASE)
    private val duetPrefixRegex = Regex("""^(?:\[?v2]?|b\s*:|duet\s*:)\s*""", RegexOption.IGNORE_CASE)
    private val chorusPrefixRegex = Regex("""^(?:\[?(?:v1000|all|both|chorus)]\s*|(?:all|both|chorus)\s*:)\s*""", RegexOption.IGNORE_CASE)

    fun classifyLine(line: LyricLine): LyricLineExpression {
        val trimmed = line.text.trim()
        if (trimmed.isEmpty()) {
            return LyricLineExpression(LyricVocalRole.PRIMARY, "", isRightAligned = false, isCentered = false)
        }

        // 1. Explicit TTML metadata takes precedence (ttm:role="x-bg" & ttm:agent v1/v2/group)
        if (line.isBackgroundVocal) {
            return LyricLineExpression(
                role = LyricVocalRole.BACKING_VOCAL,
                displayText = trimmed,
                isRightAligned = line.agentRole == LyricAgentRole.SECONDARY,
                isCentered = line.agentRole == LyricAgentRole.GROUP_CHORUS
            )
        }
        if (line.agentRole == LyricAgentRole.GROUP_CHORUS) {
            return LyricLineExpression(
                role = LyricVocalRole.CHORUS_GROUP,
                displayText = trimmed,
                isRightAligned = false,
                isCentered = true
            )
        }
        if (line.agentRole == LyricAgentRole.SECONDARY) {
            return LyricLineExpression(
                role = LyricVocalRole.DUET_SECONDARY,
                displayText = trimmed,
                isRightAligned = true,
                isCentered = false
            )
        }

        // 2. Fallback to LRC text conventions: (...) backing vocals, [V2]/B: duet, [V1] primary, [Chorus]/All: centered
        val isBacking = (trimmed.startsWith("(") && trimmed.endsWith(")")) ||
            (trimmed.startsWith("（") && trimmed.endsWith("）"))
        if (isBacking) {
            return LyricLineExpression(
                role = LyricVocalRole.BACKING_VOCAL,
                displayText = trimmed,
                isRightAligned = false,
                isCentered = false
            )
        }
        val chorusMatch = chorusPrefixRegex.find(trimmed)
        if (chorusMatch != null) {
            val cleaned = trimmed.removeRange(chorusMatch.range).trim()
            return LyricLineExpression(
                role = LyricVocalRole.CHORUS_GROUP,
                displayText = cleaned.ifEmpty { trimmed },
                isRightAligned = false,
                isCentered = true
            )
        }
        val duetMatch = duetPrefixRegex.find(trimmed)
        if (duetMatch != null) {
            val cleaned = trimmed.removeRange(duetMatch.range).trim()
            return LyricLineExpression(
                role = LyricVocalRole.DUET_SECONDARY,
                displayText = cleaned.ifEmpty { trimmed },
                isRightAligned = true,
                isCentered = false
            )
        }
        val primaryMatch = primaryPrefixRegex.find(trimmed)
        val finalDisplay = if (primaryMatch != null) {
            trimmed.removeRange(primaryMatch.range).trim().ifEmpty { trimmed }
        } else {
            trimmed
        }
        return LyricLineExpression(
            role = LyricVocalRole.PRIMARY,
            displayText = finalDisplay,
            isRightAligned = false,
            isCentered = false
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
