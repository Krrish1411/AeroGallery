package io.github.krrish1411.aerogallery.ui.editor.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

sealed interface MarkupItem {
    val colorArgb: Int

    data class Arrow(
        val start: PointF,
        val end: PointF,
        override val colorArgb: Int,
        val strokeWidth: Float = 8f,
    ) : MarkupItem

    data class BoxRect(
        val rect: RectF,
        override val colorArgb: Int,
        val strokeWidth: Float = 6f,
    ) : MarkupItem

    data class TextLabel(
        val text: String,
        val position: PointF,
        override val colorArgb: Int,
        val textSizePx: Float = 42f,
        val xNorm: Float? = null,
        val yNorm: Float? = null,
        val fontScale: Float? = null,
    ) : MarkupItem
}

/**
 * Renders crisp vector arrows, rectangles, and typography labels onto a bitmap copy.
 */
object MarkupOverlayTool {

    fun renderMarkup(source: Bitmap, items: List<MarkupItem>): Bitmap {
        if (items.isEmpty()) return source
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)

        for (item in items) {
            when (item) {
                is MarkupItem.Arrow -> drawArrow(canvas, item)
                is MarkupItem.BoxRect -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.colorArgb
                        style = Paint.Style.STROKE
                        strokeWidth = item.strokeWidth
                    }
                    canvas.drawRoundRect(item.rect, 10f, 10f, paint)
                }

                is MarkupItem.TextLabel -> {
                    val minDim = minOf(out.width, out.height).toFloat()
                    val resolvedSize = if (item.fontScale != null) (item.fontScale * minDim).coerceAtLeast(18f) else item.textSizePx
                    val resolvedX = if (item.xNorm != null) item.xNorm * out.width else item.position.x
                    val resolvedY = if (item.yNorm != null) item.yNorm * out.height else item.position.y
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.colorArgb
                        textSize = resolvedSize
                        isFakeBoldText = true
                    }
                    canvas.drawText(item.text, resolvedX, resolvedY, paint)
                }
            }
        }
        return out
    }

    private fun drawArrow(canvas: Canvas, arrow: MarkupItem.Arrow) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = arrow.colorArgb
            style = Paint.Style.STROKE
            strokeWidth = arrow.strokeWidth
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(arrow.start.x, arrow.start.y, arrow.end.x, arrow.end.y, paint)
        val angle = atan2(
            (arrow.end.y - arrow.start.y).toDouble(),
            (arrow.end.x - arrow.start.x).toDouble(),
        )
        val headLen = arrow.strokeWidth * 3.2
        val leftX = (arrow.end.x - headLen * cos(angle - Math.PI / 6)).toFloat()
        val leftY = (arrow.end.y - headLen * sin(angle - Math.PI / 6)).toFloat()
        val rightX = (arrow.end.x - headLen * cos(angle + Math.PI / 6)).toFloat()
        val rightY = (arrow.end.y - headLen * sin(angle + Math.PI / 6)).toFloat()
        canvas.drawLine(arrow.end.x, arrow.end.y, leftX, leftY, paint)
        canvas.drawLine(arrow.end.x, arrow.end.y, rightX, rightY, paint)
    }
}
