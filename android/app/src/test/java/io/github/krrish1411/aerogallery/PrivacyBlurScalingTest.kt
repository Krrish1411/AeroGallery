package io.github.krrish1411.aerogallery

import io.github.krrish1411.aerogallery.ui.editor.engine.EditorCoordinateMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyBlurScalingTest {

    @Test
    fun fittedRectHandlesLetterboxedPortraitOnLandscapeCanvas() {
        val rect = EditorCoordinateMapper.computeFittedImageRect(
            containerW = 1000f,
            containerH = 500f,
            imageW = 500,
            imageH = 1000,
        )
        assertEquals(250f, rect.width, 0.5f)
        assertEquals(500f, rect.height, 0.5f)
        assertEquals(375f, rect.left, 0.5f)
        assertEquals(0f, rect.top, 0.5f)

        // Outside the image (inside black letterbox pillar) must be rejected.
        assertNull(EditorCoordinateMapper.mapDisplayPointToNormalized(100f, 250f, rect))
        assertNull(EditorCoordinateMapper.mapDisplayPointToNormalized(900f, 250f, rect))

        // Center of the fitted portrait image maps cleanly to (0.5, 0.5).
        val center = EditorCoordinateMapper.mapDisplayPointToNormalized(500f, 250f, rect)!!
        assertEquals(0.5f, center.first, 0.001f)
        assertEquals(0.5f, center.second, 0.001f)
    }

    @Test
    fun scaledBlockSizeGrowsProportionallyWithResolution() {
        val block1440 = EditorCoordinateMapper.computeScaledBlockSize(1440, strengthIdx = 1)
        val block4096 = EditorCoordinateMapper.computeScaledBlockSize(4096, strengthIdx = 1)
        assertTrue("4096px block ($block4096) should be larger than 1440px block ($block1440)", block4096 > block1440)
        assertEquals(block1440 * 4096f / 1440f, block4096.toFloat(), 2.5f)
    }
}
