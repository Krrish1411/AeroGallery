package io.github.krrish1411.aerogallery.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SystemTrashedItem(
    val id: Long,
    val contentUri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val isVideo: Boolean,
    val dateExpiresSec: Long,
)

/**
 * Queries Android's native 30-day System Trash (MediaStore MATCH_ONLY) and builds
 * batched untrash / permanent-delete IntentSenders on Android 11+.
 */
object SystemTrashHelper {

    suspend fun querySystemTrashedMedia(context: Context): List<SystemTrashedItem> =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
            runCatching {
                val results = ArrayList<SystemTrashedItem>(32)
                val collection = MediaStore.Files.getContentUri("external")
                val projection = arrayOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.MediaColumns.DATE_EXPIRES,
                )
                val queryArgs = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                    putString(
                        ContentResolver.QUERY_ARG_SQL_SELECTION,
                        "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)",
                    )
                    putStringArray(
                        ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                        arrayOf(
                            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                        ),
                    )
                }
                context.contentResolver.query(collection, projection, queryArgs, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                    val typeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                    val expIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idIdx)
                        val isVideo = cursor.getInt(typeIdx) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                        val uri = ContentUris.withAppendedId(
                            if (isVideo) {
                                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            } else {
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                            },
                            id,
                        )
                        results.add(
                            SystemTrashedItem(
                                id = id,
                                contentUri = uri,
                                displayName = cursor.getString(nameIdx).orEmpty().ifBlank { "Untitled" },
                                sizeBytes = cursor.getLong(sizeIdx),
                                isVideo = isVideo,
                                dateExpiresSec = if (expIdx >= 0) cursor.getLong(expIdx) else 0L,
                            ),
                        )
                    }
                }
                results
            }.getOrDefault(emptyList())
        }

    fun createUntrashIntentSender(context: Context, uris: List<Uri>): IntentSender? {
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            MediaStore.createTrashRequest(context.contentResolver, uris, false).intentSender
        }.getOrNull()
    }

    fun createPermanentDeleteIntentSender(context: Context, uris: List<Uri>): IntentSender? {
        if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
        }.getOrNull()
    }
}
