package io.github.krrish1411.aerogallery.ui.vault

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
                val res = VaultBackupManager.restoreEncryptedBackupResult(context, uri)
                if (res is VaultBackupManager.VaultRestoreResult.Ok) {
                    onDismiss()
                    onVaultRestored()
                } else {
                    onNotify((res as VaultBackupManager.VaultRestoreResult.Error).message)
                }
            }
        }
    }
    var showChangePin by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var wipePin by remember { mutableStateOf("") }
    var pinBusy by remember { mutableStateOf(false) }
    var wipeBusy by remember { mutableStateOf(false) }
    val lockoutPrefs = remember(context) { context.getSharedPreferences("aero_vault_lockout", Context.MODE_PRIVATE) }
    val pinKeyboard = remember { KeyboardOptions(keyboardType = KeyboardType.NumberPassword) }
    fun checkLockoutRemainingSec(): Long {
        val now = SystemClock.elapsedRealtime()
        val lockUntil = lockoutPrefs.getLong("lockout_until_elapsed_ms", 0L)
        return if (now < lockUntil) ((lockUntil - now) / 1000L).coerceAtLeast(1L) else 0L
    }
    fun clearLockout() {
        lockoutPrefs.edit().putInt("failed_attempts", 0).putLong("lockout_until_elapsed_ms", 0L).putLong("lockout_duration_ms", 0L).apply()
    }
    fun recordLockoutFailure(): Long {
        val now = SystemClock.elapsedRealtime()
        val attempts = lockoutPrefs.getInt("failed_attempts", 0) + 1
        val penaltyMs = when { attempts >= 9 -> 900_000L; attempts >= 7 -> 300_000L; attempts >= 6 -> 60_000L; attempts >= 5 -> 15_000L; else -> 0L }
        val boot = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)
        lockoutPrefs.edit().putInt("failed_attempts", attempts).putInt("boot_count", boot)
            .putLong("lockout_duration_ms", penaltyMs)
            .putLong("lockout_until_elapsed_ms", if (penaltyMs > 0L) now + penaltyMs else 0L).apply()
        return penaltyMs
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
                onClick = { showRestoreConfirm = true },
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
            onDismissRequest = { if (!pinBusy) { currentPin = ""; newPin = ""; showChangePin = false } },
            containerColor = colors.bgSurface,
            title = { Text("Change Vault PIN", color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { currentPin = it.filter(Char::isDigit).take(12) },
                        label = { Text("Current PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = pinKeyboard,
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it.filter(Char::isDigit).take(12) },
                        label = { Text("New PIN (6+ digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = pinKeyboard,
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !pinBusy,
                    onClick = {
                        val remain = checkLockoutRemainingSec()
                        if (remain > 0L) {
                            onNotify("Too many attempts. Try again in ${remain}s")
                            return@TextButton
                        }
                        pinBusy = true
                        scope.launch {
                            try {
                                val ok = vaultRepository.changePin(currentPin, newPin, isDecoySession)
                                val newPinValid = newPin.length >= 6
                                currentPin = ""; newPin = ""
                                if (ok) {
                                    clearLockout()
                                    showChangePin = false
                                    onNotify("PIN updated")
                                } else {
                                    val penaltyMs = if (newPinValid) recordLockoutFailure() else 0L
                                    onNotify(if (penaltyMs > 0L) "Too many attempts. Locked for ${penaltyMs / 1000L}s" else "Current PIN invalid or new PIN < 6 digits")
                                }
                            } finally {
                                pinBusy = false
                            }
                        }
                    },
                ) { Text(if (pinBusy) "Saving..." else "Save") }
            },
            dismissButton = {
                TextButton(enabled = !pinBusy, onClick = { currentPin = ""; newPin = ""; showChangePin = false }) { Text("Cancel") }
            },
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { if (!wipeBusy) { wipePin = ""; showWipeConfirm = false } },
            containerColor = colors.bgSurface,
            title = { Text("Confirm Vault Wipe", color = colors.danger) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter your PIN to permanently wipe all items in this session.", color = colors.textSecondary)
                    OutlinedTextField(
                        value = wipePin,
                        onValueChange = { wipePin = it.filter(Char::isDigit).take(12) },
                        label = { Text("Confirm PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = pinKeyboard,
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !wipeBusy,
                    onClick = {
                        val remain = checkLockoutRemainingSec()
                        if (remain > 0L) {
                            onNotify("Too many attempts. Try again in ${remain}s")
                            return@TextButton
                        }
                        wipeBusy = true
                        scope.launch {
                            try {
                                val res = vaultRepository.unlockWithSecret(wipePin)
                                wipePin = ""
                                if (res != null && res.first == isDecoySession) {
                                    res.second.fill(0)
                                    clearLockout()
                                    showWipeConfirm = false
                                    onDismiss()
                                    onWipeConfirmed()
                                } else {
                                    res?.second?.fill(0)
                                    val penaltyMs = recordLockoutFailure()
                                    onNotify(if (penaltyMs > 0L) "Too many attempts. Locked for ${penaltyMs / 1000L}s" else "Incorrect PIN")
                                }
                            } finally {
                                wipeBusy = false
                            }
                        }
                    },
                ) { Text(if (wipeBusy) "Checking..." else "Wipe", color = colors.danger) }
            },
            dismissButton = {
                TextButton(enabled = !wipeBusy, onClick = { wipePin = ""; showWipeConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            containerColor = colors.bgSurface,
            title = { Text("Replace Current Vault?", color = colors.danger) },
            text = { Text("Restoring a backup will permanently replace all files currently in this Vault.", color = colors.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    VaultLockGuard.markFilePickerOpened()
                    restoreBackupLauncher.launch(arrayOf("*/*"))
                }) { Text("Choose Backup", color = colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) { Text("Cancel") }
            },
        )
    }
}
