package io.github.krrish1411.aerogallery

import io.github.krrish1411.aerogallery.ui.editor.tools.NormalizedBrushPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class PrivacyBlurScalingTest {

    @Test
    fun normalizedBrushMapsToIdenticalRelativeRegionOnPreviewAndFullRes() {
        val point = NormalizedBrushPoint(cxNorm = 0.625f, cyNorm = 0.40f)
        val radiusNorm = 0.10f

        val previewW = 1000
        val previewH = 750
        val fullW = 4000
        val fullH = 3000

        val previewCx = (point.cxNorm * previewW).toInt()
        val previewCy = (point.cyNorm * previewH).toInt()
        val previewR = (radiusNorm * minOf(previewW, previewH)).toInt()

        val fullCx = (point.cxNorm * fullW).toInt()
        val fullCy = (point.cyNorm * fullH).toInt()
        val fullR = (radiusNorm * minOf(fullW, fullH)).toInt()

        assertEquals(previewCx * 4, fullCx)
        assertEquals(previewCy * 4, fullCy)
        assertEquals(previewR * 4, fullR)
        assertEquals(0.625f, fullCx.toFloat() / fullW.toFloat(), 0.001f)
        assertEquals(0.40f, fullCy.toFloat() / fullH.toFloat(), 0.001f)
    }
}
