package com.vinchord.player.data.local

/**
 * Sanitizes free-form user search text into a safe SQLite FTS4 prefix query.
 * Prevents syntax errors on quotes, punctuation, or reserved FTS operators while
 * preserving full Unicode/Indic/CJK script tokens.
 */
object TrackFtsQuery {
    private val stripRegex = Regex("[\"'*^:()\\[\\]{}\\\\|;~<>`!@#\$%&=+/?-]+")

    fun buildPrefixQuery(raw: String): String {
        val tokens = raw.trim()
            .replace(stripRegex, " ")
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { upper ->
                val u = upper.uppercase()
                u == "AND" || u == "OR" || u == "NOT" || u == "NEAR"
            }
            .take(8)
        if (tokens.isEmpty()) return ""
        return tokens.joinToString(" ") { "$it*" }
    }
}
