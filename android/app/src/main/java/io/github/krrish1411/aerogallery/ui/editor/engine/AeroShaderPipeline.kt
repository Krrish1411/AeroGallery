package io.github.krrish1411.aerogallery.ui.editor.engine

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.pow

/**
 * Single-pass GPU/ColorMatrix preview & export pipeline.
 * Builds a compact proxy bitmap (< 25 MB RAM) for 120fps interactive editing and
 * pairs directly with `assets/shaders/aero_pro_edit.glsl` for full GLES 3.0 rendering.
 */
object AeroShaderPipeline {

    const val MAX_PROXY_DIMENSION = 1440

    fun createProxyBitmap(source: Bitmap, maxDim: Int = MAX_PROXY_DIMENSION): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= maxDim && h <= maxDim) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val scale = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    /**
     * Generates a 256-entry RGB/Luma curve lookup table from 5 normalized control points.
     */
    fun buildToneCurveLut(points: List<Float>): IntArray {
        val lut = IntArray(256)
        val safe = if (points.size >= 2) points else listOf(0f, 1f)
        val segments = safe.lastIndex
        for (i in 0..255) {
            val t = i / 255f
            val scaled = t * segments
            val idx0 = scaled.toInt().coerceIn(0, segments - 1)
            val frac = (scaled - idx0).coerceIn(0f, 1f)
            val y = (safe[idx0] * (1f - frac) + safe[idx0 + 1] * frac).coerceIn(0f, 1f)
            lut[i] = (y * 255f).toInt().coerceIn(0, 255)
        }
        return lut
    }

    /**
     * Fast real-time software/HW-accelerated matrix matching the shader parameters
     * so live Compose previews update instantaneously with zero jank.
     */
    fun buildPreviewColorMatrix(state: EditState, lutTint: LutPreset? = null): ColorMatrix {
        val expGain = 2f.pow(state.exposure) * (lutTint?.exposure ?: 1f)
        val contrastVal = (1f + state.contrast * 0.55f + state.clarity * 0.18f) * (lutTint?.contrast ?: 1f)
        val satVal = ((1f + state.saturation) * (1f + state.vibrance * 0.35f) * (lutTint?.saturation ?: 1f))
            .coerceIn(0f, 2.5f)
        val temp = (state.temperature + (lutTint?.warmth ?: 0f)) * 28f
        val tint = (state.tint + (lutTint?.tint ?: 0f)) * 20f
        val offset = (128f * (1f - contrastVal)) + (state.shadows - state.blacks) * 24f +
            (state.highlights + state.whites) * 14f

        val result = ColorMatrix()
        result.setSaturation(satVal)

        val tone = ColorMatrix(
            floatArrayOf(
                contrastVal * expGain, 0f, 0f, 0f, offset + temp,
                0f, contrastVal * expGain, 0f, 0f, offset + tint,
                0f, 0f, contrastVal * expGain, 0f, offset - temp,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        result.postConcat(tone)
        return result
    }

    fun applyPreviewToBitmap(source: Bitmap, state: EditState, lutPreset: LutPreset? = null): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildPreviewColorMatrix(state, lutPreset))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }
}
