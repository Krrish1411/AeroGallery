package io.github.krrish1411.aerogallery.ui.tools

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.RecycleBinEntity
import io.github.krrish1411.aerogallery.data.SystemTrashHelper
import io.github.krrish1411.aerogallery.data.SystemTrashedItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.components.HoldToConfirmButton
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.launch

/**
 * Local Recycle Bin + Android 30-day System Trash view.
 * Tracks original folder paths for 1-tap restore and mandates Hold-to-Confirm to empty.
 */
@Composable
fun RecycleBinScreen(
    items: List<RecycleBinEntity>,
    autoPurgeDays: Int,
    onBack: () -> Unit,
    onRestore: (RecycleBinEntity) -> Unit,
    onEmptyAll: () -> Unit,
    onRefreshMedia: () -> Unit = {},
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var systemTrashed by remember { mutableStateOf<List<SystemTrashedItem>>(emptyList()) }
    val totalCount = items.size + systemTrashed.size
    val totalBytes = items.sumOf { it.sizeBytes } + systemTrashed.sumOf { it.sizeBytes }

    LaunchedEffect(Unit) {
        systemTrashed = SystemTrashHelper.querySystemTrashedMedia(context)
    }

    val systemTrashActionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                systemTrashed = SystemTrashHelper.querySystemTrashedMedia(context)
                onRefreshMedia()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary,
                )
            }
            Text(
                text = "Recycle Bin",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                .background(colors.bgSurface)
                .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                .padding(14.dp),
        ) {
            Text(
                text = "$totalCount items  ·  ${formatBytes(totalBytes)}",
                style = MaterialTheme.typography.titleMedium.tnum(),
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (autoPurgeDays > 0) {
                    "Auto-purge window: $autoPurgeDays days. Items restore to original folder."
                } else {
                    "Manual purge only. Items restore to original folder."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }

        Spacer(Modifier.height(12.dp))

        if (items.isEmpty() && systemTrashed.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Recycle Bin is empty",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textSecondary,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { "local_${it.id}" }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                            .background(colors.bgSurface)
                            .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${formatBytes(entry.sizeBytes)} · ${entry.originalPath}",
                                style = MaterialTheme.typography.labelSmall.tnum(),
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onRestore(entry) }) {
                            Icon(
                                imageVector = Icons.Outlined.RestoreFromTrash,
                                contentDescription = "Restore",
                                tint = colors.accent,
                            )
                        }
                    }
                }
                if (systemTrashed.isNotEmpty()) {
                    item(key = "system_trash_header") {
                        Text(
                            text = "System Trash (Android 30-day)",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    }
                    items(systemTrashed, key = { "sys_${it.id}" }) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                                .background(colors.bgSurface)
                                .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AsyncImage(
                                model = entry.contentUri,
                                contentDescription = entry.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.bgSurfaceAlt),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = formatBytes(entry.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall.tnum(),
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = {
                                SystemTrashHelper.createUntrashIntentSender(context, listOf(entry.contentUri))?.let {
                                    systemTrashActionLauncher.launch(IntentSenderRequest.Builder(it).build())
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.Outlined.RestoreFromTrash,
                                    contentDescription = "Restore",
                                    tint = colors.accent,
                                )
                            }
                            IconButton(onClick = {
                                SystemTrashHelper.createPermanentDeleteIntentSender(context, listOf(entry.contentUri))?.let {
                                    systemTrashActionLauncher.launch(IntentSenderRequest.Builder(it).build())
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete",
                                    tint = colors.danger,
                                )
                            }
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.padding(16.dp)) {
            HoldToConfirmButton(
                label = "Hold to Empty Bin",
                icon = Icons.Outlined.DeleteForever,
                onConfirmed = {
                    if (items.isNotEmpty()) onEmptyAll()
                    if (systemTrashed.isNotEmpty()) {
                        SystemTrashHelper.createPermanentDeleteIntentSender(
                            context,
                            systemTrashed.map { it.contentUri },
                        )?.let {
                            systemTrashActionLauncher.launch(IntentSenderRequest.Builder(it).build())
                        }
                    }
                },
                enabled = items.isNotEmpty() || systemTrashed.isNotEmpty(),
            )
        }
    }
}
