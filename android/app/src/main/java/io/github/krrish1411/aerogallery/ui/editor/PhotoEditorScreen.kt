package io.github.krrish1411.aerogallery.ui.editor

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.ParsedMediaMetadata
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.RgbHistogram
import io.github.krrish1411.aerogallery.data.MediaItem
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
import io.github.krrish1411.aerogallery.ui.editor.tools.PerspectiveCropTool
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
    var showHistogram by rememberSaveable(item.id) { mutableStateOf(false) }
    var showOriginal by remember(item.id) { mutableStateOf(false) }
    var saving by remember(item.id) { mutableStateOf(false) }
    var category by rememberSaveable(item.id) { mutableStateOf(EditorCategory.FILTERS) }

    val undoStack = remember(item.id) { mutableStateListOf<EditState>() }
    val redoStack = remember(item.id) { mutableStateListOf<EditState>() }
    val markupItems = remember(item.id) { mutableStateListOf<MarkupItem>() }
    val privacyStrokes = remember(item.id) { mutableStateListOf<PrivacyStroke>() }
    var strokeRevision by remember(item.id) { mutableIntStateOf(0) }
    var unframedContentSize by remember(item.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var selectedCropAspect by rememberSaveable(item.id) { mutableStateOf(CropAspect.ORIGINAL) }
    val editStateSaver = remember { Saver<EditState, String>(save = { it.toJson() }, restore = { EditState.fromJson(it) ?: EditState() }) }
    var editState by rememberSaveable(item.id, stateSaver = editStateSaver) { mutableStateOf(EditState()) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showLabelDialog by remember { mutableStateOf(false) }
    var blurModeActive by rememberSaveable(item.id) { mutableStateOf(false) }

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
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.use { CubeLutParser.parseCube(it) } }.getOrNull()
                }
                if (parsed != null) {
                    pushUndoSnapshot(editState)
                    customCubeLut = parsed
                    onNotify("Applied LUT: ${parsed.title}")
                } else {
                    onNotify("Invalid .cube LUT file")
                }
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

    LaunchedEffect(editState, proxyBitmap, customCubeLut, metadata, showHistogram, markupItems.size, strokeRevision, selectedCropAspect) {
        val proxy = proxyBitmap ?: return@LaunchedEffect
        val lut = lutCatalog.firstOrNull { it.id == editState.activeLutId }
        val meta = metadata
        val activeMarkup = markupItems.toList()
        val activeStrokes = privacyStrokes.toList()
        delay(32L)
        withContext(Dispatchers.Default) {
            val rendered = AeroShaderPipeline.applyPreviewToBitmap(proxy, editState, lut, customCubeLut)
            val afterCrop = PerspectiveCropTool.cropToAspect(rendered, selectedCropAspect)
            if (afterCrop !== rendered && rendered !== proxy) rendered.recycle()
            unframedContentSize = afterCrop.width to afterCrop.height
            val afterPrivacy = if (activeStrokes.isNotEmpty()) {
                PrivacyBrushTool.applyStrokes(afterCrop, activeStrokes)
                    .also { if (it !== afterCrop && afterCrop !== proxy) afterCrop.recycle() }
            } else afterCrop
            val afterMarkup = if (activeMarkup.isNotEmpty()) {
                MarkupOverlayTool.renderMarkup(afterPrivacy, activeMarkup)
                    .also { if (it !== afterPrivacy && afterPrivacy !== proxy) afterPrivacy.recycle() }
            } else afterPrivacy
            val display = if (editState.frameEnabled && meta != null) {
                ExifFrameRenderer.renderFrame(afterMarkup, meta, editState.frameDarkTheme)
                    .also { if (it !== afterMarkup && afterMarkup !== proxy) afterMarkup.recycle() }
            } else afterMarkup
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
            IconButton(onClick = requestExit, modifier = Modifier.size(40.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (onPickAnotherPhoto != null) {
                    IconButton(onClick = onPickAnotherPhoto, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Change Photo", tint = Color.White)
                    }
                }
                IconButton(enabled = undoStack.isNotEmpty(), modifier = Modifier.size(40.dp), onClick = {
                    redoStack.add(editState)
                    editState = undoStack.removeAt(undoStack.lastIndex)
                }) { Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo", tint = if (undoStack.isNotEmpty()) Color.White else Color.Gray) }
                IconButton(enabled = redoStack.isNotEmpty(), modifier = Modifier.size(40.dp), onClick = {
                    undoStack.add(editState)
                    editState = redoStack.removeAt(redoStack.lastIndex)
                }) { Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo", tint = if (redoStack.isNotEmpty()) Color.White else Color.Gray) }
                IconButton(onClick = { showHistogram = !showHistogram }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.BarChart, contentDescription = "Histogram", tint = if (showHistogram) colors.accent else Color.White)
                }
                Button(
                    enabled = !saving,
                    shape = RoundedCornerShape(AeroTokens.RadiusPill),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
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
                    Text(if (saving) "Saving" else "Save", maxLines = 1)
                }
            }
        }

        EditorPreviewCanvas(
            itemId = item.id,
            displayName = item.displayName,
            proxyBitmap = proxyBitmap,
            previewBitmap = previewBitmap,
            blurModeActive = blurModeActive,
            showOriginal = showOriginal,
            showHistogram = showHistogram,
            histogram = histogram,
            privacyStrokes = privacyStrokes,
            frameEnabled = editState.frameEnabled && metadata != null,
            unframedContentSize = unframedContentSize,
            onStrokeMutated = { strokeRevision++ },
            onShowOriginalChange = { showOriginal = it },
            modifier = Modifier.weight(1f),
        )

        EditorControlsDock(
            category = category,
            state = editState,
            lutCatalog = lutCatalog,
            miniSource = miniSource,
            selectedCropAspect = selectedCropAspect,
            onCropAspectChange = { aspect -> selectedCropAspect = aspect },
            onAddPrivacyBlur = {
                blurModeActive = !blurModeActive
                onNotify(if (blurModeActive) "Drag on photo to blur areas" else "Privacy blur locked")
            },
            onAddMarkupLabel = { showLabelDialog = true },
            onClearOverlays = { markupItems.clear(); privacyStrokes.clear(); strokeRevision++; blurModeActive = false; onNotify("Overlays cleared") },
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
                markupItems.add(MarkupItem.TextLabel(txt, PointF(0f, 0f), android.graphics.Color.WHITE, 0f, xNorm = 0.08f, yNorm = 0.14f, fontScale = 0.045f))
            },
            onDismiss = { showLabelDialog = false },
        )
    }
}
