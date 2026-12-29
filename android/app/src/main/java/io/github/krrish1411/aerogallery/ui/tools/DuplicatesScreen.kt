package io.github.krrish1411.aerogallery.ui.tools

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Exact Duplicate Finder (Size-grouping -> SHA-256).
 * Strictly skips Vault directory (`/.avlt/`).
 */
@Composable
fun DuplicatesScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onTrashExtras: (List<MediaItem>) -> Unit,
) {
    val colors = Aero.colors
    var scanning by remember { mutableStateOf(true) }
    var groups by remember { mutableStateOf<List<List<MediaItem>>>(emptyList()) }

    LaunchedEffect(media) {
        scanning = true
        groups = withContext(Dispatchers.IO) {
            media
                .filterNot { it.path.contains("/.avlt/") || it.sizeBytes <= 0L }
                .groupBy { it.sizeBytes }
                .values
                .filter { it.size > 1 }
                .flatMap { bucket ->
                    bucket.groupBy { item ->
                        runCatching { AeroRustBridge.computeSha256(File(item.path)) }.getOrDefault("")
                    }
                        .filterKeys { it.isNotEmpty() }
                        .values
                        .filter { it.size > 1 }
                }
        }
        scanning = false
    }

    val reclaimableBytes = remember(groups) {
        groups.sumOf { grp -> grp.drop(1).sumOf { it.sizeBytes } }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Column {
                Text("Duplicate Finder", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                Text(
                    text = if (scanning) "Scanning..." else "${groups.size} groups · ${formatBytes(reclaimableBytes)} reclaimable",
                    style = MaterialTheme.typography.labelMedium.tnum(),
                    color = colors.textSecondary,
                )
            }
        }

        if (!scanning && groups.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No exact duplicates found", style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(groups) { group ->
                    val extras = group.drop(1)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                            .background(colors.bgSurface)
                            .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${group.size} identical copies · ${formatBytes(group.first().sizeBytes)} each",
                            style = MaterialTheme.typography.titleMedium.tnum(),
                            color = colors.textPrimary,
                        )
                        Text("Keep: ${group.first().displayName}", style = MaterialTheme.typography.bodyMedium, color = colors.success)
                        extras.forEach { dup ->
                            Text("Extra: ${dup.displayName}", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { onTrashExtras(extras) },
                            shape = RoundedCornerShape(AeroTokens.RadiusPill),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.danger, contentColor = colors.onAccent),
                        ) {
                            Text("Trash ${extras.size} Extra(s)")
                        }
                    }
                }
            }
        }
    }
}
