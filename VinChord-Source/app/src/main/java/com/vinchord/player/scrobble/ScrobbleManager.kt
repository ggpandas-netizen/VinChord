package com.vinchord.player.scrobble

import android.content.Context
import com.vinchord.player.audio.VinChordLogger
import com.vinchord.player.data.local.SecretStoreCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class ScrobbleConfig(
    val listenBrainzEnabled: Boolean = false,
    val listenBrainzToken: String = "",
    val lastFmEnabled: Boolean = false,
    val lastFmApiKey: String = "",
    val lastFmApiSecret: String = "",
    val lastFmSessionKey: String = ""
) {
    val isAnyEnabled: Boolean
        get() = (listenBrainzEnabled && listenBrainzToken.isNotBlank()) ||
            (lastFmEnabled && lastFmApiKey.isNotBlank() && lastFmApiSecret.isNotBlank() && lastFmSessionKey.isNotBlank())
}

data class PendingScrobble(
    val artist: String,
    val title: String,
    val album: String,
    val durationSec: Long,
    val listenedAtEpochSec: Long
)

data class ScrobbleUiState(
    val config: ScrobbleConfig = ScrobbleConfig(),
    val queuedCount: Int = 0,
    val lastStatus: String = "Not configured"
)

/**
 * Pure threshold evaluator & wire-format encoder for ListenBrainz & Last.fm scrobbling.
 */
object ScrobbleProtocol {
    const val MIN_TRACK_DURATION_MS = 30_000L
    const val MAX_THRESHOLD_MS = 240_000L // 4 minutes per Last.fm / ListenBrainz spec

    fun shouldScrobble(playedMs: Long, durationMs: Long): Boolean {
        if (durationMs < MIN_TRACK_DURATION_MS) return false
        val threshold = minOf(durationMs / 2L, MAX_THRESHOLD_MS)
        return playedMs >= threshold
    }

    fun buildListenBrainzPayload(
        listenType: String, // "playing_now", "single", or "import"
        items: List<PendingScrobble>
    ): String {
        val root = JSONObject()
        root.put("listen_type", listenType)
        val arr = JSONArray()
        items.forEach { item ->
            val obj = JSONObject()
            if (listenType != "playing_now") {
                obj.put("listened_at", item.listenedAtEpochSec)
            }
            val meta = JSONObject()
            meta.put("artist_name", item.artist)
            meta.put("track_name", item.title)
            if (item.album.isNotBlank()) meta.put("release_name", item.album)
            if (item.durationSec > 0L) {
                meta.put("additional_info", JSONObject().apply {
                    put("duration", item.durationSec)
                    put("media_player", "VinChord")
                })
            }
            obj.put("track_metadata", meta)
            arr.put(obj)
        }
        root.put("payload", arr)
        return root.toString()
    }

