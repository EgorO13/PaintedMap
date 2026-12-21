package com.paintedmap.feature.settings.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.paintedmap.core.model.AppSettings
import com.paintedmap.core.model.AppThemeMode
import com.paintedmap.core.model.SettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.settingsRepo: DataStore<Preferences> by preferencesDataStore(name = "app_settings")

class SettingsRepo @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : SettingsRepository {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val MAP_FILL_COLOR = longPreferencesKey("map_fill_color")
        val MAP_CIRCUIT_COLOR = longPreferencesKey("map_circuit_color")
    }

    override val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        val themeName = prefs[Keys.THEME_MODE] ?: AppThemeMode.SYSTEM.name
        val themeMode = runCatching { AppThemeMode.valueOf(themeName) }
            .getOrDefault(AppThemeMode.SYSTEM)

        AppSettings(
            themeMode = themeMode,
            mapFillColorArgb = prefs[Keys.MAP_FILL_COLOR] ?: 0xFF91F1FF,
            mapCircuitColorArgb = prefs[Keys.MAP_CIRCUIT_COLOR] ?: 0xFF000000
        )
    }

    override suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    override suspend fun setMapFillColor(colorArgb: Long) {
        dataStore.edit { it[Keys.MAP_FILL_COLOR] = colorArgb }
    }

    override suspend fun setMapCircuitColor(colorArgb: Long) {
        dataStore.edit { it[Keys.MAP_CIRCUIT_COLOR] = colorArgb }
    }

    override suspend fun getLastSyncTime(key: String): Long {
        val prefKey = longPreferencesKey("sync_$key")
        return dataStore.data.first()[prefKey] ?: 0L
    }

    override suspend fun setLastSyncTime(key: String, timestamp: Long) {
        val prefKey = longPreferencesKey("sync_$key")
        dataStore.edit { it[prefKey] = timestamp }
    }

    override suspend fun clearAll() {
        dataStore.edit { it.clear() }
    }
}