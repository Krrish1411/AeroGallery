package io.github.krrish1411.aerogallery.ui.theme

import android.app.Activity
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Immutable
data class AeroColors(
    val isDark: Boolean,
    val bgCanvas: Color,
    val bgSurface: Color,
    val bgSurfaceAlt: Color,
    val surfaceHigh: Color,
    val borderHairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
)

val LocalAeroColors = staticCompositionLocalOf {
    AeroColors(
        isDark = false,
        bgCanvas = AeroTokens.LightBgCanvas,
        bgSurface = AeroTokens.LightBgSurface,
        bgSurfaceAlt = AeroTokens.LightBgSurfaceAlt,
        surfaceHigh = AeroTokens.LightSurfaceHigh,
        borderHairline = AeroTokens.LightBorderHairline,
        textPrimary = AeroTokens.LightTextPrimary,
        textSecondary = AeroTokens.LightTextSecondary,
        accent = AccentPreset.SUNSET_AMBER.lightAccent,
        onAccent = AccentPreset.SUNSET_AMBER.lightOnAccent,
        danger = AeroTokens.LightDanger,
        success = AeroTokens.LightSuccess,
        warning = AeroTokens.LightWarning,
    )
}

val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun AeroTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    accentPreset: AccentPreset = AccentPreset.SUNSET_AMBER,
    reducedMotionPref: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.AMOLED_DARK -> true
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var systemReducedMotion by remember(context) {
        mutableStateOf(
            runCatching {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            }.getOrDefault(false),
        )
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemReducedMotion = runCatching {
                    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
                }.getOrDefault(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val reducedMotion = reducedMotionPref || systemReducedMotion

    val dynamicAccent: Pair<Color, Color>? =
        if (accentPreset == AccentPreset.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val scheme = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            scheme.primary to scheme.onPrimary
        } else {
            null
        }

    val accent = dynamicAccent?.first ?: if (isDark) accentPreset.darkAccent else accentPreset.lightAccent
    val onAccent = dynamicAccent?.second ?: if (isDark) accentPreset.darkOnAccent else accentPreset.lightOnAccent

    val aeroColors = if (isDark) {
        AeroColors(
            isDark = true,
            bgCanvas = AeroTokens.DarkBgCanvas,
            bgSurface = AeroTokens.DarkBgSurface,
            bgSurfaceAlt = AeroTokens.DarkBgSurfaceAlt,
            surfaceHigh = AeroTokens.DarkSurfaceHigh,
            borderHairline = AeroTokens.DarkBorderHairline,
            textPrimary = AeroTokens.DarkTextPrimary,
            textSecondary = AeroTokens.DarkTextSecondary,
            accent = accent,
            onAccent = onAccent,
            danger = AeroTokens.DarkDanger,
            success = AeroTokens.DarkSuccess,
            warning = AeroTokens.DarkWarning,
        )
    } else {
        AeroColors(
            isDark = false,
            bgCanvas = AeroTokens.LightBgCanvas,
            bgSurface = AeroTokens.LightBgSurface,
            bgSurfaceAlt = AeroTokens.LightBgSurfaceAlt,
            surfaceHigh = AeroTokens.LightSurfaceHigh,
            borderHairline = AeroTokens.LightBorderHairline,
            textPrimary = AeroTokens.LightTextPrimary,
            textSecondary = AeroTokens.LightTextSecondary,
            accent = accent,
            onAccent = onAccent,
            danger = AeroTokens.LightDanger,
            success = AeroTokens.LightSuccess,
            warning = AeroTokens.LightWarning,
        )
    }

    val materialScheme = if (isDark) {
        darkColorScheme(
            primary = aeroColors.accent,
            onPrimary = aeroColors.onAccent,
            background = aeroColors.bgCanvas,
            onBackground = aeroColors.textPrimary,
            surface = aeroColors.bgSurface,
            onSurface = aeroColors.textPrimary,
            surfaceVariant = aeroColors.bgSurfaceAlt,
            onSurfaceVariant = aeroColors.textSecondary,
            outline = aeroColors.borderHairline,
            error = aeroColors.danger,
        )
    } else {
        lightColorScheme(
            primary = aeroColors.accent,
            onPrimary = aeroColors.onAccent,
            background = aeroColors.bgCanvas,
            onBackground = aeroColors.textPrimary,
            surface = aeroColors.bgSurface,
            onSurface = aeroColors.textPrimary,
            surfaceVariant = aeroColors.bgSurfaceAlt,
            onSurfaceVariant = aeroColors.textSecondary,
            outline = aeroColors.borderHairline,
            error = aeroColors.danger,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(
        LocalAeroColors provides aeroColors,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = AeroTypography.MaterialTypography,
            content = content,
        )
    }
}

object Aero {
    val colors: AeroColors
        @Composable get() = LocalAeroColors.current

    val reducedMotion: Boolean
        @Composable get() = LocalReducedMotion.current
}
