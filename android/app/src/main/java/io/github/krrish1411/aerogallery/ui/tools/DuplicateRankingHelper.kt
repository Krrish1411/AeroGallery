package io.github.krrish1411.aerogallery.ui.tools

import io.github.krrish1411.aerogallery.data.MediaItem

/**
 * Pure JVM-testable ranking and blank-frame variance guard for Duplicate Finder.
 */
object DuplicateRankingHelper {

    fun rankDuplicates(group: List<MediaItem>): List<MediaItem> =
        group.sortedWith(
            compareByDescending<MediaItem> { it.width.toLong() * it.height.toLong() }
                .thenByDescending { it.sizeBytes },
        )

    fun passesVarianceGuard(lumaSamples: DoubleArray, minVariance: Double = 16.0): Boolean {
        if (lumaSamples.isEmpty()) return false
        var sum = 0.0
        var sumSq = 0.0
        for (v in lumaSamples) {
            sum += v
            sumSq += v * v
        }
        val mean = sum / lumaSamples.size.toDouble()
        val variance = (sumSq / lumaSamples.size.toDouble()) - (mean * mean)
        return variance >= minVariance
    }

    fun mediaSignature(media: List<MediaItem>): Int =
        media.size * 31 + media.fold(0) { acc, m -> acc * 31 + m.id.hashCode() + m.sizeBytes.hashCode() }
}
