package com.vinchord.player.cloud

import com.vinchord.player.data.local.SecretStoreCrypto
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class CloudProviderType(val label: String, val shortBadge: String, val urlHint: String) {
    SUBSONIC(
        "OpenSubsonic / Navidrome",
        "Subsonic",
        "https://music.example.com or http://192.168.x.x:4533"
    ),
    JELLYFIN(
        "Jellyfin",
        "Jellyfin",
        "https://jellyfin.example.com or http://192.168.x.x:8096"
    ),
    WEBDAV(
        "WebDAV (Nextcloud / NAS)",
        "WebDAV",
        "https://cloud.example.com/remote.php/dav/files/user/Music"
    )
}

enum class CloudCellularQuality(val label: String, val maxBitrateKbps: Int) {
    LOSSLESS("Original Lossless", 0),
    HIGH_320("320 kbps", 320),
    MEDIUM_192("192 kbps", 192)
}

data class CloudServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val type: CloudProviderType = CloudProviderType.SUBSONIC,
    val name: String,
    val baseUrl: String,
    val username: String,
    val password: String,
    val enabled: Boolean = true,
    val serverVersion: String = "",
    val authToken: String = "",
    val userId: String = "",
    val customImageUri: String = ""
) {
    fun normalizedBaseUrl(): String = baseUrl.trim().trimEnd('/')

    fun isLocalLanUrl(): Boolean {
        val lower = normalizedBaseUrl().lowercase()
        return lower.startsWith("http://192.168.") ||
            lower.startsWith("http://10.") ||
            lower.startsWith("http://172.") ||
            lower.startsWith("http://localhost") ||
            lower.startsWith("http://127.0.0.1") ||
            lower.contains(".local")
    }
}

data class CloudAlbum(
    val id: String,
    val serverId: String,
    val title: String,
    val artist: String,
    val year: Int = 0,
    val songCount: Int = 0,
    val durationSec: Int = 0,
    val artworkUrl: String = ""
)

data class CloudArtist(
    val id: String,
    val serverId: String,
    val name: String,
    val albumCount: Int = 0,
    val artworkUrl: String = ""
)

data class CloudPlaylist(
    val id: String,
    val serverId: String,
    val name: String,
    val songCount: Int = 0,
    val durationSec: Int = 0,
    val artworkUrl: String = ""
)

data class CloudFolderItem(
    val pathUrl: String,
    val name: String
)

data class CloudFolderListing(
    val currentPathUrl: String,
    val folders: List<CloudFolderItem> = emptyList(),
    val tracks: List<com.vinchord.player.data.local.TrackEntity> = emptyList()
)

data class CloudConnectionResult(
    val success: Boolean,
    val message: String,
    val serverVersion: String = "",
    val albumCount: Int = 0,
    val authToken: String = "",
    val userId: String = ""
)

data class CloudSearchResult(
    val albums: List<CloudAlbum> = emptyList(),
    val artists: List<CloudArtist> = emptyList(),
    val tracks: List<com.vinchord.player.data.local.TrackEntity> = emptyList()
)

object CloudServerCodec {
    fun encodeList(servers: List<CloudServerConfig>): String {
        val arr = JSONArray()
        for (s in servers) {
            val obj = JSONObject()
            obj.put("id", s.id)
            obj.put("type", s.type.name)
            obj.put("name", s.name)
            obj.put("baseUrl", s.normalizedBaseUrl())
            obj.put("username", s.username)
            obj.put("password", SecretStoreCrypto.encrypt(s.password))
            obj.put("enabled", s.enabled)
            obj.put("serverVersion", s.serverVersion)
            obj.put("authToken", SecretStoreCrypto.encrypt(s.authToken))
            obj.put("userId", s.userId)
            obj.put("customImageUri", s.customImageUri)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeList(raw: String?): List<CloudServerConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<CloudServerConfig>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val typeStr = obj.optString("type", CloudProviderType.SUBSONIC.name)
                val type = runCatching { CloudProviderType.valueOf(typeStr) }.getOrDefault(CloudProviderType.SUBSONIC)
                val baseUrl = obj.optString("baseUrl").trim()
                if (baseUrl.isBlank()) continue
                list.add(
                    CloudServerConfig(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        type = type,
                        name = obj.optString("name").ifBlank { type.label },
                        baseUrl = baseUrl,
                        username = obj.optString("username"),
                        password = SecretStoreCrypto.decrypt(obj.optString("password")),
                        enabled = obj.optBoolean("enabled", true),
                        serverVersion = obj.optString("serverVersion"),
                        authToken = SecretStoreCrypto.decrypt(obj.optString("authToken")),
                        userId = obj.optString("userId"),
                        customImageUri = obj.optString("customImageUri")
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }
}
