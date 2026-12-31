package io.github.krrish1411.aerogallery.ui.editor.tools

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF

enum class CropAspect(val label: String, val ratio: Float?) {
    FREE("Free", null),
    ORIGINAL("Original", 0f),
    SQUARE("1:1", 1f),
    PORTRAIT("4:5", 4f / 5f),
    STORY("9:16", 9f / 16f),
    WIDE("16:9", 16f / 9f),
}

/**
 * 4-corner perspective warp (homography matrix) + standard rotation/flip helpers.
 */
object PerspectiveCropTool {

    fun warpPerspective(
        source: Bitmap,
        corners: List<PointF>,
        outWidth: Int = source.width,
        outHeight: Int = source.height,
    ): Bitmap {
        if (corners.size != 4) return source
        val src = floatArrayOf(
            corners[0].x, corners[0].y,
            corners[1].x, corners[1].y,
            corners[2].x, corners[2].y,
            corners[3].x, corners[3].y,
        )
        val dst = floatArrayOf(
            0f, 0f,
            outWidth.toFloat(), 0f,
            outWidth.toFloat(), outHeight.toFloat(),
            0f, outHeight.toFloat(),
        )
        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(src, 0, dst, 0, 4)
        return if (ok) {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else {
            source
        }
    }

    fun rotateAndFlip(source: Bitmap, degrees: Float, flipHorizontal: Boolean = false): Bitmap {
        val matrix = Matrix().apply {
            postRotate(degrees)
            if (flipHorizontal) postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun cropToAspect(source: Bitmap, aspect: CropAspect): Bitmap {
        val targetRatio = aspect.ratio ?: return source
        if (targetRatio <= 0f) return source
        val srcW = source.width
        val srcH = source.height
        val srcRatio = srcW.toFloat() / srcH.toFloat()
        val cropW: Int
        val cropH: Int
        if (srcRatio > targetRatio) {
            cropH = srcH
            cropW = (srcH * targetRatio).toInt().coerceIn(1, srcW)
        } else {
            cropW = srcW
            cropH = (srcW / targetRatio).toInt().coerceIn(1, srcH)
        }
        if (cropW == srcW && cropH == srcH) return source
        val left = (srcW - cropW) / 2
        val top = (srcH - cropH) / 2
        return Bitmap.createBitmap(source, left, top, cropW, cropH)
    }
}
