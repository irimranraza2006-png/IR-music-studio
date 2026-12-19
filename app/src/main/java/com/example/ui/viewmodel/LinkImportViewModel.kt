package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.IRMusicStudioApp
import com.example.domain.model.LinkCheckResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class LinkImportUiState(
    val urlInput: String = "",
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Int = 0,
    val checkResult: LinkCheckResult? = null,
    val errorMessage: String? = null
)

class LinkImportViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as IRMusicStudioApp

    private val _uiState = MutableStateFlow(LinkImportUiState())
    val uiState: StateFlow<LinkImportUiState> = _uiState.asStateFlow()

    fun updateUrl(url: String) {
        _uiState.value = _uiState.value.copy(urlInput = url, errorMessage = null, checkResult = null)
    }

    fun validateAndDownload(onAudioReady: (File, String) -> Unit) {
        val currentUrl = _uiState.value.urlInput.trim()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isChecking = true, errorMessage = null, checkResult = null)
            val result = app.cloudRepository.linkValidator.validate(currentUrl)
            _uiState.value = _uiState.value.copy(isChecking = false, checkResult = result)

            if (result is LinkCheckResult.AuthorizedStream) {
                _uiState.value = _uiState.value.copy(isDownloading = true, downloadProgress = 0)
                val dest = File(app.studioWorkspaceDir, "url_${System.currentTimeMillis()}_${result.fileName}")
                runCatching {
                    app.cloudRepository.downloadAuthorizedAudio(result.url, dest) { pct ->
                        _uiState.value = _uiState.value.copy(downloadProgress = pct)
                    }
                }.onSuccess { downloaded ->
                    _uiState.value = _uiState.value.copy(isDownloading = false)
                    onAudioReady(downloaded, result.fileName)
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isDownloading = false,
                        errorMessage = err.localizedMessage ?: "Download failed."
                    )
                }
            }
        }
    }
}
