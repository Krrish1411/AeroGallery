package io.github.krrish1411.aerogallery.data

import android.content.Context
import androidx.compose.runtime.Immutable
import io.github.krrish1411.aerogallery.bridge.LocalThumbFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@Immutable
data class WarmupProgress(
    val done: Int = 0,
    val total: Int = 0,
    val isRunning: Boolean = false,
) {
    val percent: Int
        get() = if (total <= 0) 100 else ((done * 100) / total).coerceIn(0, 100)
}

/**
 * Low-priority background micro-thumbnail pre-warmer.
 * Silently warms L2 WebP thumbnails during idle moments so jumping years
 * via the timeline scrubber hits disk cache in < 1 ms.
 */
class BackgroundThumbPrewarmer(
    context: Context,
    private val cacheManager: HardCacheManager,
) {
    private val appContext = context.applicationContext

    @OptIn(ExperimentalCoroutinesApi::class)
    private val warmupDispatcher = Dispatchers.IO.limitedParallelism(3)

    val isUiBusy = MutableStateFlow(false)
    val progress = MutableStateFlow(WarmupProgress())
    private val isPaused = MutableStateFlow(false)
    private val warmupJob = AtomicReference<Job?>(null)
    private val legacyCleaned = AtomicBoolean(false)

    fun setUiBusy(busy: Boolean) {
        isUiBusy.value = busy
    }

    fun setPaused(paused: Boolean) {
        isPaused.value = paused
    }

    fun startWarmup(
        scope: CoroutineScope,
        items: List<MediaItem>,
        @Suppress("UNUSED_PARAMETER") thumbSizePx: Int = LocalThumbFetcher.CANONICAL_PX,
    ) {
        if (items.isEmpty()) {
            warmupJob.getAndSet(null)?.cancel()
            progress.value = WarmupProgress()
            return
        }

        val newJob = scope.launch(warmupDispatcher) {
            if (legacyCleaned.compareAndSet(false, true)) {
                cacheManager.getThumbCacheDir().listFiles()?.forEach { f ->
                    if (f.isFile && f.name.startsWith("t_") && !f.name.endsWith("_c320.webp")) {
                        f.delete()
                    }
                }
                cacheManager.getCrispCacheDir().listFiles()?.forEach { f ->
                    if (f.isFile) f.delete()
                }
                cacheManager.refreshUsage()
            }

            val total = items.size
            val uncached = ArrayList<MediaItem>()
            var alreadyCached = 0
            for (item in items) {
                if (!isActive) return@launch
                val existing = LocalThumbFetcher.cacheFileFor(cacheManager, item)
                if (existing.exists() && existing.length() > 0L) {
                    alreadyCached++
                } else {
                    uncached.add(item)
                }
            }

            if (uncached.isEmpty()) {
                progress.value = WarmupProgress(done = total, total = total, isRunning = false)
                return@launch
            }

            var done = alreadyCached
            progress.value = WarmupProgress(done = done, total = total, isRunning = true)

            val shouldHold = combine(isUiBusy, isPaused) { busy, paused -> busy || paused }
            var processedSinceEmit = 0

            try {
                for (item in uncached) {
                    if (!isActive) break

                    val capBytes = cacheManager.getFastCacheCapMb().toLong() * 1024L * 1024L
                    val stopThreshold = (capBytes * 85L) / 100L
                    if (cacheManager.usageBytes.value >= stopThreshold) {
                        break
                    }

                    if (isUiBusy.value || isPaused.value) {
                        shouldHold.first { !it }
                        delay(180L)
                        if (!isActive) break
                    }

                    LocalThumbFetcher.warmSingleThumb(
                        context = appContext,
                        cacheManager = cacheManager,
                        item = item,
                    )
                    done++
                    processedSinceEmit++
                    if (processedSinceEmit >= 10) {
                        processedSinceEmit = 0
                        progress.value = WarmupProgress(done = done, total = total, isRunning = true)
                    }
                    if (!isUiBusy.value) {
                        delay(3L)
                    }
                }
            } finally {
                progress.value = WarmupProgress(done = done, total = total, isRunning = false)
            }
        }
        warmupJob.getAndSet(newJob)?.cancel()
    }

    fun cancel() {
        warmupJob.getAndSet(null)?.cancel()
        progress.value = progress.value.copy(isRunning = false)
    }
}
