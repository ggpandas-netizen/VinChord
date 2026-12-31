package com.vinchord.player.update

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.otaUpdateDataStore by preferencesDataStore(name = "vinchord_ota_updates")

data class StoredUpdatePrefs(
    val channel: UpdateChannel = UpdateChannel.STABLE,
    val lastSuccessfulCheckMs: Long = 0L,
    val cachedManifestJson: String = "",
    val lastNotifiedVersionCode: Int = 0,
    val downloadedApkPath: String = "",
    val downloadedApkVersionCode: Int = 0,
    val downloadedApkSha256: String = ""
)

internal interface UpdatePreferencesGateway {
    suspend fun read(): StoredUpdatePrefs
    suspend fun setChannel(channel: UpdateChannel)
    suspend fun recordSuccessfulCheck(timestampMs: Long, manifest: UpdateManifest?)
    suspend fun recordNotifiedVersion(versionCode: Int)
    suspend fun recordDownloadedApk(path: String, versionCode: Int, sha256: String)
    suspend fun clearDownloadedApk()
}

class UpdatePreferencesStore(context: Context) : UpdatePreferencesGateway {
    private val appContext = context.applicationContext

    private object Keys {
        val CHANNEL = stringPreferencesKey("ota_channel")
        val LAST_CHECK_MS = longPreferencesKey("ota_last_check_ms")
        val CACHED_MANIFEST = stringPreferencesKey("ota_cached_manifest")
        val LAST_NOTIFIED_CODE = intPreferencesKey("ota_last_notified_code")
        val DOWNLOADED_PATH = stringPreferencesKey("ota_downloaded_path")
        val DOWNLOADED_CODE = intPreferencesKey("ota_downloaded_code")
        val DOWNLOADED_SHA256 = stringPreferencesKey("ota_downloaded_sha256")
    }

    val prefsFlow: Flow<StoredUpdatePrefs> = appContext.otaUpdateDataStore.data.map { p ->
        StoredUpdatePrefs(
            channel = UpdateChannel.fromId(p[Keys.CHANNEL]),
            lastSuccessfulCheckMs = p[Keys.LAST_CHECK_MS] ?: 0L,
            cachedManifestJson = p[Keys.CACHED_MANIFEST].orEmpty(),
            lastNotifiedVersionCode = p[Keys.LAST_NOTIFIED_CODE] ?: 0,
            downloadedApkPath = p[Keys.DOWNLOADED_PATH].orEmpty(),
            downloadedApkVersionCode = p[Keys.DOWNLOADED_CODE] ?: 0,
            downloadedApkSha256 = p[Keys.DOWNLOADED_SHA256].orEmpty()
        )
    }

    override suspend fun read(): StoredUpdatePrefs = prefsFlow.first()

    override suspend fun setChannel(channel: UpdateChannel) {
        appContext.otaUpdateDataStore.edit { p ->
            p[Keys.CHANNEL] = channel.id
            p[Keys.CACHED_MANIFEST] = ""
            p[Keys.LAST_CHECK_MS] = 0L
        }
    }

    override suspend fun recordSuccessfulCheck(timestampMs: Long, manifest: UpdateManifest?) {
        appContext.otaUpdateDataStore.edit { p ->
            p[Keys.LAST_CHECK_MS] = timestampMs
            p[Keys.CACHED_MANIFEST] = manifest?.toJson().orEmpty()
        }
    }

    override suspend fun recordNotifiedVersion(versionCode: Int) {
        appContext.otaUpdateDataStore.edit { p ->
            p[Keys.LAST_NOTIFIED_CODE] = versionCode
        }
    }

    override suspend fun recordDownloadedApk(path: String, versionCode: Int, sha256: String) {
        appContext.otaUpdateDataStore.edit { p ->
            p[Keys.DOWNLOADED_PATH] = path
            p[Keys.DOWNLOADED_CODE] = versionCode
            p[Keys.DOWNLOADED_SHA256] = sha256
        }
    }

    override suspend fun clearDownloadedApk() {
        appContext.otaUpdateDataStore.edit { p ->
            p[Keys.DOWNLOADED_PATH] = ""
            p[Keys.DOWNLOADED_CODE] = 0
            p[Keys.DOWNLOADED_SHA256] = ""
        }
    }
}
