package io.github.krrish1411.aerogallery.ui.tools

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import io.github.krrish1411.aerogallery.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

enum class DateIssueKind(val badge: String) {
    MISSING_EXIF("EXIF Missing"),
    MISMATCH("Date Mismatch"),
}

enum class ExifFixResult {
    FIXED,
    NEEDS_WRITE_CONSENT,
    FAILED,
}

data class DateFixCandidate(
    val item: MediaItem,
    val parsedDisplayDate: String,
    val exifDateString: String,
    val epochMs: Long,
    val issue: DateIssueKind,
)

/**
 * Smart filename-vs-EXIF/MediaStore date mismatch scanner & batch writer.
 * Strictly skips Vault (`/.avlt/`).
 */
object ExifDateScanner {

    private val patternFull = Regex("(?:IMG|VID|PXL)[-_](\\d{4})(\\d{2})(\\d{2})[-_](\\d{2})(\\d{2})(\\d{2})")
    private val patternScreenshot = Regex("Screenshot[_-](\\d{4})-(\\d{2})-(\\d{2})-(\\d{2})-(\\d{2})-(\\d{2})")
    private val patternDayOnly = Regex("(?:IMG|VID|PXL)[-_](\\d{4})(\\d{2})(\\d{2})")
    private val patternIsoDay = Regex("(\\d{4})-(\\d{2})-(\\d{2})")

    private const val ONE_DAY_MS = 86_400_000L

    suspend fun scanMedia(
        context: Context,
        media: List<MediaItem>,
        onProgress: suspend (Int, Int, String) -> Unit,
    ): List<DateFixCandidate> = withContext(Dispatchers.IO) {
        val eligible = media.filterNot { it.path.contains("/.avlt/") }
        val results = mutableListOf<DateFixCandidate>()
        val parser = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply {
            isLenient = false
        }

        eligible.forEachIndexed { idx, item ->
            coroutineContext.ensureActive()
            val parsed = parseFilenameDateTime(item.displayName)
            if (parsed != null) {
                val (exifStr, displayStr) = parsed
                val fileEpoch = runCatching { parser.parse(exifStr)?.time }.getOrNull()
                if (fileEpoch != null) {
                    val issue = detectIssue(context, item, fileEpoch, parser)
                    if (issue != null) {
                        results.add(DateFixCandidate(item, displayStr, exifStr, fileEpoch, issue))
                    }
                }
            }
            if (idx % 6 == 0 || idx == eligible.lastIndex) {
                withContext(Dispatchers.Main) { onProgress(idx + 1, eligible.size, item.displayName) }
            }
        }
        results
    }

    suspend fun applyFix(context: Context, candidate: DateFixCandidate): ExifFixResult = withContext(Dispatchers.IO) {
        val item = candidate.item
        try {
            val wroteMetadata = if (!item.isVideo) {
                val pfd = context.contentResolver.openFileDescriptor(item.contentUri, "rw")
                    ?: return@withContext ExifFixResult.FAILED
                pfd.use { descriptor ->
                    val exif = ExifInterface(descriptor.fileDescriptor)
                    exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, candidate.exifDateString)
                    exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, candidate.exifDateString)
                    exif.setAttribute(ExifInterface.TAG_DATETIME, candidate.exifDateString)
                    exif.saveAttributes()
                }
                runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DATE_TAKEN, candidate.epochMs)
                    }
                    context.contentResolver.update(item.contentUri, values, null, null)
                }
                true
            } else {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DATE_TAKEN, candidate.epochMs)
                }
                context.contentResolver.update(item.contentUri, values, null, null) > 0
            }
            if (!wroteMetadata) return@withContext ExifFixResult.FAILED
            runCatching { File(item.path).setLastModified(candidate.epochMs) }
            MediaScannerConnection.scanFile(context, arrayOf(item.path), null, null)
            ExifFixResult.FIXED
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                ExifFixResult.NEEDS_WRITE_CONSENT
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ExifFixResult.NEEDS_WRITE_CONSENT
            } else {
                ExifFixResult.FAILED
            }
        } catch (_: Exception) {
            ExifFixResult.FAILED
        }
    }

    private fun detectIssue(
        context: Context,
        item: MediaItem,
        fileEpoch: Long,
        parser: SimpleDateFormat,
    ): DateIssueKind? {
        if (!item.isVideo) {
            val exifRaw = runCatching {
                val exif = context.contentResolver.openInputStream(item.contentUri)?.use { ExifInterface(it) }
                    ?: ExifInterface(item.path)
                exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            }.getOrNull()
            if (exifRaw.isNullOrBlank()) return DateIssueKind.MISSING_EXIF
            val exifEpoch = runCatching { parser.parse(exifRaw)?.time }.getOrNull() ?: return DateIssueKind.MISSING_EXIF
            return if (abs(exifEpoch - fileEpoch) > ONE_DAY_MS) DateIssueKind.MISMATCH else null
        } else {
            val mediaMs = item.dateTakenSec * 1000L
            return if (mediaMs <= 0L || abs(mediaMs - fileEpoch) > ONE_DAY_MS) DateIssueKind.MISMATCH else null
        }
    }

    internal fun parseFilenameDateTime(name: String): Pair<String, String>? {
        val candidate = when {
            patternFull.find(name) != null -> patternFull.find(name)!!.let { m ->
                val (y, mo, d, h, mi, s) = m.destructured
                if (valid(y, mo, d)) "$y:$mo:$d $h:$mi:$s" to "$y-$mo-$d $h:$mi" else null
            }
            patternScreenshot.find(name) != null -> patternScreenshot.find(name)!!.let { m ->
                val (y, mo, d, h, mi, s) = m.destructured
                if (valid(y, mo, d)) "$y:$mo:$d $h:$mi:$s" to "$y-$mo-$d $h:$mi" else null
            }
            patternDayOnly.find(name) != null -> patternDayOnly.find(name)!!.let { m ->
                val (y, mo, d) = m.destructured
                if (valid(y, mo, d)) "$y:$mo:$d 12:00:00" to "$y-$mo-$d" else null
            }
            patternIsoDay.find(name) != null -> patternIsoDay.find(name)!!.let { m ->
                val (y, mo, d) = m.destructured
                if (valid(y, mo, d)) "$y:$mo:$d 12:00:00" to "$y-$mo-$d" else null
            }
            else -> null
        } ?: return null
        val strictParser = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply {
            isLenient = false
        }
        return if (runCatching { strictParser.parse(candidate.first) }.getOrNull() != null) candidate else null
    }

    private fun valid(y: String, mo: String, d: String): Boolean {
        val yi = y.toIntOrNull() ?: return false
        val mi = mo.toIntOrNull() ?: return false
        val di = d.toIntOrNull() ?: return false
        return yi in 1995..2035 && mi in 1..12 && di in 1..31
    }
}
