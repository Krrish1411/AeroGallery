package io.github.krrish1411.aerogallery

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.RecycleBinEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class OverlayTrashCoordinator(
    val trashSingleItem: (MediaItem) -> Unit,
    val requestSystemTrash: suspend (List<MediaItem>, Boolean) -> Boolean,
    val trashForSwipe: suspend (MediaItem) -> Boolean,
    val restoreLastTrashed: suspend (MediaItem, List<RecycleBinEntity>) -> Boolean,
    val trashOriginalsBatch: suspend (List<MediaItem>) -> Int,
)

/**
 * Coordinates Recycle Bin moves and awaited Android MediaStore system Trash / Untrash sheets
 * so callers only advance decks or show success after actual user confirmation.
 */
@Composable
internal fun rememberOverlayTrashCoordinator(
    app: AeroGalleryApp,
    scope: CoroutineScope,
    onViewerDismiss: () -> Unit,
    onRefreshMedia: () -> Unit,
    onNotify: (String) -> Unit,
): OverlayTrashCoordinator {
    var pendingTrashDeferred by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var pendingViewerDismiss by remember { mutableStateOf(false) }
    var systemTrashedIds by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val trashMutex = remember { Mutex() }

    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val accepted = result.resultCode == Activity.RESULT_OK
        val deferred = pendingTrashDeferred
        pendingTrashDeferred = null
        val shouldDismissViewer = pendingViewerDismiss
        pendingViewerDismiss = false
        if (accepted) {
            if (shouldDismissViewer) onViewerDismiss()
            onRefreshMedia()
        }
        if (deferred != null) {
            deferred.complete(accepted)
        } else if (accepted) {
            onNotify("Moved to system Trash")
        }
    }

    val requestSystemTrash: suspend (List<MediaItem>, Boolean) -> Boolean = { items, isTrash ->
        if (items.isEmpty()) {
            true
        } else {
            trashMutex.withLock {
                var allAccepted = true
                for (chunk in items.chunked(150)) {
                    val accepted = withContext(Dispatchers.Main) {
                        val sender = if (isTrash) {
                            app.mediaRepository.createTrashRequest(chunk)
                        } else {
                            app.mediaRepository.createUntrashRequest(chunk)
                        }
                        if (sender == null) {
                            false
                        } else {
                            val deferred = CompletableDeferred<Boolean>()
                            pendingTrashDeferred = deferred
                            pendingViewerDismiss = false
                            runCatching {
                                trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
                            }.onFailure {
                                pendingTrashDeferred = null
                                deferred.complete(false)
                            }
                            deferred.await()
                        }
                    }
                    if (!accepted) {
                        allAccepted = false
                        break
                    }
                }
                allAccepted
            }
        }
    }

    val trashSingleItem: (MediaItem) -> Unit = { item ->
        scope.launch {
            trashMutex.withLock {
                val moved = app.mediaRepository.moveToRecycleBin(item)
                if (moved) {
                    app.cacheManager.evictThumb(app, item.id, item.dateModifiedSec)
                    onViewerDismiss()
                    onRefreshMedia()
                    onNotify("Moved to Recycle Bin")
                } else {
                    withContext(Dispatchers.Main) {
                        val sender = app.mediaRepository.createTrashRequest(listOf(item))
                        if (sender != null) {
                            pendingViewerDismiss = true
                            runCatching {
                                trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
                            }.onFailure {
                                pendingViewerDismiss = false
                                onNotify("Could not open system Trash confirmation")
                            }
                        } else {
                            onNotify("Could not move item to Recycle Bin")
                        }
                    }
                }
            }
        }
    }

    val trashForSwipe: suspend (MediaItem) -> Boolean = { item ->
        val moved = app.mediaRepository.moveToRecycleBin(item)
        if (moved) {
            onRefreshMedia()
            true
        } else {
            val accepted = requestSystemTrash(listOf(item), true)
            if (accepted) {
                systemTrashedIds = (systemTrashedIds + item.id).distinct()
            }
            accepted
        }
    }

    val restoreLastTrashed: suspend (MediaItem, List<RecycleBinEntity>) -> Boolean = { item, recycleBinItems ->
        if (item.id in systemTrashedIds) {
            val restored = requestSystemTrash(listOf(item), false)
            if (restored) {
                systemTrashedIds = systemTrashedIds - item.id
            }
            restored
        } else {
            val entry = recycleBinItems.firstOrNull { it.originalPath == item.path }
            if (entry != null) {
                val ok = app.mediaRepository.restoreFromBin(entry)
                if (ok) onRefreshMedia()
                ok
            } else {
                false
            }
        }
    }

    val trashOriginalsBatch: suspend (List<MediaItem>) -> Int = { items ->
        if (items.isEmpty()) {
            0
        } else {
            var movedCount = 0
            val needSystemTrash = mutableListOf<MediaItem>()
            items.forEach { item ->
                if (app.mediaRepository.moveToRecycleBin(item)) movedCount++ else needSystemTrash.add(item)
            }
            if (needSystemTrash.isNotEmpty() && requestSystemTrash(needSystemTrash, true)) {
                systemTrashedIds = (systemTrashedIds + needSystemTrash.map { it.id }).distinct()
                movedCount += needSystemTrash.size
            }
            movedCount
        }
    }

    return remember(app, scope) {
        OverlayTrashCoordinator(
            trashSingleItem = trashSingleItem,
            requestSystemTrash = requestSystemTrash,
            trashForSwipe = trashForSwipe,
            restoreLastTrashed = restoreLastTrashed,
            trashOriginalsBatch = trashOriginalsBatch,
        )
    }
}
