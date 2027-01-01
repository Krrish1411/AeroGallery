package io.github.krrish1411.aerogallery.ui.vault

import android.app.Activity
import android.graphics.Bitmap
import android.provider.MediaStore
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.github.krrish1411.aerogallery.AeroGalleryApp
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.VaultEntry
import io.github.krrish1411.aerogallery.data.VaultManifestResult
import io.github.krrish1411.aerogallery.data.VaultRepository
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.platform.BiometricStrongHelper
import io.github.krrish1411.aerogallery.platform.VaultLockGuard
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.launch

/**
 * Encrypted Vault Media Screen.
 * Plausible deniability invariant: identical chrome & text for Real and Decoy sessions.
 */
@Composable
fun VaultMediaScreen(
    vaultRepository: VaultRepository,
    masterKey: ByteArray,
    isDecoySession: Boolean,
    pendingImports: List<MediaItem> = emptyList(),
    onPendingImportsConsumed: () -> Unit = {},
    onLockAndExit: () -> Unit,
    onWipeVault: () -> Unit,
    onVaultRestored: () -> Unit = {},
    onNotify: (String) -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    val ramThumbCache = remember { LruCache<String, Bitmap>(24) }
    var entries by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }
    var manifestError by remember { mutableStateOf<String?>(null) }
    var selectedEntry by remember { mutableStateOf<VaultEntry?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    val deleteOriginalLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        VaultLockGuard.markFilePickerClosed()
        onNotify(if (result.resultCode == Activity.RESULT_OK) "Original removed from Gallery" else "Copied to Vault — original is still visible in Gallery")
    }

    suspend fun reloadEntries() {
        when (val res = vaultRepository.listEntriesResult(masterKey, isDecoySession)) {
            is VaultManifestResult.Ok -> { entries = res.entries; manifestError = null }
            is VaultManifestResult.Corrupt -> { manifestError = res.error }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            ramThumbCache.evictAll()
            masterKey.fill(0)
        }
    }

    LaunchedEffect(isDecoySession) { reloadEntries() }

    LaunchedEffect(pendingImports, isDecoySession) {
        if (pendingImports.isNotEmpty() && isDecoySession) {
            onPendingImportsConsumed()
        } else if (pendingImports.isNotEmpty() && !isDecoySession) {
            val app = context.applicationContext as AeroGalleryApp
            val batch = pendingImports.toList()
            val batchKey = masterKey.copyOf()
            app.appScope.launch {
                VaultLockGuard.beginIoLease()
                val urisToDelete = mutableListOf<android.net.Uri>()
                var imported = 0
                try {
                    for (item in batch) {
                        if (vaultRepository.importMediaToVault(item.contentUri, item.displayName, batchKey, false) != null) {
                            imported++
                            if (item.contentUri.authority == MediaStore.AUTHORITY) urisToDelete.add(item.contentUri)
                        }
                    }
                } finally {
                    batchKey.fill(0)
                    VaultLockGuard.endIoLease()
                    onPendingImportsConsumed()
                }
                scope.launch {
                    reloadEntries()
                    onNotify("Encrypted $imported item(s) to Vault")
                    if (urisToDelete.isNotEmpty()) {
                        VaultLockGuard.markFilePickerOpened()
                        runCatching {
                            val pi = MediaStore.createDeleteRequest(context.contentResolver, urisToDelete)
                            deleteOriginalLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                        }.onFailure { VaultLockGuard.markFilePickerClosed() }
                    }
                }
            }
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        VaultLockGuard.markFilePickerClosed()
        if (uri != null) {
            val importKey = masterKey.copyOf()
            scope.launch {
                val added = try { vaultRepository.importMediaToVault(uri, "", importKey, isDecoySession) } finally { importKey.fill(0) }
                if (added != null) {
                    reloadEntries()
                    if (uri.authority == MediaStore.AUTHORITY) {
                        VaultLockGuard.markFilePickerOpened()
                        val launched = runCatching {
                            val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                            deleteOriginalLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                            true
                        }.getOrElse { VaultLockGuard.markFilePickerClosed(); false }
                        if (!launched) onNotify("Copied to Vault — original is still visible in Gallery")
                    } else {
                        onNotify("Copied to Vault — original is still visible in Gallery")
                    }
                } else onNotify("Could not import item")
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding()) {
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
                }) { Icon(Icons.Outlined.Add, contentDescription = "Import to Vault", tint = colors.textPrimary) }
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Vault Settings", tint = colors.textPrimary)
                }
                IconButton(onClick = onLockAndExit) {
                    Icon(Icons.Outlined.Lock, contentDescription = "Lock Now", tint = colors.accent)
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(AeroTokens.RadiusCard)).background(colors.bgSurface)
                .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard)).padding(14.dp),
        ) {
            Text(
                text = if (manifestError != null) "Manifest Error" else "Protected Session Active",
                style = MaterialTheme.typography.titleMedium,
                color = if (manifestError != null) colors.danger else colors.success,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = manifestError ?: "Screenshots blocked · Memory-only previews · Encrypted storage.",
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
                        if (thumb == null && !entry.isVideo) {
                            val k = masterKey.copyOf()
                            val bmp = try { vaultRepository.decryptThumbnailToRam(entry, k) } finally { k.fill(0) }
                            if (bmp != null) { ramThumbCache.put(entry.uuid, bmp); thumb = bmp }
                        }
                    }
                    Box(
                        modifier = Modifier.aspectRatio(1f).clip(RoundedCornerShape(AeroTokens.RadiusGridThumb))
                            .background(colors.bgSurfaceAlt).clickable { selectedEntry = entry },
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = thumb
                        if (bmp != null) {
                            Image(bitmap = bmp.asImageBitmap(), contentDescription = entry.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else if (entry.isVideo) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Video", tint = colors.accent)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(formatBytes(entry.sizeBytes), style = MaterialTheme.typography.labelSmall.tnum(), color = colors.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        VaultSettingsSheet(
            vaultRepository = vaultRepository,
            isDecoySession = isDecoySession,
            onEnrollBiometric = {
                if (isDecoySession) return@VaultSettingsSheet
                val fa = activity as? FragmentActivity ?: return@VaultSettingsSheet
                val cipher = BiometricStrongHelper.getEncryptCipher(context)
                if (cipher == null) {
                    onNotify("Biometric hardware unavailable")
                    return@VaultSettingsSheet
                }
                val keyCopy = masterKey.copyOf()
                BiometricStrongHelper.authenticate(
                    activity = fa,
                    cipher = cipher,
                    title = "Enable Fingerprint Unlock",
                    subtitle = "Verify strong biometric to link with Vault",
                    onSuccess = { unlockedCipher ->
                        val ok = BiometricStrongHelper.saveBiometricWrappedKey(context, unlockedCipher, keyCopy)
                        keyCopy.fill(0)
                        onNotify(if (ok) "Biometric unlock enabled" else "Failed to save biometric key")
                    },
                    onUseVaultPin = {
                        keyCopy.fill(0)
                        onNotify("Biometric cancelled")
                    },
                    onError = { msg ->
                        keyCopy.fill(0)
                        onNotify(msg)
                    },
                )
            },
            onWipeConfirmed = onWipeVault,
            onVaultRestored = onVaultRestored,
            onNotify = onNotify,
            onDismiss = { showSettings = false },
        )
    }

    selectedEntry?.let { entry ->
        VaultViewerOverlay(
            entry = entry,
            vaultRepository = vaultRepository,
            masterKey = masterKey,
            onClose = { selectedEntry = null },
            onExportToGallery = { target ->
                val k = masterKey.copyOf()
                val ok = try { vaultRepository.exportEntryToGallery(target, k) } finally { k.fill(0) }
                onNotify(if (ok) "Exported ${target.displayName} to gallery" else "Export failed")
                ok
            },
            onDeleteEntry = { target ->
                val k = masterKey.copyOf()
                val ok = try { vaultRepository.deleteEntry(target, k, isDecoySession) } finally { k.fill(0) }
                if (ok) {
                    ramThumbCache.remove(target.uuid)
                    selectedEntry = null
                    reloadEntries()
                    onNotify("Item securely deleted from Vault")
                } else {
                    onNotify("Could not delete item")
                }
                ok
            },
        )
    }
}
