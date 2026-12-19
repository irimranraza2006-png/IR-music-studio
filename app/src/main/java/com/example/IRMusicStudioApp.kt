package com.example

import android.app.Application
import com.example.audio.AbAudioPlayer
import com.example.audio.AudioDecoder
import com.example.audio.AudioEditorEngine
import com.example.audio.AudioExporter
import com.example.audio.AudioRecorderManager
import com.example.audio.AudioSeparationEngine
import com.example.data.local.ProjectRepository
import com.example.data.local.SettingsPreferences
import com.example.data.local.StudioDatabase
import com.example.data.remote.CloudAudioRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

class IRMusicStudioApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    lateinit var database: StudioDatabase
        private set
    lateinit var projectRepository: ProjectRepository
        private set
    lateinit var settingsPreferences: SettingsPreferences
        private set
    lateinit var audioDecoder: AudioDecoder
        private set
    lateinit var separationEngine: AudioSeparationEngine
        private set
    lateinit var editorEngine: AudioEditorEngine
        private set
    lateinit var audioExporter: AudioExporter
        private set
    lateinit var recorderManager: AudioRecorderManager
        private set
    lateinit var abPlayer: AbAudioPlayer
        private set
    lateinit var cloudRepository: CloudAudioRepository
        private set

    val studioWorkspaceDir: File by lazy {
        File(filesDir, "studio_workspace").apply { mkdirs() }
    }

    val savedStemsDir: File by lazy {
        File(filesDir, "projects").apply { mkdirs() }
    }

    override fun onCreate() {
        super.onCreate()
        database = StudioDatabase.getInstance(this)
        projectRepository = ProjectRepository(database.projectDao(), database.processingJobDao())
        settingsPreferences = SettingsPreferences(this)
        audioDecoder = AudioDecoder(this)
        separationEngine = AudioSeparationEngine()
        editorEngine = AudioEditorEngine()
        audioExporter = AudioExporter(this)
        recorderManager = AudioRecorderManager()
        abPlayer = AbAudioPlayer()
        cloudRepository = CloudAudioRepository(this)
    }
}
