package com.vinchord.player.library

import com.vinchord.player.data.local.TrackEntity

data class CanonicalArtistBucket(
    val name: String,
    val normalizedKey: String,
    val tracks: List<TrackEntity>,
    val primaryTracks: List<TrackEntity>,
    val collaborationTracks: List<TrackEntity>,
    val albumCount: Int,
    val totalPlayCount: Int,
    val totalDurationMs: Long,
    val sampleArtworkUri: String
)

data class CanonicalGenreBucket(
    val name: String,
    val tracks: List<TrackEntity>,
    val collageArtUris: List<String>,
    val artistCount: Int,
    val totalPlayCount: Int,
    val totalDurationMs: Long
)

/**
 * Pure, offline-first canonical multi-artist parser (Build 79).
 * Splits combined collaboration strings (`,`, `;`, `/`, `feat.`, `ft.`, `&`) into individual
 * canonical artists while preserving known duo/band names containing `&` or `,`.
 */
object ArtistMetadataParser {

    private val protectedGroups = setOf(
        "simon & garfunkel",
        "above & beyond",
        "hall & oates",
        "earth, wind & fire",
        "mumford & sons",
        "florence & the machine",
        "florence + the machine",
        "vishal & shekhar",
        "vishal-shekhar",
        "salim-sulaiman",
        "ajay-atul",
        "shankar-ehsaan-loy",
        "sachin-jigar",
        "meet bros",
        "tegan and sara",
        "she & him",
        "iron & wine",
        "belle & sebastian",
        "crosby, stills & nash",
        "crosby, stills, nash & young",
        "peter, paul & mary",
        "kool & the gang",
        "tom petty & the heartbreakers",
        "bob marley & the wailers",
        "bruce springsteen & the e street band"
    )

    private val splitRegex = Regex(
        """\s*(?:,|;|/|•|\bfeat(?:\.|\b)|\bft(?:\.|\b)|\bfeaturing\b|\bwith\b|\bvs(?:\.|\b)|\bx\b|\s&\s|\s\+\s)\s*""",
        RegexOption.IGNORE_CASE
    )

    fun normalizeKey(name: String): String = name.trim().lowercase()

    fun parseArtists(
        artist: String,
        featuredArtists: String = "",
        albumArtist: String = ""
    ): List<String> {
        val rawInputs = listOf(artist, featuredArtists).filter { it.isNotBlank() }
        val result = LinkedHashMap<String, String>()

        fun addCandidate(raw: String) {
            val cleaned = raw.trim().trim('(', ')', '[', ']', '-', '·')
            if (cleaned.isBlank()) return
            val key = normalizeKey(cleaned)
            if (key == "unknown artist" || key == "unknown" || key == "various artists") return
            if (!result.containsKey(key)) {
                result[key] = cleaned
            }
        }

        for (source in rawInputs) {
            val trimmed = source.trim()
            if (trimmed.isBlank()) continue
            val lower = trimmed.lowercase()
            if (lower in protectedGroups) {
                addCandidate(trimmed)
                continue
            }
            // Temporarily mask protected names embedded inside a larger collaboration string
            var working = trimmed
            val placeholders = LinkedHashMap<String, String>()
            var pIdx = 0
            for (group in protectedGroups) {
                val idx = working.lowercase().indexOf(group)
                if (idx >= 0) {
                    val originalSlice = working.substring(idx, idx + group.length)
                    val token = "__PROTECTED_${pIdx++}__"
                    placeholders[token] = originalSlice
                    working = working.substring(0, idx) + token + working.substring(idx + group.length)
                }
            }
            val parts = working.split(splitRegex)
            for (part in parts) {
                var restored = part.trim()
                for ((tok, orig) in placeholders) {
                    restored = restored.replace(tok, orig)
                }
                addCandidate(restored)
            }
        }

        if (result.isEmpty() && albumArtist.isNotBlank()) {
            addCandidate(albumArtist)
        }
        return if (result.isEmpty()) listOf("Unknown Artist") else result.values.toList()
    }

