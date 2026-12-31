package io.github.krrish1411.aerogallery.ui.editor

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import io.github.krrish1411.aerogallery.ui.editor.engine.ExifBitmapLoader
import io.github.krrish1411.aerogallery.ui.editor.engine.LutPreset
import io.github.krrish1411.aerogallery.ui.editor.engine.TiledFullResExporter
import io.github.krrish1411.aerogallery.ui.editor.tools.CropAspect
import io.github.krrish1411.aerogallery.ui.editor.tools.EditRecipeClipboard
import io.github.krrish1411.aerogallery.ui.editor.tools.ExifFrameRenderer
import io.github.krrish1411.aerogallery.ui.editor.tools.MarkupItem
import io.github.krrish1411.aerogallery.ui.editor.tools.MarkupOverlayTool
import io.github.krrish1411.aerogallery.ui.editor.tools.NormalizedBrushPoint
import io.github.krrish1411.aerogallery.ui.editor.tools.PerspectiveCropTool
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyBrushMode
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyBrushTool
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyStroke
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Aero Way Pro GPU Photo Editor (Phase 4 Overhaul).
 * Real shader/pixel effects, off-main-thread LUT loading, debounced preview rendering,
 * proper pre-drag Undo snapshots, and wired Crop/Markup/PrivacyBrush tools.
 */
