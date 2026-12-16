package com.vinchord.player.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        LyricsEntity::class,
        ListeningEventEntity::class,
        ListeningSessionEntity::class,
        FingerprintCacheEntity::class,
        ArtistProfileEntity::class,
        ArtistArtworkRecordEntity::class,
        TrackArtistCrossRef::class,
        AudioIdentityEntity::class,
        EqPresetEntity::class,
        HeadphoneProfileEntity::class,
        TrackFtsEntity::class,
        TrackStatsEntity::class,
        TrackLyricsEntity::class
    ],
    version = 6,
    exportSchema = true
)
abstract class VinChordDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun trackStatsDao(): TrackStatsDao
    abstract fun trackLyricsDao(): TrackLyricsDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun analyticsDao(): AnalyticsDao
    abstract fun fingerprintDao(): FingerprintDao
    abstract fun artistProfileDao(): ArtistProfileDao
    abstract fun audioIdentityDao(): AudioIdentityDao
    abstract fun eqStudioDao(): EqStudioDao

    companion object {
        @Volatile
        private var instance: VinChordDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `artist_profiles` (
                        `canonicalKey` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `sortName` TEXT NOT NULL,
                        `disambiguation` TEXT NOT NULL,
                        `artistType` TEXT NOT NULL,
                        `country` TEXT NOT NULL,
                        `area` TEXT NOT NULL,
                        `beginYear` TEXT NOT NULL,
                        `endYear` TEXT NOT NULL,
                        `genresCsv` TEXT NOT NULL,
                        `aliasesCsv` TEXT NOT NULL,
                        `musicBrainzId` TEXT NOT NULL,
                        `wikidataId` TEXT NOT NULL,
                        `officialWebsite` TEXT NOT NULL,
                        `externalLinksJson` TEXT NOT NULL,
                        `shortBio` TEXT NOT NULL,
                        `fullBio` TEXT NOT NULL,
                        `bioSource` TEXT NOT NULL,
                        `bioAttribution` TEXT NOT NULL,
                        `bioRetrievedAt` INTEGER NOT NULL,
                        `userPortraitUri` TEXT NOT NULL,
                        `identityConfidence` TEXT NOT NULL,
                        `identitySource` TEXT NOT NULL,
                        `lastAttemptedAt` INTEGER NOT NULL,
                        `lastSuccessfulAt` INTEGER NOT NULL,
                        `consecutiveFailures` INTEGER NOT NULL,
                        `nextRetryAfterAt` INTEGER NOT NULL,
                        `providerDiagnostics` TEXT NOT NULL,
                        PRIMARY KEY(`canonicalKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_artist_profiles_musicBrainzId` ON `artist_profiles` (`musicBrainzId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_artist_profiles_wikidataId` ON `artist_profiles` (`wikidataId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `artist_artwork_records` (
                        `canonicalKey` TEXT NOT NULL,
                        `providerId` TEXT NOT NULL,
                        `localFileUri` TEXT NOT NULL,
                        `originalUrl` TEXT NOT NULL,
                        `sourcePageUrl` TEXT NOT NULL,
                        `licenceName` TEXT NOT NULL,
                        `licenceUrl` TEXT NOT NULL,
                        `creatorAuthor` TEXT NOT NULL,
                        `attributionText` TEXT NOT NULL,
                        `commercialUseAllowed` INTEGER NOT NULL,
                        `derivativeAllowed` INTEGER NOT NULL,
                        `redistributionAllowed` INTEGER NOT NULL,
                        `rightsClass` TEXT NOT NULL,
                        `contentHashSha256` TEXT NOT NULL,
                        `widthPx` INTEGER NOT NULL,
                        `heightPx` INTEGER NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `verifiedAt` INTEGER NOT NULL,
                        `expiresAt` INTEGER NOT NULL,
                        PRIMARY KEY(`canonicalKey`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_artist_refs` (
                        `trackId` INTEGER NOT NULL,
                        `canonicalKey` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        PRIMARY KEY(`trackId`, `canonicalKey`, `role`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_artist_refs_canonicalKey` ON `track_artist_refs` (`canonicalKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_artist_refs_trackId` ON `track_artist_refs` (`trackId`)")
            }
        }


        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audio_identities` (
                        `mediaId` INTEGER NOT NULL,
                        `fileUri` TEXT NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `lastModifiedMs` INTEGER NOT NULL,
                        `container` TEXT NOT NULL,
                        `codec` TEXT NOT NULL,
                        `sampleRateHz` INTEGER NOT NULL,
                        `bitDepth` INTEGER NOT NULL,
                        `channelCount` INTEGER NOT NULL,
                        `channelLayoutLabel` TEXT NOT NULL,
                        `bitrateKbps` INTEGER NOT NULL,
                        `encodingMode` TEXT NOT NULL,
                        `encodingClass` TEXT NOT NULL,
                        `qualityClass` TEXT NOT NULL,
                        `verificationState` TEXT NOT NULL,
                        `provenanceConfidence` TEXT NOT NULL,
                        `suspiciousTranscodeFlag` INTEGER NOT NULL,
                        `codecSpecificNotes` TEXT NOT NULL,
                        `analysisVersion` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_audio_identities_fileUri` ON `audio_identities` (`fileUri`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `eq_presets` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `createdAtIso` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `modeWire` TEXT NOT NULL,
                        `preampDb` REAL NOT NULL,
                        `bassDb` REAL NOT NULL,
                        `trebleDb` REAL NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `headphoneManufacturer` TEXT NOT NULL,
                        `headphoneModel` TEXT NOT NULL,
                        `targetCurve` TEXT NOT NULL,
                        `sourceFormat` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `attribution` TEXT NOT NULL,
                        `isFavourite` INTEGER NOT NULL,
                        `isFactory` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_eq_presets_category` ON `eq_presets` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_eq_presets_isFavourite` ON `eq_presets` (`isFavourite`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `headphone_profiles` (
                        `id` TEXT NOT NULL,
                        `manufacturer` TEXT NOT NULL,
                        `model` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `defaultPresetId` TEXT NOT NULL,
                        `boundRouteKind` TEXT NOT NULL,
                        `boundDeviceId` TEXT NOT NULL,
                        `boundDeviceLabel` TEXT NOT NULL,
                        `autoSwitchEnabled` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_headphone_profiles_boundDeviceId` ON `headphone_profiles` (`boundDeviceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_headphone_profiles_boundRouteKind` ON `headphone_profiles` (`boundRouteKind`)")
            }
        }


        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_dateAdded` ON `tracks` (`dateAdded`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_lastPlayedAt` ON `tracks` (`lastPlayedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_isFavourite` ON `tracks` (`isFavourite`)")

                db.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS `tracks_fts` USING FTS4(
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `folderPath` TEXT NOT NULL,
                        `genre` TEXT NOT NULL,
                        content=`tracks`
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tracks_fts_BEFORE_UPDATE BEFORE UPDATE ON `tracks` BEGIN DELETE FROM `tracks_fts` WHERE `docid`=OLD.`rowid`; END"
                )
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tracks_fts_BEFORE_DELETE BEFORE DELETE ON `tracks` BEGIN DELETE FROM `tracks_fts` WHERE `docid`=OLD.`rowid`; END"
                )
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tracks_fts_AFTER_UPDATE AFTER UPDATE ON `tracks` BEGIN INSERT INTO `tracks_fts`(`docid`, `title`, `artist`, `album`, `folderPath`, `genre`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`artist`, NEW.`album`, NEW.`folderPath`, NEW.`genre`); END"
                )
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tracks_fts_AFTER_INSERT AFTER INSERT ON `tracks` BEGIN INSERT INTO `tracks_fts`(`docid`, `title`, `artist`, `album`, `folderPath`, `genre`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`artist`, NEW.`album`, NEW.`folderPath`, NEW.`genre`); END"
                )
                db.execSQL("INSERT INTO `tracks_fts`(`tracks_fts`) VALUES('rebuild')")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_stats` (
                        `trackId` INTEGER NOT NULL,
                        `playCount` INTEGER NOT NULL,
                        `lastPlayedAt` INTEGER NOT NULL,
                        `isFavourite` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_stats_lastPlayedAt` ON `track_stats` (`lastPlayedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_stats_isFavourite` ON `track_stats` (`isFavourite`)")
                db.execSQL(
                    "INSERT OR REPLACE INTO `track_stats` (`trackId`, `playCount`, `lastPlayedAt`, `isFavourite`) SELECT `id`, `playCount`, `lastPlayedAt`, `isFavourite` FROM `tracks` WHERE `id` >= 0"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_lyrics` (
                        `trackId` INTEGER NOT NULL,
                        `embeddedLyrics` TEXT NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT OR REPLACE INTO `track_lyrics` (`trackId`, `embeddedLyrics`) SELECT `id`, `embeddedLyrics` FROM `tracks` WHERE `id` >= 0 AND `embeddedLyrics` != ''"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tracks` ADD COLUMN `rating` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_rating` ON `tracks` (`rating`)")
            }
        }

        fun getInstance(context: Context): VinChordDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    VinChordDatabase::class.java,
                    "vinchord.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addCallback(object : Callback() {
                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            runCatching {
                                db.execSQL("PRAGMA synchronous = NORMAL")
                                db.execSQL("PRAGMA temp_store = MEMORY")
                                db.execSQL("PRAGMA cache_size = -8000")
                            }
                        }
                    })
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
