package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
 * Clean Quiet Precision thumbnail tile (DESIGN.md Section 1).
 * Max badges: minimal video duration pill or tiny optional JXL/favorite mark.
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
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(AeroTokens.RadiusGridThumb))
            .background(colors.bgSurfaceAlt)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        val thumbRequest = rememberLocalThumbRequest(item, thumbSizePx)
        AsyncImage(
            model = thumbRequest,
            contentDescription = item.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (item.isVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Video",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            CornerPill(
                text = formatDuration(item.durationMs),
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        } else if (showJxlBadge && item.isJxl) {
            CornerPill(
                text = "JXL",
                modifier = Modifier.align(Alignment.BottomEnd),
            )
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
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.accent.copy(alpha = 0.28f)),
            )
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = "Selected",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
            )
        }
    }
}

@Composable
private fun CornerPill(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.tnum(),
            color = Color.White,
        )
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
            .background(colors.bgSurface)
            .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusPill))
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onShare) {
            Icon(Icons.Outlined.Share, contentDescription = "Share", tint = colors.textPrimary)
        }
        IconButton(onClick = onFavorite) {
            Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Favorite", tint = colors.textPrimary)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = colors.danger)
        }
    }
}
