package com.vinchord.player.lyrics

import java.security.MessageDigest
import java.util.Locale

enum class RomanizationScriptClass {
    ALREADY_LATIN,
    LOCAL_SUPPORTED,
    NEEDS_AI_CONTEXT
}

data class LocalRomanizationLineResult(
    val text: String?,
    val scriptClass: RomanizationScriptClass,
    val scriptTag: String
)

/**
 * Pure-Kotlin offline-first lyrics romanization engine + structured AI deduplication & cache-key helpers.
 *
 * Offline-supported scripts (zero network required):
 * - Korean Hangul -> Revised Romanization of Korean (algorithmic Jamo decomposition)
 * - Japanese Hiragana & Katakana -> Hepburn Romanization (Kanji flagged for AI context fallback)
 * - Hindi / Devanagari -> Natural Hunterian/IAST-style transliteration
 * - Punjabi / Gurmukhi -> Natural Gurmukhi transliteration
 * - Cyrillic (Russian / Ukrainian) -> BGN/PCGN-style transliteration
 *
 * Context-dependent scripts (Japanese Kanji, Mandarin/Cantonese Hanzi, Arabic/Urdu, Malayalam,
 * Tamil, Telugu, Kannada, Bengali, Thai) are flagged [RomanizationScriptClass.NEEDS_AI_CONTEXT]
 * so the caller can invoke optional AI-assisted romanization without ever faking inaccurate readings.
 */
object LyricsRomanizer {

