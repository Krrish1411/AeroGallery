package io.github.krrish1411.aerogallery.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Exact Aero Quiet Precision tokens from DESIGN.md.
 * Zero AI purple/neon gradients, zero heavy glassmorphism.
 */
object AeroTokens {
    // Light Mode (Default)
    val LightBgCanvas = Color(0xFFF8F9FA)
    val LightBgSurface = Color(0xFFFFFFFF)
    val LightBgSurfaceAlt = Color(0xFFF1F3F5)
    val LightBorderHairline = Color(0xFFE5E7EB)
    val LightTextPrimary = Color(0xFF111827)
    val LightTextSecondary = Color(0xFF6B7280)
    val LightDanger = Color(0xFFDC2626)
    val LightSuccess = Color(0xFF059669)
    val LightWarning = Color(0xFFD97706)

    // True AMOLED Dark Mode (Pure OLED Pitch Black)
    val DarkBgCanvas = Color(0xFF000000)
    val DarkBgSurface = Color(0xFF08080A)
    val DarkBgSurfaceAlt = Color(0xFF111115)
    val DarkBorderHairline = Color(0xFF1E1E24)
    val DarkTextPrimary = Color(0xFFF9FAFB)
    val DarkTextSecondary = Color(0xFF9CA3AF)
    val DarkDanger = Color(0xFFF87171)
    val DarkSuccess = Color(0xFF34D399)
    val DarkWarning = Color(0xFFFBBF24)

    // Always pitch-black in fullscreen viewer
    val ViewerCanvas = Color(0xFF000000)

    // Radii
    val RadiusGridThumb = 6.dp
    val RadiusControl = 12.dp
    val RadiusCard = 20.dp
    val RadiusSheetTop = 24.dp
    val RadiusPill = 999.dp

    // Grid spacing
    val GridGap = 3.dp

    // Authored Motion Curves (DESIGN.md Section 5)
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
    STEEL_BLUE(
        id = "steel_blue",
        label = "Aero Steel Blue",
        lightAccent = Color(0xFF2563EB),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFF60A5FA),
        darkOnAccent = Color(0xFF090D16),
    ),
    EMERALD(
        id = "emerald",
        label = "Emerald",
        lightAccent = Color(0xFF059669),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFF34D399),
        darkOnAccent = Color(0xFF062016),
    ),
    WARM_AMBER(
        id = "warm_amber",
        label = "Warm Amber",
        lightAccent = Color(0xFFD97706),
        lightOnAccent = Color(0xFFFFFFFF),
        darkAccent = Color(0xFFFBBF24),
        darkOnAccent = Color(0xFF1C1304),
    ),
    TERRACOTTA(
        id = "terracotta",
        label = "Terracotta",
        lightAccent = Color(0xFFC2410C),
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
            entries.firstOrNull { it.id == id } ?: STEEL_BLUE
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
