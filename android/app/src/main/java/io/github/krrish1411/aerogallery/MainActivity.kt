package io.github.krrish1411.aerogallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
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
import androidx.lifecycle.lifecycleScope
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.albums.AlbumsScreen
import io.github.krrish1411.aerogallery.ui.components.AeroBottomBar
import io.github.krrish1411.aerogallery.ui.components.AeroTab
import io.github.krrish1411.aerogallery.ui.photos.MediaInfoSheet
import io.github.krrish1411.aerogallery.ui.photos.MediaViewerScreen
import io.github.krrish1411.aerogallery.ui.photos.PhotosScreen
import io.github.krrish1411.aerogallery.ui.photos.SmartShareSheet
import io.github.krrish1411.aerogallery.ui.settings.SettingsScreen
import io.github.krrish1411.aerogallery.ui.theme.AeroTheme
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.tools.RecycleBinScreen
import io.github.krrish1411.aerogallery.ui.tools.ToolsScreen
import io.github.krrish1411.aerogallery.ui.welcome.WelcomeScreen
import io.github.krrish1411.aerogallery.ui.welcome.WelcomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as AeroGalleryApp
        setContent {
            AeroGalleryRoot(app)
        }
    }

    override fun onResume() {
        super.onResume()
        val app = application as AeroGalleryApp
        lifecycleScope.launch(Dispatchers.IO) {
            app.cacheManager.purgeShareTemp()
        }
    }
}

