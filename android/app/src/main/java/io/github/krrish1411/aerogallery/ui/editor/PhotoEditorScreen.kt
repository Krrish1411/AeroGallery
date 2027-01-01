package io.github.krrish1411.aerogallery.ui.editor

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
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
    var previewFrame by remember(item.id) { mutableStateOf<PreviewFrame?>(null) }
    var metadata by remember(item.id) { mutableStateOf<ParsedMediaMetadata?>(null) }
    var customCubeLut by remember(item.id) { mutableStateOf<CubeLutData?>(null) }
    var savedLutPath by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    var histogram by remember(item.id) { mutableStateOf<RgbHistogram?>(null) }
    var showHistogram by rememberSaveable(item.id) { mutableStateOf(false) }
    var showOriginal by remember(item.id) { mutableStateOf(false) }
    var saving by remember(item.id) { mutableStateOf(false) }
    var category by rememberSaveable(item.id) { mutableStateOf(EditorCategory.FILTERS) }

    var savedStrokesJson by rememberSaveable(item.id) { mutableStateOf("") }
    var savedMarkupJson by rememberSaveable(item.id) { mutableStateOf("") }
    val undoStack = remember(item.id) { mutableStateListOf<EditorHistorySnapshot>() }
    val redoStack = remember(item.id) { mutableStateListOf<EditorHistorySnapshot>() }
    val markupItems = remember(item.id) { mutableStateListOf<MarkupItem>().apply { addAll(decodeMarkupItems(savedMarkupJson)) } }
    val privacyStrokes = remember(item.id) { mutableStateListOf<PrivacyStroke>().apply { addAll(decodePrivacyStrokes(savedStrokesJson)) } }
    var strokeRevision by remember(item.id) { mutableIntStateOf(0) }
    var selectedCropAspect by rememberSaveable(item.id) { mutableStateOf(CropAspect.ORIGINAL) }
    val editStateSaver = remember { Saver<EditState, String>(save = { it.toJson() }, restore = { EditState.fromJson(it) ?: EditState() }) }
    var editState by rememberSaveable(item.id, stateSaver = editStateSaver) { mutableStateOf(EditState()) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var pendingDiscardAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showLabelDialog by remember { mutableStateOf(false) }
    var blurModeActive by rememberSaveable(item.id) { mutableStateOf(false) }

    val hasUnsavedEdits = undoStack.isNotEmpty() || markupItems.isNotEmpty() ||
        privacyStrokes.isNotEmpty() || selectedCropAspect != CropAspect.ORIGINAL ||
        editState != EditState() || customCubeLut != null
    val requestExit: () -> Unit = {
        if (hasUnsavedEdits) { pendingDiscardAction = onBack; showDiscardDialog = true } else onBack()
    }    BackHandler(enabled = saving) {}
    BackHandler(enabled = hasUnsavedEdits && !saving) { pendingDiscardAction = onBack; showDiscardDialog = true }

    val currentSnapshot: () -> EditorHistorySnapshot = {
        EditorHistorySnapshot(editState, selectedCropAspect, customCubeLut, privacyStrokes.toList(), markupItems.toList())
    }
    val applySnapshot: (EditorHistorySnapshot) -> Unit = { s ->
        editState = s.editState; selectedCropAspect = s.cropAspect; customCubeLut = s.customCubeLut
        privacyStrokes.clear(); privacyStrokes.addAll(s.privacyStrokes)
        markupItems.clear(); markupItems.addAll(s.markupItems)
        savedStrokesJson = encodePrivacyStrokes(privacyStrokes); savedMarkupJson = encodeMarkupItems(markupItems)
        strokeRevision++
    }
    val pushUndoSnapshot: (EditorHistorySnapshot) -> Unit = { snapshot ->
        while (undoStack.size >= 30) undoStack.removeAt(0)
        undoStack.add(snapshot); redoStack.clear()
    }

    LaunchedEffect(Unit) {
        lutCatalog = withContext(Dispatchers.IO) { CubeLutParser.loadCatalog(context) }
    }

    LaunchedEffect(savedLutPath) {
        if (savedLutPath != null && customCubeLut == null) {
            customCubeLut = withContext(Dispatchers.IO) { EditorGeometryHelpers.loadCachedCubeLut(savedLutPath) }
        }
    }

    val cubePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) { EditorGeometryHelpers.importAndCacheCubeLut(context, uri, item.id) }
                if (res != null) {
                    pushUndoSnapshot(currentSnapshot())
                    savedLutPath = res.first; customCubeLut = res.second
                    onNotify("Applied LUT: ${res.second.title}")
                } else onNotify("Invalid .cube LUT file")
            }
        }
    }

    LaunchedEffect(item.id) {
        withContext(Dispatchers.IO) {
            metadata = AeroRustBridge.parseExifMetadata(item.path)
            val proxy = ExifBitmapLoader.decodeOrientedBitmap(item.path, maxDimension = 1440) ?: return@withContext
            proxyBitmap = proxy
            miniSource = createSquareMiniCrop(proxy, 120)
            previewFrame = PreviewFrame(proxy, proxy.width, proxy.height, isFramed = false)
            histogram = AeroRustBridge.computeHistogram(proxy)
        }
    }

    DisposableEffect(item.id) {
        onDispose {
            previewFrame = null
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
            val contentW = afterCrop.width
            val contentH = afterCrop.height
            val afterPrivacy = if (activeStrokes.isNotEmpty()) {
                PrivacyBrushTool.applyStrokes(afterCrop, activeStrokes)
                    .also { if (it !== afterCrop && afterCrop !== proxy) afterCrop.recycle() }
            } else afterCrop
            val afterMarkup = if (activeMarkup.isNotEmpty()) {
                MarkupOverlayTool.renderMarkup(afterPrivacy, activeMarkup)
                    .also { if (it !== afterPrivacy && afterPrivacy !== proxy) afterPrivacy.recycle() }
            } else afterPrivacy
            val isFramed = editState.frameEnabled && meta != null
            val display = if (isFramed) {
                ExifFrameRenderer.renderFrame(afterMarkup, meta!!, editState.frameDarkTheme)
                    .also { if (it !== afterMarkup && afterMarkup !== proxy) afterMarkup.recycle() }
            } else afterMarkup
            previewFrame = PreviewFrame(display, contentW, contentH, isFramed)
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
                    IconButton(onClick = {
                        if (hasUnsavedEdits) { pendingDiscardAction = onPickAnotherPhoto; showDiscardDialog = true } else onPickAnotherPhoto()
                    }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Change Photo", tint = Color.White)
                    }
                }
                IconButton(enabled = undoStack.isNotEmpty(), modifier = Modifier.size(40.dp), onClick = {
                    redoStack.add(currentSnapshot())
                    applySnapshot(undoStack.removeAt(undoStack.lastIndex))
                }) { Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo", tint = if (undoStack.isNotEmpty()) Color.White else Color.Gray) }
                IconButton(enabled = redoStack.isNotEmpty(), modifier = Modifier.size(40.dp), onClick = {
                    undoStack.add(currentSnapshot())
                    applySnapshot(redoStack.removeAt(redoStack.lastIndex))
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
            itemId = item.id, displayName = item.displayName, proxyBitmap = proxyBitmap,
            previewBitmap = previewFrame?.bitmap, blurModeActive = blurModeActive,
            showOriginal = showOriginal, showHistogram = showHistogram, histogram = histogram,
            privacyStrokes = privacyStrokes, frameEnabled = previewFrame?.isFramed == true,
            unframedContentSize = previewFrame?.let { it.contentWidth to it.contentHeight },
            onStrokeMutated = { strokeRevision++ },
            onStrokeStart = { pushUndoSnapshot(currentSnapshot()) },
            onStrokeEnd = { savedStrokesJson = encodePrivacyStrokes(privacyStrokes) },
            onShowOriginalChange = { showOriginal = it }, modifier = Modifier.weight(1f),
        )

        EditorControlsDock(
            category = category,
            state = editState,
            lutCatalog = lutCatalog,
            miniSource = miniSource,
            selectedCropAspect = selectedCropAspect,
            blurModeActive = blurModeActive,
            onCropAspectChange = { aspect ->
                if (aspect != selectedCropAspect) {
                    pushUndoSnapshot(currentSnapshot())
                    selectedCropAspect = aspect
                    if (aspect != CropAspect.ORIGINAL && (privacyStrokes.isNotEmpty() || markupItems.isNotEmpty())) {
                        privacyStrokes.clear(); markupItems.clear(); savedStrokesJson = ""; savedMarkupJson = ""; strokeRevision++
                    }
                }
            },
            onAddPrivacyBlur = {
                blurModeActive = !blurModeActive
                onNotify(if (blurModeActive) "Drag on photo to blur areas" else "Privacy blur locked")
            },
            onAddMarkupLabel = { showLabelDialog = true },
            onClearOverlays = {
                if (markupItems.isNotEmpty() || privacyStrokes.isNotEmpty()) pushUndoSnapshot(currentSnapshot())
                markupItems.clear(); privacyStrokes.clear()
                savedMarkupJson = ""; savedStrokesJson = ""
                strokeRevision++; blurModeActive = false; onNotify("Overlays cleared")
            },
            onCategoryChange = { category = it },
            onStatePreviewChange = { next ->
                val mapFn: ((Float, Float) -> Pair<Float, Float>)? = when {
                    next.rotationDegrees != editState.rotationDegrees -> EditorGeometryHelpers::rotateCw90
                    next.flipHorizontal != editState.flipHorizontal -> EditorGeometryHelpers::flipHorizontal
                    next.flipVertical != editState.flipVertical -> EditorGeometryHelpers::flipVertical
                    else -> null
                }
                if (mapFn != null && (privacyStrokes.isNotEmpty() || markupItems.isNotEmpty())) {
                    pushUndoSnapshot(currentSnapshot())
                    val s = EditorGeometryHelpers.transformStrokes(privacyStrokes, mapFn); privacyStrokes.clear(); privacyStrokes.addAll(s)
                    val m = EditorGeometryHelpers.transformMarkups(markupItems, mapFn); markupItems.clear(); markupItems.addAll(m)
                    savedStrokesJson = encodePrivacyStrokes(privacyStrokes); savedMarkupJson = encodeMarkupItems(markupItems); strokeRevision++
                }
                editState = next
            },
            onStateCommit = { snapshot -> pushUndoSnapshot(currentSnapshot().copy(editState = snapshot)) },
            onImportCubeClick = { cubePicker.launch(arrayOf("*/*")) },
            onCopyRecipe = { EditRecipeClipboard.copy(context, editState); onNotify("Edit recipe copied") },
            onPasteRecipe = {
                val pasted = EditRecipeClipboard.paste(context)
                if (pasted != null) {
                    pushUndoSnapshot(currentSnapshot())
                    editState = pasted
                    onNotify("Edit recipe applied")
                } else {
                    onNotify("No edit recipe in clipboard")
                }
            },
        )
    }

    if (showDiscardDialog) {
        DiscardEditsDialog(
            onDiscard = {
                val action = pendingDiscardAction ?: onBack
                pendingDiscardAction = null
                showDiscardDialog = false
                action()
            },
            onDismiss = { pendingDiscardAction = null; showDiscardDialog = false },
        )
    }
    if (showLabelDialog) {
        AddLabelDialog(
            onAdd = { txt ->
                pushUndoSnapshot(currentSnapshot())
                markupItems.add(MarkupItem.TextLabel(txt, PointF(0f, 0f), android.graphics.Color.WHITE, 0f, xNorm = 0.08f, yNorm = 0.14f, fontScale = 0.045f))
                savedMarkupJson = encodeMarkupItems(markupItems)
            },
            onDismiss = { showLabelDialog = false },
        )
    }
}
