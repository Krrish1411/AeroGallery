package io.github.krrish1411.aerogallery

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.krrish1411.aerogallery.data.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Registers an Activity Result launcher for multi-select system Trash confirmation so
 * [refreshMedia] and confirmation snackbars run strictly after `RESULT_OK`.
 */
@Composable
internal fun rememberDeleteSelectedWithTrashFallback(
    app: AeroGalleryApp,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    refreshMedia: () -> Unit,
): (List<MediaItem>) -> Unit {
    var pendingSystemCount by remember { mutableIntStateOf(0) }
    var pendingMovedCount by remember { mutableIntStateOf(0) }

    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val sysCount = pendingSystemCount
        val movedCount = pendingMovedCount
        pendingSystemCount = 0
        pendingMovedCount = 0
        if (result.resultCode == Activity.RESULT_OK) {
            refreshMedia()
            val total = movedCount + sysCount
            scope.launch { snackbarHostState.showSnackbar("Moved $total item(s) to Trash") }
        } else if (movedCount > 0) {
            refreshMedia()
            scope.launch { snackbarHostState.showSnackbar("Moved $movedCount item(s) to Recycle Bin") }
        }
    }

    return remember(app, scope, snackbarHostState, refreshMedia) {
        { selected: List<MediaItem> ->
            scope.launch {
                var movedCount = 0
                val failedItems = mutableListOf<MediaItem>()
                selected.forEach {
                    if (app.mediaRepository.moveToRecycleBin(it)) movedCount++ else failedItems.add(it)
                }
                if (failedItems.isNotEmpty()) {
                    val sender = app.mediaRepository.createTrashRequest(failedItems)
                    if (sender != null) {
                        pendingSystemCount = failedItems.size
                        pendingMovedCount = movedCount
                        runCatching {
                            trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        }.onFailure {
                            pendingSystemCount = 0
                            pendingMovedCount = 0
                            if (movedCount > 0) {
                                refreshMedia()
                                snackbarHostState.showSnackbar("Moved $movedCount item(s) to Recycle Bin")
                            }
                        }
                        return@launch
                    }
                }
                if (movedCount > 0) {
                    refreshMedia()
                    snackbarHostState.showSnackbar("Moved $movedCount item(s) to Recycle Bin")
                }
            }
        }
    }
}
