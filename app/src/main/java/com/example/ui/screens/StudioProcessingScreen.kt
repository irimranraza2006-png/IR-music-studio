package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.StudioSettings
import com.example.domain.model.PlaybackChannel
import com.example.domain.model.ProcessingTool
import com.example.ui.components.ExportBottomSheet
import com.example.ui.components.ExportStemOption
import com.example.ui.components.WaveformVisualizer
import com.example.ui.components.formatTimeMs
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioPurple
import com.example.ui.viewmodel.StudioUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StudioProcessingScreen(
    uiState: StudioUiState,
    settings: StudioSettings,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    activeChannel: PlaybackChannel,
    isRecording: Boolean,
    recordingAmplitude: Float,
    recordingElapsedMs: Long,
    onBack: () -> Unit,
    onPickAudio: () -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onSelectVariant: (ProcessingTool) -> Unit,
    onStartProcessing: () -> Unit,
    onCancelProcessing: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onSelectChannel: (PlaybackChannel) -> Unit,
    onConfirmCloudConsent: (Boolean) -> Unit,
    onDismissLowStorage: () -> Unit,
    onOpenEditor: () -> Unit,
    onExportMediaStore: (String, String, com.example.domain.model.ExportFormat, com.example.domain.model.ExportQuality) -> Unit,
    onExportSaf: (String, android.net.Uri, String, com.example.domain.model.ExportFormat, com.example.domain.model.ExportQuality) -> Unit,
    onPrepareShare: suspend (String, String, com.example.domain.model.ExportFormat, com.example.domain.model.ExportQuality) -> Pair<android.net.Uri, com.example.domain.model.ExportFormat>?,
    onClearSnackbar: () -> Unit
) {
    val strings = LocalStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showExportSheet by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.snackbarMessage) {
        uiState.snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            onClearSnackbar()
        }
    }

    val screenTitle = when (uiState.selectedTool) {
        ProcessingTool.VOCAL_REMOVER -> strings.toolVocalRemover
        ProcessingTool.MUSIC_REMOVER -> strings.toolMusicRemover
        ProcessingTool.BOTH_STEMS -> "${strings.toolVocalRemover} / ${strings.modeBothStems}"
        ProcessingTool.NOISE_REMOVER -> strings.toolNoiseRemover
        ProcessingTool.VOICE_ENHANCER -> strings.toolVoiceEnhancer
        ProcessingTool.AUDIO_EDITOR -> strings.toolAudioEditor
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(screenTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("studio_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 780.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Audio Source Selection & Live Recorder Card
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val track = uiState.currentTrack
                        if (track == null) {
                            Text(
                                text = strings.selectAudioPrompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatTimeMs(track.durationMs)} • ${track.sampleRate / 1000} kHz • ${if (track.channels == 2) "Stereo" else "Mono"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioCyan
                                    )
                                }
                            }
                        }

                        if (uiState.isImporting) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }

                        if (isRecording) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = StudioError.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${strings.recordingActive} ${formatTimeMs(recordingElapsedMs)}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = StudioError
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        LinearProgressIndicator(
                                            progress = { recordingAmplitude },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = StudioError
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Button(onClick = onStopRecording, modifier = Modifier.testTag("stop_record_button")) {
                                        Icon(Icons.Rounded.Stop, contentDescription = null)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(strings.stopRecording)
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = onPickAudio,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pick_audio_button")
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.importFromStorage, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onStartRecording,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("record_audio_button")
                                ) {
                                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = StudioCyan)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.recordMicrophone, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Separation Mode Picker (when using Vocal/Music Separation)
                if (uiState.selectedTool in listOf(
                        ProcessingTool.VOCAL_REMOVER,
                        ProcessingTool.MUSIC_REMOVER,
                        ProcessingTool.BOTH_STEMS
                    )
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strings.separationMode, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = uiState.separationVariant == ProcessingTool.MUSIC_REMOVER,
                                onClick = { onSelectVariant(ProcessingTool.MUSIC_REMOVER) },
                                label = { Text(strings.modeVocalOnly) },
                                modifier = Modifier.testTag("chip_vocal_only")
                            )
                            FilterChip(
                                selected = uiState.separationVariant == ProcessingTool.VOCAL_REMOVER,
                                onClick = { onSelectVariant(ProcessingTool.VOCAL_REMOVER) },
                                label = { Text(strings.modeInstrumentalOnly) },
                                modifier = Modifier.testTag("chip_instrumental_only")
                            )
                            FilterChip(
                                selected = uiState.separationVariant == ProcessingTool.BOTH_STEMS,
                                onClick = { onSelectVariant(ProcessingTool.BOTH_STEMS) },
                                label = { Text(strings.modeBothStems) },
                                modifier = Modifier.testTag("chip_both_stems")
                            )
                        }
                    }
                }

                // Waveform & Transport Player
                val track = uiState.currentTrack
                if (track != null) {
                    val activeWave = if (activeChannel != PlaybackChannel.ORIGINAL && uiState.result != null) {
                        uiState.result.processedWaveform
                    } else {
                        track.waveform
                    }
                    val totalDur = durationMs.takeIf { it > 0L } ?: track.durationMs.coerceAtLeast(1L)
                    val progressRatio = (positionMs.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f)

                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            WaveformVisualizer(
                                waveform = activeWave,
                                progressRatio = progressRatio,
                                onSeekRatio = { ratio -> onSeekMs((ratio * totalDur).toLong()) }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formatTimeMs(positionMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioCyan
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = ElectricBlue,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    IconButton(
                                        onClick = onTogglePlayPause,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("studio_play_pause_button")
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPlaying) strings.pause else strings.play,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = formatTimeMs(totalDur),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // A / B Live Comparison Switcher
                            if (uiState.result != null) {
                                Text(
                                    text = "${strings.abComparison} • ${uiState.result.engineUsedLabel}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    SegmentedButton(
                                        selected = activeChannel == PlaybackChannel.ORIGINAL,
                                        onClick = { onSelectChannel(PlaybackChannel.ORIGINAL) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = 0,
                                            count = if (uiState.result.secondaryOutputPath != null) 3 else 2
                                        ),
                                        modifier = Modifier.testTag("ab_original_button")
                                    ) {
                                        Text(strings.labelOriginal, maxLines = 1)
                                    }
                                    SegmentedButton(
                                        selected = activeChannel == PlaybackChannel.PRIMARY_PROCESSED,
                                        onClick = { onSelectChannel(PlaybackChannel.PRIMARY_PROCESSED) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = 1,
                                            count = if (uiState.result.secondaryOutputPath != null) 3 else 2
                                        ),
                                        modifier = Modifier.testTag("ab_processed_button")
                                    ) {
                                        Text(uiState.result.primaryLabel, maxLines = 1)
                                    }
                                    if (uiState.result.secondaryOutputPath != null) {
                                        SegmentedButton(
                                            selected = activeChannel == PlaybackChannel.SECONDARY_STEM,
                                            onClick = { onSelectChannel(PlaybackChannel.SECONDARY_STEM) },
                                            shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                                            modifier = Modifier.testTag("ab_secondary_button")
                                        ) {
                                            Text(uiState.result.secondaryLabel ?: strings.labelInstrumentalStem, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Processing Progress Card or Action Buttons
                    if (uiState.processing.isRunning) {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = uiState.processing.stageLabel.ifBlank { strings.processingInProgress },
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${uiState.processing.progressPercent}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StudioCyan
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { uiState.processing.progressPercent / 100f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                )
                                uiState.processing.infoNotice?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                }
                                OutlinedButton(
                                    onClick = onCancelProcessing,
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .height(48.dp)
                                        .testTag("cancel_processing_button")
                                ) {
                                    Icon(Icons.Rounded.Cancel, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.cancelProcessing)
                                }
                            }
                        }
                    } else {
                        uiState.processing.errorMessage?.let { err ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = StudioError.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = err,
                                    color = StudioError,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        uiState.processing.infoNotice?.let { notice ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = StudioPurple.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = notice,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Button(
                            onClick = onStartProcessing,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("start_processing_button")
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.startProcessing)
                        }

                        if (uiState.result != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { showExportSheet = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("open_export_sheet_button")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.exportAndSave)
                                }
                                OutlinedButton(
                                    onClick = onOpenEditor,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("open_in_editor_button")
                                ) {
                                    Icon(Icons.Rounded.ContentCut, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.openInEditor)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExportSheet && uiState.result != null && uiState.currentTrack != null) {
        val stems = buildList {
            add(ExportStemOption(uiState.result.primaryLabel, uiState.result.primaryOutputPath))
            uiState.result.secondaryOutputPath?.let { sec ->
                add(ExportStemOption(uiState.result.secondaryLabel ?: "Instrumental", sec))
            }
        }
        ExportBottomSheet(
            baseTitle = uiState.currentTrack.title,
            stems = stems,
            defaultFormat = settings.defaultFormat,
            defaultQuality = settings.defaultQuality,
            onExportMediaStore = onExportMediaStore,
            onExportSaf = onExportSaf,
            onPrepareShare = onPrepareShare,
            onDismiss = { showExportSheet = false }
        )
    }

    if (uiState.showCloudConsentDialog) {
        AlertDialog(
            onDismissRequest = { onConfirmCloudConsent(false) },
            title = { Text(strings.cloudUploadConsentTitle) },
            text = { Text(strings.cloudUploadConsentBody) },
            confirmButton = {
                Button(onClick = { onConfirmCloudConsent(true) }) {
                    Text(strings.allowCloudUpload)
                }
            },
            dismissButton = {
                TextButton(onClick = { onConfirmCloudConsent(false) }) {
                    Text(strings.processOfflineInstead)
                }
            }
        )
    }

    if (uiState.showLowStorageDialog) {
        AlertDialog(
            onDismissRequest = onDismissLowStorage,
            title = { Text(strings.lowStorageWarningTitle) },
            text = { Text(strings.lowStorageWarningBody) },
            confirmButton = {
                Button(onClick = onDismissLowStorage) {
                    Text("OK")
                }
            }
        )
    }
}
