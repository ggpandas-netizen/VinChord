package com.vinchord.player.lyrics

import org.json.JSONArray
import org.json.JSONObject

/**
 * User-selectable AI lyrics translation styles (P2.3).
 * Included in both the AI system prompt and translation cache key; never alters original lyrics or romanization.
 */
enum class LyricsTranslationStyle(
    val id: String,
    val label: String,
    val description: String
) {
    FAITHFUL_POETIC(
        id = "faithful_poetic",
        label = "Faithful & Poetic",
        description = "Preserves imagery, metaphor, emotional tone, and natural expression without forcing artificial rhyme."
    ),
    LITERAL(
        id = "literal",
        label = "Literal",
        description = "Stays closer to the original wording and phrasing while remaining natural and grammatical."
    ),
    CONCISE(
        id = "concise",
        label = "Concise",
        description = "Short, scannable translations tuned for effortless real-time reading during playback."
    );

    companion object {
        fun fromId(raw: String?): LyricsTranslationStyle {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
                ?: FAITHFUL_POETIC
        }
    }
}

/**
 * Pure-Kotlin P2 translation policy, structural chorus-aware deduplication, prompt builder,
 * and strict JSON line-ID response validator (100% JVM unit-testable).
 */
object LyricsTranslationPolicy {
    const val TRANSLATION_PROMPT_VERSION = "p4"

    data class StructuralDeduplicationPayload(
        val canonicalLines: LinkedHashMap<Int, String>,
        val canonicalToOccurrences: Map<Int, List<Int>>,
        val songSequenceIds: List<Int>,
        val repeatedCanonicalIds: Set<Int>
    )

    data class StructuredValidationResult(
        val validMap: Map<Int, String>,
        val unexpectedKeys: List<String>,
        val isMalformedJson: Boolean,
        val needsRepairRetry: Boolean
    )

    /**
     * Deduplicates identical non-blank lyric lines while preserving complete structural song order
     * and chorus occurrence positions so the AI reads the full work before translating (P2.4).
     */
    fun buildStructuralDeduplicationPayload(lines: List<String>): StructuralDeduplicationPayload {
        val canonicalLines = LinkedHashMap<Int, String>()
        val occurrencesByCanonical = LinkedHashMap<Int, MutableList<Int>>()
        val textToCanonical = LinkedHashMap<String, Int>()
        val sequenceIds = ArrayList<Int>(lines.size)

        for ((idx, raw) in lines.withIndex()) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val normKey = trimmed.lowercase().replace(Regex("\\s+"), " ")
            val existingCanonical = textToCanonical[normKey]
            if (existingCanonical != null) {
                occurrencesByCanonical.getValue(existingCanonical).add(idx)
                sequenceIds.add(existingCanonical)
            } else {
                textToCanonical[normKey] = idx
                canonicalLines[idx] = trimmed
                occurrencesByCanonical[idx] = mutableListOf(idx)
                sequenceIds.add(idx)
            }
        }

        val repeated = occurrencesByCanonical
            .filterValues { it.size > 1 }
            .keys

