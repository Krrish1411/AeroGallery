package io.github.krrish1411.aerogallery

import android.app.Activity
import android.content.Context
import androidx.compose.material3.SnackbarHostState
import io.github.krrish1411.aerogallery.data.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal fun deleteSelectedWithTrashFallback(
    app: AeroGalleryApp,
    context: Context,
    scope: CoroutineScope,
    selected: List<MediaItem>,
    snackbarHostState: SnackbarHostState,
    refreshMedia: () -> Unit,
) {
    scope.launch {
        val movedItems = mutableListOf<MediaItem>()
        val failedItems = mutableListOf<MediaItem>()
        selected.forEach {
            if (app.mediaRepository.moveToRecycleBin(it)) movedItems.add(it) else failedItems.add(it)
        }
        if (failedItems.isNotEmpty()) {
            val sender = app.mediaRepository.createTrashRequest(failedItems)
            if (sender != null && context is Activity) {
                runCatching { context.startIntentSenderForResult(sender, 1004, null, 0, 0, 0) }
            }
        }
        refreshMedia()
        if (movedItems.isNotEmpty()) {
            snackbarHostState.showSnackbar("Moved ${movedItems.size} item(s) to Recycle Bin")
        }
    }
}
