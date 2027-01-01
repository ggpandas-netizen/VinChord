package com.vinchord.player.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Persistent, app-private `.nomedia` WebP thumbnail pyramid cache:
 * - Lives strictly inside `context.filesDir` (`thumb_cache/` & `art_cache/`), so Android
 *   automatically wipes every byte on uninstall while keeping thumbnails safe from OS
 *   cache-cleaner evictions between launches.
 * - Covers BOTH embedded `file://.../art_cache/<hash>.<ext>` files AND MediaStore
 *   `content://media/external/audio/albumart/...` / `custom_artwork/` URIs.
 * - Two pre-scaled tiers per artwork:
 *     `<stem>_s.webp`: 256 px lossy WebP (q=82) for list thumbs & album grids (THUMB_160 / GRID_320).
 *     `<stem>_m.webp`: 768 px lossy WebP (q=88) for Player LP sleeve, Hero & widgets (HERO_720).
 * - Uses an async startup filename index (`knownFiles`) so UI composition resolves cached
 *   thumbnails in O(1) RAM with zero main-thread `File.exists()` syscalls, and runs backfill
 *   on a low-priority 2-thread daemon pool so startup library scans & OTA checks stay uncontested.
 */
object ArtPyramidCache {
    const val SMALL_PX = 256
    const val MEDIUM_PX = 768
    private const val SMALL_QUALITY = 82
    private const val MEDIUM_QUALITY = 88

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var thumbCacheDir: File? = null

    private val indexReady = AtomicBoolean(false)
    private val initialized = AtomicBoolean(false)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val knownFiles = ConcurrentHashMap.newKeySet<String>()
    private val resolvedTierCache = ConcurrentHashMap<String, String>()

    // LIFO work queue: newly scrolled-into-view covers jump straight to the front instead of
    // waiting behind hundreds of off-screen tracks from earlier fast flings.
    private val lifoQueue = object : LinkedBlockingDeque<Runnable>() {
        override fun offer(e: Runnable): Boolean = offerFirst(e)
        override fun put(e: Runnable) = putFirst(e)
        override fun offer(e: Runnable, timeout: Long, unit: TimeUnit): Boolean = offerFirst(e, timeout, unit)
        override fun add(e: Runnable): Boolean {
            addFirst(e)
            return true
        }
    }

    private val worker = ThreadPoolExecutor(
        3,
        3,
        30L,
        TimeUnit.SECONDS,
        lifoQueue
    ) { r ->
        Thread(r, "vinchord-art-pyramid").apply {
            priority = Thread.NORM_PRIORITY - 1
            isDaemon = true
        }
    }.apply { allowCoreThreadTimeOut(true) }

    /**
     * Initializes app-private `.nomedia` cache directories and warms up the in-memory
     * filename index on a low-priority background thread (non-blocking on startup).
     */
    fun initialize(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (!initialized.compareAndSet(false, true)) return

        val thumbs = File(app.filesDir, "thumb_cache")
        thumbCacheDir = thumbs

        worker.execute {
            runCatching {
                thumbs.mkdirs()
                ensureNoMedia(thumbs)
                val artDir = File(app.filesDir, "art_cache")
                if (artDir.exists()) ensureNoMedia(artDir)
                val customDir = File(app.filesDir, "custom_artwork")
                if (customDir.exists()) ensureNoMedia(customDir)

                thumbs.list()?.forEach { name ->
                    if (name.endsWith(".webp")) knownFiles.add("t:$name")
                }
                artDir.list()?.forEach { name ->
                    if (name.endsWith(".webp")) knownFiles.add("a:$name")
                }
            }
            indexReady.set(true)
        }
    }

