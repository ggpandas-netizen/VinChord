package com.vinchord.player.library

import com.vinchord.player.audio.eq.EqPreset
import com.vinchord.player.audio.eq.EqPresetCodec
import com.vinchord.player.data.local.TrackEntity
import org.json.JSONArray
import org.json.JSONObject

data class BackupTrackRef(
    val contentUri: String,
    val fileName: String,
    val title: String,
    val artist: String,
    val album: String
)

data class BackupPlaylistRecord(
    val name: String,
    val tracks: List<BackupTrackRef>
)

data class BackupTrackStatsRecord(
    val ref: BackupTrackRef,
    val isFavourite: Boolean,
    val playCount: Int
)

data class VinChordBackupPayload(
    val schemaVersion: Int = 1,
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val playlists: List<BackupPlaylistRecord> = emptyList(),
    val trackStats: List<BackupTrackStatsRecord> = emptyList(),
    val customEqPresetsJson: List<String> = emptyList()
)

data class BackupRestoreSummary(
    val playlistsRestored: Int,
    val trackStatsRestored: Int,
    val eqPresetsRestored: Int
)

/**
 * Portable `.vinbackup` JSON v1 serializer & deserializer for playlists, favourites,
 * play counts, and custom EQ Studio presets. Survives device migrations by matching tracks
 * via contentUri -> filename -> artist+title fallback.
 */
object VinChordBackupCodec {

    fun encode(payload: VinChordBackupPayload): String {
        val root = JSONObject()
        root.put("format", "vinchord-backup")
        root.put("schemaVersion", payload.schemaVersion)
        root.put("exportedAtEpochMs", payload.exportedAtEpochMs)

        val plArr = JSONArray()
        payload.playlists.forEach { pl ->
            val plObj = JSONObject()
            plObj.put("name", pl.name)
            val trArr = JSONArray()
            pl.tracks.forEach { trArr.put(encodeRef(it)) }
            plObj.put("tracks", trArr)
            plArr.put(plObj)
        }
        root.put("playlists", plArr)

        val statsArr = JSONArray()
        payload.trackStats.forEach { st ->
            val stObj = JSONObject()
            stObj.put("ref", encodeRef(st.ref))
            stObj.put("isFavourite", st.isFavourite)
            stObj.put("playCount", st.playCount)
            statsArr.put(stObj)
        }
        root.put("trackStats", statsArr)

        val eqArr = JSONArray()
        payload.customEqPresetsJson.forEach { eqArr.put(it) }
        root.put("customEqPresets", eqArr)

        return root.toString(2)
    }

    fun decode(jsonText: String): VinChordBackupPayload? = runCatching {
        val root = JSONObject(jsonText)
        val fmt = root.optString("format")
        if (fmt != "vinchord-backup" && !fmt.endsWith("-backup")) return null
        val schema = root.optInt("schemaVersion", 1)
        val exportedAt = root.optLong("exportedAtEpochMs", 0L)

        val playlists = mutableListOf<BackupPlaylistRecord>()
        val plArr = root.optJSONArray("playlists") ?: JSONArray()
        for (i in 0 until plArr.length()) {
            val plObj = plArr.optJSONObject(i) ?: continue
            val name = plObj.optString("name").trim()
            if (name.isEmpty()) continue
            val trArr = plObj.optJSONArray("tracks") ?: JSONArray()
            val refs = mutableListOf<BackupTrackRef>()
            for (j in 0 until trArr.length()) {
                val rObj = trArr.optJSONObject(j) ?: continue
                refs.add(decodeRef(rObj))
            }
            playlists.add(BackupPlaylistRecord(name = name, tracks = refs))
        }

        val stats = mutableListOf<BackupTrackStatsRecord>()
        val statsArr = root.optJSONArray("trackStats") ?: JSONArray()
        for (i in 0 until statsArr.length()) {
            val stObj = statsArr.optJSONObject(i) ?: continue
            val rObj = stObj.optJSONObject("ref") ?: continue
            stats.add(
                BackupTrackStatsRecord(
                    ref = decodeRef(rObj),
                    isFavourite = stObj.optBoolean("isFavourite", false),
                    playCount = stObj.optInt("playCount", 0).coerceAtLeast(0)
                )
            )
        }

        val eqList = mutableListOf<String>()
        val eqArr = root.optJSONArray("customEqPresets") ?: JSONArray()
        for (i in 0 until eqArr.length()) {
            val item = eqArr.optString(i, "")
            if (item.isNotBlank()) eqList.add(item)
        }

        VinChordBackupPayload(
            schemaVersion = schema,
            exportedAtEpochMs = exportedAt,
            playlists = playlists,
            trackStats = stats,
            customEqPresetsJson = eqList
        )
    }.getOrNull()

    fun refFromTrack(track: TrackEntity): BackupTrackRef = BackupTrackRef(
        contentUri = track.contentUri,
        fileName = PlaylistPortabilityCodec.extractFileName(track.filePath.ifBlank { track.contentUri }),
        title = track.title,
        artist = track.artist,
        album = track.album
    )

    fun matchRefToLibrary(ref: BackupTrackRef, library: List<TrackEntity>): TrackEntity? {
        if (library.isEmpty()) return null
        library.firstOrNull { it.contentUri == ref.contentUri }?.let { return it }
        if (ref.fileName.isNotBlank()) {
            library.firstOrNull {
                PlaylistPortabilityCodec.extractFileName(it.filePath.ifBlank { it.contentUri })
                    .equals(ref.fileName, ignoreCase = true)
            }?.let { return it }
        }
        return library.firstOrNull {
            it.title.equals(ref.title, ignoreCase = true) &&
                it.artist.equals(ref.artist, ignoreCase = true)
        }
    }

    fun exportCustomEqPresets(presets: List<EqPreset>): List<String> =
        presets.filter { !it.isFactory }.map { EqPresetCodec.exportVineqJson(it) }

    private fun encodeRef(ref: BackupTrackRef): JSONObject = JSONObject().apply {
        put("contentUri", ref.contentUri)
        put("fileName", ref.fileName)
        put("title", ref.title)
        put("artist", ref.artist)
        put("album", ref.album)
    }

    private fun decodeRef(obj: JSONObject): BackupTrackRef = BackupTrackRef(
        contentUri = obj.optString("contentUri", ""),
        fileName = obj.optString("fileName", ""),
        title = obj.optString("title", ""),
        artist = obj.optString("artist", ""),
        album = obj.optString("album", "")
    )
}
