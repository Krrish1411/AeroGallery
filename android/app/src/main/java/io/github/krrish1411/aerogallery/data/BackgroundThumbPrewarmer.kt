package io.github.krrish1411.aerogallery.data

import android.content.Context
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
    private val warmupDispatcher = Dispatchers.IO.limitedParallelism(2)

    val isUiBusy = MutableStateFlow(false)
    private val isPaused = MutableStateFlow(false)
    private var warmupJob: Job? = null

    fun setUiBusy(busy: Boolean) {
        isUiBusy.value = busy
    }

    fun setPaused(paused: Boolean) {
        isPaused.value = paused
    }

    fun startWarmup(
        scope: CoroutineScope,
        items: List<MediaItem>,
        thumbSizePx: Int = 200,
    ) {
        warmupJob?.cancel()
        if (items.isEmpty()) return

        warmupJob = scope.launch(warmupDispatcher) {
            val shouldHold = combine(isUiBusy, isPaused) { busy, paused -> busy || paused }

            for (item in items) {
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

                val existing = LocalThumbFetcher.cacheFileFor(cacheManager, item, thumbSizePx)
                if (existing.exists() && existing.length() > 0L) {
                    continue
                }

                LocalThumbFetcher.warmSingleThumb(
                    context = appContext,
                    cacheManager = cacheManager,
                    item = item,
                    sizePx = thumbSizePx,
                )
                delay(8L)
            }
        }
    }

    fun cancel() {
        warmupJob?.cancel()
        warmupJob = null
    }
}
