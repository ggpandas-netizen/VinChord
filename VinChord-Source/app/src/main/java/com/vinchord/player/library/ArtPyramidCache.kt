package com.vinchord.player.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Content-addressed WebP thumbnail pyramid sitting next to original cached artwork
 * (`art_cache/<hash>.<ext>`):
 * - `<hash>_s.webp`: 256 px lossy WebP (q=82) for list thumbs & album grids (THUMB_160 / GRID_320).
 * - `<hash>_m.webp`: 768 px lossy WebP (q=88) for Player LP sleeve, Hero & notifications (HERO_720).
 *
 * Uses atomic temp-file writes, a bounded 2-thread background worker, and an in-memory
 * resolved-URI cache so UI composition never hits main-thread `File.exists()` stats repeatedly.
 */
object ArtPyramidCache {
    const val SMALL_PX = 256
    const val MEDIUM_PX = 768
    private const val SMALL_QUALITY = 82
    private const val MEDIUM_QUALITY = 88

    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val resolvedTierCache = ConcurrentHashMap<String, String>()
    private val worker = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "vinchord-art-pyramid").apply {
            priority = Thread.NORM_PRIORITY - 1
            isDaemon = true
        }
    }

    /**
     * Resolves a local `file://.../art_cache/<hash>.<ext>` URI to its pre-scaled WebP
     * tier if already on disk; otherwise queues background generation and returns [uri].
     */
    fun resolveBucketUri(uri: String, maxPx: Int): String {
        if (!uri.startsWith("file://") || !uri.contains("/art_cache/")) return uri
        val tierSuffix = when {
            maxPx <= 320 -> "_s"
            maxPx <= 768 -> "_m"
            else -> return uri
        }
        val cacheKey = "$uri::$tierSuffix"
        resolvedTierCache[cacheKey]?.let { return it }

        val origPath = runCatching { Uri.parse(uri).path }.getOrNull() ?: return uri
        val origFile = File(origPath)
        val stem = extractBaseHashStem(origFile.name) ?: return uri
        val dir = origFile.parentFile ?: return uri

        val desired = File(dir, "${stem}${tierSuffix}.webp")
        if (desired.exists() && desired.length() > 32L) {
            val resolved = Uri.fromFile(desired).toString()
            if (resolvedTierCache.size > 4_000) resolvedTierCache.clear()
            resolvedTierCache[cacheKey] = resolved
            return resolved
        }
        if (origFile.exists() && origFile.length() > 32L) {
            ensurePyramidAsync(origFile)
        }
        return uri
    }

    fun ensurePyramidAsync(originalFile: File) {
        val stem = extractBaseHashStem(originalFile.name) ?: return
        val dir = originalFile.parentFile ?: return
        val small = File(dir, "${stem}_s.webp")
        val medium = File(dir, "${stem}_m.webp")
        if (small.exists() && small.length() > 32L && medium.exists() && medium.length() > 32L) return
        if (!inFlight.add(stem)) return

        worker.execute {
            try {
                generatePyramidSync(originalFile, small, medium)
                val origUri = Uri.fromFile(originalFile).toString()
                if (small.exists() && small.length() > 32L) {
                    resolvedTierCache["$origUri::_s"] = Uri.fromFile(small).toString()
                }
                if (medium.exists() && medium.length() > 32L) {
                    resolvedTierCache["$origUri::_m"] = Uri.fromFile(medium).toString()
                }
            } catch (_: Throwable) {
                // Non-fatal: caller gracefully falls back to original file
            } finally {
                inFlight.remove(stem)
            }
        }
    }

    fun generatePyramidSync(originalFile: File, smallOut: File, mediumOut: File) {
        if (!originalFile.exists() || originalFile.length() < 32L) return
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(originalFile.absolutePath, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return

        if (!mediumOut.exists() || mediumOut.length() <= 32L) {
            renderTier(originalFile, srcW, srcH, MEDIUM_PX, MEDIUM_QUALITY, mediumOut)
        }
        if (!smallOut.exists() || smallOut.length() <= 32L) {
            renderTier(originalFile, srcW, srcH, SMALL_PX, SMALL_QUALITY, smallOut)
        }
    }

    @Suppress("DEPRECATION")
    private fun renderTier(
        originalFile: File,
        srcW: Int,
        srcH: Int,
        targetPx: Int,
        quality: Int,
        outFile: File
    ) {
        val maxDim = max(srcW, srcH)
        var sample = 1
        while (maxDim / (sample * 2) >= targetPx) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(originalFile.absolutePath, opts) ?: return
        var scaled: Bitmap = decoded
        try {
            val curMax = max(decoded.width, decoded.height)
            if (curMax > targetPx) {
                val ratio = targetPx.toFloat() / curMax.toFloat()
                val nw = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
                val nh = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
                scaled = Bitmap.createScaledBitmap(decoded, nw, nh, true)
            }
            val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
            val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
            tmp.outputStream().buffered().use { os ->
                scaled.compress(fmt, quality, os)
            }
            if (tmp.length() > 32L) {
                if (outFile.exists()) outFile.delete()
                tmp.renameTo(outFile)
            } else {
                tmp.delete()
            }
        } finally {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }

    private fun extractBaseHashStem(fileName: String): String? {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0) return null
        val stem = fileName.substring(0, dot)
        if (stem.endsWith("_s") || stem.endsWith("_m") || stem.endsWith(".tmp")) return null
        return stem
    }
}
