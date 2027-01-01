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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import okio.buffer
import okio.source
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Single-tier canonical 320x320 center-cropped WebP thumbnail key.
 */
data class LocalThumbKey(
    val id: Long,
    val uri: Uri,
    val dateModifiedSec: Long,
    val isVideo: Boolean,
    val cacheOnly: Boolean = false,
)

class LocalThumbKeyer : Keyer<LocalThumbKey> {
    override fun key(data: LocalThumbKey, options: Options): String =
        "lt_${data.id}_${data.dateModifiedSec}_c320"
}

/**
 * Ultra-light 120fps single-tier `ImageDecoder` thumbnail fetcher.
 * - Uses `Semaphore(4)` to cap concurrent decodes.
 * - Returns decoded 320x320 bitmap to UI IMMEDIATELY (0ms disk wait).
 * - Writes WebP (`q=74`) asynchronously on a background `limitedParallelism(2)` scope.
 */
class LocalThumbFetcher(
    private val data: LocalThumbKey,
    private val context: Context,
    private val cacheManager: HardCacheManager,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val cacheFile = File(
            cacheManager.getThumbCacheDir(),
            "t_${data.id}_${data.dateModifiedSec}_c320.webp",
        )

        // L2 Disk Fast Path (< 1 ms)
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            val now = System.currentTimeMillis()
            if (now - cacheFile.lastModified() > 86_400_000L) {
                cacheFile.setLastModified(now)
            }
            return SourceFetchResult(
                source = ImageSource(cacheFile.toOkioPath(), FileSystem.SYSTEM),
                mimeType = "image/webp",
                dataSource = DataSource.DISK,
            )
        }

        if (data.cacheOnly) return null

        // L2 Miss Path (Non-blocking disk write!)
        val square = decodeSemaphore.withPermit {
            decodeHardwareCenterSquare(context, data.uri, data.isVideo, CANONICAL_PX)
        }
        if (square != null) {
            val copyForDisk = runCatching { square.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            if (copyForDisk != null) {
                ensureDiskWriters(cacheManager)
                diskWriteChannel.trySend(cacheFile to copyForDisk)
            }
            return ImageFetchResult(
                image = square.asImage(),
                isSampled = true,
                dataSource = DataSource.DISK,
            )
        }

        // Fallback (e.g. JXL or exotic format): hand raw stream to Coil decoders
        val mime = context.contentResolver.getType(data.uri)
        val stream = runCatching { context.contentResolver.openInputStream(data.uri) }.getOrNull()
            ?: return null
        return try {
            SourceFetchResult(
                source = ImageSource(stream.source().buffer(), FileSystem.SYSTEM),
                mimeType = mime,
                dataSource = DataSource.DISK,
            )
        } catch (e: Exception) {
            runCatching { stream.close() }
            throw e
        }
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
        const val CANONICAL_PX = 320
        private const val WEBP_QUALITY = 74
        private val decodeSemaphore = Semaphore(4)
        private val asyncDiskScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))
        private val diskWritersStarted = java.util.concurrent.atomic.AtomicBoolean(false)
        private val diskWriteChannel = Channel<Pair<File, Bitmap>>(
            capacity = 8,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
            onUndeliveredElement = { (_, bmp) -> if (!bmp.isRecycled) bmp.recycle() },
        )

        private fun ensureDiskWriters(cacheManager: HardCacheManager) {
            if (!diskWritersStarted.compareAndSet(false, true)) return
            repeat(2) {
                asyncDiskScope.launch {
                    for ((file, bmp) in diskWriteChannel) {
                        try {
                            val wroteBytes = writeAtomicWebp(bmp, file, WEBP_QUALITY)
                            if (wroteBytes > 0L) cacheManager.onThumbWritten(wroteBytes)
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }
            }
        }

        fun cacheFileFor(
            cacheManager: HardCacheManager,
            item: MediaItem,
            @Suppress("UNUSED_PARAMETER") sizePx: Int = CANONICAL_PX,
        ): File = File(
            cacheManager.getThumbCacheDir(),
            "t_${item.id}_${item.dateModifiedSec}_c320.webp",
        )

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

            val raw = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(512, 512), null)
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
            @Suppress("UNUSED_PARAMETER") sizePx: Int = CANONICAL_PX,
        ): Boolean {
            val cacheFile = cacheFileFor(cacheManager, item)
            if (cacheFile.exists() && cacheFile.length() > 0L) return false

            val square = decodeSemaphore.withPermit {
                decodeHardwareCenterSquare(context, item.contentUri, item.isVideo, CANONICAL_PX)
            } ?: return false
            return try {
                val wroteBytes = writeAtomicWebp(square, cacheFile, WEBP_QUALITY)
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
            val tmp = File(target.parentFile, "${target.name}.${Thread.currentThread().id}.${System.nanoTime()}.tmp")
            return try {
                FileOutputStream(tmp).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
                }
                if (tmp.exists() && tmp.length() > 0L) {
                    val len = tmp.length()
                    if (tmp.renameTo(target)) len else 0L
                } else {
                    0L
                }
            } catch (_: Exception) {
                0L
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
    }
}
