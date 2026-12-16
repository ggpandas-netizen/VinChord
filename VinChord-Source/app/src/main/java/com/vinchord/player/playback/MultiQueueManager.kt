package com.vinchord.player.playback

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SavedQueueSlot(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val trackIds: List<Long>,
    val activeIndex: Int = 0,
    val positionMs: Long = 0L,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

object MultiQueueCodec {
    fun encode(slots: List<SavedQueueSlot>): String {
        val arr = JSONArray()
        slots.forEach { s ->
            val ids = JSONArray()
            s.trackIds.forEach { ids.put(it) }
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("trackIds", ids)
                put("activeIndex", s.activeIndex)
                put("positionMs", s.positionMs)
                put("updatedAtEpochMs", s.updatedAtEpochMs)
            })
        }
        return arr.toString()
    }

    fun decode(json: String): List<SavedQueueSlot> = runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                val name = o.optString("name").trim().ifBlank { "Queue ${i + 1}" }
                val idArr = o.optJSONArray("trackIds") ?: JSONArray()
                val ids = buildList {
                    for (j in 0 until idArr.length()) {
                        add(idArr.optLong(j, -1L))
                    }
                }.filter { it > 0L }
                if (ids.isNotEmpty()) {
                    add(
                        SavedQueueSlot(
                            id = id,
                            name = name,
                            trackIds = ids,
                            activeIndex = o.optInt("activeIndex", 0).coerceIn(0, ids.lastIndex),
                            positionMs = o.optLong("positionMs", 0L).coerceAtLeast(0L),
                            updatedAtEpochMs = o.optLong("updatedAtEpochMs", 0L)
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())
}

/**
 * Manages up to 6 independent saved playback queues with per-queue resume index & position.
 * Persists to app-private JSON (zero Room migration required).
 */
class MultiQueueManager(context: Context) {
    companion object {
        const val MAX_SLOTS = 6
    }

    private val file = File(context.applicationContext.filesDir, "saved_queues.json")
    private val lock = Any()
    private val _slots = MutableStateFlow(loadLocked())
    val slots: StateFlow<List<SavedQueueSlot>> = _slots.asStateFlow()

    fun saveQueue(
        name: String,
        trackIds: List<Long>,
        activeIndex: Int,
        positionMs: Long,
        replaceId: String? = null
    ): SavedQueueSlot? {
        if (trackIds.isEmpty()) return null
        val cleanName = name.trim().ifBlank { "Queue ${_slots.value.size + 1}" }
        val safeIdx = activeIndex.coerceIn(0, trackIds.lastIndex)
        val slot = SavedQueueSlot(
            id = replaceId ?: UUID.randomUUID().toString(),
            name = cleanName,
            trackIds = trackIds,
            activeIndex = safeIdx,
            positionMs = positionMs.coerceAtLeast(0L),
            updatedAtEpochMs = System.currentTimeMillis()
        )
        synchronized(lock) {
            val cur = loadLocked().filterNot { it.id == slot.id }.toMutableList()
            cur.add(0, slot)
            val bounded = cur.take(MAX_SLOTS)
            saveLocked(bounded)
            _slots.value = bounded
        }
        return slot
    }

    fun deleteSlot(id: String) {
        synchronized(lock) {
            val next = loadLocked().filterNot { it.id == id }
            saveLocked(next)
            _slots.value = next
        }
    }

    private fun loadLocked(): List<SavedQueueSlot> = runCatching {
        if (!file.exists()) return emptyList()
        MultiQueueCodec.decode(file.readText(Charsets.UTF_8))
    }.getOrDefault(emptyList())

    private fun saveLocked(list: List<SavedQueueSlot>) {
        runCatching { file.writeText(MultiQueueCodec.encode(list), Charsets.UTF_8) }
    }
}
