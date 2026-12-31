package io.github.krrish1411.aerogallery

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.RecycleBinEntity
import io.github.krrish1411.aerogallery.data.VirtualAlbumEntity
import io.github.krrish1411.aerogallery.ui.editor.PhotoEditorScreen
import io.github.krrish1411.aerogallery.ui.photos.MediaViewerScreen
import io.github.krrish1411.aerogallery.ui.player.VideoPlayerScreen
import io.github.krrish1411.aerogallery.ui.tools.BatchJxlConverterScreen
import io.github.krrish1411.aerogallery.ui.tools.DuplicatesScreen
import io.github.krrish1411.aerogallery.ui.tools.ExifDateFixerScreen
import io.github.krrish1411.aerogallery.ui.tools.HeavyMediaScreen
import io.github.krrish1411.aerogallery.ui.tools.LinkViewerScreen
import io.github.krrish1411.aerogallery.ui.tools.RecycleBinScreen
import io.github.krrish1411.aerogallery.ui.tools.SmartSwipeCleanupScreen
import io.github.krrish1411.aerogallery.ui.vault.VaultGateScreen
import io.github.krrish1411.aerogallery.ui.vault.VaultMediaScreen
import io.github.krrish1411.aerogallery.ui.vault.VaultSetupScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Renders active full-screen overlays on top of the always-mounted [AeroGalleryTabsScaffold]
 * so closing a photo, video, editor, tool, or vault preserves LazyVerticalGrid scroll state.
 */
