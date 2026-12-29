package io.github.krrish1411.aerogallery.ui.editor.engine

import org.json.JSONArray
import org.json.JSONObject

data class HslBand(
    val hue: Float = 0f,
    val saturation: Float = 0f,
    val luminance: Float = 0f,
)

enum class EditorCategory(val label: String) {
    FILTERS("Filters"),
    LIGHT("Light"),
    COLOR("Color"),
    HSL("HSL"),
    CURVES("Curves"),
    TOOLS("Tools"),
    FRAME("Frame"),
}

enum class HslColor(val label: String) {
    RED("Red"),
    ORANGE("Orange"),
    YELLOW("Yellow"),
    GREEN("Green"),
    AQUA("Aqua"),
    BLUE("Blue"),
    PURPLE("Purple"),
    MAGENTA("Magenta"),
}

/**
 * Full non-destructive photo edit recipe (< 2 KB serialized JSON for Copy/Paste batch edits).
 */
data class EditState(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val clarity: Float = 0f,
    val dehaze: Float = 0f,
    val vibrance: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val sharpen: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val splitShadowHue: Float = 210f,
    val splitHighlightHue: Float = 40f,
    val splitBalance: Float = 0f,
    val splitAmount: Float = 0f,
    val activeLutId: String = "none",
    val lutIntensity: Float = 1f,
    val frameEnabled: Boolean = false,
    val frameDarkTheme: Boolean = false,
    val rotationDegrees: Float = 0f,
    val flipHorizontal: Boolean = false,
    val hslBands: List<HslBand> = List(8) { HslBand() },
    val lumaCurve: List<Float> = listOf(0f, 0.25f, 0.5f, 0.75f, 1f),
) {
    fun toJson(): String {
        val obj = JSONObject()
        obj.put("exposure", exposure)
        obj.put("contrast", contrast)
        obj.put("highlights", highlights)
        obj.put("shadows", shadows)
        obj.put("whites", whites)
        obj.put("blacks", blacks)
        obj.put("clarity", clarity)
        obj.put("dehaze", dehaze)
        obj.put("vibrance", vibrance)
        obj.put("saturation", saturation)
        obj.put("temperature", temperature)
        obj.put("tint", tint)
        obj.put("sharpen", sharpen)
        obj.put("vignette", vignette)
        obj.put("grain", grain)
        obj.put("splitShadowHue", splitShadowHue)
        obj.put("splitHighlightHue", splitHighlightHue)
        obj.put("splitBalance", splitBalance)
        obj.put("splitAmount", splitAmount)
        obj.put("activeLutId", activeLutId)
        obj.put("lutIntensity", lutIntensity)
        obj.put("frameEnabled", frameEnabled)
        obj.put("frameDarkTheme", frameDarkTheme)
        obj.put("rotationDegrees", rotationDegrees)
        obj.put("flipHorizontal", flipHorizontal)
        val hslArr = JSONArray()
        hslBands.forEach {
            hslArr.put(JSONObject().put("h", it.hue).put("s", it.saturation).put("l", it.luminance))
        }
        obj.put("hslBands", hslArr)
        val curveArr = JSONArray()
        lumaCurve.forEach { curveArr.put(it) }
        obj.put("lumaCurve", curveArr)
        return obj.toString()
    }

    companion object {
        fun fromJson(json: String): EditState? = runCatching {
            val o = JSONObject(json)
            val bands = mutableListOf<HslBand>()
            val hslArr = o.optJSONArray("hslBands")
            if (hslArr != null && hslArr.length() == 8) {
                for (i in 0 until 8) {
                    val b = hslArr.getJSONObject(i)
                    bands.add(
                        HslBand(
                            hue = b.optDouble("h", 0.0).toFloat(),
                            saturation = b.optDouble("s", 0.0).toFloat(),
                            luminance = b.optDouble("l", 0.0).toFloat(),
                        ),
                    )
                }
            } else {
                repeat(8) { bands.add(HslBand()) }
            }
            val curve = mutableListOf<Float>()
            val cArr = o.optJSONArray("lumaCurve")
            if (cArr != null && cArr.length() == 5) {
                for (i in 0 until 5) curve.add(cArr.getDouble(i).toFloat().coerceIn(0f, 1f))
            } else {
                curve.addAll(listOf(0f, 0.25f, 0.5f, 0.75f, 1f))
            }
            EditState(
                exposure = o.optDouble("exposure", 0.0).toFloat(),
                contrast = o.optDouble("contrast", 0.0).toFloat(),
                highlights = o.optDouble("highlights", 0.0).toFloat(),
                shadows = o.optDouble("shadows", 0.0).toFloat(),
                whites = o.optDouble("whites", 0.0).toFloat(),
                blacks = o.optDouble("blacks", 0.0).toFloat(),
                clarity = o.optDouble("clarity", 0.0).toFloat(),
                dehaze = o.optDouble("dehaze", 0.0).toFloat(),
                vibrance = o.optDouble("vibrance", 0.0).toFloat(),
                saturation = o.optDouble("saturation", 0.0).toFloat(),
                temperature = o.optDouble("temperature", 0.0).toFloat(),
                tint = o.optDouble("tint", 0.0).toFloat(),
                sharpen = o.optDouble("sharpen", 0.0).toFloat(),
                vignette = o.optDouble("vignette", 0.0).toFloat(),
                grain = o.optDouble("grain", 0.0).toFloat(),
                splitShadowHue = o.optDouble("splitShadowHue", 210.0).toFloat(),
                splitHighlightHue = o.optDouble("splitHighlightHue", 40.0).toFloat(),
                splitBalance = o.optDouble("splitBalance", 0.0).toFloat(),
                splitAmount = o.optDouble("splitAmount", 0.0).toFloat(),
                activeLutId = o.optString("activeLutId", "none"),
                lutIntensity = o.optDouble("lutIntensity", 1.0).toFloat(),
                frameEnabled = o.optBoolean("frameEnabled", false),
                frameDarkTheme = o.optBoolean("frameDarkTheme", false),
                rotationDegrees = o.optDouble("rotationDegrees", 0.0).toFloat(),
                flipHorizontal = o.optBoolean("flipHorizontal", false),
                hslBands = bands,
                lumaCurve = curve,
            )
        }.getOrNull()
    }
}
