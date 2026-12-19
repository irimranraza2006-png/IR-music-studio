package com.example.ui.components

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.ExportFormat
import com.example.domain.model.ExportQuality
import com.example.ui.i18n.LocalStrings
import kotlinx.coroutines.launch

data class ExportStemOption(
    val label: String,
    val filePath: String
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportBottomSheet(
    baseTitle: String,
    stems: List<ExportStemOption>,
    defaultFormat: ExportFormat,
    defaultQuality: ExportQuality,
    onExportMediaStore: (path: String, title: String, format: ExportFormat, quality: ExportQuality) -> Unit,
    onExportSaf: (path: String, uri: android.net.Uri, title: String, format: ExportFormat, quality: ExportQuality) -> Unit,
    onPrepareShare: suspend (path: String, title: String, format: ExportFormat, quality: ExportQuality) -> Pair<android.net.Uri, ExportFormat>?,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedStemIdx by remember { mutableStateOf(0) }
    var selectedFormat by remember { mutableStateOf(defaultFormat) }
    var selectedQuality by remember { mutableStateOf(defaultQuality) }

    val activeStem = stems.getOrElse(selectedStemIdx) { stems.first() }
    val exportTitle = "${baseTitle.substringBeforeLast('.')}_${activeStem.label.replace(" ", "_")}"

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(selectedFormat.mimeType)
    ) { uri ->
        if (uri != null) {
            onExportSaf(activeStem.filePath, uri, exportTitle, selectedFormat, selectedQuality)
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = strings.exportTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            if (stems.size > 1) {
                Text(strings.chooseStemToExport, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    stems.forEachIndexed { idx, stem ->
                        FilterChip(
                            selected = selectedStemIdx == idx,
                            onClick = { selectedStemIdx = idx },
                            label = { Text(stem.label) },
                            leadingIcon = {
                                Icon(Icons.Rounded.AudioFile, contentDescription = null)
                            }
                        )
                    }
                }
            }

            Text(strings.exportFormat, style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExportFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = selectedFormat == fmt,
                        onClick = { selectedFormat = fmt },
                        label = { Text(fmt.label) }
                    )
                }
            }

            if (selectedFormat == ExportFormat.M4A || selectedFormat == ExportFormat.MP3) {
                Text(strings.audioQuality, style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExportQuality.entries.forEach { q ->
                        FilterChip(
                            selected = selectedQuality == q,
                            onClick = { selectedQuality = q },
                            label = { Text(q.label) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    onExportMediaStore(activeStem.filePath, exportTitle, selectedFormat, selectedQuality)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("export_mediastore_button")
            ) {
                Icon(Icons.Rounded.SaveAlt, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.saveToDeviceStorage)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val ext = if (selectedFormat == ExportFormat.MP3) "m4a" else selectedFormat.extension
                        safLauncher.launch("$exportTitle.$ext")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_saf_button")
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.saveViaFilePicker, maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val pair = onPrepareShare(activeStem.filePath, exportTitle, selectedFormat, selectedQuality)
                            if (pair != null) {
                                val (shareUri, actualFmt) = pair
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = actualFmt.mimeType
                                    putExtra(Intent.EXTRA_STREAM, shareUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, strings.shareAudio))
                            }
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .weight(0.7f)
                        .height(48.dp)
                        .testTag("export_share_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.shareAudio, maxLines = 1)
                }
            }
        }
    }
}