    fun signLastFmParams(params: Map<String, String>, apiSecret: String): String {
        val concat = buildString {
            params.keys.sorted().forEach { k ->
                append(k).append(params[k].orEmpty())
            }
            append(apiSecret)
        }
        val md5 = MessageDigest.getInstance("MD5").digest(concat.toByteArray(Charsets.UTF_8))
        return md5.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Native ListenBrainz + Last.fm scrobbler with persistent offline retry queue (`scrobble_queue.json`).
 * Zero external HTTP libraries, zero Room schema changes, survives flights & offline DAP sessions.
 */
class ScrobbleManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("vinchord_scrobble_prefs", Context.MODE_PRIVATE)
    private val queueFile = File(appContext.filesDir, "scrobble_queue.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueLock = Any()

    private val _uiState = MutableStateFlow(ScrobbleUiState(config = loadConfig()))
    val uiState: StateFlow<ScrobbleUiState> = _uiState.asStateFlow()

    init {
        val count = loadQueueLocked().size
        _uiState.value = _uiState.value.copy(
            queuedCount = count,
            lastStatus = if (_uiState.value.config.isAnyEnabled) {
                if (count > 0) "Ready · $count queued offline" else "Active"
            } else {
                "Not configured"
            }
        )
    }

    fun updateConfig(config: ScrobbleConfig) {
        prefs.edit()
            .putBoolean("lb_enabled", config.listenBrainzEnabled)
            .putString("lb_token", SecretStoreCrypto.encrypt(config.listenBrainzToken.trim()))
            .putBoolean("lfm_enabled", config.lastFmEnabled)
            .putString("lfm_key", SecretStoreCrypto.encrypt(config.lastFmApiKey.trim()))
            .putString("lfm_secret", SecretStoreCrypto.encrypt(config.lastFmApiSecret.trim()))
            .putString("lfm_session", SecretStoreCrypto.encrypt(config.lastFmSessionKey.trim()))
            .apply()
        _uiState.value = _uiState.value.copy(
            config = config,
            lastStatus = if (config.isAnyEnabled) "Saved & Active" else "Disabled"
        )
        if (config.isAnyEnabled) {
            flushOfflineQueueAsync()
        }
    }

    fun sendNowPlaying(artist: String, title: String, album: String, durationMs: Long) {
        val cfg = _uiState.value.config
        if (!cfg.isAnyEnabled || artist.isBlank() || title.isBlank()) return
        val item = PendingScrobble(
            artist = artist,
            title = title,
            album = album,
            durationSec = (durationMs / 1000L).coerceAtLeast(0L),
            listenedAtEpochSec = System.currentTimeMillis() / 1000L
        )
        scope.launch {
            if (cfg.listenBrainzEnabled && cfg.listenBrainzToken.isNotBlank()) {
                postListenBrainz(cfg.listenBrainzToken, "playing_now", listOf(item))
            }
            if (cfg.lastFmEnabled && cfg.lastFmApiKey.isNotBlank() && cfg.lastFmApiSecret.isNotBlank() && cfg.lastFmSessionKey.isNotBlank()) {
                postLastFmNowPlaying(cfg, item)
            }
        }
    }

    fun recordTrackCompletion(
        artist: String,
        title: String,
        album: String,
        playedMs: Long,
        durationMs: Long
    ) {
        val cfg = _uiState.value.config
        if (!cfg.isAnyEnabled || artist.isBlank() || title.isBlank()) return
        if (!ScrobbleProtocol.shouldScrobble(playedMs, durationMs)) return

        val entry = PendingScrobble(
            artist = artist,
            title = title,
            album = album,
            durationSec = (durationMs / 1000L).coerceAtLeast(0L),
            listenedAtEpochSec = System.currentTimeMillis() / 1000L
        )
        scope.launch {
            enqueue(entry)
            flushOfflineQueueInternal()
        }
    }

    fun flushOfflineQueueAsync() {
        scope.launch { flushOfflineQueueInternal() }
    }

    private fun enqueue(entry: PendingScrobble) {
        synchronized(queueLock) {
            val list = loadQueueLocked().toMutableList()
            list.add(entry)
            // Keep bounded to last 500 offline listens
            val trimmed = if (list.size > 500) list.takeLast(500) else list
            saveQueueLocked(trimmed)
            _uiState.value = _uiState.value.copy(queuedCount = trimmed.size)
        }
    }

    private fun flushOfflineQueueInternal() {
        val cfg = _uiState.value.config
        if (!cfg.isAnyEnabled) return
        val batch = synchronized(queueLock) { loadQueueLocked().take(50) }
        if (batch.isEmpty()) return

        var allOk = true
        if (cfg.listenBrainzEnabled && cfg.listenBrainzToken.isNotBlank()) {
            val type = if (batch.size == 1) "single" else "import"
            if (!postListenBrainz(cfg.listenBrainzToken, type, batch)) {
                allOk = false
            }
        }
        if (cfg.lastFmEnabled && cfg.lastFmApiKey.isNotBlank() && cfg.lastFmApiSecret.isNotBlank() && cfg.lastFmSessionKey.isNotBlank()) {
            for (item in batch) {
                if (!postLastFmScrobble(cfg, item)) {
                    allOk = false
                    break
                }
            }
        }

        if (allOk) {
            val remaining = synchronized(queueLock) {
                val cur = loadQueueLocked()
                val next = if (cur.size <= batch.size) emptyList() else cur.drop(batch.size)
                saveQueueLocked(next)
                next.size
            }
            _uiState.value = _uiState.value.copy(
                queuedCount = remaining,
                lastStatus = if (remaining == 0) "Synced ${batch.size} scrobble(s)" else "Synced ${batch.size} · $remaining queued"
            )
            VinChordLogger.log("SCROBBLE", "Flushed ${batch.size} scrobbles (remaining=$remaining)")
        } else {
            _uiState.value = _uiState.value.copy(
                lastStatus = "Offline · ${_uiState.value.queuedCount} queued for retry"
            )
        }
    }

    private fun postListenBrainz(token: String, listenType: String, items: List<PendingScrobble>): Boolean =
        runCatching {
            val conn = (URL("https://api.listenbrainz.org/1/submit-listens").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Authorization", "Token $token")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val body = ScrobbleProtocol.buildListenBrainzPayload(listenType, items)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..299
        }.getOrDefault(false)

    private fun postLastFmNowPlaying(cfg: ScrobbleConfig, item: PendingScrobble): Boolean {
        val params = linkedMapOf(
            "method" to "track.updateNowPlaying",
            "api_key" to cfg.lastFmApiKey,
            "sk" to cfg.lastFmSessionKey,
            "artist" to item.artist,
            "track" to item.title
        )
        if (item.album.isNotBlank()) params["album"] = item.album
        if (item.durationSec > 0L) params["duration"] = item.durationSec.toString()
        return postLastFmForm(params, cfg.lastFmApiSecret)
    }

    private fun postLastFmScrobble(cfg: ScrobbleConfig, item: PendingScrobble): Boolean {
        val params = linkedMapOf(
            "method" to "track.scrobble",
            "api_key" to cfg.lastFmApiKey,
            "sk" to cfg.lastFmSessionKey,
            "artist" to item.artist,
            "track" to item.title,
            "timestamp" to item.listenedAtEpochSec.toString()
        )
        if (item.album.isNotBlank()) params["album"] = item.album
        return postLastFmForm(params, cfg.lastFmApiSecret)
    }

    private fun postLastFmForm(params: Map<String, String>, secret: String): Boolean =
        runCatching {
            val sig = ScrobbleProtocol.signLastFmParams(params, secret)
            val all = LinkedHashMap(params).apply {
                put("api_sig", sig)
                put("format", "json")
            }
            val form = all.entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }
            val conn = (URL("https://ws.audioscrobbler.com/2.0/").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
            }
            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..299
        }.getOrDefault(false)

    private fun loadConfig(): ScrobbleConfig = ScrobbleConfig(
        listenBrainzEnabled = prefs.getBoolean("lb_enabled", false),
        listenBrainzToken = SecretStoreCrypto.decrypt(prefs.getString("lb_token", "").orEmpty()),
        lastFmEnabled = prefs.getBoolean("lfm_enabled", false),
        lastFmApiKey = SecretStoreCrypto.decrypt(prefs.getString("lfm_key", "").orEmpty()),
        lastFmApiSecret = SecretStoreCrypto.decrypt(prefs.getString("lfm_secret", "").orEmpty()),
        lastFmSessionKey = SecretStoreCrypto.decrypt(prefs.getString("lfm_session", "").orEmpty())
    )

    private fun loadQueueLocked(): List<PendingScrobble> = runCatching {
        if (!queueFile.exists()) return emptyList()
        val arr = JSONArray(queueFile.readText(Charsets.UTF_8))
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    PendingScrobble(
                        artist = o.optString("artist"),
                        title = o.optString("title"),
                        album = o.optString("album"),
                        durationSec = o.optLong("durationSec", 0L),
                        listenedAtEpochSec = o.optLong("listenedAtEpochSec", 0L)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun saveQueueLocked(list: List<PendingScrobble>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { item ->
                arr.put(JSONObject().apply {
                    put("artist", item.artist)
                    put("title", item.title)
                    put("album", item.album)
                    put("durationSec", item.durationSec)
                    put("listenedAtEpochSec", item.listenedAtEpochSec)
                })
            }
            queueFile.writeText(arr.toString(), Charsets.UTF_8)
        }
    }
}
