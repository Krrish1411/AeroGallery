package io.github.krrish1411.aerogallery.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Strict L2 disk LRU hard cache cap manager (25 MB – 1024 MB, default 100 MB).
 * Tracks real WebP thumbnail files written by [LocalThumbFetcher] and evicts oldest-first
 * when usage exceeds 95% of the configured cap (keeping the newest 80%).
 */
class HardCacheManager(
    context: Context,
    private val preferences: AeroPreferences,
) {
    private val appContext = context.applicationContext
    private val fastPrefs = appContext.getSharedPreferences(FAST_PREFS_NAME, Context.MODE_PRIVATE)
    private val thumbCacheDir = File(appContext.cacheDir, "aero_thumbs").apply { mkdirs() }
    private val shareTmpDir = File(appContext.cacheDir, "share_tmp").apply { mkdirs() }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val evicting = AtomicBoolean(false)

    private val _usageBytes = MutableStateFlow(0L)
    val usageBytes: StateFlow<Long> = _usageBytes.asStateFlow()

    fun getThumbCacheDir(): File = thumbCacheDir.apply { mkdirs() }

    /** Main-thread-safe cap lookup used during Coil ImageLoader initialization (no runBlocking). */
    fun getFastCacheCapMb(): Int = fastPrefs.getInt(KEY_CACHE_CAP_MB, 100).coerceIn(25, 1024)

    fun syncFastCacheCapMb(capMb: Int) {
        fastPrefs.edit().putInt(KEY_CACHE_CAP_MB, capMb.coerceIn(25, 1024)).apply()
    }

    /** Called by LocalThumbFetcher when a new WebP thumbnail is persisted to disk. */
    fun onThumbWritten(deltaBytes: Long) {
        if (deltaBytes <= 0L) return
        val newTotal = _usageBytes.updateAndGet { it + deltaBytes }
        val capBytes = getFastCacheCapMb().toLong() * 1024L * 1024L
        if (newTotal > (capBytes * 95L) / 100L && evicting.compareAndSet(false, true)) {
            ioScope.launch {
                try {
                    evictOldestToTarget((capBytes * 80L) / 100L)
                } finally {
                    evicting.set(false)
                }
            }
        }
    }

    suspend fun refreshUsage() = withContext(Dispatchers.IO) {
        val total = computeDirectorySize(thumbCacheDir) + computeDirectorySize(shareTmpDir)
        _usageBytes.value = total
    }

    suspend fun enforceCap() = withContext(Dispatchers.IO) {
        val capMb = preferences.settings.first().cacheCapMb.coerceIn(25, 1024)
        syncFastCacheCapMb(capMb)
        val capBytes = capMb.toLong() * 1024L * 1024L
        val highWaterMark = (capBytes * 95L) / 100L
        if (computeDirectorySize(thumbCacheDir) > highWaterMark) {
            evictOldestToTarget((capBytes * 80L) / 100L)
        } else {
            refreshUsage()
        }
    }

    private fun evictOldestToTarget(targetBytes: Long) {
        val files = thumbCacheDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.lastModified() }
            ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= targetBytes) break
            val len = file.length()
            if (file.delete()) total -= len
        }
        _usageBytes.value = total.coerceAtLeast(0L) + computeDirectorySize(shareTmpDir)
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
        _usageBytes.value = 0L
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
            if (child.isDirectory) child.deleteRecursively() else child.delete()
        }
    }

    companion object {
        private const val FAST_PREFS_NAME = "aero_fast_prefs"
        private const val KEY_CACHE_CAP_MB = "cache_cap_mb"
    }
}
