package com.vinchord.player.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.crossfade
import com.vinchord.player.library.ArtPyramidCache

/**
 * Standardized VinChord artwork decode buckets:
 * - [THUMB_160]: 160px ARGB_8888 hardware bitmaps for list rows, search rows, Up Next queue & avatars.
 * - [GRID_320]: 320px ARGB_8888 hardware bitmaps for 2/3/4-col grids, Home shelves & playlist covers.
 * - [HERO_720]: 720px full 32-bit ARGB_8888 hardware bitmaps for Player LP sleeve, Bridge & 3D Crate.
 */
enum class VinylArtBucket(
    val px: Int,
    val bitmapConfig: Bitmap.Config
) {
    THUMB_160(160, Bitmap.Config.ARGB_8888),
    GRID_320(320, Bitmap.Config.ARGB_8888),
    HERO_720(720, Bitmap.Config.ARGB_8888)
}

fun vinylArtCacheKey(uri: String, bucket: VinylArtBucket): String = "$uri::${bucket.px}"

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

    // Probe RAM cache in descending resolution order so transitioning from any view
    // (List THUMB_160, Grid GRID_320, or Hero HERO_720) renders immediately with zero blank flash.
    val candidateOrder = listOfNotNull(
        placeholderBucket,
        VinylArtBucket.HERO_720,
        VinylArtBucket.GRID_320,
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
 * Lightweight background RAM/disk prefetch for upcoming scroll items or Up Next queue tracks.
 */
fun prefetchVinylArt(
    context: Context,
    uris: List<String>,
    bucket: VinylArtBucket
) {
    if (uris.isEmpty()) return
    val loader = context.imageLoader
    val memCache = loader.memoryCache
    uris.asSequence()
        .filter { it.isNotBlank() }
        .distinct()
        .forEach { uri ->
            // Ensure persistent WebP thumbnail tier is baked on disk (survives updates)
            ArtPyramidCache.resolveBucketUri(uri, bucket.px, context)
            val key = MemoryCache.Key(vinylArtCacheKey(uri, bucket))
            if (memCache?.get(key) == null) {
                loader.enqueue(buildVinylArtRequest(context, uri, bucket))
            }
        }
}
