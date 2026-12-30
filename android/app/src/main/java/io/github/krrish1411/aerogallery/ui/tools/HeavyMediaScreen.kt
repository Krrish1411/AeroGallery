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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.components.rememberThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

private enum class HeavyFilter(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    WHATSAPP("WhatsApp"),
    LARGE_10MB("10 MB+"),
}

@Composable
fun HeavyMediaScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onPreviewItem: (MediaItem) -> Unit,
    onTrashItem: (MediaItem) -> Unit,
) {
    val colors = Aero.colors
    var filter by remember { mutableStateOf(HeavyFilter.ALL) }

    val sorted = remember(media, filter) {
        media
            .filterNot { it.path.contains("/.avlt/") }
            .filter {
                when (filter) {
                    HeavyFilter.ALL -> true
                    HeavyFilter.VIDEOS -> it.isVideo
                    HeavyFilter.WHATSAPP -> it.path.contains("WhatsApp", ignoreCase = true)
                    HeavyFilter.LARGE_10MB -> it.sizeBytes >= 10L * 1024L * 1024L
                }
            }
            .sortedByDescending { it.sizeBytes }
    }
    val totalBytes = remember(sorted) { sorted.sumOf { it.sizeBytes } }

    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary) }
            Column {
                Text("Heavy Media", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                Text("${sorted.size} items · ${formatBytes(totalBytes)}", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HeavyFilter.entries.forEach { entry ->
                val active = entry == filter
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(AeroTokens.RadiusPill))
                        .background(if (active) colors.accent else colors.bgSurfaceAlt)
                        .clickable { filter = entry }.padding(horizontal = 14.dp, vertical = 8.dp),
                ) { Text(entry.label, style = MaterialTheme.typography.labelMedium, color = if (active) colors.onAccent else colors.textSecondary) }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (sorted.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No media matches this filter", style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sorted, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AeroTokens.RadiusCard))
                            .background(colors.bgSurface).border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                            .clickable { onPreviewItem(item) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))) {
                            val req = rememberThumbRequest(item.contentUri, item.id.toString(), 220)
                            AsyncImage(model = req, contentDescription = item.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            if (item.isVideo) {
                                Box(
                                    modifier = Modifier.align(Alignment.Center).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.displayName, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${formatBytes(item.sizeBytes)} · ${item.bucketName}", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary, maxLines = 1)
                        }
                        IconButton(onClick = { onPreviewItem(item) }) {
                            Icon(if (item.isVideo) Icons.Rounded.PlayArrow else Icons.Outlined.Visibility, contentDescription = "Preview", tint = colors.accent)
                        }
                        IconButton(onClick = { onTrashItem(item) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Move to Bin", tint = colors.danger)
                        }
                    }
                }
            }
        }
    }
}
