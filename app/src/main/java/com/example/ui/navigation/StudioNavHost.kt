package com.example.ui.navigation

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.domain.model.ProcessingTool
import com.example.ui.components.rememberAudioPickerLauncher
import com.example.ui.components.rememberMicPermissionLauncher
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.AudioEditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LinkImportScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StudioProcessingScreen
import com.example.ui.theme.IRMusicStudioTheme
import com.example.ui.viewmodel.LinkImportViewModel
import com.example.ui.viewmodel.ProjectsViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.StudioViewModel

object StudioRoutes {
    const val SPLASH = "splash"
    const val HOME = "home"
    const val PROCESSING = "processing"
    const val EDITOR = "editor"
    const val LINK_IMPORT = "link_import"
    const val PROJECTS = "projects"
    const val SETTINGS = "settings"
}

@Composable
fun IRMusicStudioRoot(
    studioViewModel: StudioViewModel = viewModel(),
    projectsViewModel: ProjectsViewModel = viewModel(),
    settingsViewModel: SettingsViewModel = viewModel(),
    linkImportViewModel: LinkImportViewModel = viewModel()
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    val studioState by studioViewModel.uiState.collectAsStateWithLifecycle()
    val settings by studioViewModel.settings.collectAsStateWithLifecycle()
    val interruptedJob by studioViewModel.interruptedJob.collectAsStateWithLifecycle()

    val isPlaying by studioViewModel.isPlaying.collectAsStateWithLifecycle()
    val positionMs by studioViewModel.playbackPositionMs.collectAsStateWithLifecycle()
    val durationMs by studioViewModel.playbackDurationMs.collectAsStateWithLifecycle()
    val activeChannel by studioViewModel.activeChannel.collectAsStateWithLifecycle()

    val isRecording by studioViewModel.isRecording.collectAsStateWithLifecycle()
    val recAmplitude by studioViewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val recElapsedMs by studioViewModel.recordingElapsedMs.collectAsStateWithLifecycle()

    val projects by projectsViewModel.projects.collectAsStateWithLifecycle()
    val projectQuery by projectsViewModel.query.collectAsStateWithLifecycle()

    val cacheSizeMb by settingsViewModel.cacheSizeMb.collectAsStateWithLifecycle()
    val healthStatus by settingsViewModel.healthCheckStatus.collectAsStateWithLifecycle()
    val linkState by linkImportViewModel.uiState.collectAsStateWithLifecycle()

    val pickAudioForStudio = rememberAudioPickerLauncher { uri ->
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        studioViewModel.importAudioUri(uri)
        if (navController.currentDestination?.route == StudioRoutes.HOME ||
            navController.currentDestination?.route == StudioRoutes.LINK_IMPORT
        ) {
            navController.navigate(StudioRoutes.PROCESSING)
        }
    }

    val requestMicAndRecord = rememberMicPermissionLauncher(
        onGranted = {
            studioViewModel.startRecording()
            if (navController.currentDestination?.route == StudioRoutes.HOME) {
                navController.navigate(StudioRoutes.PROCESSING)
            }
        },
        onDenied = { }
    )

    IRMusicStudioTheme(darkTheme = settings.darkTheme) {
        CompositionLocalProvider(LocalStrings provides stringsFor(settings.language)) {
            NavHost(
                navController = navController,
                startDestination = StudioRoutes.SPLASH
            ) {
                composable(StudioRoutes.SPLASH) {
                    SplashScreen(
                        onFinished = {
                            navController.navigate(StudioRoutes.HOME) {
                                popUpTo(StudioRoutes.SPLASH) { inclusive = true }
                            }
                        }
                    )
                }

                composable(StudioRoutes.HOME) {
                    HomeScreen(
                        settings = settings,
                        interruptedJob = interruptedJob,
                        onOpenTool = { tool ->
                            studioViewModel.selectTool(tool)
                            navController.navigate(StudioRoutes.PROCESSING)
                        },
                        onOpenEditor = {
                            studioViewModel.selectTool(ProcessingTool.AUDIO_EDITOR)
                            navController.navigate(StudioRoutes.EDITOR)
                        },
                        onOpenLinkImport = { navController.navigate(StudioRoutes.LINK_IMPORT) },
                        onOpenProjects = { navController.navigate(StudioRoutes.PROJECTS) },
                        onOpenSettings = {
                            settingsViewModel.refreshCacheSize()
                            navController.navigate(StudioRoutes.SETTINGS)
                        },
                        onQuickImportAudio = pickAudioForStudio,
                        onQuickRecordAudio = requestMicAndRecord,
                        onResumeJob = { job ->
                            studioViewModel.resumeInterruptedJob(job)
                            navController.navigate(StudioRoutes.PROCESSING)
                        },
                        onDismissJob = { studioViewModel.dismissInterruptedJob() }
                    )
                }

                composable(StudioRoutes.PROCESSING) {
                    StudioProcessingScreen(
                        uiState = studioState,
                        settings = settings,
                        isPlaying = isPlaying,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        activeChannel = activeChannel,
                        isRecording = isRecording,
                        recordingAmplitude = recAmplitude,
                        recordingElapsedMs = recElapsedMs,
                        onBack = { navController.popBackStack() },
                        onPickAudio = pickAudioForStudio,
                        onStartRecording = requestMicAndRecord,
                        onStopRecording = { studioViewModel.stopRecording() },
                        onSelectVariant = { studioViewModel.selectSeparationVariant(it) },
                        onStartProcessing = { studioViewModel.requestProcessAudio() },
                        onCancelProcessing = { studioViewModel.cancelProcessing() },
                        onTogglePlayPause = { studioViewModel.togglePlayPause() },
                        onSeekMs = { studioViewModel.seekTo(it) },
                        onSelectChannel = { studioViewModel.selectChannel(it) },
                        onConfirmCloudConsent = { studioViewModel.confirmCloudUploadConsent(it) },
                        onDismissLowStorage = { studioViewModel.dismissLowStorageDialog() },
                        onOpenEditor = { navController.navigate(StudioRoutes.EDITOR) },
                        onExportMediaStore = { path, title, fmt, q ->
                            studioViewModel.exportStemToMediaStore(path, title, fmt, q)
                        },
                        onExportSaf = { path, uri, title, fmt, q ->
                            studioViewModel.exportStemToSafUri(path, uri, title, fmt, q)
                        },
                        onPrepareShare = { path, title, fmt, q ->
                            studioViewModel.prepareShareUri(path, title, fmt, q)
                        },
                        onClearSnackbar = { studioViewModel.clearSnackbar() }
                    )
                }

                composable(StudioRoutes.EDITOR) {
                    AudioEditorScreen(
                        uiState = studioState,
                        settings = settings,
                        isPlaying = isPlaying,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        activeChannel = activeChannel,
                        onBack = { navController.popBackStack() },
                        onPickPrimaryAudio = pickAudioForStudio,
                        onPickMergeAudio = { studioViewModel.pickMergeTrackUri(it) },
                        onUpdateEditParams = { studioViewModel.updateEditParams(it) },
                        onApplyEdits = { studioViewModel.applyAudioEdits() },
                        onTogglePlayPause = { studioViewModel.togglePlayPause() },
                        onSeekMs = { studioViewModel.seekTo(it) },
                        onSelectChannel = { studioViewModel.selectChannel(it) },
                        onExportMediaStore = { path, title, fmt, q ->
                            studioViewModel.exportStemToMediaStore(path, title, fmt, q)
                        },
                        onExportSaf = { path, uri, title, fmt, q ->
                            studioViewModel.exportStemToSafUri(path, uri, title, fmt, q)
                        },
                        onPrepareShare = { path, title, fmt, q ->
                            studioViewModel.prepareShareUri(path, title, fmt, q)
                        },
                        onClearSnackbar = { studioViewModel.clearSnackbar() }
                    )
                }

                composable(StudioRoutes.LINK_IMPORT) {
                    LinkImportScreen(
                        uiState = linkState,
                        onBack = { navController.popBackStack() },
                        onUrlChange = { linkImportViewModel.updateUrl(it) },
                        onValidateAndDownload = { cb -> linkImportViewModel.validateAndDownload(cb) },
                        onAudioReady = { file, title ->
                            studioViewModel.importDownloadedFile(file, title)
                            navController.navigate(StudioRoutes.PROCESSING) {
                                popUpTo(StudioRoutes.LINK_IMPORT) { inclusive = true }
                            }
                        },
                        onPickLocalFileInstead = pickAudioForStudio
                    )
                }

                composable(StudioRoutes.PROJECTS) {
                    ProjectsScreen(
                        projects = projects,
                        searchQuery = projectQuery,
                        settings = settings,
                        onBack = { navController.popBackStack() },
                        onSearchChange = { projectsViewModel.updateSearchQuery(it) },
                        onOpenProject = { project ->
                            studioViewModel.openSavedProject(project)
                            navController.navigate(StudioRoutes.PROCESSING)
                        },
                        onRenameProject = { id, newName -> projectsViewModel.renameProject(id, newName) },
                        onDeleteProject = { projectsViewModel.deleteProject(it) },
                        onExportMediaStore = { path, title, fmt, q ->
                            studioViewModel.exportStemToMediaStore(path, title, fmt, q)
                        },
                        onExportSaf = { path, uri, title, fmt, q ->
                            studioViewModel.exportStemToSafUri(path, uri, title, fmt, q)
                        },
                        onPrepareShare = { path, title, fmt, q ->
                            studioViewModel.prepareShareUri(path, title, fmt, q)
                        }
                    )
                }

                composable(StudioRoutes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        cacheSizeMb = cacheSizeMb,
                        healthStatus = healthStatus,
                        onBack = { navController.popBackStack() },
                        onSetDarkTheme = { settingsViewModel.setDarkTheme(it) },
                        onSetLanguage = { settingsViewModel.setLanguage(it) },
                        onSetDefaultFormat = { settingsViewModel.setDefaultFormat(it) },
                        onSetDefaultQuality = { settingsViewModel.setDefaultQuality(it) },
                        onSetEngineMode = { settingsViewModel.setEngineMode(it) },
                        onSaveCloudConfig = { url, key -> settingsViewModel.saveCloudConfig(url, key) },
                        onTestServerHealth = { settingsViewModel.testServerHealth(it) },
                        onClearCache = { done -> settingsViewModel.clearCache(done) }
                    )
                }
            }
        }
    }
}
