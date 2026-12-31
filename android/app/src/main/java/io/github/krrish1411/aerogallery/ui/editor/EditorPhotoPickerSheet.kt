package io.github.krrish1411.aerogallery.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.components.rememberThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

/**
 * Compact 3-column photo picker sheet for Pro Editor so the user always picks
 * which photo to edit instead of jumping straight into the newest photo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorPhotoPickerSheet(
    media: List<MediaItem>,
    onPick: (MediaItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Aero.colors
    val photos = remember(media) { media.filterNot { it.isVideo || it.isJxl } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = AeroTokens.RadiusSheetTop, topEnd = AeroTokens.RadiusSheetTop),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Choose Photo to Edit", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                    Text("${photos.size} photos available", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.textPrimary)
                }
            }

            if (photos.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    Text("No photos available to edit", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(AeroTokens.GridGap),
                    horizontalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
                    verticalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(photos, key = { it.id }, contentType = { "picker_tile" }) { item ->
                        val req = rememberThumbRequest(item.contentUri, item.id.toString(), 320)
                        AsyncImage(
                            model = req,
                            contentDescription = item.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(AeroTokens.RadiusGridThumb))
                                .background(colors.bgSurfaceAlt)
                                .clickable { onPick(item) },
                        )
                    }
                }
            }
        }
    }
}
