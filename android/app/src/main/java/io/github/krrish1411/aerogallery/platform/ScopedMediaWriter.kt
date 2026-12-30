package io.github.krrish1411.aerogallery.platform

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.OutputStream

/**
 * Centralized Android 11–16 Scoped Storage helper.
 * Routes all new image/video exports through MediaStore (`IS_PENDING`) and
 * exposes official `createTrashRequest` / `createWriteRequest` IntentSenders.
 */
object ScopedMediaWriter {

    fun insertImage(
        context: Context,
        displayName: String,
        mimeType: String = "image/jpeg",
        relativePath: String = "Pictures/AeroGallery",
        writer: (OutputStream) -> Unit,
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use(writer)
                ?: error("Could not open OutputStream for $uri")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            uri
        }.onFailure {
            runCatching { resolver.delete(uri, null, null) }
        }.getOrNull()
    }

    fun insertVideo(
        context: Context,
        displayName: String,
        mimeType: String = "video/mp4",
        relativePath: String = "Movies/AeroGallery",
        durationMs: Long = 0L,
        writer: (OutputStream) -> Unit,
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, mimeType)
            if (durationMs > 0L) {
                put(MediaStore.Video.Media.DURATION, durationMs)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use(writer)
                ?: error("Could not open OutputStream for $uri")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            uri
        }.onFailure {
            runCatching { resolver.delete(uri, null, null) }
        }.getOrNull()
    }

    fun createTrashIntentSender(context: Context, uris: List<Uri>): IntentSender {
        return MediaStore.createTrashRequest(context.contentResolver, uris, true).intentSender
    }

    fun createWriteIntentSender(context: Context, uris: List<Uri>): IntentSender {
        return MediaStore.createWriteRequest(context.contentResolver, uris).intentSender
    }
}
