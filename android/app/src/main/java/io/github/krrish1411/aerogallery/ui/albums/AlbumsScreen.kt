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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.layout.ContentScale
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectedTab == 0 && hiddenCount > 0) {
                    TextButton(onClick = onUnhideAllFolders) {
                        Text("Show Hidden ($hiddenCount)", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (selectedTab == 1) {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "New Album", tint = colors.textPrimary)
                    }
                }
                IconButton(onClick = onVaultPlaceholderClick) {
                    Icon(Icons.Outlined.Lock, contentDescription = "Vault", tint = colors.textSecondary)
                }
            }
        }

        SlidingSegmentedPill(
            options = listOf("Real Folders", "Virtual Albums"),
            selectedIndex = selectedTab,
            onSelected = { selectedTab = it },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(12.dp))

        if (selectedTab == 0) {
            if (peopleInstalled && people.isNotEmpty()) {
                PeopleSection(people = people, onPersonClick = onPersonClick)
                Spacer(Modifier.height(12.dp))
            }
            if (folders.isEmpty()) {
                EmptyAlbumsState("No folders indexed yet")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(folders, key = { it.bucketId }, contentType = { "folder_tile" }) { folder ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onFolderClick(folder) },
                        ) {
                            val coverReq = rememberThumbRequest(folder.coverUri, "folder_${folder.bucketId}", 420)
                            AsyncImage(
                                model = coverReq,
                                contentDescription = folder.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                                    .background(colors.bgSurfaceAlt),
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${folder.itemCount} items",
                                        style = MaterialTheme.typography.labelMedium.tnum(),
                                        color = colors.textSecondary,
                                    )
                                }
                                IconButton(onClick = { onHideFolder(folder) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.VisibilityOff,
                                        contentDescription = "Hide folder",
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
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
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    virtualAlbums.forEach { album ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                                .background(colors.bgSurface)
                                .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                                .clickable { onOpenVirtualAlbum(album) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Outlined.Collections,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.size(12.dp))
                                Text(
                                    text = album.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onAddSampleToAlbum(album.id) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "Add to Album",
                                        tint = colors.accent,
                                    )
                                }
                                IconButton(onClick = { onDeleteVirtualAlbum(album.id) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete Album",
                                        tint = colors.textSecondary,
                                    )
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
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun EmptyAlbumsState(message: String) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = Aero.colors.textSecondary,
        )
    }
}
