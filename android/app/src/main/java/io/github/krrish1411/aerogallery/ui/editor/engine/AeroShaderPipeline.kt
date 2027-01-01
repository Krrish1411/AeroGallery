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
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val stripRows = 128
        val pixels = IntArray(width * minOf(stripRows, height))
        val sizeSq = size * size

        fun sampleCorner(bi: Int, gi: Int, ri: Int, ch: Int): Float {
            val off = (bi * sizeSq + gi * size + ri) * 3 + ch
            return if (off in table.indices) table[off].coerceIn(0f, 1f) * 255f else 0f
        }
        fun trilerp(rf: Float, gf: Float, bf: Float, r0: Int, r1: Int, g0: Int, g1: Int, b0: Int, b1: Int, ch: Int): Float {
            val c000 = sampleCorner(b0, g0, r0, ch); val c100 = sampleCorner(b0, g0, r1, ch)
            val c010 = sampleCorner(b0, g1, r0, ch); val c110 = sampleCorner(b0, g1, r1, ch)
            val c001 = sampleCorner(b1, g0, r0, ch); val c101 = sampleCorner(b1, g0, r1, ch)
            val c011 = sampleCorner(b1, g1, r0, ch); val c111 = sampleCorner(b1, g1, r1, ch)
            val c00 = c000 + (c100 - c000) * rf; val c10 = c010 + (c110 - c010) * rf
            val c01 = c001 + (c101 - c001) * rf; val c11 = c011 + (c111 - c011) * rf
            val c0 = c00 + (c10 - c00) * gf; val c1 = c01 + (c11 - c01) * gf
            return c0 + (c1 - c0) * bf
        }

        var y = 0
        while (y < height) {
            val h = minOf(stripRows, height - y)
            bitmap.getPixels(pixels, 0, width, 0, y, width, h)
            val count = width * h
            for (i in 0 until count) {
                val px = pixels[i]
                val a = px and 0xFF000000.toInt()
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val rx = r * maxIdx / 255f; val gx = g * maxIdx / 255f; val bx = b * maxIdx / 255f
                val r0 = rx.toInt().coerceIn(0, maxIdx); val r1 = (r0 + 1).coerceAtMost(maxIdx)
                val g0 = gx.toInt().coerceIn(0, maxIdx); val g1 = (g0 + 1).coerceAtMost(maxIdx)
                val b0 = bx.toInt().coerceIn(0, maxIdx); val b1 = (b0 + 1).coerceAtMost(maxIdx)
                val rf = rx - r0; val gf = gx - g0; val bf = bx - b0
                val lr = trilerp(rf, gf, bf, r0, r1, g0, g1, b0, b1, 0)
                val lg = trilerp(rf, gf, bf, r0, r1, g0, g1, b0, b1, 1)
                val lb = trilerp(rf, gf, bf, r0, r1, g0, g1, b0, b1, 2)
                val nr = (r + (lr - r) * k).toInt().coerceIn(0, 255)
                val ng = (g + (lg - g) * k).toInt().coerceIn(0, 255)
                val nb = (b + (lb - b) * k).toInt().coerceIn(0, 255)
                pixels[i] = a or (nr shl 16) or (ng shl 8) or nb
            }
            out.setPixels(pixels, 0, width, 0, y, width, h)
            y += h
        }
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