    fun buildCanonicalArtists(tracks: List<TrackEntity>): List<CanonicalArtistBucket> {
        val allMap = LinkedHashMap<String, MutableList<TrackEntity>>()
        val primaryMap = LinkedHashMap<String, MutableList<TrackEntity>>()
        val collabMap = LinkedHashMap<String, MutableList<TrackEntity>>()
        val displayNames = HashMap<String, String>()

        for (track in tracks) {
            val parsed = parseArtists(track.artist, track.featuredArtists, track.albumArtist)
            parsed.forEachIndexed { idx, name ->
                val key = normalizeKey(name)
                displayNames.putIfAbsent(key, name)
                allMap.getOrPut(key) { ArrayList() }.add(track)
                if (idx == 0) {
                    primaryMap.getOrPut(key) { ArrayList() }.add(track)
                } else {
                    collabMap.getOrPut(key) { ArrayList() }.add(track)
                }
            }
        }

        return allMap.entries.map { (key, artistTracks) ->
            val name = displayNames[key] ?: key
            val albums = artistTracks.map { it.album.trim().lowercase() }.filter { it.isNotBlank() }.distinct().size
            val sampleArt = artistTracks
                .sortedByDescending { it.playCount }
                .firstOrNull { it.displaySleeveUri.isNotBlank() }
                ?.displaySleeveUri
                .orEmpty()
            CanonicalArtistBucket(
                name = name,
                normalizedKey = key,
                tracks = artistTracks,
                primaryTracks = primaryMap[key].orEmpty(),
                collaborationTracks = collabMap[key].orEmpty(),
                albumCount = albums.coerceAtLeast(1),
                totalPlayCount = artistTracks.sumOf { it.playCount.coerceAtLeast(0) },
                totalDurationMs = artistTracks.sumOf { it.durationMs.coerceAtLeast(0L) },
                sampleArtworkUri = sampleArt
            )
        }.sortedWith(
            compareBy<CanonicalArtistBucket> { it.name == "Unknown Artist" }
                .thenBy { it.name.lowercase() }
        )
    }
}

/**
 * Pure, offline-first canonical genre parser & normalizer (Build 79).
 * Decodes legacy ID3v1 numeric genre codes (`(17)` -> `Rock`), splits multi-genre tags,
 * and normalizes casing/synonyms cleanly.
 */
object GenreMetadataParser {

    private val id3v1Genres = mapOf(
        0 to "Blues", 1 to "Classic Rock", 2 to "Country", 3 to "Dance", 4 to "Disco",
        5 to "Funk", 6 to "Grunge", 7 to "Hip-Hop", 8 to "Jazz", 9 to "Metal",
        10 to "New Age", 11 to "Oldies", 12 to "Other", 13 to "Pop", 14 to "R&B",
        15 to "Rap", 16 to "Reggae", 17 to "Rock", 18 to "Techno", 19 to "Industrial",
        20 to "Alternative", 21 to "Ska", 22 to "Death Metal", 24 to "Soundtrack",
        25 to "Euro-Techno", 26 to "Ambient", 27 to "Trip-Hop", 28 to "Vocal",
        31 to "Trance", 32 to "Classical", 33 to "Instrumental", 34 to "Acid",
        35 to "House", 37 to "Sound Clip", 38 to "Gospel", 40 to "Alternative Rock",
        41 to "Bass", 42 to "Soul", 43 to "Punk", 44 to "Space", 45 to "Meditative",
        52 to "Electronic", 57 to "Comedy", 62 to "Pop/Funk", 79 to "Hard Rock",
        80 to "Folk", 81 to "Folk-Rock", 84 to "Fast Fusion", 85 to "Swing",
        98 to "Easy Listening", 99 to "Acoustic", 101 to "Speech", 126 to "Indie",
        131 to "Indie", 145 to "J-Pop", 146 to "Synthpop", 147 to "Synthpop"
    )

