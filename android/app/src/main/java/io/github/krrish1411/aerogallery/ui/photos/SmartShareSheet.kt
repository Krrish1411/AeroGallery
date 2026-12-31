package io.github.krrish1411.aerogallery.ui.photos

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.core.content.FileProvider
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.data.HardCacheManager
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Smart JPG/JXL Share Sheet with EXIF/GPS privacy stripper (Phase 1 Task 1.7).
 * Writes sanitized temp copies into `cacheDir/share_tmp/` and shares via FileProvider.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartShareSheet(
    items: List<MediaItem>,
    defaultShareJxlAsJpg: Boolean,
    defaultStripExif: Boolean,
    cacheManager: HardCacheManager,
    onShareError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasJxl = remember(items) { items.any { it.isJxl } }
    val hasVideo = remember(items) { items.any { it.isVideo } }

    var shareAsJpg by remember { mutableStateOf(defaultShareJxlAsJpg) }
    var stripExif by remember { mutableStateOf(defaultStripExif) }
    var working by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = AeroTokens.RadiusSheetTop, topEnd = AeroTokens.RadiusSheetTop),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = if (items.size == 1) "Share Media" else "Share ${items.size} Items",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(16.dp))

            if (hasJxl) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                        .background(colors.bgSurfaceAlt)
                        .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                        .padding(12.dp),
                ) {
                    Text(
                        text = "JPEG XL Format",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    FormatRadioRow("Share as JPG (Compatible)", shareAsJpg) { shareAsJpg = true }
                    FormatRadioRow("Share Original JXL", !shareAsJpg) { shareAsJpg = false }
                }
                Spacer(Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.bgSurfaceAlt)
                    .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Strip GPS & Camera Metadata",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "Removes location, lens & camera tags before sharing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                }
                Switch(checked = stripExif, onCheckedChange = { stripExif = it })
            }

            if (hasVideo && stripExif) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Videos are shared as-is (GPS/metadata stripping applies to photos only).",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.warning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AeroTokens.RadiusControl))
                        .background(colors.warning.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = {
                    if (working) return@Button
                    working = true
                    scope.launch {
                        launchShareIntent(
                            context = context,
                            items = items,
                            cacheManager = cacheManager,
                            shareAsJpg = shareAsJpg,
                            stripExif = stripExif,
                            onShareError = onShareError,
                        )
                        working = false
                        onDismiss()
                    }
                },
                enabled = !working && items.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text(
                    text = if (working) "Preparing..." else "Share Now",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun FormatRadioRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = Aero.colors.textPrimary,
        )
    }
}

private suspend fun launchShareIntent(
    context: Context,
    items: List<MediaItem>,
    cacheManager: HardCacheManager,
    shareAsJpg: Boolean,
    stripExif: Boolean,
    onShareError: (String) -> Unit,
) = withContext(Dispatchers.IO) {
    val tmpDir = cacheManager.getShareTempDir()
    val uris = ArrayList<android.net.Uri>(items.size)
    val mimeTypes = ArrayList<String>(items.size)
    val authority = "${context.packageName}.fileprovider"
    var failedSanitizeCount = 0

    for (item in items) {
        val extLower = File(item.path).extension.lowercase()
        val isAnimatedFormat = extLower == "gif" || extLower == "webp" ||
            item.mimeType.equals("image/gif", ignoreCase = true) ||
            item.mimeType.equals("image/webp", ignoreCase = true)
        val needsSanitize = !item.isVideo && !isAnimatedFormat && (stripExif || (item.isJxl && shareAsJpg))
        if (needsSanitize) {
            val source = File(item.path)
            val baseName = source.nameWithoutExtension.ifBlank { "aero_share_${item.id}" }
            val ext = when {
                item.isJxl && shareAsJpg -> "jpg"
                extLower == "png" -> "png"
                else -> "jpg"
            }
            val dest = File(tmpDir, "${item.id}_${System.currentTimeMillis()}_${baseName}.$ext")
            val ok = AeroRustBridge.stripExifToFile(source, dest)
            if (ok && dest.exists() && dest.length() > 0L) {
                uris.add(FileProvider.getUriForFile(context, authority, dest))
                mimeTypes.add(if (ext == "png") "image/png" else "image/jpeg")
            } else if (stripExif) {
                // Privacy invariant: NEVER fall back to unstripped original URI
                failedSanitizeCount++
            } else {
                uris.add(item.contentUri)
                mimeTypes.add(item.mimeType.ifBlank { "*/*" })
            }
        } else {
            uris.add(item.contentUri)
            mimeTypes.add(item.mimeType.ifBlank { "*/*" })
        }
    }

    withContext(Dispatchers.Main) {
        if (uris.isEmpty()) {
            onShareError("Could not strip metadata safely: share cancelled to protect privacy.")
            return@withContext
        }
        if (failedSanitizeCount > 0) {
            onShareError("Skipped $failedSanitizeCount item(s) whose metadata could not be stripped.")
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeTypes.firstOrNull().orEmpty().ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share with"))
        }
    }
}
