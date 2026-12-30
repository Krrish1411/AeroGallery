package io.github.krrish1411.aerogallery.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Strict L2 disk LRU hard cache cap manager (25 MB – 500 MB, default 100 MB).
 * Enforces eviction whenever usage exceeds 95% of the user's cap.
 */
class HardCacheManager(
    context: Context,
    private val preferences: AeroPreferences,
) {
    private val appContext = context.applicationContext
    private val thumbCacheDir = File(appContext.cacheDir, "aero_thumbs").apply { mkdirs() }
    private val shareTmpDir = File(appContext.cacheDir, "share_tmp").apply { mkdirs() }

    private val _usageBytes = MutableStateFlow(0L)
    val usageBytes: StateFlow<Long> = _usageBytes.asStateFlow()

    fun getThumbCacheDir(): File = thumbCacheDir.apply { mkdirs() }

    suspend fun refreshUsage() = withContext(Dispatchers.IO) {
        val seen = HashSet<String>()
        var total = 0L
        listOf(thumbCacheDir, shareTmpDir, appContext.cacheDir).forEach { root ->
            if (!root.exists()) return@forEach
            root.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val key = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                    if (seen.add(key)) total += file.length()
                }
            }
        }
        _usageBytes.value = total
    }

    suspend fun enforceCap() = withContext(Dispatchers.IO) {
        val capMb = preferences.settings.first().cacheCapMb
        val capBytes = capMb.toLong() * 1024L * 1024L
        val highWaterMark = (capBytes * 95L) / 100L

        val files = thumbCacheDir.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.lastModified() }
            .toMutableList()

        var total = files.sumOf { it.length() }
        var idx = 0
        while (total > highWaterMark && idx < files.size) {
            val oldest = files[idx]
            val len = oldest.length()
            if (oldest.delete()) {
                total -= len
            }
            idx++
        }
        _usageBytes.value = total + computeDirectorySize(shareTmpDir)
    }

    suspend fun purgeAllCache(): Long = withContext(Dispatchers.IO) {
        val before = computeDirectorySize(thumbCacheDir) + computeDirectorySize(shareTmpDir)
        runCatching {
            val loader = coil3.SingletonImageLoader.get(appContext)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        clearDirectory(thumbCacheDir)
        clearDirectory(shareTmpDir)
        refreshUsage()
        before
    }

    suspend fun purgeShareTemp() = withContext(Dispatchers.IO) {
        clearDirectory(shareTmpDir)
        refreshUsage()
    }

    fun getShareTempDir(): File = shareTmpDir.apply { mkdirs() }

    private fun computeDirectorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun clearDirectory(dir: File) {
        if (!dir.exists()) return
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                child.deleteRecursively()
            } else {
                child.delete()
            }
        }
    }
}
