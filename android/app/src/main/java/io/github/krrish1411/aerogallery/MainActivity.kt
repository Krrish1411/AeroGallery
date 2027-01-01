package io.github.krrish1411.aerogallery

import android.app.Activity
import android.content.Intent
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
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.MediaStoreObserver
import io.github.krrish1411.aerogallery.data.VirtualAlbumEntity
import io.github.krrish1411.aerogallery.platform.BiometricStrongHelper
import io.github.krrish1411.aerogallery.platform.IntentBridge
import io.github.krrish1411.aerogallery.platform.VaultLockGuard
import io.github.krrish1411.aerogallery.ui.components.AeroTab
import io.github.krrish1411.aerogallery.ui.editor.EditorPhotoPickerSheet
import io.github.krrish1411.aerogallery.ui.photos.MediaInfoSheet
import io.github.krrish1411.aerogallery.ui.photos.SmartShareSheet
import io.github.krrish1411.aerogallery.ui.theme.AeroTheme
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.welcome.WelcomeScreen
import io.github.krrish1411.aerogallery.ui.welcome.WelcomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : FragmentActivity() {
    val vaultAutoLockTick = MutableStateFlow(0)
    val mediaRefreshTick = MutableStateFlow(0)
    val incomingAction = MutableStateFlow<IntentBridge.IncomingAction>(IntentBridge.IncomingAction.None)
    private var backgroundLockJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incomingAction.value = IntentBridge.parse(this, intent)
        val app = application as AeroGalleryApp
        setContent {
            AeroGalleryRoot(app, vaultAutoLockTick, mediaRefreshTick, incomingAction) { item ->
                setResult(Activity.RESULT_OK, Intent().setData(item.contentUri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                finish()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingAction.value = IntentBridge.parse(this, intent)
    }

    override fun onPause() {
        BiometricStrongHelper.clearPendingAuth()
        VaultLockGuard.recordBackgroundPause()
        (application as AeroGalleryApp).thumbPrewarmer.setPaused(true)
        backgroundLockJob?.cancel()
        if (!VaultLockGuard.isFilePickerOpen()) {
            backgroundLockJob = lifecycleScope.launch {
                delay(30_000L)
                vaultAutoLockTick.value += 1
            }
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        backgroundLockJob?.cancel()
        backgroundLockJob = null
        val app = application as AeroGalleryApp
        app.thumbPrewarmer.setPaused(false)
        if (VaultLockGuard.shouldAutoLockOnResume(graceMs = 30_000L)) {
            vaultAutoLockTick.value += 1
        }
        mediaRefreshTick.value += 1
        lifecycleScope.launch(Dispatchers.IO) { app.cacheManager.purgeShareTemp() }
    }
}

@Composable
private fun AeroGalleryRoot(
    app: AeroGalleryApp,
    vaultAutoLockTick: MutableStateFlow<Int>,
    mediaRefreshTick: MutableStateFlow<Int>,
    incomingActionFlow: MutableStateFlow<IntentBridge.IncomingAction>,
    onPickResult: (MediaItem) -> Unit,
) {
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
    var activeVirtualAlbum by remember { mutableStateOf<VirtualAlbumEntity?>(null) }
    var mediaItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var folders by remember { mutableStateOf<List<FolderSummary>>(emptyList()) }
    var isInitialLoading by remember { mutableStateOf(true) }
    var initialLoadStarted by remember { mutableStateOf(false) }
    var viewerStartItem by remember { mutableStateOf<MediaItem?>(null) }
    var viewerFilteredIds by remember { mutableStateOf<List<Long>?>(null) }
    var isPickerMode by remember { mutableStateOf(false) }
    var editorTarget by remember { mutableStateOf<MediaItem?>(null) }
    var showEditorPicker by remember { mutableStateOf(false) }
    var playerTarget by remember { mutableStateOf<MediaItem?>(null) }
    var shareTargets by remember { mutableStateOf<List<MediaItem>?>(null) }
    var infoTarget by remember { mutableStateOf<MediaItem?>(null) }
    var activeToolRoute by rememberSaveable { mutableStateOf<String?>(null) }
    var vaultRoute by remember { mutableStateOf<String?>(null) }
    var activeVaultKey by remember { mutableStateOf<ByteArray?>(null) }
    var returnToAlbumsOnBack by remember { mutableStateOf(false) }
    var pendingVaultImports by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    val autoLockSignal by vaultAutoLockTick.collectAsState()
    val resumeRefreshSignal by mediaRefreshTick.collectAsState()
    val pendingAction by incomingActionFlow.collectAsState()
    LaunchedEffect(pendingAction) {
        when (val action = pendingAction) {
            is IntentBridge.IncomingAction.ViewItem -> { viewerStartItem = action.item; viewerFilteredIds = null; incomingActionFlow.value = IntentBridge.IncomingAction.None }
            IntentBridge.IncomingAction.PickMedia -> { isPickerMode = true; incomingActionFlow.value = IntentBridge.IncomingAction.None }
            IntentBridge.IncomingAction.None -> Unit
        }
    }

    var refreshJob by remember { mutableStateOf<Job?>(null) }
    val refreshMedia: () -> Unit = {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            val loaded = app.mediaRepository.loadAllMediaIncremental(
                showNoMedia = settings.showNoMediaFolders,
                onFirstBatch = { firstBatch ->
                    if (mediaItems.isEmpty()) {
                        mediaItems = firstBatch
                        isInitialLoading = false
                    }
                },
            )
            mediaItems = loaded
            isInitialLoading = false
            app.thumbPrewarmer.startWarmup(scope, loaded, thumbSizePx = 200)
            folders = withContext(Dispatchers.Default) {
                loaded.groupBy { it.bucketId }.mapNotNull { (bucketId, items) ->
                    val first = items.firstOrNull() ?: return@mapNotNull null
                    FolderSummary(bucketId, first.bucketName, File(first.path).parent.orEmpty(), items.size, first.contentUri)
                }.sortedByDescending { it.itemCount }
            }
        }
    }

    LaunchedEffect(autoLockSignal) {
        if (autoLockSignal > 0 && vaultRoute?.startsWith("open") == true) {
            pendingVaultImports = emptyList(); activeVaultKey?.fill(0); activeVaultKey = null; vaultRoute = "gate"
        }
    }

    LaunchedEffect(resumeRefreshSignal) {
        if (resumeRefreshSignal > 0 && settings.onboardingCompleted && initialLoadStarted) {
            refreshMedia()
        }
    }

    DisposableEffect(app, settings.onboardingCompleted, settings.showNoMediaFolders) {
        if (!settings.onboardingCompleted) {
            onDispose { }
        } else {
            val observer = MediaStoreObserver(app) { refreshMedia() }
            observer.register()
            onDispose { observer.unregister() }
        }
    }

    LaunchedEffect(Unit) { app.cacheManager.refreshUsage() }
    LaunchedEffect(settings.recycleBinDays) { app.mediaRepository.purgeExpiredBinItems(settings.recycleBinDays) }
    LaunchedEffect(settings.onboardingCompleted, settings.showNoMediaFolders) {
        if (settings.onboardingCompleted) {
            initialLoadStarted = true
            refreshMedia()
        }
    }
    val activeAlbumMediaIds by (activeVirtualAlbum?.let { album ->
        app.database.dao().observeAlbumMediaIds(album.id)
    } ?: kotlinx.coroutines.flow.flowOf(emptyList())).collectAsState(initial = emptyList())

    val visiblePhotos = remember(mediaItems, activeFolder, activeVirtualAlbum, activeAlbumMediaIds) {
        val album = activeVirtualAlbum
        val folder = activeFolder
        when {
            album != null -> {
                val idSet = activeAlbumMediaIds.toSet()
                mediaItems.filter { it.id in idSet }
            }
            folder != null -> mediaItems.filter { it.bucketId == folder.bucketId }
            else -> mediaItems
        }
    }

    AeroTheme(settings.themeMode, settings.accentPreset, settings.reducedMotion) {
        val hasAnyOverlay = viewerStartItem != null || editorTarget != null || playerTarget != null ||
            activeToolRoute != null || vaultRoute != null || !shareTargets.isNullOrEmpty() || infoTarget != null || showEditorPicker
        val canHandleBack = hasAnyOverlay || activeVirtualAlbum != null || activeFolder != null || activeTab != AeroTab.PHOTOS

        BackHandler(enabled = canHandleBack) {
            when {
                infoTarget != null -> infoTarget = null
                shareTargets != null -> shareTargets = null
                showEditorPicker -> showEditorPicker = false
                playerTarget != null -> playerTarget = null
                editorTarget != null -> editorTarget = null
                viewerStartItem != null -> { viewerStartItem = null; viewerFilteredIds = null }
                activeToolRoute != null -> activeToolRoute = null
                vaultRoute != null -> {
                    activeVaultKey?.fill(0)
                    activeVaultKey = null
                    vaultRoute = null
                }
                activeVirtualAlbum != null -> {
                    activeVirtualAlbum = null
                    if (returnToAlbumsOnBack) { activeTab = AeroTab.ALBUMS; returnToAlbumsOnBack = false }
                }
                activeFolder != null -> {
                    activeFolder = null
                    if (returnToAlbumsOnBack) { activeTab = AeroTab.ALBUMS; returnToAlbumsOnBack = false }
                }
                activeTab != AeroTab.PHOTOS -> activeTab = AeroTab.PHOTOS
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (!settings.onboardingCompleted) {
                WelcomeScreen(remember { WelcomeViewModel(app.preferences) }, refreshMedia)
            } else {
                // Keep AeroGalleryTabsScaffold always mounted to preserve LazyVerticalGrid scroll offset.
                AeroGalleryTabsScaffold(
                    app = app,
                    settings = settings,
                    activeTab = activeTab,
                    onTabChange = { activeTab = it },
                    visiblePhotos = visiblePhotos,
                    folders = folders,
                    virtualAlbums = virtualAlbums,
                    activeFolder = activeFolder,
                    onActiveFolderChange = { activeFolder = it },
                    activeVirtualAlbum = activeVirtualAlbum,
                    onActiveVirtualAlbumChange = { activeVirtualAlbum = it },
                    allMedia = mediaItems,
                    isInitialLoading = isInitialLoading,
                    cacheUsage = cacheUsage,
                    scope = scope,
                    snackbarHostState = snackbarHostState,
                    refreshMedia = refreshMedia,
                    onOpenMedia = { item -> if (isPickerMode) onPickResult(item) else { viewerStartItem = item; viewerFilteredIds = null } },
                    onOpenMediaList = { item, list -> if (isPickerMode) onPickResult(item) else { viewerFilteredIds = list.map { it.id }; viewerStartItem = item } },
                    hasAnyOverlay = hasAnyOverlay,
                    onShareSelected = { shareTargets = it },
                    onOpenRecycleBin = { activeToolRoute = "bin" },
                    onOpenLinkViewer = { activeToolRoute = "link" },
                    onOpenProEditor = { showEditorPicker = true },
                    onOpenTool = { id -> activeToolRoute = id },
                    onOpenVault = { vaultRoute = if (app.vaultRepository.isConfigured()) "gate" else "setup" },
                    onQueueVaultImport = { items ->
                        pendingVaultImports = items
                        vaultRoute = if (app.vaultRepository.isConfigured()) "gate" else "setup"
                    },
                    onMarkOpenedFromAlbums = { returnToAlbumsOnBack = true },
                    onClearFolderAndReturn = {
                        activeFolder = null
                        activeVirtualAlbum = null
                        if (returnToAlbumsOnBack) { activeTab = AeroTab.ALBUMS; returnToAlbumsOnBack = false }
                    },
                )

                MainActivityOverlays(
                    app = app,
                    scope = scope,
                    mediaItems = mediaItems,
                    visiblePhotos = visiblePhotos,
                    folders = folders,
                    virtualAlbums = virtualAlbums,
                    recycleBinItems = recycleBinItems,
                    recycleBinDays = settings.recycleBinDays,
                    vaultRoute = vaultRoute,
                    activeVaultKey = activeVaultKey,
                    pendingVaultImports = pendingVaultImports,
                    onPendingVaultImportsConsumed = { pendingVaultImports = emptyList() },
                    activeToolRoute = activeToolRoute,
                    viewerStartItem = viewerStartItem,
                    viewerFilteredIds = viewerFilteredIds,
                    editorTarget = editorTarget,
                    playerTarget = playerTarget,
                    onVaultRouteChange = { vaultRoute = it },
                    onVaultKeyChange = { activeVaultKey = it },
                    onToolRouteChange = { activeToolRoute = it },
                    onViewerItemChange = { viewerStartItem = it; if (it == null) viewerFilteredIds = null },
                    onOptimisticToggleFavorite = { id -> mediaItems = mediaItems.map { if (it.id == id) it.copy(isFavorite = !it.isFavorite) else it } },
                    onEditorTargetChange = { editorTarget = it },
                    onPlayerTargetChange = { playerTarget = it },
                    onShowEditorPicker = { showEditorPicker = true },
                    onShareItem = { shareTargets = listOf(it) },
                    onOpenInfo = { infoTarget = it },
                    onRefreshMedia = refreshMedia,
                    onNotify = notify,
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
