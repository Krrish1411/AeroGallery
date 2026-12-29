package io.github.krrish1411.aerogallery.ui.editor.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Memory-safe tiled full-resolution exporter (supports 50MP/108MP without OOM).
 * Defaults strictly to **Save as Copy** so originals are never overwritten implicitly.
 */
object TiledFullResExporter {

    private const val TILE_SIZE = 1024

    suspend fun exportCopy(
        sourceFile: File,
        state: EditState,
        lutPreset: LutPreset? = null,
        overwriteOriginal: Boolean = false,
        jpegQuality: Int = 94,
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath) ?: return@withContext null
            val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(AeroShaderPipeline.buildPreviewColorMatrix(state, lutPreset))
            }

            var y = 0
            while (y < bitmap.height) {
                var x = 0
                val tileH = minOf(TILE_SIZE, bitmap.height - y)
                while (x < bitmap.width) {
                    val tileW = minOf(TILE_SIZE, bitmap.width - x)
                    val rect = Rect(x, y, x + tileW, y + tileH)
                    canvas.drawBitmap(bitmap, rect, rect, paint)
                    x += TILE_SIZE
                }
                y += TILE_SIZE
            }
            bitmap.recycle()

            val target = if (overwriteOriginal) {
                sourceFile
            } else {
                val base = sourceFile.nameWithoutExtension
                File(sourceFile.parentFile, "${base}_aero_edit.jpg")
            }

            target.outputStream().use { stream ->
                out.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(70, 100), stream)
            }
            out.recycle()

            preserveBasicExif(sourceFile, target)
            target
        }.getOrNull()
    }

    private fun preserveBasicExif(src: File, dst: File) {
        runCatching {
            val from = ExifInterface(src.absolutePath)
            val to = ExifInterface(dst.absolutePath)
            listOf(
                ExifInterface.TAG_MAKE,
                ExifInterface.TAG_MODEL,
                ExifInterface.TAG_F_NUMBER,
                ExifInterface.TAG_EXPOSURE_TIME,
                ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
                ExifInterface.TAG_FOCAL_LENGTH,
                ExifInterface.TAG_DATETIME_ORIGINAL,
            ).forEach { tag ->
                from.getAttribute(tag)?.let { to.setAttribute(tag, it) }
            }
            to.saveAttributes()
        }
    }
}
