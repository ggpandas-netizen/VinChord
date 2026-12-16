package com.vinchord.player.audio.blend

import com.vinchord.player.BuildConfig

import android.content.Context
import com.vinchord.player.audio.VinChordLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.metrolist.beatweave.learned.BeatThisModelVariant
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

sealed class BeatWeaveModelStatus {
    data object NotInstalled : BeatWeaveModelStatus()
    data class Downloading(val progress: Float, val detail: String) : BeatWeaveModelStatus()
    data class Installed(val fileBytes: Long) : BeatWeaveModelStatus()
    data class Error(val message: String) : BeatWeaveModelStatus()
}

/**
 * Manages the optional on-device MIT Beat This! neural beat/downbeat model (`beat-this-small0.onnx`, ~9.5 MB)
 * with strict SHA-256 verification before loading into ONNX Runtime.
 */
class BeatWeaveModelManager(context: Context) {
    private val appContext = context.applicationContext
    private val modelDir = File(appContext.filesDir, "beatweave_models").apply { mkdirs() }
    private val smallModelFile = File(modelDir, BeatThisModelVariant.SMALL0.assetFileName)

    private val _status = MutableStateFlow<BeatWeaveModelStatus>(BeatWeaveModelStatus.NotInstalled)
    val status: StateFlow<BeatWeaveModelStatus> = _status.asStateFlow()

    init {
        refreshStatus()
    }

    fun refreshStatus(): Boolean {
        val ok = smallModelFile.isFile && smallModelFile.length() > 1_000_000L
        _status.value = if (ok) {
            BeatWeaveModelStatus.Installed(smallModelFile.length())
        } else {
            BeatWeaveModelStatus.NotInstalled
        }
        return ok
    }

    fun getVerifiedModelFile(): File? {
        return if (smallModelFile.isFile && smallModelFile.length() > 1_000_000L) smallModelFile else null
    }

    suspend fun downloadSmallModel(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            _status.value = BeatWeaveModelStatus.Downloading(0.05f, "Connecting to BeatWeave release...")
            val url = URL(MODEL_BUNDLE_URL)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 45_000
                setRequestProperty("User-Agent", "VinChord/${BuildConfig.VERSION_NAME} (https://github.com/ggpandas-netizen/VinChord; Vinchord.official@gmail.com)")
            }
            val tmpFile = File(modelDir, "${BeatThisModelVariant.SMALL0.assetFileName}.tmp")
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $code)")
                }
                var extracted = false
                ZipInputStream(conn.inputStream.buffered()).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (!entry.isDirectory && entry.name.endsWith(BeatThisModelVariant.SMALL0.assetFileName)) {
                            val expectedSize = entry.size.takeIf { it > 0L } ?: EXPECTED_SMALL0_BYTES
                            val digest = MessageDigest.getInstance("SHA-256")
                            var totalRead = 0L
                            FileOutputStream(tmpFile).use { fos ->
                                val buf = ByteArray(32 * 1024)
                                while (true) {
                                    val n = zis.read(buf)
                                    if (n <= 0) break
                                    fos.write(buf, 0, n)
                                    digest.update(buf, 0, n)
                                    totalRead += n
                                    val frac = (totalRead.toFloat() / expectedSize.toFloat()).coerceIn(0.05f, 0.95f)
                                    _status.value = BeatWeaveModelStatus.Downloading(
                                        frac,
                                        "Downloading beat-this-small0.onnx (${totalRead / 1_048_576} / 9 MB)..."
                                    )
                                }
                            }
                            val sha = digest.digest().joinToString("") { "%02x".format(it) }
                            if (sha != BeatThisModelVariant.SMALL0.sha256) {
                                tmpFile.delete()
                                throw SecurityException("SHA-256 verification failed ($sha)")
                            }
                            if (smallModelFile.exists()) smallModelFile.delete()
                            if (!tmpFile.renameTo(smallModelFile)) {
                                tmpFile.copyTo(smallModelFile, overwrite = true)
                                tmpFile.delete()
                            }
                            extracted = true
                            break
                        }
                    }
                }
                if (!extracted) {
                    throw IllegalStateException("beat-this-small0.onnx not found in release bundle")
                }
                VinChordLogger.log("AUTOMIX", "BeatWeave small0 model installed & SHA-256 verified (${smallModelFile.length()} bytes)")
                _status.value = BeatWeaveModelStatus.Installed(smallModelFile.length())
                smallModelFile
            } finally {
                if (tmpFile.exists()) tmpFile.delete()
                conn.disconnect()
            }
        }.onFailure { err ->
            VinChordLogger.log("AUTOMIX", "BeatWeave model download failed: ${err.message}")
            _status.value = BeatWeaveModelStatus.Error(err.message ?: "Download failed")
        }
    }

    fun deleteModel() {
        runCatching { if (smallModelFile.exists()) smallModelFile.delete() }
        _status.value = BeatWeaveModelStatus.NotInstalled
    }

    companion object {
        private const val EXPECTED_SMALL0_BYTES = 9_470_458L
        private const val MODEL_BUNDLE_URL =
            "https://github.com/adrielGGmotion/BeatWeave/releases/download/v0.10.0/BeatWeave-models-0.10.0.zip"
    }
}
