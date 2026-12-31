package io.github.krrish1411.aerogallery.platform

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.content.FileProvider
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.data.HardCacheManager
import io.github.krrish1411.aerogallery.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Native Android Intent bridge (`Edit in...` with smart JXL temp-copy compatibility
 * and `Use as...` Wallpaper/Contact/Attach actions).
 */
object IntentBridge {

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
            if (ok && dest.exists()) {
                FileProvider.getUriForFile(context, authority, dest)
            } else {
                item.contentUri
            }
        } else {
            item.contentUri
        }

        val mime = if (item.isJxl && convertJxlToCompatibleJpg) "image/jpeg" else item.mimeType.ifBlank { "image/*" }
        val intent = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(shareUri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            runCatching {
                context.startActivity(Intent.createChooser(intent, "Edit in"))
                true
            }.getOrDefault(false)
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
            val bmp = context.contentResolver.openInputStream(item.contentUri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: BitmapFactory.decodeFile(item.path) ?: return@withContext false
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
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "Use as"))
            true
        }.getOrDefault(false)
    }
}