    // Korean Hangul Jamo tables (Revised Romanization of Korean)
    private val HANGUL_INITIALS = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s",
        "ss", "", "j", "jj", "ch", "k", "t", "p", "h"
    )
    private val HANGUL_MEDIALS = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa",
        "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i"
    )
    private val HANGUL_FINALS = arrayOf(
        "", "k", "k", "k", "n", "n", "n", "t", "l", "l", "l", "l",
        "l", "l", "l", "l", "m", "p", "p", "t", "t", "ng", "t", "t",
        "k", "t", "p", "t"
    )

    // Japanese Hiragana -> Hepburn
    private val HIRAGANA_DIGRAMS = mapOf(
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo",
        "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho",
        "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo",
        "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo",
        "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "じゃ" to "ja", "じゅ" to "ju", "じょ" to "jo",
        "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo"
    )

    private val HIRAGANA_SINGLES = mapOf(
        'あ' to "a", 'い' to "i", 'う' to "u", 'え' to "e", 'お' to "o",
        'か' to "ka", 'き' to "ki", 'く' to "ku", 'け' to "ke", 'こ' to "ko",
        'さ' to "sa", 'し' to "shi", 'す' to "su", 'せ' to "se", 'そ' to "so",
        'た' to "ta", 'ち' to "chi", 'つ' to "tsu", 'て' to "te", 'と' to "to",
        'な' to "na", 'に' to "ni", 'ぬ' to "nu", 'ね' to "ne", 'の' to "no",
        'は' to "ha", 'ひ' to "hi", 'ふ' to "fu", 'へ' to "he", 'ほ' to "ho",
        'ま' to "ma", 'み' to "mi", 'む' to "mu", 'め' to "me", 'も' to "mo",
        'や' to "ya", 'ゆ' to "yu", 'よ' to "yo",
        'ら' to "ra", 'り' to "ri", 'る' to "ru", 'れ' to "re", 'ろ' to "ro",
        'わ' to "wa", 'ゐ' to "wi", 'ゑ' to "we", 'を' to "o", 'ん' to "n",
        'が' to "ga", 'ぎ' to "gi", 'ぐ' to "gu", 'げ' to "ge", 'ご' to "go",
        'ざ' to "za", 'じ' to "ji", 'ず' to "zu", 'ぜ' to "ze", 'ぞ' to "zo",
        'だ' to "da", 'ぢ' to "ji", 'づ' to "zu", 'で' to "de", 'ど' to "do",
        'ば' to "ba", 'び' to "bi", 'ぶ' to "bu", 'べ' to "be", 'ぼ' to "bo",
        'ぱ' to "pa", 'ぴ' to "pi", 'ぷ' to "pu", 'ぺ' to "pe", 'ぽ' to "po",
        'ぁ' to "a", 'ぃ' to "i", 'ぅ' to "u", 'ぇ' to "e", 'ぉ' to "o",
        'ゃ' to "ya", 'ゅ' to "yu", 'ょ' to "yo", 'ゔ' to "vu"
    )

    // Devanagari (Hindi)
    private val DEVANAGARI_VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o"
    )
    private val DEVANAGARI_CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh",
        'ष' to "sh", 'स' to "s", 'ह' to "h", 'ळ' to "l",
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z",
        '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f"
    )
    private val DEVANAGARI_MATRAS = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo",
        'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "e"
    )
    private val DEVANAGARI_NUKTA_BASE = mapOf(
        'क' to "q", 'ख' to "kh", 'ग' to "gh", 'ज' to "z", 'ड' to "r", 'ढ' to "rh", 'फ' to "f"
    )

    // Gurmukhi (Punjabi)
    private val GURMUKHI_VOWELS = mapOf(
        'ਅ' to "a", 'ਆ' to "aa", 'ਇ' to "i", 'ਈ' to "ee", 'ਉ' to "u", 'ਊ' to "oo",
        'ਏ' to "e", 'ਐ' to "ai", 'ਓ' to "o", 'ਔ' to "au"
    )
    private val GURMUKHI_CONSONANTS = mapOf(
        'ਕ' to "k", 'ਖ' to "kh", 'ਗ' to "g", 'ਘ' to "gh", 'ਙ' to "ng",
        'ਚ' to "ch", 'ਛ' to "chh", 'ਜ' to "j", 'ਝ' to "jh", 'ਞ' to "ny",
        'ਟ' to "t", 'ਠ' to "th", 'ਡ' to "d", 'ਢ' to "dh", 'ਣ' to "n",
        'ਤ' to "t", 'ਥ' to "th", 'ਦ' to "d", 'ਧ' to "dh", 'ਨ' to "n",
        'ਪ' to "p", 'ਫ' to "ph", 'ਬ' to "b", 'ਭ' to "bh", 'ਮ' to "m",
        'ਯ' to "y", 'ਰ' to "r", 'ਲ' to "l", 'ਵ' to "v", 'ੜ' to "r",
        'ਸ' to "s", 'ਹ' to "h", '\u0A36' to "sh", '\u0A59' to "kh", '\u0A5A' to "gh", '\u0A5B' to "z", '\u0A5E' to "f"
    )
    private val GURMUKHI_NUKTA_BASE = mapOf(
        'ਸ' to "sh", 'ਖ' to "kh", 'ਗ' to "gh", 'ਜ' to "z", 'ਫ' to "f"
    )
    private val GURMUKHI_MATRAS = mapOf(
        'ਾ' to "aa", 'ਿ' to "i", 'ੀ' to "ee", 'ੁ' to "u", 'ੂ' to "oo",
        'ੇ' to "e", 'ੈ' to "ai", 'ੋ' to "o", 'ੌ' to "au"
    )

    // Cyrillic (Russian / Ukrainian conventional transliteration)
    private val CYRILLIC_MAP = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo",
        'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m",
        'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
        'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch",
        'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
        'є' to "ye", 'і' to "i", 'ї' to "yi", 'ґ' to "g"
    )

    fun romanizeLineOffline(line: String): LocalRomanizationLineResult {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            return LocalRomanizationLineResult(null, RomanizationScriptClass.ALREADY_LATIN, "latin")
        }

        var hangul = 0
        var kana = 0
        var han = 0
        var devanagari = 0
        var gurmukhi = 0
        var cyrillic = 0
        var otherNonLatin = 0
        var otherTag = ""

        for (ch in trimmed) {
            val cp = ch.code
            when {
                cp in 0xAC00..0xD7A3 -> hangul++
                cp in 0x3040..0x30FF -> kana++
                cp in 0x4E00..0x9FFF -> han++
                cp in 0x0900..0x097F -> devanagari++
                cp in 0x0A00..0x0A7F -> gurmukhi++
                cp in 0x0400..0x04FF -> cyrillic++
                cp in 0x0600..0x06FF -> { otherNonLatin++; otherTag = "ar" }
                cp in 0x0D00..0x0D7F -> { otherNonLatin++; otherTag = "ml" }
                cp in 0x0B80..0x0BFF -> { otherNonLatin++; otherTag = "ta" }
                cp in 0x0C00..0x0C7F -> { otherNonLatin++; otherTag = "te" }
                cp in 0x0C80..0x0CFF -> { otherNonLatin++; otherTag = "kn" }
                cp in 0x0980..0x09FF -> { otherNonLatin++; otherTag = "bn" }
                cp in 0x0E00..0x0E7F -> { otherNonLatin++; otherTag = "th" }
                cp > 0x024F && Character.isLetter(ch) -> { otherNonLatin++; otherTag = "nonlatin" }
            }
        }

        // Context-dependent scripts (Kanji, Mandarin Hanzi, Arabic/Urdu, Dravidian, Thai) -> flag for AI fallback
        if (han > 0) {
            val tag = if (kana > 0) "ja" else "zh"
            return LocalRomanizationLineResult(null, RomanizationScriptClass.NEEDS_AI_CONTEXT, tag)
        }
        if (otherNonLatin > 0) {
            return LocalRomanizationLineResult(null, RomanizationScriptClass.NEEDS_AI_CONTEXT, otherTag.ifBlank { "nonlatin" })
        }

        val totalLocal = hangul + kana + devanagari + gurmukhi + cyrillic
        if (totalLocal == 0) {
            return LocalRomanizationLineResult(null, RomanizationScriptClass.ALREADY_LATIN, "latin")
        }

        val dominantTag = when (maxOf(hangul, kana, devanagari, gurmukhi, cyrillic)) {
            hangul -> "ko"
            kana -> "ja"
            devanagari -> "hi"
            gurmukhi -> "pa"
            else -> "ru"
        }

        val converted = convertLocalScripts(trimmed).trim()
        val out = converted.takeIf { it.isNotBlank() && !it.equals(trimmed, ignoreCase = true) }
        return LocalRomanizationLineResult(out, RomanizationScriptClass.LOCAL_SUPPORTED, dominantTag)
    }

    private fun convertLocalScripts(input: String): String {
        val sb = StringBuilder(input.length * 2)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            val cp = ch.code
            when {
                cp in 0xAC00..0xD7A3 -> {
                    val sIndex = cp - 0xAC00
                    val lead = sIndex / 588
                    val vowel = (sIndex % 588) / 28
                    val tail = sIndex % 28
                    sb.append(HANGUL_INITIALS[lead])
                    sb.append(HANGUL_MEDIALS[vowel])
                    sb.append(HANGUL_FINALS[tail])
                    i++
                }
                cp in 0x3040..0x30FF -> {
                    val consumed = appendKana(input, i, sb)
                    i += consumed
                }
                cp in 0x0900..0x097F -> {
                    val consumed = appendDevanagari(input, i, sb)
                    i += consumed
                }
                cp in 0x0A00..0x0A7F -> {
                    val consumed = appendGurmukhi(input, i, sb)
                    i += consumed
                }
                cp in 0x0400..0x04FF -> {
                    val lower = ch.lowercaseChar()
                    val mapped = CYRILLIC_MAP[lower]
                    if (mapped != null) {
                        if (ch.isUpperCase() && mapped.isNotEmpty()) {
                            sb.append(mapped.replaceFirstChar { it.uppercaseChar() })
                        } else {
                            sb.append(mapped)
                        }
                    } else {
                        sb.append(ch)
                    }
                    i++
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun toHiragana(ch: Char): Char {
        val cp = ch.code
        return if (cp in 0x30A1..0x30F6) (cp - 0x60).toChar() else ch
    }

    private fun appendKana(input: String, idx: Int, sb: StringBuilder): Int {
        val raw = input[idx]
        if (raw == 'ー') {
            val prev = sb.lastOrNull()
            if (prev != null && prev in "aeiou") sb.append(prev)
            return 1
        }
        val h0 = toHiragana(raw)
        // Sokuon (small tsu) doubles next consonant
        if (h0 == 'っ') {
            if (idx + 1 < input.length) {
                val nextH = toHiragana(input[idx + 1])
                val nextRom = HIRAGANA_SINGLES[nextH]
                if (!nextRom.isNullOrEmpty() && nextRom[0] !in "aeiou") {
                    sb.append(if (nextRom.startsWith("ch")) 't' else nextRom[0])
                }
            }
            return 1
        }
        if (idx + 1 < input.length) {
            val pair = "${h0}${toHiragana(input[idx + 1])}"
            val digram = HIRAGANA_DIGRAMS[pair]
            if (digram != null) {
                sb.append(digram)
                return 2
            }
        }
        sb.append(HIRAGANA_SINGLES[h0] ?: raw)
        return 1
    }

    private fun appendDevanagari(input: String, idx: Int, sb: StringBuilder): Int {
        val ch = input[idx]
        if (ch == 'ं' || ch == 'ँ') {
            sb.append("n")
            return 1
        }
        if (ch == 'ः') {
            sb.append("h")
            return 1
        }
        if (ch == '्' || ch == '़') return 1
        DEVANAGARI_VOWELS[ch]?.let {
            sb.append(it)
            return 1
        }
        val baseCons = DEVANAGARI_CONSONANTS[ch]
        if (baseCons != null) {
            var consumed = 1
            var consText = baseCons
            if (idx + consumed < input.length && input[idx + consumed] == '़') {
                consText = DEVANAGARI_NUKTA_BASE[ch] ?: baseCons
                consumed++
            }
            val nextCh = input.getOrNull(idx + consumed)
            when {
                nextCh == '्' -> {
                    sb.append(consText)
                    consumed++
                }
                nextCh != null && DEVANAGARI_MATRAS.containsKey(nextCh) -> {
                    sb.append(consText).append(DEVANAGARI_MATRAS[nextCh])
                    consumed++
                }
                else -> {
                    sb.append(consText)
                    // Natural schwa deletion at word end
                    val isWordEnd = nextCh == null || nextCh.isWhitespace() || !Character.isLetter(nextCh)
                    if (!isWordEnd) sb.append('a')
                }
            }
            return consumed
        }
        DEVANAGARI_MATRAS[ch]?.let {
            sb.append(it)
            return 1
        }
        sb.append(ch)
        return 1
    }

    private fun appendGurmukhi(input: String, idx: Int, sb: StringBuilder): Int {
        val ch = input[idx]
        if (ch == 'ੰ' || ch == 'ਂ') {
            sb.append("n")
            return 1
        }
        if (ch == 'ੱ') {
            val next = input.getOrNull(idx + 1)
            val nextCons = next?.let { GURMUKHI_CONSONANTS[it] }
            if (!nextCons.isNullOrEmpty()) sb.append(nextCons[0])
            return 1
        }
        GURMUKHI_VOWELS[ch]?.let {
            sb.append(it)
            return 1
        }
        val cons = GURMUKHI_CONSONANTS[ch]
        if (cons != null) {
            var consumed = 1
            var consText = cons
            if (idx + consumed < input.length && input[idx + consumed] == '\u0A3C') {
                consText = GURMUKHI_NUKTA_BASE[ch] ?: cons
                consumed++
            }
            val nextCh = input.getOrNull(idx + consumed)
            return if (nextCh != null && GURMUKHI_MATRAS.containsKey(nextCh)) {
                sb.append(consText).append(GURMUKHI_MATRAS[nextCh])
                consumed + 1
            } else {
                sb.append(consText)
                val isWordEnd = nextCh == null || nextCh.isWhitespace() || !Character.isLetter(nextCh)
                if (!isWordEnd) sb.append('a')
                consumed
            }
        }
        GURMUKHI_MATRAS[ch]?.let {
            sb.append(it)
            return 1
        }
        sb.append(ch)
        return 1
    }

    /**
     * Deduplicates exact repeated lyric lines before sending to an AI provider while preserving
     * canonical first-occurrence line IDs and a full map back to every repeated index.
     */
    data class DeduplicatedLyricBatch(
        val canonicalLines: List<Pair<Int, String>>,
        val duplicateIndexGroups: Map<Int, List<Int>>
    )

    fun deduplicateLines(lines: List<String>, indicesToInclude: Collection<Int>? = null): DeduplicatedLyricBatch {
        val allowed = indicesToInclude?.toSet()
        val seenNormalized = LinkedHashMap<String, Int>()
        val groups = LinkedHashMap<Int, MutableList<Int>>()
        val canonical = mutableListOf<Pair<Int, String>>()

        for ((idx, raw) in lines.withIndex()) {
            if (allowed != null && idx !in allowed) continue
            val trimmed = raw.trim()
            if (trimmed.length < 2) continue
            val normKey = trimmed.lowercase(Locale.ROOT)
            val existingCanonicalIdx = seenNormalized[normKey]
            if (existingCanonicalIdx != null) {
                groups.getOrPut(existingCanonicalIdx) { mutableListOf() }.add(idx)
            } else {
                seenNormalized[normKey] = idx
                groups[idx] = mutableListOf(idx)
                canonical.add(idx to trimmed)
            }
        }
        return DeduplicatedLyricBatch(canonical, groups)
    }

    fun expandDeduplicatedResult(
        canonicalResult: Map<Int, String>,
        batch: DeduplicatedLyricBatch
    ): Map<Int, String> {
        val expanded = LinkedHashMap<Int, String>()
        for ((canonicalIdx, translated) in canonicalResult) {
            val targets = batch.duplicateIndexGroups[canonicalIdx] ?: listOf(canonicalIdx)
            for (targetIdx in targets) {
                expanded[targetIdx] = translated
            }
        }
        return expanded
    }

    fun sha256Short(text: String, hexChars: Int = 16): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(hexChars)
    }

    /**
     * Builds a secret-free deterministic cache key covering lyrics content hash, target language,
     * provider, model, custom endpoint identity (never API key), and prompt schema version.
     */
    fun buildCacheKey(
        prefix: String,
        trackId: Long,
        lines: List<String>,
        targetLang: String,
        providerName: String,
        modelName: String,
        endpointUrl: String,
        promptVersion: String
    ): String {
        val lyricsHash = sha256Short(lines.joinToString("\n"), 12)
        val cfgHash = sha256Short("$providerName|$modelName|$endpointUrl|$promptVersion", 10)
        val safeLang = targetLang.lowercase(Locale.US).replace(Regex("[^a-z0-9_-]"), "")
        return "${prefix}_${trackId}_${lyricsHash}_${safeLang}_${cfgHash}"
    }
}
