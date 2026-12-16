package com.vinchord.player.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["contentUri"], unique = true),
        Index(value = ["title"]),
        Index(value = ["artist"]),
        Index(value = ["album"]),
        Index(value = ["dateAdded"]),
        Index(value = ["lastPlayedAt"]),
        Index(value = ["isFavourite"]),
        Index(value = ["rating"])
    ]
)
@Immutable
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val contentUri: String,
    val filePath: String = "",
    val folderPath: String = "",
    val title: String,
    val alternateTitle: String = "",
    val artist: String = "Unknown Artist",
    val featuredArtists: String = "",
    val albumArtist: String = "",
    val album: String = "Unknown Album",
    val trackNumber: Int = 0,
    val discNumber: Int = 1,
    val genre: String = "",
    val year: Int = 0,
    val releaseDate: String = "",
    val language: String = "",
    val singer: String = "",
    val composer: String = "",
    val musicDirector: String = "",
    val lyricist: String = "",
    val producer: String = "",
    val durationMs: Long = 0L,
    val artworkUri: String = "",
    val customSleeveUri: String = "",
    val customLabelUri: String = "",
    val embeddedLyrics: String = "",
    val isrc: String = "",
    val musicBrainzId: String = "",
    val codec: String = "",
    val container: String = "",
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channelCount: Int = 2,
    val fileSizeBytes: Long = 0L,
    val metadataSource: String = METADATA_EMBEDDED,
    val isFavourite: Boolean = false,
    val rating: Int = 0,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val dateAdded: Long = 0L,
    val dateModified: Long = 0L
) {
    val displaySleeveUri: String
        get() = customSleeveUri.ifBlank { artworkUri }

    val displayLabelUri: String
        get() = customLabelUri.ifBlank { customSleeveUri.ifBlank { artworkUri } }

    companion object {
        const val METADATA_EMBEDDED = "EMBEDDED"
        const val METADATA_ONLINE = "ONLINE"
        const val METADATA_USER_EDITED = "USER_EDITED"
    }
}

@Entity(tableName = "playlists")
@Immutable
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val customCoverUri: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("trackId"), Index("playlistId")]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: Long,
    val position: Int
)

@Entity(tableName = "lyrics_cache")
data class LyricsEntity(
    @PrimaryKey val trackId: Long,
    val syncedLrc: String = "",
    val plainLyrics: String = "",
    val translation: String = "",
    val transliteration: String = "",
    val source: String = "",
    val syncOffsetMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "listening_events",
    indices = [Index("trackId"), Index("startedAt"), Index("sessionId")]
)
data class ListeningEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: Long,
    val trackTitle: String,
    val artist: String,
    val album: String,
    val genre: String,
    val sessionId: Long,
    val startedAt: Long,
    val elapsedMs: Long,
    val countedAsPlay: Boolean
)

@Entity(
    tableName = "listening_sessions",
    indices = [Index("startedAt")]
)
data class ListeningSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val startedAt: Long,
    val endedAt: Long,
    val totalDurationMs: Long,
    val trackCount: Int,
    val distinctTrackCount: Int
)

@Entity(tableName = "fingerprint_cache")
data class FingerprintCacheEntity(
    @PrimaryKey val trackId: Long,
    val audioHash: String,
    val matchedTitle: String = "",
    val matchedArtist: String = "",
    val matchedAlbum: String = "",
    val provider: String = "",
    val confidence: Float = 0f,
    val checkedAt: Long = System.currentTimeMillis()
)

data class ArtistSummary(
    val artist: String,
    val trackCount: Int,
    val sampleArtworkUri: String
)

data class AlbumSummary(
    val album: String,
    val artist: String,
    val trackCount: Int,
    val sampleArtworkUri: String
)

data class RankedStat(
    val label: String,
    val secondaryLabel: String,
    val playCount: Int,
    val totalMs: Long
)

data class DailyListeningPoint(
    val dayEpoch: Long,
    val totalMs: Long,
    val playCount: Int
)

