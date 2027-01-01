package io.github.krrish1411.aerogallery.ui.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.exifinterface.media.ExifInterface
import io.github.krrish1411.aerogallery.ui.editor.engine.ExifBitmapLoader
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.krrish1411.aerogallery.data.FolderSummary
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.VirtualAlbumEntity
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.platform.ScopedMediaWriter
import io.github.krrish1411.aerogallery.ui.components.AeroProgressBanner
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun BatchJxlConverterScreen(
    media: List<MediaItem>,
    folders: List<FolderSummary> = emptyList(),
    virtualAlbums: List<VirtualAlbumEntity> = emptyList(),
    loadAlbumMediaIds: suspend (Long) -> Set<Long> = { emptySet() },
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
    onTrashOriginals: suspend (List<MediaItem>) -> Int = { 0 },
    onComplete: () -> Unit = {},
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val eligibleAll = remember(media) {
        media.filterNot { it.isVideo || it.isJxl || it.path.contains("/.avlt/") }.filter {
            val name = it.displayName.lowercase()
            it.mimeType.equals("image/jpeg", true) || it.mimeType.equals("image/png", true) ||
                name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png")
        }
    }

    var targetScope by remember { mutableStateOf(OptimizeScope.ALL) }
    var selectedBucketIds by remember { mutableStateOf(setOf<String>()) }
    var selectedAlbumIds by remember { mutableStateOf(setOf<Long>()) }
    var selectedAlbumMediaIds by remember { mutableStateOf(setOf<Long>()) }
    var dateFilter by remember { mutableStateOf(DateAgeFilter.ALL) }
    var manualSelectedIds by remember { mutableStateOf(setOf<Long>()) }
    var qualityPreset by remember { mutableStateOf(OptimizeQuality.BALANCED) }
    var moveOriginalsToBin by remember { mutableStateOf(false) }

    LaunchedEffect(selectedAlbumIds) {
        selectedAlbumMediaIds = if (selectedAlbumIds.isEmpty()) {
            emptySet()
        } else {
            withContext(Dispatchers.IO) {
                selectedAlbumIds.flatMapTo(mutableSetOf()) { loadAlbumMediaIds(it) }
            }
        }
    }

    val targets = remember(eligibleAll, targetScope, selectedBucketIds, selectedAlbumMediaIds, dateFilter, manualSelectedIds) {
        val nowSec = System.currentTimeMillis() / 1000L
        when (targetScope) {
            OptimizeScope.ALL -> eligibleAll
            OptimizeScope.FOLDERS -> eligibleAll.filter { selectedBucketIds.contains(it.bucketId) }
            OptimizeScope.ALBUMS -> eligibleAll.filter { selectedAlbumMediaIds.contains(it.id) }
            OptimizeScope.DATE -> if (dateFilter == DateAgeFilter.ALL) {
                eligibleAll
            } else {
                val cutoff = nowSec - dateFilter.olderThanDays * 86_400L
                eligibleAll.filter { it.dateAddedSec < cutoff }
            }
            OptimizeScope.MANUAL -> eligibleAll.filter { manualSelectedIds.contains(it.id) }
        }
    }

    val totalBytes = remember(targets) { targets.sumOf { it.sizeBytes } }
    val estimatedSaveBytes = (totalBytes * (1f - qualityPreset.quality / 115f)).toLong().coerceAtLeast(0L)

    var job by remember { mutableStateOf<Job?>(null) }
    var processing by remember { mutableStateOf(false) }
    var cancelled by remember { mutableStateOf(false) }
    var processedCount by remember { mutableIntStateOf(0) }
    var convertedCount by remember { mutableIntStateOf(0) }
    var savedBytesActual by remember { mutableLongStateOf(0L) }
    var currentFileName by remember { mutableStateOf("") }
    val cancelRun: () -> Unit = {
        job?.cancel(); processing = false; cancelled = true
        if (convertedCount > 0) onComplete()
        onNotify("Optimization cancelled")
    }
    BackHandler(enabled = processing) { cancelRun() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { if (processing) cancelRun(); onBack() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Text("Batch WebP Optimizer", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BatchJxlScopeControls(
                scope = targetScope,
                onScopeChange = { targetScope = it },
                folders = folders,
                selectedBucketIds = selectedBucketIds,
                onToggleBucket = { id -> selectedBucketIds = if (selectedBucketIds.contains(id)) selectedBucketIds - id else selectedBucketIds + id },
                virtualAlbums = virtualAlbums,
                selectedAlbumIds = selectedAlbumIds,
                onToggleAlbum = { id -> selectedAlbumIds = if (selectedAlbumIds.contains(id)) selectedAlbumIds - id else selectedAlbumIds + id },
                dateFilter = dateFilter,
                onDateFilterChange = { dateFilter = it },
                eligibleImages = eligibleAll,
                manualSelectedIds = manualSelectedIds,
                onToggleManual = { id -> manualSelectedIds = if (manualSelectedIds.contains(id)) manualSelectedIds - id else manualSelectedIds + id },
                onSelectAllManual = { manualSelectedIds = eligibleAll.map { it.id }.toSet() },
                onClearManual = { manualSelectedIds = emptySet() },
                quality = qualityPreset,
                onQualityChange = { qualityPreset = it },
                moveOriginalsToBin = moveOriginalsToBin,
                onMoveOriginalsChange = { moveOriginalsToBin = it },
                enabled = !processing,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.bgSurface)
                    .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                    .padding(14.dp),
            ) {
                Text("${targets.size} file(s) targeted · ${formatBytes(totalBytes)}", style = MaterialTheme.typography.titleMedium.tnum(), color = colors.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text("Estimated saving: ~${formatBytes(estimatedSaveBytes)}", style = MaterialTheme.typography.bodyMedium.tnum(), color = colors.success)
                Text("Photos above 4096px are scaled to 4096px before saving.", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            }

            if (processing || processedCount > 0) {
                val statusSub = if (moveOriginalsToBin) {
                    "$convertedCount saved · ${formatBytes(savedBytesActual)} freed · $currentFileName"
                } else {
                    "Created $convertedCount WebP copies (originals kept) · $currentFileName"
                }
                AeroProgressBanner(
                    title = when {
                        processing -> "Optimizing images"
                        cancelled -> "Optimization cancelled"
                        else -> "Optimization complete"
                    },
                    processed = processedCount,
                    total = targets.size.coerceAtLeast(1),
                    subtitle = statusSub,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    enabled = targets.isNotEmpty() && !processing,
                    onClick = {
                        val oldJob = job
                        processing = true
                        cancelled = false
                        processedCount = 0
                        convertedCount = 0
                        savedBytesActual = 0L
                        val batch = targets.toList()
                        val quality = qualityPreset.quality
                        val trashOrig = moveOriginalsToBin
                        job = scope.launch(Dispatchers.IO) {
                            oldJob?.cancelAndJoin()
                            var saved = 0L
                            var converted = 0
                            var failedCount = 0
                            val convertedOriginals = mutableListOf<MediaItem>()
                            try {
                            batch.forEachIndexed { idx, item ->
                                coroutineContext.ensureActive()
                                val src = File(item.path)
                                if (src.exists()) {
                                    try {
                                        val decoded = ExifBitmapLoader.decodeOrientedBitmap(src.absolutePath, maxDimension = 4096)
                                        val bmp = if (decoded != null && maxOf(decoded.width, decoded.height) > 4096) {
                                            val scale = 4096f / maxOf(decoded.width, decoded.height)
                                            val tw = (decoded.width * scale).toInt().coerceAtLeast(1)
                                            val th = (decoded.height * scale).toInt().coerceAtLeast(1)
                                            Bitmap.createScaledBitmap(decoded, tw, th, true).also { if (it !== decoded) decoded.recycle() }
                                        } else decoded
                                        if (bmp == null) {
                                            failedCount++
                                        } else {
                                            val outName = "${src.nameWithoutExtension}_aero_opt.webp"
                                            val tempOut = File.createTempFile("aero_opt_", ".webp", context.cacheDir)
                                            try {
                                                val format = if (quality >= 98) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
                                                tempOut.outputStream().use { stream -> bmp.compress(format, quality, stream) }
                                                bmp.recycle()
                                                runCatching {
                                                    val from = ExifInterface(src.absolutePath)
                                                    val to = ExifInterface(tempOut.absolutePath)
                                                    listOf(
                                                        ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
                                                        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
                                                        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
                                                    ).forEach { tag -> from.getAttribute(tag)?.let { to.setAttribute(tag, it) } }
                                                    to.saveAttributes()
                                                }
                                                val decBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                                BitmapFactory.decodeFile(tempOut.absolutePath, decBounds)
                                                val validOut = decBounds.outWidth > 0 && decBounds.outHeight > 0
                                                if (validOut && tempOut.exists() && tempOut.length() in 1 until src.length()) {
                                                    val uri = ScopedMediaWriter.insertImage(
                                                        context = context, displayName = outName, mimeType = "image/webp",
                                                    ) { out -> tempOut.inputStream().use { it.copyTo(out) } }
                                                    if (uri != null) {
                                                        saved += src.length() - tempOut.length()
                                                        converted++
                                                        if (trashOrig) convertedOriginals.add(item)
                                                    }
                                                }
                                            } finally {
                                                tempOut.delete()
                                            }
                                        }
                                    } catch (_: OutOfMemoryError) {
                                        failedCount++
                                    } catch (_: Exception) {
                                        failedCount++
                                    }
                                }
                                withContext(Dispatchers.Main) {
                                    processedCount = idx + 1
                                    convertedCount = converted
                                    savedBytesActual = saved
                                    currentFileName = item.displayName
                                }
                            }
                            coroutineContext.ensureActive()
                            val trashedCount = if (trashOrig && convertedOriginals.isNotEmpty()) {
                                onTrashOriginals(convertedOriginals)
                            } else 0
                            withContext(Dispatchers.Main) {
                                onComplete()
                                val base = if (trashOrig) {
                                    "Saved ${formatBytes(saved)} across $converted file(s) ($trashedCount original(s) trashed)"
                                } else {
                                    "Created $converted WebP copies (originals kept)"
                                }
                                onNotify(if (failedCount > 0) "$base ($failedCount skipped)" else base)
                            }
                            } finally {
                                withContext(Dispatchers.Main) { processing = false }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(AeroTokens.RadiusPill),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                ) {
                    Text(if (processing) "Optimizing..." else "Start (${targets.size})")
                }

                if (processing) {
                    OutlinedButton(
                        onClick = cancelRun,
                        modifier = Modifier.height(50.dp),
                        shape = RoundedCornerShape(AeroTokens.RadiusPill),
                    ) { Text("Cancel") }
                }
            }
        }
    }
}
