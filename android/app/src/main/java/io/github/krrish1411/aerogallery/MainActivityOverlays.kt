package io.github.krrish1411.aerogallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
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
    activeToolRoute: String?,
    viewerStartItem: MediaItem?,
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
                        onMasterKeyReady?.invoke(mk)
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
                expectedPinLength = app.vaultRepository.configuredPinLength(),
            )
            (vaultRoute == "open_real" || vaultRoute == "open_decoy") && activeVaultKey != null -> VaultMediaScreen(
                vaultRepository = app.vaultRepository,
                masterKey = activeVaultKey,
                isDecoySession = vaultRoute == "open_decoy",
                onLockAndExit = {
                    activeVaultKey.fill(0)
                    onVaultKeyChange(null)
                    onVaultRouteChange(null)
                },
                onWipeVault = {
                    scope.launch {
                        app.vaultRepository.wipeVault()
                        activeVaultKey.fill(0)
                        onVaultKeyChange(null)
                        onVaultRouteChange(null)
                        onNotify("Vault wiped securely")
                    }
                },
                onNotify = onNotify,
            )
            playerTarget != null -> VideoPlayerScreen(
                item = playerTarget,
                onBack = { onPlayerTargetChange(null) },
                onNotify = onNotify,
                onMediaMutated = onRefreshMedia,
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
                val viewerItems = if (activeToolRoute != null) listOf(viewerStartItem) else visiblePhotos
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
                    onDelete = { item ->
                        scope.launch {
                            val moved = app.mediaRepository.moveToRecycleBin(item)
                            onViewerItemChange(null)
                            onRefreshMedia()
                            onNotify(if (moved) "Moved to Recycle Bin" else "Could not move item to Recycle Bin")
                        }
                    },
                )
            }
            activeToolRoute == "link" -> LinkViewerScreen({ onToolRouteChange(null) }, onNotify)
            activeToolRoute == "heavy" -> HeavyMediaScreen(
                media = mediaItems,
                onBack = { onToolRouteChange(null) },
                onPreviewItem = { item -> if (item.isVideo) onPlayerTargetChange(item) else onViewerItemChange(item) },
                onTrashItem = { item ->
                    scope.launch {
                        app.mediaRepository.moveToRecycleBin(item)
                        onRefreshMedia()
                        onNotify("Moved to Recycle Bin")
                    }
                },
            )
            activeToolRoute == "duplicates" -> DuplicatesScreen(
                media = mediaItems,
                onBack = { onToolRouteChange(null) },
                onPreviewItem = { item -> if (item.isVideo) onPlayerTargetChange(item) else onViewerItemChange(item) },
                onTrashExtras = { extras ->
                    scope.launch {
                        extras.forEach { app.mediaRepository.moveToRecycleBin(it) }
                        onRefreshMedia()
                        onNotify("Trashed ${extras.size} duplicate(s)")
                    }
                },
            )
            activeToolRoute == "swipe" -> SmartSwipeCleanupScreen(
                media = mediaItems,
                onBack = { onToolRouteChange(null) },
                onTrashItem = { item ->
                    val moved = app.mediaRepository.moveToRecycleBin(item)
                    if (moved) onRefreshMedia()
                    moved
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
                onTrashOriginal = { item -> app.mediaRepository.moveToRecycleBin(item) },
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
