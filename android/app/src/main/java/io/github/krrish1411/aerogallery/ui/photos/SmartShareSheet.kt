package io.github.krrish1411.aerogallery.ui.photos

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import java.util.UUID

/**
 * Smart JPG/JXL Share Sheet with EXIF/GPS privacy stripper.
 * Distinguishes static WebP (strips EXIF/XMP via clean re-encode) from animated GIF/WebP
 * (preserves animation and warns user), and uses opaque UUID temp filenames.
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
    val hasAnimated = remember(items) { items.any { !it.isVideo && isAnimatedWebpOrGif(context, it) } }

    var shareAsJpg by remember { mutableStateOf(defaultShareJxlAsJpg) }
    var stripExif by remember { mutableStateOf(defaultStripExif) }
    var working by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = AeroTokens.RadiusSheetTop, topEnd = AeroTokens.RadiusSheetTop),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp).padding(bottom = 24.dp),
        ) {
            Text(
                text = if (items.size == 1) "Share Media" else "Share ${items.size} Items",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(16.dp))

            if (hasJxl) {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AeroTokens.RadiusCard))
                        .background(colors.bgSurfaceAlt).border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard)).padding(12.dp),
                ) {
                    Text("JPEG XL Format", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    FormatRadioRow("Share as JPG (Compatible)", shareAsJpg) { shareAsJpg = true }
                    FormatRadioRow("Share Original JXL", !shareAsJpg) { shareAsJpg = false }
                }
                Spacer(Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.bgSurfaceAlt).border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Strip GPS & Camera Metadata", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Text("Removes location, lens & camera tags before sharing.", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
                Switch(checked = stripExif, onCheckedChange = { stripExif = it })
            }

            if (hasVideo && stripExif) {
                Spacer(Modifier.height(10.dp))
                ShareWarningBanner("Videos are shared as-is (GPS/metadata stripping applies to photos only).")
            }
            if (hasAnimated && stripExif) {
                Spacer(Modifier.height(8.dp))
                ShareWarningBanner("Animated GIF/WebP metadata is not stripped to preserve animation.")
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = {
                    if (working) return@Button
                    working = true
                    scope.launch {
                        launchShareIntent(context, items, cacheManager, shareAsJpg, stripExif, onShareError)
                        working = false
                        onDismiss()
                    }
                },
                enabled = !working && items.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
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
private fun ShareWarningBanner(text: String) {
    val colors = Aero.colors
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = colors.warning,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AeroTokens.RadiusControl))
            .background(colors.warning.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun FormatRadioRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().clickable { onSelect() }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = Aero.colors.textPrimary)
    }
}

private fun isAnimatedWebpOrGif(context: Context, item: MediaItem): Boolean {
    val ext = File(item.path).extension.lowercase()
    if (ext == "gif" || item.mimeType.equals("image/gif", ignoreCase = true)) return true
    if (ext != "webp" && !item.mimeType.equals("image/webp", ignoreCase = true)) return false
    return runCatching {
        context.contentResolver.openInputStream(item.contentUri)?.use { input ->
            val hdr = ByteArray(64)
            val n = input.read(hdr)
            if (n < 21) return@use false
            val isRiff = hdr[0] == 'R'.code.toByte() && hdr[1] == 'I'.code.toByte() &&
                hdr[2] == 'F'.code.toByte() && hdr[3] == 'F'.code.toByte()
            val isWebp = hdr[8] == 'W'.code.toByte() && hdr[9] == 'E'.code.toByte() &&
                hdr[10] == 'B'.code.toByte() && hdr[11] == 'P'.code.toByte()
            if (!isRiff || !isWebp) return@use false
            val isVp8x = hdr[12] == 'V'.code.toByte() && hdr[13] == 'P'.code.toByte() &&
                hdr[14] == '8'.code.toByte() && hdr[15] == 'X'.code.toByte()
            if (isVp8x && (hdr[20].toInt() and 0x02) != 0) return@use true
            String(hdr, 0, n, Charsets.US_ASCII).contains("ANIM")
        } ?: false
    }.getOrDefault(false)
}

private fun stripStaticWebpToFile(source: File, dest: File): Boolean = runCatching {
    val bmp = BitmapFactory.decodeFile(source.absolutePath) ?: return@runCatching false
    dest.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, 95, out) }
    bmp.recycle()
    dest.exists() && dest.length() > 0L
}.getOrDefault(false)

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
        val animated = !item.isVideo && isAnimatedWebpOrGif(context, item)
        val isStaticWebp = !item.isVideo && !animated &&
            (extLower == "webp" || item.mimeType.equals("image/webp", ignoreCase = true))
        val needsSanitize = !item.isVideo && !animated && (stripExif || (item.isJxl && shareAsJpg))
        if (needsSanitize) {
            val source = File(item.path)
            val ext = when {
                item.isJxl && shareAsJpg -> "jpg"
                isStaticWebp -> "webp"
                extLower == "png" -> "png"
                else -> "jpg"
            }
            val dest = File(tmpDir, "share_${UUID.randomUUID().toString().take(8)}.$ext")
            val ok = if (isStaticWebp) stripStaticWebpToFile(source, dest) else AeroRustBridge.stripExifToFile(source, dest)
            if (ok && dest.exists() && dest.length() > 0L) {
                uris.add(FileProvider.getUriForFile(context, authority, dest))
                mimeTypes.add(when (ext) { "png" -> "image/png"; "webp" -> "image/webp"; else -> "image/jpeg" })
            } else if (stripExif) {
                failedSanitizeCount++
            } else {
                uris.add(item.contentUri); mimeTypes.add(item.mimeType.ifBlank { "*/*" })
            }
        } else {
            uris.add(item.contentUri); mimeTypes.add(item.mimeType.ifBlank { "*/*" })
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
            val commonMime = when {
                mimeTypes.all { it.startsWith("image/") } -> "image/*"
                mimeTypes.all { it.startsWith("video/") } -> "video/*"
                else -> "*/*"
            }
            val clip = android.content.ClipData.newUri(context.contentResolver, "Shared Media", uris.first()).apply {
                for (i in 1 until uris.size) addItem(android.content.ClipData.Item(uris[i]))
            }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = commonMime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share with")) }
    }
}