@Composable
private fun AeroGalleryRoot(app: AeroGalleryApp) {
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

    var activeTab by remember { mutableStateOf(AeroTab.PHOTOS) }
    var activeFolder by remember { mutableStateOf<FolderSummary?>(null) }
    var mediaItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var viewerStartItem by remember { mutableStateOf<MediaItem?>(null) }
    var shareTargets by remember { mutableStateOf<List<MediaItem>?>(null) }
    var infoTarget by remember { mutableStateOf<MediaItem?>(null) }
    var showRecycleBin by remember { mutableStateOf(false) }

    val refreshMedia: () -> Unit = {
        scope.launch {
            mediaItems = app.mediaRepository.loadAllMedia(settings.showNoMediaFolders)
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

    AeroTheme(
        themeMode = settings.themeMode,
        accentPreset = settings.accentPreset,
        reducedMotionPref = settings.reducedMotion,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                !settings.onboardingCompleted -> {
                    val welcomeVm = remember { WelcomeViewModel(app.preferences) }
                    WelcomeScreen(viewModel = welcomeVm, onFinish = refreshMedia)
                }

                viewerStartItem != null -> {
                    val startIdx = visiblePhotos.indexOfFirst { it.id == viewerStartItem?.id }.coerceAtLeast(0)
                    MediaViewerScreen(
                        items = visiblePhotos,
                        initialIndex = startIdx,
                        onBack = { viewerStartItem = null },
                        onShare = { shareTargets = listOf(it) },
                        onEditPlaceholder = {
                            scope.launch { snackbarHostState.showSnackbar("Pro GPU Editor arrives in Phase 2") }
                        },
                        onOpenInfo = { infoTarget = it },
                        onToggleFavorite = { item ->
                            scope.launch {
                                app.mediaRepository.toggleFavorite(item.id, item.isFavorite)
                                refreshMedia()
                            }
                        },
                        onDelete = { item ->
                            scope.launch {
                                val moved = app.mediaRepository.moveToRecycleBin(item)
                                viewerStartItem = null
                                refreshMedia()
                                snackbarHostState.showSnackbar(
                                    if (moved) "Moved to Recycle Bin" else "Could not move item to Recycle Bin",
                                )
                            }
                        },
                    )
                }

                showRecycleBin -> {
                    RecycleBinScreen(
                        items = recycleBinItems,
                        autoPurgeDays = settings.recycleBinDays,
                        onBack = { showRecycleBin = false },
                        onRestore = { entry ->
                            scope.launch {
                                app.mediaRepository.restoreFromBin(entry)
                                refreshMedia()
                                snackbarHostState.showSnackbar("Restored ${entry.displayName}")
                            }
                        },
                        onEmptyAll = {
                            scope.launch {
                                app.mediaRepository.emptyRecycleBin()
                                snackbarHostState.showSnackbar("Recycle Bin emptied")
                            }
                        },
                    )
                }

                else -> {
                    Scaffold(
                        bottomBar = {
                            AeroBottomBar(
                                currentRoute = activeTab.route,
                                onNavigate = { activeTab = it },
                            )
                        },
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(bottom = innerPadding.calculateBottomPadding())) {
                            when (activeTab) {
                                AeroTab.PHOTOS -> PhotosScreen(
                                    media = visiblePhotos,
                                    gridColumns = settings.gridColumns,
                                    showJxlBadge = settings.showJxlBadge,
                                    activeFolderName = activeFolder?.name,
                                    onClearFolder = { activeFolder = null },
                                    onColumnsChange = { cols -> scope.launch { app.preferences.setGridColumns(cols) } },
                                    onOpenMedia = { viewerStartItem = it },
                                    onShareSelected = { shareTargets = it },
                                    onFavoriteSelected = { selected ->
                                        scope.launch {
                                            selected.forEach { app.mediaRepository.toggleFavorite(it.id, it.isFavorite) }
                                            refreshMedia()
                                        }
                                    },
                                    onDeleteSelected = { selected ->
                                        scope.launch {
                                            val moved = selected.count { app.mediaRepository.moveToRecycleBin(it) }
                                            refreshMedia()
                                            snackbarHostState.showSnackbar("Moved $moved item(s) to Recycle Bin")
                                        }
                                    },
                                )

                                AeroTab.ALBUMS -> AlbumsScreen(
                                    folders = folders,
                                    virtualAlbums = virtualAlbums,
                                    onCreateVirtualAlbum = { name -> scope.launch { app.mediaRepository.createVirtualAlbum(name) } },
                                    onDeleteVirtualAlbum = { id -> scope.launch { app.mediaRepository.deleteVirtualAlbum(id) } },
                                    onVaultPlaceholderClick = {
                                        scope.launch { snackbarHostState.showSnackbar("Encrypted Vault arrives in Phase 3") }
                                    },
                                    onFolderClick = { folder ->
                                        activeFolder = folder
                                        activeTab = AeroTab.PHOTOS
                                    },
                                )

                                AeroTab.TOOLS -> ToolsScreen(
                                    cacheUsageBytes = cacheUsage,
                                    cacheCapMb = settings.cacheCapMb,
                                    onPurgeCache = {
                                        scope.launch {
                                            app.cacheManager.purgeAllCache()
                                            snackbarHostState.showSnackbar("Cache purged")
                                        }
                                    },
                                    onOpenRecycleBin = { showRecycleBin = true },
                                    onToolPlaceholder = { title ->
                                        scope.launch { snackbarHostState.showSnackbar("$title arrives in a later phase") }
                                    },
                                )

                                AeroTab.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    cacheUsageBytes = cacheUsage,
                                    onThemeModeChange = { scope.launch { app.preferences.setThemeMode(it) } },
                                    onAccentChange = { scope.launch { app.preferences.setAccentPreset(it) } },
                                    onReducedMotionChange = { scope.launch { app.preferences.setReducedMotion(it) } },
                                    onShowJxlBadgeChange = { scope.launch { app.preferences.setShowJxlBadge(it) } },
                                    onCacheCapChange = { cap ->
                                        scope.launch {
                                            app.preferences.setCacheCapMb(cap)
                                            app.cacheManager.enforceCap()
                                        }
                                    },
                                    onPurgeCache = {
                                        scope.launch {
                                            app.cacheManager.purgeAllCache()
                                            snackbarHostState.showSnackbar("Cache purged")
                                        }
                                    },
                                    onShareJxlAsJpgChange = { scope.launch { app.preferences.setShareJxlAsJpg(it) } },
                                    onStripExifChange = { scope.launch { app.preferences.setStripExifOnShare(it) } },
                                    onShowNoMediaChange = { scope.launch { app.preferences.setShowNoMediaFolders(it) } },
                                    onRecycleBinDaysChange = { scope.launch { app.preferences.setRecycleBinDays(it) } },
                                )
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 76.dp),
            )

            shareTargets?.let { targets ->
                SmartShareSheet(
                    items = targets,
                    defaultShareJxlAsJpg = settings.shareJxlAsJpgDefault,
                    defaultStripExif = settings.stripExifOnShareDefault,
                    cacheManager = app.cacheManager,
                    onShareError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                    onDismiss = { shareTargets = null },
                )
            }

            infoTarget?.let { target ->
                MediaInfoSheet(
                    item = target,
                    onDismiss = { infoTarget = null },
                )
            }
        }
    }
}
