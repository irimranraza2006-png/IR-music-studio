package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.NoiseControlOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ProcessingJobEntity
import com.example.data.local.StudioSettings
import com.example.domain.model.EngineMode
import com.example.domain.model.ProcessingTool
import com.example.ui.components.IrStudioLogoMark
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioWarning

private data class HomeToolItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit
)

@Composable
fun HomeScreen(
    settings: StudioSettings,
    interruptedJob: ProcessingJobEntity?,
    onOpenTool: (ProcessingTool) -> Unit,
    onOpenEditor: () -> Unit,
    onOpenLinkImport: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenSettings: () -> Unit,
    onQuickImportAudio: () -> Unit,
    onQuickRecordAudio: () -> Unit,
    onResumeJob: (ProcessingJobEntity) -> Unit,
    onDismissJob: () -> Unit
) {
    val strings = LocalStrings.current

    val tools = listOf(
        HomeToolItem(
            id = "tool_vocal_remover",
            title = strings.toolVocalRemover,
            subtitle = strings.toolVocalRemoverDesc,
            icon = Icons.Rounded.RecordVoiceOver,
            accent = ElectricBlue,
            onClick = { onOpenTool(ProcessingTool.VOCAL_REMOVER) }
        ),
        HomeToolItem(
            id = "tool_music_remover",
            title = strings.toolMusicRemover,
            subtitle = strings.toolMusicRemoverDesc,
            icon = Icons.Rounded.MusicOff,
            accent = StudioCyan,
            onClick = { onOpenTool(ProcessingTool.MUSIC_REMOVER) }
        ),
        HomeToolItem(
            id = "tool_noise_remover",
            title = strings.toolNoiseRemover,
            subtitle = strings.toolNoiseRemoverDesc,
            icon = Icons.Rounded.NoiseControlOff,
            accent = StudioPurple,
            onClick = { onOpenTool(ProcessingTool.NOISE_REMOVER) }
        ),
        HomeToolItem(
            id = "tool_voice_enhancer",
            title = strings.toolVoiceEnhancer,
            subtitle = strings.toolVoiceEnhancerDesc,
            icon = Icons.Rounded.AutoAwesome,
            accent = StudioSuccess,
            onClick = { onOpenTool(ProcessingTool.VOICE_ENHANCER) }
        ),
        HomeToolItem(
            id = "tool_audio_editor",
            title = strings.toolAudioEditor,
            subtitle = strings.toolAudioEditorDesc,
            icon = Icons.Rounded.ContentCut,
            accent = Color(0xFF38BDF8),
            onClick = onOpenEditor
        ),
        HomeToolItem(
            id = "tool_import_link",
            title = strings.toolImportLink,
            subtitle = strings.toolImportLinkDesc,
            icon = Icons.Rounded.Link,
            accent = StudioWarning,
            onClick = onOpenLinkImport
        ),
        HomeToolItem(
            id = "tool_my_projects",
            title = strings.toolMyProjects,
            subtitle = strings.toolMyProjectsDesc,
            icon = Icons.Rounded.FolderSpecial,
            accent = Color(0xFFC084FC),
            onClick = onOpenProjects
        ),
        HomeToolItem(
            id = "tool_settings",
            title = strings.toolSettings,
            subtitle = strings.toolSettingsDesc,
            icon = Icons.Rounded.Settings,
            accent = Color(0xFF60A5FA),
            onClick = onOpenSettings
        )
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val columns = if (maxWidth >= 680.dp) 4 else 2

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .widthIn(max = 920.dp)
                    .fillMaxSize()
                    .testTag("home_grid"),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header Brand Bar
                item(span = { GridItemSpan(columns) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IrStudioLogoMark(size = 44.dp)
                            Column {
                                Text(
                                    text = strings.appName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = strings.tagline,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        val engineBadge = when (settings.engineMode) {
                            EngineMode.ONLINE -> strings.studioBadgeOnline
                            EngineMode.OFFLINE -> strings.studioBadgeOffline
                            EngineMode.AUTO -> strings.studioBadgeAuto
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = StudioCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = engineBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                // Hero Studio Card
                item(span = { GridItemSpan(columns) }) {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Image(
                                painter = painterResource(id = R.drawable.img_studio_hero_1797607779778),
                                contentDescription = strings.heroTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .matchParentSize()
                                    .clip(RoundedCornerShape(22.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color(0xD9060914),
                                                Color(0xCC0B1120)
                                            )
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = strings.heroTitle,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = strings.heroSubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFCBD5E1)
                                )
                                Row(
                                    modifier = Modifier.padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = onQuickImportAudio,
                                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("home_quick_import")
                                    ) {
                                        Icon(Icons.Rounded.UploadFile, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.quickImportCta)
                                    }
                                    OutlinedButton(
                                        onClick = onQuickRecordAudio,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("home_quick_record")
                                    ) {
                                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = StudioCyan)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.recordAudioCta, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }

                // Interrupted Job Resume Card
                if (interruptedJob != null && interruptedJob.status == "IN_PROGRESS") {
                    item(span = { GridItemSpan(columns) }) {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.resumeJobTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${interruptedJob.title} (${interruptedJob.progressPercent}%)",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = onDismissJob) {
                                        Text(strings.dismiss)
                                    }
                                    Button(onClick = { onResumeJob(interruptedJob) }) {
                                        Text(strings.resumeJobAction)
                                    }
                                }
                            }
                        }
                    }
                }

                // 8 Core Studio Tools Grid
                items(tools, key = { it.id }) { tool ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = tool.onClick)
                            .testTag(tool.id)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = tool.accent.copy(alpha = 0.16f),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = tool.icon,
                                        contentDescription = tool.title,
                                        tint = tool.accent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = tool.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tool.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
