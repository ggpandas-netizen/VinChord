package com.vinchord.player.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.vinchord.player.data.local.TrackEntity

/**
 * Unified facade for VinChord Cloud Music Services:
 *  - OpenSubsonic / Navidrome (Gonic, Airsonic, Subsonic, Ampache, Funkwhale)
 *  - Jellyfin
 *  - WebDAV (Nextcloud, Synology/QNAP NAS, Koofr, pCloud, InfiniCloud)
 */
class CloudMusicManager(context: Context) {

    private val appContext = context.applicationContext
    @Volatile
    private var cachedServers: List<CloudServerConfig> = emptyList()

    fun updateConfiguredServers(servers: List<CloudServerConfig>) {
        cachedServers = servers
    }

    /**
     * Resolves required HTTP request headers (such as WebDAV Basic Auth) for a stream URL
     * so Media3's HttpDataSource can stream & seek authenticated WebDAV files cleanly.
     */
    fun resolveAuthHeadersForUrl(url: String): Map<String, String> {
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return emptyMap()
        }
        val matched = cachedServers.firstOrNull { srv ->
            srv.enabled &&
                srv.type == CloudProviderType.WEBDAV &&
                url.startsWith(srv.normalizedBaseUrl(), ignoreCase = true)
        } ?: return emptyMap()
        if (matched.username.isBlank() && matched.password.isBlank()) return emptyMap()
        return mapOf("Authorization" to WebDavClient.buildBasicAuthHeader(matched.username, matched.password))
    }

    fun effectiveMaxBitrateKbps(cellularQuality: CloudCellularQuality): Int {
        if (cellularQuality == CloudCellularQuality.LOSSLESS) return 0
        return if (isOnCellularNetwork()) cellularQuality.maxBitrateKbps else 0
    }

    private fun isOnCellularNetwork(): Boolean {
        val cm = runCatching {
            appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull() ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    suspend fun testConnection(server: CloudServerConfig): CloudConnectionResult = when (server.type) {
        CloudProviderType.SUBSONIC -> SubsonicClient.ping(server)
        CloudProviderType.JELLYFIN -> JellyfinClient.ping(server)
        CloudProviderType.WEBDAV -> WebDavClient.ping(server)
    }

    suspend fun loadAllSongs(
        server: CloudServerConfig,
        cellularQuality: CloudCellularQuality,
        offset: Int = 0,
        limit: Int = 500
    ): Result<List<TrackEntity>> {
        val maxBr = effectiveMaxBitrateKbps(cellularQuality)
        return when (server.type) {
            CloudProviderType.SUBSONIC -> SubsonicClient.getAllSongs(server, maxBr, offset = offset, size = limit)
            CloudProviderType.JELLYFIN -> JellyfinClient.getAllSongs(server, maxBr, offset = offset, limit = limit)
            CloudProviderType.WEBDAV -> WebDavClient.listFolder(server, server.normalizedBaseUrl()).map { it.tracks }
        }
    }

    suspend fun loadAlbums(
        server: CloudServerConfig,
        offset: Int = 0,
        size: Int = 500
    ): Result<List<CloudAlbum>> = when (server.type) {
        CloudProviderType.SUBSONIC -> SubsonicClient.getAlbums(
            server = server,
            type = "alphabeticalByName",
            size = size,
            offset = offset
        )
        CloudProviderType.JELLYFIN -> JellyfinClient.getAlbums(server, offset = offset, limit = size)
        CloudProviderType.WEBDAV -> Result.success(emptyList())
    }

    suspend fun loadArtists(server: CloudServerConfig): Result<List<CloudArtist>> = when (server.type) {
        CloudProviderType.SUBSONIC -> SubsonicClient.getArtists(server)
        CloudProviderType.JELLYFIN -> JellyfinClient.getArtists(server)
        CloudProviderType.WEBDAV -> Result.success(emptyList())
    }

    suspend fun loadArtistAlbums(server: CloudServerConfig, artistId: String): Result<List<CloudAlbum>> = when (server.type) {
        CloudProviderType.SUBSONIC -> SubsonicClient.getArtistAlbums(server, artistId)
        CloudProviderType.JELLYFIN -> JellyfinClient.getArtistAlbums(server, artistId)
        CloudProviderType.WEBDAV -> Result.success(emptyList())
    }

    suspend fun loadAlbumTracks(
        server: CloudServerConfig,
        albumId: String,
        cellularQuality: CloudCellularQuality
    ): Result<List<TrackEntity>> {
        val maxBr = effectiveMaxBitrateKbps(cellularQuality)
        return when (server.type) {
            CloudProviderType.SUBSONIC -> SubsonicClient.getAlbumTracks(server, albumId, maxBr)
            CloudProviderType.JELLYFIN -> JellyfinClient.getAlbumTracks(server, albumId, maxBr)
            CloudProviderType.WEBDAV -> Result.success(emptyList())
        }
    }

    suspend fun loadPlaylists(server: CloudServerConfig): Result<List<CloudPlaylist>> = when (server.type) {
        CloudProviderType.SUBSONIC -> SubsonicClient.getPlaylists(server)
        CloudProviderType.JELLYFIN -> JellyfinClient.getPlaylists(server)
        CloudProviderType.WEBDAV -> Result.success(emptyList())
    }

    suspend fun loadPlaylistTracks(
        server: CloudServerConfig,
        playlistId: String,
        cellularQuality: CloudCellularQuality
    ): Result<List<TrackEntity>> {
        val maxBr = effectiveMaxBitrateKbps(cellularQuality)
        return when (server.type) {
            CloudProviderType.SUBSONIC -> SubsonicClient.getPlaylistTracks(server, playlistId, maxBr)
            CloudProviderType.JELLYFIN -> JellyfinClient.getPlaylistTracks(server, playlistId, maxBr)
            CloudProviderType.WEBDAV -> Result.success(emptyList())
        }
    }

    suspend fun listWebDavFolder(
        server: CloudServerConfig,
        folderUrl: String
    ): Result<CloudFolderListing> = WebDavClient.listFolder(server, folderUrl)

    suspend fun search(
        server: CloudServerConfig,
        query: String,
        cellularQuality: CloudCellularQuality
    ): Result<CloudSearchResult> {
        val maxBr = effectiveMaxBitrateKbps(cellularQuality)
        return when (server.type) {
            CloudProviderType.SUBSONIC -> SubsonicClient.search(server, query, maxBr)
            CloudProviderType.JELLYFIN -> JellyfinClient.search(server, query, maxBr)
            CloudProviderType.WEBDAV -> Result.success(CloudSearchResult())
        }
    }
}
