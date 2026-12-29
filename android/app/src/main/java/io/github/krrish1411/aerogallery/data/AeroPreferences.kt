package io.github.krrish1411.aerogallery.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.krrish1411.aerogallery.ui.theme.AccentPreset
import io.github.krrish1411.aerogallery.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aeroDataStore: DataStore<Preferences> by preferencesDataStore(name = "aero_prefs")

data class AeroUserSettings(
    val onboardingCompleted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accentPreset: AccentPreset = AccentPreset.STEEL_BLUE,
    val reducedMotion: Boolean = false,
    val gridColumns: Int = 3,
    val cacheCapMb: Int = 100,
    val shareJxlAsJpgDefault: Boolean = true,
    val stripExifOnShareDefault: Boolean = true,
    val showNoMediaFolders: Boolean = false,
    val showJxlBadge: Boolean = true,
    val recycleBinDays: Int = 30,
    val dismissedNoticeId: String = "",
)

class AeroPreferences(private val context: Context) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val CACHE_CAP_MB = intPreferencesKey("cache_cap_mb")
        val SHARE_JXL_AS_JPG = booleanPreferencesKey("share_jxl_as_jpg")
        val STRIP_EXIF_ON_SHARE = booleanPreferencesKey("strip_exif_on_share")
        val SHOW_NOMEDIA = booleanPreferencesKey("show_nomedia")
        val SHOW_JXL_BADGE = booleanPreferencesKey("show_jxl_badge")
        val RECYCLE_BIN_DAYS = intPreferencesKey("recycle_bin_days")
        val DISMISSED_NOTICE_ID = stringPreferencesKey("dismissed_notice_id")
    }

    val settings: Flow<AeroUserSettings> = context.aeroDataStore.data.map { prefs ->
        AeroUserSettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE] ?: ThemeMode.LIGHT.id),
            accentPreset = AccentPreset.fromId(prefs[Keys.ACCENT_PRESET] ?: AccentPreset.STEEL_BLUE.id),
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            gridColumns = (prefs[Keys.GRID_COLUMNS] ?: 3).coerceIn(2, 5),
            cacheCapMb = (prefs[Keys.CACHE_CAP_MB] ?: 100).coerceIn(25, 500),
            shareJxlAsJpgDefault = prefs[Keys.SHARE_JXL_AS_JPG] ?: true,
            stripExifOnShareDefault = prefs[Keys.STRIP_EXIF_ON_SHARE] ?: true,
            showNoMediaFolders = prefs[Keys.SHOW_NOMEDIA] ?: false,
            showJxlBadge = prefs[Keys.SHOW_JXL_BADGE] ?: true,
            recycleBinDays = prefs[Keys.RECYCLE_BIN_DAYS] ?: 30,
            dismissedNoticeId = prefs[Keys.DISMISSED_NOTICE_ID] ?: "",
        )
    }

    suspend fun setOnboardingCompleted(value: Boolean) {
        context.aeroDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = value }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.aeroDataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.aeroDataStore.edit { it[Keys.ACCENT_PRESET] = preset.id }
    }

    suspend fun setReducedMotion(value: Boolean) {
        context.aeroDataStore.edit { it[Keys.REDUCED_MOTION] = value }
    }

    suspend fun setGridColumns(columns: Int) {
        context.aeroDataStore.edit { it[Keys.GRID_COLUMNS] = columns.coerceIn(2, 5) }
    }

    suspend fun setCacheCapMb(capMb: Int) {
        context.aeroDataStore.edit { it[Keys.CACHE_CAP_MB] = capMb.coerceIn(25, 500) }
    }

    suspend fun setShareJxlAsJpg(value: Boolean) {
        context.aeroDataStore.edit { it[Keys.SHARE_JXL_AS_JPG] = value }
    }

    suspend fun setStripExifOnShare(value: Boolean) {
        context.aeroDataStore.edit { it[Keys.STRIP_EXIF_ON_SHARE] = value }
    }

    suspend fun setShowNoMediaFolders(value: Boolean) {
        context.aeroDataStore.edit { it[Keys.SHOW_NOMEDIA] = value }
    }

    suspend fun setShowJxlBadge(value: Boolean) {
        context.aeroDataStore.edit { it[Keys.SHOW_JXL_BADGE] = value }
    }

    suspend fun setRecycleBinDays(days: Int) {
        context.aeroDataStore.edit { it[Keys.RECYCLE_BIN_DAYS] = days }
    }

    suspend fun setDismissedNoticeId(id: String) {
        context.aeroDataStore.edit { it[Keys.DISMISSED_NOTICE_ID] = id }
    }
}
