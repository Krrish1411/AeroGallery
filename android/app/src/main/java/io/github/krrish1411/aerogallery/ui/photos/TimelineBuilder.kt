package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.runtime.Immutable
import io.github.krrish1411.aerogallery.data.MediaFilter
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.MediaSortOrder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
sealed interface TimelineEntry {
    @Immutable
    data class DayHeader(
        val dayKey: Long,
        val title: String,
        val subtitle: String,
        val itemIds: List<Long>,
    ) : TimelineEntry

    @Immutable
    data class MediaTile(
        val item: MediaItem,
        val mediaIndex: Int,
    ) : TimelineEntry
}

@Immutable
data class ScrubberAnchor(
    val entryIndex: Int,
    val label: String,
    val monthYear: String,
)

@Immutable
data class TimelineSnapshot(
    val entries: List<TimelineEntry>,
    val anchors: List<ScrubberAnchor>,
    val mediaIndexToEntryIndex: IntArray,
    val filteredMedia: List<MediaItem>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TimelineSnapshot) return false
        return entries == other.entries &&
            anchors == other.anchors &&
            mediaIndexToEntryIndex.contentEquals(other.mediaIndexToEntryIndex) &&
            filteredMedia == other.filteredMedia
    }

    override fun hashCode(): Int {
        var result = entries.hashCode()
        result = 31 * result + anchors.hashCode()
        result = 31 * result + mediaIndexToEntryIndex.contentHashCode()
        result = 31 * result + filteredMedia.hashCode()
        return result
    }

    companion object {
        val Empty = TimelineSnapshot(
            entries = emptyList(),
            anchors = emptyList(),
            mediaIndexToEntryIndex = IntArray(0),
            filteredMedia = emptyList(),
        )
    }
}

private val dayShortFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())
private val prevYearFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
private val monthYearFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
private val anchorDayFormatter = DateTimeFormatter.ofPattern("MMMM yyyy · d", Locale.getDefault())

/**
 * Builds a flat daily-grouped timeline snapshot off the main thread.
 * Intended to be called inside `withContext(Dispatchers.Default)`.
 */
fun buildTimelineSnapshot(
    media: List<MediaItem>,
    filter: MediaFilter,
    query: String,
    sortOrder: MediaSortOrder = MediaSortOrder.NEWEST,
): TimelineSnapshot {
    if (media.isEmpty()) return TimelineSnapshot.Empty

    val q = query.trim()
    val filtered = media.filter { item ->
        val passesFilter = when (filter) {
            MediaFilter.ALL -> true
            MediaFilter.VIDEOS -> item.isVideo
            MediaFilter.FAVORITES -> item.isFavorite
            MediaFilter.SCREENSHOTS -> item.isScreenshot
            MediaFilter.CAMERA -> item.isCamera
            MediaFilter.JXL -> item.isJxl
        }
        val passesQuery = q.isEmpty() ||
            item.displayName.contains(q, ignoreCase = true) ||
            item.bucketName.contains(q, ignoreCase = true) ||
            item.monthYearKey.contains(q, ignoreCase = true)
        passesFilter && passesQuery
    }

    if (filtered.isEmpty()) return TimelineSnapshot.Empty

    if (sortOrder == MediaSortOrder.LARGEST) {
        val sortedLargest = filtered.sortedByDescending { it.sizeBytes }
        val entries = ArrayList<TimelineEntry>(sortedLargest.size + 1)
        val mediaIndexToEntry = IntArray(sortedLargest.size)
        entries.add(
            TimelineEntry.DayHeader(
                dayKey = -1L,
                title = "Largest files",
                subtitle = "${sortedLargest.size} items",
                itemIds = sortedLargest.map { it.id },
            ),
        )
        for ((idx, item) in sortedLargest.withIndex()) {
            mediaIndexToEntry[idx] = entries.size
            entries.add(TimelineEntry.MediaTile(item = item, mediaIndex = idx))
        }
        return TimelineSnapshot(
            entries = entries,
            anchors = listOf(ScrubberAnchor(0, "Largest files", "Largest files")),
            mediaIndexToEntryIndex = mediaIndexToEntry,
            filteredMedia = sortedLargest,
        )
    }

    val today = LocalDate.now()
    val yesterday = today.minusDays(1)
    val groupedMap = filtered.groupBy { it.epochDay }.entries
    val groupedByDay = if (sortOrder == MediaSortOrder.OLDEST) {
        groupedMap.sortedBy { it.key }
    } else {
        groupedMap.sortedByDescending { it.key }
    }

    val entries = ArrayList<TimelineEntry>(filtered.size + groupedByDay.size)
    val anchors = ArrayList<ScrubberAnchor>(groupedByDay.size)
    val orderedMedia = ArrayList<MediaItem>(filtered.size)
    val mediaIndexToEntry = IntArray(filtered.size)

    var mediaIdx = 0
    for ((epochDay, dayItems) in groupedByDay) {
        val orderedDayItems = if (sortOrder == MediaSortOrder.OLDEST) dayItems.asReversed() else dayItems
        val date = LocalDate.ofEpochDay(epochDay)
        val (title, subtitle) = when (date) {
            today -> "Today" to dayShortFormatter.format(date)
            yesterday -> "Yesterday" to dayShortFormatter.format(date)
            else -> {
                if (date.year == today.year) {
                    dayShortFormatter.format(date) to ""
                } else {
                    prevYearFormatter.format(date) to ""
                }
            }
        }
        val headerEntryIndex = entries.size
        val monthYear = monthYearFormatter.format(date)
        val anchorLabel = if (date == today) "Today" else anchorDayFormatter.format(date)

        entries.add(
            TimelineEntry.DayHeader(
                dayKey = epochDay,
                title = title,
                subtitle = subtitle,
                itemIds = orderedDayItems.map { it.id },
            ),
        )
        anchors.add(
            ScrubberAnchor(
                entryIndex = headerEntryIndex,
                label = anchorLabel,
                monthYear = monthYear,
            ),
        )

        for (item in orderedDayItems) {
            mediaIndexToEntry[mediaIdx] = entries.size
            entries.add(TimelineEntry.MediaTile(item = item, mediaIndex = mediaIdx))
            orderedMedia.add(item)
            mediaIdx++
        }
    }

    return TimelineSnapshot(
        entries = entries,
        anchors = anchors,
        mediaIndexToEntryIndex = mediaIndexToEntry,
        filteredMedia = orderedMedia,
    )
}
