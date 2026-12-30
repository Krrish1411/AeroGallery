package io.github.krrish1411.aerogallery

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.platform.BiometricStrongHelper
import io.github.krrish1411.aerogallery.platform.VaultLockGuard
import io.github.krrish1411.aerogallery.ui.components.AeroTab
import io.github.krrish1411.aerogallery.ui.editor.EditorPhotoPickerSheet
import io.github.krrish1411.aerogallery.ui.editor.PhotoEditorScreen
import io.github.krrish1411.aerogallery.ui.photos.MediaInfoSheet
import io.github.krrish1411.aerogallery.ui.photos.MediaViewerScreen
import io.github.krrish1411.aerogallery.ui.photos.SmartShareSheet
import io.github.krrish1411.aerogallery.ui.player.VideoPlayerScreen
import io.github.krrish1411.aerogallery.ui.theme.AeroTheme
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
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
import io.github.krrish1411.aerogallery.ui.welcome.WelcomeScreen
import io.github.krrish1411.aerogallery.ui.welcome.WelcomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : FragmentActivity() {
    val vaultAutoLockTick = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as AeroGalleryApp
        setContent { AeroGalleryRoot(app, vaultAutoLockTick) }
    }

    override fun onPause() {
        BiometricStrongHelper.clearPendingAuth()
        VaultLockGuard.recordBackgroundPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (VaultLockGuard.shouldAutoLockOnResume(graceMs = 30_000L)) {
            vaultAutoLockTick.value += 1
        }
        val app = application as AeroGalleryApp
        lifecycleScope.launch(Dispatchers.IO) { app.cacheManager.purgeShareTemp() }
    }
}

