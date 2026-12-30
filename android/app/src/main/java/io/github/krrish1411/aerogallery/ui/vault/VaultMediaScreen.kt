package io.github.krrish1411.aerogallery.ui.vault

import android.app.Activity
import android.graphics.Bitmap
import android.util.LruCache
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.VaultEntry
import io.github.krrish1411.aerogallery.data.VaultRepository
import io.github.krrish1411.aerogallery.platform.VaultLockGuard
import io.github.krrish1411.aerogallery.ui.components.HoldToConfirmButton
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.launch

/**
 * Encrypted Vault Media Screen (Phase 3 Task 3.4).
 * Plausible deniability invariant: renders 100% identical chrome & text for
 * Real and Decoy sessions. Uses `FLAG_SECURE`, `VaultLockGuard` picker guard,
 * and RAM-only `LruCache` wiped + zeroized on exit.
 */
@Composable
fun VaultMediaScreen(
    vaultRepository: VaultRepository,
    masterKey: ByteArray,
    isDecoySession: Boolean,
    onLockAndExit: () -> Unit,
    onWipeVault: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val colors = Aero.colors
    val activity = LocalContext.current as? Activity
    val scope = rememberCoroutineScope()

    val ramThumbCache = remember { LruCache<String, Bitmap>(24) }
    var entries by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }
    var selectedEntry by remember { mutableStateOf<VaultEntry?>(null) }

    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            ramThumbCache.evictAll()
            masterKey.fill(0)
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    LaunchedEffect(isDecoySession) {
        entries = vaultRepository.listEntries(masterKey, isDecoySession)
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        VaultLockGuard.markFilePickerClosed()
        if (uri != null) {
            scope.launch {
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "vault_item"
                val added = vaultRepository.importMediaToVault(uri, name, masterKey, isDecoySession)
                if (added != null) {
                    entries = vaultRepository.listEntries(masterKey, isDecoySession)
                    onNotify("Encrypted & added to Vault")
                } else {
                    onNotify("Could not import item")
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onLockAndExit) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Lock & Exit", tint = colors.textPrimary)
                }
                Text("Vault", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    VaultLockGuard.markFilePickerOpened()
                    importPicker.launch(arrayOf("image/*", "video/*"))
                }) {
                    Icon(Icons.Outlined.Add, contentDescription = "Import to Vault", tint = colors.textPrimary)
                }
                IconButton(onClick = onLockAndExit) {
                    Icon(Icons.Outlined.Lock, contentDescription = "Lock Now", tint = colors.accent)
                }
            }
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
            Text("Protected Session Active", style = MaterialTheme.typography.titleMedium, color = colors.success)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "FLAG_SECURE active · RAM-only thumbnail buffer · XChaCha20-Poly1305 encrypted store.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }

        Spacer(Modifier.height(8.dp))

        if (entries.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Tap + to encrypt and import media.", style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
                verticalArrangement = Arrangement.spacedBy(AeroTokens.GridGap),
            ) {
                items(entries, key = { it.uuid }) { entry ->
                    var thumb by remember(entry.uuid) { mutableStateOf(ramThumbCache.get(entry.uuid)) }
                    LaunchedEffect(entry.uuid) {
                        if (thumb == null) {
                            val bmp = vaultRepository.decryptThumbnailToRam(entry, masterKey)
                            if (bmp != null) {
                                ramThumbCache.put(entry.uuid, bmp)
                                thumb = bmp
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(AeroTokens.RadiusGridThumb))
                            .background(colors.bgSurfaceAlt)
                            .clickable { selectedEntry = entry },
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = thumb
                        if (bmp != null) {
                            Image(bitmap = bmp.asImageBitmap(), contentDescription = entry.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.padding(16.dp)) {
            HoldToConfirmButton(label = "Hold to Wipe Vault", icon = Icons.Outlined.DeleteForever, onConfirmed = onWipeVault)
        }
    }

    selectedEntry?.let { entry ->
        VaultViewerOverlay(
            entry = entry,
            vaultRepository = vaultRepository,
            masterKey = masterKey,
            onClose = { selectedEntry = null },
            onExport = {
                scope.launch {
                    val ok = vaultRepository.exportEntryToGallery(entry, masterKey)
                    onNotify(if (ok) "Exported ${entry.displayName} to gallery" else "Export failed")
                }
            },
            onDelete = {
                scope.launch {
                    val ok = vaultRepository.deleteEntry(entry, masterKey, isDecoySession)
                    if (ok) {
                        ramThumbCache.remove(entry.uuid)
                        selectedEntry = null
                        entries = vaultRepository.listEntries(masterKey, isDecoySession)
                        onNotify("Item securely deleted from Vault")
                    } else {
                        onNotify("Could not delete item")
                    }
                }
            },
        )
    }
}
