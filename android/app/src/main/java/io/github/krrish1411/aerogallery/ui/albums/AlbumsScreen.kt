package io.github.krrish1411.aerogallery.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.VirtualAlbumEntity
import io.github.krrish1411.aerogallery.data.people.PersonCluster
import io.github.krrish1411.aerogallery.ui.components.SlidingSegmentedPill
import io.github.krrish1411.aerogallery.ui.components.rememberThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

/**
 * Flagship borderless Material 3 Albums screen.
 * Features tonal Aero Vault banner card, 16dp rounded folder covers with bottom
 * gradient scrims, overlaid white titles/counts, and zero bordered card soup.
 */
@Composable
fun AlbumsScreen(
    folders: List<FolderSummary>,
    virtualAlbums: List<VirtualAlbumEntity>,
    onCreateVirtualAlbum: (String) -> Unit,
    onDeleteVirtualAlbum: (Long) -> Unit,
    onVaultPlaceholderClick: () -> Unit,
    onFolderClick: (FolderSummary) -> Unit,
    onHideFolder: (FolderSummary) -> Unit = {},
    onOpenVirtualAlbum: (VirtualAlbumEntity) -> Unit = {},
    onAddSampleToAlbum: (Long) -> Unit = {},
    hiddenCount: Int = 0,
    onUnhideAllFolders: () -> Unit = {},
    peopleInstalled: Boolean = false,
    people: List<PersonCluster> = emptyList(),
    onPersonClick: (PersonCluster) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newAlbumName by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Albums",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (selectedTab == 0 && hiddenCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                            .background(colors.bgSurfaceAlt)
                            .clickable { onUnhideAllFolders() }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "Show Hidden ($hiddenCount)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accent,
                        )
                    }
                }
                if (selectedTab == 1) {
                    IconButton(onClick = { showCreateDialog = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.Add, contentDescription = "New Album", tint = colors.textPrimary)
                    }
                }
            }
        }

        // Flagship tonal Aero Vault banner card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                .background(colors.bgSurfaceAlt)
                .clickable { onVaultPlaceholderClick() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Aero Vault",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                )
                Text(
                    text = "Encrypted XChaCha20 private vault",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        SlidingSegmentedPill(
            options = listOf("Folders", "Virtual Albums"),
            selectedIndex = selectedTab,
            onSelected = { selectedTab = it },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(12.dp))

        if (selectedTab == 0) {
            if (folders.isEmpty()) {
                EmptyAlbumsState("No folders indexed yet")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (peopleInstalled && people.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            PeopleSection(people = people, onPersonClick = onPersonClick)
                        }
                    }
                    items(folders, key = { it.bucketId }, contentType = { "folder_tile" }) { folder ->
                        val coverReq = rememberThumbRequest(folder.coverUri, "folder_${folder.bucketId}", 420)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.bgSurfaceAlt)
                                .clickable { onFolderClick(folder) },
                        ) {
                            AsyncImage(
                                model = coverReq,
                                contentDescription = folder.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.62f)),
                                        ),
                                    ),
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(12.dp),
                            ) {
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${folder.itemCount} items",
                                    style = MaterialTheme.typography.labelMedium.tnum(),
                                    color = Color.White.copy(alpha = 0.82f),
                                )
                            }
                            IconButton(
                                onClick = { onHideFolder(folder) },
                                modifier = Modifier.align(Alignment.TopEnd).size(44.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.VisibilityOff,
                                    contentDescription = "Hide folder",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            if (virtualAlbums.isEmpty()) {
                EmptyAlbumsState("Tap + to create a virtual album without duplicating files.")
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    virtualAlbums.forEach { album ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                                .background(colors.bgSurfaceAlt)
                                .clickable { onOpenVirtualAlbum(album) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.Collections, contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.size(12.dp))
                                Text(album.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onAddSampleToAlbum(album.id) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Outlined.Add, contentDescription = "Add to Album", tint = colors.accent)
                                }
                                IconButton(onClick = { onDeleteVirtualAlbum(album.id) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete Album", tint = colors.textSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = colors.bgSurface,
            modifier = Modifier.imePadding(),
            title = { Text("New Virtual Album", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newAlbumName,
                    onValueChange = { newAlbumName = it },
                    label = { Text("Album name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newAlbumName.isNotBlank()) {
                            onCreateVirtualAlbum(newAlbumName.trim())
                            newAlbumName = ""
                            showCreateDialog = false
                        }
                    },
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun EmptyAlbumsState(message: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text = message, style = MaterialTheme.typography.bodyLarge, color = Aero.colors.textSecondary)
    }
}
