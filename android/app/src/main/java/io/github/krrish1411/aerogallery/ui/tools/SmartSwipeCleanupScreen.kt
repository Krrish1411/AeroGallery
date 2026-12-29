package io.github.krrish1411.aerogallery.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlin.math.roundToInt

/**
 * Isolated Smart Swipe Cleanup Workspace (STRICTLY inside Tools -> Smart Swipe Cleanup).
 * Swipe left = Move to Recycle Bin | Swipe right = Keep. Strictly skips Vault paths.
 */
@Composable
fun SmartSwipeCleanupScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onTrashItem: (MediaItem) -> Unit,
) {
    val colors = Aero.colors
    val deck = remember(media) { media.filterNot { it.path.contains("/.avlt/") } }
    var currentIndex by remember { mutableIntStateOf(0) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var cleanedBytes by remember { mutableLongStateOf(0L) }
    val history = remember { mutableStateListOf<Pair<Int, Long>>() }

    val currentItem = deck.getOrNull(currentIndex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                }
                Column {
                    Text("Smart Swipe Cleanup", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                    Text("${formatBytes(cleanedBytes)} cleaned", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.success)
                }
            }
            IconButton(
                enabled = history.isNotEmpty(),
                onClick = {
                    val (prevIdx, removedBytes) = history.removeAt(history.lastIndex)
                    currentIndex = prevIdx
                    cleanedBytes = (cleanedBytes - removedBytes).coerceAtLeast(0L)
                },
            ) {
                Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo", tint = colors.textPrimary)
            }
        }

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (currentItem == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Session Complete", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text("${formatBytes(cleanedBytes)} moved to Recycle Bin", style = MaterialTheme.typography.bodyLarge.tnum(), color = colors.textSecondary)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(dragX.roundToInt(), 0) }
                        .graphicsLayer { rotationZ = (dragX / 45f).coerceIn(-12f, 12f) }
                        .clip(RoundedCornerShape(AeroTokens.RadiusSheetTop))
                        .background(colors.bgSurface)
                        .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusSheetTop))
                        .pointerInput(currentItem.id) {
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { _, delta -> dragX += delta },
                                onDragEnd = {
                                    when {
                                        dragX < -180f -> {
                                            history.add(currentIndex to currentItem.sizeBytes)
                                            cleanedBytes += currentItem.sizeBytes
                                            onTrashItem(currentItem)
                                            currentIndex++
                                        }

                                        dragX > 180f -> {
                                            history.add(currentIndex to 0L)
                                            currentIndex++
                                        }
                                    }
                                    dragX = 0f
                                },
                                onDragCancel = { dragX = 0f },
                            )
                        },
                ) {
                    AsyncImage(
                        model = currentItem.contentUri,
                        contentDescription = currentItem.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(currentItem.displayName, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${formatBytes(currentItem.sizeBytes)} · ${currentItem.monthYearKey}", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
                    }
                }
            }
        }

        if (currentItem != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    history.add(currentIndex to currentItem.sizeBytes)
                    cleanedBytes += currentItem.sizeBytes
                    onTrashItem(currentItem)
                    currentIndex++
                }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Trash", tint = colors.danger)
                }
                Text("${currentIndex + 1} / ${deck.size}", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
                IconButton(onClick = {
                    history.add(currentIndex to 0L)
                    currentIndex++
                }) {
                    Icon(Icons.Outlined.Check, contentDescription = "Keep", tint = colors.success)
                }
            }
        }
    }
}
