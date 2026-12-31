package io.github.krrish1411.aerogallery.ui.tools

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Isolated Smart Swipe Cleanup Workspace with stacked deck, spring physics,
 * 4-card image preloading, KEEP/TRASH stamps & haptic threshold tick.
 */
@Composable
fun SmartSwipeCleanupScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onTrashItem: suspend (MediaItem) -> Boolean,
    onRestoreLastTrashed: suspend (MediaItem) -> Boolean,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val sessionDeck = remember { media.filterNot { it.path.contains("/.avlt/") } }
    var currentIndex by rememberSaveable { mutableIntStateOf(0) }
    var cleanedBytes by rememberSaveable { mutableLongStateOf(0L) }
    var crossedThreshold by remember { mutableStateOf(false) }
    var actionBusy by remember { mutableStateOf(false) }
    val dragX = remember { Animatable(0f) }
    val history = remember { mutableStateListOf<Triple<Int, MediaItem, Boolean>>() }

    val currentItem = sessionDeck.getOrNull(currentIndex)
    val nextItem = sessionDeck.getOrNull(currentIndex + 1)

    // Preload next 4 cards into RAM cache for instant 0ms swaps
    LaunchedEffect(currentIndex) {
        val loader = SingletonImageLoader.get(context)
        for (i in 1..4) {
            val upcoming = sessionDeck.getOrNull(currentIndex + i) ?: break
            loader.enqueue(ImageRequest.Builder(context).data(upcoming.contentUri).size(1080).build())
        }
    }

    val commitSwipe: (MediaItem, Boolean) -> Unit = { item, trash ->
        if (!actionBusy) {
            actionBusy = true
            scope.launch {
                try {
                    dragX.animateTo(if (trash) -1200f else 1200f, spring(dampingRatio = 0.85f, stiffness = 420f))
                    if (trash) {
                        val moved = onTrashItem(item)
                        if (!moved) {
                            dragX.snapTo(0f)
                            crossedThreshold = false
                            return@launch
                        }
                        history.add(Triple(currentIndex, item, true))
                        cleanedBytes += item.sizeBytes
                    } else {
                        history.add(Triple(currentIndex, item, false))
                    }
                    dragX.snapTo(0f)
                    crossedThreshold = false
                    currentIndex++
                } finally {
                    actionBusy = false
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary) }
                Column {
                    Text("Smart Swipe Cleanup", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                    Text("${formatBytes(cleanedBytes)} cleaned", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.success)
                }
            }
            IconButton(
                enabled = history.isNotEmpty() && !actionBusy,
                onClick = {
                    if (actionBusy || history.isEmpty()) return@IconButton
                    actionBusy = true
                    scope.launch {
                        try {
                            val (prevIdx, item, wasTrashed) = history.last()
                            val restored = if (wasTrashed) onRestoreLastTrashed(item) else true
                            if (restored) {
                                history.removeAt(history.lastIndex)
                                currentIndex = prevIdx
                                if (wasTrashed) {
                                    cleanedBytes = (cleanedBytes - item.sizeBytes).coerceAtLeast(0L)
                                }
                            }
                        } finally {
                            actionBusy = false
                        }
                    }
                },
            ) { Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo", tint = colors.textPrimary) }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            if (currentItem == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Session Complete", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text("${formatBytes(cleanedBytes)} moved to Recycle Bin", style = MaterialTheme.typography.bodyLarge.tnum(), color = colors.textSecondary)
                }
            } else {
                val progress = (abs(dragX.value) / 220f).coerceIn(0f, 1f)

                // Next card underneath smoothly scaling up
                if (nextItem != null) {
                    val scale = 0.94f + 0.06f * progress
                    Box(
                        modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale }
                            .clip(RoundedCornerShape(AeroTokens.RadiusSheetTop)).background(colors.bgSurfaceAlt),
                    ) {
                        AsyncImage(model = nextItem.contentUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }

                // Active draggable top card
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset { IntOffset(dragX.value.roundToInt(), 0) }
                        .graphicsLayer { rotationZ = (dragX.value / 42f).coerceIn(-14f, 14f) }
                        .clip(RoundedCornerShape(AeroTokens.RadiusSheetTop))
                        .background(colors.bgSurface)
                        .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusSheetTop))
                        .pointerInput(currentItem.id) {
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { _, delta ->
                                    val nextVal = dragX.value + delta
                                    scope.launch { dragX.snapTo(nextVal) }
                                    val over = abs(nextVal) >= 180f
                                    if (over && !crossedThreshold) {
                                        crossedThreshold = true
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (!over) {
                                        crossedThreshold = false
                                    }
                                },
                                onDragEnd = {
                                    when {
                                        dragX.value < -180f -> commitSwipe(currentItem, true)
                                        dragX.value > 180f -> commitSwipe(currentItem, false)
                                        else -> scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f)) }
                                    }
                                },
                                onDragCancel = { scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f)) } },
                            )
                        },
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(model = currentItem.contentUri, contentDescription = currentItem.displayName, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxWidth())
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(currentItem.displayName, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${formatBytes(currentItem.sizeBytes)} · ${currentItem.monthYearKey}", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
                        }
                    }

                    if (dragX.value > 40f) {
                        SwipeStamp("KEEP", colors.success, (dragX.value / 180f).coerceIn(0f, 1f), Modifier.align(Alignment.TopStart).padding(20.dp))
                    } else if (dragX.value < -40f) {
                        SwipeStamp("TRASH", colors.danger, (-dragX.value / 180f).coerceIn(0f, 1f), Modifier.align(Alignment.TopEnd).padding(20.dp))
                    }
                }
            }
        }

        if (currentItem != null) {
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = !actionBusy, onClick = { commitSwipe(currentItem, true) }) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Trash", tint = colors.danger) }
                Text("${currentIndex + 1} / ${sessionDeck.size}", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
                IconButton(enabled = !actionBusy, onClick = { commitSwipe(currentItem, false) }) { Icon(Icons.Outlined.Check, contentDescription = "Keep", tint = colors.success) }
            }
        }
    }
}

@Composable
private fun SwipeStamp(label: String, color: androidx.compose.ui.graphics.Color, alphaValue: Float, modifier: Modifier) {
    Box(
        modifier = modifier
            .alpha(alphaValue)
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.16f))
            .border(2.dp, color, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = color)
    }
}
