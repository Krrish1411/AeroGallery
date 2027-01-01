package io.github.krrish1411.aerogallery.ui.photos

import android.content.Intent
import android.graphics.BitmapFactory
import android.location.Geocoder
import android.net.Uri
import android.provider.MediaStore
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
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
import java.util.Locale

/**
 * Super-Detailed Swipe-Up Info Sheet (Phase 5 GPS & Reverse Geocoding Fix).
 * Uses `MediaStore.setRequireOriginal` fallback so Android 10–16 never redacts GPS.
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
    var resolvedLat by remember(item.id) { mutableStateOf<Double?>(null) }
    var resolvedLon by remember(item.id) { mutableStateOf<Double?>(null) }
    var placeName by remember(item.id) { mutableStateOf<String?>(null) }
    var lookingUpPlace by remember(item.id) { mutableStateOf(false) }
    var histogram by remember(item.id) { mutableStateOf<RgbHistogram?>(null) }
    var showRawTags by remember { mutableStateOf(false) }
    var sha256 by remember(item.id) { mutableStateOf<String?>(null) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(item.id) {
        withContext(Dispatchers.IO) {
            val parsed = AeroRustBridge.parseExifMetadata(item.path)
            var lat = parsed.gpsLat
            var lon = parsed.gpsLon
            if (lat == null || lon == null) {
                val origUri = runCatching { MediaStore.setRequireOriginal(item.contentUri) }.getOrDefault(item.contentUri)
                runCatching {
                    context.contentResolver.openInputStream(origUri)?.use { stream ->
                        val coords = ExifInterface(stream).latLong
                        if (coords != null) {
                            lat = coords[0]
                            lon = coords[1]
                        }
                    }
                }
            }
            metadata = parsed
            resolvedLat = lat
            resolvedLon = lon
            // Offline-first invariant: NEVER auto-call Geocoder on open.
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
    } else null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = AeroTokens.RadiusSheetTop, topEnd = AeroTokens.RadiusSheetTop),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(item.displayName, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            SvgHistogramChart(histogram = histogram)

            val exposureStrip = listOfNotNull(metadata.aperture, metadata.shutterSpeed, metadata.iso, metadata.focalLength)
            if (exposureStrip.isNotEmpty() || metadata.cameraModel != null) {
                InfoCard {
                    metadata.cameraModel?.let {
                        Text(listOfNotNull(metadata.cameraMake, it).joinToString(" "), style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    }
                    if (exposureStrip.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(exposureStrip.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium.tnum(), color = colors.textSecondary)
                    }
                }
            }

            val resolvedSize = if (item.sizeBytes > 0L) item.sizeBytes else runCatching { java.io.File(item.path).length() }.getOrDefault(0L)
            InfoCard {
                InfoRow("Size", "${formatBytes(resolvedSize)} ($resolvedSize B)")
                if (item.width > 0 && item.height > 0) InfoRow("Resolution", "${item.width} x ${item.height}${mp?.let { " ($it)" } ?: ""}")
                InfoRow("Format", if (item.isJxl) "JPEG XL (.jxl)" else item.mimeType.ifBlank { "Unknown" })
                metadata.colorSpace?.let { InfoRow("Color Space", it) }
                metadata.dateTaken?.let { InfoRow("Date Taken", it) }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = colors.borderHairline)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(item.path, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.weight(1f))
                    TextButton(onClick = { copyTextToClipboard(context, "Path", item.path); copiedLabel = "Path copied" }) { Text("Copy") }
                }
                copiedLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.success) }
            }

            val lat = resolvedLat
            val lon = resolvedLon
            InfoCard {
                if (lat != null && lon != null) {
                    val coords = "%.6f, %.6f".format(lat, lon)
                    placeName?.let { InfoRow("Location", it) }
                    InfoRow("GPS", coords)
                    if (placeName == null) {
                        TextButton(
                            enabled = !lookingUpPlace,
                            onClick = {
                                lookingUpPlace = true
                                scope.launch {
                                    placeName = withContext(Dispatchers.IO) {
                                        runCatching {
                                            @Suppress("DEPRECATION")
                                            val list = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)
                                            val addr = list?.firstOrNull()
                                            listOfNotNull(addr?.subLocality, addr?.locality, addr?.adminArea).joinToString(", ").ifBlank { "Place unavailable" }
                                        }.getOrDefault("Offline — could not resolve place")
                                    }
                                    lookingUpPlace = false
                                }
                            },
                        ) { Text(if (lookingUpPlace) "Looking up..." else "Look up place name (uses internet)") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { copyTextToClipboard(context, "GPS", coords); copiedLabel = "GPS copied" }) { Text("Copy Coords") }
                        TextButton(onClick = {
                            val geo = Uri.parse("geo:$lat,$lon?q=$coords")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, geo)) }
                        }) { Text("Open in Maps") }
                    }
                } else {
                    InfoRow("Location", "No GPS metadata in file")
                }
            }

            InfoCard {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (sha256 == null) {
                            scope.launch { sha256 = withContext(Dispatchers.IO) { runCatching { AeroRustBridge.computeSha256(File(item.path)) }.getOrNull() } }
                        }
                    },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("SHA-256 Checksum", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Text(if (sha256 == null) "Calculate" else "Ready", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                }
                sha256?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.labelSmall.tnum(), color = colors.textSecondary)
                }
            }

            if (metadata.rawTags.isNotEmpty()) {
                InfoCard {
                    Row(modifier = Modifier.fillMaxWidth().clickable { showRawTags = !showRawTags }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("All Raw Tags (${metadata.rawTags.size})", style = MaterialTheme.typography.labelLarge.tnum(), color = colors.textPrimary)
                        Text(if (showRawTags) "Hide" else "Expand", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                    }
                    if (showRawTags) {
                        Spacer(Modifier.height(8.dp))
                        metadata.rawTags.forEach { tag -> InfoRow("${tag.group} · ${tag.key}", tag.value) }
                    }
                }
            }
        }
    }
}
