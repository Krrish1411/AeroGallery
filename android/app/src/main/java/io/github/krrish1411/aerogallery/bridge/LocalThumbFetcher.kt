package io.github.krrish1411.aerogallery.bridge

import android.content.Context
import android.graphics.Bitmap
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
        "lt_${data.id}_${data.dateModifiedSec}_${data.sizePx}"
}

/**
 * Real L2 WebP thumbnail cache fetcher for local `content://` URIs.
 * Coil 3 skips DiskCache for local ContentUris, so this fetcher caches OS hardware
 * thumbnails (`ContentResolver.loadThumbnail`) as compact ~10-15 KB WebP files inside
 * `cacheDir/aero_thumbs/` for <1 ms scroll hits and real live MB cache reporting.
 */
class LocalThumbFetcher(
    private val data: LocalThumbKey,
    private val context: Context,
    private val cacheManager: HardCacheManager,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val cacheDir = cacheManager.getThumbCacheDir()
        val cacheFile = File(cacheDir, "t_${data.id}_${data.dateModifiedSec}_${data.sizePx}.webp")

        // L2 Fast Path (< 1 ms)
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            cacheFile.setLastModified(System.currentTimeMillis())
            return SourceFetchResult(
                source = ImageSource(cacheFile.toOkioPath(), FileSystem.SYSTEM),
                mimeType = "image/webp",
                dataSource = DataSource.DISK,
            )
        }

        // Fallback to pre-warmed 200px micro-thumbnail (< 1 ms during fast scrub/scroll)
        if (data.sizePx != 200) {
            val warmFile = File(cacheDir, "t_${data.id}_${data.dateModifiedSec}_200.webp")
            if (warmFile.exists() && warmFile.length() > 0L) {
                warmFile.setLastModified(System.currentTimeMillis())
                return SourceFetchResult(
                    source = ImageSource(warmFile.toOkioPath(), FileSystem.SYSTEM),
                    mimeType = "image/webp",
                    dataSource = DataSource.DISK,
                )
            }
        }

        if (data.cacheOnly) {
            // Fast scrub/fling mode: never hit slow Binder IPC on a disk miss.
            return null
        }

        // L2 Miss Path: OS hardware-accelerated thumbnail generator (API 29+)
        val osThumb = runCatching {
            context.contentResolver.loadThumbnail(
                data.uri,
                Size(data.sizePx, data.sizePx),
                null,
            )
        }.getOrNull()

        if (osThumb != null) {
            val wroteBytes = writeAtomicWebp(osThumb, cacheFile)
            if (wroteBytes > 0L) {
                cacheManager.onThumbWritten(wroteBytes)
            }
            return ImageFetchResult(
                image = osThumb.asImage(),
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
        private const val WEBP_QUALITY = 74

        fun cacheFileFor(
            cacheManager: HardCacheManager,
            item: MediaItem,
            sizePx: Int,
        ): File = File(
            cacheManager.getThumbCacheDir(),
            "t_${item.id}_${item.dateModifiedSec}_${sizePx}.webp",
        )

        suspend fun warmSingleThumb(
            context: Context,
            cacheManager: HardCacheManager,
            item: MediaItem,
            sizePx: Int = 200,
        ): Boolean {
            val cacheFile = cacheFileFor(cacheManager, item, sizePx)
            if (cacheFile.exists() && cacheFile.length() > 0L) return false

            val osThumb = runCatching {
                context.contentResolver.loadThumbnail(
                    item.contentUri,
                    Size(sizePx, sizePx),
                    null,
                )
            }.getOrNull() ?: return false

            return try {
                val wroteBytes = writeAtomicWebp(osThumb, cacheFile)
                if (wroteBytes > 0L) {
                    cacheManager.onThumbWritten(wroteBytes)
                    true
                } else {
                    false
                }
            } finally {
                if (!osThumb.isRecycled) osThumb.recycle()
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
