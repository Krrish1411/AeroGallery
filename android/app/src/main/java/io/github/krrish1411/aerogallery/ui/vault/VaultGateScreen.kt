package io.github.krrish1411.aerogallery.ui.vault

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.github.krrish1411.aerogallery.platform.BiometricStrongHelper
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.launch

/**
 * Aero Vault Gate Screen (Vault 2.0).
 * Explicit Unlock/Check button (no Argon2id thrashing on every digit tap),
 * immediate error feedback with backoff after 5 attempts, and biometric enrollment check.
 */
@Composable
fun VaultGateScreen(
    onBack: () -> Unit,
    onUnlockSuccess: (isDecoy: Boolean, masterKey: ByteArray) -> Unit,
    onSubmitSecret: suspend (String) -> Pair<Boolean, ByteArray>?,
    expectedPinLength: Int = 0,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    var enteredPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var failedAttempts by remember { mutableIntStateOf(0) }
    var lockoutUntilMs by remember { mutableLongStateOf(0L) }
    val hasBioEnrolled = remember { BiometricStrongHelper.hasWrappedBiometricKey(context) }

    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            BiometricStrongHelper.clearPendingAuth()
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val trySecret: (String) -> Unit = { secret ->
        val now = System.currentTimeMillis()
        if (now < lockoutUntilMs) {
            val sec = ((lockoutUntilMs - now) / 1000L).coerceAtLeast(1L)
            errorText = "Too many attempts — wait ${sec}s"
        } else if (!checking && secret.length >= 4) {
            checking = true
            scope.launch {
                val res = onSubmitSecret(secret)
                checking = false
                if (res != null) {
                    failedAttempts = 0
                    enteredPin = ""
                    onUnlockSuccess(res.first, res.second)
                } else {
                    failedAttempts += 1
                    if (failedAttempts >= 5) {
                        lockoutUntilMs = System.currentTimeMillis() + 15_000L
                        errorText = "Incorrect PIN — locked for 15s"
                    } else {
                        errorText = "Incorrect PIN"
                    }
                    enteredPin = ""
                }
            }
        }
    }

    val digits = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))

    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary) }
            Text("Aero Vault", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
        }

        Spacer(Modifier.height(24.dp))
        Text(if (checking) "Unlocking..." else "Enter Vault PIN", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(maxOf(4, enteredPin.length)) { idx ->
                Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(if (idx < enteredPin.length) colors.accent else colors.borderHairline))
            }
        }

        errorText?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = colors.danger)
        }

        if (!hasBioEnrolled && BiometricStrongHelper.canAuthenticateStrong(context)) {
            Spacer(Modifier.height(8.dp))
            Text("Enable Fingerprint after PIN unlock", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }

        TextButton(onClick = { showRecoveryDialog = true }) {
            Text("Recover with Offline Key", color = colors.textSecondary)
        }

        Spacer(Modifier.weight(1f))

        Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            digits.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { digit ->
                        PinKeyButton(digit) {
                            errorText = null
                            if (!checking && enteredPin.length < 12) {
                                enteredPin += digit
                                if (expectedPinLength >= 4 && enteredPin.length == expectedPinLength) {
                                    trySecret(enteredPin)
                                }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hasBioEnrolled) {
                    IconButton(
                        onClick = {
                            val fa = activity as? FragmentActivity ?: return@IconButton
                            val decryptCipher = BiometricStrongHelper.getDecryptCipher(context)
                            if (decryptCipher == null) {
                                errorText = "Biometric key invalidated — unlock with PIN"
                                return@IconButton
                            }
                            BiometricStrongHelper.authenticate(
                                activity = fa,
                                cipher = decryptCipher,
                                onSuccess = { unlockedCipher ->
                                    val key = BiometricStrongHelper.unwrapBiometricKey(context, unlockedCipher)
                                    if (key != null) onUnlockSuccess(false, key) else errorText = "Biometric unwrap failed — use PIN"
                                },
                                onUseVaultPin = {},
                                onError = { msg -> errorText = msg },
                            )
                        },
                        modifier = Modifier.size(68.dp),
                    ) {
                        Icon(Icons.Outlined.Fingerprint, contentDescription = "Biometric Unlock", tint = colors.accent, modifier = Modifier.size(32.dp))
                    }
                } else {
                    IconButton(onClick = { if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1) }, modifier = Modifier.size(68.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = "Delete", tint = colors.textPrimary)
                    }
                }
                PinKeyButton("0") {
                    errorText = null
                    if (!checking && enteredPin.length < 12) {
                        enteredPin += "0"
                        if (expectedPinLength >= 4 && enteredPin.length == expectedPinLength) {
                            trySecret(enteredPin)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(if (enteredPin.length >= 4) colors.accent else colors.bgSurfaceAlt)
                        .clickable(enabled = enteredPin.length >= 4 && !checking) { trySecret(enteredPin) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = "Unlock",
                        tint = if (enteredPin.length >= 4) colors.onAccent else colors.textSecondary,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            if (hasBioEnrolled) {
                TextButton(onClick = { if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1) }) {
                    Text("Backspace", color = colors.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    if (showRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { showRecoveryDialog = false },
            containerColor = colors.bgSurface,
            modifier = Modifier.imePadding(),
            title = { Text("Offline Recovery Key", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = recoveryInput,
                    onValueChange = { recoveryInput = it },
                    label = { Text("Paste 52-char recovery key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = recoveryInput.trim()
                    showRecoveryDialog = false
                    scope.launch {
                        val res = onSubmitSecret(trimmed)
                        if (res != null) onUnlockSuccess(res.first, res.second) else errorText = "Invalid recovery key"
                    }
                }) { Text("Unlock") }
            },
            dismissButton = { TextButton(onClick = { showRecoveryDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PinKeyButton(label: String, onClick: () -> Unit) {
    val colors = Aero.colors
    Box(
        modifier = Modifier.size(68.dp).clip(CircleShape).background(colors.bgSurface)
            .border(1.dp, colors.borderHairline, CircleShape).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium).tnum(), color = colors.textPrimary)
    }
}
