package io.github.krrish1411.aerogallery

import android.net.Uri
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.tools.DuplicateRankingHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito

class DuplicateRankingTest {

    @Test
    fun highestResolutionThenLargestFileAlwaysWinsKeep() {
        val items = listOf(
            dupItem(1L, "chat_compressed.jpg", 1280, 960, 180_000L),
            dupItem(2L, "camera_orig.jpg", 4000, 3000, 3_400_000L),
            dupItem(3L, "re_saved_copy.jpg", 4000, 3000, 1_900_000L),
        )
        val ranked = DuplicateRankingHelper.rankDuplicates(items)
        assertEquals("camera_orig.jpg", ranked.first().displayName)
        assertEquals("re_saved_copy.jpg", ranked[1].displayName)
        assertEquals("chat_compressed.jpg", ranked.last().displayName)
    }

    @Test
    fun varianceGuardRejectsFlatUniformImageAndAcceptsDetailedImage() {
        val flat = DoubleArray(72) { 128.0 }
        val detailed = DoubleArray(72) { idx -> if (idx % 2 == 0) 20.0 else 230.0 }
        assertFalse(DuplicateRankingHelper.passesVarianceGuard(flat))
        assertTrue(DuplicateRankingHelper.passesVarianceGuard(detailed))
    }

    private fun dupItem(id: Long, name: String, width: Int, height: Int, sizeBytes: Long) = MediaItem(
        id = id,
        contentUri = Mockito.mock(Uri::class.java),
        displayName = name,
        path = "/storage/emulated/0/DCIM/$name",
        bucketId = "dcim",
        bucketName = "DCIM",
        mimeType = "image/jpeg",
        sizeBytes = sizeBytes,
        width = width,
        height = height,
        dateAddedSec = 1_700_000_000L,
        dateModifiedSec = 1_700_000_000L,
        durationMs = 0L,
        isVideo = false,
    )
}
