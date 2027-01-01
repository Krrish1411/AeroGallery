package io.github.krrish1411.aerogallery.ui.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import io.github.krrish1411.aerogallery.AeroGalleryApp
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatDuration
import io.github.krrish1411.aerogallery.platform.ScopedMediaWriter
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Precision Cut Video Trim Sheet (Phase 4 Overhaul).
 * Live `%` progress bar via `ProgressHolder` + fixes `0:00` duration bug by
 * reading real duration via `MediaMetadataRetriever` and waiting for `scanFile` callback.
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun VideoTrimmerSheet(
    item: MediaItem,
    onDismiss: () -> Unit,
    onResult: (String) -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val maxMs = item.durationMs.coerceAtLeast(1000L).toFloat()

    var startFrac by rememberSaveable(item.id) { mutableFloatStateOf(0f) }
    var endFrac by rememberSaveable(item.id) { mutableFloatStateOf(1f) }
    val range = (startFrac * maxMs)..(endFrac * maxMs)
    var fastKeyframeMode by rememberSaveable(item.id) { mutableStateOf(false) }
    var muteAudio by rememberSaveable(item.id) { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var trimProgress by remember { mutableIntStateOf(0) }
    var activeTransformer by remember { mutableStateOf<Transformer?>(null) }
    var activeTempFile by remember { mutableStateOf<File?>(null) }
    val cancelled = remember(item.id) { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose {
            cancelled.set(true)
            runCatching { activeTransformer?.cancel() }
            activeTempFile?.delete()
        }
    }

    LaunchedEffect(exporting, activeTransformer) {
        val transformer = activeTransformer ?: return@LaunchedEffect
        val holder = ProgressHolder()
        while (exporting) {
            val state = transformer.getProgress(holder)
            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                trimProgress = holder.progress.coerceIn(0, 100)
            }
            delay(150L)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!exporting) onDismiss() },
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = AeroTokens.RadiusSheetTop, topEnd = AeroTokens.RadiusSheetTop),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Precision Cut Trim", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Start: ${formatDuration(range.start.toLong())}", style = MaterialTheme.typography.labelLarge.tnum(), color = colors.textPrimary)
                Text("End: ${formatDuration(range.endInclusive.toLong())}", style = MaterialTheme.typography.labelLarge.tnum(), color = colors.textPrimary)
            }

            RangeSlider(
                value = range,
                onValueChange = { if (!exporting) { startFrac = (it.start / maxMs).coerceIn(0f, 1f); endFrac = (it.endInclusive / maxMs).coerceIn(0f, 1f) } },
                valueRange = 0f..maxMs,
            )

            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.bgSurfaceAlt).border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fast Keyframe Cut", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                        Text("Off = frame-exact hardware re-encode (Precision Cut).", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    }
                    Switch(checked = fastKeyframeMode, onCheckedChange = { fastKeyframeMode = it }, enabled = !exporting)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Mute Audio Track", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Switch(checked = muteAudio, onCheckedChange = { muteAudio = it }, enabled = !exporting)
                }
            }

            if (exporting) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { (trimProgress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(AeroTokens.RadiusPill)),
                    )
                    Text("Trimming... $trimProgress%", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
                    OutlinedButton(
                        onClick = {
                            cancelled.set(true)
                            activeTransformer?.cancel()
                            activeTransformer = null
                            activeTempFile?.delete()
                            activeTempFile = null
                            exporting = false
                            onResult("Trim cancelled")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(AeroTokens.RadiusPill),
                    ) { Text("Cancel") }
                }
            }

            Spacer(Modifier.height(4.dp))

            Button(
                enabled = !exporting && (range.endInclusive - range.start >= 200f),
                onClick = {
                    exporting = true
                    trimProgress = 0
                    cancelled.set(false)
                    val app = context.applicationContext as AeroGalleryApp
                    val res = exportTrimmedVideo(
                        context = context,
                        appScope = app.appScope,
                        cancelled = cancelled,
                        sourcePath = item.path,
                        sourceUri = item.contentUri,
                        startMs = range.start.toLong(),
                        endMs = range.endInclusive.toLong(),
                        removeAudio = muteAudio,
                        fastKeyframeMode = fastKeyframeMode,
                        onDone = { msg ->
                            exporting = false
                            activeTransformer = null
                            activeTempFile = null
                            onResult(msg)
                            onDismiss()
                        },
                    )
                    activeTransformer = res.first
                    activeTempFile = res.second
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Text(if (exporting) "Trimming... $trimProgress%" else "Save Trimmed Copy")
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun exportTrimmedVideo(
    context: Context,
    appScope: kotlinx.coroutines.CoroutineScope,
    cancelled: AtomicBoolean,
    sourcePath: String,
    sourceUri: Uri,
    startMs: Long,
    endMs: Long,
    removeAudio: Boolean,
    fastKeyframeMode: Boolean,
    onDone: (String) -> Unit,
): Pair<Transformer, File> {
    val srcFile = File(sourcePath)
    val displayName = "${srcFile.nameWithoutExtension}_trim_${System.currentTimeMillis()}.mp4"
    val tempOut = File(context.cacheDir, displayName)

    val clipping = Media3Item.ClippingConfiguration.Builder()
        .setStartPositionMs(startMs.coerceAtLeast(0L))
        .setEndPositionMs(endMs.coerceAtLeast(startMs + 200L))
        .build()

    val mediaItem = Media3Item.Builder()
        .setUri(sourceUri)
        .setClippingConfiguration(clipping)
        .build()

    val edited = EditedMediaItem.Builder(mediaItem).setRemoveAudio(removeAudio).build()

    val builder = Transformer.Builder(context)
    if (!fastKeyframeMode) {
        builder.setVideoMimeType(MimeTypes.VIDEO_H264)
    }

    val transformer = builder
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                appScope.launch {
                    if (cancelled.get()) { tempOut.delete(); return@launch }
                    val realDurationMs = readVideoDurationMs(tempOut.absolutePath)
                    val savedUri = if (!cancelled.get()) ScopedMediaWriter.insertVideo(
                        context = context,
                        displayName = displayName,
                        mimeType = "video/mp4",
                        durationMs = realDurationMs,
                    ) { out -> tempOut.inputStream().use { it.copyTo(out) } } else null
                    tempOut.delete()
                    launch(Dispatchers.Main) {
                        if (cancelled.get()) return@launch
                        if (savedUri != null) {
                            onDone("Saved ${formatDuration(realDurationMs)} clip: $displayName")
                        } else {
                            onDone("Trim failed: could not save video to MediaStore")
                        }
                    }
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                tempOut.delete()
                if (!cancelled.get()) Handler(Looper.getMainLooper()).post { onDone("Could not trim this video format") }
            }
        })
        .build()

    runCatching { transformer.start(edited, tempOut.absolutePath) }
        .onFailure {
            tempOut.delete()
            if (!cancelled.get()) Handler(Looper.getMainLooper()).post { onDone("Could not trim this video format") }
        }

    return transformer to tempOut
}

private fun readVideoDurationMs(path: String): Long = runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(path)
        val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
        durStr?.toLongOrNull() ?: 0L
    } finally {
        runCatching { retriever.release() }
    }
}.getOrDefault(0L)
