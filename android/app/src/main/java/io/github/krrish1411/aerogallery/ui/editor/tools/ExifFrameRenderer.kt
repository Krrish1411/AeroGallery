package io.github.krrish1411.aerogallery.ui.editor.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.ParsedMediaMetadata

/**
 * Renders lightweight gallery EXIF photo frames (Light or Dark) auto-populated
 * with camera model, exposure settings, and capture date.
 */
object ExifFrameRenderer {

    fun computeFramePadding(sourceWidth: Int, sourceHeight: Int): Pair<Int, Int> {
        val sidePad = (sourceWidth * 0.045f).toInt().coerceAtLeast(24)
        val bottomPad = (sourceHeight * 0.11f).toInt().coerceAtLeast(88)
        return sidePad to bottomPad
    }

    fun renderFrame(
        source: Bitmap,
        metadata: ParsedMediaMetadata,
        darkTheme: Boolean,
    ): Bitmap {
        val (sidePad, bottomPad) = computeFramePadding(source.width, source.height)
        val outW = source.width + sidePad * 2
        val outH = source.height + sidePad + bottomPad

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bgColor = if (darkTheme) Color.parseColor("#0D0D10") else Color.WHITE
        val primaryText = if (darkTheme) Color.parseColor("#F3F4F6") else Color.parseColor("#111827")
        val secondaryText = if (darkTheme) Color.parseColor("#9CA3AF") else Color.parseColor("#6B7280")

        canvas.drawColor(bgColor)
        canvas.drawBitmap(source, sidePad.toFloat(), sidePad.toFloat(), null)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryText
            textSize = (bottomPad * 0.28f).coerceAtLeast(22f)
            isFakeBoldText = true
            textAlign = Paint.Align.LEFT
        }
        val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondaryText
            textSize = (bottomPad * 0.22f).coerceAtLeast(18f)
            textAlign = Paint.Align.RIGHT
        }

        val centerY = source.height + sidePad + (bottomPad * 0.54f)
        val cameraTitle = listOfNotNull(metadata.cameraMake, metadata.cameraModel)
            .joinToString(" ")
            .ifBlank { "Aero Gallery" }
        val exposureText = listOfNotNull(
            metadata.focalLength,
            metadata.aperture,
            metadata.shutterSpeed,
            metadata.iso,
        ).joinToString("  ")

        val usableW = (outW - sidePad * 2).toFloat()
        val minGap = (sidePad * 0.8f).coerceAtLeast(16f)
        val totalTextW = titlePaint.measureText(cameraTitle) +
            (if (exposureText.isNotBlank()) specPaint.measureText(exposureText) + minGap else 0f)
        if (totalTextW > usableW && totalTextW > 0f) {
            val scale = usableW / totalTextW
            titlePaint.textSize *= scale
            specPaint.textSize *= scale
        }

        canvas.drawText(cameraTitle, sidePad.toFloat(), centerY, titlePaint)
        if (exposureText.isNotBlank()) {
            canvas.drawText(exposureText, (outW - sidePad).toFloat(), centerY, specPaint)
        }
        return out
    }
}
