package com.vinchord.player.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.vinchord.player.data.local.LibrarySort
import com.vinchord.player.data.local.TrackDao
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.data.local.TrackFtsQuery
import com.vinchord.player.data.local.TrackRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Paging 3 windowing & FTS4 search provider backed by Room's [androidx.paging.PagingSource]
 * for 20,000-50,000+ track libraries. Keeps only a sliding window of rows in memory
 * instead of diffing the entire library table on every emission.
 */
class LibraryPagingProvider(
    private val trackDao: TrackDao
) {
    private val defaultConfig = PagingConfig(
        pageSize = 60,
        prefetchDistance = 30,
        initialLoadSize = 120,
        enablePlaceholders = false
    )

    fun pagedTracks(sort: LibrarySort, ascending: Boolean): Flow<PagingData<TrackEntity>> =
        Pager(defaultConfig) {
            when (sort) {
                LibrarySort.TITLE -> if (ascending) trackDao.pagingSourceByTitle() else trackDao.pagingSourceByTitleDesc()
                LibrarySort.ARTIST -> if (ascending) trackDao.pagingSourceByArtist() else trackDao.pagingSourceByArtistDesc()
                LibrarySort.ALBUM -> if (ascending) trackDao.pagingSourceByAlbum() else trackDao.pagingSourceByAlbumDesc()
                LibrarySort.RECENTLY_ADDED -> if (ascending) trackDao.pagingSourceRecentlyAdded() else trackDao.pagingSourceRecentlyAddedAsc()
                LibrarySort.MOST_PLAYED -> if (ascending) trackDao.pagingSourceMostPlayed() else trackDao.pagingSourceMostPlayedAsc()
                LibrarySort.RECENTLY_PLAYED -> if (ascending) trackDao.pagingSourceRecentlyPlayed() else trackDao.pagingSourceRecentlyPlayedAsc()
                LibrarySort.DURATION -> if (ascending) trackDao.pagingSourceByDuration() else trackDao.pagingSourceByDurationDesc()
            }
        }.flow

    fun pagedTracksByTitle(): Flow<PagingData<TrackEntity>> =
        Pager(defaultConfig) { trackDao.pagingSourceByTitle() }.flow

    fun pagedTracksByArtist(): Flow<PagingData<TrackEntity>> =
        Pager(defaultConfig) { trackDao.pagingSourceByArtist() }.flow

    fun pagedTracksByAlbum(): Flow<PagingData<TrackEntity>> =
        Pager(defaultConfig) { trackDao.pagingSourceByAlbum() }.flow

    fun pagedTracksRecentlyAdded(): Flow<PagingData<TrackEntity>> =
        Pager(defaultConfig) { trackDao.pagingSourceRecentlyAdded() }.flow

    fun pagedSlimRowsByTitle(): Flow<PagingData<TrackRow>> =
        Pager(defaultConfig) { trackDao.pagingSourceSlimByTitle() }.flow

    fun searchFts(rawQuery: String, limit: Int = 300): Flow<List<TrackEntity>> {
        val fts = TrackFtsQuery.buildPrefixQuery(rawQuery)
        return if (fts.isEmpty()) {
            flowOf(emptyList())
        } else {
            trackDao.searchFts(fts, limit)
        }
    }

    fun pagedSearchFts(rawQuery: String): Flow<PagingData<TrackEntity>> {
        val fts = TrackFtsQuery.buildPrefixQuery(rawQuery)
        return if (fts.isEmpty()) {
            pagedTracksByTitle()
        } else {
            Pager(defaultConfig) { trackDao.searchFtsPaging(fts) }.flow
        }
    }
}
