package io.github.krrish1411.aerogallery

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.krrish1411.aerogallery.BuildConfig
import io.github.krrish1411.aerogallery.data.AeroUserSettings
import io.github.krrish1411.aerogallery.data.AppStatusClient
import io.github.krrish1411.aerogallery.data.AppStatusPayload
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.VirtualAlbumEntity
import io.github.krrish1411.aerogallery.ui.albums.AlbumsScreen
import io.github.krrish1411.aerogallery.ui.components.AeroBottomBar
import io.github.krrish1411.aerogallery.ui.components.AeroTab
import io.github.krrish1411.aerogallery.ui.components.UpdateNoticeModal
import io.github.krrish1411.aerogallery.ui.photos.PhotosScreen
import io.github.krrish1411.aerogallery.ui.settings.SettingsScreen
import io.github.krrish1411.aerogallery.ui.tools.ToolsScreen
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun AeroGalleryTabsScaffold(
    app: AeroGalleryApp,
    settings: AeroUserSettings,
    activeTab: AeroTab,
    onTabChange: (AeroTab) -> Unit,
    visiblePhotos: List<MediaItem>,
    folders: List<FolderSummary>,
    virtualAlbums: List<VirtualAlbumEntity>,
    activeFolder: FolderSummary?,
    onActiveFolderChange: (FolderSummary?) -> Unit,
    cacheUsage: Long,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    refreshMedia: () -> Unit,
    onOpenMedia: (MediaItem) -> Unit,
    onShareSelected: (List<MediaItem>) -> Unit,
    onOpenRecycleBin: () -> Unit,
    onOpenLinkViewer: () -> Unit,
    onOpenProEditor: () -> Unit,
    onOpenTool: (String) -> Unit,
    onOpenVault: () -> Unit,
) {
    var updateModalPayload by remember { mutableStateOf<AppStatusPayload?>(null) }

    Scaffold(
        bottomBar = {
            AeroBottomBar(
                currentRoute = activeTab.route,
                onNavigate = onTabChange,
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
                    onClearFolder = { onActiveFolderChange(null) },
                    onColumnsChange = { cols -> scope.launch { app.preferences.setGridColumns(cols) } },
                    onOpenMedia = onOpenMedia,
                    onShareSelected = onShareSelected,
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
                    onVaultPlaceholderClick = onOpenVault,
                    onFolderClick = { folder ->
                        onActiveFolderChange(folder)
                        onTabChange(AeroTab.PHOTOS)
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
                    onOpenRecycleBin = onOpenRecycleBin,
                    onOpenLinkViewer = onOpenLinkViewer,
                    onOpenProEditor = onOpenProEditor,
                    onOpenTool = onOpenTool,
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
                    onCheckUpdates = {
                        scope.launch {
                            AppStatusClient.fetchStatus()
                                .onSuccess { payload ->
                                    if (payload.latestVersionCode > BuildConfig.VERSION_CODE || payload.notice?.active == true) {
                                        updateModalPayload = payload
                                    } else {
                                        snackbarHostState.showSnackbar("You're on the latest version (v${BuildConfig.VERSION_NAME})")
                                    }
                                }
                                .onFailure {
                                    snackbarHostState.showSnackbar("Offline — unable to check updates right now")
                                }
                        }
                    },
                )
            }
        }
    }

    updateModalPayload?.let { payload ->
        UpdateNoticeModal(
            status = payload,
            isUpdateAvailable = payload.latestVersionCode > BuildConfig.VERSION_CODE,
            onDismiss = { updateModalPayload = null },
        )
    }
}
