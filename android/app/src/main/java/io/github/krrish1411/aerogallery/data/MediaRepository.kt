package io.github.krrish1411.aerogallery.data

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import io.github.krrish1411.aerogallery.platform.ScopedMediaWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.io.File

/**
 * Queries MediaStore safely in batches, strictly excluding the Vault directory (`/.avlt/`).
 * Also manages SQLite-backed favorites, virtual albums, hidden folders, and local recycle bin.
 */
class MediaRepository(
    private val context: Context,
    private val database: AeroDatabase,
    private val cacheManager: HardCacheManager,
) {
    private val dao = database.dao()
    private val binDir = File(context.filesDir, "recycle_bin").apply { mkdirs() }

    val favoriteIds: Flow<List<Long>> = dao.observeFavoriteIds()
    val virtualAlbums: Flow<List<VirtualAlbumEntity>> = dao.observeVirtualAlbums()
    val recycleBinItems: Flow<List<RecycleBinEntity>> = dao.observeRecycleBin()
    val hiddenFolderIds: Flow<List<String>> = dao.observeHiddenFolderIds()

    suspend fun loadAllMedia(showNoMedia: Boolean = false): List<MediaItem> =
        loadAllMediaIncremental(showNoMedia = showNoMedia, onFirstBatch = {})

    suspend fun loadAllMediaIncremental(
        showNoMedia: Boolean = false,
        onFirstBatch: suspend (List<MediaItem>) -> Unit = {},
    ): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val favSet = dao.observeFavoriteIds().first().toSet()
            val hiddenSet = dao.observeHiddenFolderIds().first().toSet()
            val results = ArrayList<MediaItem>(256)
            val noMediaDirCache = HashMap<String, Boolean>(64)
            var emittedFirstBatch = false

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Files.getContentUri("external")
            }

            val projection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.BUCKET_ID,
                MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME,
                MediaStore.Files.FileColumns.MIME_TYPE,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.WIDTH,
                MediaStore.Files.FileColumns.HEIGHT,
                MediaStore.Files.FileColumns.DATE_ADDED,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.DATE_TAKEN,
                MediaStore.Video.Media.DURATION,
                MediaStore.Files.FileColumns.MEDIA_TYPE,
            )

            val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
            val selectionArgs = arrayOf(
                MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
            )
            val sortOrder = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"

            runCatching {
                context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)
                    ?.use { cursor ->
                        val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                        val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                        val dataIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
                        val bucketIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.BUCKET_ID)
                        val bucketNameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME)
                        val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                        val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                        val widthIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.WIDTH)
                        val heightIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.HEIGHT)
                        val addedIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
                        val modIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                        val takenIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                        val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                        val typeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)

                        var rowTick = 0
                        while (cursor.moveToNext()) {
                            if ((rowTick++ and 63) == 0) coroutineContext.ensureActive()
                            val path = cursor.getString(dataIdx).orEmpty()
                            // Security invariant: always skip Vault directory
                            if (path.contains("/.avlt/")) continue

                            val bucketId = cursor.getString(bucketIdIdx).orEmpty()
                            if (hiddenSet.contains(bucketId)) continue

                            val parentPath = File(path).parent
                            if (!showNoMedia && parentPath != null) {
                                val hasNoMedia = noMediaDirCache.getOrPut(parentPath) {
                                    File(parentPath, ".nomedia").exists()
                                }
                                if (hasNoMedia) continue
                            }

                            val id = cursor.getLong(idIdx)
                            val mediaType = cursor.getInt(typeIdx)
                            val isVideo = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                            val contentUri = ContentUris.withAppendedId(
                                if (isVideo) {
                                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                } else {
                                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                                },
                                id,
                            )
                            val dateAddedSec = cursor.getLong(addedIdx)
                            val dateModifiedSec = cursor.getLong(modIdx)
                            val dateTakenMs = if (takenIdx >= 0) cursor.getLong(takenIdx) else 0L
                            val dateTakenSec = computeEffectiveTimestampSec(dateTakenMs, dateModifiedSec, dateAddedSec)
                            results.add(
                                MediaItem(
                                    id = id,
                                    contentUri = contentUri,
                                    displayName = cursor.getString(nameIdx).orEmpty().ifBlank { "Untitled" },
                                    path = path,
                                    bucketId = bucketId,
                                    bucketName = cursor.getString(bucketNameIdx).orEmpty().ifBlank { "Other" },
                                    mimeType = cursor.getString(mimeIdx).orEmpty(),
                                    sizeBytes = cursor.getLong(sizeIdx),
                                    width = cursor.getInt(widthIdx),
                                    height = cursor.getInt(heightIdx),
                                    dateAddedSec = dateAddedSec,
                                    dateModifiedSec = dateModifiedSec,
                                    durationMs = if (isVideo) cursor.getLong(durIdx) else 0L,
                                    isVideo = isVideo,
                                    isFavorite = favSet.contains(id),
                                    dateTakenSec = dateTakenSec,
                                ),
                            )
                            if (!emittedFirstBatch && results.size == 60) {
                                emittedFirstBatch = true
                                val snapshot = results.toList()
                                withContext(Dispatchers.Main) { onFirstBatch(snapshot) }
                            }
                        }
                    }
            }
            results.sortByDescending { it.dateTakenSec }
            cacheManager.enforceCap()
            results
        }

    suspend fun toggleFavorite(mediaId: Long, currentlyFavorite: Boolean) {
        if (currentlyFavorite) {
            dao.removeFavorite(mediaId)
        } else {
            dao.addFavorite(FavoriteEntity(mediaId = mediaId))
        }
    }

    suspend fun createVirtualAlbum(name: String): Long {
        return dao.insertVirtualAlbum(VirtualAlbumEntity(name = name.trim()))
    }

    suspend fun deleteVirtualAlbum(albumId: Long) {
        dao.deleteVirtualAlbum(albumId)
    }

    fun createTrashRequest(items: List<MediaItem>): IntentSender? {
        if (items.isEmpty()) return null
        return runCatching {
            ScopedMediaWriter.createTrashIntentSender(context, items.map { it.contentUri })
        }.getOrNull()
    }

    fun createUntrashRequest(items: List<MediaItem>): IntentSender? {
        if (items.isEmpty()) return null
        return runCatching {
            MediaStore.createTrashRequest(context.contentResolver, items.map { it.contentUri }, false).intentSender
        }.getOrNull()
    }

    suspend fun moveToRecycleBin(item: MediaItem): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            return@withContext false
        }
        val maxCopyBytes = (context.filesDir.usableSpace - 64L * 1024L * 1024L)
            .coerceAtMost(250L * 1024L * 1024L)
        if (item.sizeBytes > maxCopyBytes) return@withContext false

        runCatching {
            val safeName = File(item.displayName).name.replace(Regex("[/\\\\]"), "_")
            val target = File(binDir, "${System.currentTimeMillis()}_${item.id}_$safeName")
            val copied = context.contentResolver.openInputStream(item.contentUri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
                true
            } ?: run {
                val source = File(item.path)
                if (source.exists()) {
                    source.copyTo(target, overwrite = true)
                    true
                } else {
                    false
                }
            }
            if (!copied) return@withContext false

            // Write DB entry BEFORE deleting original so a crash mid-move never orphans a file.
            val rowId = dao.insertBinItem(
                RecycleBinEntity(
                    originalMediaId = item.id,
                    displayName = item.displayName,
                    originalPath = item.path,
                    binFilePath = target.absolutePath,
                    mimeType = item.mimeType,
                    sizeBytes = item.sizeBytes,
                ),
            )
            val deleted = runCatching {
                context.contentResolver.delete(item.contentUri, null, null) > 0
            }.getOrDefault(false) || runCatching { File(item.path).delete() }.getOrDefault(false)

            if (!deleted) {
                dao.deleteBinItem(rowId)
                target.delete()
                return@withContext false
            }
            true
        }.getOrDefault(false)
    }

    suspend fun restoreFromBin(entry: RecycleBinEntity): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val binFile = File(entry.binFilePath)
            if (!binFile.exists() || binFile.length() <= 0L) {
                return@withContext false
            }
            val isVid = entry.mimeType.startsWith("video/", ignoreCase = true)
            val orig = File(entry.originalPath)
            val ext = orig.extension.ifBlank { if (isVid) "mp4" else "jpg" }
            val nameWithoutExt = orig.nameWithoutExtension.ifBlank { "restored_${System.currentTimeMillis()}" }
            val finalName = if (orig.exists()) "${nameWithoutExt}_restored_${System.currentTimeMillis()}.$ext" else orig.name
            val defaultRel = if (isVid) "Movies/AeroGallery" else "Pictures/AeroGallery"
            val relPath = extractRelativeFolderPath(entry.originalPath) ?: defaultRel
            val restoredUri = if (isVid) {
                ScopedMediaWriter.insertVideo(context, finalName, entry.mimeType.ifBlank { "video/mp4" }, relativePath = relPath) { out ->
                    binFile.inputStream().use { it.copyTo(out) }
                }
            } else {
                ScopedMediaWriter.insertImage(context, finalName, entry.mimeType.ifBlank { "image/jpeg" }, relativePath = relPath) { out ->
                    binFile.inputStream().use { it.copyTo(out) }
                }
            }
            if (restoredUri == null) return@withContext false
            dao.deleteBinItem(entry.id)
            binFile.delete()
            true
        }.getOrDefault(false)
    }

    suspend fun emptyRecycleBin() = withContext(Dispatchers.IO) {
        val entries = dao.observeRecycleBin().first()
        for (entry in entries) {
            val f = File(entry.binFilePath)
            if (!f.exists() || f.delete()) {
                dao.deleteBinItem(entry.id)
            }
        }
    }

    suspend fun purgeExpiredBinItems(autoPurgeDays: Int) = withContext(Dispatchers.IO) {
        val entries = dao.observeRecycleBin().first()
        if (autoPurgeDays > 0) {
            val cutoffMs = System.currentTimeMillis() - autoPurgeDays * 86_400_000L
            for (entry in entries) {
                if (entry.trashedAtMs < cutoffMs) {
                    val f = File(entry.binFilePath)
                    if (!f.exists() || f.delete()) {
                        dao.deleteBinItem(entry.id)
                    }
                }
            }
        }
        val activePaths = entries.mapTo(HashSet()) { File(it.binFilePath).absolutePath }
        binDir.listFiles()?.forEach { f ->
            if (f.isFile && f.absolutePath !in activePaths) f.delete()
        }
    }

    suspend fun toggleHideFolder(bucketId: String, path: String, hide: Boolean) {
        if (hide) {
            dao.hideFolder(HiddenFolderEntity(bucketId, path))
        } else {
            dao.unhideFolder(bucketId)
        }
    }

    fun getBinDirectorySizeBytes(): Long {
        return binDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    companion object {
        fun computeEffectiveTimestampSec(
            dateTakenMs: Long,
            dateModifiedSec: Long,
            dateAddedSec: Long,
        ): Long = if (dateTakenMs > 0L) {
            dateTakenMs / 1000L
        } else {
            listOf(dateModifiedSec, dateAddedSec).filter { it > 0L }.minOrNull() ?: 0L
        }

        fun extractRelativeFolderPath(originalPath: String): String? {
            val marker = "/storage/emulated/0/"
            val start = originalPath.indexOf(marker)
            if (start < 0) return null
            val rel = originalPath.substring(start + marker.length)
            val slash = rel.lastIndexOf('/')
            return if (slash > 0) rel.substring(0, slash) else null
        }
    }
}
