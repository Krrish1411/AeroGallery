package io.github.krrish1411.aerogallery.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * AeroGallery Material 3 Tonal Design System.
 * Zero AI purple/neon gradients, zero bordered card soup.
 */
object AeroTokens {
    // Light Mode — Crisp Editorial Paper
    val LightBgCanvas = Color(0xFFFAFAFA)
    val LightBgSurface = Color(0xFFFFFFFF)
    val LightBgSurfaceAlt = Color(0xFFF2F4F7)
    val LightSurfaceHigh = Color(0xFFE9EDF2)
    val LightBorderHairline = Color(0xFFE5E7EB)
    val LightTextPrimary = Color(0xFF0F172A)
    val LightTextSecondary = Color(0xFF525866)
    val LightDanger = Color(0xFFB91C1C)
    val LightSuccess = Color(0xFF047857)
    val LightWarning = Color(0xFF92400E)

    // True Pure AMOLED Dark Mode — Pitch Black OLED Canvas & Cards
    val DarkBgCanvas = Color(0xFF000000)
    val DarkBgSurface = Color(0xFF000000)
    val DarkBgSurfaceAlt = Color(0xFF070709)
    val DarkSurfaceHigh = Color(0xFF101014)
    val DarkBorderHairline = Color(0xFF1E1E24)
    val DarkTextPrimary = Color(0xFFF8FAFC)
    val DarkTextSecondary = Color(0xFF94A3B8)
    val DarkDanger = Color(0xFFF87171)
    val DarkSuccess = Color(0xFF34D399)
    val DarkWarning = Color(0xFFFBBF24)

    // Fullscreen Viewer & Semantic Chart Tokens (eliminates inline hex leaks)
    val ViewerCanvas = Color(0xFF000000)
    val ViewerScrim = Color(0xD90E0E12)
    val ViewerFab = Color(0xCC141418)
    val ViewerDanger = Color(0xFFF87171)
    val HistogramRed = Color(0xFFEF4444)
    val HistogramGreen = Color(0xFF22C55E)
    val HistogramBlue = Color(0xFF3B82F6)

    // Photo-First Radii
    val RadiusGridThumb = 2.dp
    val RadiusControl = 12.dp
    val RadiusCard = 20.dp
    val RadiusSheetTop = 24.dp
    val RadiusPill = 999.dp

    // Razor-Clean Grid Spacing
    val GridGap = 2.dp

    // Authored Motion Curves
    val EnterEasing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    val MoveEasing = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
    val ExitEasing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    // Motion Durations (ms)
    const val DurationMicro = 140
    const val DurationStandard = 210
    const val DurationSheetEnter = 260
    const val DurationSheetExit = 180
    const val DurationMaskRise = 320
    const val DurationHoldConfirm = 1200
}

enum class AccentPreset(
    val id: String,
    val label: String,
    val lightAccent: Color,
    val lightOnAccent: Color,
    val darkAccent: Color,
    val darkOnAccent: Color,
) {
    SUNSET_AMBER(
        id = "sunset_amber",
        label = "Sunset Amber",
        lightAccent = Color(0xFFB43403),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFFFF8C42),
        darkOnAccent = Color(0xFF1A0900),
    ),
    STEEL_BLUE(
        id = "steel_blue",
        label = "Aero Steel Blue",
        lightAccent = Color(0xFF1D4ED8),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFF60A5FA),
        darkOnAccent = Color(0xFF090D16),
    ),
    EMERALD(
        id = "emerald",
        label = "Emerald",
        lightAccent = Color(0xFF047857),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFF34D399),
        darkOnAccent = Color(0xFF062016),
    ),
    WARM_AMBER(
        id = "warm_amber",
        label = "Warm Amber",
        lightAccent = Color(0xFF92400E),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFFFBBF24),
        darkOnAccent = Color(0xFF1C1304),
    ),
    TERRACOTTA(
        id = "terracotta",
        label = "Terracotta",
        lightAccent = Color(0xFF9A3412),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFFFB923C),
        darkOnAccent = Color(0xFF1E0B04),
    ),
    GRAPHITE(
        id = "graphite",
        label = "Monochrome Graphite",
        lightAccent = Color(0xFF18181B),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFFE4E4E7),
        darkOnAccent = Color(0xFF09090B),
    ),
    MATERIAL_YOU(
        id = "material_you",
        label = "Material You",
        lightAccent = Color(0xFF2563EB),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFF60A5FA),
        darkOnAccent = Color(0xFF090D16),
    );

    companion object {
        fun fromId(id: String): AccentPreset =
            entries.firstOrNull { it.id == id } ?: SUNSET_AMBER
    }
}

enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    AMOLED_DARK("dark", "AMOLED Dark");

    companion object {
        fun fromId(id: String): ThemeMode =
            entries.firstOrNull { it.id == id } ?: LIGHT
    }
}
