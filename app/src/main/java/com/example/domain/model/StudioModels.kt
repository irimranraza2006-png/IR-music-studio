package com.example.domain.model

enum class ProcessingTool(val id: String) {
    VOCAL_REMOVER("vocal_remover"),
    MUSIC_REMOVER("music_remover"),
    BOTH_STEMS("both_stems"),
    NOISE_REMOVER("noise_remover"),
    VOICE_ENHANCER("voice_enhancer"),
    AUDIO_EDITOR("audio_editor")
}

enum class EngineMode(val id: String) {
    AUTO("auto"),
    OFFLINE("offline"),
    ONLINE("online")
}

enum class ExportFormat(val extension: String, val mimeType: String, val label: String, val offlineSupported: Boolean) {
    WAV("wav", "audio/wav", "WAV (Lossless)", true),
    M4A("m4a", "audio/mp4", "M4A / AAC", true),
    FLAC("flac", "audio/flac", "FLAC (Lossless)", true),
    MP3("mp3", "audio/mpeg", "MP3 (Cloud Transcode)", false)
}

enum class ExportQuality(val bitrateKbps: Int, val label: String) {
    STANDARD(128, "128 kbps • Standard"),
    HIGH(192, "192 kbps • High"),
    STUDIO(320, "320 kbps • Studio Master")
}

enum class AppLanguage(val code: String, val displayName: String) {
    ENGLISH("en", "English"),
    BANGLA("bn", "বাংলা")
}

enum class PlaybackChannel {
    ORIGINAL,
    PRIMARY_PROCESSED, // Vocal or Instrumental or Cleaned or Edited
    SECONDARY_STEM     // Instrumental when both stems are generated
}

enum class EditCutMode {
    KEEP_RANGE,
    CUT_OUT_RANGE
}

data class AudioEditParams(
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val cutMode: EditCutMode = EditCutMode.KEEP_RANGE,
    val volumeGain: Float = 1.0f, // 0.1f .. 2.5f
    val fadeInSec: Float = 0f,    // 0f .. 10f
    val fadeOutSec: Float = 0f,   // 0f .. 10f
    val speed: Float = 1.0f,      // 0.5f .. 2.0f
    val mergeFilePath: String? = null,
    val mergeFileName: String? = null
)

data class ProcessingStatus(
    val isRunning: Boolean = false,
    val progressPercent: Int = 0,
    val stageLabel: String = "",
    val usingCloud: Boolean = false,
    val errorMessage: String? = null,
    val infoNotice: String? = null
)

data class AudioTrackInfo(
    val title: String,
    val sourcePath: String,
    val pcmPath: String,
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val fileSizeBytes: Long,
    val waveform: List<Float>
)

data class StudioResult(
    val primaryOutputPath: String,
    val secondaryOutputPath: String? = null,
    val primaryLabel: String,
    val secondaryLabel: String? = null,
    val processedWaveform: List<Float>,
    val processedDurationMs: Long,
    val engineUsedLabel: String
)

sealed class LinkCheckResult {
    data class AuthorizedStream(
        val url: String,
        val fileName: String,
        val contentType: String?,
        val contentLength: Long?
    ) : LinkCheckResult()

    data class RestrictedPlatform(
        val platformName: String,
        val reason: String
    ) : LinkCheckResult()

    data class InvalidOrUnsupported(
        val reason: String
    ) : LinkCheckResult()
}
