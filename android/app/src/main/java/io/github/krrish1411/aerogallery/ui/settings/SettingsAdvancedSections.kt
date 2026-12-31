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
            "Vault Active · Encrypted storage · Hardware fingerprint"
        } else {
            "Vault Not Set Up"
        },
        style = MaterialTheme.typography.titleMedium,
        color = if (isVaultConfigured) colors.success else colors.textPrimary,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = "Auto-locks after 30s · Screenshots blocked · Memory-only previews.",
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
        text = "Hardware-Accelerated Video Player · Low memory usage",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
    )
    if (peopleInstalled) {
        Spacer(Modifier.height(12.dp))
        Text("On-Device People Clustering", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text("Installed (${formatBytes(peopleSizeBytes)}) · Vault excluded", style = MaterialTheme.typography.bodyMedium.tnum(), color = colors.textSecondary)
        Spacer(Modifier.height(10.dp))
        Button(
            enabled = !busy,
            onClick = onUninstallPeople,
            shape = RoundedCornerShape(AeroTokens.RadiusPill),
            colors = ButtonDefaults.buttonColors(containerColor = colors.danger, contentColor = colors.onAccent),
        ) { Text(if (busy) "Working..." else "Remove People Pack") }
    }
}