@Composable
fun MainActivityOverlays(
    app: AeroGalleryApp,
    scope: CoroutineScope,
    mediaItems: List<MediaItem>,
    visiblePhotos: List<MediaItem>,
    folders: List<FolderSummary>,
    virtualAlbums: List<VirtualAlbumEntity>,
    recycleBinItems: List<RecycleBinEntity>,
    recycleBinDays: Int,
    vaultRoute: String?,
    activeVaultKey: ByteArray?,
    pendingVaultImports: List<MediaItem> = emptyList(),
    onPendingVaultImportsConsumed: () -> Unit = {},
    activeToolRoute: String?,
    viewerStartItem: MediaItem?,
    viewerFilteredList: List<MediaItem>? = null,
    editorTarget: MediaItem?,
    playerTarget: MediaItem?,
    onVaultRouteChange: (String?) -> Unit,
    onVaultKeyChange: (ByteArray?) -> Unit,
    onToolRouteChange: (String?) -> Unit,
    onViewerItemChange: (MediaItem?) -> Unit,
    onEditorTargetChange: (MediaItem?) -> Unit,
    onPlayerTargetChange: (MediaItem?) -> Unit,
    onShowEditorPicker: () -> Unit,
    onShareItem: (MediaItem) -> Unit,
    onOpenInfo: (MediaItem) -> Unit,
    onRefreshMedia: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val hasToolOverlay = activeToolRoute != null
    val hasAnyOverlay = vaultRoute != null ||
        playerTarget != null ||
        editorTarget != null ||
        viewerStartItem != null ||
        hasToolOverlay

    if (!hasAnyOverlay) return

    val activity = LocalContext.current as? Activity
    val vaultActive = vaultRoute != null
    DisposableEffect(vaultActive, activity) {
        if (vaultActive) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (vaultActive) activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onViewerItemChange(null)
            onRefreshMedia()
            onNotify("Moved to system Trash")
        }
    }

    val trashSingleItem: (MediaItem) -> Unit = { item ->
        scope.launch {
            val moved = app.mediaRepository.moveToRecycleBin(item)
            if (moved) {
                onViewerItemChange(null)
                onRefreshMedia()
                onNotify("Moved to Recycle Bin")
            } else {
                val sender = app.mediaRepository.createTrashRequest(listOf(item))
                if (sender != null) {
                    trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
                } else {
                    onNotify("Could not move item to Recycle Bin")
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) {},
    ) {
        when {
            vaultRoute == "setup" -> VaultSetupScreen(
                onBack = { onVaultRouteChange(null) },
                onSetupComplete = { pin, recoveryKey, decoyPin, onMasterKeyReady ->
                    scope.launch {
                        val mk = app.vaultRepository.createVault(pin, recoveryKey, decoyPin)
                        onVaultKeyChange(mk)
                        onVaultRouteChange("open_real")
                        onMasterKeyReady?.invoke(mk.copyOf())
                        onNotify("Encrypted Vault created")
                    }
                },
            )
            vaultRoute == "gate" -> VaultGateScreen(
                onBack = { onVaultRouteChange(null) },
                onUnlockSuccess = { isDecoy, mk ->
                    onVaultKeyChange(mk)
                    onVaultRouteChange(if (isDecoy) "open_decoy" else "open_real")
                },
                onSubmitSecret = { secret -> app.vaultRepository.unlockWithSecret(secret) },
                expectedPinLength = 0,
            )
            (vaultRoute == "open_real" || vaultRoute == "open_decoy") && activeVaultKey != null -> VaultMediaScreen(
                vaultRepository = app.vaultRepository,
                masterKey = activeVaultKey,
                isDecoySession = vaultRoute == "open_decoy",
                pendingImports = pendingVaultImports,
                onPendingVaultImportsConsumed = onPendingVaultImportsConsumed,
                onLockAndExit = {
                    activeVaultKey.fill(0)
                    onVaultKeyChange(null)
                    onVaultRouteChange(null)
                },
                onWipeVault = {
                    scope.launch {
                        val isDecoy = vaultRoute == "open_decoy"
                        app.vaultRepository.wipeVault(isDecoy = isDecoy, masterKey = activeVaultKey)
                        activeVaultKey.fill(0)
                        onVaultKeyChange(null)
                        onVaultRouteChange(null)
                        onNotify("Vault wiped securely")
                    }
                },
                onVaultRestored = {
                    activeVaultKey.fill(0)
                    onVaultKeyChange(null)
                    onVaultRouteChange("gate")
                    onNotify("Vault restored — unlock with backup PIN")
                },
                onNotify = onNotify,
            )
            playerTarget != null -> VideoPlayerScreen(
                item = playerTarget,
                onBack = { onPlayerTargetChange(null) },
                onNotify = onNotify,
                onMediaSaved = onRefreshMedia,
            )
            editorTarget != null -> PhotoEditorScreen(
                item = editorTarget,
                onBack = { onEditorTargetChange(null) },
                onSaved = { msg ->
                    onEditorTargetChange(null)
                    onRefreshMedia()
                    onNotify(msg)
                },
                onNotify = onNotify,
                onPickAnotherPhoto = onShowEditorPicker,
            )
            viewerStartItem != null -> {
                val viewerItems = when {
                    activeToolRoute != null -> listOf(viewerStartItem)
                    !viewerFilteredList.isNullOrEmpty() -> viewerFilteredList
                    else -> visiblePhotos
                }
                val startIdx = viewerItems.indexOfFirst { it.id == viewerStartItem.id }.coerceAtLeast(0)
                MediaViewerScreen(
                    items = viewerItems,
                    initialIndex = startIdx,
                    onBack = { onViewerItemChange(null) },
                    onShare = onShareItem,
                    onEditPlaceholder = { item ->
                        if (item.isVideo) onPlayerTargetChange(item) else onEditorTargetChange(item)
                    },
                    onOpenVideo = { item -> onPlayerTargetChange(item) },
                    onOpenInfo = onOpenInfo,
                    onToggleFavorite = { item ->
                        scope.launch {
                            app.mediaRepository.toggleFavorite(item.id, item.isFavorite)
                            onRefreshMedia()
                        }
                    },
                    onNotify = onNotify,
                    onDelete = trashSingleItem,
                )
            }
            activeToolRoute == "link" -> LinkViewerScreen({ onToolRouteChange(null) }, onNotify)
            activeToolRoute == "heavy" -> HeavyMediaScreen(
                media = mediaItems,
                onBack = { onToolRouteChange(null) },
                onPreviewItem = { item -> if (item.isVideo) onPlayerTargetChange(item) else onViewerItemChange(item) },
                onTrashItem = trashSingleItem,
            )
            activeToolRoute == "duplicates" -> DuplicatesScreen(
                media = mediaItems,
                onBack = { onToolRouteChange(null) },
                onPreviewItem = { item -> if (item.isVideo) onPlayerTargetChange(item) else onViewerItemChange(item) },
                onTrashExtras = { extras ->
                    scope.launch {
                        val sender = app.mediaRepository.createTrashRequest(extras)
                        if (sender != null) {
                            trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        } else {
                            extras.forEach { app.mediaRepository.moveToRecycleBin(it) }
                            onRefreshMedia()
                            onNotify("Trashed ${extras.size} duplicate(s)")
                        }
                    }
                },
            )
            activeToolRoute == "swipe" -> SmartSwipeCleanupScreen(
                media = mediaItems,
                onBack = { onToolRouteChange(null) },
                onTrashItem = { item ->
                    val moved = app.mediaRepository.moveToRecycleBin(item)
                    if (moved) {
                        onRefreshMedia()
                        true
                    } else {
                        val sender = app.mediaRepository.createTrashRequest(listOf(item))
                        if (sender != null) {
                            trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
                            true
                        } else {
                            false
                        }
                    }
                },
                onRestoreLastTrashed = { item ->
                    val entry = recycleBinItems.firstOrNull { it.originalPath == item.path }
                    if (entry != null) {
                        app.mediaRepository.restoreFromBin(entry)
                        onRefreshMedia()
                    }
                },
            )
            activeToolRoute == "jxl" -> BatchJxlConverterScreen(
                media = mediaItems,
                folders = folders,
                virtualAlbums = virtualAlbums,
                loadAlbumMediaIds = { id -> app.database.dao().observeAlbumMediaIds(id).first().toSet() },
                onBack = { onToolRouteChange(null) },
                onNotify = onNotify,
                onTrashOriginal = { item ->
                    val moved = app.mediaRepository.moveToRecycleBin(item)
                    if (moved) {
                        true
                    } else {
                        val sender = app.mediaRepository.createTrashRequest(listOf(item))
                        if (sender != null) {
                            trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
                            true
                        } else {
                            false
                        }
                    }
                },
                onComplete = onRefreshMedia,
            )
            activeToolRoute == "date" -> ExifDateFixerScreen(
                media = mediaItems,
                onBack = { onToolRouteChange(null) },
                onNotify = onNotify,
                onComplete = onRefreshMedia,
            )
            activeToolRoute == "bin" -> RecycleBinScreen(
                items = recycleBinItems,
                autoPurgeDays = recycleBinDays,
                onBack = { onToolRouteChange(null) },
                onRestore = { entry ->
                    scope.launch {
                        app.mediaRepository.restoreFromBin(entry)
                        onRefreshMedia()
                        onNotify("Restored ${entry.displayName}")
                    }
                },
                onEmptyAll = {
                    scope.launch {
                        app.mediaRepository.emptyRecycleBin()
                        onNotify("Recycle Bin emptied")
                    }
                },
            )
        }
    }
}
