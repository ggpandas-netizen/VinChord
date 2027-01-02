package com.vinchord.player.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.bitmapConfig
import coil3.request.crossfade
import com.vinchord.player.library.ArtPyramidCache
import java.util.concurrent.ConcurrentHashMap

/**
 * Standardized VinChord artwork decode buckets:
 * - [THUMB_160]: 160px RGB_565 hardware bitmaps (~50 KB each) for list rows, search rows, Up Next & avatars.
 * - [GRID_320]: 320px RGB_565 hardware bitmaps (~205 KB each) for grids, Home shelves, playlist covers & 3D Crate stack.
 * - [HERO_720]: 720px full 32-bit ARGB_8888 hardware bitmaps for Player LP sleeve, Bridge & spotlighted 3D Crate hero.
 */
enum class VinylArtBucket(
    val px: Int,
    val bitmapConfig: Bitmap.Config
) {
    THUMB_160(160, Bitmap.Config.RGB_565),
    GRID_240(240, Bitmap.Config.RGB_565),
    GRID_320(320, Bitmap.Config.RGB_565),
    GRID_440(440, Bitmap.Config.RGB_565),
    HERO_720(720, Bitmap.Config.ARGB_8888)
}

/**
 * Scales grid thumbnail decode resolution smoothly to match tile size:
 * - 4+ columns (small tiles): 160 px RGB_565 (~50 KB, ultra-fast decode & upload)
 * - 3 columns (medium tiles): 240 px RGB_565 (~115 KB)
 * - 2 columns (large tiles): 440 px RGB_565 (~387 KB, crisp detail)
 */
fun adaptiveGridArtBucket(columns: Int, screenWidthDp: Int = 390): VinylArtBucket {
    val safeCols = columns.coerceAtLeast(1)
    val approxTileDp = ((screenWidthDp - 40).coerceAtLeast(180)) / safeCols
    return when {
        approxTileDp >= 240 -> VinylArtBucket.HERO_720
        approxTileDp >= 165 -> VinylArtBucket.GRID_440
        approxTileDp >= 125 -> VinylArtBucket.GRID_320
        approxTileDp >= 95 -> VinylArtBucket.GRID_240
        else -> VinylArtBucket.THUMB_160
    }
}

fun vinylArtCacheKey(uri: String, bucket: VinylArtBucket): String = "$uri::${bucket.px}"

/**
 * Tracks in-flight prefetch requests per UI scroll surface (`scopeKey`) so when the user
 * scrolls past items or reverses direction, stale off-screen decodes are cancelled immediately
 * instead of clogging Coil's decoder threads behind visible artwork.
 */
private val activePrefetchScopes = ConcurrentHashMap<String, ConcurrentHashMap<String, Disposable>>()

fun cancelVinylArtPrefetch(scopeKey: String) {
    val map = activePrefetchScopes.remove(scopeKey) ?: return
    map.values.forEach { runCatching { it.dispose() } }
    map.clear()
}

fun buildVinylArtRequest(
    context: Context,
    uri: String,
    bucket: VinylArtBucket,
    placeholderBucket: VinylArtBucket? = null,
    crossfadeMs: Int = 0
): ImageRequest {
    val key = vinylArtCacheKey(uri, bucket)
    val resolvedModel = AvatarCatalog.resolveCoilModel(uri) ?: ArtPyramidCache.resolveBucketUri(uri, bucket.px, context)
    val memCache = context.imageLoader.memoryCache
    val targetInRam = memCache?.get(MemoryCache.Key(key)) != null

    val builder = ImageRequest.Builder(context)
        .data(resolvedModel)
        .size(bucket.px)
        .bitmapConfig(bucket.bitmapConfig)
        .allowRgb565(bucket.bitmapConfig == Bitmap.Config.RGB_565)
        .allowHardware(true)
        .memoryCacheKey(key)
        .diskCacheKey(key)

    // Instant 0ms draw when already warm in RAM; subtle crossfade only on cold decode so
    // artwork never flashes blank cardboard or pops abruptly on track changes.
    if (crossfadeMs > 0 && !targetInRam) {
        builder.crossfade(crossfadeMs)
    } else {
        builder.crossfade(false)
    }

    // Probe RAM cache in descending resolution order so transitioning or scrolling back
    // renders immediately from any warm tier with zero blank flash.
    val candidateOrder = listOfNotNull(
        placeholderBucket,
        VinylArtBucket.HERO_720,
        VinylArtBucket.GRID_440,
        VinylArtBucket.GRID_320,
        VinylArtBucket.GRID_240,
        VinylArtBucket.THUMB_160
    ).distinct().filter { it != bucket }

    val cachedPlaceholderKey = candidateOrder
        .map { MemoryCache.Key(vinylArtCacheKey(uri, it)) }
        .firstOrNull { memCache?.get(it) != null }
        ?: placeholderBucket?.takeIf { it != bucket }?.let { MemoryCache.Key(vinylArtCacheKey(uri, it)) }

    if (cachedPlaceholderKey != null) {
        builder.placeholderMemoryCacheKey(cachedPlaceholderKey)
    }
    return builder.build()
}

@Composable
fun rememberVinylArtRequest(
    uri: String,
    bucket: VinylArtBucket,
    placeholderBucket: VinylArtBucket? = null,
    crossfadeMs: Int = 0
): ImageRequest {
    val context = LocalContext.current
    return remember(uri, bucket, placeholderBucket, crossfadeMs) {
        buildVinylArtRequest(context, uri, bucket, placeholderBucket, crossfadeMs)
    }
}

/**
 * Bidirectional, cancellable RAM/disk prefetch for upcoming & recently passed scroll items or Up Next queue tracks.
 * When [scopeKey] is provided, any previously queued prefetch in that scope outside the current [uris]
 * window is disposed immediately so visible items always decode first.
 */
fun prefetchVinylArt(
    context: Context,
    uris: List<String>,
    bucket: VinylArtBucket,
    scopeKey: String? = null
) {
    val distinctUris = uris.asSequence().filter { it.isNotBlank() }.distinct().toList()
    if (distinctUris.isEmpty()) {
        if (scopeKey != null) cancelVinylArtPrefetch(scopeKey)
        return
    }
    val loader = context.imageLoader
    val memCache = loader.memoryCache
    val scopeMap = scopeKey?.let { activePrefetchScopes.computeIfAbsent(it) { ConcurrentHashMap() } }

    if (scopeMap != null) {
        val desiredKeys = distinctUris.mapTo(HashSet(distinctUris.size)) { vinylArtCacheKey(it, bucket) }
        val staleKeys = scopeMap.keys.filter { it !in desiredKeys }
        staleKeys.forEach { k ->
            scopeMap.remove(k)?.let { runCatching { it.dispose() } }
        }
    }

    distinctUris.forEach { uri ->
        // Ensure persistent WebP thumbnail tier is baked on disk (LIFO prioritized)
        ArtPyramidCache.resolveBucketUri(uri, bucket.px, context)
        val cacheKeyStr = vinylArtCacheKey(uri, bucket)
        val memKey = MemoryCache.Key(cacheKeyStr)
        if (memCache?.get(memKey) == null) {
            if (scopeMap == null || !scopeMap.containsKey(cacheKeyStr)) {
                val disposable = loader.enqueue(buildVinylArtRequest(context, uri, bucket))
                if (scopeMap != null) {
                    scopeMap[cacheKeyStr] = disposable
                }
            }
        } else {
            scopeMap?.remove(cacheKeyStr)
        }
    }
}
