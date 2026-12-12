package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentThemePreset
import com.example.ui.theme.BubbleStyle
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.WallpaperPattern
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.customizationDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cipherwave_customization"
)

data class CustomizationSettings(
    val accentPreset: AccentThemePreset = AccentThemePreset.CYAN_CIPHER,
    val themeMode: ThemeMode = ThemeMode.OBSIDIAN_DARK,
    val bubbleStyle: BubbleStyle = BubbleStyle.GLASS_PILL,
    val wallpaperPattern: WallpaperPattern = WallpaperPattern.ACOUSTIC_WAVES,
    val fontScaleMultiplier: Float = 1.0f,
    val compactDensity: Boolean = false,
    val hapticFeedback: Boolean = true,
    val autoEncryptVoiceNotes: Boolean = true,
    val ringtoneStyle: String = "Crystal Pulse",
    val preferredCallFilter: VideoFilterType = VideoFilterType.NONE
)

class PreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.customizationDataStore

    private object Keys {
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BUBBLE_STYLE = stringPreferencesKey("bubble_style")
        val WALLPAPER_PATTERN = stringPreferencesKey("wallpaper_pattern")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val COMPACT_DENSITY = booleanPreferencesKey("compact_density")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val AUTO_ENCRYPT_VOICE = booleanPreferencesKey("auto_encrypt_voice")
        val RINGTONE_STYLE = stringPreferencesKey("ringtone_style")
        val PREFERRED_FILTER = stringPreferencesKey("preferred_filter")
    }

    val settingsFlow: Flow<CustomizationSettings> = dataStore.data.map { prefs ->
        CustomizationSettings(
            accentPreset = AccentThemePreset.entries.firstOrNull {
                it.name == prefs[Keys.ACCENT_PRESET]
            } ?: AccentThemePreset.CYAN_CIPHER,
            themeMode = ThemeMode.entries.firstOrNull {
                it.name == prefs[Keys.THEME_MODE]
            } ?: ThemeMode.OBSIDIAN_DARK,
            bubbleStyle = BubbleStyle.entries.firstOrNull {
                it.name == prefs[Keys.BUBBLE_STYLE]
            } ?: BubbleStyle.GLASS_PILL,
            wallpaperPattern = WallpaperPattern.entries.firstOrNull {
                it.name == prefs[Keys.WALLPAPER_PATTERN]
            } ?: WallpaperPattern.ACOUSTIC_WAVES,
            fontScaleMultiplier = (prefs[Keys.FONT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.25f),
            compactDensity = prefs[Keys.COMPACT_DENSITY] ?: false,
            hapticFeedback = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            autoEncryptVoiceNotes = prefs[Keys.AUTO_ENCRYPT_VOICE] ?: true,
            ringtoneStyle = prefs[Keys.RINGTONE_STYLE] ?: "Crystal Pulse",
            preferredCallFilter = VideoFilterType.fromRaw(prefs[Keys.PREFERRED_FILTER])
        )
    }

    suspend fun updateAccentPreset(preset: AccentThemePreset) {
        dataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateBubbleStyle(style: BubbleStyle) {
        dataStore.edit { it[Keys.BUBBLE_STYLE] = style.name }
    }

    suspend fun updateWallpaperPattern(pattern: WallpaperPattern) {
        dataStore.edit { it[Keys.WALLPAPER_PATTERN] = pattern.name }
    }

    suspend fun updateFontScale(scale: Float) {
        dataStore.edit { it[Keys.FONT_SCALE] = scale.coerceIn(0.85f, 1.25f) }
    }

    suspend fun updateCompactDensity(compact: Boolean) {
        dataStore.edit { it[Keys.COMPACT_DENSITY] = compact }
    }

    suspend fun updateHapticFeedback(enabled: Boolean) {
        dataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun updateRingtoneStyle(ringtone: String) {
        dataStore.edit { it[Keys.RINGTONE_STYLE] = ringtone }
    }

    suspend fun updatePreferredCallFilter(filter: VideoFilterType) {
        dataStore.edit { it[Keys.PREFERRED_FILTER] = filter.name }
    }
}
