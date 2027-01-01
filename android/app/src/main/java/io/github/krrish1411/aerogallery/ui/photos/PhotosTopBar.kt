package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.MediaFilter
import io.github.krrish1411.aerogallery.data.MediaSortOrder
import io.github.krrish1411.aerogallery.data.WarmupProgress
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

private val quickFilterPills = listOf(
    MediaFilter.ALL,
    MediaFilter.VIDEOS,
    MediaFilter.FAVORITES,
    MediaFilter.SCREENSHOTS,
    MediaFilter.CAMERA,
)

/**
 * Editorial floating translucent top bar with inline Quick Filter Pills
 * (Apple Photos + One UI 7 hybrid).
 */
@Composable
fun PhotosTopBar(
    visible: Boolean,
    activeFolderName: String?,
    itemCount: Int = 0,
    activeFilter: MediaFilter = MediaFilter.ALL,
    sortOrder: MediaSortOrder = MediaSortOrder.NEWEST,
    inSelection: Boolean,
    selectedCount: Int,
    searchOpen: Boolean,
    searchQuery: String,
    hasActiveFilter: Boolean,
    onFilterChange: (MediaFilter) -> Unit = {},
    onSortOrderChange: (MediaSortOrder) -> Unit = {},
    onClearSelection: () -> Unit,
    onClearFolder: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onOpenFilterSheet: () -> Unit,
    warmupProgress: WarmupProgress? = null,
    onDismissSync: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    var sortMenuOpen by remember { mutableStateOf(false) }
    val scrimBrush = Brush.verticalGradient(
        colors = listOf(
            colors.bgCanvas.copy(alpha = 0.94f),
            colors.bgCanvas.copy(alpha = 0.72f),
            Color.Transparent,
        ),
    )

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(scrimBrush)
                .statusBarsPadding()
                .padding(bottom = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = if (activeFolderName != null || inSelection) 8.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (inSelection) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClearSelection, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancel", tint = colors.textPrimary)
                        }
                        Text(
                            text = "$selectedCount selected",
                            style = MaterialTheme.typography.titleLarge.tnum(),
                            color = colors.textPrimary,
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (activeFolderName != null) {
                            IconButton(onClick = onClearFolder, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                            }
                            Spacer(Modifier.width(2.dp))
                        }
                        Text(
                            text = activeFolderName ?: "Photos",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (itemCount > 0) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "$itemCount",
                                style = MaterialTheme.typography.labelLarge.tnum(),
                                color = colors.textSecondary,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.bgSurfaceAlt.copy(alpha = 0.88f))
                                .clickable { onToggleSearch() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Search, contentDescription = "Search", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                        }
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.bgSurfaceAlt.copy(alpha = 0.88f))
                                    .clickable { sortMenuOpen = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort", tint = if (sortOrder != MediaSortOrder.NEWEST) colors.accent else colors.textPrimary, modifier = Modifier.size(20.dp))
                            }
                            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                MediaSortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = { Text(order.label, color = if (order == sortOrder) colors.accent else colors.textPrimary) },
                                        onClick = { sortMenuOpen = false; onSortOrderChange(order) },
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.bgSurfaceAlt.copy(alpha = 0.88f))
                                .clickable { onOpenFilterSheet() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = "Filter & Layout", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                            if (hasActiveFilter) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 7.dp, end = 7.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent),
                                )
                            }
                        }
                    }
                }
            }

            if (searchOpen && !inSelection) {
                PhotosSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onClose = onCloseSearch,
                )
            } else if (!inSelection) {
                Spacer(Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(quickFilterPills, key = { it.name }) { filter ->
                        val selected = activeFilter == filter
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                                .background(
                                    if (selected) colors.accent else colors.bgSurfaceAlt.copy(alpha = 0.86f),
                                )
                                .clickable { onFilterChange(filter) }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = if (selected) colors.onAccent else colors.textPrimary,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = warmupProgress != null && !inSelection) {
                val p = warmupProgress ?: WarmupProgress()
                Column(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.bgSurfaceAlt.copy(alpha = 0.92f))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Syncing library · ${p.percent}%",
                            style = MaterialTheme.typography.labelSmall.tnum(),
                            color = colors.textSecondary,
                        )
                        IconButton(onClick = onDismissSync, modifier = Modifier.size(44.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss sync indicator",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { p.percent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(AeroTokens.RadiusPill)),
                        color = colors.accent,
                        trackColor = colors.surfaceHigh,
                    )
                }
            }
        }
    }
}
