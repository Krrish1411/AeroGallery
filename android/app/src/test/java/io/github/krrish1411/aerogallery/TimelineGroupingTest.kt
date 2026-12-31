package io.github.krrish1411.aerogallery

import android.net.Uri
import io.github.krrish1411.aerogallery.data.MediaFilter
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.MediaRepository
import io.github.krrish1411.aerogallery.data.MediaSortOrder
import io.github.krrish1411.aerogallery.ui.photos.TimelineEntry
import io.github.krrish1411.aerogallery.ui.photos.buildTimelineSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import java.time.Instant

class TimelineGroupingTest {

    @Test
    fun computeEffectiveTimestampSecPrefersDateTakenAndFallsBackSafely() {
        assertEquals(
            1_700_000_500L,
            MediaRepository.computeEffectiveTimestampSec(
                dateTakenMs = 1_700_000_500_000L,
                dateModifiedSec = 1_700_000_900L,
                dateAddedSec = 1_700_000_999L,
            ),
        )
        assertEquals(
            1_700_000_123L,
            MediaRepository.computeEffectiveTimestampSec(
                dateTakenMs = 0L,
                dateModifiedSec = 0L,
                dateAddedSec = 1_700_000_123L,
            ),
        )
        assertEquals(
            1_700_000_100L,
            MediaRepository.computeEffectiveTimestampSec(
                dateTakenMs = 0L,
                dateModifiedSec = 1_700_000_100L,
                dateAddedSec = 1_700_000_900L,
            ),
        )
    }

    @Test
    fun buildTimelineSnapshotGroupsByMonthAndSortsDescending() {
        val older = testItem(id = 1L, name = "old.jpg", takenSec = Instant.parse("2025-03-10T10:00:00Z").epochSecond)
        val newer = testItem(id = 2L, name = "new.jpg", takenSec = Instant.parse("2026-07-15T12:00:00Z").epochSecond)

        val snapshot = buildTimelineSnapshot(
            media = listOf(older, newer),
            filter = MediaFilter.ALL,
            query = "",
            sortOrder = MediaSortOrder.NEWEST,
        )

        val orderedIds = snapshot.entries.filterIsInstance<TimelineEntry.MediaTile>().map { it.item.id }
        assertEquals(listOf(2L, 1L), orderedIds)
        val headerTitles = snapshot.entries.filterIsInstance<TimelineEntry.DayHeader>().map { it.title }
        assertTrue(headerTitles.size == 2)
    }

    private fun testItem(id: Long, name: String, takenSec: Long) = MediaItem(
        id = id,
        contentUri = Mockito.mock(Uri::class.java),
        displayName = name,
        path = "/storage/emulated/0/DCIM/Camera/$name",
        bucketId = "camera",
        bucketName = "Camera",
        mimeType = "image/jpeg",
        sizeBytes = 1024L,
        width = 1920,
        height = 1080,
        dateAddedSec = takenSec,
        dateModifiedSec = takenSec,
        durationMs = 0L,
        isVideo = false,
        dateTakenSec = takenSec,
    )
}
