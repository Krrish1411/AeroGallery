package io.github.krrish1411.aerogallery.ui.photos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import io.github.krrish1411.aerogallery.AeroGalleryApp
import io.github.krrish1411.aerogallery.data.MediaFilter
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.components.buildLocalThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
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
    onClearFolder: () -> Unit = {},
    onColumnsChange: (Int) -> Unit,
    onOpenMedia: (MediaItem) -> Unit,
    onShareSelected: (List<MediaItem>) -> Unit,
    onFavoriteSelected: (List<MediaItem>) -> Unit,
    onDeleteSelected: (List<MediaItem>) -> Unit,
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
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showFilterSheet by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var zoomAccumulator by remember { mutableFloatStateOf(1f) }
    var isScrubbing by remember { mutableStateOf(false) }
    var isScrolling by remember { mutableStateOf(false) }
    var topBarVisible by remember { mutableStateOf(true) }
    var prevIndex by remember { mutableIntStateOf(0) }

    val snapshot by produceState(
        initialValue = TimelineSnapshot.Empty,
        key1 = media,
        key2 = activeFilter,
        key3 = searchQuery,
    ) {
        value = withContext(Dispatchers.Default) {
            buildTimelineSnapshot(media, activeFilter, searchQuery)
        }
    }

    val inSelection = selectedIds.isNotEmpty()
    BackHandler(enabled = inSelection) { selectedIds = emptySet() }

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
                val end = (firstIdx + 28).coerceAtMost(entries.lastIndex)
                for (i in firstIdx.coerceAtLeast(0)..end) {
                    val tile = entries.getOrNull(i) as? TimelineEntry.MediaTile ?: continue
                    loader.enqueue(buildLocalThumbRequest(context, tile.item, thumbSizePx, cacheOnly = false))
                }
            }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            PhotosTopBar(
                visible = topBarVisible,
                activeFolderName = activeFolderName,
                inSelection = inSelection,
                selectedCount = selectedIds.size,
                searchOpen = searchOpen,
                searchQuery = searchQuery,
                hasActiveFilter = activeFilter != MediaFilter.ALL,
                onClearSelection = { selectedIds = emptySet() },
                onClearFolder = onClearFolder,
                onToggleSearch = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" },
                onSearchQueryChange = { searchQuery = it },
                onCloseSearch = { searchOpen = false; searchQuery = "" },
                onOpenFilterSheet = { showFilterSheet = true },
            )

            if (isLoading && snapshot.entries.isEmpty()) {
                PhotosShimmerGrid(columns = gridColumns)
            } else if (snapshot.entries.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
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
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridColumns.coerceIn(3, 5)),
                        state = gridState,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(gridColumns) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        if (event.changes.count { it.pressed } >= 2) {
                                            val zoom = event.calculateZoom()
                                            if (zoom != 1f) {
                                                zoomAccumulator *= zoom
                                                if (zoomAccumulator > 1.28f && gridColumns > 3) {
                                                    onColumnsChange(gridColumns - 1)
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    zoomAccumulator = 1f
                                                } else if (zoomAccumulator < 0.78f && gridColumns < 5) {
                                                    onColumnsChange(gridColumns + 1)
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    zoomAccumulator = 1f
                                                }
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                    zoomAccumulator = 1f
                                }
                            },
                        contentPadding = PaddingValues(
                            start = AeroTokens.GridGap,
                            end = AeroTokens.GridGap,
                            bottom = if (inSelection) 84.dp else 12.dp,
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
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(text = entry.title, style = MaterialTheme.typography.titleMedium.tnum(), color = colors.textPrimary)
                                            if (entry.subtitle.isNotEmpty()) {
                                                Text(text = entry.subtitle, style = MaterialTheme.typography.bodySmall.tnum(), color = colors.textSecondary)
                                            }
                                        }
                                        if (inSelection) {
                                            Text(
                                                text = if (allDaySelected) "Deselect" else "Select",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.accent,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                                                    .clickable {
                                                        selectedIds = if (allDaySelected) selectedIds - entry.itemIds.toSet() else selectedIds + entry.itemIds
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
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
                        modifier = Modifier.align(Alignment.CenterEnd).padding(vertical = 8.dp),
                    )
                }
            }
        }

        if (inSelection) {
            val selectedItems = snapshot.filteredMedia.filter { selectedIds.contains(it.id) }
            PhotosSelectionBar(
                onShare = { onShareSelected(selectedItems) },
                onFavorite = { onFavoriteSelected(selectedItems); selectedIds = emptySet() },
                onDelete = { onDeleteSelected(selectedItems); selectedIds = emptySet() },
                modifier = Modifier.align(Alignment.BottomCenter),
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
