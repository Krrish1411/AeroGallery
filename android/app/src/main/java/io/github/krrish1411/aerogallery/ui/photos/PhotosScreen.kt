package io.github.krrish1411.aerogallery.ui.photos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import io.github.krrish1411.aerogallery.data.MediaFilter
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.components.buildLocalThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val thumbSizePx = if (gridColumns >= 4) 240 else 320

    var activeFilter by remember { mutableStateOf(MediaFilter.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var zoomAccumulator by remember { mutableFloatStateOf(1f) }

    val filtered = remember(media, activeFilter, searchQuery) {
        val byFilter = when (activeFilter) {
            MediaFilter.ALL -> media
            MediaFilter.VIDEOS -> media.filter { it.isVideo }
            MediaFilter.JXL -> media.filter { it.isJxl }
            MediaFilter.SCREENSHOTS -> media.filter { it.isScreenshot }
            MediaFilter.FAVORITES -> media.filter { it.isFavorite }
        }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) byFilter else byFilter.filter {
            it.displayName.lowercase().contains(q) ||
                it.bucketName.lowercase().contains(q) ||
                it.monthYearKey.lowercase().contains(q)
        }
    }

    val grouped = remember(filtered) { filtered.groupBy { it.monthYearKey } }
    val monthLabels = remember(grouped) { grouped.keys.toList() }
    val inSelection = selectedIds.isNotEmpty()
    BackHandler(enabled = inSelection) { selectedIds = emptySet() }

    // 24-tile lookahead prefetcher for zero-stutter scrolling
    LaunchedEffect(gridState.firstVisibleItemIndex, filtered.size, thumbSizePx) {
        if (filtered.isEmpty()) return@LaunchedEffect
        val start = gridState.firstVisibleItemIndex.coerceIn(0, filtered.lastIndex)
        val end = (start + 24).coerceAtMost(filtered.size)
        val loader = SingletonImageLoader.get(context)
        withContext(Dispatchers.IO) {
            for (idx in start until end) {
                loader.enqueue(buildLocalThumbRequest(context, filtered[idx], thumbSizePx))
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (inSelection) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancel", tint = colors.textPrimary)
                        }
                        Text(
                            text = "${selectedIds.size} selected",
                            style = MaterialTheme.typography.titleLarge.tnum(),
                            color = colors.textPrimary,
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Photos",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.textPrimary,
                        )
                        if (activeFolderName != null) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                                    .background(colors.bgSurfaceAlt)
                                    .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusPill))
                                    .clickable { onClearFolder() }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(activeFolderName, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                                Icon(Icons.Outlined.Close, contentDescription = "Clear folder", tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${filtered.size} items",
                            style = MaterialTheme.typography.labelMedium.tnum(),
                            color = colors.textSecondary,
                        )
                        IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" }) {
                            Icon(Icons.Outlined.Search, contentDescription = "Search", tint = colors.textPrimary)
                        }
                    }
                }
            }

            if (searchOpen && !inSelection) {
                PhotosSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onClose = { searchOpen = false; searchQuery = "" },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MediaFilter.entries.forEach { filter ->
                    val selected = activeFilter == filter
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                            .background(if (selected) colors.accent else colors.bgSurfaceAlt)
                            .border(
                                width = 1.dp,
                                color = if (selected) colors.accent else colors.borderHairline,
                                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                            )
                            .clickable { activeFilter = filter }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (selected) colors.onAccent else colors.textSecondary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            if (isLoading && filtered.isEmpty()) {
                PhotosShimmerGrid(columns = gridColumns)
            } else if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("No media found", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text("Grant media access or try another filter.", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    }
                }
            } else {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridColumns.coerceIn(2, 5)),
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
                                            if (zoomAccumulator > 1.28f && gridColumns > 2) {
                                                onColumnsChange(gridColumns - 1)
                                                zoomAccumulator = 1f
                                            } else if (zoomAccumulator < 0.78f && gridColumns < 5) {
                                                onColumnsChange(gridColumns + 1)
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
                    grouped.forEach { (month, itemsInMonth) ->
                        item(span = { GridItemSpan(maxLineSpan) }, key = "hdr_$month") {
                            Text(
                                text = month,
                                style = MaterialTheme.typography.titleMedium.tnum(),
                                color = colors.textPrimary,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                        items(items = itemsInMonth, key = { it.id }, contentType = { "media_tile" }) { item ->
                            val isSelected = selectedIds.contains(item.id)
                            PhotoGridTile(
                                item = item,
                                isSelected = isSelected,
                                showJxlBadge = showJxlBadge,
                                thumbSizePx = thumbSizePx,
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
                    val totalGridItems = (filtered.size + grouped.size).coerceAtLeast(1)
                    val currentFraction by remember(totalGridItems) {
                        derivedStateOf {
                            (gridState.firstVisibleItemIndex.toFloat() / (totalGridItems - 1).coerceAtLeast(1))
                                .coerceIn(0f, 1f)
                        }
                    }
                    TimelineScrubber(
                        monthLabels = monthLabels,
                        totalItemCount = totalGridItems,
                        currentFraction = currentFraction,
                        onScrollToFraction = { fraction ->
                            val target = (fraction * (totalGridItems - 1)).toInt().coerceIn(0, totalGridItems - 1)
                            scope.launch { gridState.scrollToItem(target) }
                        },
                        modifier = Modifier.align(Alignment.CenterEnd).padding(vertical = 8.dp),
                    )
                }
            }
        }

        if (inSelection) {
            val selectedItems = filtered.filter { selectedIds.contains(it.id) }
            PhotosSelectionBar(
                onShare = { onShareSelected(selectedItems) },
                onFavorite = { onFavoriteSelected(selectedItems); selectedIds = emptySet() },
                onDelete = { onDeleteSelected(selectedItems); selectedIds = emptySet() },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
