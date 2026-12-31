package io.github.krrish1411.aerogallery.bridge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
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
import kotlin.math.roundToInt

enum class ThumbTier(val px: Int, val prefix: String, val quality: Int) {
    MICRO_144(144, "m144", 64),
    CRISP_384(384, "c384", 82),
}

/**
 * 2-tier cache key for local MediaStore thumbnails backed by L2 WebP disk caches:
 * - [ThumbTier.MICRO_144]: permanent ~3-4 KB index in `aero_thumbs/` (<1ms hits)
 * - [ThumbTier.CRISP_384]: hardware `ImageDecoder` center-crop in bounded `aero_crisp/` LRU
 */
data class LocalThumbKey(
    val id: Long,
    val uri: Uri,
    val dateModifiedSec: Long,
    val isVideo: Boolean,
    val tier: ThumbTier = ThumbTier.MICRO_144,
    val sizePx: Int = tier.px,
    val cacheOnly: Boolean = false,
)

class LocalThumbKeyer : Keyer<LocalThumbKey> {
    override fun key(data: LocalThumbKey, options: Options): String =
        "lt_${data.id}_${data.dateModifiedSec}_${data.tier.prefix}"
}

class LocalThumbFetcher(
    private val data: LocalThumbKey,
    private val context: Context,
    private val cacheManager: HardCacheManager,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val dir = if (data.tier == ThumbTier.CRISP_384) {
            cacheManager.getCrispCacheDir()
        } else {
            cacheManager.getThumbCacheDir()
        }
        val cacheFile = File(dir, "t_${data.id}_${data.dateModifiedSec}_${data.tier.prefix}.webp")

        // L2 Fast Path (< 1 ms)
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            cacheFile.setLastModified(System.currentTimeMillis())
            return SourceFetchResult(
                source = ImageSource(cacheFile.toOkioPath(), FileSystem.SYSTEM),
                mimeType = "image/webp",
                dataSource = DataSource.DISK,
            )
        }

        if (data.cacheOnly) return null

        val square = decodeHardwareCenterSquare(context, data.uri, data.isVideo, data.tier.px)
        if (square != null) {
            val wroteBytes = writeAtomicWebp(square, cacheFile, data.tier.quality)
            if (wroteBytes > 0L) {
                cacheManager.onThumbWritten(wroteBytes)
                if (data.tier == ThumbTier.CRISP_384) {
                    cacheManager.onCrispThumbWritten()
                }
            }
            return ImageFetchResult(
                image = square.asImage(),
                isSampled = true,
                dataSource = DataSource.DISK,
            )
        }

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
        fun cacheFileFor(
            cacheManager: HardCacheManager,
            item: MediaItem,
            tier: ThumbTier = ThumbTier.MICRO_144,
        ): File {
            val dir = if (tier == ThumbTier.CRISP_384) {
                cacheManager.getCrispCacheDir()
            } else {
                cacheManager.getThumbCacheDir()
            }
            return File(dir, "t_${item.id}_${item.dateModifiedSec}_${tier.prefix}.webp")
        }

        private fun decodeHardwareCenterSquare(
            context: Context,
            uri: Uri,
            isVideo: Boolean,
            targetPx: Int,
        ): Bitmap? {
            if (!isVideo) {
                val decoded = runCatching {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val origW = info.size.width.coerceAtLeast(1)
                        val origH = info.size.height.coerceAtLeast(1)
                        // Scale.FILL: scale the SHORTER edge to targetPx so tall screenshots stay sharp!
                        val fillScale = maxOf(
                            targetPx.toFloat() / origW.toFloat(),
                            targetPx.toFloat() / origH.toFloat(),
                        ).coerceAtMost(1f)
                        val scaledW = (origW * fillScale).roundToInt().coerceAtLeast(1)
                        val scaledH = (origH * fillScale).roundToInt().coerceAtLeast(1)
                        decoder.setTargetSize(scaledW, scaledH)
                        val side = minOf(scaledW, scaledH, targetPx)
                        val left = ((scaledW - side) / 2).coerceAtLeast(0)
                        val top = ((scaledH - side) / 2).coerceAtLeast(0)
                        decoder.crop = Rect(left, top, left + side, top + side)
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.isMutableRequired = false
                    }
                }.getOrNull()
                if (decoded != null) return decoded
            }

            val reqSize = if (targetPx > 200) 512 else 320
            val raw = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(reqSize, reqSize), null)
            }.getOrNull() ?: return null
            return ThumbnailUtils.extractThumbnail(
                raw,
                targetPx,
                targetPx,
                ThumbnailUtils.OPTIONS_RECYCLE_INPUT,
            )
        }

        suspend fun warmSingleThumb(
            context: Context,
            cacheManager: HardCacheManager,
            item: MediaItem,
            tier: ThumbTier = ThumbTier.MICRO_144,
        ): Boolean {
            val cacheFile = cacheFileFor(cacheManager, item, tier)
            if (cacheFile.exists() && cacheFile.length() > 0L) return false

            val square = decodeHardwareCenterSquare(context, item.contentUri, item.isVideo, tier.px)
                ?: return false
            return try {
                val wroteBytes = writeAtomicWebp(square, cacheFile, tier.quality)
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

        internal fun writeAtomicWebp(bitmap: Bitmap, target: File, quality: Int): Long {
            val tmp = File(target.parentFile, "${target.name}.tmp")
            return runCatching {
                FileOutputStream(tmp).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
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
