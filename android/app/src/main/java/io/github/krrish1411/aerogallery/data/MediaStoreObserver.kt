package io.github.krrish1411.aerogallery.data

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore

/**
 * Registers a debounced ContentObserver on MediaStore Images & Video URIs so newly
 * captured photos, screenshots, and downloads appear in the gallery automatically.
 */
class MediaStoreObserver(
    private val context: Context,
    private val debounceMs: Long = 350L,
    private val maxWaitMs: Long = 1_500L,
    private val onChanged: () -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var registered = false
    private var firstPendingTickMs = 0L
    @Volatile var pausedForBatch: Boolean = false
    @Volatile private var hasPendingChange: Boolean = false

    private val notifyRunnable = Runnable {
        firstPendingTickMs = 0L
        hasPendingChange = false
        onChanged()
    }

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            scheduleRefresh()
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleRefresh()
        }
    }

    private fun scheduleRefresh() {
        if (pausedForBatch) {
            hasPendingChange = true
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (firstPendingTickMs == 0L) firstPendingTickMs = now
        val elapsed = now - firstPendingTickMs
        val delay = if (elapsed >= maxWaitMs) 0L else minOf(debounceMs, maxWaitMs - elapsed)
        mainHandler.removeCallbacks(notifyRunnable)
        mainHandler.postDelayed(notifyRunnable, delay)
    }

    fun resumeAndFlush() {
        pausedForBatch = false
        if (hasPendingChange) {
            hasPendingChange = false
            firstPendingTickMs = 0L
            mainHandler.removeCallbacks(notifyRunnable)
            mainHandler.post(notifyRunnable)
        }
    }

    fun register() {
        if (registered) return
        val resolver = context.contentResolver
        runCatching {
            resolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
            resolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
            registered = true
        }
    }

    fun unregister() {
        mainHandler.removeCallbacks(notifyRunnable)
        if (!registered) return
        runCatching {
            context.contentResolver.unregisterContentObserver(observer)
        }
        registered = false
    }
}
