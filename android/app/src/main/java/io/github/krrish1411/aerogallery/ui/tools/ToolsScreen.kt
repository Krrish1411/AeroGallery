package io.github.krrish1411.aerogallery.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

private data class ToolTile(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val phaseTag: String?,
)

private val toolTiles = listOf(
    ToolTile("bin", "Recycle Bin", "Restore deleted media", Icons.Outlined.DeleteOutline, null),
    ToolTile("link", "Link Viewer", "Zero-trace stream", Icons.Outlined.Link, null),
    ToolTile("studio", "Pro Editor", "GPU shader & LUTs", Icons.Outlined.AutoAwesome, null),
    ToolTile("heavy", "Heavy Media", "Find largest files", Icons.Outlined.Storage, "Phase 3"),
    ToolTile("duplicates", "Duplicate Finder", "SHA-256 & dHash", Icons.Outlined.FilterNone, "Phase 3"),
    ToolTile("swipe", "Smart Swipe", "Isolated cleanup", Icons.Outlined.CleaningServices, "Phase 3"),
    ToolTile("jxl", "Batch JXL", "Lossless compression", Icons.Outlined.Compress, "Phase 3"),
    ToolTile("date", "EXIF Date Fix", "Repair timestamps", Icons.Outlined.EditCalendar, "Phase 3"),
)

@Composable
fun ToolsScreen(
    cacheUsageBytes: Long,
    cacheCapMb: Int,
    onPurgeCache: () -> Unit,
    onOpenRecycleBin: () -> Unit,
    onOpenLinkViewer: () -> Unit,
    onOpenProEditor: () -> Unit,
    onToolPlaceholder: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    val capBytes = (cacheCapMb.toLong() * 1024L * 1024L).coerceAtLeast(1L)
    val usageRatio = (cacheUsageBytes.toFloat() / capBytes.toFloat()).coerceIn(0f, 1f)

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = "Tools",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.bgSurface)
                    .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Storage & Cache Health",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${formatBytes(cacheUsageBytes)} / $cacheCapMb MB hard cap",
                            style = MaterialTheme.typography.bodyMedium.tnum(),
                            color = colors.textSecondary,
                        )
                    }
                    Button(
                        onClick = onPurgeCache,
                        shape = RoundedCornerShape(AeroTokens.RadiusPill),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent,
                        ),
                    ) {
                        Text("Purge")
                    }
                }
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { usageRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(AeroTokens.RadiusPill)),
                    color = if (usageRatio > 0.85f) colors.warning else colors.accent,
                    trackColor = colors.bgSurfaceAlt,
                )
            }
        }

        items(toolTiles, key = { it.id }) { tile ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.bgSurface)
                    .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                    .clickable {
                        when (tile.id) {
                            "bin" -> onOpenRecycleBin()
                            "link" -> onOpenLinkViewer()
                            "studio" -> onOpenProEditor()
                            else -> onToolPlaceholder(tile.title)
                        }
                    }
                    .padding(14.dp),
            ) {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = tile.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = tile.phaseTag ?: tile.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}
