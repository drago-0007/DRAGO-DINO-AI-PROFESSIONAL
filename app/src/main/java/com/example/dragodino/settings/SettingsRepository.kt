package com.example.dragodino.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.dragodino.core.AppSettings
import com.example.dragodino.core.AppThemePreset
import com.example.dragodino.core.PerformanceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dragoSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "drago_dino_settings"
)

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.dragoSettingsDataStore)

    val settingsFlow: Flow<AppSettings> = dataStore.data
        .catch { ex ->
            if (ex is IOException) emit(emptyPreferences()) else throw ex
        }
        .map { prefs ->
            AppSettings(
                themePreset = AppThemePreset.fromId(prefs[KEY_THEME_PRESET]),
                soundEnabled = prefs[KEY_SOUND_ENABLED] ?: true,
                hapticEnabled = prefs[KEY_HAPTIC_ENABLED] ?: true,
                autoRestartEnabled = prefs[KEY_AUTO_RESTART] ?: false,
                performanceMode = PerformanceMode.fromId(prefs[KEY_PERFORMANCE_MODE])
            )
        }

    suspend fun setThemePreset(preset: AppThemePreset) {
        dataStore.edit { it[KEY_THEME_PRESET] = preset.id }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_SOUND_ENABLED] = enabled }
    }

    suspend fun setHapticEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_HAPTIC_ENABLED] = enabled }
    }

    suspend fun setAutoRestartEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_RESTART] = enabled }
    }

    suspend fun setPerformanceMode(mode: PerformanceMode) {
        dataStore.edit { it[KEY_PERFORMANCE_MODE] = mode.id }
    }

    companion object {
        val KEY_THEME_PRESET = stringPreferencesKey("theme_preset")
        val KEY_SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val KEY_HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val KEY_AUTO_RESTART = booleanPreferencesKey("auto_restart_enabled")
        val KEY_PERFORMANCE_MODE = stringPreferencesKey("performance_mode")
    }
}
