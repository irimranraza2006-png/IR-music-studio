package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.domain.model.AudioEditParams
import com.example.domain.model.EditCutMode
import com.example.domain.model.ExportFormat
import com.example.domain.model.ExportQuality
import com.example.domain.model.PlaybackChannel
import com.example.ui.components.ExportBottomSheet
import com.example.ui.components.ExportStemOption
import com.example.ui.components.WaveformVisualizer
import com.example.ui.components.formatTimeMs
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.viewmodel.StudioUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioEditorScreen(
    uiState: StudioUiState,
    settings: StudioSettings,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    activeChannel: PlaybackChannel,
    onBack: () -> Unit,
    onPickPrimaryAudio: () -> Unit,
    onPickMergeAudio: (Uri) -> Unit,
    onUpdateEditParams: ((AudioEditParams) -> AudioEditParams) -> Unit,
    onApplyEdits: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onSelectChannel: (PlaybackChannel) -> Unit,
    onExportMediaStore: (String, String, ExportFormat, ExportQuality) -> Unit,
    onExportSaf: (String, Uri, String, ExportFormat, ExportQuality) -> Unit,
    onPrepareShare: suspend (String, String, ExportFormat, ExportQuality) -> Pair<Uri, ExportFormat>?,
    onClearSnackbar: () -> Unit
) {
    val strings = LocalStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showExportSheet by remember { mutableStateOf(false) }

    val mergePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickMergeAudio(uri)
    }

    LaunchedEffect(uiState.snackbarMessage) {
        uiState.snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            onClearSnackbar()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.editorTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("editor_back_button")) {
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
                val track = uiState.currentTrack
                if (track == null) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(strings.selectAudioPrompt, style = MaterialTheme.typography.bodyMedium)
                            Button(
                                onClick = onPickPrimaryAudio,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("editor_pick_audio_button")
                            ) {
                                Icon(Icons.Rounded.UploadFile, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.importFromStorage)
                            }
                        }
                    }
                } else {
                    val totalDur = durationMs.takeIf { it > 0L } ?: track.durationMs.coerceAtLeast(1L)
                    val params = uiState.editParams
                    val safeEnd = if (params.endMs <= 0L || params.endMs > track.durationMs) track.durationMs else params.endMs
                    val startRatio = (params.startMs.toFloat() / track.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                    val endRatio = (safeEnd.toFloat() / track.durationMs.coerceAtLeast(1L)).coerceIn(startRatio, 1f)
                    val playRatio = (positionMs.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f)

                    // Waveform + Play + A/B Card
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            WaveformVisualizer(
                                waveform = if (activeChannel != PlaybackChannel.ORIGINAL && uiState.result != null) {
                                    uiState.result.processedWaveform
                                } else track.waveform,
                                progressRatio = playRatio,
                                onSeekRatio = { r -> onSeekMs((r * totalDur).toLong()) },
                                trimStartRatio = startRatio,
                                trimEndRatio = endRatio,
                                invertCutHighlight = params.cutMode == EditCutMode.CUT_OUT_RANGE
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(formatTimeMs(positionMs), style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                                Surface(
                                    shape = CircleShape,
                                    color = ElectricBlue,
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    IconButton(onClick = onTogglePlayPause, modifier = Modifier.fillMaxSize()) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPlaying) strings.pause else strings.play,
                                            tint = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                                Text(formatTimeMs(totalDur), style = MaterialTheme.typography.labelMedium)
                            }

                            if (uiState.result != null) {
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    SegmentedButton(
                                        selected = activeChannel == PlaybackChannel.ORIGINAL,
                                        onClick = { onSelectChannel(PlaybackChannel.ORIGINAL) },
                                        shape = SegmentedButtonDefaults.itemShape(0, 2)
                                    ) { Text(strings.labelOriginal) }
                                    SegmentedButton(
                                        selected = activeChannel == PlaybackChannel.PRIMARY_PROCESSED,
                                        onClick = { onSelectChannel(PlaybackChannel.PRIMARY_PROCESSED) },
                                        shape = SegmentedButtonDefaults.itemShape(1, 2)
                                    ) { Text(strings.labelProcessed) }
                                }
                            }
                        }
                    }

                    // Trim & Cut Card
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(strings.trimAndCut, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = params.cutMode == EditCutMode.KEEP_RANGE,
                                    onClick = { onUpdateEditParams { it.copy(cutMode = EditCutMode.KEEP_RANGE) } },
                                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                                ) { Text(strings.keepSelectedRange, maxLines = 1) }
                                SegmentedButton(
                                    selected = params.cutMode == EditCutMode.CUT_OUT_RANGE,
                                    onClick = { onUpdateEditParams { it.copy(cutMode = EditCutMode.CUT_OUT_RANGE) } },
                                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                                ) { Text(strings.cutOutSelectedRange, maxLines = 1) }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${strings.startPoint}: ${formatTimeMs(params.startMs)}", style = MaterialTheme.typography.labelMedium)
                                Text("${strings.endPoint}: ${formatTimeMs(safeEnd)}", style = MaterialTheme.typography.labelMedium)
                            }
                            Slider(
                                value = params.startMs.toFloat(),
                                onValueChange = { v ->
                                    val newStart = v.toLong().coerceIn(0L, (safeEnd - 250L).coerceAtLeast(0L))
                                    onUpdateEditParams { it.copy(startMs = newStart) }
                                },
                                valueRange = 0f..track.durationMs.coerceAtLeast(1000L).toFloat()
                            )
                            Slider(
                                value = safeEnd.toFloat(),
                                onValueChange = { v ->
                                    val newEnd = v.toLong().coerceIn((params.startMs + 250L).coerceAtMost(track.durationMs), track.durationMs)
                                    onUpdateEditParams { it.copy(endMs = newEnd) }
                                },
                                valueRange = 0f..track.durationMs.coerceAtLeast(1000L).toFloat()
                            )
                        }
                    }

                    // Volume, Fade In/Out & Speed Card
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(strings.volumeControl, style = MaterialTheme.typography.titleSmall)
                                Text("${(params.volumeGain * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                            }
                            Slider(
                                value = params.volumeGain,
                                onValueChange = { v -> onUpdateEditParams { it.copy(volumeGain = v) } },
                                valueRange = 0.2f..2.2f
                            )

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(strings.fadeIn, style = MaterialTheme.typography.titleSmall)
                                Text("%.1fs".format(params.fadeInSec), style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                            }
                            Slider(
                                value = params.fadeInSec,
                                onValueChange = { v -> onUpdateEditParams { it.copy(fadeInSec = v) } },
                                valueRange = 0f..8f
                            )

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(strings.fadeOut, style = MaterialTheme.typography.titleSmall)
                                Text("%.1fs".format(params.fadeOutSec), style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                            }
                            Slider(
                                value = params.fadeOutSec,
                                onValueChange = { v -> onUpdateEditParams { it.copy(fadeOutSec = v) } },
                                valueRange = 0f..8f
                            )

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(strings.speedControl, style = MaterialTheme.typography.titleSmall)
                                Text("%.2fx".format(params.speed), style = MaterialTheme.typography.labelMedium, color = StudioCyan)
                            }
                            Slider(
                                value = params.speed,
                                onValueChange = { v -> onUpdateEditParams { it.copy(speed = v) } },
                                valueRange = 0.5f..2.0f
                            )
                        }
                    }

                    // Merge Audio Card
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.mergeAudio, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = params.mergeFileName ?: strings.pickMergeFile,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (params.mergeFilePath != null) {
                                IconButton(
                                    onClick = { onUpdateEditParams { it.copy(mergeFilePath = null, mergeFileName = null) } }
                                ) {
                                    Icon(Icons.Rounded.Clear, contentDescription = strings.clearMergeFile)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { mergePicker.launch(arrayOf("audio/*")) },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.AddCircleOutline, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.pickMergeFile)
                                }
                            }
                        }
                    }

                    if (uiState.processing.isRunning) {
                        LinearProgressIndicator(
                            progress = { uiState.processing.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onApplyEdits,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("editor_apply_button")
                            ) {
                                Icon(Icons.Rounded.Done, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.applyEdits)
                            }
                            if (uiState.result != null) {
                                FilledTonalButton(
                                    onClick = { showExportSheet = true },
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("editor_export_button")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = strings.exportAndSave)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExportSheet && uiState.result != null && uiState.currentTrack != null) {
        ExportBottomSheet(
            baseTitle = uiState.currentTrack.title,
            stems = listOf(ExportStemOption(uiState.result.primaryLabel, uiState.result.primaryOutputPath)),
            defaultFormat = settings.defaultFormat,
            defaultQuality = settings.defaultQuality,
            onExportMediaStore = onExportMediaStore,
            onExportSaf = onExportSaf,
            onPrepareShare = onPrepareShare,
            onDismiss = { showExportSheet = false }
        )
    }
}
