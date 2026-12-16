package com.vinchord.player.library

data class CueTrackEntry(
    val trackNumber: Int,
    val title: String,
    val performer: String,
    val startMs: Long,
    val endMs: Long, // 0L means play to end of file
    val fileName: String
) {
    fun effectiveDurationMs(totalFileDurationMs: Long): Long {
        val stop = if (endMs > startMs) endMs else totalFileDurationMs
        return (stop - startMs).coerceAtLeast(0L)
    }
}

data class ParsedCueSheet(
    val albumTitle: String,
    val albumPerformer: String,
    val genre: String,
    val year: Int,
    val tracks: List<CueTrackEntry>
)

data class CueClipSpec(
    val baseUri: String,
    val trackNumber: Int,
    val startMs: Long,
    val endMs: Long
)

/**
 * Encodes/decodes virtual CUE track clip ranges inside TrackEntity.contentUri fragments
 * (`<baseUri>#cue=<trackNum>&start=<ms>&end=<ms>`) so zero Room schema migration is required.
 */
object CueUriCodec {
    private const val FRAGMENT_PREFIX = "#cue="

    fun encode(baseUri: String, trackNumber: Int, startMs: Long, endMs: Long): String {
        val cleanBase = stripFragment(baseUri)
        return "$cleanBase${FRAGMENT_PREFIX}${trackNumber}&start=${startMs.coerceAtLeast(0L)}&end=${endMs.coerceAtLeast(0L)}"
    }

    fun stripFragment(uri: String): String {
        val idx = uri.indexOf(FRAGMENT_PREFIX)
        return if (idx >= 0) uri.substring(0, idx) else uri
    }

    fun parse(uri: String): CueClipSpec? {
        val idx = uri.indexOf(FRAGMENT_PREFIX)
        if (idx < 0) return null
        val base = uri.substring(0, idx)
        val query = uri.substring(idx + 1) // cue=3&start=1000&end=5000
        val parts = query.split("&").mapNotNull { token ->
            val eq = token.indexOf('=')
            if (eq > 0) token.substring(0, eq) to token.substring(eq + 1) else null
        }.toMap()
        val trackNum = parts["cue"]?.toIntOrNull() ?: return null
        val startMs = parts["start"]?.toLongOrNull() ?: return null
        val endMs = parts["end"]?.toLongOrNull() ?: 0L
        return CueClipSpec(
            baseUri = base,
            trackNumber = trackNum,
            startMs = startMs.coerceAtLeast(0L),
            endMs = endMs.coerceAtLeast(0L)
        )
    }
}

/**
 * Clean-room CUE sheet parser supporting standard CD/archival single-file FLAC/WAV/APE rips.
 * Converts 75-fps Red Book timestamps (MM:SS:FF) to exact milliseconds and resolves track boundaries.
 */
object CueSheetParser {

    fun timestampToMs(mmSsFf: String): Long? {
        val parts = mmSsFf.trim().split(":")
        if (parts.size != 3) return null
        val mm = parts[0].toLongOrNull() ?: return null
        val ss = parts[1].toLongOrNull() ?: return null
        val ff = parts[2].toLongOrNull() ?: return null
        if (mm < 0 || ss < 0 || ff < 0) return null
        return ((mm * 60L + ss) * 1000L) + ((ff * 1000L) / 75L)
    }

    private fun extractQuotedOrRest(line: String, keyword: String): String {
        val rest = line.substring(keyword.length).trim()
        if (rest.startsWith("\"")) {
            val endQuote = rest.indexOf('"', startIndex = 1)
            if (endQuote > 1) return rest.substring(1, endQuote).trim()
        }
        return rest.trim('"').trim()
    }

    fun parse(cueText: String): ParsedCueSheet {
        var albumTitle = ""
        var albumPerformer = ""
        var genre = ""
        var year = 0
        var currentFile = ""

        data class RawTrack(
            val num: Int,
            var title: String = "",
            var performer: String = "",
            var index01Ms: Long? = null,
            var index00Ms: Long? = null,
            val fileName: String
        )

        val rawTracks = mutableListOf<RawTrack>()
        var activeTrack: RawTrack? = null

        cueText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val upper = line.uppercase()

            when {
                upper.startsWith("REM GENRE ") -> {
                    genre = extractQuotedOrRest(line, "REM GENRE")
                }
                upper.startsWith("REM DATE ") -> {
                    val rawYear = extractQuotedOrRest(line, "REM DATE")
                    year = Regex("\\d{4}").find(rawYear)?.value?.toIntOrNull() ?: year
                }
                upper.startsWith("FILE ") -> {
                    val rest = line.substring(5).trim()
                    currentFile = if (rest.startsWith("\"")) {
                        val endQ = rest.indexOf('"', startIndex = 1)
                        if (endQ > 1) rest.substring(1, endQ).trim() else rest.substringBeforeLast(' ').trim('"')
                    } else {
                        rest.substringBeforeLast(' ').trim()
                    }
                }
                upper.startsWith("TRACK ") -> {
                    val tokens = line.split(Regex("\\s+"))
                    val num = tokens.getOrNull(1)?.toIntOrNull() ?: (rawTracks.size + 1)
                    val isAudio = tokens.getOrNull(2)?.equals("AUDIO", ignoreCase = true) != false
                    if (isAudio) {
                        val t = RawTrack(num = num, fileName = currentFile)
                        rawTracks.add(t)
                        activeTrack = t
                    } else {
                        activeTrack = null
                    }
                }
                upper.startsWith("TITLE ") -> {
                    val value = extractQuotedOrRest(line, "TITLE")
                    val cur = activeTrack
                    if (cur != null) cur.title = value else albumTitle = value
                }
                upper.startsWith("PERFORMER ") -> {
                    val value = extractQuotedOrRest(line, "PERFORMER")
                    val cur = activeTrack
                    if (cur != null) cur.performer = value else albumPerformer = value
                }
                upper.startsWith("INDEX ") -> {
                    val cur = activeTrack ?: return@forEach
                    val tokens = line.split(Regex("\\s+"))
                    val idxCode = tokens.getOrNull(1)?.toIntOrNull()
                    val ts = tokens.getOrNull(2)?.let { timestampToMs(it) }
                    if (ts != null) {
                        if (idxCode == 1) cur.index01Ms = ts
                        else if (idxCode == 0 && cur.index00Ms == null) cur.index00Ms = ts
                    }
                }
            }
        }

        val resolved = rawTracks.mapIndexedNotNull { idx, raw ->
            val start = raw.index01Ms ?: raw.index00Ms ?: return@mapIndexedNotNull null
            val next = rawTracks.getOrNull(idx + 1)
            val end = if (next != null && next.fileName.equals(raw.fileName, ignoreCase = true)) {
                next.index01Ms ?: next.index00Ms ?: 0L
            } else {
                0L
            }
            CueTrackEntry(
                trackNumber = raw.num,
                title = raw.title.ifBlank { "Track ${raw.num}" },
                performer = raw.performer.ifBlank { albumPerformer.ifBlank { "Unknown Artist" } },
                startMs = start,
                endMs = if (end > start) end else 0L,
                fileName = raw.fileName
            )
        }

        return ParsedCueSheet(
            albumTitle = albumTitle,
            albumPerformer = albumPerformer,
            genre = genre,
            year = year,
            tracks = resolved
        )
    }
}
