package io.github.krrish1411.aerogallery.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.RgbHistogram
import io.github.krrish1411.aerogallery.ui.components.SvgHistogramChart
import io.github.krrish1411.aerogallery.ui.editor.engine.EditorCoordinateMapper
import io.github.krrish1411.aerogallery.ui.editor.tools.ExifFrameRenderer
import io.github.krrish1411.aerogallery.ui.editor.tools.NormalizedBrushPoint
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyBrushMode
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyStroke
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens

@Composable
internal fun EditorPreviewCanvas(
    itemId: Long,
    displayName: String,
    proxyBitmap: Bitmap?,
    previewBitmap: Bitmap?,
    blurModeActive: Boolean,
    showOriginal: Boolean,
    showHistogram: Boolean,
    histogram: RgbHistogram?,
    privacyStrokes: SnapshotStateList<PrivacyStroke>,
    frameEnabled: Boolean,
    unframedContentSize: Pair<Int, Int>?,
    onStrokeMutated: () -> Unit,
    onStrokeStart: () -> Unit = {},
    onStrokeEnd: () -> Unit = {},
    onShowOriginalChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(itemId, blurModeActive, previewBitmap?.width, previewBitmap?.height, frameEnabled, unframedContentSize) {
                if (blurModeActive) {
                    var activePoints: MutableList<NormalizedBrushPoint>? = null
                    var activeIdx = -1
                    detectDragGestures(
                        onDragStart = { start ->
                            val bmp = previewBitmap ?: return@detectDragGestures
                            val fitted = EditorCoordinateMapper.computeFittedImageRect(
                                size.width.toFloat(), size.height.toFloat(), bmp.width, bmp.height,
                            )
                            val targetRect = if (frameEnabled && unframedContentSize != null) {
                                val (cw, ch) = unframedContentSize
                                val (sidePad, _) = ExifFrameRenderer.computeFramePadding(cw, ch)
                                EditorCoordinateMapper.computeInnerImageRect(fitted, cw, ch, bmp.width, bmp.height, sidePad)
                            } else fitted
                            val mapped = EditorCoordinateMapper.mapDisplayPointToNormalized(start.x, start.y, targetRect)
                                ?: return@detectDragGestures
                            onStrokeStart()
                            val list = mutableListOf(NormalizedBrushPoint(mapped.first, mapped.second))
                            activePoints = list
                            privacyStrokes.add(PrivacyStroke(PrivacyBrushMode.PIXELATE, 0.08f, list.toList()))
                            activeIdx = privacyStrokes.lastIndex
                            onStrokeMutated()
                        },
                        onDrag = { change, _ ->
                            val bmp = previewBitmap ?: return@detectDragGestures
                            val pts = activePoints ?: return@detectDragGestures
                            val fitted = EditorCoordinateMapper.computeFittedImageRect(
                                size.width.toFloat(), size.height.toFloat(), bmp.width, bmp.height,
                            )
                            val targetRect = if (frameEnabled && unframedContentSize != null) {
                                val (cw, ch) = unframedContentSize
                                val (sidePad, _) = ExifFrameRenderer.computeFramePadding(cw, ch)
                                EditorCoordinateMapper.computeInnerImageRect(fitted, cw, ch, bmp.width, bmp.height, sidePad)
                            } else fitted
                            val mapped = EditorCoordinateMapper.mapDisplayPointToNormalized(change.position.x, change.position.y, targetRect)
                                ?: return@detectDragGestures
                            pts.add(NormalizedBrushPoint(mapped.first, mapped.second))
                            if (activeIdx in privacyStrokes.indices) {
                                privacyStrokes[activeIdx] = privacyStrokes[activeIdx].copy(points = pts.toList())
                                onStrokeMutated()
                            }
                            change.consume()
                        },
                        onDragEnd = { activePoints = null; activeIdx = -1; onStrokeEnd() },
                    )
                } else {
                    detectTapGestures(onPress = { onShowOriginalChange(true); tryAwaitRelease(); onShowOriginalChange(false) })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val displayBmp = if (showOriginal) proxyBitmap else previewBitmap
        if (displayBmp != null) {
            Image(bitmap = displayBmp.asImageBitmap(), contentDescription = displayName, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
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
}
