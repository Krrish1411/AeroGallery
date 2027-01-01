package io.github.krrish1411.aerogallery.platform

import android.content.Context
import android.content.Intent
import android.provider.OpenableColumns
import io.github.krrish1411.aerogallery.data.MediaItem

/**
 * Parses incoming external Android intents (`ACTION_VIEW`, `ACTION_PICK`, `ACTION_GET_CONTENT`)
 * into lightweight actions without bloating `MainActivity`.
 */
object IntentBridge {

    sealed interface IncomingAction {
        data object None : IncomingAction
        data class ViewItem(val item: MediaItem) : IncomingAction
        data object PickMedia : IncomingAction
    }

    fun parse(context: Context, intent: Intent?): IncomingAction {
        if (intent == null) return IncomingAction.None
        return when (intent.action) {
            Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT -> IncomingAction.PickMedia
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return IncomingAction.None
                val mime = intent.type ?: runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
                var name = uri.lastPathSegment.orEmpty().ifBlank { "Shared Media" }
                var size = 0L
                runCatching {
                    context.contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                        }
                    }
                }
                val isVideo = mime.startsWith("video/", ignoreCase = true) ||
                    name.substringAfterLast('.', "").lowercase() in setOf("mp4", "mkv", "mov", "webm", "avi")
                val nowSec = System.currentTimeMillis() / 1000L
                IncomingAction.ViewItem(
                    MediaItem(
                        id = -kotlin.math.abs(uri.toString().hashCode().toLong().coerceAtLeast(1L)),
                        contentUri = uri,
                        displayName = name,
                        path = "",
                        bucketId = "external",
                        bucketName = "External",
                        mimeType = mime.ifBlank { if (isVideo) "video/*" else "image/*" },
                        sizeBytes = size,
                        width = 0,
                        height = 0,
                        dateAddedSec = nowSec,
                        dateModifiedSec = nowSec,
                        durationMs = 0L,
                        isVideo = isVideo,
                    ),
                )
            }
            else -> IncomingAction.None
        }
    }
}
