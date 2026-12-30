package io.github.krrish1411.aerogallery.ui.components

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision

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