    private val id3NumericRegex = Regex("""^\((\d{1,3})\)$|^(\d{1,3})$""")
    private val splitRegex = Regex("""\s*(?:;|/|,|\|)\s*""")

    private val synonymMap = mapOf(
        "hip hop" to "Hip-Hop",
        "hip-hop" to "Hip-Hop",
        "hiphop" to "Hip-Hop",
        "rnb" to "R&B",
        "r&b" to "R&B",
        "r & b" to "R&B",
        "rhythm and blues" to "R&B",
        "lofi" to "Lo-Fi",
        "lo-fi" to "Lo-Fi",
        "lo fi" to "Lo-Fi",
        "ost" to "Soundtrack",
        "film" to "Soundtrack",
        "film soundtrack" to "Soundtrack",
        "bollywood" to "Bollywood",
        "hindi film" to "Bollywood",
        "indian pop" to "Indian Pop",
        "indipop" to "Indian Pop",
        "edm" to "Electronic",
        "elec" to "Electronic",
        "electronic" to "Electronic",
        "alt rock" to "Alternative Rock",
        "alternative rock" to "Alternative Rock",
        "kpop" to "K-Pop",
        "k-pop" to "K-Pop",
        "jpop" to "J-Pop",
        "j-pop" to "J-Pop",
        "synth pop" to "Synthpop",
        "synth-pop" to "Synthpop"
    )

    fun parseGenres(rawGenre: String): List<String> {
        val trimmed = rawGenre.trim()
        if (trimmed.isBlank()) return listOf("Uncategorized")

        val out = LinkedHashMap<String, String>()
        for (rawPart in trimmed.split(splitRegex)) {
            val part = rawPart.trim()
            if (part.isBlank()) continue
            val numMatch = id3NumericRegex.matchEntire(part)
            val resolved = if (numMatch != null) {
                val code = (numMatch.groupValues[1].ifBlank { numMatch.groupValues[2] }).toIntOrNull()
                if (code != null) id3v1Genres[code] ?: "Other" else part
            } else {
                val lower = part.lowercase()
                synonymMap[lower] ?: part.split(" ").joinToString(" ") { w ->
                    if (w.length <= 2 && w.all { it.isUpperCase() }) w
                    else w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                }
            }
            val key = resolved.lowercase()
            if (key != "unknown" && key != "none" && !out.containsKey(key)) {
                out[key] = resolved
            }
        }
        return if (out.isEmpty()) listOf("Uncategorized") else out.values.toList()
    }

    fun buildCanonicalGenres(tracks: List<TrackEntity>): List<CanonicalGenreBucket> {
        val map = LinkedHashMap<String, MutableList<TrackEntity>>()
        val names = HashMap<String, String>()

        for (track in tracks) {
            for (g in parseGenres(track.genre)) {
                val key = g.lowercase()
                names.putIfAbsent(key, g)
                map.getOrPut(key) { ArrayList() }.add(track)
            }
        }

        return map.entries.map { (key, list) ->
            val name = names[key] ?: key
            val collage = list.map { it.displaySleeveUri }.filter { it.isNotBlank() }.distinct().take(4)
            val artistCount = list.flatMap { ArtistMetadataParser.parseArtists(it.artist, it.featuredArtists, it.albumArtist) }
                .map { it.lowercase() }
                .distinct()
                .size
            CanonicalGenreBucket(
                name = name,
                tracks = list,
                collageArtUris = collage,
                artistCount = artistCount,
                totalPlayCount = list.sumOf { it.playCount.coerceAtLeast(0) },
                totalDurationMs = list.sumOf { it.durationMs.coerceAtLeast(0L) }
            )
        }.sortedWith(
            compareBy<CanonicalGenreBucket> { it.name == "Uncategorized" }
                .thenBy { it.name.lowercase() }
        )
    }
}
