package io.github.krrish1411.aerogallery.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.editor.engine.EditState
import io.github.krrish1411.aerogallery.ui.editor.engine.EditorCategory
import io.github.krrish1411.aerogallery.ui.editor.engine.HslColor
import io.github.krrish1411.aerogallery.ui.editor.engine.LutPreset
import io.github.krrish1411.aerogallery.ui.editor.tools.CropAspect
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlin.math.abs

private enum class AdjustTool(val label: String, val range: ClosedFloatingPointRange<Float>) {
    EXPOSURE("Exposure", -2f..2f),
    CONTRAST("Contrast", -1f..1f),
    HIGHLIGHTS("Highlights", -1f..1f),
    SHADOWS("Shadows", -1f..1f),
    SATURATION("Saturation", -1f..1f),
    WARMTH("Warmth", -1f..1f),
    SHARPEN("Sharpen", 0f..1f),
    VIGNETTE("Vignette", 0f..1f),
}

@Composable
fun EditorControlsDock(
    category: EditorCategory,
    state: EditState,
    lutCatalog: List<LutPreset>,
    miniSource: Bitmap?,
    selectedCropAspect: CropAspect = CropAspect.ORIGINAL,
    blurModeActive: Boolean = false,
    onCropAspectChange: (CropAspect) -> Unit = {},
    onAddPrivacyBlur: () -> Unit = {},
    onAddMarkupLabel: () -> Unit = {},
    onClearOverlays: () -> Unit = {},
    onCategoryChange: (EditorCategory) -> Unit,
    onStatePreviewChange: (EditState) -> Unit,
    onStateCommit: (EditState) -> Unit,
    onImportCubeClick: () -> Unit,
    onCopyRecipe: () -> Unit,
    onPasteRecipe: () -> Unit,
) {
    val colors = Aero.colors
    var selectedHslIdx by remember { mutableIntStateOf(0) }
    var selectedLutCategory by remember { mutableStateOf("All") }
    var selectedAdjust by remember { mutableStateOf(AdjustTool.EXPOSURE) }
    var dragStartSnapshot by remember { mutableStateOf<EditState?>(null) }

    val beginOrContinueDrag: (EditState) -> Unit = { next ->
        if (dragStartSnapshot == null) dragStartSnapshot = state
        onStatePreviewChange(next)
    }
    val finishDrag: () -> Unit = {
        dragStartSnapshot?.let { onStateCommit(it) }
        dragStartSnapshot = null
    }

    val lutCategories = remember(lutCatalog) {
        listOf("All") + lutCatalog.map { it.category }.filter { it != "All" }.distinct()
    }
    val filteredLuts = remember(lutCatalog, selectedLutCategory) {
        if (selectedLutCategory == "All") lutCatalog else lutCatalog.filter { it.category == selectedLutCategory || it.id == "none" }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.bgSurface)
            .padding(top = 8.dp, bottom = 12.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(166.dp)) {
            when (category) {
                EditorCategory.FILTERS -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (state.activeLutId != "none") {
                            DetentSlider("Intensity", state.lutIntensity, 0f..1f, 1f, finishDrag) {
                                beginOrContinueDrag(state.copy(lutIntensity = it))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            lutCategories.forEach { catName ->
                                val active = selectedLutCategory == catName
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                                        .background(if (active) colors.accent else colors.bgSurfaceAlt)
                                        .clickable { selectedLutCategory = catName }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(catName, style = MaterialTheme.typography.labelSmall, color = if (active) colors.onAccent else colors.textSecondary)
                                }
                            }
                        }
                        EditorPresetStrip(
                            miniSource = miniSource,
                            luts = filteredLuts,
                            activeLutId = state.activeLutId,
                            onSelectLut = { lut -> onStateCommit(state); onStatePreviewChange(state.copy(activeLutId = lut.id)) },
                            onImportCubeClick = onImportCubeClick,
                        )
                    }
                }

                EditorCategory.LIGHT, EditorCategory.COLOR, EditorCategory.CURVES -> {
                    val value = when (selectedAdjust) {
                        AdjustTool.EXPOSURE -> state.exposure
                        AdjustTool.CONTRAST -> state.contrast
                        AdjustTool.HIGHLIGHTS -> state.highlights
                        AdjustTool.SHADOWS -> state.shadows
                        AdjustTool.SATURATION -> state.saturation
                        AdjustTool.WARMTH -> state.temperature
                        AdjustTool.SHARPEN -> state.sharpen
                        AdjustTool.VIGNETTE -> state.vignette
                    }
                    fun updateTool(v: Float) = when (selectedAdjust) {
                        AdjustTool.EXPOSURE -> state.copy(exposure = v)
                        AdjustTool.CONTRAST -> state.copy(contrast = v)
                        AdjustTool.HIGHLIGHTS -> state.copy(highlights = v)
                        AdjustTool.SHADOWS -> state.copy(shadows = v)
                        AdjustTool.SATURATION -> state.copy(saturation = v)
                        AdjustTool.WARMTH -> state.copy(temperature = v)
                        AdjustTool.SHARPEN -> state.copy(sharpen = v)
                        AdjustTool.VIGNETTE -> state.copy(vignette = v)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DetentSlider(
                            selectedAdjust.label, value, selectedAdjust.range, 0f, finishDrag,
                            showReset = value != 0f,
                            onReset = { onStateCommit(state); onStatePreviewChange(updateTool(0f)) },
                        ) { beginOrContinueDrag(updateTool(it)) }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AdjustTool.entries.forEach { tool ->
                                val active = selectedAdjust == tool
                                val modified = when (tool) {
                                    AdjustTool.EXPOSURE -> state.exposure != 0f
                                    AdjustTool.CONTRAST -> state.contrast != 0f
                                    AdjustTool.HIGHLIGHTS -> state.highlights != 0f
                                    AdjustTool.SHADOWS -> state.shadows != 0f
                                    AdjustTool.SATURATION -> state.saturation != 0f
                                    AdjustTool.WARMTH -> state.temperature != 0f
                                    AdjustTool.SHARPEN -> state.sharpen != 0f
                                    AdjustTool.VIGNETTE -> state.vignette != 0f
                                }
                                Column(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(RoundedCornerShape(AeroTokens.RadiusControl))
                                        .background(if (active) colors.accent else colors.bgSurfaceAlt)
                                        .clickable { selectedAdjust = tool }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(tool.label, style = MaterialTheme.typography.labelMedium, color = if (active) colors.onAccent else colors.textPrimary)
                                    if (modified) {
                                        Spacer(Modifier.height(3.dp))
                                        Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(if (active) colors.onAccent else colors.accent))
                                    }
                                }
                            }
                        }
                    }
                }

                EditorCategory.HSL -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HslColor.entries.forEachIndexed { idx, band ->
                            val active = idx == selectedHslIdx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                                    .background(if (active) colors.accent else colors.bgSurfaceAlt)
                                    .clickable { selectedHslIdx = idx }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) { Text(band.label, style = MaterialTheme.typography.labelSmall, color = if (active) colors.onAccent else colors.textSecondary) }
                        }
                    }
                    val currentBand = state.hslBands[selectedHslIdx]
                    DetentSlider("Sat (${HslColor.entries[selectedHslIdx].label})", currentBand.saturation, -1f..1f, 0f, finishDrag) { newVal ->
                        val updated = state.hslBands.toMutableList()
                        updated[selectedHslIdx] = currentBand.copy(saturation = newVal)
                        beginOrContinueDrag(state.copy(hslBands = updated))
                    }
                }

                EditorCategory.TOOLS -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToolActionChip("Rot -90°", { onStateCommit(state); onStatePreviewChange(state.copy(rotationDegrees = (state.rotationDegrees + 270f) % 360f)) }, Modifier.weight(1f))
                        ToolActionChip("Rot +90°", { onStateCommit(state); onStatePreviewChange(state.copy(rotationDegrees = (state.rotationDegrees + 90f) % 360f)) }, Modifier.weight(1f))
                        ToolActionChip("Flip H", { onStateCommit(state); onStatePreviewChange(state.copy(flipHorizontal = !state.flipHorizontal)) }, Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CropAspect.entries.forEach { aspect ->
                            val active = aspect == selectedCropAspect
                            ToolActionChip(aspect.label, { onCropAspectChange(aspect) }, Modifier, selected = active)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ToolActionChip("Blur", onAddPrivacyBlur, Modifier.weight(1f), selected = blurModeActive)
                        ToolActionChip("Label", onAddMarkupLabel, Modifier.weight(1f))
                        ToolActionChip("Clear", onClearOverlays, Modifier.weight(1f))
                        ToolActionChip("Copy", onCopyRecipe, Modifier.weight(1f))
                        ToolActionChip("Paste", onPasteRecipe, Modifier.weight(1f))
                    }
                }

                EditorCategory.FRAME -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("EXIF Gallery Frame", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                        Switch(checked = state.frameEnabled, onCheckedChange = { onStateCommit(state); onStatePreviewChange(state.copy(frameEnabled = it)) })
                    }
                    if (state.frameEnabled) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Dark Frame Theme", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            Switch(checked = state.frameDarkTheme, onCheckedChange = { onStateCommit(state); onStatePreviewChange(state.copy(frameDarkTheme = it)) })
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(EditorCategory.FILTERS, EditorCategory.LIGHT, EditorCategory.HSL, EditorCategory.TOOLS, EditorCategory.FRAME).forEach { cat ->
                val selected = cat == category
                val label = if (cat == EditorCategory.LIGHT) "Adjust" else cat.label
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                        .background(if (selected) colors.bgSurfaceAlt else colors.bgSurface)
                        .clickable { onCategoryChange(cat) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), color = if (selected) colors.accent else colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun DetentSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    detent: Float,
    onCommit: () -> Unit,
    showReset: Boolean = false,
    onReset: (() -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Aero.colors.textSecondary)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("%.2f".format(value), style = MaterialTheme.typography.labelMedium.tnum(), color = Aero.colors.textPrimary)
                if (showReset) {
                    TextButton(onClick = { onReset?.invoke() ?: run { onCommit(); onChange(detent) } }) {
                        Text("Reset", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Slider(
            value = value,
            onValueChange = { raw ->
                val snapped = if (abs(raw - detent) < 0.04f) {
                    if (abs(value - detent) >= 0.04f) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    detent
                } else raw
                onChange(snapped)
            },
            onValueChangeFinished = { onCommit() },
            valueRange = range,
        )
    }
}

@Composable
private fun ToolActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val colors = Aero.colors
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
            .background(if (selected) colors.accent else colors.bgSurfaceAlt)
            .border(1.dp, if (selected) colors.accent else colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusPill))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) colors.onAccent else colors.textPrimary) }
}