@Composable
fun PhotoEditorScreen(
    item: MediaItem,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    onNotify: (String) -> Unit,
    onPickAnotherPhoto: (() -> Unit)? = null,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var lutCatalog by remember { mutableStateOf<List<LutPreset>>(emptyList()) }
    var proxyBitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var miniSource by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var metadata by remember(item.id) { mutableStateOf<ParsedMediaMetadata?>(null) }
    var customCubeLut by remember(item.id) { mutableStateOf<CubeLutData?>(null) }
    var histogram by remember(item.id) { mutableStateOf<RgbHistogram?>(null) }
    var showHistogram by remember(item.id) { mutableStateOf(false) }
    var showOriginal by remember(item.id) { mutableStateOf(false) }
    var saving by remember(item.id) { mutableStateOf(false) }
    var category by remember(item.id) { mutableStateOf(EditorCategory.FILTERS) }

    val undoStack = remember(item.id) { mutableStateListOf<EditState>() }
    val redoStack = remember(item.id) { mutableStateListOf<EditState>() }
    val markupItems = remember(item.id) { mutableStateListOf<MarkupItem>() }
    val privacyStrokes = remember(item.id) { mutableStateListOf<PrivacyStroke>() }
    var selectedCropAspect by remember(item.id) { mutableStateOf(CropAspect.ORIGINAL) }
    var editState by remember(item.id) { mutableStateOf(EditState()) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showLabelDialog by remember { mutableStateOf(false) }
    var blurModeActive by remember { mutableStateOf(false) }

    val hasUnsavedEdits = undoStack.isNotEmpty() || markupItems.isNotEmpty() ||
        privacyStrokes.isNotEmpty() || selectedCropAspect != CropAspect.ORIGINAL
    val requestExit: () -> Unit = { if (hasUnsavedEdits) showDiscardDialog = true else onBack() }
    BackHandler(enabled = hasUnsavedEdits) { showDiscardDialog = true }

    val pushUndoSnapshot: (EditState) -> Unit = { snapshot ->
        while (undoStack.size >= 30) undoStack.removeAt(0)
        undoStack.add(snapshot)
        redoStack.clear()
    }

    LaunchedEffect(Unit) {
        lutCatalog = withContext(Dispatchers.IO) { CubeLutParser.loadCatalog(context) }
    }

    val cubePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val parsed = runCatching {
                context.contentResolver.openInputStream(uri)?.use { CubeLutParser.parseCube(it) }
            }.getOrNull()
            if (parsed != null) {
                pushUndoSnapshot(editState)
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
            val proxy = ExifBitmapLoader.decodeOrientedBitmap(item.path, maxDimension = 1440) ?: return@withContext
            proxyBitmap = proxy
            miniSource = createSquareMiniCrop(proxy, 120)
            previewBitmap = proxy
            histogram = AeroRustBridge.computeHistogram(proxy)
        }
    }

    DisposableEffect(item.id) {
        onDispose {
            previewBitmap = null
            proxyBitmap = null
            miniSource = null
        }
    }

    LaunchedEffect(editState, proxyBitmap, customCubeLut, metadata, showHistogram, markupItems.size, privacyStrokes.size, selectedCropAspect) {
        val proxy = proxyBitmap ?: return@LaunchedEffect
        val lut = lutCatalog.firstOrNull { it.id == editState.activeLutId }
        val meta = metadata
        val activeMarkup = markupItems.toList()
        val activeStrokes = privacyStrokes.toList()
        delay(32L)
        withContext(Dispatchers.Default) {
            val rendered = AeroShaderPipeline.applyPreviewToBitmap(proxy, editState, lut, customCubeLut)
            val afterPrivacy = if (activeStrokes.isNotEmpty()) {
                val blurred = PrivacyBrushTool.applyStrokes(rendered, activeStrokes)
                if (blurred !== rendered && rendered !== proxy) rendered.recycle()
                blurred
            } else rendered
            val afterMarkup = if (activeMarkup.isNotEmpty()) {
                val marked = MarkupOverlayTool.renderMarkup(afterPrivacy, activeMarkup)
                if (marked !== afterPrivacy && afterPrivacy !== proxy) afterPrivacy.recycle()
                marked
            } else afterPrivacy
            val afterCrop = PerspectiveCropTool.cropToAspect(afterMarkup, selectedCropAspect)
            if (afterCrop !== afterMarkup && afterMarkup !== proxy) afterMarkup.recycle()
            val display = if (editState.frameEnabled && meta != null) {
                ExifFrameRenderer.renderFrame(afterCrop, meta, editState.frameDarkTheme)
                    .also { if (it !== afterCrop && afterCrop !== proxy) afterCrop.recycle() }
            } else afterCrop
            previewBitmap = display
            if (showHistogram) histogram = AeroRustBridge.computeHistogram(display)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(AeroTokens.ViewerCanvas).statusBarsPadding().navigationBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = requestExit) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onPickAnotherPhoto != null) {
                    IconButton(onClick = onPickAnotherPhoto) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Change Photo", tint = Color.White)
                    }
                }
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
                                markupItems = markupItems.toList(),
                                privacyStrokes = privacyStrokes.toList(),
                                cropAspect = selectedCropAspect,
                            )
                            saving = false
                            if (saved != null) onSaved("Saved copy: ${saved.name}") else onNotify("Export failed")
                        }
                    },
                ) {
                    val exportDim = remember(item.width, item.height) {
                        if (item.width > 0 && item.height > 0) {
                            val s = minOf(1f, 4096f / maxOf(item.width, item.height))
                            " (${(item.width * s).toInt()}×${(item.height * s).toInt()})"
                        } else ""
                    }
                    Text(if (saving) "Saving..." else "Save$exportDim")
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(item.id, blurModeActive) {
                    if (blurModeActive) {
                        detectDragGestures { change, _ ->
                            val cx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val cy = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            privacyStrokes.add(PrivacyStroke(PrivacyBrushMode.PIXELATE, 0.08f, listOf(NormalizedBrushPoint(cx, cy))))
                            change.consume()
                        }
                    } else {
                        detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
                    }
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
            miniSource = miniSource,
            selectedCropAspect = selectedCropAspect,
            onCropAspectChange = { aspect -> selectedCropAspect = aspect },
            onAddPrivacyBlur = {
                blurModeActive = !blurModeActive
                if (blurModeActive) {
                    privacyStrokes.add(PrivacyStroke(PrivacyBrushMode.PIXELATE, 0.12f, listOf(NormalizedBrushPoint(0.5f, 0.5f))))
                    onNotify("Drag on photo to blur areas")
                } else {
                    onNotify("Privacy blur locked")
                }
            },
            onAddMarkupLabel = { showLabelDialog = true },
            onClearOverlays = { markupItems.clear(); privacyStrokes.clear(); blurModeActive = false; onNotify("Overlays cleared") },
            onCategoryChange = { category = it },
            onStatePreviewChange = { editState = it },
            onStateCommit = { snapshot -> pushUndoSnapshot(snapshot) },
            onImportCubeClick = { cubePicker.launch(arrayOf("*/*")) },
            onCopyRecipe = { EditRecipeClipboard.copy(context, editState); onNotify("Edit recipe copied") },
            onPasteRecipe = {
                val pasted = EditRecipeClipboard.paste(context)
                if (pasted != null) {
                    pushUndoSnapshot(editState)
                    editState = pasted
                    onNotify("Edit recipe applied")
                } else {
                    onNotify("No edit recipe in clipboard")
                }
            },
        )
    }

    if (showDiscardDialog) {
        DiscardEditsDialog(onDiscard = { showDiscardDialog = false; onBack() }, onDismiss = { showDiscardDialog = false })
    }
    if (showLabelDialog) {
        AddLabelDialog(
            onAdd = { txt ->
                proxyBitmap?.let { bmp ->
                    markupItems.add(MarkupItem.TextLabel(txt, PointF(bmp.width * 0.1f, bmp.height * 0.14f), android.graphics.Color.WHITE, 64f))
                }
            },
            onDismiss = { showLabelDialog = false },
        )
    }
}
