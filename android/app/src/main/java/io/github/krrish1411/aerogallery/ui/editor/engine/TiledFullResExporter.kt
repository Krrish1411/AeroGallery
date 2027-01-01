package io.github.krrish1411.aerogallery.ui.editor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.ParsedMediaMetadata
import io.github.krrish1411.aerogallery.platform.ScopedMediaWriter
import io.github.krrish1411.aerogallery.ui.editor.tools.CropAspect
import io.github.krrish1411.aerogallery.ui.editor.tools.ExifFrameRenderer
import io.github.krrish1411.aerogallery.ui.editor.tools.MarkupItem
import io.github.krrish1411.aerogallery.ui.editor.tools.MarkupOverlayTool
import io.github.krrish1411.aerogallery.ui.editor.tools.PerspectiveCropTool
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyBrushTool
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyStroke
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * OOM-safe high-resolution exporter (caps longest edge at 4096px + mutates in-place).
 * Saves edited copies cleanly via [ScopedMediaWriter] (MediaStore Scoped Storage).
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
        @Suppress("UNUSED_PARAMETER") overwriteOriginal: Boolean = false,
        jpegQuality: Int = 94,
        markupItems: List<MarkupItem> = emptyList(),
        privacyStrokes: List<PrivacyStroke> = emptyList(),
        cropAspect: CropAspect = CropAspect.ORIGINAL,
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val mutable = ExifBitmapLoader.decodeOrientedBitmap(
                path = sourceFile.absolutePath,
                maxDimension = MAX_EXPORT_DIM,
                mutable = true,
            ) ?: return@withContext null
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

            val afterAdvanced = AeroAdvancedEffects.applyAll(afterLut, state)
            if (afterAdvanced !== afterLut) afterLut.recycle()

            val afterTransform = if (state.rotationDegrees != 0f || state.flipHorizontal) {
                val transformed = PerspectiveCropTool.rotateAndFlip(afterAdvanced, state.rotationDegrees, state.flipHorizontal)
                if (transformed !== afterAdvanced) afterAdvanced.recycle()
                transformed
            } else afterAdvanced

            // Apply crop BEFORE privacy/markup so normalized coordinates match the cropped preview 1:1.
            val afterCrop = PerspectiveCropTool.cropToAspect(afterTransform, cropAspect)
            if (afterCrop !== afterTransform) afterTransform.recycle()

            val afterPrivacy = if (privacyStrokes.isNotEmpty()) {
                val blurred = PrivacyBrushTool.applyStrokes(afterCrop, privacyStrokes)
                if (blurred !== afterCrop) afterCrop.recycle()
                blurred
            } else afterCrop

            val afterMarkup = if (markupItems.isNotEmpty()) {
                val marked = MarkupOverlayTool.renderMarkup(afterPrivacy, markupItems)
                if (marked !== afterPrivacy) afterPrivacy.recycle()
                marked
            } else afterPrivacy

            val finalBitmap = if (state.frameEnabled && metadata != null) {
                val framed = ExifFrameRenderer.renderFrame(afterMarkup, metadata, state.frameDarkTheme)
                if (framed !== afterMarkup) afterMarkup.recycle()
                framed
            } else afterMarkup

            val quality = jpegQuality.coerceIn(70, 100)
            val displayName = "${sourceFile.nameWithoutExtension}_aero_edit_${System.currentTimeMillis()}.jpg"
            val tempOut = File(context.cacheDir, displayName)
            try {
                tempOut.outputStream().use { stream ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                }
                finalBitmap.recycle()
                preserveBasicExif(sourceFile, tempOut)

                val insertedUri = ScopedMediaWriter.insertImage(
                    context = context,
                    displayName = displayName,
                    mimeType = "image/jpeg",
                ) { out ->
                    tempOut.inputStream().use { it.copyTo(out) }
                }
                if (insertedUri != null) File(displayName) else null
            } finally {
                tempOut.delete()
            }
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
                ExifInterface.TAG_DATETIME_DIGITIZED,
                ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
                ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
                ExifInterface.TAG_GPS_LATITUDE,
                ExifInterface.TAG_GPS_LATITUDE_REF,
                ExifInterface.TAG_GPS_LONGITUDE,
                ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE,
                ExifInterface.TAG_GPS_ALTITUDE_REF,
            ).forEach { tag -> from.getAttribute(tag)?.let { to.setAttribute(tag, it) } }
            to.saveAttributes()
        }
    }
}
