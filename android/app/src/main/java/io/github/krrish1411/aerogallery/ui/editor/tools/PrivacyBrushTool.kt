package io.github.krrish1411.aerogallery.ui.editor.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import io.github.krrish1411.aerogallery.ui.editor.engine.EditorCoordinateMapper

enum class PrivacyBrushMode(val label: String) {
    BLUR("Blur"),
    PIXELATE("Pixelate"),
    MOSAIC("Mosaic"),
}

/**
 * Normalized stroke coordinates (`0f..1f`) relative to bitmap dimensions so
 * preview strokes and 12MP full-res exports land at the EXACT same position.
 */
data class NormalizedBrushPoint(
    val cxNorm: Float,
    val cyNorm: Float,
)

data class PrivacyStroke(
    val mode: PrivacyBrushMode,
    val radiusNorm: Float,
    val points: List<NormalizedBrushPoint>,
)

/**
 * Applies local privacy blur/pixelate/mosaic brush strokes using normalized coordinates.
 */
object PrivacyBrushTool {

    fun applyStrokes(source: Bitmap, strokes: List<PrivacyStroke>): Bitmap {
        if (strokes.isEmpty()) return source
        val result = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val minDim = minOf(result.width, result.height).toFloat()

        for (stroke in strokes) {
            val strengthIdx = when (stroke.mode) {
                PrivacyBrushMode.BLUR -> 0
                PrivacyBrushMode.PIXELATE -> 1
                PrivacyBrushMode.MOSAIC -> 2
            }
            val block = EditorCoordinateMapper.computeScaledBlockSize(minDim.toInt(), strengthIdx)
            val r = (stroke.radiusNorm * minDim).toInt().coerceAtLeast(12)
            for (pt in stroke.points) {
                val cx = (pt.cxNorm.coerceIn(0f, 1f) * result.width).toInt()
                val cy = (pt.cyNorm.coerceIn(0f, 1f) * result.height).toInt()
                val left = (cx - r).coerceIn(0, result.width - 1)
                val top = (cy - r).coerceIn(0, result.height - 1)
                val right = (cx + r).coerceIn(left + 1, result.width)
                val bottom = (cy + r).coerceIn(top + 1, result.height)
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
