package com.vinchord.player.audio.verification

import android.content.Context
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong

data class DebugPcmTapSnapshot(
    val enabled: Boolean = false,
    val activeFileName: String = "",
    val bytesCaptured: Long = 0L,
    val maxBytesCap: Long = DebugPcmTap.DEFAULT_MAX_BYTES,
    val sampleRateHz: Int = 0,
    val channelCount: Int = 0,
    val ffmpegFormat: String = "s32le",
    val verifyCommand: String = ""
)

/**
 * Opt-in debug PCM tap that dumps the exact PCM bytes leaving VinChord's DSP/pass-through
 * pipeline right before AudioTrack / USB packet handoff so bit-for-bit integrity can be
 * verified externally with `ffmpeg ... -f s32le` and `cmp`.
 *
 * Zero overhead when disabled (single volatile boolean check on the audio thread).
 */
object DebugPcmTap {
    const val DEFAULT_MAX_BYTES = 64L * 1024L * 1024L // 64 MB cap

    @Volatile
    var isEnabled: Boolean = false
        private set

    private val lock = Any()
    private var outputDir: File? = null
    private var maxBytes: Long = DEFAULT_MAX_BYTES
    private var stream: BufferedOutputStream? = null
    private var currentFile: File? = null
    private var activeFormat: PcmFormat? = null
    private val capturedBytes = AtomicLong(0L)
    private var scratchArray = ByteArray(16 * 1024)

    fun configureDirectory(context: Context) {
        synchronized(lock) {
            outputDir = File(context.applicationContext.filesDir, "pcm_taps")
        }
    }

    internal fun configureDirectoryForTest(dir: File, maxBytesCap: Long = DEFAULT_MAX_BYTES) {
        synchronized(lock) {
            outputDir = dir
            maxBytes = maxBytesCap
        }
    }

    fun setEnabled(enabled: Boolean): DebugPcmTapSnapshot {
        synchronized(lock) {
            if (!enabled) {
                isEnabled = false
                closeStreamLocked()
            } else {
                closeStreamLocked()
                capturedBytes.set(0L)
                activeFormat = null
                isEnabled = true
            }
            return snapshotLocked()
        }
    }

    fun clearCaptures() {
        synchronized(lock) {
            closeStreamLocked()
            capturedBytes.set(0L)
            currentFile = null
            activeFormat = null
            runCatching {
                outputDir?.listFiles()?.forEach { it.delete() }
            }
        }
    }

    fun snapshot(): DebugPcmTapSnapshot = synchronized(lock) { snapshotLocked() }

    /**
     * Called on the audio thread right after the output ByteBuffer is flipped for handoff.
     * Leaves buffer position and limit completely unchanged.
     */
    fun tapOutput(buffer: ByteBuffer, format: PcmFormat) {
        if (!isEnabled) return
        val remaining = buffer.remaining()
        if (remaining <= 0) return

        synchronized(lock) {
            if (!isEnabled) return
            val dir = outputDir ?: return
            val already = capturedBytes.get()
            if (already >= maxBytes) {
                isEnabled = false
                closeStreamLocked()
                return
            }

            if (stream == null || activeFormat != format) {
                openNewCaptureLocked(dir, format)
            }
            val out = stream ?: return

            val toWrite = minOf(remaining.toLong(), maxBytes - capturedBytes.get()).toInt()
            if (toWrite <= 0) return

            if (scratchArray.size < toWrite) {
                scratchArray = ByteArray(toWrite)
            }
            val dup = buffer.duplicate()
            dup.get(scratchArray, 0, toWrite)
            runCatching {
                out.write(scratchArray, 0, toWrite)
                val total = capturedBytes.addAndGet(toWrite.toLong())
                if (total >= maxBytes) {
                    isEnabled = false
                    closeStreamLocked()
                }
            }.onFailure {
                isEnabled = false
                closeStreamLocked()
            }
        }
    }

    private fun openNewCaptureLocked(dir: File, format: PcmFormat) {
        closeStreamLocked()
        if (!dir.exists()) dir.mkdirs()
        val ffFmt = ffmpegFormatFor(format.sampleFormat)
        val ts = System.currentTimeMillis()
        val file = File(dir, "pcm_tap_${format.sampleRateHz}Hz_${format.channelCount}ch_${ffFmt}_$ts.raw")
        runCatching {
            stream = BufferedOutputStream(FileOutputStream(file, false), 32 * 1024)
            currentFile = file
            activeFormat = format
            capturedBytes.set(0L)
            val infoFile = File(dir, "${file.nameWithoutExtension}.txt")
            infoFile.writeText(buildVerifyCommand(file.name, format))
        }
    }

    private fun closeStreamLocked() {
        runCatching { stream?.flush() }
        runCatching { stream?.close() }
        stream = null
    }

    private fun snapshotLocked(): DebugPcmTapSnapshot {
        val fmt = activeFormat
        val fileName = currentFile?.name.orEmpty()
        val ffFmt = fmt?.let { ffmpegFormatFor(it.sampleFormat) } ?: "s32le"
        return DebugPcmTapSnapshot(
            enabled = isEnabled,
            activeFileName = fileName,
            bytesCaptured = capturedBytes.get(),
            maxBytesCap = maxBytes,
            sampleRateHz = fmt?.sampleRateHz ?: 0,
            channelCount = fmt?.channelCount ?: 0,
            ffmpegFormat = ffFmt,
            verifyCommand = if (fileName.isNotEmpty() && fmt != null) {
                buildVerifyCommand(fileName, fmt)
            } else {
                ""
            }
        )
    }

    internal fun ffmpegFormatFor(sampleFormat: PcmSampleFormat): String = when (sampleFormat) {
        PcmSampleFormat.PCM_16 -> "s16le"
        PcmSampleFormat.PCM_24_PACKED -> "s24le"
        PcmSampleFormat.PCM_24_IN_32 -> "s32le"
        PcmSampleFormat.PCM_32 -> "s32le"
        PcmSampleFormat.FLOAT_32 -> "f32le"
        PcmSampleFormat.FLOAT_64 -> "f64le"
    }

    private fun buildVerifyCommand(fileName: String, format: PcmFormat): String {
        val ffFmt = ffmpegFormatFor(format.sampleFormat)
        return "adb exec-out run-as com.vinchord.player cat files/pcm_taps/$fileName > tap.raw && " +
            "ffmpeg -i track.flac -f $ffFmt -ar ${format.sampleRateHz} -ac ${format.channelCount} ref.raw && " +
            "cmp -l tap.raw ref.raw"
    }
}
