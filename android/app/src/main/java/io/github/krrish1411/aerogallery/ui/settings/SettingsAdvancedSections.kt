package io.github.krrish1411.aerogallery.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

@Composable
fun VaultSettingsSection(
    isVaultConfigured: Boolean,
    onOpenVault: () -> Unit,
) {
    val colors = Aero.colors
    Text(
        text = if (isVaultConfigured) {
            "Vault Active · XChaCha20-Poly1305 · BIOMETRIC_STRONG"
        } else {
            "Vault Not Set Up"
        },
        style = MaterialTheme.typography.titleMedium,
        color = if (isVaultConfigured) colors.success else colors.textPrimary,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = "30s background grace · FLAG_SECURE · RAM-only thumbnails · Auto-excluded from scans.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
    )
    Spacer(Modifier.height(10.dp))
    Button(
        onClick = onOpenVault,
        shape = RoundedCornerShape(AeroTokens.RadiusPill),
        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
    ) {
        Text(if (isVaultConfigured) "Open Vault" else "Set Up Vault")
    }
}

@Composable
fun VideoAndPeopleSettingsSection(
    peopleInstalled: Boolean,
    peopleSizeBytes: Long,
    busy: Boolean,
    onInstallPeople: () -> Unit,
    onUninstallPeople: () -> Unit,
) {
    val colors = Aero.colors
    Text(
        text = "Hardware Media3 + lazy stripped FFmpeg decoders · 0 MB idle RAM",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
    )
    Spacer(Modifier.height(12.dp))
    Text(
        text = "Optional People Pack",
        style = MaterialTheme.typography.labelLarge,
        color = colors.textPrimary,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = if (peopleInstalled) {
            "Installed (${formatBytes(peopleSizeBytes)}) · Scans while charging & idle (Vault excluded)"
        } else {
            "Not installed (~6.4 MB · 100% on-device DBSCAN)"
        },
        style = MaterialTheme.typography.bodyMedium.tnum(),
        color = colors.textSecondary,
    )
    Spacer(Modifier.height(10.dp))
    Button(
        enabled = !busy,
        onClick = if (peopleInstalled) onUninstallPeople else onInstallPeople,
        shape = RoundedCornerShape(AeroTokens.RadiusPill),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (peopleInstalled) colors.danger else colors.accent,
            contentColor = colors.onAccent,
        ),
    ) {
        Text(
            when {
                busy -> "Working..."
                peopleInstalled -> "Remove People Pack"
                else -> "Install People Pack"
            },
        )
    }
}
