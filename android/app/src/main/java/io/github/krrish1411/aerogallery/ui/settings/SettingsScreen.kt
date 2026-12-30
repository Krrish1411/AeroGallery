package io.github.krrish1411.aerogallery.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.BuildConfig
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.data.AeroUserSettings
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.components.SlidingSegmentedPill
import io.github.krrish1411.aerogallery.ui.theme.AccentPreset
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.ThemeMode
import io.github.krrish1411.aerogallery.ui.theme.tnum

/**
 * Organized 6-Section Settings Screen (DESIGN.md Section 6).
 */
@Composable
fun SettingsScreen(
    settings: AeroUserSettings,
    cacheUsageBytes: Long,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentPreset) -> Unit,
    onReducedMotionChange: (Boolean) -> Unit,
    onShowJxlBadgeChange: (Boolean) -> Unit,
    onCacheCapChange: (Int) -> Unit,
    onPurgeCache: () -> Unit,
    onShareJxlAsJpgChange: (Boolean) -> Unit,
    onStripExifChange: (Boolean) -> Unit,
    onShowNoMediaChange: (Boolean) -> Unit,
    onRecycleBinDaysChange: (Int) -> Unit,
    isVaultConfigured: Boolean = false,
    onOpenVault: () -> Unit = {},
    peopleInstalled: Boolean = false,
    peopleSizeBytes: Long = 0L,
    peopleBusy: Boolean = false,
    onInstallPeople: () -> Unit = {},
    onUninstallPeople: () -> Unit = {},
    onCheckUpdates: () -> Unit = {},
    onOpenDevNotice: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )

        SectionCard("1. Appearance & Motion") {
            Text("Theme", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            val modes = ThemeMode.entries
            SlidingSegmentedPill(
                options = modes.map { it.label },
                selectedIndex = modes.indexOf(settings.themeMode),
                onSelected = { onThemeModeChange(modes[it]) },
            )
            Spacer(Modifier.height(14.dp))
            Text("Accent Preset", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AccentPreset.entries.forEach { preset ->
                    val selected = preset == settings.accentPreset
                    val swatch = if (colors.isDark) preset.darkAccent else preset.lightAccent
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                            .background(if (selected) colors.bgSurfaceAlt else colors.bgSurface)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) swatch else colors.borderHairline,
                                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                            )
                            .clickable { onAccentChange(preset) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(swatch))
                        Spacer(Modifier.size(6.dp))
                        Text(preset.label, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ToggleRow("Reduced Motion", "Disable ambient drift and slide animations", settings.reducedMotion, onReducedMotionChange)
            ToggleRow("Show JXL Badge", "Minimal indicator on .jxl thumbnails", settings.showJxlBadge, onShowJxlBadgeChange)
        }

        SectionCard("2. Storage, Cache & Recycle Bin") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Hard Cache Cap: ${settings.cacheCapMb} MB",
                    style = MaterialTheme.typography.labelLarge.tnum(),
                    color = colors.textPrimary,
                )
                Text(
                    text = "Used: ${formatBytes(cacheUsageBytes)}",
                    style = MaterialTheme.typography.labelMedium.tnum(),
                    color = colors.textSecondary,
                )
            }
            Slider(
                value = settings.cacheCapMb.toFloat(),
                onValueChange = { onCacheCapChange(it.toInt()) },
                valueRange = 25f..500f,
                steps = 18,
            )
            Button(
                onClick = onPurgeCache,
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Text("1-Tap Purge Cache")
            }
            Spacer(Modifier.height(12.dp))
            val windows = listOf(15, 30, 60, 0)
            Text("Recycle Bin Auto-Purge", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Spacer(Modifier.height(6.dp))
            SlidingSegmentedPill(
                options = windows.map { if (it == 0) "Manual" else "${it}d" },
                selectedIndex = windows.indexOf(settings.recycleBinDays).let { if (it < 0) 1 else it },
                onSelected = { onRecycleBinDaysChange(windows[it]) },
            )
        }

        SectionCard("3. JPEG XL & Sharing Privacy") {
            ToggleRow("Share JXL as JPG", "Convert .jxl to compatible JPG by default", settings.shareJxlAsJpgDefault, onShareJxlAsJpgChange)
            ToggleRow("Strip EXIF & GPS", "Sanitize location and camera metadata on share", settings.stripExifOnShareDefault, onStripExifChange)
            ToggleRow("Show .nomedia Folders", "Include hidden folders inside Albums", settings.showNoMediaFolders, onShowNoMediaChange)
        }

        SectionCard("4. Privacy & Encrypted Vault") {
            VaultSettingsSection(
                isVaultConfigured = isVaultConfigured,
                onOpenVault = onOpenVault,
            )
        }

        SectionCard("5. Video Player & Optional Add-ons") {
            VideoAndPeopleSettingsSection(
                peopleInstalled = peopleInstalled,
                peopleSizeBytes = peopleSizeBytes,
                busy = peopleBusy,
                onInstallPeople = onInstallPeople,
                onUninstallPeople = onUninstallPeople,
            )
        }

        SectionCard("6. Updates, Notices & About") {
            Text(
                text = "Aero Gallery v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.titleMedium.tnum(),
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "100% offline · Zero analytics · Rust core: ${if (AeroRustBridge.isNativeCoreLoaded()) "native loaded" else "fallback mode"}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onCheckUpdates,
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Text("Check for Updates")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenDevNotice,
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
            ) {
                Text("Dev Notice")
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    val colors = Aero.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AeroTokens.RadiusCard))
            .background(colors.bgSurface)
            .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
            .padding(16.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.accent,
        )
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = Aero.colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Aero.colors.textSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
