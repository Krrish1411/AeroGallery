package io.github.krrish1411.aerogallery

import org.junit.Assert.assertEquals
import org.junit.Test

class DuplicateRankingTest {

    private data class Candidate(val name: String, val width: Int, val height: Int, val sizeBytes: Long)

    @Test
    fun highestResolutionThenLargestFileAlwaysWinsKeep() {
        val items = listOf(
            Candidate("chat_compressed.jpg", 1280, 960, 180_000L),
            Candidate("camera_orig.jpg", 4000, 3000, 3_400_000L),
            Candidate("re_saved_copy.jpg", 4000, 3000, 1_900_000L),
        )
        val ranked = items.sortedWith(
            compareByDescending<Candidate> { it.width.toLong() * it.height.toLong() }
                .thenByDescending { it.sizeBytes },
        )
        assertEquals("camera_orig.jpg", ranked.first().name)
        assertEquals("re_saved_copy.jpg", ranked[1].name)
        assertEquals("chat_compressed.jpg", ranked.last().name)
    }
}
