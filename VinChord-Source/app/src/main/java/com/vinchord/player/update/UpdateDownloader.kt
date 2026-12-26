package com.vinchord.player.update

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException


internal fun isValidResumedContentRange(
    header: String?,
    resumeOffset: Long,
    expectedSize: Long,
    responseLength: Long
): Boolean {
    val match = Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+)$", RegexOption.IGNORE_CASE)
        .matchEntire(header?.trim().orEmpty()) ?: return false
    val start = match.groupValues[1].toLongOrNull() ?: return false
    val end = match.groupValues[2].toLongOrNull() ?: return false
    val total = match.groupValues[3].toLongOrNull() ?: return false
    if (end < start) return false
    val rangeLength = end - start + 1L
    return start == resumeOffset &&
        end == expectedSize - 1L &&
        total == expectedSize &&
        (responseLength <= 0L || responseLength == rangeLength)
}

/**
 * Streams signed VinChord update APKs into app-private storage (filesDir/updates/)
 * with space checks, HTTP Range resume after interruptions, duplicate-download avoidance,
 * and automatic 5-point security verification on completion.
 */
class UpdateDownloader(
    context: Context,
    private val verifier: ApkSecurityVerifier
) {
    private val appContext = context.applicationContext
    private val updatesDir: File = File(appContext.filesDir, "updates")

    companion object {
        private const val SAFETY_MARGIN_BYTES = 32L * 1024L * 1024L // 32 MB free headroom
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val BUFFER_BYTES = 32 * 1024
        private const val PROGRESS_EMIT_INTERVAL_MS = 60L
    }

    fun targetApkFile(manifest: UpdateManifest): File {
        val abiSuffix = manifest.selectedAbi
            .takeIf { it.isNotBlank() }
            ?.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            ?.let { "_$it" }
            .orEmpty()
        val safeName = "vinchord_update_${manifest.versionCode}${abiSuffix}.apk"
        return File(updatesDir, safeName)
    }

    fun deleteDownloadedApks() {
        runCatching {
            if (updatesDir.exists()) {
                updatesDir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    fun deleteApkFile(path: String) {
        if (path.isBlank()) return
        runCatching { File(path).delete() }
    }

    suspend fun downloadAndVerify(
        manifest: UpdateManifest,
        installedVersionCode: Int,
        onState: (UpdateDownloadState) -> Unit
    ): UpdateDownloadState = withContext(Dispatchers.IO) {
        if (!UpdateManifest.isValidHttpsUrl(manifest.apkUrl)) {
            val err = UpdateDownloadState.Error(
                message = "Update APK URL is invalid or does not use HTTPS.",
                canRetry = false
            )
            onState(err)
            return@withContext err
        }

        if (!updatesDir.exists()) {
            updatesDir.mkdirs()
        }

        val finalFile = targetApkFile(manifest)
        val partFile = File(updatesDir, "${finalFile.name}.part")

        // Avoid re-downloading if a verified copy of this exact APK is already on disk
        if (finalFile.exists() && finalFile.length() == manifest.apkSizeBytes) {
            onState(UpdateDownloadState.Verifying(manifest.apkFileName))
            val existingCheck = verifier.verify(finalFile, manifest, installedVersionCode)
            if (existingCheck.valid) {
                val ready = UpdateDownloadState.ReadyToInstall(
                    filePath = finalFile.absolutePath,
                    manifest = manifest,
                    verification = existingCheck
                )
                onState(ready)
                return@withContext ready
            } else {
                // Remove stale or tampered file before fresh download
                finalFile.delete()
            }
        }

        // Remove older cached APKs for other versions to reclaim space
        updatesDir.listFiles()?.forEach { f ->
            if (f.name != finalFile.name && f.name != partFile.name) {
                f.delete()
            }
        }

        // Check available internal storage before downloading
        val existingPartBytes = if (partFile.exists()) partFile.length() else 0L
        val remainingNeeded = (manifest.apkSizeBytes - existingPartBytes).coerceAtLeast(0L) + SAFETY_MARGIN_BYTES
        val availableBytes = runCatching { StatFs(updatesDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (availableBytes < remainingNeeded) {
            val needMb = (remainingNeeded / (1024L * 1024L)).coerceAtLeast(1L)
            val err = UpdateDownloadState.Error(
                message = "Not enough free storage to download this update (need at least ${needMb} MB free).",
                canRetry = true
            )
            onState(err)
            return@withContext err
        }

        var conn: HttpURLConnection? = null
        try {
            var resumeOffset = if (partFile.exists() && partFile.length() in 1 until manifest.apkSizeBytes) {
                partFile.length()
            } else {
                partFile.delete()
                0L
            }

            conn = (URL(manifest.apkUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "VinChord-Android")
                if (resumeOffset > 0L) {
                    setRequestProperty("Range", "bytes=$resumeOffset-")
                }
            }

            val code = conn.responseCode
            val appendMode = when {
                code == HttpURLConnection.HTTP_PARTIAL && resumeOffset > 0L -> {
                    // A 206 response is safe to append only when the server confirms
                    // the exact byte range and total object size requested.
                    val validRange = isValidResumedContentRange(
                        header = conn.getHeaderField("Content-Range"),
                        resumeOffset = resumeOffset,
                        expectedSize = manifest.apkSizeBytes,
                        responseLength = conn.contentLengthLong
                    )
                    if (!validRange) {
                        partFile.delete()
                        val err = UpdateDownloadState.Error(
                            message = "Server returned an invalid resume range. The partial download was reset; tap Retry.",
                            canRetry = true
                        )
                        onState(err)
                        return@withContext err
                    }
                    true
                }
                code == HttpURLConnection.HTTP_OK -> {
                    resumeOffset = 0L
                    false
                }
                code == 416 -> {
                    // Range not satisfiable: reset partial file and fail retryably
                    partFile.delete()
                    val err = UpdateDownloadState.Error(
                        message = "Interrupted download could not be resumed. Tap Retry to download again.",
                        canRetry = true
                    )
                    onState(err)
                    return@withContext err
                }
                else -> {
                    val err = UpdateDownloadState.Error(
                        message = "Download failed (HTTP $code). Check your connection and try again.",
                        canRetry = true
                    )
                    onState(err)
                    return@withContext err
                }
            }

            val contentLen = conn.contentLengthLong
            val totalBytes = when {
                appendMode && contentLen > 0L -> resumeOffset + contentLen
                contentLen > 0L -> contentLen
                else -> manifest.apkSizeBytes
            }

            var downloaded = resumeOffset
            var lastEmitMs = 0L
            onState(UpdateDownloadState.Downloading(downloaded, totalBytes, manifest.apkFileName))

            val buffer = ByteArray(BUFFER_BYTES)
            conn.inputStream.use { input ->
                FileOutputStream(partFile, appendMode).use { output ->
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || downloaded >= totalBytes) {
                            lastEmitMs = now
                            onState(UpdateDownloadState.Downloading(downloaded, totalBytes, manifest.apkFileName))
                        }
                    }
                    output.flush()
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            // Mandatory 5-point security verification before exposing APK for install
            onState(UpdateDownloadState.Verifying(manifest.apkFileName))
            val verification = verifier.verify(finalFile, manifest, installedVersionCode)
            if (!verification.valid) {
                // Never leave a failed/unverified APK on disk
                finalFile.delete()
                val err = UpdateDownloadState.Error(
                    message = verification.failureReason ?: "APK verification failed.",
                    canRetry = true
                )
                onState(err)
                return@withContext err
            }

            val ready = UpdateDownloadState.ReadyToInstall(
                filePath = finalFile.absolutePath,
                manifest = manifest,
                verification = verification
            )
            onState(ready)
            ready
        } catch (ce: CancellationException) {
            // Preserve .part file for resume on retry
            onState(UpdateDownloadState.Idle)
            throw ce
        } catch (_: UnknownHostException) {
            val err = UpdateDownloadState.Error(
                message = "Connection lost. Tap Retry to resume the download.",
                canRetry = true
            )
            onState(err)
            err
        } catch (_: SocketTimeoutException) {
            val err = UpdateDownloadState.Error(
                message = "Download timed out. Tap Retry to resume.",
                canRetry = true
            )
            onState(err)
            err
        } catch (e: IOException) {
            val err = UpdateDownloadState.Error(
                message = e.localizedMessage?.take(140) ?: "Download interrupted. Tap Retry to resume.",
                canRetry = true
            )
            onState(err)
            err
        } finally {
            conn?.disconnect()
        }
    }
}
