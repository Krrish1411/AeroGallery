package io.github.krrish1411.aerogallery.ui.vault

import android.app.Activity
import android.view.WindowManager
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import java.security.SecureRandom

/**
 * First-time Encrypted Vault Setup (Phase 3 Task 3.4).
 * Masks all PIN entries, offers optional Decoy PIN, displays Crockford Base32
 * Offline Recovery Key once, and forces `FLAG_SECURE`.
 */
@Composable
fun VaultSetupScreen(
    onBack: () -> Unit,
    onSetupComplete: (pin: String, recoveryKey: String, decoyPin: String?) -> Unit,
) {
    val colors = Aero.colors
    val activity = LocalContext.current as? Activity

    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var decoyPin by remember { mutableStateOf("") }
    var savedKeyConfirmed by remember { mutableStateOf(false) }
    val recoveryKey = remember { generateLocalRecoveryKey() }

    val pinValid = pin.length >= 4 && pin == confirmPin
    val decoyValid = decoyPin.isEmpty() || (decoyPin.length >= 4 && decoyPin != pin)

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
            IconButton(onClick = onBack) {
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
            OutlinedTextField(
                value = pin,
                onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pin = it },
                label = { Text("Create Vault PIN (4-12 digits)") },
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
                label = { Text("Decoy PIN (optional, 4-12 digits)") },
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
                Text("Offline Recovery Key (Shown Once)", style = MaterialTheme.typography.labelLarge, color = colors.warning)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = recoveryKey,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold).tnum(),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = savedKeyConfirmed, onCheckedChange = { savedKeyConfirmed = it })
                    Text("I have saved this key offline", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                }
            }

            Button(
                enabled = pinValid && decoyValid && savedKeyConfirmed,
                onClick = { onSetupComplete(pin, recoveryKey, decoyPin.ifBlank { null }) },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Text("Create Encrypted Vault")
            }
        }
    }
}

private fun generateLocalRecoveryKey(): String {
    val alphabet = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    val rng = SecureRandom()
    val sb = StringBuilder(29)
    for (i in 0 until 24) {
        if (i > 0 && i % 4 == 0) sb.append('-')
        sb.append(alphabet[rng.nextInt(alphabet.length)])
    }
    return sb.toString()
}
