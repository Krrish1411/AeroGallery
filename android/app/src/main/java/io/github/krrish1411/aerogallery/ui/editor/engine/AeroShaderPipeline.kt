package io.github.krrish1411.aerogallery.ui.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import io.github.krrish1411.aerogallery.ui.editor.tools.PerspectiveCropTool
import kotlin.math.pow

/**
 * Single-pass GPU/ColorMatrix preview & export pipeline.
 * Supports LUT intensity interpolation, imported `.cube` 3D LUT lookup,
 * and rotation/flip transforms.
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

    fun buildPreviewColorMatrix(state: EditState, lutTint: LutPreset? = null): ColorMatrix {
        val k = state.lutIntensity.coerceIn(0f, 1f)
        val lutExp = 1f + ((lutTint?.exposure ?: 1f) - 1f) * k
        val lutCon = 1f + ((lutTint?.contrast ?: 1f) - 1f) * k
        val lutSat = 1f + ((lutTint?.saturation ?: 1f) - 1f) * k
        val lutWarm = (lutTint?.warmth ?: 0f) * k
        val lutTnt = (lutTint?.tint ?: 0f) * k

        val expGain = 2f.pow(state.exposure) * lutExp
        val contrastVal = (1f + state.contrast * 0.55f + state.clarity * 0.18f) * lutCon
        val satVal = ((1f + state.saturation) * (1f + state.vibrance * 0.35f) * lutSat)
            .coerceIn(0f, 2.5f)
        val temp = (state.temperature + lutWarm) * 28f
        val tint = (state.tint + lutTnt) * 20f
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

    fun applyCubeLut(bitmap: Bitmap, cube: CubeLutData, intensity: Float): Bitmap {
        val k = intensity.coerceIn(0f, 1f)
        if (k <= 0.001f || cube.size <= 1) return bitmap
        val size = cube.size
        val maxIdx = size - 1
        val table = cube.rgbTable
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = px and 0xFF000000.toInt()
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF

            val ri = (r * maxIdx / 255f).toInt().coerceIn(0, maxIdx)
            val gi = (g * maxIdx / 255f).toInt().coerceIn(0, maxIdx)
            val bi = (b * maxIdx / 255f).toInt().coerceIn(0, maxIdx)
            val offset = (bi * size * size + gi * size + ri) * 3
            if (offset + 2 < table.size) {
                val lr = (table[offset].coerceIn(0f, 1f) * 255f)
                val lg = (table[offset + 1].coerceIn(0f, 1f) * 255f)
                val lb = (table[offset + 2].coerceIn(0f, 1f) * 255f)
                val nr = (r + (lr - r) * k).toInt().coerceIn(0, 255)
                val ng = (g + (lg - g) * k).toInt().coerceIn(0, 255)
                val nb = (b + (lb - b) * k).toInt().coerceIn(0, 255)
                pixels[i] = a or (nr shl 16) or (ng shl 8) or nb
            }
        }
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, width, 0, 0, width, height)
        return out
    }

    fun applyPreviewToBitmap(
        source: Bitmap,
        state: EditState,
        lutPreset: LutPreset? = null,
        customCube: CubeLutData? = null,
    ): Bitmap {
        val base = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(base)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildPreviewColorMatrix(state, lutPreset))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        val lutApplied = if (customCube != null) {
            val mapped = applyCubeLut(base, customCube, state.lutIntensity)
            if (mapped !== base) base.recycle()
            mapped
        } else {
            base
        }

        val advanced = AeroAdvancedEffects.applyAll(lutApplied, state)
        if (advanced !== lutApplied) lutApplied.recycle()

        return if (state.rotationDegrees != 0f || state.flipHorizontal) {
            val transformed = PerspectiveCropTool.rotateAndFlip(
                advanced,
                state.rotationDegrees,
                state.flipHorizontal,
            )
            if (transformed !== advanced) advanced.recycle()
            transformed
        } else {
            advanced
        }
    }
}
