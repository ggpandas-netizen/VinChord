package com.vinchord.player.library

import androidx.compose.runtime.Immutable
import com.vinchord.player.data.local.TrackEntity

enum class SmartPlaylistKind {
    RECENTLY_ADDED,
    MOST_PLAYED,
    NEVER_PLAYED,
    HI_RES_DSD,
    TOP_RATED,
    CUSTOM
}

@Immutable
data class SmartPlaylistRule(
    val minSampleRateHz: Int = 0,
    val minBitDepth: Int = 0,
    val codecFilter: String = "",
    val minRating: Int = 0,
    val minYear: Int = 0,
    val maxYear: Int = 0,
    val maxTracks: Int = 100
) {
    fun hasAnyConstraint(): Boolean =
        minSampleRateHz > 0 ||
            minBitDepth > 0 ||
            codecFilter.isNotBlank() ||
            minRating > 0 ||
            minYear > 0 ||
            maxYear > 0
}

@Immutable
data class SmartPlaylistDefinition(
    val id: String,
    val title: String,
    val subtitle: String,
    val kind: SmartPlaylistKind,
    val rule: SmartPlaylistRule = SmartPlaylistRule()
)

/**
 * Pure, deterministic smart-playlist evaluator supporting built-in audiophile views
 * (Recently Added, Most Played, Never Played, Hi-Res & DSD, Top Rated 4-5★) and
 * custom technical/metadata rule filters (sample rate, bit depth, codec, rating, year).
 */
object SmartPlaylistEngine {

    private val DSD_CODECS = setOf("DSD", "DSF", "DFF", "DSD64", "DSD128", "DSD256", "DSD512")

    fun builtInDefinitions(): List<SmartPlaylistDefinition> = listOf(
        SmartPlaylistDefinition(
            id = "smart_recently_added",
            title = "Recently Added",
            subtitle = "Newest tracks in your library",
            kind = SmartPlaylistKind.RECENTLY_ADDED
        ),
        SmartPlaylistDefinition(
            id = "smart_most_played",
            title = "Most Played",
            subtitle = "Your highest-rotation records",
            kind = SmartPlaylistKind.MOST_PLAYED
        ),
        SmartPlaylistDefinition(
            id = "smart_never_played",
            title = "Never Played",
            subtitle = "Unheard tracks waiting for a spin",
            kind = SmartPlaylistKind.NEVER_PLAYED
        ),
        SmartPlaylistDefinition(
            id = "smart_hires_dsd",
            title = "Hi-Res & DSD",
            subtitle = "24-bit, >48 kHz, or native DSD",
            kind = SmartPlaylistKind.HI_RES_DSD
        ),
        SmartPlaylistDefinition(
            id = "smart_top_rated",
            title = "Top Rated (4–5★)",
            subtitle = "Your highest-rated tracks",
            kind = SmartPlaylistKind.TOP_RATED
        )
    )

    fun isHiResOrDsd(track: TrackEntity): Boolean {
        val codecUpper = track.codec.trim().uppercase()
        val containerUpper = track.container.trim().uppercase()
        if (codecUpper in DSD_CODECS || containerUpper in DSD_CODECS) return true
        if (track.sampleRateHz > 48_000) return true
        if (track.bitDepth >= 24 && track.sampleRateHz >= 44_100) return true
        return false
    }

    fun evaluate(
        definition: SmartPlaylistDefinition,
        allTracks: List<TrackEntity>
    ): List<TrackEntity> {
        val limit = definition.rule.maxTracks.coerceIn(1, 500)
        return when (definition.kind) {
            SmartPlaylistKind.RECENTLY_ADDED -> allTracks
                .sortedByDescending { it.dateAdded }
                .take(limit)

            SmartPlaylistKind.MOST_PLAYED -> allTracks
                .filter { it.playCount > 0 }
                .sortedWith(
                    compareByDescending<TrackEntity> { it.playCount }
                        .thenByDescending { it.lastPlayedAt }
                )
                .take(limit)

            SmartPlaylistKind.NEVER_PLAYED -> allTracks
                .filter { it.playCount == 0 }
                .sortedByDescending { it.dateAdded }
                .take(limit)

            SmartPlaylistKind.HI_RES_DSD -> allTracks
                .filter(::isHiResOrDsd)
                .sortedWith(
                    compareByDescending<TrackEntity> { it.sampleRateHz }
                        .thenByDescending { it.bitDepth }
                        .thenBy { it.title.lowercase() }
                )
                .take(limit)

            SmartPlaylistKind.TOP_RATED -> allTracks
                .filter { it.rating >= 4 }
                .sortedWith(
                    compareByDescending<TrackEntity> { it.rating }
                        .thenByDescending { it.playCount }
                        .thenBy { it.title.lowercase() }
                )
                .take(limit)

            SmartPlaylistKind.CUSTOM -> evaluateRule(definition.rule, allTracks)
        }
    }

    fun evaluateRule(
        rule: SmartPlaylistRule,
        allTracks: List<TrackEntity>
    ): List<TrackEntity> {
        val codecTarget = rule.codecFilter.trim().uppercase()
        val limit = rule.maxTracks.coerceIn(1, 500)
        return allTracks.asSequence()
            .filter { track ->
                if (rule.minSampleRateHz > 0 && track.sampleRateHz < rule.minSampleRateHz) return@filter false
                if (rule.minBitDepth > 0 && track.bitDepth < rule.minBitDepth) return@filter false
                if (rule.minRating > 0 && track.rating < rule.minRating) return@filter false
                if (rule.minYear > 0 && (track.year <= 0 || track.year < rule.minYear)) return@filter false
                if (rule.maxYear > 0 && (track.year <= 0 || track.year > rule.maxYear)) return@filter false
                if (codecTarget.isNotEmpty()) {
                    val c = track.codec.trim().uppercase()
                    val ext = track.container.trim().uppercase()
                    val matchesDsd = codecTarget == "DSD" && (c in DSD_CODECS || ext in DSD_CODECS)
                    if (!matchesDsd && c != codecTarget && ext != codecTarget) return@filter false
                }
                true
            }
            .sortedWith(
                compareByDescending<TrackEntity> { it.rating }
                    .thenByDescending { it.sampleRateHz }
                    .thenBy { it.title.lowercase() }
            )
            .take(limit)
            .toList()
    }
}
