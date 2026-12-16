package com.vinchord.player.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.vinchord.player.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 100% offline-first crash & abnormal process-exit recorder.
 *
 * - Installs a chained [Thread.UncaughtExceptionHandler] to persist JVM crashes locally.
 * - On Android 11+ (API 30+), inspects [ActivityManager.getHistoricalProcessExitReasons]
 *   at startup to capture native C++ crashes, ANRs, and OOM/signaled kills.
 * - Stores strictly bounded, credential-free summaries inside app-private storage so
 *   users can copy them from Settings -> Diagnostics without any cloud telemetry.
 */
object OfflineCrashRecorder {
    private const val DIR_NAME = "diagnostics"
    private const val JVM_CRASH_FILE = "last_jvm_crash.txt"
    private const val EXIT_INFO_FILE = "last_exit_info.txt"
    private const val LAST_EXIT_TS_FILE = "last_exit_ts.txt"
    private const val MAX_STACK_CHARS = 12_000
    private const val MAX_TRACE_CHARS = 8_000

    private val installed = AtomicBoolean(false)

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { recordJvmCrash(appContext, thread, throwable) }
            previousHandler?.uncaughtException(thread, throwable)
        }
        Thread({
            runCatching { captureHistoricalExitIfNewer(appContext) }
        }, "vinchord-exit-info").start()
    }

    private fun diagDir(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    private fun recordJvmCrash(context: Context, thread: Thread, throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val trace = sw.toString().take(MAX_STACK_CHARS)
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
        val report = buildString {
            appendLine("=== VinChord Offline JVM Crash Report ===")
            appendLine("Time: $ts")
            appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT}, ABI ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()})")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(trace)
        }
        File(diagDir(context), JVM_CRASH_FILE).writeText(report, Charsets.UTF_8)
    }

    private fun captureHistoricalExitIfNewer(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
        val abnormal = reasons.firstOrNull { info ->
            when (info.reason) {
                ApplicationExitInfo.REASON_CRASH,
                ApplicationExitInfo.REASON_CRASH_NATIVE,
                ApplicationExitInfo.REASON_ANR,
                ApplicationExitInfo.REASON_LOW_MEMORY,
                ApplicationExitInfo.REASON_SIGNALED -> true
                else -> false
            }
        } ?: return

        val dir = diagDir(context)
        val tsFile = File(dir, LAST_EXIT_TS_FILE)
        val lastRecordedTs = runCatching { tsFile.readText().trim().toLong() }.getOrDefault(0L)
        if (abnormal.timestamp <= lastRecordedTs) return

        val reasonLabel = when (abnormal.reason) {
            ApplicationExitInfo.REASON_CRASH -> "CRASH"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
            ApplicationExitInfo.REASON_ANR -> "ANR"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
            ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
            else -> "REASON_${abnormal.reason}"
        }
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date(abnormal.timestamp))
        val traceSnippet = runCatching {
            abnormal.traceInputStream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val buf = CharArray(MAX_TRACE_CHARS)
                val n = reader.read(buf)
                if (n > 0) String(buf, 0, n) else ""
            }.orEmpty()
        }.getOrDefault("")

        val report = buildString {
            appendLine("=== VinChord Historical Process Exit Info ===")
            appendLine("Time: $ts")
            appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT}, ABI ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()})")
            appendLine("Reason: $reasonLabel (status=${abnormal.status}, importance=${abnormal.importance})")
            appendLine("RSS/PSS KB: ${abnormal.rss} / ${abnormal.pss}")
            if (!abnormal.description.isNullOrBlank()) {
                appendLine("Description: ${abnormal.description}")
            }
            if (traceSnippet.isNotBlank()) {
                appendLine()
                appendLine("--- Trace / Tombstone Excerpt ---")
                append(traceSnippet)
            }
        }
        File(dir, EXIT_INFO_FILE).writeText(report, Charsets.UTF_8)
        tsFile.writeText(abnormal.timestamp.toString(), Charsets.UTF_8)
    }

    fun hasCrashReport(context: Context): Boolean {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        return File(dir, JVM_CRASH_FILE).exists() || File(dir, EXIT_INFO_FILE).exists()
    }

    fun buildCombinedCrashReport(context: Context): String? {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        val jvmFile = File(dir, JVM_CRASH_FILE)
        val exitFile = File(dir, EXIT_INFO_FILE)
        val parts = ArrayList<String>(2)
        if (jvmFile.exists()) {
            runCatching { jvmFile.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }?.let(parts::add)
        }
        if (exitFile.exists()) {
            runCatching { exitFile.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }?.let(parts::add)
        }
        return if (parts.isEmpty()) null else parts.joinToString("\n\n")
    }

    fun clearCrashReports(context: Context) {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        runCatching { File(dir, JVM_CRASH_FILE).delete() }
        runCatching { File(dir, EXIT_INFO_FILE).delete() }
    }
}
