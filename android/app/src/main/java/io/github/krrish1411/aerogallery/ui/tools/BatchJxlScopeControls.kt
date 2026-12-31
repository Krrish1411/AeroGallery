package io.github.krrish1411.aerogallery.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.VirtualAlbumEntity
import io.github.krrish1411.aerogallery.ui.components.rememberThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

enum class OptimizeScope(val label: String) {
    ALL("All"),
    FOLDERS("Folders"),
    ALBUMS("Albums"),
    DATE("Date"),
    MANUAL("Manual"),
}

enum class DateAgeFilter(val label: String, val olderThanDays: Long) {
    ALL("All Dates", 0L),
    D30("> 30d", 30L),
    D90("> 90d", 90L),
    D180("> 6m", 180L),
    Y1("> 1y", 365L),
}

enum class OptimizeQuality(val label: String, val quality: Int) {
    HIGH("High 90%", 90),
    BALANCED("Balanced 82%", 82),
    MAX("Max 72%", 72),
}

@Composable
fun BatchJxlScopeControls(
    scope: OptimizeScope,
    onScopeChange: (OptimizeScope) -> Unit,
    folders: List<FolderSummary>,
    selectedBucketIds: Set<String>,
    onToggleBucket: (String) -> Unit,
    virtualAlbums: List<VirtualAlbumEntity>,
    selectedAlbumIds: Set<Long>,
    onToggleAlbum: (Long) -> Unit,
    dateFilter: DateAgeFilter,
    onDateFilterChange: (DateAgeFilter) -> Unit,
    eligibleImages: List<MediaItem>,
    manualSelectedIds: Set<Long>,
    onToggleManual: (Long) -> Unit,
    onSelectAllManual: () -> Unit,
    onClearManual: () -> Unit,
    quality: OptimizeQuality,
    onQualityChange: (OptimizeQuality) -> Unit,
    moveOriginalsToBin: Boolean,
    onMoveOriginalsChange: (Boolean) -> Unit,
    enabled: Boolean,
) {
    val colors = Aero.colors

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OptimizeScope.entries.forEach { entry ->
                ScopeChip(entry.label, scope == entry, enabled) { onScopeChange(entry) }
            }
        }

        when (scope) {
            OptimizeScope.FOLDERS -> Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                folders.forEach { folder ->
                    ScopeChip(
                        label = "${folder.name} (${folder.itemCount})",
                        selected = selectedBucketIds.contains(folder.bucketId),
                        enabled = enabled,
                    ) { onToggleBucket(folder.bucketId) }
                }
            }

            OptimizeScope.ALBUMS -> if (virtualAlbums.isEmpty()) {
                Text(
                    text = "No virtual albums yet. Create one in the Albums tab.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    virtualAlbums.forEach { album ->
                        ScopeChip(
                            label = album.name,
                            selected = selectedAlbumIds.contains(album.id),
                            enabled = enabled,
                        ) { onToggleAlbum(album.id) }
                    }
                }
            }

            OptimizeScope.DATE -> Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DateAgeFilter.entries.forEach { entry ->
                    ScopeChip(entry.label, dateFilter == entry, enabled) { onDateFilterChange(entry) }
                }
            }

            OptimizeScope.MANUAL -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${manualSelectedIds.size} selected", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
                    Row {
                        TextButton(onClick = onSelectAllManual, enabled = enabled) { Text("Select All") }
                        TextButton(onClick = onClearManual, enabled = enabled) { Text("Clear") }
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                    horizontalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
                    verticalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
                ) {
                    items(eligibleImages, key = { it.id }) { item ->
                        val picked = manualSelectedIds.contains(item.id)
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(AeroTokens.RadiusGridThumb))
                                .clickable(enabled = enabled) { onToggleManual(item.id) },
                        ) {
                            val req = rememberThumbRequest(item.contentUri, item.id.toString(), 200)
                            AsyncImage(model = req, contentDescription = item.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            if (picked) {
                                Box(modifier = Modifier.fillMaxSize().background(colors.accent.copy(alpha = 0.28f)))
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(18.dp).clip(CircleShape).background(colors.accent),
                                )
                            }
                        }
                    }
                }
            }

            OptimizeScope.ALL -> Unit
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                .background(colors.bgSurface)
                .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Quality Preset", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OptimizeQuality.entries.forEach { preset ->
                    ScopeChip(preset.label, quality == preset, enabled) { onQualityChange(preset) }
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Move originals to Recycle Bin", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Text("Only after a smaller optimized copy is saved.", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
                Switch(checked = moveOriginalsToBin, onCheckedChange = onMoveOriginalsChange, enabled = enabled)
            }
        }
    }
}

@Composable
private fun ScopeChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = Aero.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
            .background(if (selected) colors.accent else colors.bgSurfaceAlt)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.tnum(),
            color = if (selected) colors.onAccent else colors.textSecondary,
        )
    }
}
