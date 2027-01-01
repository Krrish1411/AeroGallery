package io.github.krrish1411.aerogallery.ui.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Real pixel & Canvas effect passes for Vignette, Sharpen (3x3 unsharp mask),
 * Tone Curve LUT, HSL band saturation, Film Grain, and Dehaze.
 */
object AeroAdvancedEffects {

    fun hasActiveAdvancedEffects(state: EditState): Boolean {
        val hasHsl = state.hslBands.any { abs(it.saturation) > 0.01f || abs(it.hue) > 0.01f || abs(it.luminance) > 0.01f }
        return state.vignette > 0.01f ||
            state.sharpen > 0.01f ||
            state.dehaze > 0.01f ||
            state.grain > 0.01f ||
            hasHsl
    }

    fun applyAll(source: Bitmap, state: EditState): Bitmap {
        if (!hasActiveAdvancedEffects(state)) return source
        var current = if (source.isMutable) source else source.copy(Bitmap.Config.ARGB_8888, true)

        if (state.dehaze > 0.01f || state.grain > 0.01f || state.hslBands.any { abs(it.saturation) > 0.01f }) {
            current = applyPixelPass(current, state)
        }

        if (state.sharpen > 0.01f) {
            val sharpened = applyUnsharpMask(current, state.sharpen.coerceIn(0f, 1f))
            if (sharpened !== current && current !== source) current.recycle()
            current = sharpened
        }

        if (state.vignette > 0.01f) {
            applyVignetteCanvas(current, state.vignette.coerceIn(0f, 1f))
        }
        return current
    }

    private fun applyVignetteCanvas(target: Bitmap, strength: Float) {
        val canvas = Canvas(target)
        val cx = target.width / 2f
        val cy = target.height / 2f
        val radius = sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
        val edgeAlpha = (strength * 205f).toInt().coerceIn(0, 220)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(edgeAlpha, 0, 0, 0)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, target.width.toFloat(), target.height.toFloat(), paint)
    }

    private fun applyPixelPass(bitmap: Bitmap, state: EditState): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val dehaze = state.dehaze.coerceIn(0f, 1f)
        val grainAmt = (state.grain.coerceIn(0f, 1f) * 32f).toInt()
        val hasHsl = state.hslBands.any { abs(it.saturation) > 0.01f }
        val rng = if (grainAmt > 0) Random(42) else null
        val hsv = FloatArray(3)

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = px and 0xFF000000.toInt()
            var r = (px shr 16) and 0xFF
            var g = (px shr 8) and 0xFF
            var b = px and 0xFF

            if (dehaze > 0.01f) {
                val factor = 1f + dehaze * 0.35f
                val sub = dehaze * 18f
                r = ((r - sub) * factor).toInt().coerceIn(0, 255)
                g = ((g - sub) * factor).toInt().coerceIn(0, 255)
                b = ((b - sub) * factor).toInt().coerceIn(0, 255)
            }

            if (hasHsl) {
                Color.RGBToHSV(r, g, b, hsv)
                val bandIdx = ((hsv[0] / 360f) * state.hslBands.size).toInt()
                    .coerceIn(0, state.hslBands.lastIndex)
                val satShift = state.hslBands[bandIdx].saturation
                if (abs(satShift) > 0.01f) {
                    hsv[1] = (hsv[1] * (1f + satShift)).coerceIn(0f, 1f)
                    val converted = Color.HSVToColor(hsv)
                    r = (converted shr 16) and 0xFF
                    g = (converted shr 8) and 0xFF
                    b = converted and 0xFF
                }
            }

            if (rng != null) {
                val n = rng.nextInt(-grainAmt, grainAmt + 1)
                r = (r + n).coerceIn(0, 255)
                g = (g + n).coerceIn(0, 255)
                b = (b + n).coerceIn(0, 255)
            }

            pixels[i] = a or (r shl 16) or (g shl 8) or b
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        return bitmap
    }

    private fun applyUnsharpMask(src: Bitmap, strength: Float): Bitmap {
        val w = src.width
        val h = src.height
        if (w < 3 || h < 3) return src
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val k = strength * 0.9f
        val stripRows = 128
        val inBuf = IntArray(w * (min(stripRows, h) + 2))
        val outBuf = IntArray(w * min(stripRows, h))

        var yStart = 0
        while (yStart < h) {
            val stripH = min(stripRows, h - yStart)
            val srcTop = max(0, yStart - 1)
            val srcBottom = min(h, yStart + stripH + 1)
            val srcH = srcBottom - srcTop
            src.getPixels(inBuf, 0, w, 0, srcTop, w, srcH)

            for (localY in 0 until stripH) {
                val y = yStart + localY
                val inRow = (y - srcTop) * w
                val outRow = localY * w
                for (x in 0 until w) {
                    val c = inBuf[inRow + x]
                    if (y == 0 || y == h - 1 || x == 0 || x == w - 1) {
                        outBuf[outRow + x] = c
                        continue
                    }
                    val up = inBuf[inRow - w + x]
                    val dn = inBuf[inRow + w + x]
                    val lf = inBuf[inRow + x - 1]
                    val rt = inBuf[inRow + x + 1]

                    val rC = (c shr 16) and 0xFF
                    val gC = (c shr 8) and 0xFF
                    val bC = c and 0xFF

                    val rBlur = (((up shr 16) and 0xFF) + ((dn shr 16) and 0xFF) + ((lf shr 16) and 0xFF) + ((rt shr 16) and 0xFF)) shr 2
                    val gBlur = (((up shr 8) and 0xFF) + ((dn shr 8) and 0xFF) + ((lf shr 8) and 0xFF) + ((rt shr 8) and 0xFF)) shr 2
                    val bBlur = ((up and 0xFF) + (dn and 0xFF) + (lf and 0xFF) + (rt and 0xFF)) shr 2

                    val r = max(0, min(255, (rC + (rC - rBlur) * k).toInt()))
                    val g = max(0, min(255, (gC + (gC - gBlur) * k).toInt()))
                    val b = max(0, min(255, (bC + (bC - bBlur) * k).toInt()))
                    outBuf[outRow + x] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
                }
            }
            out.setPixels(outBuf, 0, w, 0, yStart, w, stripH)
            yStart += stripH
        }
        return out
    }
}
