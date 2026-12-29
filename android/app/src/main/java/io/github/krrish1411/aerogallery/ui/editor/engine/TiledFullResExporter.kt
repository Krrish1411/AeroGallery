package io.github.krrish1411.aerogallery.ui.editor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.MediaScannerConnection
import androidx.exifinterface.media.ExifInterface
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.ParsedMediaMetadata
import io.github.krrish1411.aerogallery.ui.editor.tools.ExifFrameRenderer
import io.github.krrish1411.aerogallery.ui.editor.tools.PerspectiveCropTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * OOM-safe high-resolution exporter (caps longest edge at 4096px + mutates in-place).
 * Applies custom `.cube` LUTs, rotation/flip, and optional EXIF gallery frame.
 */
object TiledFullResExporter {

    private const val MAX_EXPORT_DIM = 4096

    suspend fun exportCopy(
        context: Context,
        sourceFile: File,
        state: EditState,
        lutPreset: LutPreset? = null,
        customCube: CubeLutData? = null,
        metadata: ParsedMediaMetadata? = null,
        overwriteOriginal: Boolean = false,
        jpegQuality: Int = 94,
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
            var sampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_EXPORT_DIM) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inMutable = true
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val mutable = BitmapFactory.decodeFile(sourceFile.absolutePath, opts) ?: return@withContext null
            val canvas = Canvas(mutable)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(AeroShaderPipeline.buildPreviewColorMatrix(state, lutPreset))
            }
            canvas.drawBitmap(mutable, 0f, 0f, paint)

            val afterLut = if (customCube != null) {
                val mapped = AeroShaderPipeline.applyCubeLut(mutable, customCube, state.lutIntensity)
                if (mapped !== mutable) mutable.recycle()
                mapped
            } else {
                mutable
            }

            val afterTransform = if (state.rotationDegrees != 0f || state.flipHorizontal) {
                val transformed = PerspectiveCropTool.rotateAndFlip(afterLut, state.rotationDegrees, state.flipHorizontal)
                if (transformed !== afterLut) afterLut.recycle()
                transformed
            } else {
                afterLut
            }

            val finalBitmap = if (state.frameEnabled && metadata != null) {
                val framed = ExifFrameRenderer.renderFrame(afterTransform, metadata, state.frameDarkTheme)
                if (framed !== afterTransform) afterTransform.recycle()
                framed
            } else {
                afterTransform
            }

            val target = if (overwriteOriginal) {
                sourceFile
            } else {
                File(sourceFile.parentFile, "${sourceFile.nameWithoutExtension}_aero_edit_${System.currentTimeMillis()}.jpg")
            }

            target.outputStream().use { stream ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(70, 100), stream)
            }
            finalBitmap.recycle()

            preserveBasicExif(sourceFile, target)
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("image/jpeg"), null)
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
            ).forEach { tag -> from.getAttribute(tag)?.let { to.setAttribute(tag, it) } }
            to.saveAttributes()
        }
    }
}
