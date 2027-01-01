package io.github.krrish1411.aerogallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.AeroUserSettings
import io.github.krrish1411.aerogallery.data.AppStatusClient
import io.github.krrish1411.aerogallery.data.AppStatusPayload
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.MediaFilter
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.theme.Aero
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
import io.github.krrish1411.aerogallery.ui.photos.AddToAlbumDialog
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
    refreshMedia: () -> Unit, onOpenMedia: (MediaItem) -> Unit, onOpenMediaList: (MediaItem, List<MediaItem>) -> Unit = { item, _ -> onOpenMedia(item) },
    onShareSelected: (List<MediaItem>) -> Unit, onOpenRecycleBin: () -> Unit,
    onOpenLinkViewer: () -> Unit, onOpenProEditor: () -> Unit,
    onOpenTool: (String) -> Unit, onOpenVault: () -> Unit,
    onQueueVaultImport: (List<MediaItem>) -> Unit = { onOpenVault() },
    onMarkOpenedFromAlbums: () -> Unit = {},
    hasAnyOverlay: Boolean = false,
    onClearFolderAndReturn: () -> Unit = { onActiveFolderChange(null); onActiveVirtualAlbumChange(null) },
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
    var pendingPhotoFilter by remember { mutableStateOf<MediaFilter?>(null) }
    var pendingAlbumAddItems by remember { mutableStateOf<List<MediaItem>?>(null) }

    val favoritesCount = remember(allMedia) { allMedia.count { it.isFavorite } }
    val videosCount = remember(allMedia) { allMedia.count { it.isVideo } }
    val screenshotsCount = remember(allMedia) { allMedia.count { it.isScreenshot } }

    LaunchedEffect(activeTab) {
        if (activeTab == AeroTab.SETTINGS || activeTab == AeroTab.TOOLS) {
            app.cacheManager.refreshUsage()
        }
    }

    val onDeleteSelectedWithTrash = rememberDeleteSelectedWithTrashFallback(app, scope, snackbarHostState, refreshMedia)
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

    val colors = Aero.colors
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (activeTab) {
                AeroTab.PHOTOS -> PhotosScreen(
                    media = visiblePhotos,
                    gridColumns = settings.gridColumns,
                    showJxlBadge = settings.showJxlBadge,
                    activeFolderName = activeVirtualAlbum?.name ?: activeFolder?.name,
                    isLoading = isInitialLoading,
                    bottomContentPadding = 104.dp,
                    externalFilter = pendingPhotoFilter,
                    onExternalFilterConsumed = { pendingPhotoFilter = null },
                    onClearFolder = onClearFolderAndReturn,
                    hasAnyOverlay = hasAnyOverlay,
                    onColumnsChange = { cols -> scope.launch { app.preferences.setGridColumns(cols) } },
                    onOpenMedia = onOpenMedia, onOpenMediaList = onOpenMediaList, onPermissionGranted = refreshMedia,
                    onShareSelected = onShareSelected,
                    onFavoriteSelected = { selected ->
                        scope.launch {
                            val targetFav = selected.any { !it.isFavorite }
                            selected.forEach { if (it.isFavorite != targetFav) app.mediaRepository.toggleFavorite(it.id, it.isFavorite) }
                            refreshMedia()
                        }
                    },
                    onDeleteSelected = onDeleteSelectedWithTrash,
                    onAddSelectedToAlbum = { pendingAlbumAddItems = it },
                    onMoveSelectedToVault = onQueueVaultImport,
                )

                AeroTab.ALBUMS -> AlbumsScreen(
                    folders = folders,
                    virtualAlbums = virtualAlbums,
                    onCreateVirtualAlbum = { name -> scope.launch { app.mediaRepository.createVirtualAlbum(name) } },
                    onRenameVirtualAlbum = { id, name -> scope.launch { app.database.dao().renameVirtualAlbum(id, name) } },
                    onDeleteVirtualAlbum = { id -> scope.launch { app.mediaRepository.deleteVirtualAlbum(id) } },
                    onVaultPlaceholderClick = onOpenVault,
                    onFolderClick = { folder ->
                        onMarkOpenedFromAlbums()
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
                        onMarkOpenedFromAlbums()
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
                    favoritesCount = favoritesCount,
                    videosCount = videosCount,
                    screenshotsCount = screenshotsCount,
                    onOpenQuickFilter = { filter ->
                        onActiveFolderChange(null)
                        onActiveVirtualAlbumChange(null)
                        pendingPhotoFilter = filter
                        onTabChange(AeroTab.PHOTOS)
                    },
                    onOpenRecycleBin = onOpenRecycleBin, onOpenHeavyMedia = { onOpenTool("heavy") },
                    bottomContentPadding = 112.dp,
                )

                AeroTab.TOOLS -> ToolsScreen(
                    cacheUsageBytes = cacheUsage,
                    cacheCapMb = settings.cacheCapMb,
                    onPurgeCache = { scope.launch { app.cacheManager.purgeAllCache(); snackbarHostState.showSnackbar("Cache purged") } },
                    onOpenRecycleBin = onOpenRecycleBin,
                    onOpenLinkViewer = onOpenLinkViewer,
                    onOpenProEditor = onOpenProEditor,
                    onOpenTool = onOpenTool,
                    bottomContentPadding = 104.dp,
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
                    bottomContentPadding = 104.dp,
                )
            }
        }

        // Subtle bottom scrim + floating translucent pill dock
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(104.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, colors.bgCanvas.copy(alpha = 0.85f)),
                    ),
                ),
        )
        AeroBottomBar(
            currentRoute = activeTab.route,
            onNavigate = onTabChange,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    pendingAlbumAddItems?.let { itemsToAdd ->
        AddToAlbumDialog(
            selectedCount = itemsToAdd.size,
            albums = virtualAlbums,
            onPickAlbum = { album ->
                pendingAlbumAddItems = null
                scope.launch {
                    itemsToAdd.forEach { app.database.dao().addItemToAlbum(VirtualAlbumItemEntity(album.id, it.id)) }
                    snackbarHostState.showSnackbar("Added ${itemsToAdd.size} item(s) to ${album.name}")
                }
            },
            onCreateAndAdd = { newName ->
                pendingAlbumAddItems = null
                scope.launch {
                    val id = app.database.dao().insertVirtualAlbum(VirtualAlbumEntity(name = newName))
                    itemsToAdd.forEach { app.database.dao().addItemToAlbum(VirtualAlbumItemEntity(id, it.id)) }
                    snackbarHostState.showSnackbar("Added ${itemsToAdd.size} item(s) to $newName")
                }
            },
            onDismiss = { pendingAlbumAddItems = null },
        )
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
