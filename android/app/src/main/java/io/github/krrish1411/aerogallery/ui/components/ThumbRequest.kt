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
    sizePx: Int,
    cacheOnly: Boolean = false,
): ImageRequest {
    val key = LocalThumbKey(
        id = item.id,
        uri = item.contentUri,
        dateModifiedSec = item.dateModifiedSec,
        isVideo = item.isVideo,
        sizePx = sizePx,
        cacheOnly = cacheOnly,
    )
    return ImageRequest.Builder(context)
        .data(key)
        .size(sizePx)
        .precision(Precision.INEXACT)
        .bitmapConfig(Bitmap.Config.RGB_565)
        .memoryCacheKey("lt_${item.id}_${item.dateModifiedSec}_$sizePx")
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.DISABLED) // L2 WebP disk cache is handled directly by LocalThumbFetcher
        .crossfade(false)
        .build()
}

@Composable
fun rememberLocalThumbRequest(
    item: MediaItem,
    sizePx: Int = 240,
    cacheOnly: Boolean = false,
): ImageRequest {
    val context = LocalContext.current
    return remember(item.id, item.dateModifiedSec, sizePx, cacheOnly) {
        buildLocalThumbRequest(context, item, sizePx, cacheOnly)
    }
}
