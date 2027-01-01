package io.github.krrish1411.aerogallery.ui.vault

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.github.krrish1411.aerogallery.bridge.VaultCryptoBridge
import io.github.krrish1411.aerogallery.data.VaultBackupManager
import io.github.krrish1411.aerogallery.platform.BiometricStrongHelper
import io.github.krrish1411.aerogallery.platform.VaultLockGuard
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.launch

/**
 * First-time Encrypted Vault Setup (Vault 2.0).
 * Generates 260-bit recovery key via Rust Core, masks all PIN entries,
 * offers optional Decoy PIN, and lets user enroll Fingerprint unlock (`bio.wrap`).
 */
@Composable
fun VaultSetupScreen(
    onBack: () -> Unit,
    onSetupComplete: (pin: String, recoveryKey: String, decoyPin: String?, onMasterKeyReady: ((ByteArray) -> Unit)?, onSetupFailed: (String) -> Unit) -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    var restoreMessage by remember { mutableStateOf<String?>(null) }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        VaultLockGuard.markFilePickerClosed()
        if (uri != null) {
            scope.launch {
                val ok = VaultBackupManager.restoreEncryptedBackup(context, uri)
                restoreMessage = if (ok) "Backup restored — go back and unlock with your PIN" else "Invalid .aerovault backup file"
            }
        }
    }

    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var decoyPin by remember { mutableStateOf("") }
    var savedKeyConfirmed by rememberSaveable { mutableStateOf(false) }
    var pendingBioPrompt by rememberSaveable { mutableStateOf(false) }
    var bioStatus by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    BackHandler(enabled = submitting) { /* ignore back while creating vault */ }

    val recoveryKey = rememberSaveable {
        runCatching { VaultCryptoBridge.generateVaultRecoveryKey() }.getOrDefault("")
    }
    val nativeReady = recoveryKey.isNotEmpty()
    val pinValid = pin.length >= 6 && pin == confirmPin
    val decoyValid = decoyPin.isEmpty() || (decoyPin.length >= 6 && decoyPin != pin)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = !submitting) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Text("Set Up Aero Vault", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Files inside Vault are encrypted with XChaCha20-Poly1305 and skipped by MediaStore, Duplicates, Smart Swipe, and Recycle Bin.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            Text(
                text = "Your Vault is stored privately on this phone only. Uninstalling AeroGallery or clearing app data permanently erases Vault files unless you export an encrypted backup.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.warning,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.warning.copy(alpha = 0.12f))
                    .border(1.dp, colors.warning.copy(alpha = 0.45f), RoundedCornerShape(AeroTokens.RadiusCard))
                    .padding(12.dp),
            )
            OutlinedButton(
                onClick = {
                    VaultLockGuard.markFilePickerOpened()
                    restoreLauncher.launch(arrayOf("*/*"))
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
            ) { Text("Restore Encrypted Backup (.aerovault)") }
            restoreMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary) }
            if (!nativeReady) {
                Text(
                    text = "Native Rust crypto library unavailable in this build. Vault setup is disabled to prevent insecure storage.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.danger,
                )
            }
            OutlinedTextField(
                value = pin,
                onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pin = it },
                label = { Text("Create Vault PIN (6-12 digits)") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = confirmPin,
                onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) confirmPin = it },
                label = { Text("Confirm Vault PIN") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = decoyPin,
                onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) decoyPin = it },
                label = { Text("Decoy PIN (optional, 6-12 digits)") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.warning.copy(alpha = 0.12f))
                    .border(1.dp, colors.warning.copy(alpha = 0.5f), RoundedCornerShape(AeroTokens.RadiusCard))
                    .padding(14.dp),
            ) {
                Text("260-bit Offline Recovery Key (Shown Once)", style = MaterialTheme.typography.labelLarge, color = colors.warning)
                Spacer(Modifier.height(6.dp))
                SelectionContainer {
                    Text(
                        text = recoveryKey.ifBlank { "Unavailable" },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold).tnum(),
                        color = colors.textPrimary,
                    )
                }
                if (recoveryKey.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = ClipData.newPlainText("Aero Vault Recovery Key", recoveryKey).apply {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    description.extras = PersistableBundle().apply {
                                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                    }
                                }
                            }
                            cb?.setPrimaryClip(clip)
                        },
                        shape = RoundedCornerShape(AeroTokens.RadiusPill),
                    ) { Text("Copy Recovery Key") }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = savedKeyConfirmed, onCheckedChange = { savedKeyConfirmed = it })
                    Text("I have saved this key offline", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                }
            }

            if (BiometricStrongHelper.canAuthenticateStrong(context)) {
                OutlinedButton(
                    onClick = { pendingBioPrompt = !pendingBioPrompt; bioStatus = if (pendingBioPrompt) "Fingerprint unlock will be enrolled after creation" else null },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(AeroTokens.RadiusPill),
                ) {
                    Icon(Icons.Outlined.Fingerprint, contentDescription = null)
                    Spacer(Modifier.height(0.dp))
                    Text(if (pendingBioPrompt) "  Fingerprint Unlock Enabled" else "  Enable Fingerprint Unlock")
                }
                bioStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.success) }
            }

            Button(
                enabled = !submitting && nativeReady && pinValid && decoyValid && savedKeyConfirmed,
                onClick = {
                    if (submitting) return@Button
                    submitting = true
                    val enrollCallback: ((ByteArray) -> Unit)? = if (pendingBioPrompt && activity is FragmentActivity) {
                        { masterKey ->
                            val encryptCipher = BiometricStrongHelper.getEncryptCipher(context)
                            if (encryptCipher == null) {
                                masterKey.fill(0)
                            } else {
                                BiometricStrongHelper.authenticate(
                                    activity = activity,
                                    cipher = encryptCipher,
                                    title = "Enable Fingerprint Unlock",
                                    subtitle = "Bind Vault key to your hardware keystore",
                                    onSuccess = { unlockedCipher ->
                                        BiometricStrongHelper.saveBiometricWrappedKey(context, unlockedCipher, masterKey)
                                        masterKey.fill(0)
                                    },
                                    onUseVaultPin = { masterKey.fill(0) },
                                    onError = { masterKey.fill(0) },
                                )
                            }
                        }
                    } else null
                    onSetupComplete(pin, recoveryKey, decoyPin.ifBlank { null }, enrollCallback) { err ->
                        submitting = false
                        restoreMessage = err
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Text(if (submitting) "Creating Vault..." else "Create Encrypted Vault")
            }
        }
    }
}
