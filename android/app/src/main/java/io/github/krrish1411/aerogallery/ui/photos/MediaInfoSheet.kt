package io.github.krrish1411.aerogallery.ui.photos

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.ParsedMediaMetadata
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.RgbHistogram
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.components.SvgHistogramChart
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Super-Detailed Swipe-Up Info Sheet (Phase 1 Task 1.7).
 * Shows live RGB Histogram, Camera/Exposure strip, path copy, GPS maps link,
 * collapsible Raw Tags, and on-demand SHA-256 checksum.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaInfoSheet(
    item: MediaItem,
    onDismiss: () -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var metadata by remember(item.id) { mutableStateOf(ParsedMediaMetadata()) }
    var histogram by remember(item.id) { mutableStateOf<RgbHistogram?>(null) }
    var showRawTags by remember { mutableStateOf(false) }
    var sha256 by remember(item.id) { mutableStateOf<String?>(null) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(item.id) {
        withContext(Dispatchers.IO) {
            metadata = AeroRustBridge.parseExifMetadata(item.path)
            if (!item.isVideo) {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                val bmp = BitmapFactory.decodeFile(item.path, opts)
                if (bmp != null) {
                    histogram = AeroRustBridge.computeHistogram(bmp)
                    bmp.recycle()
                }
            }
        }
    }

    val mp = if (item.width > 0 && item.height > 0) {
        "%.1f MP".format((item.width.toLong() * item.height.toLong()) / 1_000_000.0)
    } else {
        null
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = AeroTokens.RadiusSheetTop, topEnd = AeroTokens.RadiusSheetTop),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            SvgHistogramChart(histogram = histogram)

            val exposureStrip = listOfNotNull(
                metadata.aperture,
                metadata.shutterSpeed,
                metadata.iso,
                metadata.focalLength,
            )
            if (exposureStrip.isNotEmpty() || metadata.cameraModel != null) {
                InfoCard {
                    metadata.cameraModel?.let {
                        Text(
                            text = listOfNotNull(metadata.cameraMake, it).joinToString(" "),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary,
                        )
                    }
                    if (exposureStrip.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = exposureStrip.joinToString("  ·  "),
                            style = MaterialTheme.typography.bodyMedium.tnum(),
                            color = colors.textSecondary,
                        )
                    }
                }
            }

            InfoCard {
                InfoRow("Size", "${formatBytes(item.sizeBytes)} (${item.sizeBytes} B)")
                if (item.width > 0 && item.height > 0) {
                    InfoRow("Resolution", "${item.width} x ${item.height}${mp?.let { " ($it)" } ?: ""}")
                }
                InfoRow("Format", if (item.isJxl) "JPEG XL (.jxl)" else item.mimeType.ifBlank { "Unknown" })
                metadata.colorSpace?.let { InfoRow("Color Space", it) }
                metadata.dateTaken?.let { InfoRow("Date Taken", it) }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = colors.borderHairline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.path,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        copyText(context, "Path", item.path)
                        copiedLabel = "Path copied"
                    }) {
                        Text("Copy")
                    }
                }
                copiedLabel?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = colors.success)
                }
            }

            if (metadata.gpsLat != null && metadata.gpsLon != null) {
                val coords = "%.6f, %.6f".format(metadata.gpsLat, metadata.gpsLon)
                InfoCard {
                    InfoRow("GPS", coords)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            copyText(context, "GPS", coords)
                            copiedLabel = "GPS copied"
                        }) { Text("Copy Coords") }
                        TextButton(onClick = {
                            val geo = Uri.parse("geo:${metadata.gpsLat},${metadata.gpsLon}?q=$coords")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, geo)) }
                        }) { Text("Open in Maps") }
                    }
                }
            }

            InfoCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (sha256 == null) {
                                scope.launch {
                                    sha256 = withContext(Dispatchers.IO) {
                                        runCatching { AeroRustBridge.computeSha256(File(item.path)) }.getOrNull()
                                    }
                                }
                            }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("SHA-256 Checksum", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Text(
                        text = if (sha256 == null) "Calculate" else "Ready",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                    )
                }
                sha256?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall.tnum(),
                        color = colors.textSecondary,
                    )
                }
            }

            if (metadata.rawTags.isNotEmpty()) {
                InfoCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showRawTags = !showRawTags },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "All Raw Tags (${metadata.rawTags.size})",
                            style = MaterialTheme.typography.labelLarge.tnum(),
                            color = colors.textPrimary,
                        )
                        Text(
                            text = if (showRawTags) "Hide" else "Expand",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accent,
                        )
                    }
                    if (showRawTags) {
                        Spacer(Modifier.height(8.dp))
                        metadata.rawTags.forEach { tag ->
                            InfoRow("${tag.group} · ${tag.key}", tag.value)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AeroTokens.RadiusCard))
            .background(Aero.colors.bgSurfaceAlt)
            .border(1.dp, Aero.colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
            .padding(14.dp),
    ) {
        content()
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Aero.colors.textSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium).tnum(),
            color = Aero.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cb?.setPrimaryClip(ClipData.newPlainText(label, text))
}
