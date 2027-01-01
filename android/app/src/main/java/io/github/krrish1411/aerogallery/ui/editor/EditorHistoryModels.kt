package io.github.krrish1411.aerogallery.ui.editor

import android.graphics.Bitmap
import android.graphics.PointF
import io.github.krrish1411.aerogallery.ui.editor.engine.CubeLutData
import io.github.krrish1411.aerogallery.ui.editor.engine.EditState
import io.github.krrish1411.aerogallery.ui.editor.tools.CropAspect
import io.github.krrish1411.aerogallery.ui.editor.tools.MarkupItem
import io.github.krrish1411.aerogallery.ui.editor.tools.NormalizedBrushPoint
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyBrushMode
import io.github.krrish1411.aerogallery.ui.editor.tools.PrivacyStroke
import org.json.JSONArray
import org.json.JSONObject

internal data class EditorHistorySnapshot(
    val editState: EditState,
    val cropAspect: CropAspect,
    val customCubeLut: CubeLutData?,
    val privacyStrokes: List<PrivacyStroke>,
    val markupItems: List<MarkupItem>,
)

internal data class PreviewFrame(
    val bitmap: Bitmap,
    val contentWidth: Int,
    val contentHeight: Int,
    val isFramed: Boolean,
)

internal fun encodePrivacyStrokes(strokes: List<PrivacyStroke>): String {
    val arr = JSONArray()
    for (s in strokes) {
        val obj = JSONObject()
        obj.put("m", s.mode.name)
        obj.put("r", s.radiusNorm.toDouble())
        val pts = JSONArray()
        for (p in s.points) {
            pts.put(JSONArray().put(p.cxNorm.toDouble()).put(p.cyNorm.toDouble()))
        }
        obj.put("p", pts)
        arr.put(obj)
    }
    return arr.toString()
}

internal fun decodePrivacyStrokes(json: String): List<PrivacyStroke> = runCatching {
    if (json.isBlank()) return emptyList()
    val arr = JSONArray(json)
    buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val mode = runCatching { PrivacyBrushMode.valueOf(obj.getString("m")) }.getOrDefault(PrivacyBrushMode.BLUR)
            val r = obj.getDouble("r").toFloat()
            val ptsArr = obj.getJSONArray("p")
            val pts = buildList(ptsArr.length()) {
                for (j in 0 until ptsArr.length()) {
                    val p = ptsArr.getJSONArray(j)
                    add(NormalizedBrushPoint(p.getDouble(0).toFloat(), p.getDouble(1).toFloat()))
                }
            }
            add(PrivacyStroke(mode, r, pts))
        }
    }
}.getOrDefault(emptyList())

internal fun encodeMarkupItems(items: List<MarkupItem>): String {
    val arr = JSONArray()
    for (item in items) {
        if (item is MarkupItem.TextLabel) {
            arr.put(
                JSONObject()
                    .put("t", item.text)
                    .put("c", item.colorArgb)
                    .put("x", (item.xNorm ?: 0.08f).toDouble())
                    .put("y", (item.yNorm ?: 0.14f).toDouble())
                    .put("fs", (item.fontScale ?: 0.045f).toDouble()),
            )
        }
    }
    return arr.toString()
}

internal fun decodeMarkupItems(json: String): List<MarkupItem> = runCatching {
    if (json.isBlank()) return emptyList()
    val arr = JSONArray(json)
    buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            add(
                MarkupItem.TextLabel(
                    text = o.getString("t"),
                    position = PointF(0f, 0f),
                    colorArgb = o.getInt("c"),
                    textSizePx = 0f,
                    xNorm = o.getDouble("x").toFloat(),
                    yNorm = o.getDouble("y").toFloat(),
                    fontScale = o.getDouble("fs").toFloat(),
                ),
            )
        }
    }
}.getOrDefault(emptyList())
