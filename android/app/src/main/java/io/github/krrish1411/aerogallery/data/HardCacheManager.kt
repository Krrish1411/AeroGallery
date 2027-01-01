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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Strict L2 disk LRU hard cache cap manager (25 MB – 500 MB, default 100 MB).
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
    private val crispCacheDir = File(appContext.cacheDir, "aero_crisp").apply { mkdirs() }
    private val shareTmpDir = File(appContext.cacheDir, "share_tmp").apply { mkdirs() }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val evicting = AtomicBoolean(false)
    private val crispTrimming = AtomicBoolean(false)
    private val crispWrites = AtomicInteger(0)

    private val _usageBytes = MutableStateFlow(0L)
    val usageBytes: StateFlow<Long> = _usageBytes.asStateFlow()

    fun getThumbCacheDir(): File = thumbCacheDir.apply { mkdirs() }

    fun getCrispCacheDir(): File = crispCacheDir.apply { mkdirs() }

    /** Main-thread-safe cap lookup used during Coil ImageLoader initialization (no runBlocking). */
    fun getFastCacheCapMb(): Int = fastPrefs.getInt(KEY_CACHE_CAP_MB, 100).coerceIn(25, MAX_CACHE_CAP_MB)

    fun syncFastCacheCapMb(capMb: Int) {
        fastPrefs.edit().putInt(KEY_CACHE_CAP_MB, capMb.coerceIn(25, MAX_CACHE_CAP_MB)).apply()
    }

    /** Called by LocalThumbFetcher when a new WebP thumbnail is persisted to disk. */
    fun onThumbWritten(deltaBytes: Long) {
        if (deltaBytes <= 0L) return
        val newTotal = _usageBytes.updateAndGet { it + deltaBytes }
        val capBytes = (getFastCacheCapMb().toLong() * 1024L * 1024L * 3L) / 4L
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

    fun onCrispThumbWritten() {
        if (crispWrites.incrementAndGet() % 40 == 0) {
            ioScope.launch { trimCrispLruIfNeeded() }
        }
    }

    fun trimCrispLruIfNeeded(maxBytes: Long = 55L * 1024L * 1024L) {
        if (!crispTrimming.compareAndSet(false, true)) return
        try {
            val dir = crispCacheDir
            if (!dir.exists()) return
            val files = dir.listFiles()?.filter { it.isFile } ?: return
            var total = files.sumOf { it.length() }
            if (total <= maxBytes) return
            val target = (maxBytes * 80L) / 100L
            for (file in files.sortedBy { it.lastModified() }) {
                if (total <= target) break
                val len = file.length()
                if (file.delete()) total -= len
            }
            _usageBytes.value = computeDirectorySize(thumbCacheDir) +
                total.coerceAtLeast(0L) +
                computeDirectorySize(shareTmpDir)
        } finally {
            crispTrimming.set(false)
        }
    }

    suspend fun refreshUsage() = withContext(Dispatchers.IO) {
        val total = computeDirectorySize(thumbCacheDir) +
            computeDirectorySize(crispCacheDir)
        _usageBytes.value = total
    }

    suspend fun enforceCap() = withContext(Dispatchers.IO) {
        val capMb = preferences.settings.first().cacheCapMb.coerceIn(25, MAX_CACHE_CAP_MB)
        syncFastCacheCapMb(capMb)
        val capBytes = (capMb.toLong() * 1024L * 1024L * 3L) / 4L
        trimCrispLruIfNeeded(minOf(55L * 1024L * 1024L, capBytes / 3L))
        val highWaterMark = (capBytes * 95L) / 100L
        if (computeDirectorySize(thumbCacheDir) + computeDirectorySize(crispCacheDir) > highWaterMark) {
            evictOldestToTarget((capBytes * 80L) / 100L)
        } else {
            refreshUsage()
        }
    }

    fun evictThumb(appContext: Context, mediaId: Long, dateModifiedSec: Long) {
        ioScope.launch {
            thumbCacheDir.listFiles { f -> f.isFile && f.name.startsWith("t_${mediaId}_") }
                ?.forEach { it.delete() }
            runCatching {
                val mem = coil3.SingletonImageLoader.get(appContext).memoryCache
                mem?.remove(coil3.memory.MemoryCache.Key("lt_${mediaId}_${dateModifiedSec}_c320"))
            }
            refreshUsage()
        }
    }

    private fun evictOldestToTarget(targetBytes: Long) {
        val files = thumbCacheDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.sortedBy { it.lastModified() }
            ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= targetBytes) break
            val len = file.length()
            if (file.delete()) total -= len
        }
        _usageBytes.value = total.coerceAtLeast(0L) +
            computeDirectorySize(crispCacheDir) +
            computeDirectorySize(shareTmpDir)
    }

    suspend fun purgeAllCache(): Long = withContext(Dispatchers.IO) {
        val before = computeDirectorySize(thumbCacheDir) +
            computeDirectorySize(crispCacheDir) +
            computeDirectorySize(shareTmpDir)
        runCatching {
            val loader = coil3.SingletonImageLoader.get(appContext)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        clearDirectory(thumbCacheDir)
        clearDirectory(crispCacheDir)
        clearDirectory(shareTmpDir)
        _usageBytes.value = 0L
        before
    }

    suspend fun purgeShareTemp() = withContext(Dispatchers.IO) {
        // Keep temp share files for 24 hours so background Gmail/WhatsApp sends never break mid-upload.
        val cutoffMs = System.currentTimeMillis() - 86_400_000L
        shareTmpDir.listFiles()?.forEach { child ->
            if (child.lastModified() < cutoffMs) {
                if (child.isDirectory) child.deleteRecursively() else child.delete()
            }
        }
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
        private const val MAX_CACHE_CAP_MB = 500
    }
}
