package io.github.krrish1411.aerogallery.ui.photos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import io.github.krrish1411.aerogallery.AeroGalleryApp
import io.github.krrish1411.aerogallery.bridge.ThumbTier
import io.github.krrish1411.aerogallery.data.MediaFilter
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.MediaSortOrder
import io.github.krrish1411.aerogallery.data.WarmupProgress
import io.github.krrish1411.aerogallery.ui.components.buildLocalThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Zero-lag 5K+ Photos screen.
 * Builds daily-grouped timeline snapshots off the main thread, uses settle-only prefetching,
 * gates thumbnail decoding with `cacheOnly` during sidebar scrubbing, and avoids per-pixel
 * recomposition completely.
 */
@Composable
fun PhotosScreen(
    media: List<MediaItem>,
    gridColumns: Int,
    showJxlBadge: Boolean,
    activeFolderName: String? = null,
    isLoading: Boolean = false,
    bottomContentPadding: Dp = 104.dp,
    externalFilter: MediaFilter? = null,
    onExternalFilterConsumed: () -> Unit = {},
    onClearFolder: () -> Unit = {},
    onColumnsChange: (Int) -> Unit,
    onOpenMedia: (MediaItem) -> Unit,
    onShareSelected: (List<MediaItem>) -> Unit,
    onFavoriteSelected: (List<MediaItem>) -> Unit,
    onDeleteSelected: (List<MediaItem>) -> Unit,
    onAddSelectedToAlbum: (List<MediaItem>) -> Unit = {},
    onMoveSelectedToVault: (List<MediaItem>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val thumbSizePx = if (gridColumns >= 4) 240 else 320
    val prewarmer = (context.applicationContext as? AeroGalleryApp)?.thumbPrewarmer

    var activeFilter by remember { mutableStateOf(MediaFilter.ALL) }
    var sortOrder by remember { mutableStateOf(MediaSortOrder.NEWEST) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showFilterSheet by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var isScrolling by remember { mutableStateOf(false) }
    var topBarVisible by remember { mutableStateOf(true) }
    var prevIndex by remember { mutableIntStateOf(0) }
    var syncBannerDismissed by remember { mutableStateOf(false) }

    val warmup by (prewarmer?.progress?.collectAsState() ?: remember { mutableStateOf(WarmupProgress()) })
    val activeSyncProgress = if (syncBannerDismissed) {
        null
    } else {
        warmup.takeIf { it.isRunning && it.total > 20 && it.percent < 100 }
    }

    var snapshot by remember { mutableStateOf(TimelineSnapshot.Empty) }
    LaunchedEffect(media, activeFilter, searchQuery, sortOrder) {
        snapshot = withContext(Dispatchers.Default) {
            buildTimelineSnapshot(media, activeFilter, searchQuery, sortOrder)
        }
    }
    val gridScale = remember { Animatable(1f) }
    LaunchedEffect(gridColumns) {
        gridScale.snapTo(0.97f)
        gridScale.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 450f))
    }

    val inSelection = selectedIds.isNotEmpty()
    BackHandler(enabled = inSelection) { selectedIds = emptySet() }

    LaunchedEffect(externalFilter) {
        if (externalFilter != null) {
            activeFilter = externalFilter
            onExternalFilterConsumed()
        }
    }

    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }.collect { isScrolling = it }
    }

    LaunchedEffect(isScrubbing, isScrolling, prewarmer) {
        prewarmer?.setUiBusy(isScrubbing || isScrolling)
    }

    // Coarse row-boundary top bar collapse (never reads per-pixel scroll offset).
    LaunchedEffect(gridState, inSelection, searchOpen) {
        snapshotFlow { gridState.firstVisibleItemIndex }.collect { idx ->
            if (inSelection || searchOpen || idx == 0) {
                topBarVisible = true
            } else if (idx > prevIndex + 1) {
                topBarVisible = false
            } else if (idx < prevIndex) {
                topBarVisible = true
            }
            prevIndex = idx
        }
    }

    // Settle-only viewport prefetcher: zero decode queue flood during active fling/scrub.
    LaunchedEffect(gridState, snapshot, thumbSizePx, isScrubbing) {
        snapshotFlow { gridState.isScrollInProgress to gridState.firstVisibleItemIndex }
            .collect { (scrolling, firstIdx) ->
                if (scrolling || isScrubbing) return@collect
                delay(90L)
                val entries = snapshot.entries
                if (entries.isEmpty()) return@collect
                val loader = SingletonImageLoader.get(context)
                val end = (firstIdx + 18).coerceAtMost(entries.lastIndex)
                for (i in firstIdx.coerceAtLeast(0)..end) {
                    val tile = entries.getOrNull(i) as? TimelineEntry.MediaTile ?: continue
                    loader.enqueue(buildLocalThumbRequest(context, tile.item, ThumbTier.CRISP_384.px, false, ThumbTier.CRISP_384))
                }
            }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topOverlayPadding = statusTop + if (searchOpen && !inSelection) 114.dp else 102.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
    ) {
        if (isLoading && snapshot.entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(top = topOverlayPadding)) {
                PhotosShimmerGrid(columns = gridColumns)
            }
        } else if (snapshot.entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("No media found", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text("Grant media access or adjust your filter.", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
            }
        } else {
            val currentEntryIndex by remember { derivedStateOf { gridState.firstVisibleItemIndex } }
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns.coerceIn(3, 5)),
                state = gridState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = gridScale.value; scaleY = gridScale.value }
                    .gridPinchZoom(gridColumns) { nextCols ->
                        onColumnsChange(nextCols)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    .dragMultiSelect(
                        gridState = gridState,
                        entries = snapshot.entries,
                        enabled = inSelection,
                        onDragSelectRange = { rangeIds -> selectedIds = selectedIds + rangeIds },
                        onHapticTick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                    ),
                contentPadding = PaddingValues(
                    start = AeroTokens.GridGap,
                    end = AeroTokens.GridGap,
                    top = topOverlayPadding,
                    bottom = bottomContentPadding + navBottom + if (inSelection) 64.dp else 0.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
                verticalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
            ) {
                items(
                    items = snapshot.entries,
                    key = { entry ->
                        when (entry) {
                            is TimelineEntry.DayHeader -> "day_${entry.dayKey}"
                            is TimelineEntry.MediaTile -> entry.item.id
                        }
                    },
                    span = { entry ->
                        when (entry) {
                            is TimelineEntry.DayHeader -> GridItemSpan(maxLineSpan)
                            is TimelineEntry.MediaTile -> GridItemSpan(1)
                        }
                    },
                    contentType = { entry ->
                        when (entry) {
                            is TimelineEntry.DayHeader -> "day_header"
                            is TimelineEntry.MediaTile -> "photo_tile"
                        }
                    },
                ) { entry ->
                    when (entry) {
                        is TimelineEntry.DayHeader -> {
                            val allDaySelected = entry.itemIds.isNotEmpty() && entry.itemIds.all { it in selectedIds }
                            PhotosDayHeaderRow(
                                entry = entry,
                                inSelection = inSelection,
                                allDaySelected = allDaySelected,
                                onToggleSelectDay = {
                                    selectedIds = if (allDaySelected) {
                                        selectedIds - entry.itemIds.toSet()
                                    } else {
                                        selectedIds + entry.itemIds
                                    }
                                },
                            )
                        }
                        is TimelineEntry.MediaTile -> {
                            val item = entry.item
                            val isSelected = selectedIds.contains(item.id)
                            PhotoGridTile(
                                item = item,
                                isSelected = isSelected,
                                showJxlBadge = showJxlBadge,
                                thumbSizePx = thumbSizePx,
                                inSelectionMode = inSelection,
                                cacheOnly = isScrubbing,
                                onClick = {
                                    if (inSelection) {
                                        selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                    } else {
                                        onOpenMedia(item)
                                    }
                                },
                                onLongClick = { selectedIds = selectedIds + item.id },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }

            TimelineScrubber(
                anchors = snapshot.anchors,
                totalEntries = snapshot.entries.size,
                currentEntryIndex = currentEntryIndex,
                onScrubbingChanged = { isScrubbing = it },
                onJumpToEntry = { target -> scope.launch { gridState.scrollToItem(target) } },
                modifier = Modifier.align(Alignment.CenterEnd).padding(top = topOverlayPadding, bottom = bottomContentPadding + navBottom),
            )
        }

        PhotosTopBar(
            visible = topBarVisible,
            activeFolderName = activeFolderName,
            itemCount = snapshot.filteredMedia.size,
            activeFilter = activeFilter,
            sortOrder = sortOrder,
            inSelection = inSelection,
            selectedCount = selectedIds.size,
            searchOpen = searchOpen,
            searchQuery = searchQuery,
            hasActiveFilter = activeFilter != MediaFilter.ALL,
            onFilterChange = { activeFilter = it },
            onSortOrderChange = { sortOrder = it },
            onClearSelection = { selectedIds = emptySet() },
            onClearFolder = onClearFolder,
            onToggleSearch = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" },
            onSearchQueryChange = { searchQuery = it },
            onCloseSearch = { searchOpen = false; searchQuery = "" },
            onOpenFilterSheet = { showFilterSheet = true },
            warmupProgress = activeSyncProgress,
            onDismissSync = { syncBannerDismissed = true },
            modifier = Modifier.align(Alignment.TopCenter),
        )

        if (inSelection) {
            val selectedItems = snapshot.filteredMedia.filter { selectedIds.contains(it.id) }
            PhotosSelectionBar(
                onShare = { onShareSelected(selectedItems) },
                onFavorite = { onFavoriteSelected(selectedItems); selectedIds = emptySet() },
                onDelete = { onDeleteSelected(selectedItems); selectedIds = emptySet() },
                onAddToAlbum = { onAddSelectedToAlbum(selectedItems); selectedIds = emptySet() },
                onMoveToVault = { onMoveSelectedToVault(selectedItems); selectedIds = emptySet() },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomContentPadding + navBottom),
            )
        }
    }

    if (showFilterSheet) {
        PhotosFilterSheet(
            activeFilter = activeFilter,
            gridColumns = gridColumns,
            onFilterChange = { activeFilter = it },
            onColumnsChange = onColumnsChange,
            onDismiss = { showFilterSheet = false },
        )
    }
}
