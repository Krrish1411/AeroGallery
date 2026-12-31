package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.bridge.ThumbTier
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatDuration
import io.github.krrish1411.aerogallery.ui.components.rememberLocalThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.delay

/**
 * Allocation-free borderless photo-first grid tile.
 * Only allocates animation state and rounded corner clipping when [inSelectionMode] is active.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoGridTile(
    item: MediaItem,
    isSelected: Boolean,
    showJxlBadge: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    thumbSizePx: Int = 240,
    inSelectionMode: Boolean = false,
    cacheOnly: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(colors.bgSurfaceAlt)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        val innerModifier = if (inSelectionMode) {
            val scale by animateFloatAsState(
                targetValue = if (isSelected) 0.88f else 1f,
                animationSpec = tween(AeroTokens.DurationMicro, easing = AeroTokens.EnterEasing),
                label = "tileScale",
            )
            val cornerRadius by animateDpAsState(
                targetValue = if (isSelected) 8.dp else AeroTokens.RadiusGridThumb,
                animationSpec = tween(AeroTokens.DurationMicro, easing = AeroTokens.EnterEasing),
                label = "tileRadius",
            )
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(cornerRadius))
        } else {
            Modifier.fillMaxSize()
        }

        Box(modifier = innerModifier) {
            var useCrispTier by remember(item.id, item.dateModifiedSec) { mutableStateOf(false) }
            LaunchedEffect(item.id, item.dateModifiedSec, cacheOnly) {
                if (cacheOnly) {
                    useCrispTier = false
                } else {
                    delay(45L)
                    useCrispTier = true
                }
            }
            val thumbRequest = rememberLocalThumbRequest(
                item = item,
                sizePx = if (useCrispTier) ThumbTier.CRISP_384.px else ThumbTier.MICRO_144.px,
                cacheOnly = cacheOnly && !useCrispTier,
                tier = if (useCrispTier) ThumbTier.CRISP_384 else ThumbTier.MICRO_144,
            )
            AsyncImage(
                model = thumbRequest,
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (item.isVideo) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                        .background(AeroTokens.ViewerFab)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = formatDuration(item.durationMs),
                        style = MaterialTheme.typography.labelSmall.tnum(),
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Video",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
            } else if (showJxlBadge && item.isJxl) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(AeroTokens.ViewerFab)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "JXL",
                        style = MaterialTheme.typography.labelSmall.tnum(),
                        color = Color.White,
                    )
                }
            }
            if (item.isFavorite && !isSelected) {
                Icon(
                    imageVector = Icons.Outlined.Favorite,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(14.dp),
                )
            }
        }

        if (inSelectionMode) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Selected",
                    tint = colors.onAccent,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                )
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.25f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                )
            }
        }
    }
}

@Composable
fun PhotosSelectionBar(
    onShare: () -> Unit,
    onFavorite: () -> Unit,
    onDelete: () -> Unit,
    onAddToAlbum: () -> Unit = {},
    onMoveToVault: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    Row(
        modifier = modifier
            .padding(bottom = 12.dp, start = 16.dp, end = 16.dp)
            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
            .background(colors.surfaceHigh)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectionActionItem(Icons.Outlined.Share, "Share", colors.textPrimary, onShare)
        SelectionActionItem(Icons.Outlined.CreateNewFolder, "Album", colors.textPrimary, onAddToAlbum)
        SelectionActionItem(Icons.Outlined.FavoriteBorder, "Favorite", colors.textPrimary, onFavorite)
        SelectionActionItem(Icons.Outlined.Lock, "Vault", colors.accent, onMoveToVault)
        SelectionActionItem(Icons.Outlined.DeleteOutline, "Delete", colors.danger, onDelete)
    }
}

@Composable
private fun SelectionActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}
