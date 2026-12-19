package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Security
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.LinkCheckResult
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioWarning
import com.example.ui.viewmodel.LinkImportUiState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkImportScreen(
    uiState: LinkImportUiState,
    onBack: () -> Unit,
    onUrlChange: (String) -> Unit,
    onValidateAndDownload: ((File, String) -> Unit) -> Unit,
    onAudioReady: (File, String) -> Unit,
    onPickLocalFileInstead: () -> Unit
) {
    val strings = LocalStrings.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.linkImportTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("link_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 700.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = strings.linkImportSubtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = uiState.urlInput,
                    onValueChange = onUrlChange,
                    label = { Text("Audio URL") },
                    placeholder = { Text(strings.pasteUrlHint) },
                    leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_url_input")
                )

                Button(
                    onClick = { onValidateAndDownload(onAudioReady) },
                    enabled = uiState.urlInput.isNotBlank() && !uiState.isChecking && !uiState.isDownloading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("link_validate_button")
                ) {
                    Text(strings.analyzeAndImport)
                }

                if (uiState.isChecking || uiState.isDownloading) {
                    Card(shape = RoundedCornerShape(16.dp)) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (uiState.isDownloading) "${strings.downloadingAudio} (${uiState.downloadProgress}%)"
                                else "Checking URL compliance...",
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (uiState.isDownloading) {
                                LinearProgressIndicator(
                                    progress = { uiState.downloadProgress / 100f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }

                when (val result = uiState.checkResult) {
                    is LinkCheckResult.RestrictedPlatform -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = StudioWarning.copy(alpha = 0.14f)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.GppMaybe, contentDescription = null, tint = StudioWarning)
                                    Text(
                                        text = "${result.platformName} Restricted",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = StudioWarning
                                    )
                                }
                                Text(result.reason, style = MaterialTheme.typography.bodyMedium)
                                FilledTonalButton(
                                    onClick = onPickLocalFileInstead,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("link_fallback_local_button")
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(strings.uploadLocalFileFallback)
                                }
                            }
                        }
                    }
                    is LinkCheckResult.InvalidOrUnsupported -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = StudioError.copy(alpha = 0.14f)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = result.reason,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioError
                                )
                                OutlinedButton(
                                    onClick = onPickLocalFileInstead,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.uploadLocalFileFallback)
                                }
                            }
                        }
                    }
                    else -> Unit
                }

                uiState.errorMessage?.let { err ->
                    Text(err, color = StudioError, style = MaterialTheme.typography.bodyMedium)
                }

                // Compliance Notice Card
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = strings.linkCopyrightNotice,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onPickLocalFileInstead,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.UploadFile, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.uploadLocalFileFallback)
                            }
                        }
                    }
                }
            }
        }
    }
}
