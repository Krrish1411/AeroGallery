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
    private val onChanged: () -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var registered = false

    private val notifyRunnable = Runnable { onChanged() }

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            scheduleRefresh()
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleRefresh()
        }
    }

    private fun scheduleRefresh() {
        mainHandler.removeCallbacks(notifyRunnable)
        mainHandler.postDelayed(notifyRunnable, debounceMs)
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
