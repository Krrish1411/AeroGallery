package io.github.krrish1411.aerogallery.data

import android.net.Uri
import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
data class MediaItem(
    val id: Long,
    val contentUri: Uri,
    val displayName: String,
    val path: String,
    val bucketId: String,
    val bucketName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val durationMs: Long,
    val isVideo: Boolean,
    val isFavorite: Boolean = false,
    val dateTakenSec: Long = if (dateModifiedSec > 0L && dateAddedSec > 0L) minOf(dateModifiedSec, dateAddedSec) else dateAddedSec,
) {
    val isJxl: Boolean
        get() = mimeType.equals("image/jxl", ignoreCase = true) ||
            displayName.endsWith(".jxl", ignoreCase = true)

    val isScreenshot: Boolean
        get() = path.contains("Screenshots", ignoreCase = true) ||
            bucketName.equals("Screenshots", ignoreCase = true)

    val isCamera: Boolean
        get() = bucketName.equals("Camera", ignoreCase = true) ||
            path.contains("/DCIM/Camera", ignoreCase = true)

    val epochDay: Long
        get() = Instant.ofEpochSecond(dateTakenSec.coerceAtLeast(0L))
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toEpochDay()

    val monthYearKey: String
        get() = monthFormatter.format(Instant.ofEpochSecond(dateTakenSec.coerceAtLeast(0L)))

    companion object {
        private val monthFormatter = DateTimeFormatter
            .ofPattern("MMMM yyyy", Locale.getDefault())
            .withZone(ZoneId.systemDefault())
    }
}

@Immutable
data class FolderSummary(
    val bucketId: String,
    val name: String,
    val path: String,
    val itemCount: Int,
    val coverUri: Uri,
    val hasNoMedia: Boolean = false,
)

enum class MediaFilter(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    FAVORITES("Favorites"),
    SCREENSHOTS("Screenshots"),
    CAMERA("Camera"),
    JXL("JXL"),
}

enum class MediaSortOrder(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    LARGEST("Largest first"),
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> "%.2f GB".format(gb)
        mb >= 1.0 -> "%.1f MB".format(mb)
        kb >= 1.0 -> "%.0f KB".format(kb)
        else -> "$bytes B"
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
