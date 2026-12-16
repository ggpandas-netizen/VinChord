package com.vinchord.player.audio

import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thread-safe in-memory ring buffer for sanitized audio, USB Exclusive, and playback diagnostics.
 * Stores zero file paths, track titles, or personal user data so exported .txt logs are safe to share.
 */
object VinChordLogger {

    private const val MAX_ENTRIES = 400
    private val lock = Any()
    private val entries = ArrayDeque<String>(MAX_ENTRIES)
    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    fun log(tag: String, message: String) {
        val ts = timeFormat.get()?.format(Date()).orEmpty()
        val line = "$ts [$tag] $message"
        synchronized(lock) {
            if (entries.size >= MAX_ENTRIES) {
                entries.removeFirst()
            }
            entries.addLast(line)
            _logs.value = entries.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            _logs.value = emptyList()
        }
    }

    fun buildExportText(diagnosticsSnapshot: String, versionName: String, versionCode: Int): String = buildString {
        appendLine("=== VinChord Audio & System Logs ===")
        appendLine("App: VinChord $versionName (Build $versionCode)")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT})")
        appendLine()
        appendLine("--- Current Diagnostics Snapshot ---")
        appendLine(diagnosticsSnapshot.trim())
        appendLine()
        appendLine("--- Event Log (${_logs.value.size} entries) ---")
        val snap = synchronized(lock) { entries.toList() }
        if (snap.isEmpty()) {
            appendLine("(No events recorded yet)")
        } else {
            snap.forEach { appendLine(it) }
        }
    }
}
