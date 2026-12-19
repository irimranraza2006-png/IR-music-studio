package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.IRMusicStudioApp
import com.example.audio.WavCodec
import com.example.data.local.ProcessingJobEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.StudioSettings
import com.example.domain.model.AudioEditParams
import com.example.domain.model.AudioTrackInfo
import com.example.domain.model.EngineMode
import com.example.domain.model.ExportFormat
import com.example.domain.model.ExportQuality
import com.example.domain.model.PlaybackChannel
import com.example.domain.model.ProcessingStatus
import com.example.domain.model.ProcessingTool
import com.example.domain.model.StudioResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

data class StudioUiState(
    val selectedTool: ProcessingTool = ProcessingTool.MUSIC_REMOVER,
    val separationVariant: ProcessingTool = ProcessingTool.MUSIC_REMOVER,
    val currentTrack: AudioTrackInfo? = null,
    val result: StudioResult? = null,
    val processing: ProcessingStatus = ProcessingStatus(),
    val editParams: AudioEditParams = AudioEditParams(),
    val showCloudConsentDialog: Boolean = false,
    val showLowStorageDialog: Boolean = false,
    val snackbarMessage: String? = null,
    val isImporting: Boolean = false
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as IRMusicStudioApp

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val settings: StateFlow<StudioSettings> = app.settingsPreferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioSettings())

    val interruptedJob: StateFlow<ProcessingJobEntity?> = app.projectRepository.activeJob
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val isPlaying = app.abPlayer.isPlaying
    val playbackPositionMs = app.abPlayer.positionMs
    val playbackDurationMs = app.abPlayer.durationMs
    val activeChannel = app.abPlayer.activeChannel
    val playbackSpeed = app.abPlayer.speed

    val isRecording = app.recorderManager.isRecording
    val recordingAmplitude = app.recorderManager.amplitude
    val recordingElapsedMs = app.recorderManager.elapsedMs

    private var activeProcessingJob: Job? = null

    fun selectTool(tool: ProcessingTool) {
        val variant = when (tool) {
            ProcessingTool.VOCAL_REMOVER -> ProcessingTool.VOCAL_REMOVER
            ProcessingTool.MUSIC_REMOVER -> ProcessingTool.MUSIC_REMOVER
            ProcessingTool.BOTH_STEMS -> ProcessingTool.BOTH_STEMS
            else -> tool
        }
        _uiState.update {
            it.copy(
                selectedTool = tool,
                separationVariant = variant,
                processing = ProcessingStatus()
            )
        }
    }

    fun selectSeparationVariant(variant: ProcessingTool) {
        _uiState.update { it.copy(separationVariant = variant, selectedTool = variant) }
    }

    fun importAudioUri(uri: Uri) {
        viewModelScope.launch {
            if (!app.audioDecoder.hasSufficientStorage()) {
                _uiState.update { it.copy(showLowStorageDialog = true) }
                return@launch
            }
            _uiState.update { it.copy(isImporting = true, processing = ProcessingStatus()) }
            runCatching {
                app.audioDecoder.importUriToWorkspace(uri, app.studioWorkspaceDir)
            }.onSuccess { track ->
                loadTrackIntoStudio(track)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        snackbarMessage = err.localizedMessage ?: "Failed to import audio file."
                    )
                }
            }
        }
    }

    fun importDownloadedFile(file: File, title: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, processing = ProcessingStatus()) }
            runCatching {
                app.audioDecoder.decodeFileToWav(file, title, app.studioWorkspaceDir)
            }.onSuccess { track ->
                loadTrackIntoStudio(track)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        snackbarMessage = err.localizedMessage ?: "Failed to decode audio."
                    )
                }
            }
        }
    }

    fun startRecording() {
        if (!app.audioDecoder.hasSufficientStorage()) {
            _uiState.update { it.copy(showLowStorageDialog = true) }
            return
        }
        app.abPlayer.pause()
        app.recorderManager.startRecording(app.appScope, app.studioWorkspaceDir)
    }

    fun stopRecording() {
        viewModelScope.launch {
            val recordedFile = app.recorderManager.stopRecording()
            if (recordedFile != null) {
                importDownloadedFile(recordedFile, "Voice Recording ${System.currentTimeMillis() % 10000}")
            }
        }
    }

    private fun loadTrackIntoStudio(track: AudioTrackInfo) {
        app.abPlayer.loadTracks(
            originalPath = track.pcmPath,
            primaryProcessedPath = null,
            secondaryStemPath = null,
            initialChannel = PlaybackChannel.ORIGINAL
        )
        _uiState.update {
            it.copy(
                currentTrack = track,
                result = null,
                isImporting = false,
                editParams = AudioEditParams(startMs = 0L, endMs = track.durationMs)
            )
        }
    }

    fun requestProcessAudio() {
        val track = _uiState.value.currentTrack ?: return
        if (!app.audioDecoder.hasSufficientStorage()) {
            _uiState.update { it.copy(showLowStorageDialog = true) }
            return
        }

        val currentSettings = settings.value
        val hasServer = currentSettings.cloudServerUrl.isNotBlank()
        val hasNet = app.cloudRepository.isNetworkAvailable()

        val wantsCloud = when (currentSettings.engineMode) {
            EngineMode.ONLINE -> true
            EngineMode.AUTO -> hasServer && hasNet
            EngineMode.OFFLINE -> false
        }

        if (wantsCloud && hasServer && hasNet) {
            // Privacy gate: require explicit user permission before sending audio to server
            _uiState.update { it.copy(showCloudConsentDialog = true) }
        } else {
            val notice = if (currentSettings.engineMode == EngineMode.ONLINE && (!hasNet || !hasServer)) {
                "Using On-Device AI Engine (no internet or FastAPI server configured)."
            } else null
            startProcessingInternal(track, useCloud = false, fallbackNotice = notice)
        }
    }

    fun confirmCloudUploadConsent(allowCloud: Boolean) {
        _uiState.update { it.copy(showCloudConsentDialog = false) }
        val track = _uiState.value.currentTrack ?: return
        startProcessingInternal(track, useCloud = allowCloud, fallbackNotice = null)
    }

    fun resumeInterruptedJob(job: ProcessingJobEntity) {
        val wav = File(job.pcmPath)
        if (!wav.exists()) {
            viewModelScope.launch { app.projectRepository.clearJobCheckpoint() }
            return
        }
        val tool = ProcessingTool.entries.firstOrNull { it.id == job.toolId } ?: ProcessingTool.MUSIC_REMOVER
        val track = AudioTrackInfo(
            title = job.title,
            sourcePath = job.sourcePath,
            pcmPath = job.pcmPath,
            durationMs = job.durationMs,
            sampleRate = job.sampleRate,
            channels = job.channels,
            fileSizeBytes = wav.length(),
            waveform = WavCodec.extractWaveform(wav)
        )
        loadTrackIntoStudio(track)
        selectTool(tool)
        startProcessingInternal(track, useCloud = false, fallbackNotice = "Resumed interrupted studio job.")
    }

    fun dismissInterruptedJob() {
        viewModelScope.launch { app.projectRepository.clearJobCheckpoint() }
    }

    private fun startProcessingInternal(
        track: AudioTrackInfo,
        useCloud: Boolean,
        fallbackNotice: String?
    ) {
        activeProcessingJob?.cancel()
        val tool = _uiState.value.selectedTool
        val lowRam = app.audioDecoder.isLowRamDevice()

        activeProcessingJob = app.appScope.launch {
            _uiState.update {
                it.copy(
                    processing = ProcessingStatus(
                        isRunning = true,
                        progressPercent = 2,
                        stageLabel = if (useCloud) "Connecting to Cloud AI..." else "Initializing Studio Engine...",
                        usingCloud = useCloud,
                        infoNotice = fallbackNotice
                    )
                )
            }

            app.projectRepository.saveJobCheckpoint(
                ProcessingJobEntity(
                    title = track.title,
                    toolId = tool.id,
                    subMode = tool.id,
                    sourcePath = track.sourcePath,
                    pcmPath = track.pcmPath,
                    durationMs = track.durationMs,
                    sampleRate = track.sampleRate,
                    channels = track.channels,
                    status = "IN_PROGRESS",
                    progressPercent = 2
                )
            )

            try {
                val result: StudioResult = if (useCloud) {
                    val s = settings.value
                    val (primFile, secFile) = app.cloudRepository.processViaCloudServer(
                        baseUrl = s.cloudServerUrl,
                        apiKey = s.cloudApiKey,
                        sourceFile = File(track.pcmPath),
                        tool = tool,
                        outputDir = app.savedStemsDir
                    ) { pct, stage ->
                        _uiState.update {
                            it.copy(processing = it.processing.copy(progressPercent = pct, stageLabel = stage))
                        }
                    }
                    val primWave = WavCodec.extractWaveform(primFile)
                    val primFmt = WavCodec.parseHeader(primFile)
                    buildResultForTool(tool, primFile.absolutePath, secFile?.absolutePath, primWave, primFmt.durationMs, "Cloud AI (FastAPI)")
                } else {
                    val out = app.separationEngine.process(
                        inputWav = File(track.pcmPath),
                        outputDir = app.savedStemsDir,
                        tool = tool,
                        lowRamMode = lowRam
                    ) { pct, stage ->
                        _uiState.update {
                            it.copy(processing = it.processing.copy(progressPercent = pct, stageLabel = stage))
                        }
                        if (pct % 20 == 0) {
                            app.projectRepository.saveJobCheckpoint(
                                ProcessingJobEntity(
                                    title = track.title,
                                    toolId = tool.id,
                                    subMode = tool.id,
                                    sourcePath = track.sourcePath,
                                    pcmPath = track.pcmPath,
                                    durationMs = track.durationMs,
                                    sampleRate = track.sampleRate,
                                    channels = track.channels,
                                    status = "IN_PROGRESS",
                                    progressPercent = pct
                                )
                            )
                        }
                    }
                    buildResultForTool(
                        tool,
                        out.primaryWav.absolutePath,
                        out.secondaryWav?.absolutePath,
                        out.primaryWaveform,
                        out.durationMs,
                        if (lowRam) "On-Device DSP (Lite)" else "On-Device Spectral AI"
                    )
                }

                app.projectRepository.clearJobCheckpoint()
                app.abPlayer.loadTracks(
                    originalPath = track.pcmPath,
                    primaryProcessedPath = result.primaryOutputPath,
                    secondaryStemPath = result.secondaryOutputPath,
                    initialChannel = PlaybackChannel.PRIMARY_PROCESSED
                )

                // Auto-save to Room My Projects
                val savedId = app.projectRepository.saveProject(
                    ProjectEntity(
                        title = "${track.title} • ${result.primaryLabel}",
                        toolId = tool.id,
                        sourcePath = track.pcmPath,
                        primaryOutputPath = result.primaryOutputPath,
                        secondaryOutputPath = result.secondaryOutputPath,
                        durationMs = result.processedDurationMs,
                        sampleRate = track.sampleRate,
                        channels = track.channels,
                        waveformCsv = WavCodec.waveformToCsv(track.waveform),
                        processedWaveformCsv = WavCodec.waveformToCsv(result.processedWaveform),
                        engineUsed = result.engineUsedLabel
                    )
                )

                _uiState.update {
                    it.copy(
                        result = result,
                        processing = ProcessingStatus(isRunning = false, progressPercent = 100),
                        snackbarMessage = "Saved to My Projects (#$savedId)"
                    )
                }
            } catch (ce: CancellationException) {
                app.projectRepository.clearJobCheckpoint()
                _uiState.update {
                    it.copy(processing = ProcessingStatus(isRunning = false, infoNotice = "Processing cancelled."))
                }
            } catch (err: Exception) {
                app.projectRepository.clearJobCheckpoint()
                _uiState.update {
                    it.copy(
                        processing = ProcessingStatus(
                            isRunning = false,
                            errorMessage = err.localizedMessage ?: "Audio processing failed."
                        )
                    )
                }
            }
        }
    }

    private fun buildResultForTool(
        tool: ProcessingTool,
        primaryPath: String,
        secondaryPath: String?,
        waveform: List<Float>,
        durationMs: Long,
        engineLabel: String
    ): StudioResult {
        val (primLabel, secLabel) = when (tool) {
            ProcessingTool.VOCAL_REMOVER -> "Instrumental" to null
            ProcessingTool.MUSIC_REMOVER -> "Vocal Only" to null
            ProcessingTool.BOTH_STEMS -> "Vocal Stem" to "Instrumental Stem"
            ProcessingTool.NOISE_REMOVER -> "Noise Cleaned" to null
            ProcessingTool.VOICE_ENHANCER -> "Voice Enhanced" to null
            ProcessingTool.AUDIO_EDITOR -> "Edited Master" to null
        }
        return StudioResult(
            primaryOutputPath = primaryPath,
            secondaryOutputPath = secondaryPath,
            primaryLabel = primLabel,
            secondaryLabel = secLabel,
            processedWaveform = waveform,
            processedDurationMs = durationMs,
            engineUsedLabel = engineLabel
        )
    }

    fun cancelProcessing() {
        activeProcessingJob?.cancel()
        activeProcessingJob = null
    }

    fun updateEditParams(transform: (AudioEditParams) -> AudioEditParams) {
        _uiState.update { state ->
            val updated = transform(state.editParams)
            app.abPlayer.setPlaybackSpeed(updated.speed)
            state.copy(editParams = updated)
        }
    }

    fun pickMergeTrackUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                app.audioDecoder.importUriToWorkspace(uri, app.studioWorkspaceDir)
            }.onSuccess { mergeTrack ->
                _uiState.update {
                    it.copy(
                        editParams = it.editParams.copy(
                            mergeFilePath = mergeTrack.pcmPath,
                            mergeFileName = mergeTrack.title
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(snackbarMessage = err.localizedMessage ?: "Unable to decode merge track.")
                }
            }
        }
    }

    fun applyAudioEdits() {
        val track = _uiState.value.currentTrack ?: return
        val params = _uiState.value.editParams
        val sourceForEdit = _uiState.value.result?.primaryOutputPath ?: track.pcmPath
        activeProcessingJob?.cancel()
        activeProcessingJob = app.appScope.launch {
            _uiState.update {
                it.copy(
                    processing = ProcessingStatus(
                        isRunning = true,
                        progressPercent = 5,
                        stageLabel = "Rendering edits..."
                    )
                )
            }
            runCatching {
                app.editorEngine.renderEdits(
                    primaryWav = File(sourceForEdit),
                    params = params,
                    outputDir = app.savedStemsDir
                ) { pct ->
                    _uiState.update {
                        it.copy(
                            processing = it.processing.copy(
                                progressPercent = pct,
                                stageLabel = "Rendering edits ($pct%)"
                            )
                        )
                    }
                }
            }.onSuccess { editOut ->
                app.abPlayer.loadTracks(
                    originalPath = track.pcmPath,
                    primaryProcessedPath = editOut.outputWav.absolutePath,
                    secondaryStemPath = null,
                    initialChannel = PlaybackChannel.PRIMARY_PROCESSED
                )
                val res = StudioResult(
                    primaryOutputPath = editOut.outputWav.absolutePath,
                    secondaryOutputPath = null,
                    primaryLabel = "Edited Master",
                    secondaryLabel = null,
                    processedWaveform = editOut.waveform,
                    processedDurationMs = editOut.durationMs,
                    engineUsedLabel = "Studio Audio Editor"
                )
                app.projectRepository.saveProject(
                    ProjectEntity(
                        title = "${track.title} • Edited",
                        toolId = ProcessingTool.AUDIO_EDITOR.id,
                        sourcePath = track.pcmPath,
                        primaryOutputPath = res.primaryOutputPath,
                        secondaryOutputPath = null,
                        durationMs = editOut.durationMs,
                        sampleRate = track.sampleRate,
                        channels = track.channels,
                        waveformCsv = WavCodec.waveformToCsv(track.waveform),
                        processedWaveformCsv = WavCodec.waveformToCsv(editOut.waveform),
                        engineUsed = res.engineUsedLabel
                    )
                )
                _uiState.update {
                    it.copy(
                        result = res,
                        processing = ProcessingStatus(isRunning = false, progressPercent = 100),
                        snackbarMessage = "Edits rendered & saved to My Projects!"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        processing = ProcessingStatus(
                            isRunning = false,
                            errorMessage = err.localizedMessage ?: "Failed to render edits."
                        )
                    )
                }
            }
        }
    }

    fun openSavedProject(project: ProjectEntity) {
        val srcFile = File(project.sourcePath)
        val primFile = File(project.primaryOutputPath)
        val track = AudioTrackInfo(
            title = project.title,
            sourcePath = project.sourcePath,
            pcmPath = if (srcFile.exists()) project.sourcePath else project.primaryOutputPath,
            durationMs = project.durationMs,
            sampleRate = project.sampleRate,
            channels = project.channels,
            fileSizeBytes = if (primFile.exists()) primFile.length() else 0L,
            waveform = WavCodec.csvToWaveform(project.waveformCsv)
        )
        val tool = ProcessingTool.entries.firstOrNull { it.id == project.toolId } ?: ProcessingTool.MUSIC_REMOVER
        val res = if (primFile.exists()) {
            buildResultForTool(
                tool,
                project.primaryOutputPath,
                project.secondaryOutputPath?.takeIf { File(it).exists() },
                WavCodec.csvToWaveform(project.processedWaveformCsv),
                project.durationMs,
                project.engineUsed
            )
        } else null

        app.abPlayer.loadTracks(
            originalPath = track.sourcePath.takeIf { File(it).exists() },
            primaryProcessedPath = res?.primaryOutputPath,
            secondaryStemPath = res?.secondaryOutputPath,
            initialChannel = if (res != null) PlaybackChannel.PRIMARY_PROCESSED else PlaybackChannel.ORIGINAL
        )

        _uiState.update {
            it.copy(
                selectedTool = tool,
                separationVariant = tool,
                currentTrack = track,
                result = res,
                editParams = AudioEditParams(startMs = 0L, endMs = project.durationMs),
                processing = ProcessingStatus()
            )
        }
    }

    fun togglePlayPause() = app.abPlayer.togglePlayPause(viewModelScope)
    fun seekTo(ms: Long) = app.abPlayer.seekTo(ms)
    fun selectChannel(channel: PlaybackChannel) = app.abPlayer.selectChannel(channel)

    fun exportStemToMediaStore(
        stemPath: String,
        stemTitle: String,
        format: ExportFormat,
        quality: ExportQuality
    ) {
        viewModelScope.launch {
            runCatching {
                app.audioExporter.exportToMediaStore(File(stemPath), stemTitle, format, quality)
            }.onSuccess { res ->
                val msg = res.note ?: "Saved: ${res.displayFileName} (Music/IR Music Studio)"
                _uiState.update { it.copy(snackbarMessage = msg) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(snackbarMessage = err.localizedMessage ?: "Export failed.")
                }
            }
        }
    }

    fun exportStemToSafUri(
        stemPath: String,
        targetUri: Uri,
        stemTitle: String,
        format: ExportFormat,
        quality: ExportQuality
    ) {
        viewModelScope.launch {
            runCatching {
                app.audioExporter.exportToSafUri(File(stemPath), targetUri, stemTitle, format, quality)
            }.onSuccess { res ->
                _uiState.update { it.copy(snackbarMessage = res.note ?: "Exported ${res.displayFileName}") }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.localizedMessage ?: "SAF Export failed.") }
            }
        }
    }

    suspend fun prepareShareUri(
        stemPath: String,
        stemTitle: String,
        format: ExportFormat,
        quality: ExportQuality
    ): Pair<Uri, ExportFormat>? {
        return runCatching {
            app.audioExporter.createShareUri(File(stemPath), stemTitle, format, quality)
        }.getOrNull()
    }

    fun dismissLowStorageDialog() {
        _uiState.update { it.copy(showLowStorageDialog = false) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        app.abPlayer.pause()
    }
}