@Entity(
    tableName = "artist_profiles",
    indices = [Index("musicBrainzId"), Index("wikidataId")]
)
data class ArtistProfileEntity(
    @PrimaryKey val canonicalKey: String,
    val displayName: String,
    val sortName: String = "",
    val disambiguation: String = "",
    val artistType: String = "",
    val country: String = "",
    val area: String = "",
    val beginYear: String = "",
    val endYear: String = "",
    val genresCsv: String = "",
    val aliasesCsv: String = "",
    val musicBrainzId: String = "",
    val wikidataId: String = "",
    val officialWebsite: String = "",
    val externalLinksJson: String = "",
    val shortBio: String = "",
    val fullBio: String = "",
    val bioSource: String = "",
    val bioAttribution: String = "",
    val bioRetrievedAt: Long = 0L,
    val userPortraitUri: String = "",
    val identityConfidence: String = "UNRESOLVED",
    val identitySource: String = "",
    val lastAttemptedAt: Long = 0L,
    val lastSuccessfulAt: Long = 0L,
    val consecutiveFailures: Int = 0,
    val nextRetryAfterAt: Long = 0L,
    val providerDiagnostics: String = ""
)

@Entity(tableName = "artist_artwork_records")
data class ArtistArtworkRecordEntity(
    @PrimaryKey val canonicalKey: String,
    val providerId: String = "",
    val localFileUri: String = "",
    val originalUrl: String = "",
    val sourcePageUrl: String = "",
    val licenceName: String = "",
    val licenceUrl: String = "",
    val creatorAuthor: String = "",
    val attributionText: String = "",
    val commercialUseAllowed: Boolean = false,
    val derivativeAllowed: Boolean = false,
    val redistributionAllowed: Boolean = false,
    val rightsClass: String = "BLOCKED",
    val contentHashSha256: String = "",
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val mimeType: String = "",
    val verifiedAt: Long = 0L,
    val expiresAt: Long = 0L
)

@Entity(
    tableName = "track_artist_refs",
    primaryKeys = ["trackId", "canonicalKey", "role"],
    indices = [Index("canonicalKey"), Index("trackId")]
)
data class TrackArtistCrossRef(
    val trackId: Long,
    val canonicalKey: String,
    val role: String
)

@Entity(
    tableName = "audio_identities",
    indices = [Index(value = ["fileUri"])]
)
data class AudioIdentityEntity(
    @PrimaryKey val mediaId: Long,
    val fileUri: String,
    val fileSizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
    val container: String = "UNKNOWN",
    val codec: String = "UNKNOWN",
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channelCount: Int = 0,
    val channelLayoutLabel: String = "",
    val bitrateKbps: Int = 0,
    val encodingMode: String = "UNKNOWN",
    val encodingClass: String = "UNKNOWN",
    val qualityClass: String = "UNKNOWN",
    val verificationState: String = "UNVERIFIED",
    val provenanceConfidence: String = "UNKNOWN_PROVENANCE",
    val suspiciousTranscodeFlag: Boolean = false,
    val codecSpecificNotes: String = "",
    val analysisVersion: Int = 1
)

@Fts4(contentEntity = TrackEntity::class)
@Entity(tableName = "tracks_fts")
data class TrackFtsEntity(
    val title: String,
    val artist: String,
    val album: String,
    val folderPath: String,
    val genre: String
)

@Entity(
    tableName = "track_stats",
    indices = [
        Index(value = ["lastPlayedAt"]),
        Index(value = ["isFavourite"])
    ]
)
@Immutable
data class TrackStatsEntity(
    @PrimaryKey val trackId: Long,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val isFavourite: Boolean = false
)

@Entity(tableName = "track_lyrics")
@Immutable
data class TrackLyricsEntity(
    @PrimaryKey val trackId: Long,
    val embeddedLyrics: String = ""
)

/**
 * Lightweight list projection omitting [TrackEntity.embeddedLyrics] and 20+ extended
 * credit columns for fast memory-frugal rendering of 20k-50k+ track libraries.
 */
@Immutable
data class TrackRow(
    val id: Long,
    val contentUri: String,
    val filePath: String,
    val folderPath: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUri: String,
    val customSleeveUri: String,
    val customLabelUri: String,
    val codec: String,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val isFavourite: Boolean,
    val playCount: Int,
    val lastPlayedAt: Long,
    val dateAdded: Long
) {
    val displaySleeveUri: String
        get() = customSleeveUri.ifBlank { artworkUri }
}
