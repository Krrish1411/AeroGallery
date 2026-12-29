package io.github.krrish1411.aerogallery.ui.editor.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect

enum class PrivacyBrushMode(val label: String) {
    BLUR("Blur"),
    PIXELATE("Pixelate"),
    MOSAIC("Mosaic"),
}

data class PrivacyStroke(
    val mode: PrivacyBrushMode,
    val radiusPx: Float,
    val points: List<PointF>,
)

/**
 * Applies local privacy blur/pixelate/mosaic brush strokes without modifying the rest of the frame.
 */
object PrivacyBrushTool {

    fun applyStrokes(source: Bitmap, strokes: List<PrivacyStroke>): Bitmap {
        if (strokes.isEmpty()) return source
        val result = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        for (stroke in strokes) {
            val block = when (stroke.mode) {
                PrivacyBrushMode.BLUR -> 12
                PrivacyBrushMode.PIXELATE -> 20
                PrivacyBrushMode.MOSAIC -> 28
            }
            val r = stroke.radiusPx.toInt().coerceAtLeast(12)
            for (pt in stroke.points) {
                val left = (pt.x.toInt() - r).coerceIn(0, result.width - 1)
                val top = (pt.y.toInt() - r).coerceIn(0, result.height - 1)
                val right = (pt.x.toInt() + r).coerceIn(left + 1, result.width)
                val bottom = (pt.y.toInt() + r).coerceIn(top + 1, result.height)
                val roi = Rect(left, top, right, bottom)
                val crop = Bitmap.createBitmap(result, left, top, roi.width(), roi.height())
                val downW = (roi.width() / block).coerceAtLeast(1)
                val downH = (roi.height() / block).coerceAtLeast(1)
                val tiny = Bitmap.createScaledBitmap(crop, downW, downH, false)
                val pixelated = Bitmap.createScaledBitmap(tiny, roi.width(), roi.height(), stroke.mode == PrivacyBrushMode.BLUR)
                canvas.drawBitmap(pixelated, left.toFloat(), top.toFloat(), paint)
                crop.recycle()
                tiny.recycle()
                pixelated.recycle()
            }
        }
        return result
    }
}
