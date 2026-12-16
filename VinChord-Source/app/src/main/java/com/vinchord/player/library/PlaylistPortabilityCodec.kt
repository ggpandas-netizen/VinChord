package com.vinchord.player.library

import com.vinchord.player.data.local.TrackEntity

data class M3uEntry(
    val pathOrUri: String,
    val displayTitle: String = "",
    val durationSec: Long = -1L
)

/**
 * Pure-Kotlin .m3u / .m3u8 Extended M3U playlist exporter and smart importer.
 * Resolves imported entries against Room TrackEntity records by URI, filename, or artist+title.
 */
object PlaylistPortabilityCodec {

    fun exportM3u8(playlistName: String, tracks: List<TrackEntity>): String = buildString {
        appendLine("#EXTM3U")
        if (playlistName.isNotBlank()) {
            appendLine("#PLAYLIST:${playlistName.replace("\n", " ").trim()}")
        }
        tracks.forEach { t ->
            val sec = (t.durationMs / 1000L).coerceAtLeast(-1L)
            val label = "${t.artist} - ${t.title}".replace("\n", " ").trim()
            appendLine("#EXTINF:$sec,$label")
            val ref = t.filePath.ifBlank { t.contentUri }
            appendLine(ref)
        }
    }

    fun parseM3u8(text: String): Pair<String?, List<M3uEntry>> {
        var playlistName: String? = null
        var pendingTitle = ""
        var pendingDur = -1L
        val entries = mutableListOf<M3uEntry>()

        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) return@forEach
            when {
                line.startsWith("#PLAYLIST:", ignoreCase = true) -> {
                    playlistName = line.substringAfter(":").trim().ifBlank { null }
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val body = line.substringAfter(":")
                    val comma = body.indexOf(',')
                    if (comma >= 0) {
                        pendingDur = body.substring(0, comma).trim().toLongOrNull() ?: -1L
                        pendingTitle = body.substring(comma + 1).trim()
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    entries.add(
                        M3uEntry(
                            pathOrUri = line,
                            displayTitle = pendingTitle,
                            durationSec = pendingDur
                        )
                    )
                    pendingTitle = ""
                    pendingDur = -1L
                }
            }
        }
        return playlistName to entries
    }

    fun matchEntriesToLibrary(entries: List<M3uEntry>, library: List<TrackEntity>): List<TrackEntity> {
        if (entries.isEmpty() || library.isEmpty()) return emptyList()
        val byUri = library.associateBy { it.contentUri }
        val byPath = library.filter { it.filePath.isNotBlank() }.associateBy { it.filePath.lowercase() }
        val byFileName = library.associateBy { extractFileName(it.filePath.ifBlank { it.contentUri }).lowercase() }
        val byArtistTitle = library.associateBy { normalizeKey("${it.artist} - ${it.title}") }
        val byTitle = library.associateBy { normalizeKey(it.title) }

        val matched = mutableListOf<TrackEntity>()
        val seenIds = mutableSetOf<Long>()
        for (entry in entries) {
            val raw = entry.pathOrUri
            val fname = extractFileName(raw).lowercase()
            val found = byUri[raw]
                ?: byPath[raw.lowercase()]
                ?: byFileName[fname]
                ?: entry.displayTitle.takeIf { it.isNotBlank() }?.let { dt ->
                    byArtistTitle[normalizeKey(dt)]
                        ?: byTitle[normalizeKey(dt.substringAfter(" - ", dt))]
                }
            if (found != null && seenIds.add(found.id)) {
                matched.add(found)
            }
        }
        return matched
    }

    internal fun extractFileName(pathOrUri: String): String {
        val clean = CueUriCodec.stripFragment(pathOrUri).replace('\\', '/')
        val decoded = clean.substringAfterLast('/').substringAfterLast("%2F").substringAfterLast("%2f")
        return decoded.trim()
    }

    private fun normalizeKey(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
}
