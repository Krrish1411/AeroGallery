package io.github.krrish1411.aerogallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.krrish1411.aerogallery.data.AeroUserSettings
import io.github.krrish1411.aerogallery.data.AppStatusClient
import io.github.krrish1411.aerogallery.data.AppStatusPayload
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.VirtualAlbumEntity
import io.github.krrish1411.aerogallery.data.VirtualAlbumItemEntity
import io.github.krrish1411.aerogallery.data.people.PeopleIndexWorker
import io.github.krrish1411.aerogallery.data.people.PersonCluster
import io.github.krrish1411.aerogallery.ui.albums.AlbumsScreen
import io.github.krrish1411.aerogallery.ui.albums.PersonDetailScreen
import io.github.krrish1411.aerogallery.ui.components.AeroBottomBar
import io.github.krrish1411.aerogallery.ui.components.AeroTab
import io.github.krrish1411.aerogallery.ui.components.UpdateNoticeModal
import io.github.krrish1411.aerogallery.ui.editor.EditorPhotoPickerSheet
import io.github.krrish1411.aerogallery.ui.photos.PhotosScreen
import io.github.krrish1411.aerogallery.ui.settings.SettingsScreen
import io.github.krrish1411.aerogallery.ui.tools.ToolsScreen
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
    activeVirtualAlbum: VirtualAlbumEntity? = null,
    onActiveVirtualAlbumChange: (VirtualAlbumEntity?) -> Unit = {},
    allMedia: List<MediaItem> = visiblePhotos,
    isInitialLoading: Boolean = false,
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
    val context = LocalContext.current
    val peopleInstalled by app.peopleAddonManager.installed.collectAsState()
    val peopleSizeBytes by app.peopleAddonManager.sizeBytes.collectAsState()
    val hiddenFolderIds by app.database.dao().observeHiddenFolderIds().collectAsState(initial = emptyList())
    var peopleBusy by remember { mutableStateOf(false) }
    var peopleClusters by remember { mutableStateOf<List<PersonCluster>>(emptyList()) }
    var selectedPerson by remember { mutableStateOf<PersonCluster?>(null) }
    var updateModalPayload by remember { mutableStateOf<AppStatusPayload?>(null) }
    var albumIdForAddPicker by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(activeTab) {
        if (activeTab == AeroTab.SETTINGS || activeTab == AeroTab.TOOLS) {
            app.cacheManager.refreshUsage()
        }
    }

    val activePerson = selectedPerson
    BackHandler(enabled = activePerson != null) { selectedPerson = null }
    if (activePerson != null) {
        PersonDetailScreen(
            person = activePerson,
            onBack = { selectedPerson = null },
            onRename = { newName ->
                peopleClusters = peopleClusters.map { if (it.id == activePerson.id) it.copy(name = newName) else it }
                selectedPerson = activePerson.copy(name = newName)
            },
            onHide = {
                peopleClusters = peopleClusters.map { if (it.id == activePerson.id) it.copy(hidden = true) else it }
                selectedPerson = null
            },
            onMergePlaceholder = {
                scope.launch { snackbarHostState.showSnackbar("Select a second person after indexing completes") }
            },
        )
        return
    }

    Scaffold(
        bottomBar = { AeroBottomBar(currentRoute = activeTab.route, onNavigate = onTabChange) },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(bottom = innerPadding.calculateBottomPadding())) {
            when (activeTab) {
                AeroTab.PHOTOS -> PhotosScreen(
                    media = visiblePhotos,
                    gridColumns = settings.gridColumns,
                    showJxlBadge = settings.showJxlBadge,
                    activeFolderName = activeVirtualAlbum?.name ?: activeFolder?.name,
                    isLoading = isInitialLoading,
                    onClearFolder = {
                        onActiveFolderChange(null)
                        onActiveVirtualAlbumChange(null)
                    },
                    onColumnsChange = { cols -> scope.launch { app.preferences.setGridColumns(cols) } },
                    onOpenMedia = onOpenMedia,
                    onShareSelected = onShareSelected,
                    onFavoriteSelected = { selected ->
                        scope.launch { selected.forEach { app.mediaRepository.toggleFavorite(it.id, it.isFavorite) }; refreshMedia() }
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
                        onActiveVirtualAlbumChange(null)
                        onActiveFolderChange(folder)
                        onTabChange(AeroTab.PHOTOS)
                    },
                    onHideFolder = { folder ->
                        scope.launch {
                            app.mediaRepository.toggleHideFolder(folder.bucketId, folder.path, true)
                            refreshMedia()
                            snackbarHostState.showSnackbar("Hid folder ${folder.name}")
                        }
                    },
                    onOpenVirtualAlbum = { album ->
                        onActiveFolderChange(null)
                        onActiveVirtualAlbumChange(album)
                        onTabChange(AeroTab.PHOTOS)
                    },
                    onAddSampleToAlbum = { albumId -> albumIdForAddPicker = albumId },
                    hiddenCount = hiddenFolderIds.size,
                    onUnhideAllFolders = {
                        scope.launch {
                            hiddenFolderIds.forEach { app.mediaRepository.toggleHideFolder(it, "", false) }
                            refreshMedia()
                            snackbarHostState.showSnackbar("All hidden folders restored")
                        }
                    },
                    peopleInstalled = peopleInstalled,
                    people = peopleClusters,
                    onPersonClick = { selectedPerson = it },
                )

                AeroTab.TOOLS -> ToolsScreen(
                    cacheUsageBytes = cacheUsage,
                    cacheCapMb = settings.cacheCapMb,
                    onPurgeCache = { scope.launch { app.cacheManager.purgeAllCache(); snackbarHostState.showSnackbar("Cache purged") } },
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
                    onCacheCapChange = { cap -> scope.launch { app.preferences.setCacheCapMb(cap); app.cacheManager.syncFastCacheCapMb(cap); app.cacheManager.enforceCap() } },
                    onPurgeCache = { scope.launch { app.cacheManager.purgeAllCache(); snackbarHostState.showSnackbar("Cache purged") } },
                    onShareJxlAsJpgChange = { scope.launch { app.preferences.setShareJxlAsJpg(it) } },
                    onStripExifChange = { scope.launch { app.preferences.setStripExifOnShare(it) } },
                    onShowNoMediaChange = { scope.launch { app.preferences.setShowNoMediaFolders(it) } },
                    onRecycleBinDaysChange = { scope.launch { app.preferences.setRecycleBinDays(it) } },
                    isVaultConfigured = app.vaultRepository.isConfigured(),
                    onOpenVault = onOpenVault,
                    peopleInstalled = peopleInstalled,
                    peopleSizeBytes = peopleSizeBytes,
                    peopleBusy = peopleBusy,
                    onInstallPeople = {
                        scope.launch {
                            snackbarHostState.showSnackbar("On-Device People Clustering — Coming in v1.1 (100% Offline)")
                        }
                    },
                    onUninstallPeople = {
                        peopleBusy = true
                        scope.launch {
                            PeopleIndexWorker.cancelIndexing(context)
                            app.peopleAddonManager.uninstallAndClear()
                            peopleClusters = emptyList()
                            snackbarHostState.showSnackbar("People Pack removed")
                            peopleBusy = false
                        }
                    },
                    onCheckUpdates = {
                        scope.launch {
                            AppStatusClient.fetchStatus()
                                .onSuccess { payload ->
                                    val hasUpdate = payload.latestVersionCode > BuildConfig.VERSION_CODE
                                    val notice = payload.notice
                                    val showNotice = notice != null && notice.active && notice.id != settings.dismissedNoticeId
                                    if (hasUpdate || showNotice) {
                                        updateModalPayload = payload
                                    } else {
                                        snackbarHostState.showSnackbar("You're on the latest version (v${BuildConfig.VERSION_NAME})")
                                    }
                                }
                                .onFailure { snackbarHostState.showSnackbar("Offline — unable to check updates right now") }
                        }
                    },
                    onOpenDevNotice = {
                        scope.launch {
                            AppStatusClient.fetchStatus()
                                .onSuccess { payload ->
                                    val notice = payload.notice
                                    if (notice != null && notice.message.isNotBlank()) {
                                        updateModalPayload = payload
                                    } else {
                                        snackbarHostState.showSnackbar("No active developer notices right now")
                                    }
                                }
                                .onFailure { snackbarHostState.showSnackbar("Offline — unable to load developer notices") }
                        }
                    },
                )
            }
        }
    }

    albumIdForAddPicker?.let { targetAlbumId ->
        EditorPhotoPickerSheet(
            media = allMedia,
            onPick = { chosen ->
                albumIdForAddPicker = null
                scope.launch {
                    app.database.dao().addItemToAlbum(VirtualAlbumItemEntity(albumId = targetAlbumId, mediaId = chosen.id))
                    snackbarHostState.showSnackbar("Added ${chosen.displayName} to album")
                }
            },
            onDismiss = { albumIdForAddPicker = null },
        )
    }

    updateModalPayload?.let { payload ->
        val isUpdate = payload.latestVersionCode > BuildConfig.VERSION_CODE
        UpdateNoticeModal(
            status = payload,
            isUpdateAvailable = isUpdate,
            onDismiss = {
                val nid = payload.notice?.id.orEmpty()
                if (!isUpdate && nid.isNotBlank()) {
                    scope.launch { app.preferences.setDismissedNoticeId(nid) }
                }
                updateModalPayload = null
            },
        )
    }
}
