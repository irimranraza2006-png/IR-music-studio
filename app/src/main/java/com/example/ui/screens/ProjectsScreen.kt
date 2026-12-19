package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ProjectEntity
import com.example.data.local.StudioSettings
import com.example.domain.model.ExportFormat
import com.example.domain.model.ExportQuality
import com.example.ui.components.ExportBottomSheet
import com.example.ui.components.ExportStemOption
import com.example.ui.components.formatTimeMs
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioError
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    projects: List<ProjectEntity>,
    searchQuery: String,
    settings: StudioSettings,
    onBack: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenProject: (ProjectEntity) -> Unit,
    onRenameProject: (Long, String) -> Unit,
    onDeleteProject: (ProjectEntity) -> Unit,
    onExportMediaStore: (String, String, ExportFormat, ExportQuality) -> Unit,
    onExportSaf: (String, Uri, String, ExportFormat, ExportQuality) -> Unit,
    onPrepareShare: suspend (String, String, ExportFormat, ExportQuality) -> Pair<Uri, ExportFormat>?
) {
    val strings = LocalStrings.current
    var renamingProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deletingProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var exportingProject by remember { mutableStateOf<ProjectEntity?>(null) }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.projectsTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("projects_back_button")) {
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
                    .widthIn(max = 780.dp)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text(strings.searchProjectsHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .testTag("projects_search_input")
                )

                if (projects.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_empty_studio_1797607781004),
                            contentDescription = strings.noProjectsTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(190.dp)
                                .clip(RoundedCornerShape(24.dp))
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = strings.noProjectsTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.noProjectsSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(projects, key = { it.id }) { project ->
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("project_card_${project.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = StudioCyan.copy(alpha = 0.16f),
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Rounded.AudioFile,
                                                    contentDescription = null,
                                                    tint = StudioCyan
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = project.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${formatTimeMs(project.durationMs)} • ${project.engineUsed}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = StudioCyan
                                            )
                                            Text(
                                                text = dateFormatter.format(Date(project.updatedAt)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilledTonalButton(
                                            onClick = { onOpenProject(project) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(strings.openProject)
                                        }
                                        FilledTonalButton(
                                            onClick = { exportingProject = project },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Download, contentDescription = null)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(strings.reExport)
                                        }
                                        IconButton(
                                            onClick = {
                                                renamingProject = project
                                                renameDraft = project.title
                                            }
                                        ) {
                                            Icon(Icons.Rounded.Edit, contentDescription = strings.renameProject)
                                        }
                                        IconButton(
                                            onClick = { deletingProject = project }
                                        ) {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = strings.deleteProject,
                                                tint = StudioError
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renamingProject?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingProject = null },
            title = { Text(strings.renameProject) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameProject(target.id, renameDraft)
                        renamingProject = null
                    }
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { renamingProject = null }) { Text(strings.cancel) }
            }
        )
    }

    deletingProject?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingProject = null },
            title = { Text(strings.deleteProject) },
            text = { Text(strings.deleteConfirmMessage) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteProject(target)
                        deletingProject = null
                    }
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { deletingProject = null }) { Text(strings.cancel) }
            }
        )
    }

    exportingProject?.let { target ->
        val stems = buildList {
            add(ExportStemOption("Primary", target.primaryOutputPath))
            target.secondaryOutputPath?.let { sec ->
                add(ExportStemOption("Instrumental", sec))
            }
        }
        ExportBottomSheet(
            baseTitle = target.title,
            stems = stems,
            defaultFormat = settings.defaultFormat,
            defaultQuality = settings.defaultQuality,
            onExportMediaStore = onExportMediaStore,
            onExportSaf = onExportSaf,
            onPrepareShare = onPrepareShare,
            onDismiss = { exportingProject = null }
        )
    }
}
