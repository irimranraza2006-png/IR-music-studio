package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.IRMusicStudioApp
import com.example.data.local.StudioSettings
import com.example.domain.model.AppLanguage
import com.example.domain.model.EngineMode
import com.example.domain.model.ExportFormat
import com.example.domain.model.ExportQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as IRMusicStudioApp

    val settings: StateFlow<StudioSettings> = app.settingsPreferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioSettings())

    private val _cacheSizeMb = MutableStateFlow(0.0)
    val cacheSizeMb: StateFlow<Double> = _cacheSizeMb.asStateFlow()

    private val _healthCheckStatus = MutableStateFlow<String?>(null)
    val healthCheckStatus: StateFlow<String?> = _healthCheckStatus.asStateFlow()

    init {
        refreshCacheSize()
    }

    fun setDarkTheme(enabled: Boolean) = viewModelScope.launch {
        app.settingsPreferences.setDarkTheme(enabled)
    }

    fun setLanguage(lang: AppLanguage) = viewModelScope.launch {
        app.settingsPreferences.setLanguage(lang)
    }

    fun setDefaultFormat(format: ExportFormat) = viewModelScope.launch {
        app.settingsPreferences.setDefaultFormat(format)
    }

    fun setDefaultQuality(quality: ExportQuality) = viewModelScope.launch {
        app.settingsPreferences.setDefaultQuality(quality)
    }

    fun setEngineMode(mode: EngineMode) = viewModelScope.launch {
        app.settingsPreferences.setEngineMode(mode)
    }

    fun saveCloudConfig(url: String, apiKey: String) = viewModelScope.launch {
        app.settingsPreferences.setCloudConfig(url, apiKey)
    }

    fun testServerHealth(url: String) = viewModelScope.launch {
        _healthCheckStatus.value = "Testing connection..."
        app.cloudRepository.testHealth(url).onSuccess { resp ->
            _healthCheckStatus.value =
                "Connected: ${resp.service} (Demucs: ${resp.demucsInstalled}, FFmpeg: ${resp.ffmpegInstalled})"
        }.onFailure { err ->
            _healthCheckStatus.value = "Connection failed: ${err.localizedMessage ?: "unreachable"}"
        }
    }

    fun clearHealthStatus() {
        _healthCheckStatus.value = null
    }

    fun refreshCacheSize() = viewModelScope.launch(Dispatchers.IO) {
        val bytes = dirSize(app.cacheDir) + dirSize(app.studioWorkspaceDir)
        _cacheSizeMb.value = bytes / (1024.0 * 1024.0)
    }

    fun clearCache(onDone: () -> Unit) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            app.studioWorkspaceDir.listFiles()?.forEach { it.deleteRecursively() }
        }
        refreshCacheSize()
        onDone()
    }

    private fun dirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }
}