    fun ensureNoMedia(dir: File) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val marker = File(dir, ".nomedia")
            if (!marker.exists()) marker.createNewFile()
        }
    }

    /**
     * Resolves an artwork URI (`file://.../art_cache/...`, `content://...`, or `custom_artwork/`)
     * to its pre-scaled WebP thumbnail if already persisted on disk; otherwise queues low-priority
     * background generation and returns [uri] immediately.
     */
    fun resolveBucketUri(uri: String, maxPx: Int, context: Context? = null): String {
        if (uri.isBlank()) return uri
        val tierSuffix = when {
            maxPx <= 320 -> "_s"
            maxPx <= 768 -> "_m"
            else -> return uri
        }
        val cacheKey = "$uri::$tierSuffix"
        resolvedTierCache[cacheKey]?.let { return it }

        val ctx = context?.applicationContext ?: appContext
        if (ctx != null && !initialized.get()) {
            initialize(ctx)
        }

        // Fast path 1: existing file://.../art_cache/<hash>.<ext>
        if (uri.startsWith("file://") && uri.contains("/art_cache/")) {
            val origPath = runCatching { Uri.parse(uri).path }.getOrNull() ?: return uri
            val origFile = File(origPath)
            val stem = extractBaseHashStem(origFile.name) ?: return uri
            val dir = origFile.parentFile ?: return uri
            val fileName = "${stem}${tierSuffix}.webp"
            val desired = File(dir, fileName)

            val existsOnDisk = if (indexReady.get()) {
                knownFiles.contains("a:$fileName")
            } else {
                desired.exists() && desired.length() > 32L
            }
            if (existsOnDisk) {
                val resolved = Uri.fromFile(desired).toString()
                cacheResolved(cacheKey, resolved)
                return resolved
            }
            ensurePyramidAsync(origFile)
            return uri
        }

        // Fast path 2: MediaStore content:// URIs & custom_artwork files -> filesDir/thumb_cache/
        if (uri.startsWith("content://") || (uri.startsWith("file://") && uri.contains("/custom_artwork/"))) {
            val dir = thumbCacheDir ?: ctx?.let { File(it.filesDir, "thumb_cache") } ?: return uri
            val stem = hashUriStem(uri)
            val fileName = "${stem}${tierSuffix}.webp"
            val desired = File(dir, fileName)

            val existsOnDisk = if (indexReady.get()) {
                knownFiles.contains("t:$fileName")
            } else {
                desired.exists() && desired.length() > 32L
            }
            if (existsOnDisk) {
                val resolved = Uri.fromFile(desired).toString()
                cacheResolved(cacheKey, resolved)
                return resolved
            }
            if (ctx != null) {
                ensureContentPyramidAsync(ctx, uri, dir, stem)
            }
            return uri
        }

        return uri
    }

    /**
     * Surgically evicts cached WebP tiers for a single artwork URI (called when LocalMusicScanner
     * detects a modified track or custom artwork update).
     */
    fun evictUri(uri: String) {
        if (uri.isBlank()) return
        resolvedTierCache.remove("$uri::_s")
        resolvedTierCache.remove("$uri::_m")

        if (uri.startsWith("file://") && uri.contains("/art_cache/")) {
            val origPath = runCatching { Uri.parse(uri).path }.getOrNull() ?: return
            val origFile = File(origPath)
            val stem = extractBaseHashStem(origFile.name) ?: return
            val dir = origFile.parentFile ?: return
            for (suffix in arrayOf("_s", "_m")) {
                val name = "${stem}${suffix}.webp"
                knownFiles.remove("a:$name")
                runCatching { File(dir, name).delete() }
            }
        } else if (uri.startsWith("content://") || (uri.startsWith("file://") && uri.contains("/custom_artwork/"))) {
            val dir = thumbCacheDir ?: return
            val stem = hashUriStem(uri)
            for (suffix in arrayOf("_s", "_m")) {
                val name = "${stem}${suffix}.webp"
                knownFiles.remove("t:$name")
                runCatching { File(dir, name).delete() }
            }
        }
    }

    fun ensurePyramidAsync(originalFile: File) {
        val stem = extractBaseHashStem(originalFile.name) ?: return
        val dir = originalFile.parentFile ?: return
        val smallName = "${stem}_s.webp"
        val mediumName = "${stem}_m.webp"
        if (knownFiles.contains("a:$smallName") && knownFiles.contains("a:$mediumName")) return
        if (!inFlight.add("a:$stem")) return

        worker.execute {
            try {
                ensureNoMedia(dir)
                val small = File(dir, smallName)
                val medium = File(dir, mediumName)
                generatePyramidSync(originalFile, small, medium)
                val origUri = Uri.fromFile(originalFile).toString()
                if (small.exists() && small.length() > 32L) {
                    knownFiles.add("a:$smallName")
                    cacheResolved("$origUri::_s", Uri.fromFile(small).toString())
                }
                if (medium.exists() && medium.length() > 32L) {
                    knownFiles.add("a:$mediumName")
                    cacheResolved("$origUri::_m", Uri.fromFile(medium).toString())
                }
            } catch (_: Throwable) {
                // Non-fatal: caller gracefully falls back to original file
            } finally {
                inFlight.remove("a:$stem")
            }
        }
    }

    private fun ensureContentPyramidAsync(context: Context, uriString: String, dir: File, stem: String) {
        val smallName = "${stem}_s.webp"
        val mediumName = "${stem}_m.webp"
        if (knownFiles.contains("t:$smallName") && knownFiles.contains("t:$mediumName")) return
        if (!inFlight.add("t:$stem")) return

        worker.execute {
            try {
                ensureNoMedia(dir)
                val small = File(dir, smallName)
                val medium = File(dir, mediumName)
                if (small.exists() && small.length() > 32L && medium.exists() && medium.length() > 32L) {
                    knownFiles.add("t:$smallName")
                    knownFiles.add("t:$mediumName")
                    return@execute
                }
                val parsed = Uri.parse(uriString)
                val rawBytes = if (uriString.startsWith("file://")) {
                    parsed.path?.let { File(it) }?.takeIf { it.exists() && it.length() > 32L }?.readBytes()
                } else {
                    context.contentResolver.openInputStream(parsed)?.use { it.readBytes() }
                } ?: return@execute
                if (rawBytes.size < 32) return@execute

                generatePyramidFromBytesSync(rawBytes, small, medium)
                if (small.exists() && small.length() > 32L) {
                    knownFiles.add("t:$smallName")
                    cacheResolved("$uriString::_s", Uri.fromFile(small).toString())
                }
                if (medium.exists() && medium.length() > 32L) {
                    knownFiles.add("t:$mediumName")
                    cacheResolved("$uriString::_m", Uri.fromFile(medium).toString())
                }
            } catch (_: Throwable) {
                // Non-fatal: Coil still decodes original URI directly
            } finally {
                inFlight.remove("t:$stem")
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

        if (!smallOut.exists() || smallOut.length() <= 32L) {
            renderTierFromFile(originalFile, srcW, srcH, SMALL_PX, SMALL_QUALITY, smallOut)
        }
        if (!mediumOut.exists() || mediumOut.length() <= 32L) {
            renderTierFromFile(originalFile, srcW, srcH, MEDIUM_PX, MEDIUM_QUALITY, mediumOut)
        }
    }

    private fun generatePyramidFromBytesSync(rawBytes: ByteArray, smallOut: File, mediumOut: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return

        if (!smallOut.exists() || smallOut.length() <= 32L) {
            renderTierFromBytes(rawBytes, srcW, srcH, SMALL_PX, SMALL_QUALITY, smallOut)
        }
        if (!mediumOut.exists() || mediumOut.length() <= 32L) {
            renderTierFromBytes(rawBytes, srcW, srcH, MEDIUM_PX, MEDIUM_QUALITY, mediumOut)
        }
    }

    private fun renderTierFromFile(
        originalFile: File,
        srcW: Int,
        srcH: Int,
        targetPx: Int,
        quality: Int,
        outFile: File
    ) {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(srcW, srcH, targetPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(originalFile.absolutePath, opts) ?: return
        scaleAndWriteWebp(decoded, targetPx, quality, outFile)
    }

    private fun renderTierFromBytes(
        rawBytes: ByteArray,
        srcW: Int,
        srcH: Int,
        targetPx: Int,
        quality: Int,
        outFile: File
    ) {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(srcW, srcH, targetPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return
        scaleAndWriteWebp(decoded, targetPx, quality, outFile)
    }

    private fun computeSampleSize(srcW: Int, srcH: Int, targetPx: Int): Int {
        val maxDim = max(srcW, srcH)
        var sample = 1
        while (maxDim / (sample * 2) >= targetPx) {
            sample *= 2
        }
        return sample
    }

    @Suppress("DEPRECATION")
    private fun scaleAndWriteWebp(decoded: Bitmap, targetPx: Int, quality: Int, outFile: File) {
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

    private fun cacheResolved(cacheKey: String, resolved: String) {
        if (resolvedTierCache.size > 4_000) resolvedTierCache.clear()
        resolvedTierCache[cacheKey] = resolved
    }

    private fun hashUriStem(uri: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun extractBaseHashStem(fileName: String): String? {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0) return null
        val stem = fileName.substring(0, dot)
        if (stem.endsWith("_s") || stem.endsWith("_m") || stem.endsWith(".tmp")) return null
        return stem
    }
}
