package io.github.krrish1411.aerogallery.ui.vault

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.background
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

private const val LOCKOUT_PREFS = "aero_vault_lockout"
private const val KEY_FAILED = "failed_attempts"
private const val KEY_LOCK_UNTIL_ELAPSED = "lockout_until_elapsed_ms"
private const val KEY_LOCK_DURATION_MS = "lockout_duration_ms"
private const val KEY_BOOT_COUNT = "boot_count"

private fun backoffMs(attempts: Int): Long = when {
    attempts >= 9 -> 900_000L // 15 min
    attempts >= 7 -> 300_000L // 5 min
    attempts >= 6 -> 60_000L  // 60 sec
    attempts >= 5 -> 15_000L  // 15 sec
    else -> 0L
}

private fun currentBootCount(context: Context): Int = runCatching {
    Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
}.getOrDefault(-1)

/**
 * Hardened Aero Vault Gate Screen.
 * - Monotonic `elapsedRealtime()` + `BOOT_COUNT` lockout (immune to wall-clock rollback).
 * - Recovery key dialog shares the exact same failure counter & lockout timer.
 * - `FLAG_SECURE` is managed centrally in [MainActivityOverlays].
 */
@Composable
fun VaultGateScreen(
    onBack: () -> Unit,
    onUnlockSuccess: (isDecoy: Boolean, masterKey: ByteArray) -> Unit,
    onSubmitSecret: suspend (String) -> Pair<Boolean, ByteArray>?,
    @Suppress("UNUSED_PARAMETER") expectedPinLength: Int = 0,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences(LOCKOUT_PREFS, Context.MODE_PRIVATE) }
    val bootCount = remember(context) { currentBootCount(context) }

    var enteredPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var failedAttempts by remember { mutableIntStateOf(prefs.getInt(KEY_FAILED, 0)) }
    var lockoutUntilElapsed by remember {
        val savedBoot = prefs.getInt(KEY_BOOT_COUNT, -1)
        val savedUntil = prefs.getLong(KEY_LOCK_UNTIL_ELAPSED, 0L)
        val savedDuration = prefs.getLong(KEY_LOCK_DURATION_MS, 0L)
        val resolved = if (savedDuration > 0L && (savedBoot != bootCount || savedUntil <= 0L)) {
            // Re-arm remaining lockout from elapsedRealtime after reboot / clock tamper.
            val rearmed = SystemClock.elapsedRealtime() + savedDuration
            prefs.edit().putInt(KEY_BOOT_COUNT, bootCount).putLong(KEY_LOCK_UNTIL_ELAPSED, rearmed).apply()
            rearmed
        } else {
            savedUntil
        }
        mutableLongStateOf(resolved)
    }
    val hasBioEnrolled = remember { BiometricStrongHelper.hasWrappedBiometricKey(context) }

    DisposableEffect(Unit) {
        onDispose { BiometricStrongHelper.clearPendingAuth() }
    }

    fun recordSuccess() {
        failedAttempts = 0
        lockoutUntilElapsed = 0L
        prefs.edit()
            .putInt(KEY_FAILED, 0)
            .putLong(KEY_LOCK_UNTIL_ELAPSED, 0L)
            .putLong(KEY_LOCK_DURATION_MS, 0L)
            .putInt(KEY_BOOT_COUNT, bootCount)
            .apply()
    }

    fun recordFailure(prefix: String) {
        failedAttempts += 1
        val delay = backoffMs(failedAttempts)
        val until = if (delay > 0L) SystemClock.elapsedRealtime() + delay else 0L
        lockoutUntilElapsed = until
        prefs.edit()
            .putInt(KEY_FAILED, failedAttempts)
            .putLong(KEY_LOCK_UNTIL_ELAPSED, until)
            .putLong(KEY_LOCK_DURATION_MS, delay)
            .putInt(KEY_BOOT_COUNT, bootCount)
            .apply()
        errorText = if (delay > 0L) "$prefix. Locked for ${delay / 1000L}s." else prefix
    }

    fun remainingLockoutSec(): Long {
        val remMs = lockoutUntilElapsed - SystemClock.elapsedRealtime()
        return if (remMs > 0L) ((remMs + 999L) / 1000L).coerceAtLeast(1L) else 0L
    }

    val trySecret: (String, Boolean) -> Unit = { secret, isRecovery ->
        val waitSec = remainingLockoutSec()
        if (waitSec > 0L) {
            errorText = "Too many attempts. Wait ${waitSec}s."
        } else if (!checking && secret.length >= 4) {
            checking = true
            scope.launch {
                val res = onSubmitSecret(secret)
                checking = false
                if (res != null) {
                    recordSuccess()
                    enteredPin = ""
                    onUnlockSuccess(res.first, res.second)
                } else {
                    recordFailure(if (isRecovery) "Invalid recovery key" else "Incorrect PIN")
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
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary) }
            Text("Aero Vault", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
        }

        Spacer(Modifier.height(24.dp))
        Text(if (checking) "Unlocking..." else "Enter Vault PIN", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(maxOf(6, enteredPin.length)) { idx ->
                Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(if (idx < enteredPin.length) colors.accent else colors.borderHairline))
            }
        }

        errorText?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = colors.danger)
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
                            if (!checking && enteredPin.length < 12) enteredPin += digit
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
                                errorText = "Biometric key invalidated. Unlock with PIN."
                                return@IconButton
                            }
                            BiometricStrongHelper.authenticate(
                                activity = fa,
                                cipher = decryptCipher,
                                onSuccess = { unlockedCipher ->
                                    val key = BiometricStrongHelper.unwrapBiometricKey(context, unlockedCipher)
                                    if (key != null) { recordSuccess(); onUnlockSuccess(false, key) }
                                    else errorText = "Biometric unwrap failed. Use PIN."
                                },
                                onUseVaultPin = {},
                                onError = { msg -> errorText = msg },
                            )
                        },
                        modifier = Modifier.size(68.dp),
                    ) { Icon(Icons.Outlined.Fingerprint, contentDescription = "Biometric Unlock", tint = colors.accent, modifier = Modifier.size(32.dp)) }
                } else {
                    IconButton(onClick = { if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1) }, modifier = Modifier.size(68.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = "Delete", tint = colors.textPrimary)
                    }
                }
                PinKeyButton("0") {
                    errorText = null
                    if (!checking && enteredPin.length < 12) enteredPin += "0"
                }
                Box(
                    modifier = Modifier.size(68.dp).clip(CircleShape)
                        .background(if (enteredPin.length >= 4) colors.accent else colors.bgSurfaceAlt)
                        .clickable(enabled = enteredPin.length >= 4 && !checking) { trySecret(enteredPin, false) },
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
                    label = { Text("Paste formatted recovery key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = recoveryInput.trim()
                    showRecoveryDialog = false
                    recoveryInput = ""
                    if (trimmed.length < 20 || trimmed.all { it.isDigit() }) {
                        errorText = "Enter a valid formatted recovery key (not a PIN)"
                    } else {
                        trySecret(trimmed, true)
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
        modifier = Modifier.size(72.dp).clip(CircleShape).background(colors.bgSurfaceAlt).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium).tnum(), color = colors.textPrimary)
    }
}
