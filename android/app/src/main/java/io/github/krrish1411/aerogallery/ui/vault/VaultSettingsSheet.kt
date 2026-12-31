package io.github.krrish1411.aerogallery.ui.vault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.VaultBackupManager
import io.github.krrish1411.aerogallery.data.VaultRepository
import io.github.krrish1411.aerogallery.platform.VaultLockGuard
import io.github.krrish1411.aerogallery.ui.theme.Aero
import kotlinx.coroutines.launch

/**
 * Vault Settings Sheet (Change PIN, Toggle Fingerprint Unlock, PIN-confirmed Wipe).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultSettingsSheet(
    vaultRepository: VaultRepository,
    isDecoySession: Boolean,
    onEnrollBiometric: () -> Unit,
    onWipeConfirmed: () -> Unit,
    onVaultRestored: () -> Unit = {},
    onNotify: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        VaultLockGuard.markFilePickerClosed()
        if (uri != null) {
            scope.launch {
                val ok = VaultBackupManager.exportEncryptedBackup(context, uri)
                onNotify(if (ok) "Encrypted backup exported" else "Backup export failed")
            }
        }
    }
    val restoreBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        VaultLockGuard.markFilePickerClosed()
        if (uri != null) {
            scope.launch {
                val ok = VaultBackupManager.restoreEncryptedBackup(context, uri)
                if (ok) {
                    onDismiss()
                    onVaultRestored()
                } else {
                    onNotify("Invalid backup archive")
                }
            }
        }
    }
    var showChangePin by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var wipePin by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Vault Settings", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
            Spacer(Modifier.height(4.dp))

            OutlinedButton(
                onClick = { showChangePin = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.Pin, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text("Change PIN")
            }

            if (!isDecoySession) {
                OutlinedButton(
                    onClick = {
                        onEnrollBiometric()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text("Re-enroll Fingerprint Unlock")
                }
            }

            OutlinedButton(
                onClick = {
                    VaultLockGuard.markFilePickerOpened()
                    exportBackupLauncher.launch("aero_vault_backup.aerovault")
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Export Encrypted Backup (.aerovault)") }

            OutlinedButton(
                onClick = {
                    VaultLockGuard.markFilePickerOpened()
                    restoreBackupLauncher.launch(arrayOf("*/*"))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Restore Encrypted Backup") }

            Button(
                onClick = { showWipeConfirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = colors.danger, contentColor = colors.onAccent),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text("Wipe Vault")
            }
        }
    }

    if (showChangePin) {
        AlertDialog(
            onDismissRequest = { showChangePin = false },
            containerColor = colors.bgSurface,
            title = { Text("Change Vault PIN", color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = currentPin, onValueChange = { currentPin = it.filter(Char::isDigit) }, label = { Text("Current PIN") }, singleLine = true)
                    OutlinedTextField(value = newPin, onValueChange = { newPin = it.filter(Char::isDigit) }, label = { Text("New PIN (6+ digits)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val ok = vaultRepository.changePin(currentPin, newPin, isDecoySession)
                            currentPin = ""; newPin = ""
                            showChangePin = false
                            onNotify(if (ok) "PIN updated" else "Current PIN invalid or new PIN < 6 digits")
                        }
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showChangePin = false }) { Text("Cancel") } },
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            containerColor = colors.bgSurface,
            title = { Text("Confirm Vault Wipe", color = colors.danger) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter your PIN to permanently wipe all items in this session.", color = colors.textSecondary)
                    OutlinedTextField(value = wipePin, onValueChange = { wipePin = it.filter(Char::isDigit) }, label = { Text("Confirm PIN") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val res = vaultRepository.unlockWithSecret(wipePin)
                            wipePin = ""
                            if (res != null && res.first == isDecoySession) {
                                res.second.fill(0)
                                showWipeConfirm = false
                                onDismiss()
                                onWipeConfirmed()
                            } else {
                                res?.second?.fill(0)
                                onNotify("Incorrect PIN")
                            }
                        }
                    },
                ) { Text("Wipe", color = colors.danger) }
            },
            dismissButton = { TextButton(onClick = { showWipeConfirm = false }) { Text("Cancel") } },
        )
    }
}
