package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlin.math.roundToInt

/**
 * Fullscreen Universal Media Viewer (DESIGN.md Section 6 & Phase 1 Task 1.7).
 * Pitch-black canvas, standard horizontal paging (zero destructive swipe triggers),
 * drag-down-to-dismiss, swipe-up for Info Sheet.
 */
@Composable
fun MediaViewerScreen(
    items: List<MediaItem>,
    initialIndex: Int,
    onBack: () -> Unit,
    onShare: (MediaItem) -> Unit,
    onEditPlaceholder: (MediaItem) -> Unit,
    onOpenInfo: (MediaItem) -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
    onDelete: (MediaItem) -> Unit,
) {
    if (items.isEmpty()) {
        onBack()
        return
    }

    val safeStart = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { items.size })
    var chromeVisible by remember { mutableStateOf(true) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val currentItem = items[pagerState.currentPage]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AeroTokens.ViewerCanvas)
            .pointerInput(currentItem.id) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, delta ->
                        dragOffsetY = (dragOffsetY + delta).coerceIn(-220f, 360f)
                    },
                    onDragEnd = {
                        when {
                            dragOffsetY > 180f -> onBack()
                            dragOffsetY < -120f -> onOpenInfo(currentItem)
                        }
                        dragOffsetY = 0f
                    },
                    onDragCancel = { dragOffsetY = 0f },
                )
            },
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, dragOffsetY.coerceAtLeast(0f).roundToInt()) },
        ) { page ->
            val media = items[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { chromeVisible = !chromeVisible })
                    },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = media.contentUri,
                    contentDescription = media.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                    )
                }
                Text(
                    text = currentItem.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                    .background(Color(0xE6141418))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViewerPillButton(Icons.Outlined.Share, "Share") { onShare(currentItem) }
                ViewerPillButton(Icons.Outlined.Edit, "Edit") { onEditPlaceholder(currentItem) }
                ViewerPillButton(Icons.Outlined.Info, "Info") { onOpenInfo(currentItem) }
                ViewerPillButton(
                    icon = if (currentItem.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                    description = "Favorite",
                    tint = if (currentItem.isFavorite) Color(0xFFF87171) else Color.White,
                ) { onToggleFavorite(currentItem) }
                ViewerPillButton(
                    icon = Icons.Outlined.DeleteOutline,
                    description = "Delete",
                    tint = Color(0xFFF87171),
                ) { onDelete(currentItem) }
            }
        }
    }
}

@Composable
private fun ViewerPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(imageVector = icon, contentDescription = description, tint = tint)
    }
}
