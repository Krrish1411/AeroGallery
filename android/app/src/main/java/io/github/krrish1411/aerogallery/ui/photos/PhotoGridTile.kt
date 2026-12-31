package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatDuration
import io.github.krrish1411.aerogallery.ui.components.rememberLocalThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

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
            val thumbRequest = rememberLocalThumbRequest(item, thumbSizePx, cacheOnly)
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
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    Row(
        modifier = modifier
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
            .background(colors.surfaceHigh)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onShare, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.Share, contentDescription = "Share", tint = colors.textPrimary)
        }
        IconButton(onClick = onFavorite, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Favorite", tint = colors.textPrimary)
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = colors.danger)
        }
    }
}
