package io.github.krrish1411.aerogallery.ui.vault

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import io.github.krrish1411.aerogallery.data.VaultEntry
import io.github.krrish1411.aerogallery.data.VaultRepository
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens

/**
 * Full-screen Vault item viewer with RAM-only image preview, zero-disk-plaintext
 * streaming ExoPlayer video playback via [VaultChunkDataSource], Export, and Delete.
 */
@OptIn(UnstableApi::class)
@Composable
fun VaultViewerOverlay(
    entry: VaultEntry,
    vaultRepository: VaultRepository,
    masterKey: ByteArray,
    onClose: () -> Unit,
    onExportToGallery: suspend (VaultEntry) -> Boolean,
    onDeleteEntry: suspend (VaultEntry) -> Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember(entry.uuid) { mutableStateOf<Bitmap?>(null) }
    var previewLoadFailed by remember(entry.uuid) { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isExporting by remember(entry.uuid) { mutableStateOf(false) }
    var isDeleting by remember(entry.uuid) { mutableStateOf(false) }

    LaunchedEffect(entry.uuid) {
        if (!entry.isVideo) {
            if (entry.sizeBytes > 32L * 1024L * 1024L) {
                previewLoadFailed = true
            } else {
                val k = masterKey.copyOf()
                val decoded = try {
                    vaultRepository.decryptThumbnailToRam(entry, k, maxDim = 1600)
                } finally {
                    k.fill(0)
                }
                preview = decoded
                if (decoded == null) previewLoadFailed = true
            }
        }
    }

    DisposableEffect(entry.uuid) {
        onDispose { preview = null }
    }

    Box(modifier = Modifier.fillMaxSize().background(AeroTokens.ViewerCanvas)) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val bmp = preview
            when {
                entry.isVideo -> {
                    val encDirPath = remember(entry.uuid) { vaultRepository.getEntryBlobDirPath(entry.uuid) }
                    val player = remember(entry.uuid) {
                        val factory = DataSource.Factory {
                            VaultChunkDataSource(encDirPath, entry, masterKey)
                        }
                        val source = ProgressiveMediaSource.Factory(factory)
                            .createMediaSource(Media3Item.fromUri(Uri.parse("vault://${entry.uuid}")))
                        ExoPlayer.Builder(context).build().apply {
                            setMediaSource(source)
                            prepare()
                            playWhenReady = true
                        }
                    }
                    DisposableEffect(player) {
                        onDispose { player.release() }
                    }
                    AndroidView(
                        factory = { ctx -> PlayerView(ctx).apply { this.player = player } },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                bmp != null -> Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = entry.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                previewLoadFailed -> Text(
                    text = "Preview unavailable (file > 32 MB or unsupported) — tap Export to view",
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                else -> Text("Decrypting in RAM...", color = Color.White.copy(alpha = 0.7f))
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.6f))
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                text = entry.displayName,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
                .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                .background(AeroTokens.ViewerFab)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                enabled = !isExporting && !isDeleting,
                onClick = {
                    isExporting = true
                    scope.launch {
                        try { onExportToGallery(entry) } finally { isExporting = false }
                    }
                },
            ) {
                Icon(Icons.Outlined.Download, contentDescription = "Export to Gallery", tint = Color.White)
            }
            IconButton(onClick = { showInfo = true }) {
                Icon(Icons.Outlined.Info, contentDescription = "Info", tint = Color.White)
            }
            IconButton(
                enabled = !isExporting && !isDeleting,
                onClick = { showDeleteConfirm = true },
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = AeroTokens.ViewerDanger)
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete from Vault?") },
            text = { Text("Permanently erase \"${entry.displayName}\"? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    enabled = !isDeleting,
                    onClick = {
                        showDeleteConfirm = false
                        isDeleting = true
                        scope.launch {
                            try { onDeleteEntry(entry) } finally { isDeleting = false }
                        }
                    },
                ) { Text("Delete", color = AeroTokens.ViewerDanger) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(entry.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Type: ${entry.mimeType}")
                    Text("Size: ${formatBytes(entry.sizeBytes)}")
                    Text("Encrypted Chunks: ${entry.chunkCount} (256 KB XChaCha20-Poly1305)")
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Close") } },
        )
    }
}