@Composable
private fun AeroGalleryRoot(app: AeroGalleryApp, vaultAutoLockTick: MutableStateFlow<Int>) {
    val settingsOrNull by app.preferences.settings.collectAsState(initial = null)
    val settings = settingsOrNull ?: run {
        Box(modifier = Modifier.fillMaxSize().background(AeroTokens.LightBgCanvas))
        return
    }

    val cacheUsage by app.cacheManager.usageBytes.collectAsState()
    val virtualAlbums by app.mediaRepository.virtualAlbums.collectAsState(initial = emptyList())
    val recycleBinItems by app.mediaRepository.recycleBinItems.collectAsState(initial = emptyList())

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val notify: (String) -> Unit = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }

    var activeTab by remember { mutableStateOf(AeroTab.PHOTOS) }
    var activeFolder by remember { mutableStateOf<FolderSummary?>(null) }
    var mediaItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var isInitialLoading by remember { mutableStateOf(true) }
    var viewerStartItem by remember { mutableStateOf<MediaItem?>(null) }
    var editorTarget by remember { mutableStateOf<MediaItem?>(null) }
    var showEditorPicker by remember { mutableStateOf(false) }
    var playerTarget by remember { mutableStateOf<MediaItem?>(null) }
    var shareTargets by remember { mutableStateOf<List<MediaItem>?>(null) }
    var infoTarget by remember { mutableStateOf<MediaItem?>(null) }
    var activeToolRoute by remember { mutableStateOf<String?>(null) }
    var vaultRoute by remember { mutableStateOf<String?>(null) }
    var activeVaultKey by remember { mutableStateOf<ByteArray?>(null) }
    val autoLockSignal by vaultAutoLockTick.collectAsState()

    LaunchedEffect(autoLockSignal) {
        if (autoLockSignal > 0 && vaultRoute?.startsWith("open") == true) {
            activeVaultKey?.fill(0)
            activeVaultKey = null
            vaultRoute = "gate"
        }
    }

    val refreshMedia: () -> Unit = {
        scope.launch {
            mediaItems = app.mediaRepository.loadAllMedia(settings.showNoMediaFolders)
            isInitialLoading = false
        }
    }

    LaunchedEffect(Unit) { app.cacheManager.refreshUsage() }
    LaunchedEffect(settings.recycleBinDays) { app.mediaRepository.purgeExpiredBinItems(settings.recycleBinDays) }
    LaunchedEffect(settings.onboardingCompleted, settings.showNoMediaFolders) {
        if (settings.onboardingCompleted) refreshMedia()
    }

    val folders = remember(mediaItems) {
        mediaItems.groupBy { it.bucketId }.mapNotNull { (bucketId, items) ->
            val first = items.firstOrNull() ?: return@mapNotNull null
            FolderSummary(bucketId, first.bucketName, File(first.path).parent.orEmpty(), items.size, first.contentUri)
        }.sortedByDescending { it.itemCount }
    }
    val visiblePhotos = remember(mediaItems, activeFolder) {
        val folder = activeFolder
        if (folder == null) mediaItems else mediaItems.filter { it.bucketId == folder.bucketId }
    }

    AeroTheme(settings.themeMode, settings.accentPreset, settings.reducedMotion) {
        val canHandleBack = infoTarget != null ||
            shareTargets != null ||
            showEditorPicker ||
            playerTarget != null ||
            editorTarget != null ||
            activeToolRoute != null ||
            vaultRoute != null ||
            viewerStartItem != null ||
            activeFolder != null ||
            activeTab != AeroTab.PHOTOS

        BackHandler(enabled = canHandleBack) {
            when {
                infoTarget != null -> infoTarget = null
                shareTargets != null -> shareTargets = null
                showEditorPicker -> showEditorPicker = false
                playerTarget != null -> playerTarget = null
                editorTarget != null -> editorTarget = null
                viewerStartItem != null -> viewerStartItem = null
                activeToolRoute != null -> activeToolRoute = null
                vaultRoute != null -> {
                    activeVaultKey?.fill(0)
                    activeVaultKey = null
                    vaultRoute = null
                }
                activeFolder != null -> activeFolder = null
                activeTab != AeroTab.PHOTOS -> activeTab = AeroTab.PHOTOS
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                !settings.onboardingCompleted -> WelcomeScreen(remember { WelcomeViewModel(app.preferences) }, refreshMedia)
                vaultRoute == "setup" -> VaultSetupScreen(
                    onBack = { vaultRoute = null },
                    onSetupComplete = { pin, recoveryKey, decoyPin ->
                        scope.launch {
                            val mk = app.vaultRepository.createVault(pin, recoveryKey, decoyPin)
                            activeVaultKey = mk
                            vaultRoute = "open_real"
                            notify("Encrypted Vault created")
                        }
                    },
                )
                vaultRoute == "gate" -> VaultGateScreen(
                    onBack = { vaultRoute = null },
                    onUnlockSuccess = { isDecoy, mk ->
                        activeVaultKey = mk
                        vaultRoute = if (isDecoy) "open_decoy" else "open_real"
                    },
                    onSubmitSecret = { secret -> app.vaultRepository.unlockWithSecret(secret) },
                )
                (vaultRoute == "open_real" || vaultRoute == "open_decoy") && activeVaultKey != null -> VaultMediaScreen(
                    vaultRepository = app.vaultRepository,
                    masterKey = activeVaultKey!!,
                    isDecoySession = vaultRoute == "open_decoy",
                    onLockAndExit = { activeVaultKey?.fill(0); activeVaultKey = null; vaultRoute = null },
                    onWipeVault = {
                        scope.launch {
                            app.vaultRepository.wipeVault()
                            activeVaultKey?.fill(0)
                            activeVaultKey = null
                            vaultRoute = null
                            notify("Vault wiped securely")
                        }
                    },
                    onNotify = notify,
                )
                playerTarget != null -> VideoPlayerScreen(playerTarget!!, { playerTarget = null }, notify, refreshMedia)
                editorTarget != null -> PhotoEditorScreen(
                    item = editorTarget!!,
                    onBack = { editorTarget = null },
                    onSaved = { msg -> editorTarget = null; refreshMedia(); notify(msg) },
                    onNotify = notify,
                    onPickAnotherPhoto = { showEditorPicker = true },
                )
                viewerStartItem != null -> {
                    val viewerItems = if (activeToolRoute != null) listOf(viewerStartItem!!) else visiblePhotos
                    val startIdx = viewerItems.indexOfFirst { it.id == viewerStartItem?.id }.coerceAtLeast(0)
                    MediaViewerScreen(
                        items = viewerItems,
                        initialIndex = startIdx,
                        onBack = { viewerStartItem = null },
                        onShare = { shareTargets = listOf(it) },
                        onEditPlaceholder = { item -> if (item.isVideo) playerTarget = item else editorTarget = item },
                        onOpenInfo = { infoTarget = it },
                        onToggleFavorite = { item -> scope.launch { app.mediaRepository.toggleFavorite(item.id, item.isFavorite); refreshMedia() } },
                        onNotify = notify,
                        onDelete = { item ->
                            scope.launch {
                                val moved = app.mediaRepository.moveToRecycleBin(item)
                                viewerStartItem = null
                                refreshMedia()
                                notify(if (moved) "Moved to Recycle Bin" else "Could not move item to Recycle Bin")
                            }
                        },
                    )
                }
                activeToolRoute == "link" -> LinkViewerScreen({ activeToolRoute = null }, notify)
                activeToolRoute == "heavy" -> HeavyMediaScreen(
                    media = mediaItems,
                    onBack = { activeToolRoute = null },
                    onPreviewItem = { item -> if (item.isVideo) playerTarget = item else viewerStartItem = item },
                    onTrashItem = { item -> scope.launch { app.mediaRepository.moveToRecycleBin(item); refreshMedia(); notify("Moved to Recycle Bin") } },
                )
                activeToolRoute == "duplicates" -> DuplicatesScreen(
                    media = mediaItems,
                    onBack = { activeToolRoute = null },
                    onPreviewItem = { item -> if (item.isVideo) playerTarget = item else viewerStartItem = item },
                    onTrashExtras = { extras -> scope.launch { extras.forEach { app.mediaRepository.moveToRecycleBin(it) }; refreshMedia(); notify("Trashed ${extras.size} duplicate(s)") } },
                )
                activeToolRoute == "swipe" -> SmartSwipeCleanupScreen(
                    media = mediaItems,
                    onBack = { activeToolRoute = null },
                    onTrashItem = { item ->
                        val moved = app.mediaRepository.moveToRecycleBin(item)
                        if (moved) refreshMedia()
                        moved
                    },
                    onRestoreLastTrashed = { item ->
                        val entry = recycleBinItems.firstOrNull { it.originalPath == item.path }
                        if (entry != null) {
                            app.mediaRepository.restoreFromBin(entry)
                            refreshMedia()
                        }
                    },
                )
                activeToolRoute == "jxl" -> BatchJxlConverterScreen(
                    media = mediaItems,
                    folders = folders,
                    virtualAlbums = virtualAlbums,
                    loadAlbumMediaIds = { id -> app.database.dao().observeAlbumMediaIds(id).first().toSet() },
                    onBack = { activeToolRoute = null },
                    onNotify = notify,
                    onTrashOriginal = { item -> app.mediaRepository.moveToRecycleBin(item) },
                    onComplete = refreshMedia,
                )
                activeToolRoute == "date" -> ExifDateFixerScreen(
                    media = mediaItems,
                    onBack = { activeToolRoute = null },
                    onNotify = notify,
                    onComplete = refreshMedia,
                )
                activeToolRoute == "bin" -> RecycleBinScreen(
                    items = recycleBinItems,
                    autoPurgeDays = settings.recycleBinDays,
                    onBack = { activeToolRoute = null },
                    onRestore = { entry -> scope.launch { app.mediaRepository.restoreFromBin(entry); refreshMedia(); notify("Restored ${entry.displayName}") } },
                    onEmptyAll = { scope.launch { app.mediaRepository.emptyRecycleBin(); notify("Recycle Bin emptied") } },
                )
                else -> AeroGalleryTabsScaffold(
                    app = app,
                    settings = settings,
                    activeTab = activeTab,
                    onTabChange = { activeTab = it },
                    visiblePhotos = visiblePhotos,
                    folders = folders,
                    virtualAlbums = virtualAlbums,
                    activeFolder = activeFolder,
                    onActiveFolderChange = { activeFolder = it },
                    isInitialLoading = isInitialLoading,
                    cacheUsage = cacheUsage,
                    scope = scope,
                    snackbarHostState = snackbarHostState,
                    refreshMedia = refreshMedia,
                    onOpenMedia = { item -> if (item.isVideo) playerTarget = item else viewerStartItem = item },
                    onShareSelected = { shareTargets = it },
                    onOpenRecycleBin = { activeToolRoute = "bin" },
                    onOpenLinkViewer = { activeToolRoute = "link" },
                    onOpenProEditor = { showEditorPicker = true },
                    onOpenTool = { id -> activeToolRoute = id },
                    onOpenVault = { vaultRoute = if (app.vaultRepository.isConfigured()) "gate" else "setup" },
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 76.dp),
            )
            shareTargets?.let { targets ->
                SmartShareSheet(targets, settings.shareJxlAsJpgDefault, settings.stripExifOnShareDefault, app.cacheManager, notify) { shareTargets = null }
            }
            infoTarget?.let { target -> MediaInfoSheet(target) { infoTarget = null } }
            if (showEditorPicker) {
                EditorPhotoPickerSheet(
                    media = mediaItems,
                    onPick = { chosen -> showEditorPicker = false; editorTarget = chosen },
                    onDismiss = { showEditorPicker = false },
                )
            }
        }
    }
}
