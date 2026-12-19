package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioEditorEngine
import com.example.audio.AudioSeparationEngine
import com.example.audio.FftProcessor
import com.example.audio.WavCodec
import com.example.data.local.StudioSettings
import com.example.data.remote.LinkComplianceValidator
import com.example.domain.model.AppLanguage
import com.example.domain.model.AudioEditParams
import com.example.domain.model.EditCutMode
import com.example.domain.model.LinkCheckResult
import com.example.domain.model.ProcessingTool
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.IRMusicStudioTheme
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioCoreTests {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `fft and ifft roundtrip recovers original signal`() {
        val n = 256
        val original = FloatArray(n) { i -> sin(2.0 * PI * 5.0 * i / n).toFloat() }
        val re = original.copyOf()
        val im = FloatArray(n)
        FftProcessor.fft(re, im)
        FftProcessor.ifft(re, im)
        for (i in 0 until n) {
            assertEquals(original[i], re[i], 1e-4f)
        }
    }

    @Test
    fun `separation engine processes vocal, music, dual stems, noise, and enhance`() = runTest {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "ir_studio_test_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            val inputWav = createSyntheticStereoWav(File(tempDir, "test_input.wav"), sampleRate = 44100, durationSec = 1.0)
            val engine = AudioSeparationEngine()

            val vocalRemoved = engine.process(inputWav, tempDir, ProcessingTool.VOCAL_REMOVER, lowRamMode = true) { _, _ -> }
            assertTrue(vocalRemoved.primaryWav.exists() && vocalRemoved.primaryWav.length() > 44L)

            val musicRemoved = engine.process(inputWav, tempDir, ProcessingTool.MUSIC_REMOVER, lowRamMode = true) { _, _ -> }
            assertTrue(musicRemoved.primaryWav.exists() && musicRemoved.primaryWav.length() > 44L)

            val dual = engine.process(inputWav, tempDir, ProcessingTool.BOTH_STEMS, lowRamMode = true) { _, _ -> }
            assertTrue(dual.primaryWav.exists())
            assertNotNull(dual.secondaryWav)
            assertTrue(dual.secondaryWav!!.exists())

            val denoised = engine.process(inputWav, tempDir, ProcessingTool.NOISE_REMOVER, lowRamMode = true) { _, _ -> }
            assertTrue(denoised.primaryWav.exists())

            val enhanced = engine.process(inputWav, tempDir, ProcessingTool.VOICE_ENHANCER, lowRamMode = false) { _, _ -> }
            assertTrue(enhanced.primaryWav.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `audio editor trims and speeds up wav accurately`() = runTest {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "ir_editor_test_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            val inputWav = createSyntheticStereoWav(File(tempDir, "editor_src.wav"), sampleRate = 44100, durationSec = 2.0)
            val editor = AudioEditorEngine()
            val out = editor.renderEdits(
                primaryWav = inputWav,
                params = AudioEditParams(
                    startMs = 0L,
                    endMs = 1000L,
                    cutMode = EditCutMode.KEEP_RANGE,
                    volumeGain = 1.2f,
                    fadeInSec = 0.1f,
                    fadeOutSec = 0.1f,
                    speed = 2.0f
                ),
                outputDir = tempDir
            ) {}
            assertTrue(out.outputWav.exists())
            // 1000ms trimmed at 2.0x speed -> ~500ms
            assertTrue("Expected ~500ms output, got ${out.durationMs}", out.durationMs in 400L..620L)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `link compliance validator rejects restricted platforms and invalid urls`() = runTest {
        val validator = LinkComplianceValidator(OkHttpClient())

        val ytResult = validator.validate("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertTrue(ytResult is LinkCheckResult.RestrictedPlatform)

        val fbResult = validator.validate("https://fb.watch/abc123")
        assertTrue(fbResult is LinkCheckResult.RestrictedPlatform)

        val badResult = validator.validate("not-a-valid-url")
        assertTrue(badResult is LinkCheckResult.InvalidOrUnsupported)
    }

    @Test
    fun `home screen displays IR Music Studio branding and all 8 tools in Bangla and English`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("IR Music Studio", context.getString(R.string.app_name))

        composeRule.setContent {
            IRMusicStudioTheme(darkTheme = true) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalStrings provides stringsFor(AppLanguage.BANGLA)
                ) {
                    HomeScreen(
                        settings = StudioSettings(language = AppLanguage.BANGLA),
                        interruptedJob = null,
                        onOpenTool = {},
                        onOpenEditor = {},
                        onOpenLinkImport = {},
                        onOpenProjects = {},
                        onOpenSettings = {},
                        onQuickImportAudio = {},
                        onQuickRecordAudio = {},
                        onResumeJob = {},
                        onDismissJob = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("IR Music Studio").assertIsDisplayed()
        listOf(
            "tool_vocal_remover",
            "tool_music_remover",
            "tool_noise_remover",
            "tool_voice_enhancer",
            "tool_audio_editor",
            "tool_import_link",
            "tool_my_projects",
            "tool_settings"
        ).forEach { tag ->
            composeRule.onNodeWithTag("home_grid").performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }
    }

    private fun createSyntheticStereoWav(file: File, sampleRate: Int, durationSec: Double): File {
        val totalFrames = (sampleRate * durationSec).toInt()
        val dataBytes = totalFrames.toLong() * 4L
        BufferedOutputStream(FileOutputStream(file)).use { out ->
            WavCodec.writeHeader(out, sampleRate, 2, dataBytes)
            val buf = ByteArray(4)
            for (i in 0 until totalFrames) {
                // Center vocal sine (440 Hz) + Stereo wide music (880 Hz L, -880 Hz R)
                val vocal = 0.45 * sin(2.0 * PI * 440.0 * i / sampleRate)
                val music = 0.35 * sin(2.0 * PI * 880.0 * i / sampleRate)
                val l = ((vocal + music) * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
                val r = ((vocal - music) * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
                buf[0] = (l.toInt() and 0xFF).toByte()
                buf[1] = ((l.toInt() shr 8) and 0xFF).toByte()
                buf[2] = (r.toInt() and 0xFF).toByte()
                buf[3] = ((r.toInt() shr 8) and 0xFF).toByte()
                out.write(buf)
            }
        }
        return file
    }
}
