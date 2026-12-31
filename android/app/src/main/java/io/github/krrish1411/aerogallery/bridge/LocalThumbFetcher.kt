package io.github.krrish1411.aerogallery.bridge

import android.content.Context
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.net.Uri
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import io.github.krrish1411.aerogallery.data.HardCacheManager
import io.github.krrish1411.aerogallery.data.MediaItem
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import okio.buffer
import okio.source
import java.io.File
import java.io.FileOutputStream

/**
 * Lightweight cache key for local MediaStore thumbnails backed by our L2 WebP disk cache.
 */
data class LocalThumbKey(
    val id: Long,
    val uri: Uri,
    val dateModifiedSec: Long,
    val isVideo: Boolean,
    val sizePx: Int,
    val cacheOnly: Boolean = false,
)

class LocalThumbKeyer : Keyer<LocalThumbKey> {
    override fun key(data: LocalThumbKey, options: Options): String =
        "lt_${data.id}_${data.dateModifiedSec}_sq256"
}

/**
 * Unified canonical 256x256 center-cropped WebP thumbnail fetcher for local `content://` URIs.
 * Requests 512px (400px for videos) from the OS hardware decoder and center-crops to ONE
 * shared 256x256 WebP (`quality = 68`, ~3.5-5 KB) so screenshots stay razor-sharp with zero
 * duplicate size files.
 */
class LocalThumbFetcher(
    private val data: LocalThumbKey,
    private val context: Context,
    private val cacheManager: HardCacheManager,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val cacheDir = cacheManager.getThumbCacheDir()
        val cacheFile = File(cacheDir, "t_${data.id}_${data.dateModifiedSec}_sq256.webp")

        // L2 Fast Path (< 1 ms)
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            cacheFile.setLastModified(System.currentTimeMillis())
            return SourceFetchResult(
                source = ImageSource(cacheFile.toOkioPath(), FileSystem.SYSTEM),
                mimeType = "image/webp",
                dataSource = DataSource.DISK,
            )
        }

        if (data.cacheOnly) {
            // Fast scrub/fling mode: never hit slow Binder IPC on a disk miss.
            return null
        }

        // L2 Miss Path: OS hardware-accelerated thumbnail decoded & center-cropped to 256x256
        val square = decodeSquareThumb(context, data.uri, data.isVideo)
        if (square != null) {
            val wroteBytes = writeAtomicWebp(square, cacheFile)
            if (wroteBytes > 0L) {
                cacheManager.onThumbWritten(wroteBytes)
            }
            return ImageFetchResult(
                image = square.asImage(),
                isSampled = true,
                dataSource = DataSource.DISK,
            )
        }

        // Fallback (e.g. JXL or unsupported format): hand raw stream to Coil decoders
        val stream = runCatching { context.contentResolver.openInputStream(data.uri) }.getOrNull()
            ?: return null
        val mime = context.contentResolver.getType(data.uri)
        return SourceFetchResult(
            source = ImageSource(stream.source().buffer(), FileSystem.SYSTEM),
            mimeType = mime,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(
        private val context: Context,
        private val cacheManager: HardCacheManager,
    ) : Fetcher.Factory<LocalThumbKey> {
        private val appContext = context.applicationContext

        override fun create(
            data: LocalThumbKey,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = LocalThumbFetcher(data, appContext, cacheManager)
    }

    companion object {
        const val CANONICAL_SQUARE_PX = 256
        private const val WEBP_QUALITY = 68

        fun cacheFileFor(
            cacheManager: HardCacheManager,
            item: MediaItem,
            @Suppress("UNUSED_PARAMETER") sizePx: Int = CANONICAL_SQUARE_PX,
        ): File = File(
            cacheManager.getThumbCacheDir(),
            "t_${item.id}_${item.dateModifiedSec}_sq256.webp",
        )

        private fun decodeSquareThumb(context: Context, uri: Uri, isVideo: Boolean): Bitmap? {
            val reqSize = if (isVideo) 400 else 512
            val raw = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(reqSize, reqSize), null)
            }.getOrNull() ?: return null

            return ThumbnailUtils.extractThumbnail(
                raw,
                CANONICAL_SQUARE_PX,
                CANONICAL_SQUARE_PX,
                ThumbnailUtils.OPTIONS_RECYCLE_INPUT,
            )
        }

        suspend fun warmSingleThumb(
            context: Context,
            cacheManager: HardCacheManager,
            item: MediaItem,
            @Suppress("UNUSED_PARAMETER") sizePx: Int = CANONICAL_SQUARE_PX,
        ): Boolean {
            val cacheFile = cacheFileFor(cacheManager, item)
            if (cacheFile.exists() && cacheFile.length() > 0L) return false

            val square = decodeSquareThumb(context, item.contentUri, item.isVideo) ?: return false
            return try {
                val wroteBytes = writeAtomicWebp(square, cacheFile)
                if (wroteBytes > 0L) {
                    cacheManager.onThumbWritten(wroteBytes)
                    true
                } else {
                    false
                }
            } finally {
                if (!square.isRecycled) square.recycle()
            }
        }

        internal fun writeAtomicWebp(bitmap: Bitmap, target: File): Long {
            val tmp = File(target.parentFile, "${target.name}.tmp")
            return runCatching {
                FileOutputStream(tmp).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_QUALITY, out)
                }
                if (tmp.exists() && tmp.length() > 0L) {
                    val len = tmp.length()
                    if (tmp.renameTo(target)) len else {
                        tmp.delete()
                        0L
                    }
                } else {
                    tmp.delete()
                    0L
                }
            }.getOrElse {
                tmp.delete()
                0L
            }
        }
    }
}
