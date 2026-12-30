package io.github.krrish1411.aerogallery.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.editor.engine.AeroShaderPipeline
import io.github.krrish1411.aerogallery.ui.editor.engine.EditState
import io.github.krrish1411.aerogallery.ui.editor.engine.LutPreset
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Live mini-thumbnail filter/LUT strip rendered from a compact 120px center-crop.
 */
@Composable
fun EditorPresetStrip(
    miniSource: Bitmap?,
    luts: List<LutPreset>,
    activeLutId: String,
    onSelectLut: (LutPreset) -> Unit,
    onImportCubeClick: () -> Unit,
) {
    val colors = Aero.colors

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items = luts, key = { it.id }) { lut ->
            val active = activeLutId == lut.id
            var thumb by remember(miniSource, lut.id) { mutableStateOf<Bitmap?>(null) }

            LaunchedEffect(miniSource, lut.id) {
                val src = miniSource ?: return@LaunchedEffect
                thumb = withContext(Dispatchers.Default) {
                    if (lut.id == "none") {
                        src
                    } else {
                        AeroShaderPipeline.applyPreviewToBitmap(
                            source = src,
                            state = EditState(activeLutId = lut.id, lutIntensity = 1f),
                            lutPreset = lut,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .width(68.dp)
                    .clickable { onSelectLut(lut) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(AeroTokens.RadiusControl))
                        .background(colors.bgSurfaceAlt)
                        .border(
                            width = if (active) 2.dp else 1.dp,
                            color = if (active) colors.accent else colors.borderHairline,
                            shape = RoundedCornerShape(AeroTokens.RadiusControl),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = thumb
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = lut.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = lut.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) colors.accent else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        item(key = "import_cube") {
            Column(
                modifier = Modifier
                    .width(68.dp)
                    .clickable { onImportCubeClick() },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(AeroTokens.RadiusControl))
                        .background(colors.bgSurfaceAlt)
                        .border(1.dp, colors.accent.copy(alpha = 0.7f), RoundedCornerShape(AeroTokens.RadiusControl)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Import LUT", tint = colors.accent)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = ".cube",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                    maxLines = 1,
                )
            }
        }
    }
}

fun createSquareMiniCrop(source: Bitmap, targetPx: Int = 120): Bitmap {
    val size = minOf(source.width, source.height).coerceAtLeast(1)
    val startX = (source.width - size) / 2
    val startY = (source.height - size) / 2
    val square = Bitmap.createBitmap(source, startX, startY, size, size)
    val scaled = Bitmap.createScaledBitmap(square, targetPx, targetPx, true)
    if (scaled !== square) square.recycle()
    return scaled
}
