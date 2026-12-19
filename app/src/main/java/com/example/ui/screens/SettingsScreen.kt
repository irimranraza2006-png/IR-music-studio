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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.StudioSettings
import com.example.domain.model.AppLanguage
import com.example.domain.model.EngineMode
import com.example.domain.model.ExportFormat
import com.example.domain.model.ExportQuality
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.StudioCyan
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: StudioSettings,
    cacheSizeMb: Double,
    healthStatus: String?,
    onBack: () -> Unit,
    onSetDarkTheme: (Boolean) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetDefaultFormat: (ExportFormat) -> Unit,
    onSetDefaultQuality: (ExportQuality) -> Unit,
    onSetEngineMode: (EngineMode) -> Unit,
    onSaveCloudConfig: (String, String) -> Unit,
    onTestServerHealth: (String) -> Unit,
    onClearCache: (() -> Unit) -> Unit
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var urlDraft by remember(settings.cloudServerUrl) { mutableStateOf(settings.cloudServerUrl) }
    var apiKeyDraft by remember(settings.cloudApiKey) { mutableStateOf(settings.cloudApiKey) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.settingsTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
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
                // Appearance & Language
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(strings.appearanceSection, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.darkMode, style = MaterialTheme.typography.bodyLarge)
                            Switch(
                                checked = settings.darkTheme,
                                onCheckedChange = onSetDarkTheme,
                                modifier = Modifier.testTag("settings_dark_theme_switch")
                            )
                        }

                        Text(strings.languageLabel, style = MaterialTheme.typography.labelLarge)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AppLanguage.entries.forEachIndexed { idx, lang ->
                                SegmentedButton(
                                    selected = settings.language == lang,
                                    onClick = { onSetLanguage(lang) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, AppLanguage.entries.size),
                                    modifier = Modifier.testTag("settings_lang_${lang.code}")
                                ) {
                                    Text(lang.displayName)
                                }
                            }
                        }
                    }
                }

                // Export Defaults
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(strings.audioExportSection, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                        Text(strings.defaultExportFormat, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = settings.defaultFormat == fmt,
                                    onClick = { onSetDefaultFormat(fmt) },
                                    label = { Text(fmt.label) }
                                )
                            }
                        }

                        Text(strings.defaultQuality, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportQuality.entries.forEach { q ->
                                FilterChip(
                                    selected = settings.defaultQuality == q,
                                    onClick = { onSetDefaultQuality(q) },
                                    label = { Text(q.label) }
                                )
                            }
                        }
                    }
                }

                // AI Engine Mode & FastAPI Cloud Server
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(strings.processingEngineSection, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val items = listOf(
                                EngineMode.AUTO to "Auto",
                                EngineMode.OFFLINE to "Offline",
                                EngineMode.ONLINE to "Online"
                            )
                            items.forEachIndexed { idx, (mode, label) ->
                                SegmentedButton(
                                    selected = settings.engineMode == mode,
                                    onClick = { onSetEngineMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, items.size)
                                ) { Text(label) }
                            }
                        }

                        OutlinedTextField(
                            value = urlDraft,
                            onValueChange = { urlDraft = it },
                            label = { Text(strings.cloudServerUrl) },
                            placeholder = { Text("https://your-fastapi-server.example.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it },
                            label = { Text(strings.cloudApiKey) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    onSaveCloudConfig(urlDraft, apiKeyDraft)
                                    scope.launch { snackbarHostState.showSnackbar("Server config saved") }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text(strings.save)
                            }
                            OutlinedButton(
                                onClick = { onTestServerHealth(urlDraft) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text(strings.testServerConnection, maxLines = 1)
                            }
                        }
                        healthStatus?.let { status ->
                            Text(
                                text = status,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioCyan
                            )
                        }
                    }
                }

                // Storage & Cache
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
                            Text(strings.storageSection, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${strings.cacheUsedLabel}: %.2f MB".format(cacheSizeMb),
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioCyan
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onClearCache {
                                    scope.launch { snackbarHostState.showSnackbar(strings.cacheCleared) }
                                }
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_clear_cache_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.clearCache)
                        }
                    }
                }

                // Legal & About
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(strings.legalAboutSection, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showPrivacyDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Rounded.PrivacyTip, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.privacyPolicy, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { showAboutDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Info, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.aboutStudio, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text(strings.privacyPolicy) },
            text = { Text(strings.privacyPolicyBody) },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text("OK") }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text(strings.aboutStudio) },
            text = { Text(strings.aboutStudioBody) },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("OK") }
            }
        )
    }
}
