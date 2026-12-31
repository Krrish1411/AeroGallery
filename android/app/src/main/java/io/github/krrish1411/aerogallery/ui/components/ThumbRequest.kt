package io.github.krrish1411.aerogallery.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import io.github.krrish1411.aerogallery.bridge.LocalThumbKey
import io.github.krrish1411.aerogallery.bridge.ThumbTier
import io.github.krrish1411.aerogallery.data.MediaItem

/**
 * Shared downsampled, keyed thumbnail request for instant zero-reload scrolling.
 */
@Composable
fun rememberThumbRequest(
    uri: Uri,
    cacheId: String,
    sizePx: Int = 360,
): ImageRequest {
    val context = LocalContext.current
    return remember(uri, cacheId, sizePx) {
        ImageRequest.Builder(context)
            .data(uri)
            .size(sizePx)
            .precision(Precision.INEXACT)
            .memoryCacheKey("thumb_${cacheId}_$sizePx")
            .diskCacheKey("thumb_${cacheId}_$sizePx")
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            .build()
    }
}

fun buildLocalThumbRequest(
    context: Context,
    item: MediaItem,
    sizePx: Int = ThumbTier.MICRO_144.px,
    cacheOnly: Boolean = false,
    tier: ThumbTier = ThumbTier.MICRO_144,
): ImageRequest {
    val key = LocalThumbKey(
        id = item.id,
        uri = item.contentUri,
        dateModifiedSec = item.dateModifiedSec,
        isVideo = item.isVideo,
        tier = tier,
        sizePx = sizePx,
        cacheOnly = cacheOnly,
    )
    val builder = ImageRequest.Builder(context)
        .data(key)
        .size(tier.px)
        .precision(Precision.INEXACT)
        .memoryCacheKey("lt_${item.id}_${item.dateModifiedSec}_${tier.prefix}")
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.DISABLED)
        .crossfade(false)
    if (tier == ThumbTier.CRISP_384) {
        builder.placeholderMemoryCacheKey("lt_${item.id}_${item.dateModifiedSec}_${ThumbTier.MICRO_144.prefix}")
    }
    return builder.build()
}

@Composable
fun rememberLocalThumbRequest(
    item: MediaItem,
    sizePx: Int = ThumbTier.MICRO_144.px,
    cacheOnly: Boolean = false,
    tier: ThumbTier = ThumbTier.MICRO_144,
): ImageRequest {
    val context = LocalContext.current
    return remember(item.id, item.dateModifiedSec, sizePx, cacheOnly, tier) {
        buildLocalThumbRequest(context, item, sizePx, cacheOnly, tier)
    }
}

/**
 * High-resolution fullscreen request (up to 4096px, ARGB_8888, Precision.EXACT).
 * Displays the crisp 384px RAM thumbnail immediately as a 0ms placeholder.
 */
@Composable
fun rememberFullResPhotoRequest(item: MediaItem): ImageRequest {
    val context = LocalContext.current
    return remember(item.id, item.dateModifiedSec, item.width, item.height) {
        val maxTex = 4096
        val builder = ImageRequest.Builder(context)
            .data(item.contentUri)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .precision(Precision.EXACT)
            .placeholderMemoryCacheKey("lt_${item.id}_${item.dateModifiedSec}_${ThumbTier.CRISP_384.prefix}")
            .memoryCacheKey("full_${item.id}_${item.dateModifiedSec}")
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .crossfade(false)
        if (item.width > 0 && item.height > 0) {
            val scale = minOf(1f, maxTex.toFloat() / maxOf(item.width, item.height).toFloat())
            val w = (item.width * scale).toInt().coerceAtLeast(1)
            val h = (item.height * scale).toInt().coerceAtLeast(1)
            builder.size(w, h)
        } else {
            builder.size(coil3.size.Size.ORIGINAL)
        }
        builder.build()
    }
}
