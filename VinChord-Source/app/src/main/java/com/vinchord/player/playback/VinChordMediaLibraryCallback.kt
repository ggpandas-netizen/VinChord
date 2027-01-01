package com.vinchord.player.playback

import android.net.Uri
import android.content.Intent
import android.os.Build
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.vinchord.player.data.local.PreferencesRepository
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.data.local.VinChordDatabase
import com.vinchord.player.library.CueUriCodec
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Media3 MediaLibrarySession.Callback powering Android Auto, Google Assistant voice search,
 * and external MediaBrowser clients with zero UI-thread database reads.
 */
@OptIn(UnstableApi::class)
class VinChordMediaLibraryCallback(
    private val database: VinChordDatabase,
    private val preferencesRepository: PreferencesRepository,
    private val scope: CoroutineScope,
    private val onPauseAllDecks: () -> Unit = {},
    private val activePlayerProvider: () -> androidx.media3.common.Player? = { null }
) : MediaLibraryService.MediaLibrarySession.Callback {

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo
    ): MediaSession.ConnectionResult {
        // Explicitly grant full playback, skip, and seek commands to Bluetooth AVRCP,
        // Wear OS smartwatches, Android Auto, and system media controllers.
        val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
            .buildUpon()
            .add(androidx.media3.common.Player.COMMAND_PLAY_PAUSE)
            .add(androidx.media3.common.Player.COMMAND_STOP)
            .add(androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT)
            .add(androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .add(androidx.media3.common.Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS)
            .setAvailablePlayerCommands(playerCommands)
            .build()
    }

    override fun onMediaButtonEvent(
        session: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        intent: Intent
    ): Boolean {
        if (intent.action != Intent.ACTION_MEDIA_BUTTON) {
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }
        val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        }
        if (keyEvent == null || keyEvent.action != KeyEvent.ACTION_DOWN || keyEvent.repeatCount > 0) {
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }
        val p = activePlayerProvider() ?: session.player
        return when (keyEvent.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> {
                if (p.isPlaying || p.playWhenReady) {
                    onPauseAllDecks()
                    p.pause()
                } else {
                    p.play()
                }
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                p.play()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                onPauseAllDecks()
                p.pause()
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                if (p.hasNextMediaItem()) {
                    p.seekToNextMediaItem()
                } else {
                    p.seekToNext()
                }
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                if (p.hasPreviousMediaItem()) {
                    p.seekToPreviousMediaItem()
                } else {
                    p.seekTo(0L)
                }
                true
            }
            else -> super.onMediaButtonEvent(session, controllerInfo, intent)
        }
    }

    companion object {
        const val ROOT_ID = "vinchord_root"
        const val NODE_RECENT = "vinchord_recent"
        const val NODE_FAVOURITES = "vinchord_favourites"
        const val NODE_ALBUMS = "vinchord_albums"
        const val NODE_ARTISTS = "vinchord_artists"
        const val NODE_PLAYLISTS = "vinchord_playlists"
        const val NODE_ALL_SONGS = "vinchord_all_songs"
        const val PREFIX_ALBUM = "album:"
        const val PREFIX_ARTIST = "artist:"
        const val PREFIX_PLAYLIST = "playlist:"
        const val PREFIX_TRACK = "track:"
    }

    private fun browsableItem(
        mediaId: String,
        title: String,
        subtitle: String? = null,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        artworkUri: String = ""
    ): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
            .apply {
                if (artworkUri.isNotBlank()) setArtworkUri(Uri.parse(artworkUri))
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(meta)
            .build()
    }

    private fun playableItem(track: TrackEntity): MediaItem {
        val artUri = track.displaySleeveUri
        val meta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setAlbumArtist(track.albumArtist.ifBlank { track.artist })
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .apply {
                if (track.durationMs > 0L) setDurationMs(track.durationMs)
                if (track.trackNumber > 0) setTrackNumber(track.trackNumber)
                if (track.genre.isNotBlank()) setGenre(track.genre)
                if (artUri.isNotBlank()) setArtworkUri(Uri.parse(artUri))
            }
            .build()
        val cueClip = CueUriCodec.parse(track.contentUri)
        val builder = MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(Uri.parse(cueClip?.baseUri ?: track.contentUri))
            .setMediaMetadata(meta)
        if (cueClip != null) {
            val cb = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(cueClip.startMs)
            if (cueClip.endMs > cueClip.startMs) cb.setEndPositionMs(cueClip.endMs)
            builder.setClippingConfiguration(cb.build())
        }
        return builder.build()
    }

    override fun onGetLibraryRoot(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val future = SettableFuture.create<LibraryResult<MediaItem>>()
        future.set(LibraryResult.ofItem(browsableItem(ROOT_ID, "VinChord"), params))
        return future
    }

    override fun onGetChildren(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        scope.launch(Dispatchers.IO) {
            val items: List<MediaItem> = runCatching {
                val trackDao = database.trackDao()
                val playlistDao = database.playlistDao()
                when {
                    parentId == ROOT_ID -> listOf(
                        browsableItem(NODE_RECENT, "Recently Played", mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                        browsableItem(NODE_FAVOURITES, "Favourites", mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                        browsableItem(NODE_ALBUMS, "Albums", mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
                        browsableItem(NODE_ARTISTS, "Artists", mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
                        browsableItem(NODE_PLAYLISTS, "Playlists", mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                        browsableItem(NODE_ALL_SONGS, "All Songs", mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    )
                    parentId == NODE_RECENT -> {
                        trackDao.getAllSnapshot()
                            .filter { it.lastPlayedAt > 0L }
                            .sortedByDescending { it.lastPlayedAt }
                            .take(50)
                            .map { playableItem(it) }
                    }
                    parentId == NODE_FAVOURITES -> {
                        trackDao.getAllSnapshot()
                            .filter { it.isFavourite }
                            .sortedBy { it.title.lowercase() }
                            .map { playableItem(it) }
                    }
                    parentId == NODE_ALBUMS -> {
                        trackDao.getAllSnapshot()
                            .groupBy { it.album.ifBlank { "Unknown Album" } }
                            .entries
                            .sortedBy { it.key.lowercase() }
                            .map { (album, list) ->
                                val first = list.first()
                                browsableItem(
                                    mediaId = "$PREFIX_ALBUM$album",
                                    title = album,
                                    subtitle = "${first.albumArtist.ifBlank { first.artist }} · ${list.size} tracks",
                                    mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                    artworkUri = first.displaySleeveUri
                                )
                            }
                    }
                    parentId == NODE_ARTISTS -> {
                        trackDao.getAllSnapshot()
                            .groupBy { it.artist.ifBlank { "Unknown Artist" } }
                            .entries
                            .sortedBy { it.key.lowercase() }
                            .map { (artist, list) ->
                                browsableItem(
                                    mediaId = "$PREFIX_ARTIST$artist",
                                    title = artist,
                                    subtitle = "${list.size} tracks",
                                    mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                                    artworkUri = list.first().displaySleeveUri
                                )
                            }
                    }
                    parentId == NODE_PLAYLISTS -> {
                        playlistDao.observePlaylists().first().map { pl ->
                            browsableItem(
                                mediaId = "$PREFIX_PLAYLIST${pl.id}",
                                title = pl.name,
                                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                artworkUri = pl.customCoverUri
                            )
                        }
                    }
                    parentId == NODE_ALL_SONGS -> {
                        trackDao.getAllSnapshot()
                            .sortedBy { it.title.lowercase() }
                            .map { playableItem(it) }
                    }
                    parentId.startsWith(PREFIX_ALBUM) -> {
                        val albumName = parentId.removePrefix(PREFIX_ALBUM)
                        trackDao.getAllSnapshot()
                            .filter { it.album.ifBlank { "Unknown Album" } == albumName }
                            .sortedWith(compareBy<TrackEntity> { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title })
                            .map { playableItem(it) }
                    }
                    parentId.startsWith(PREFIX_ARTIST) -> {
                        val artistName = parentId.removePrefix(PREFIX_ARTIST)
                        trackDao.getAllSnapshot()
                            .filter { it.artist.ifBlank { "Unknown Artist" } == artistName }
                            .sortedWith(compareBy<TrackEntity> { it.album }.thenBy { it.trackNumber }.thenBy { it.title })
                            .map { playableItem(it) }
                    }
                    parentId.startsWith(PREFIX_PLAYLIST) -> {
                        val plId = parentId.removePrefix(PREFIX_PLAYLIST).toLongOrNull() ?: -1L
                        if (plId > 0L) playlistDao.getTracksForPlaylist(plId).map { playableItem(it) }
                        else emptyList()
                    }
                    else -> emptyList()
                }
            }.getOrDefault(emptyList())

            val safePageSize = pageSize.coerceAtLeast(1)
            val fromIdx = (page * safePageSize).coerceAtMost(items.size)
            val toIdx = (fromIdx + safePageSize).coerceAtMost(items.size)
            future.set(LibraryResult.ofItemList(ImmutableList.copyOf(items.subList(fromIdx, toIdx)), params))
        }
        return future
    }

    override fun onGetItem(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val future = SettableFuture.create<LibraryResult<MediaItem>>()
        scope.launch(Dispatchers.IO) {
            val id = mediaId.removePrefix(PREFIX_TRACK).toLongOrNull()
            val track = if (id != null) database.trackDao().getById(id) else null
            if (track != null) {
                future.set(LibraryResult.ofItem(playableItem(track), null))
            } else {
                future.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            }
        }
        return future
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<List<MediaItem>> {
        val future = SettableFuture.create<List<MediaItem>>()
        scope.launch(Dispatchers.IO) {
            val resolved = mediaItems.map { item ->
                if (item.localConfiguration != null) {
                    item
                } else {
                    val id = item.mediaId.removePrefix(PREFIX_TRACK).toLongOrNull()
                    val track = if (id != null) database.trackDao().getById(id) else null
                    if (track != null) playableItem(track) else item
                }
            }
            future.set(resolved)
        }
        return future
    }

    override fun onSearch(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<Void>> {
        val future = SettableFuture.create<LibraryResult<Void>>()
        scope.launch(Dispatchers.IO) {
            val q = query.trim().lowercase()
            val count = if (q.isEmpty()) 0 else {
                database.trackDao().getAllSnapshot().count {
                    it.title.lowercase().contains(q) ||
                        it.artist.lowercase().contains(q) ||
                        it.album.lowercase().contains(q)
                }
            }
            session.notifySearchResultChanged(browser, query, count, params)
            future.set(LibraryResult.ofVoid(params))
        }
        return future
    }

    override fun onGetSearchResult(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        scope.launch(Dispatchers.IO) {
            val q = query.trim().lowercase()
            val matches = if (q.isEmpty()) emptyList() else {
                database.trackDao().getAllSnapshot()
                    .filter {
                        it.title.lowercase().contains(q) ||
                            it.artist.lowercase().contains(q) ||
                            it.album.lowercase().contains(q)
                    }
                    .take(100)
                    .map { playableItem(it) }
            }
            val safePageSize = pageSize.coerceAtLeast(1)
            val fromIdx = (page * safePageSize).coerceAtMost(matches.size)
            val toIdx = (fromIdx + safePageSize).coerceAtMost(matches.size)
            future.set(LibraryResult.ofItemList(ImmutableList.copyOf(matches.subList(fromIdx, toIdx)), params))
        }
        return future
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val settings = preferencesRepository.settingsFlow.first()
                val trackDao = database.trackDao()
                val lastTrack = if (settings.lastTrackId > 0L) trackDao.getById(settings.lastTrackId) else null
                val all = trackDao.getAllSnapshot()
                if (all.isEmpty()) {
                    MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
                } else {
                    val startIdx = if (lastTrack != null) {
                        all.indexOfFirst { it.id == lastTrack.id }.coerceAtLeast(0)
                    } else 0
                    val startPos = settings.lastPositionMs.coerceAtLeast(0L)
                    MediaSession.MediaItemsWithStartPosition(all.map { playableItem(it) }, startIdx, startPos)
                }
            }.getOrElse {
                MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
            }
            future.set(result)
        }
        return future
    }
}
