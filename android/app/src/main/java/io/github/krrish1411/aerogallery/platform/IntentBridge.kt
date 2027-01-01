package io.github.krrish1411.aerogallery.platform

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.data.HardCacheManager
import io.github.krrish1411.aerogallery.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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

    suspend fun openInExternalEditor(
        context: Context,
        item: MediaItem,
        cacheManager: HardCacheManager,
        convertJxlToCompatibleJpg: Boolean = true,
    ): Boolean = withContext(Dispatchers.IO) {
        val authority = "${context.packageName}.fileprovider"
        val shareUri = if (item.isJxl && convertJxlToCompatibleJpg) {
            val dest = File(cacheManager.getShareTempDir(), "${File(item.path).nameWithoutExtension}_edit_tmp.jpg")
            val ok = AeroRustBridge.stripExifToFile(File(item.path), dest)
            if (ok && dest.exists()) FileProvider.getUriForFile(context, authority, dest) else item.contentUri
        } else {
            item.contentUri
        }
        val mime = if (item.isJxl && convertJxlToCompatibleJpg) "image/jpeg" else item.mimeType.ifBlank { "image/*" }
        val intent = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(shareUri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            runCatching { context.startActivity(Intent.createChooser(intent, "Edit in")); true }.getOrDefault(false)
        }
    }

    suspend fun setAsWallpaper(
        context: Context,
        item: MediaItem,
        flags: Int = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK,
    ): Boolean = withContext(Dispatchers.IO) {
        val wm = WallpaperManager.getInstance(context)
        val launchedCropper = withContext(Dispatchers.Main) {
            runCatching {
                val cropIntent = wm.getCropAndSetWallpaperIntent(item.contentUri)
                cropIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(cropIntent)
                true
            }.getOrDefault(false)
        }
        if (launchedCropper) return@withContext true
        runCatching {
            val bmp = context.contentResolver.openInputStream(item.contentUri)?.use { BitmapFactory.decodeStream(it) }
                ?: BitmapFactory.decodeFile(item.path) ?: return@withContext false
            wm.setBitmap(bmp, null, true, flags)
            bmp.recycle()
            true
        }.getOrDefault(false)
    }

    fun openUseAsChooser(context: Context, item: MediaItem): Boolean {
        val intent = Intent(Intent.ACTION_ATTACH_DATA).apply {
            setDataAndType(item.contentUri, item.mimeType.ifBlank { "image/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("mimeType", item.mimeType.ifBlank { "image/*" })
        }
        return runCatching { context.startActivity(Intent.createChooser(intent, "Use as")); true }.getOrDefault(false)
    }
}
