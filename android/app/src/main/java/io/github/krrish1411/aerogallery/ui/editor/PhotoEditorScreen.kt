package io.github.krrish1411.aerogallery.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.ParsedMediaMetadata
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.RgbHistogram
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.components.SvgHistogramChart
import io.github.krrish1411.aerogallery.ui.editor.engine.AeroShaderPipeline
import io.github.krrish1411.aerogallery.ui.editor.engine.CubeLutData
import io.github.krrish1411.aerogallery.ui.editor.engine.CubeLutParser
import io.github.krrish1411.aerogallery.ui.editor.engine.EditState
import io.github.krrish1411.aerogallery.ui.editor.engine.EditorCategory
import io.github.krrish1411.aerogallery.ui.editor.engine.TiledFullResExporter
import io.github.krrish1411.aerogallery.ui.editor.tools.EditRecipeClipboard
import io.github.krrish1411.aerogallery.ui.editor.tools.ExifFrameRenderer
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Aero Way Pro GPU Photo Editor (Phase 2 Task 2.2).
 * Supports all 108 LUTs, custom `.cube` LUTs, rotation/flip, live EXIF frame preview,
 * capped undo/redo (30 entries), and OOM-safe export.
 */
@Composable
fun PhotoEditorScreen(
    item: MediaItem,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    onNotify: (String) -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val lutCatalog = remember { CubeLutParser.loadCatalog(context) }
    var proxyBitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var metadata by remember(item.id) { mutableStateOf<ParsedMediaMetadata?>(null) }
    var customCubeLut by remember(item.id) { mutableStateOf<CubeLutData?>(null) }
    var histogram by remember(item.id) { mutableStateOf<RgbHistogram?>(null) }
    var showHistogram by remember { mutableStateOf(false) }
    var showOriginal by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf(EditorCategory.FILTERS) }

    val undoStack = remember { mutableStateListOf<EditState>() }
    val redoStack = remember { mutableStateListOf<EditState>() }
    var editState by remember { mutableStateOf(EditState()) }

    val pushUndoSnapshot: () -> Unit = {
        while (undoStack.size >= 30) undoStack.removeAt(0)
        undoStack.add(editState)
        redoStack.clear()
    }

    val cubePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val parsed = runCatching {
                context.contentResolver.openInputStream(uri)?.use { CubeLutParser.parseCube(it) }
            }.getOrNull()
            if (parsed != null) {
                pushUndoSnapshot()
                customCubeLut = parsed
                onNotify("Applied LUT: ${parsed.title}")
            } else {
                onNotify("Invalid .cube LUT file")
            }
        }
    }

    LaunchedEffect(item.id) {
        withContext(Dispatchers.IO) {
            metadata = AeroRustBridge.parseExifMetadata(item.path)
            val raw = BitmapFactory.decodeFile(item.path) ?: return@withContext
            val proxy = AeroShaderPipeline.createProxyBitmap(raw)
            if (proxy !== raw) raw.recycle()
            proxyBitmap = proxy
            previewBitmap = proxy
            histogram = AeroRustBridge.computeHistogram(proxy)
        }
    }

    LaunchedEffect(editState, proxyBitmap, customCubeLut, metadata, showHistogram) {
        val proxy = proxyBitmap ?: return@LaunchedEffect
        val lut = lutCatalog.firstOrNull { it.id == editState.activeLutId }
        val meta = metadata
        withContext(Dispatchers.Default) {
            val rendered = AeroShaderPipeline.applyPreviewToBitmap(proxy, editState, lut, customCubeLut)
            val display = if (editState.frameEnabled && meta != null) {
                val framed = ExifFrameRenderer.renderFrame(rendered, meta, editState.frameDarkTheme)
                if (framed !== rendered) rendered.recycle()
                framed
            } else {
                rendered
            }
            previewBitmap = display
            if (showHistogram) histogram = AeroRustBridge.computeHistogram(display)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AeroTokens.ViewerCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = undoStack.isNotEmpty(), onClick = {
                    redoStack.add(editState)
                    editState = undoStack.removeAt(undoStack.lastIndex)
                }) { Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo", tint = if (undoStack.isNotEmpty()) Color.White else Color.Gray) }
                IconButton(enabled = redoStack.isNotEmpty(), onClick = {
                    undoStack.add(editState)
                    editState = redoStack.removeAt(redoStack.lastIndex)
                }) { Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo", tint = if (redoStack.isNotEmpty()) Color.White else Color.Gray) }
                IconButton(onClick = { showHistogram = !showHistogram }) {
                    Icon(Icons.Outlined.BarChart, contentDescription = "Histogram", tint = if (showHistogram) colors.accent else Color.White)
                }
                Button(
                    enabled = !saving,
                    shape = RoundedCornerShape(AeroTokens.RadiusPill),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    onClick = {
                        saving = true
                        scope.launch {
                            val lut = lutCatalog.firstOrNull { it.id == editState.activeLutId }
                            val saved = TiledFullResExporter.exportCopy(
                                context = context,
                                sourceFile = File(item.path),
                                state = editState,
                                lutPreset = lut,
                                customCube = customCubeLut,
                                metadata = metadata,
                                overwriteOriginal = false,
                            )
                            saving = false
                            if (saved != null) onSaved("Saved copy: ${saved.name}") else onNotify("Export failed")
                        }
                    },
                ) { Text(if (saving) "Saving..." else "Save Copy") }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
                },
            contentAlignment = Alignment.Center,
        ) {
            val displayBmp = if (showOriginal) proxyBitmap else previewBitmap
            if (displayBmp != null) {
                Image(bitmap = displayBmp.asImageBitmap(), contentDescription = item.displayName, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            if (showOriginal) {
                Box(
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                        .clip(RoundedCornerShape(AeroTokens.RadiusPill)).background(Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) { Text("BEFORE", style = MaterialTheme.typography.labelSmall, color = Color.White) }
            }
            if (showHistogram) {
                SvgHistogramChart(histogram = histogram, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp))
            }
        }

        EditorControlsDock(
            category = category,
            state = editState,
            lutCatalog = lutCatalog,
            onCategoryChange = { category = it },
            onStatePreviewChange = { editState = it },
            onStateCommit = pushUndoSnapshot,
            onImportCubeClick = { cubePicker.launch(arrayOf("*/*")) },
            onCopyRecipe = { EditRecipeClipboard.copy(context, editState); onNotify("Edit recipe copied") },
            onPasteRecipe = {
                val pasted = EditRecipeClipboard.paste(context)
                if (pasted != null) {
                    pushUndoSnapshot()
                    editState = pasted
                    onNotify("Edit recipe applied")
                } else {
                    onNotify("No edit recipe in clipboard")
                }
            },
        )
    }
}
