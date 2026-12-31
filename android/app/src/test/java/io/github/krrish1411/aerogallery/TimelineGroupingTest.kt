package io.github.krrish1411.aerogallery

import io.github.krrish1411.aerogallery.data.MediaSortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class TimelineGroupingTest {

    @Test
    fun monthYearAnchorUsesFullMonthName() {
        val date = LocalDate.of(2026, 7, 15)
        val formatted = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US).format(date)
        assertEquals("July 2026", formatted)
    }

    @Test
    fun sortOrdersContainNewestOldestAndLargest() {
        val names = MediaSortOrder.entries.map { it.name }.toSet()
        assertTrue(names.contains("NEWEST"))
        assertTrue(names.contains("OLDEST"))
        assertTrue(names.contains("LARGEST"))
    }

    @Test
    fun dateTakenSecFallbackPrefersOlderTimestampOverCopyDate() {
        val dateAddedSec = 1_700_000_900L // newer copy time
        val dateModifiedSec = 1_700_000_100L // original file mtime
        val dateTakenMs = 0L
        val effective = if (dateTakenMs > 0L) dateTakenMs / 1000L else minOf(dateModifiedSec, dateAddedSec)
        assertEquals(dateModifiedSec, effective)
    }
}
