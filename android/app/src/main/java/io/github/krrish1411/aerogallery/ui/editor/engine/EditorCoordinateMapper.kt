package io.github.krrish1411.aerogallery.ui.editor.engine

import kotlin.math.roundToInt

/**
 * Pure JVM-safe fitted rectangle representing a `ContentScale.Fit` bitmap inside a container.
 */
data class FittedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Shared coordinate-space & scaling math for the Photo Editor preview and 4096px exporter.
 * Pure Kotlin (no Android framework types) so JVM unit tests verify exact parity.
 */
object EditorCoordinateMapper {

    fun computeFittedImageRect(
        containerW: Float,
        containerH: Float,
        bmpW: Int,
        bmpH: Int,
    ): FittedRect {
        if (containerW <= 0f || containerH <= 0f || bmpW <= 0 || bmpH <= 0) {
            return FittedRect(0f, 0f, containerW.coerceAtLeast(0f), containerH.coerceAtLeast(0f))
        }
        val bmpAspect = bmpW.toFloat() / bmpH.toFloat()
        val containerAspect = containerW / containerH
        val drawW: Float
        val drawH: Float
        if (bmpAspect > containerAspect) {
            drawW = containerW
            drawH = containerW / bmpAspect
        } else {
            drawH = containerH
            drawW = containerH * bmpAspect
        }
        val left = (containerW - drawW) / 2f
        val top = (containerH - drawH) / 2f
        return FittedRect(left, top, left + drawW, top + drawH)
    }

    /**
     * Maps a touch coordinate in the Box container into normalized `[0f, 1f]` bitmap space.
     * Returns `null` when the touch falls outside the fitted image (letterbox area).
     */
    fun mapDisplayPointToNormalized(
        touchX: Float,
        touchY: Float,
        imgRect: FittedRect,
    ): Pair<Float, Float>? {
        if (imgRect.width <= 0f || imgRect.height <= 0f) return null
        if (touchX < imgRect.left || touchX > imgRect.right || touchY < imgRect.top || touchY > imgRect.bottom) {
            return null
        }
        val u = ((touchX - imgRect.left) / imgRect.width).coerceIn(0f, 1f)
        val v = ((touchY - imgRect.top) / imgRect.height).coerceIn(0f, 1f)
        return u to v
    }

    /**
     * Computes the inner unframed photo rect inside a fitted EXIF-framed bitmap rect
     * so privacy brush touches map accurately to the unframed image coordinates.
     */
    fun computeInnerImageRect(
        fittedFrameRect: FittedRect,
        contentWidth: Int,
        contentHeight: Int,
        frameWidth: Int,
        frameHeight: Int,
        sidePad: Int,
    ): FittedRect {
        if (frameWidth <= 0 || frameHeight <= 0) return fittedFrameRect
        val sx = fittedFrameRect.width / frameWidth.toFloat()
        val sy = fittedFrameRect.height / frameHeight.toFloat()
        val left = fittedFrameRect.left + sidePad * sx
        val top = fittedFrameRect.top + sidePad * sy
        return FittedRect(left, top, left + contentWidth * sx, top + contentHeight * sy)
    }

    /**
     * Resolution-proportional mosaic/blur block size so 1440px preview and 4096px export match.
     */
    fun computeScaledBlockSize(minDim: Int, strengthIndex: Int): Int {
        val factor = when (strengthIndex) {
            0 -> 0.012f
            1 -> 0.020f
            else -> 0.028f
        }
        return (minDim.coerceAtLeast(1) * factor).roundToInt().coerceAtLeast(8)
    }
}