        return StructuralDeduplicationPayload(
            canonicalLines = canonicalLines,
            canonicalToOccurrences = occurrencesByCanonical,
            songSequenceIds = sequenceIds,
            repeatedCanonicalIds = repeated
        )
    }

    fun expandToOriginalIndices(
        canonicalTranslations: Map<Int, String>,
        payload: StructuralDeduplicationPayload
    ): Map<Int, String> {
        val expanded = LinkedHashMap<Int, String>()
        for ((canonicalId, occurrences) in payload.canonicalToOccurrences) {
            val translated = canonicalTranslations[canonicalId]?.trim()
            if (!translated.isNullOrBlank()) {
                for (origIdx in occurrences) {
                    expanded[origIdx] = translated
                }
            }
        }
        return expanded
    }

    fun buildTranslationSystemPrompt(
        targetLanguageName: String,
        style: LyricsTranslationStyle
    ): String {
        val styleDirective = when (style) {
            LyricsTranslationStyle.FAITHFUL_POETIC ->
                "STYLE (Faithful & Poetic): Preserve imagery, metaphors, and emotion naturally. Never force artificial rhyme."
            LyricsTranslationStyle.LITERAL ->
                "STYLE (Literal): Stay close to source wording while remaining natural in $targetLanguageName."
            LyricsTranslationStyle.CONCISE ->
                "STYLE (Concise): Keep lines short and scannable for live playback."
        }

        return """
            Expert lyrics translator -> $targetLanguageName. $styleDirective
            Rules:
            1. Read all lines together for dialect, code-switching, idioms, and tone.
            2. Keep proper nouns, vocalizations, intensity/profanity faithful; never invent meaning.
            3. Omit keys already fully in $targetLanguageName.
            4. Output ONLY a flat JSON object {exact_line_id: translation}. No markdown or text.
        """.trimIndent()
    }

    fun buildTranslationUserPrompt(
        payload: StructuralDeduplicationPayload,
        targetLanguageName: String,
        trackTitle: String = "",
        trackArtist: String = ""
    ): String {
        val linesObj = JSONObject()
        for ((id, text) in payload.canonicalLines) {
            linesObj.put(id.toString(), text)
        }
        val seqArr = JSONArray()
        for (id in payload.songSequenceIds) {
            seqArr.put(id.toString())
        }
        val songContext = listOfNotNull(
            trackTitle.takeIf { it.isNotBlank() }?.let { "Title: $it" },
            trackArtist.takeIf { it.isNotBlank() }?.let { "Artist: $it" }
        ).joinToString(" | ")

        return buildString {
            if (songContext.isNotBlank()) append("Song context: $songContext\n")
            if (payload.repeatedCanonicalIds.isNotEmpty()) {
                append("Song structure order (line_id sequence, showing repeated choruses/refrains): ")
                append(seqArr.toString())
                append('\n')
            }
            append("Translate these unique indexed lyric lines into $targetLanguageName (return flat JSON object keyed by exact line_id):\n")
            append(linesObj.toString())
        }
    }

    fun buildRepairPrompt(
        previousMalformedOutput: String,
        allowedIds: Set<Int>,
        targetLanguageName: String
    ): String {
        val sampleIds = allowedIds.take(8).joinToString(", ") { "\"$it\"" }
        return """
            Your previous response could not be parsed as a valid flat JSON object with exact source line_id keys.
            Return ONLY a valid flat JSON object mapping exact string keys from [$sampleIds, ...] to their $targetLanguageName translations.
            Do NOT include markdown fences, comments, arrays, or unknown keys.
            Previous invalid snippet: ${previousMalformedOutput.take(300)}
        """.trimIndent()
    }

    /**
     * Strictly validates AI JSON output against allowed canonical line IDs (P2.5).
     * Never silently maps malformed responses by array position.
     */
    fun parseAndValidateStructuredResponse(
        rawResponse: String,
        allowedIds: Set<Int>,
        sourceLines: List<String>
    ): StructuredValidationResult {
        val cleaned = rawResponse.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) {
            return StructuredValidationResult(
                validMap = emptyMap(),
                unexpectedKeys = emptyList(),
                isMalformedJson = true,
                needsRepairRetry = true
            )
        }

        val jsonObj = runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull()
            ?: return StructuredValidationResult(
                validMap = emptyMap(),
                unexpectedKeys = emptyList(),
                isMalformedJson = true,
                needsRepairRetry = true
            )

        val validMap = LinkedHashMap<Int, String>()
        val unexpected = mutableListOf<String>()
        val keys = jsonObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val idx = key.trim().toIntOrNull()
            if (idx == null || idx !in allowedIds || idx !in sourceLines.indices) {
                unexpected.add(key)
                continue
            }
            val value = jsonObj.opt(key)
            if (value !is String) continue
            val translated = value.trim()
            if (translated.isBlank()) continue
            if (!translated.equals(sourceLines[idx].trim(), ignoreCase = true)) {
                validMap[idx] = translated
            }
        }

        val needsRetry = validMap.isEmpty() && unexpected.isNotEmpty()
        return StructuredValidationResult(
            validMap = validMap,
            unexpectedKeys = unexpected,
            isMalformedJson = false,
            needsRepairRetry = needsRetry
        )
    }
}
