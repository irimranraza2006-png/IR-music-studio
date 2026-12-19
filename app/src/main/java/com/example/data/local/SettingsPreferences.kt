package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.EngineMode
import com.example.domain.model.ExportFormat
import com.example.domain.model.ExportQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "ir_studio_settings")

data class StudioSettings(
    val darkTheme: Boolean = true,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val defaultFormat: ExportFormat = ExportFormat.WAV,
    val defaultQuality: ExportQuality = ExportQuality.HIGH,
    val engineMode: EngineMode = EngineMode.AUTO,
    val cloudServerUrl: String = "",
    val cloudApiKey: String = ""
)

class SettingsPreferences(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val LANGUAGE = stringPreferencesKey("language")
        val DEFAULT_FORMAT = stringPreferencesKey("default_format")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val ENGINE_MODE = stringPreferencesKey("engine_mode")
        val CLOUD_SERVER_URL = stringPreferencesKey("cloud_server_url")
        val CLOUD_API_KEY = stringPreferencesKey("cloud_api_key")
    }

    val settingsFlow: Flow<StudioSettings> = context.studioDataStore.data.map { prefs ->
        StudioSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            language = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] }
                ?: AppLanguage.ENGLISH,
            defaultFormat = ExportFormat.entries.firstOrNull { it.name == prefs[Keys.DEFAULT_FORMAT] }
                ?: ExportFormat.WAV,
            defaultQuality = ExportQuality.entries.firstOrNull { it.name == prefs[Keys.DEFAULT_QUALITY] }
                ?: ExportQuality.HIGH,
            engineMode = EngineMode.entries.firstOrNull { it.id == prefs[Keys.ENGINE_MODE] }
                ?: EngineMode.AUTO,
            cloudServerUrl = prefs[Keys.CLOUD_SERVER_URL] ?: "",
            cloudApiKey = prefs[Keys.CLOUD_API_KEY] ?: ""
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.studioDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setDefaultFormat(format: ExportFormat) {
        context.studioDataStore.edit { it[Keys.DEFAULT_FORMAT] = format.name }
    }

    suspend fun setDefaultQuality(quality: ExportQuality) {
        context.studioDataStore.edit { it[Keys.DEFAULT_QUALITY] = quality.name }
    }

    suspend fun setEngineMode(mode: EngineMode) {
        context.studioDataStore.edit { it[Keys.ENGINE_MODE] = mode.id }
    }

    suspend fun setCloudConfig(url: String, apiKey: String) {
        context.studioDataStore.edit {
            it[Keys.CLOUD_SERVER_URL] = url.trim().trimEnd('/')
            it[Keys.CLOUD_API_KEY] = apiKey.trim()
        }
    }
}
