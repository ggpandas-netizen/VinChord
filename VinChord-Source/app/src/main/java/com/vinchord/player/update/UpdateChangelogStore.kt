package com.vinchord.player.update

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ChangelogEntry(
    val versionCode: Int,
    val versionName: String,
    val channel: String,
    val releaseTag: String = "",
    val publishedAt: String = "",
    val summary: String = "",
    val notes: String,
    val isLiveSynced: Boolean = false
)

/**
 * Dynamic Change Record store for VinChord App Updates.
 * Combines:
 *  1. Bundled `assets/changelog.json` shipped inside the APK (instant offline fallback), and
 *  2. Live release notes dynamically captured from public GitHub OTA manifests whenever
 *     the app checks for updates or installs a newer release.
 *
 * When both exist for the same versionCode, live GitHub notes take precedence so edits
 * made on GitHub Releases automatically surface inside the app.
 */
class UpdateChangelogStore(context: Context) {
    private val appContext = context.applicationContext
    private val dynamicFile: File = File(appContext.filesDir, "updates/dynamic_changelog.json")

    fun loadMergedHistory(installedVersionCode: Int): List<ChangelogEntry> {
        val bundled = loadBundledEntries()
        val dynamic = loadDynamicEntries()
        return mergeEntries(
            bundled = bundled,
            dynamic = dynamic,
            maxVersionCode = installedVersionCode
        )
    }

    fun recordFromManifest(manifest: UpdateManifest) {
        if (manifest.releaseNotes.isBlank()) return
        runCatching {
            val current = loadDynamicEntries().toMutableList()
            current.removeAll { it.versionCode == manifest.versionCode }
            current.add(
                ChangelogEntry(
                    versionCode = manifest.versionCode,
                    versionName = manifest.versionName,
                    channel = manifest.channel.id,
                    releaseTag = manifest.releaseTag,
                    publishedAt = manifest.publishedAt.take(10),
                    summary = "",
                    notes = manifest.releaseNotes.trim(),
                    isLiveSynced = true
                )
            )
            val trimmed = current.sortedByDescending { it.versionCode }.take(MAX_DYNAMIC_ENTRIES)
            dynamicFile.parentFile?.mkdirs()
            dynamicFile.writeText(serializeEntries(trimmed))
        }
    }

    private fun loadBundledEntries(): List<ChangelogEntry> = runCatching {
        appContext.assets.open("changelog.json").bufferedReader().use { it.readText() }
    }.map { parseEntriesJson(it, isLiveSynced = false) }.getOrDefault(emptyList())

    private fun loadDynamicEntries(): List<ChangelogEntry> = runCatching {
        if (!dynamicFile.exists()) return emptyList()
        parseEntriesJson(dynamicFile.readText(), isLiveSynced = true)
    }.getOrDefault(emptyList())

    companion object {
        private const val MAX_DYNAMIC_ENTRIES = 15

        internal fun parseEntriesJson(raw: String, isLiveSynced: Boolean): List<ChangelogEntry> {
            val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
            val out = mutableListOf<ChangelogEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val code = obj.optInt("versionCode", -1)
                val name = obj.optString("versionName").trim()
                val notesArr = obj.optJSONArray("notes")
                val notes = if (notesArr != null) {
                    buildString {
                        for (j in 0 until notesArr.length()) {
                            val item = notesArr.optString(j).trim()
                            if (item.isNotEmpty()) {
                                if (isNotEmpty()) append('\n')
                                append(if (item.startsWith("-") || item.startsWith("•") || item.startsWith("#")) item else "- $item")
                            }
                        }
                    }
                } else {
                    obj.optString("notes").trim()
                }
                if (code <= 0 || name.isEmpty() || notes.isEmpty()) continue
                out += ChangelogEntry(
                    versionCode = code,
                    versionName = name,
                    channel = obj.optString("channel", "beta").trim().lowercase(),
                    releaseTag = obj.optString("releaseTag").trim(),
                    publishedAt = obj.optString("publishedAt").trim(),
                    summary = obj.optString("summary").trim(),
                    notes = notes,
                    isLiveSynced = isLiveSynced || obj.optBoolean("isLiveSynced", false)
                )
            }
            return out.sortedByDescending { it.versionCode }
        }

        internal fun serializeEntries(entries: List<ChangelogEntry>): String {
            val arr = JSONArray()
            entries.forEach { e ->
                arr.put(
                    JSONObject().apply {
                        put("versionCode", e.versionCode)
                        put("versionName", e.versionName)
                        put("channel", e.channel)
                        put("releaseTag", e.releaseTag)
                        put("publishedAt", e.publishedAt)
                        put("summary", e.summary)
                        put("notes", e.notes)
                        put("isLiveSynced", e.isLiveSynced)
                    }
                )
            }
            return arr.toString()
        }

        /**
         * Merges bundled and live-synced entries up to [maxVersionCode] (installed build),
         * letting live GitHub notes enrich/override bundled notes for the same build.
         */
        internal fun mergeEntries(
            bundled: List<ChangelogEntry>,
            dynamic: List<ChangelogEntry>,
            maxVersionCode: Int
        ): List<ChangelogEntry> {
            val byCode = LinkedHashMap<Int, ChangelogEntry>()
            bundled.filter { it.versionCode <= maxVersionCode }.forEach { byCode[it.versionCode] = it }
            dynamic.filter { it.versionCode <= maxVersionCode }.forEach { live ->
                val existing = byCode[live.versionCode]
                byCode[live.versionCode] = if (existing != null) {
                    live.copy(
                        summary = live.summary.ifBlank { existing.summary },
                        publishedAt = live.publishedAt.ifBlank { existing.publishedAt }
                    )
                } else {
                    live
                }
            }
            return byCode.values.sortedByDescending { it.versionCode }
        }
    }
}
