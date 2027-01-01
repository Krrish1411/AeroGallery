package io.github.krrish1411.aerogallery.ui.editor

import android.content.Context
import android.net.Uri
import io.github.krrish1411.aerogallery.ui.editor.engine.CubeLutData
import io.github.krrish1411.aerogallery.ui.editor.engine.CubeLutParser
import io.github.krrish1411.aerogallery.ui.editor.tools.MarkupItem
import io.github.krrish1411.aerogallery.ui.editor.tools.NormalizedBrushPoint
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyStroke
import java.io.File

/**
 * Pure normalized-coordinate transforms so privacy blur strokes and markup labels
 * stay locked to visual pixels across rotate, flip, and crop operations,
 * plus `.cube` LUT cache persistence helpers.
 */
internal object EditorGeometryHelpers {

    fun transformStrokes(
        strokes: List<PrivacyStroke>,
        mapPoint: (Float, Float) -> Pair<Float, Float>,
    ): List<PrivacyStroke> = strokes.map { s ->
        s.copy(
            points = s.points.map { p ->
                val (nx, ny) = mapPoint(p.cxNorm, p.cyNorm)
                NormalizedBrushPoint(nx.coerceIn(0f, 1f), ny.coerceIn(0f, 1f))
            },
        )
    }

    fun transformMarkups(
        items: List<MarkupItem>,
        mapPoint: (Float, Float) -> Pair<Float, Float>,
    ): List<MarkupItem> = items.map { item ->
        if (item is MarkupItem.TextLabel && item.xNorm != null && item.yNorm != null) {
            val (nx, ny) = mapPoint(item.xNorm, item.yNorm)
            item.copy(xNorm = nx.coerceIn(0f, 1f), yNorm = ny.coerceIn(0f, 1f))
        } else {
            item
        }
    }

    fun rotateCw90(x: Float, y: Float): Pair<Float, Float> = (1f - y) to x
    fun flipHorizontal(x: Float, y: Float): Pair<Float, Float> = (1f - x) to y
    fun flipVertical(x: Float, y: Float): Pair<Float, Float> = x to (1f - y)

    fun importAndCacheCubeLut(context: Context, uri: Uri, itemId: Long): Pair<String, CubeLutData>? = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return null
        val parsed = CubeLutParser.parseCube(raw.byteInputStream()) ?: return null
        val cacheFile = File(context.cacheDir, "editor_active_lut_${itemId}.cube")
        cacheFile.writeText(raw)
        cacheFile.absolutePath to parsed
    }.getOrNull()

    fun loadCachedCubeLut(path: String?): CubeLutData? {
        if (path.isNullOrBlank()) return null
        return runCatching {
            val f = File(path)
            if (f.exists()) f.inputStream().use { CubeLutParser.parseCube(it) } else null
        }.getOrNull()
    }
}
