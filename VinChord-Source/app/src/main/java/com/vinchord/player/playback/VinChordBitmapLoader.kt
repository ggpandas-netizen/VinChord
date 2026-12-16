package com.vinchord.player.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import com.vinchord.player.library.ArtPyramidCache
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Loads high-resolution (>= 512px) album artwork bitmaps for Media3 MediaSession notifications,
 * lock screen media controls, Bluetooth AVRCP, and OEM media pills (Fluid Cloud / Live Alerts / Now Bar).
 */
@OptIn(UnstableApi::class)
class VinChordBitmapLoader(
    private val context: Context
) : BitmapLoader {

    private val executor: ListeningExecutorService =
        MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun supportsMimeType(mimeType: String): Boolean {
        return mimeType.startsWith("image/")
    }

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        return executor.submit<Bitmap> {
            val raw = decodeSampledBytes(data)
                ?: throw IOException("Could not decode artwork byte array")
            ensureNotificationResolution(raw)
        }
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        return executor.submit<Bitmap> {
            val decoded = decodeFromUri(uri)
                ?: throw IOException("Could not load artwork from $uri")
            ensureNotificationResolution(decoded)
        }
    }

    private fun decodeFromUri(uri: Uri): Bitmap? {
        if (uri.scheme == "file") {
            val pyramidUri = Uri.parse(ArtPyramidCache.resolveBucketUri(uri.toString(), TARGET_MAX_PX))
            val path = pyramidUri.path ?: uri.path ?: return null
            val file = File(path)
            if (file.exists()) {
                return decodeSampledFile(file)
            }
            return null
        }

        // Standard content:// image or MediaStore album art URI (OOM-safe sampled decode)
        val direct = runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) decodeSampledBytes(bytes) else null
        }.getOrNull()
        if (direct != null) return direct

        // Fallback: embedded cover art inside an audio content:// URI
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val art = retriever.embeddedPicture
                if (art != null) BitmapFactory.decodeByteArray(art, 0, art.size) else null
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
    }

    private fun decodeSampledBytes(data: ByteArray): Bitmap? {
        if (data.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        val maxDim = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / (sample * 2) >= TARGET_MAX_PX) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    }

    private fun decodeSampledFile(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val maxDim = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / (sample * 2) >= TARGET_MAX_PX) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun ensureNotificationResolution(src: Bitmap): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val minDim = minOf(w, h)
        val maxDim = max(w, h)

        return when {
            minDim < TARGET_MIN_PX -> {
                val scale = TARGET_MIN_PX.toFloat() / minDim.toFloat()
                val nw = (w * scale).roundToInt().coerceAtMost(TARGET_MAX_PX)
                val nh = (h * scale).roundToInt().coerceAtMost(TARGET_MAX_PX)
                Bitmap.createScaledBitmap(src, nw, nh, true)
            }
            maxDim > TARGET_MAX_PX -> {
                val scale = TARGET_MAX_PX.toFloat() / maxDim.toFloat()
                val nw = (w * scale).roundToInt().coerceAtLeast(1)
                val nh = (h * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(src, nw, nh, true)
            }
            else -> src
        }
    }

    fun release() {
        executor.shutdownNow()
    }

    companion object {
        private const val TARGET_MIN_PX = 512
        private const val TARGET_MAX_PX = 1024
    }
}
