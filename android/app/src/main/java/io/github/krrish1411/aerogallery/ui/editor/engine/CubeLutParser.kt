package io.github.krrish1411.aerogallery.ui.editor.engine

import android.content.Context
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

data class LutPreset(
    val id: String,
    val name: String,
    val category: String,
    val exposure: Float = 1f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
)

data class CubeLutData(
    val title: String,
    val size: Int,
    val rgbTable: FloatArray,
)

/**
 * Loads the compact 100+ Micro-LUT catalog from `assets/luts/lut_catalog.json`
 * and parses user-imported Adobe `.cube` 3D LUT files.
 */
object CubeLutParser {

    fun loadCatalog(context: Context): List<LutPreset> {
        return runCatching {
            val raw = context.assets.open("luts/lut_catalog.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            buildList {
                add(LutPreset(id = "none", name = "Original", category = "All"))
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        LutPreset(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            category = o.getString("category"),
                            exposure = o.optDouble("exp", 1.0).toFloat(),
                            contrast = o.optDouble("con", 1.0).toFloat(),
                            saturation = o.optDouble("sat", 1.0).toFloat(),
                            warmth = o.optDouble("warm", 0.0).toFloat(),
                            tint = o.optDouble("tint", 0.0).toFloat(),
                        ),
                    )
                }
            }
        }.getOrElse { listOf(LutPreset(id = "none", name = "Original", category = "All")) }
    }

    fun parseCube(stream: InputStream): CubeLutData? = runCatching {
        var title = "Custom LUT"
        var size = 0
        val values = ArrayList<Float>(16 * 16 * 16 * 3)

        BufferedReader(InputStreamReader(stream)).useLines { lines ->
            lines.forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                when {
                    line.startsWith("TITLE") -> title = line.substringAfter("TITLE").trim().trim('"')
                    line.startsWith("LUT_3D_SIZE") -> size = line.substringAfter("LUT_3D_SIZE").trim().toInt()
                    line.first().isDigit() || line.first() == '-' || line.first() == '.' -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 3) {
                            values.add(parts[0].toFloat())
                            values.add(parts[1].toFloat())
                            values.add(parts[2].toFloat())
                        }
                    }
                }
            }
        }
        if (size <= 0 || values.size < size * size * size * 3) return null
        CubeLutData(title = title, size = size, rgbTable = values.toFloatArray())
    }.getOrNull()
}
