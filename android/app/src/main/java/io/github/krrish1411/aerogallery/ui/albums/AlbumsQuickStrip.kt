package io.github.krrish1411.aerogallery.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.MediaFilter
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.tnum

private data class QuickUtilityItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val count: Int? = null,
    val isAccent: Boolean = false,
)

/**
 * Horizontal One UI 7 / Apple Photos Quick Utilities Strip for [AlbumsScreen].
 */
@Composable
fun AlbumsQuickStrip(
    favoritesCount: Int,
    videosCount: Int,
    screenshotsCount: Int,
    onOpenVault: () -> Unit,
    onOpenFilter: (MediaFilter) -> Unit,
    onOpenRecycleBin: () -> Unit,
    onOpenHeavyMedia: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    val items = listOf(
        QuickUtilityItem("vault", "Vault", Icons.Outlined.Lock, isAccent = true),
        QuickUtilityItem("favorites", "Favorites", Icons.Outlined.FavoriteBorder, count = favoritesCount),
        QuickUtilityItem("videos", "Videos", Icons.Outlined.PlayCircleOutline, count = videosCount),
        QuickUtilityItem("screenshots", "Screenshots", Icons.Outlined.Screenshot, count = screenshotsCount),
        QuickUtilityItem("heavy", "Heavy Media", Icons.Outlined.Storage),
        QuickUtilityItem("bin", "Recycle Bin", Icons.Outlined.DeleteOutline),
    )

    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items, key = { it.id }) { entry ->
            val bg = if (entry.isAccent) colors.accent.copy(alpha = 0.14f) else colors.bgSurfaceAlt
            val iconTint = if (entry.isAccent) colors.accent else colors.textPrimary
            val pillShape = RoundedCornerShape(16.dp)
            Row(
                modifier = Modifier
                    .clip(pillShape)
                    .background(bg)
                    .then(if (colors.isDark && !entry.isAccent) Modifier.border(1.dp, colors.borderHairline, pillShape) else Modifier)
                    .clickable {
                        when (entry.id) {
                            "vault" -> onOpenVault()
                            "favorites" -> onOpenFilter(MediaFilter.FAVORITES)
                            "videos" -> onOpenFilter(MediaFilter.VIDEOS)
                            "screenshots" -> onOpenFilter(MediaFilter.SCREENSHOTS)
                            "heavy" -> onOpenHeavyMedia()
                            "bin" -> onOpenRecycleBin()
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = entry.icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = entry.label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = if (entry.isAccent) colors.accent else colors.textPrimary,
                        maxLines = 1,
                    )
                    if (entry.count != null) {
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = "${entry.count}",
                            style = MaterialTheme.typography.labelSmall.tnum(),
                            color = colors.textSecondary,
                        )
                    }
                }
            }
        }
    }
}
