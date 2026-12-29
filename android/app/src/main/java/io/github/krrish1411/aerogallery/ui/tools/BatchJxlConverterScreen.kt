package io.github.krrish1411.aerogallery.ui.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun BatchJxlConverterScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
    onComplete: () -> Unit = {},
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val jpegCandidates = remember(media) {
        media.filterNot { it.isVideo || it.isJxl || it.path.contains("/.avlt/") }
            .filter { it.mimeType.equals("image/jpeg", ignoreCase = true) || it.displayName.endsWith(".jpg", true) || it.displayName.endsWith(".jpeg", true) }
    }
    val totalBytes = remember(jpegCandidates) { jpegCandidates.sumOf { it.sizeBytes } }
    val estimatedSaveBytes = (totalBytes * 0.22).toLong()

    var processing by remember { mutableStateOf(false) }
    var processedCount by remember { mutableIntStateOf(0) }
    var convertedCount by remember { mutableIntStateOf(0) }
    var savedBytesActual by remember { mutableLongStateOf(0L) }

    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary) }
            Text("Batch Optimizer", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.bgSurface).border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard)).padding(16.dp),
            ) {
                Text("${jpegCandidates.size} JPEG files eligible", style = MaterialTheme.typography.titleMedium.tnum(), color = colors.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text("Current size: ${formatBytes(totalBytes)}", style = MaterialTheme.typography.bodyMedium.tnum(), color = colors.textSecondary)
                Text("Estimated saving (~22%): ${formatBytes(estimatedSaveBytes)}", style = MaterialTheme.typography.bodyMedium.tnum(), color = colors.success)
                if (processing || processedCount > 0) {
                    Spacer(Modifier.height(10.dp))
                    val ratio = if (jpegCandidates.isNotEmpty()) processedCount.toFloat() / jpegCandidates.size else 0f
                    LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(AeroTokens.RadiusPill)))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "$processedCount / ${jpegCandidates.size} scanned · $convertedCount saved (${formatBytes(savedBytesActual)})",
                        style = MaterialTheme.typography.labelMedium.tnum(),
                        color = colors.textPrimary,
                    )
                }
            }

            Button(
                enabled = jpegCandidates.isNotEmpty() && !processing,
                onClick = {
                    processing = true
                    processedCount = 0
                    convertedCount = 0
                    savedBytesActual = 0L
                    scope.launch(Dispatchers.IO) {
                        var saved = 0L
                        var converted = 0
                        jpegCandidates.forEachIndexed { idx, item ->
                            runCatching {
                                val src = File(item.path)
                                if (!src.exists()) return@runCatching
                                val bmp = BitmapFactory.decodeFile(src.absolutePath) ?: return@runCatching
                                val out = File(src.parentFile, "${src.nameWithoutExtension}_aero_opt.webp")
                                out.outputStream().use { stream ->
                                    bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, stream)
                                }
                                bmp.recycle()
                                if (out.exists() && out.length() < src.length()) {
                                    saved += src.length() - out.length()
                                    converted++
                                    MediaScannerConnection.scanFile(context, arrayOf(out.absolutePath), arrayOf("image/webp"), null)
                                } else {
                                    out.delete()
                                }
                            }
                            withContext(Dispatchers.Main) {
                                processedCount = idx + 1
                                convertedCount = converted
                                savedBytesActual = saved
                            }
                        }
                        withContext(Dispatchers.Main) {
                            processing = false
                            onComplete()
                            onNotify("Saved ${formatBytes(saved)} across $converted file(s)")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Text(if (processing) "Optimizing..." else "Start Batch Optimization")
            }
        }
    }
}
