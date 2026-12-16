package com.vinchord.player.data.local

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY title COLLATE NOCASE ASC")
    fun observeAllByTitle(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY artist COLLATE NOCASE ASC, title COLLATE NOCASE ASC")
    fun observeAllByArtist(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY album COLLATE NOCASE ASC, trackNumber ASC, title COLLATE NOCASE ASC")
    fun observeAllByAlbum(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY dateAdded DESC")
    fun observeRecentlyAdded(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC")
    fun observeRecentlyPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isFavourite = 1 ORDER BY title COLLATE NOCASE ASC")
    fun observeFavourites(): Flow<List<TrackEntity>>

    @Query("SELECT artist, COUNT(*) AS trackCount, MAX(COALESCE(NULLIF(customSleeveUri, ''), artworkUri)) AS sampleArtworkUri FROM tracks WHERE id >= 0 GROUP BY artist ORDER BY artist COLLATE NOCASE ASC")
    fun observeArtists(): Flow<List<ArtistSummary>>

    @Query("SELECT album, artist, COUNT(*) AS trackCount, MAX(COALESCE(NULLIF(customSleeveUri, ''), artworkUri)) AS sampleArtworkUri FROM tracks WHERE id >= 0 GROUP BY album ORDER BY album COLLATE NOCASE ASC")
    fun observeAlbums(): Flow<List<AlbumSummary>>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks WHERE contentUri = :uri LIMIT 1")
    suspend fun getByContentUri(uri: String): TrackEntity?

    @Query("SELECT * FROM tracks")
    suspend fun getAllSnapshot(): List<TrackEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrack(track: TrackEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTracks(tracks: List<TrackEntity>)

    @Update
    suspend fun updateTrack(track: TrackEntity)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE tracks SET isFavourite = :favourite WHERE id = :trackId")
    suspend fun setFavourite(trackId: Long, favourite: Boolean)

    @Query("UPDATE tracks SET rating = :rating WHERE id = :trackId")
    suspend fun setRating(trackId: Long, rating: Int)

    @Query("UPDATE tracks SET customSleeveUri = :sleeveUri, customLabelUri = :labelUri WHERE id = :trackId")
    suspend fun updateCustomArtwork(trackId: Long, sleeveUri: String, labelUri: String)

    @Query("UPDATE tracks SET playCount = playCount + 1, lastPlayedAt = :playedAt WHERE id = :trackId")
    suspend fun incrementPlayCount(trackId: Long, playedAt: Long)

    @Query("UPDATE tracks SET lastPlayedAt = :playedAt WHERE id = :trackId")
    suspend fun touchLastPlayed(trackId: Long, playedAt: Long)

    @Query("UPDATE tracks SET embeddedLyrics = :lyrics WHERE id = :trackId")
    suspend fun updateEmbeddedLyrics(trackId: Long, lyrics: String)

    @Query("UPDATE tracks SET playCount = 0, lastPlayedAt = 0")
    suspend fun resetPlayCounts()

    @Query("SELECT COUNT(*) FROM tracks WHERE id >= 0")
    fun observeTrackCount(): Flow<Int>

    @Query(
        """
        SELECT id, contentUri, filePath, folderPath, title, artist, album, durationMs,
               artworkUri, customSleeveUri, customLabelUri, codec, sampleRateHz, bitDepth,
               isFavourite, playCount, lastPlayedAt, dateAdded
        FROM tracks
        WHERE id >= 0
        ORDER BY title COLLATE NOCASE ASC
        """
    )
    fun observeSlimRowsByTitle(): Flow<List<TrackRow>>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY title COLLATE NOCASE ASC")
    fun pagingSourceByTitle(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY title COLLATE NOCASE DESC")
    fun pagingSourceByTitleDesc(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY artist COLLATE NOCASE ASC, title COLLATE NOCASE ASC")
    fun pagingSourceByArtist(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY artist COLLATE NOCASE DESC, title COLLATE NOCASE DESC")
    fun pagingSourceByArtistDesc(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY album COLLATE NOCASE ASC, trackNumber ASC, title COLLATE NOCASE ASC")
    fun pagingSourceByAlbum(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY album COLLATE NOCASE DESC, trackNumber DESC, title COLLATE NOCASE DESC")
    fun pagingSourceByAlbumDesc(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY dateAdded DESC")
    fun pagingSourceRecentlyAdded(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY dateAdded ASC")
    fun pagingSourceRecentlyAddedAsc(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY playCount DESC, lastPlayedAt DESC")
    fun pagingSourceMostPlayed(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY playCount ASC, lastPlayedAt ASC")
    fun pagingSourceMostPlayedAsc(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY lastPlayedAt DESC")
    fun pagingSourceRecentlyPlayed(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY lastPlayedAt ASC")
    fun pagingSourceRecentlyPlayedAsc(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY durationMs ASC")
    fun pagingSourceByDuration(): PagingSource<Int, TrackEntity>

    @Query("SELECT * FROM tracks WHERE id >= 0 ORDER BY durationMs DESC")
    fun pagingSourceByDurationDesc(): PagingSource<Int, TrackEntity>

    @Query(
        """
        SELECT id, contentUri, filePath, folderPath, title, artist, album, durationMs,
               artworkUri, customSleeveUri, customLabelUri, codec, sampleRateHz, bitDepth,
               isFavourite, playCount, lastPlayedAt, dateAdded
        FROM tracks
        WHERE id >= 0
        ORDER BY title COLLATE NOCASE ASC
        """
    )
    fun pagingSourceSlimByTitle(): PagingSource<Int, TrackRow>

    @Query(
        """
        SELECT tracks.* FROM tracks
        JOIN tracks_fts ON tracks.id = tracks_fts.rowid
        WHERE tracks.id >= 0 AND tracks_fts MATCH :ftsQuery
        ORDER BY tracks.title COLLATE NOCASE ASC
        LIMIT :limit
        """
    )
    fun searchFts(ftsQuery: String, limit: Int = 250): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT tracks.* FROM tracks
        JOIN tracks_fts ON tracks.id = tracks_fts.rowid
        WHERE tracks.id >= 0 AND tracks_fts MATCH :ftsQuery
        ORDER BY tracks.title COLLATE NOCASE ASC
        """
    )
    fun searchFtsPaging(ftsQuery: String): PagingSource<Int, TrackEntity>
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON t.id = pt.trackId
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.position ASC
        """
    )
    fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON t.id = pt.trackId
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.position ASC
        """
    )
    suspend fun getTracksForPlaylist(playlistId: Long): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM playlist_tracks WHERE playlistId = :playlistId")
    fun observeTrackCount(playlistId: Long): Flow<Int>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun getMaxPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long)

    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun updateTrackPosition(playlistId: Long, trackId: Long, position: Int)
}

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics_cache WHERE trackId = :trackId LIMIT 1")
    suspend fun getForTrack(trackId: Long): LyricsEntity?

    @Query("SELECT * FROM lyrics_cache WHERE trackId = :trackId LIMIT 1")
    fun observeForTrack(trackId: Long): Flow<LyricsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(lyrics: LyricsEntity)

    @Query("UPDATE lyrics_cache SET syncOffsetMs = :offsetMs WHERE trackId = :trackId")
    suspend fun updateSyncOffset(trackId: Long, offsetMs: Long)

    @Query("DELETE FROM lyrics_cache WHERE trackId = :trackId")
    suspend fun deleteForTrack(trackId: Long)

    @Query("DELETE FROM lyrics_cache WHERE source NOT LIKE 'Selected:%' AND source != 'Imported' AND source != 'Imported File'")
    suspend fun clearOnlineCache()

    @Query("DELETE FROM lyrics_cache")
    suspend fun clearAll()
}

@Dao
interface AnalyticsDao {
    @Insert
    suspend fun insertEvent(event: ListeningEventEntity): Long

    @Insert
    suspend fun insertSession(session: ListeningSessionEntity): Long

    @Update
    suspend fun updateSession(session: ListeningSessionEntity)

    @Query("SELECT * FROM listening_sessions ORDER BY endedAt DESC LIMIT 1")
    suspend fun getLatestSession(): ListeningSessionEntity?

    @Query("SELECT * FROM listening_sessions ORDER BY startedAt DESC LIMIT 30")
    fun observeRecentSessions(): Flow<List<ListeningSessionEntity>>

    @Query("SELECT * FROM listening_events ORDER BY startedAt DESC LIMIT 100")
    fun observeRecentEvents(): Flow<List<ListeningEventEntity>>

    @Query("SELECT COALESCE(SUM(elapsedMs), 0) FROM listening_events")
    fun observeTotalListeningMs(): Flow<Long>

    @Query("SELECT COUNT(*) FROM listening_events WHERE countedAsPlay = 1")
    fun observeTotalPlays(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT trackId) FROM listening_events WHERE countedAsPlay = 1")
    fun observeUniqueSongsCount(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT artist) FROM listening_events WHERE countedAsPlay = 1 AND artist != ''")
    fun observeUniqueArtistsCount(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT album) FROM listening_events WHERE countedAsPlay = 1 AND album != ''")
    fun observeUniqueAlbumsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM listening_sessions")
    fun observeSessionCount(): Flow<Int>

    @Query("SELECT COALESCE(MAX(totalDurationMs), 0) FROM listening_sessions")
    fun observeLongestSessionMs(): Flow<Long>

    @Query("SELECT COALESCE(MAX(distinctTrackCount), 0) FROM listening_sessions")
    fun observeMaxDistinctInSession(): Flow<Int>

    @Query(
        """
        SELECT trackTitle AS label, artist AS secondaryLabel,
               SUM(CASE WHEN countedAsPlay = 1 THEN 1 ELSE 0 END) AS playCount,
               SUM(elapsedMs) AS totalMs
        FROM listening_events
        WHERE countedAsPlay = 1
        GROUP BY trackId
        ORDER BY playCount DESC, totalMs DESC
        LIMIT 10
        """
    )
    fun observeTopTracks(): Flow<List<RankedStat>>

    @Query(
        """
        SELECT artist AS label, '' AS secondaryLabel,
               SUM(CASE WHEN countedAsPlay = 1 THEN 1 ELSE 0 END) AS playCount,
               SUM(elapsedMs) AS totalMs
        FROM listening_events
        WHERE countedAsPlay = 1 AND artist != ''
        GROUP BY artist
        ORDER BY playCount DESC, totalMs DESC
        LIMIT 10
        """
    )
    fun observeTopArtists(): Flow<List<RankedStat>>

    @Query(
        """
        SELECT album AS label, artist AS secondaryLabel,
               SUM(CASE WHEN countedAsPlay = 1 THEN 1 ELSE 0 END) AS playCount,
               SUM(elapsedMs) AS totalMs
        FROM listening_events
        WHERE countedAsPlay = 1 AND album != ''
        GROUP BY album
        ORDER BY playCount DESC, totalMs DESC
        LIMIT 10
        """
    )
    fun observeTopAlbums(): Flow<List<RankedStat>>

    @Query(
        """
        SELECT (startedAt / 86400000) AS dayEpoch,
               SUM(elapsedMs) AS totalMs,
               SUM(CASE WHEN countedAsPlay = 1 THEN 1 ELSE 0 END) AS playCount
        FROM listening_events
        WHERE startedAt >= :sinceEpochMs
        GROUP BY dayEpoch
        ORDER BY dayEpoch ASC
        """
    )
    fun observeDailyActivity(sinceEpochMs: Long): Flow<List<DailyListeningPoint>>

    @Query("SELECT DISTINCT trackId FROM listening_events WHERE sessionId = :sessionId AND countedAsPlay = 1")
    suspend fun getDistinctTrackIdsInSession(sessionId: Long): List<Long>

    @Query("SELECT * FROM listening_events ORDER BY startedAt DESC")
    suspend fun getAllEventsSnapshot(): List<ListeningEventEntity>

    @Query("DELETE FROM listening_events")
    suspend fun clearEvents()

    @Query("DELETE FROM listening_sessions")
    suspend fun clearSessions()
}

@Dao
interface FingerprintDao {
    @Query("SELECT * FROM fingerprint_cache WHERE trackId = :trackId LIMIT 1")
    suspend fun getForTrack(trackId: Long): FingerprintCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: FingerprintCacheEntity)

    @Query("DELETE FROM fingerprint_cache")
    suspend fun clearAll()
}

@Dao
interface ArtistProfileDao {
    @Query("SELECT * FROM artist_profiles")
    fun observeAllProfiles(): Flow<List<ArtistProfileEntity>>

    @Query("SELECT * FROM artist_artwork_records")
    fun observeAllArtworkRecords(): Flow<List<ArtistArtworkRecordEntity>>

    @Query("SELECT * FROM artist_profiles WHERE canonicalKey = :key LIMIT 1")
    suspend fun getProfile(key: String): ArtistProfileEntity?

    @Query("SELECT * FROM artist_profiles WHERE musicBrainzId = :mbid LIMIT 1")
    suspend fun getProfileByMbid(mbid: String): ArtistProfileEntity?

    @Query("SELECT * FROM artist_artwork_records WHERE canonicalKey = :key LIMIT 1")
    suspend fun getArtworkRecord(key: String): ArtistArtworkRecordEntity?

    @Query("SELECT * FROM artist_profiles")
    suspend fun getAllProfilesSnapshot(): List<ArtistProfileEntity>

    @Query("SELECT * FROM artist_artwork_records")
    suspend fun getAllArtworkRecordsSnapshot(): List<ArtistArtworkRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: ArtistProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtworkRecord(record: ArtistArtworkRecordEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrackArtistRefs(refs: List<TrackArtistCrossRef>)

    @Query("DELETE FROM artist_artwork_records WHERE canonicalKey = :key")
    suspend fun deleteArtworkRecord(key: String)
}

@Dao
interface AudioIdentityDao {
    @Query("SELECT * FROM audio_identities")
    fun observeAll(): Flow<List<AudioIdentityEntity>>

    @Query("SELECT * FROM audio_identities")
    suspend fun getAllSnapshot(): List<AudioIdentityEntity>

    @Query("SELECT * FROM audio_identities WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getByMediaId(mediaId: Long): AudioIdentityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AudioIdentityEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AudioIdentityEntity>)

    @Query("DELETE FROM audio_identities WHERE mediaId = :mediaId")
    suspend fun deleteByMediaId(mediaId: Long)
}

@Dao
interface TrackStatsDao {
    @Query("SELECT * FROM track_stats WHERE trackId = :trackId LIMIT 1")
    suspend fun getForTrack(trackId: Long): TrackStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stats: TrackStatsEntity)

    @Query("UPDATE track_stats SET playCount = playCount + 1, lastPlayedAt = :playedAt WHERE trackId = :trackId")
    suspend fun incrementPlayCount(trackId: Long, playedAt: Long)

    @Query("UPDATE track_stats SET isFavourite = :favourite WHERE trackId = :trackId")
    suspend fun setFavourite(trackId: Long, favourite: Boolean)

    @Query("DELETE FROM track_stats WHERE trackId IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}

@Dao
interface TrackLyricsDao {
    @Query("SELECT embeddedLyrics FROM track_lyrics WHERE trackId = :trackId LIMIT 1")
    suspend fun getEmbeddedLyrics(trackId: Long): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: TrackLyricsEntity)

    @Query("DELETE FROM track_lyrics WHERE trackId = :trackId")
    suspend fun deleteForTrack(trackId: Long)
}
