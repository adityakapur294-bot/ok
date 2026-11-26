package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.FrameRatePreset
import com.example.domain.model.ResolutionPreset
import com.example.domain.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "video_merger_settings"
)

data class UserSettings(
    val themePreference: ThemePreference = ThemePreference.DARK,
    val defaultResolution: ResolutionPreset = ResolutionPreset.ORIGINAL,
    val defaultFrameRate: FrameRatePreset = FrameRatePreset.ORIGINAL,
    val defaultPreserveAudio: Boolean = true,
    val defaultNormalizeAudio: Boolean = false,
    val customOutputFolderUri: String? = null
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val DEFAULT_RESOLUTION = stringPreferencesKey("default_resolution")
        val DEFAULT_FPS = stringPreferencesKey("default_fps")
        val PRESERVE_AUDIO = booleanPreferencesKey("default_preserve_audio")
        val NORMALIZE_AUDIO = booleanPreferencesKey("default_normalize_audio")
        val OUTPUT_FOLDER_URI = stringPreferencesKey("custom_output_folder_uri")
    }

    val userSettings: Flow<UserSettings> = context.userPrefsDataStore.data.map { prefs ->
        UserSettings(
            themePreference = prefs[Keys.THEME]
                ?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
                ?: ThemePreference.DARK,
            defaultResolution = prefs[Keys.DEFAULT_RESOLUTION]
                ?.let { runCatching { ResolutionPreset.valueOf(it) }.getOrNull() }
                ?: ResolutionPreset.ORIGINAL,
            defaultFrameRate = prefs[Keys.DEFAULT_FPS]
                ?.let { runCatching { FrameRatePreset.valueOf(it) }.getOrNull() }
                ?: FrameRatePreset.ORIGINAL,
            defaultPreserveAudio = prefs[Keys.PRESERVE_AUDIO] ?: true,
            defaultNormalizeAudio = prefs[Keys.NORMALIZE_AUDIO] ?: false,
            customOutputFolderUri = prefs[Keys.OUTPUT_FOLDER_URI]?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.userPrefsDataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setDefaultResolution(preset: ResolutionPreset) {
        context.userPrefsDataStore.edit { it[Keys.DEFAULT_RESOLUTION] = preset.name }
    }

    suspend fun setDefaultFrameRate(preset: FrameRatePreset) {
        context.userPrefsDataStore.edit { it[Keys.DEFAULT_FPS] = preset.name }
    }

    suspend fun setDefaultPreserveAudio(preserve: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.PRESERVE_AUDIO] = preserve }
    }

    suspend fun setDefaultNormalizeAudio(normalize: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.NORMALIZE_AUDIO] = normalize }
    }

    suspend fun setCustomOutputFolderUri(uriString: String?) {
        context.userPrefsDataStore.edit {
            if (uriString.isNullOrBlank()) {
                it.remove(Keys.OUTPUT_FOLDER_URI)
            } else {
                it[Keys.OUTPUT_FOLDER_URI] = uriString
            }
        }
    }
}
