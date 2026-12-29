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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import io.github.krrish1411.aerogallery.platform.BiometricStrongHelper
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.tnum

/**
 * Aero Vault Gate Screen (Phase 3 Task 3.4).
 * Zero key-tap animation lag on PIN pad, strict `BIOMETRIC_STRONG` trigger,
 * `FLAG_SECURE` enabled immediately.
 */
@Composable
fun VaultGateScreen(
    onBack: () -> Unit,
    onUnlockSuccess: (isDecoy: Boolean) -> Unit,
    onSubmitPin: (String) -> Boolean?,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val activity = context as? Activity
    var enteredPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            BiometricStrongHelper.clearPendingAuth()
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val digits = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Text("Aero Vault", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
        }

        Spacer(Modifier.height(24.dp))
        Text("Enter Vault PIN", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(maxOf(4, enteredPin.length)) { idx ->
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(if (idx < enteredPin.length) colors.accent else colors.borderHairline),
                )
            }
        }

        errorText?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = colors.danger)
        }

        Spacer(Modifier.weight(1f))

        Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            digits.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { digit ->
                        PinKeyButton(digit) {
                            errorText = null
                            if (enteredPin.length < 12) {
                                enteredPin += digit
                                val outcome = onSubmitPin(enteredPin)
                                if (outcome != null) {
                                    onUnlockSuccess(outcome)
                                    enteredPin = ""
                                }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        val fa = activity as? FragmentActivity ?: return@IconButton
                        if (!BiometricStrongHelper.canAuthenticateStrong(context)) {
                            errorText = "Strong biometrics unavailable — use Vault PIN"
                            return@IconButton
                        }
                        BiometricStrongHelper.authenticate(
                            activity = fa,
                            onSuccess = { onUnlockSuccess(false) },
                            onUseVaultPin = {},
                            onError = { msg -> errorText = msg },
                        )
                    },
                    modifier = Modifier.size(68.dp),
                ) {
                    Icon(Icons.Outlined.Fingerprint, contentDescription = "Biometric Unlock", tint = colors.accent, modifier = Modifier.size(32.dp))
                }
                PinKeyButton("0") {
                    errorText = null
                    if (enteredPin.length < 12) {
                        enteredPin += "0"
                        val outcome = onSubmitPin(enteredPin)
                        if (outcome != null) {
                            onUnlockSuccess(outcome)
                            enteredPin = ""
                        }
                    }
                }
                IconButton(
                    onClick = { if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1) },
                    modifier = Modifier.size(68.dp),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = "Delete", tint = colors.textPrimary)
                }
            }
        }
        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun PinKeyButton(label: String, onClick: () -> Unit) {
    val colors = Aero.colors
    Box(
        modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            .background(colors.bgSurface)
            .border(1.dp, colors.borderHairline, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium).tnum(),
            color = colors.textPrimary,
        )
    }
}
