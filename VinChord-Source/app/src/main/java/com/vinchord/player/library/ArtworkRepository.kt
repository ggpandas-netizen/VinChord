package com.vinchord.player.library

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ArtworkRepository(private val context: Context) {

    private val artworkDir: File
        get() = File(context.filesDir, "custom_artwork").apply { mkdirs(); ArtPyramidCache.ensureNoMedia(this) }

    suspend fun saveCustomImage(sourceUri: Uri, prefix: String, id: Long): String? = withContext(Dispatchers.IO) {
        runCatching {
            val outFile = File(artworkDir, "${prefix}_${id}_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            Uri.fromFile(outFile).toString()
        }.getOrNull()
    }

    suspend fun saveCustomBytes(jpegBytes: ByteArray, prefix: String, id: Long): String? = withContext(Dispatchers.IO) {
        if (jpegBytes.isEmpty()) return@withContext null
        runCatching {
            val outFile = File(artworkDir, "${prefix}_${id}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { output ->
                output.write(jpegBytes)
                output.flush()
            }
            Uri.fromFile(outFile).toString()
        }.getOrNull()
    }

    fun deleteLocalFileIfOwned(uriString: String) {
        if (uriString.isBlank()) return
        runCatching {
            val file = File(Uri.parse(uriString).path ?: return)
            if (file.exists() && file.parentFile?.canonicalPath == artworkDir.canonicalPath) {
                file.delete()
            }
        }
    }
}
