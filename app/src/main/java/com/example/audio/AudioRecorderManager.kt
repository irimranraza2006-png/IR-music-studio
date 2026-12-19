package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

class AudioRecorderManager {
    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    private var recordJob: Job? = null
    private var outputFile: File? = null

    @SuppressLint("MissingPermission")
    fun startRecording(scope: CoroutineScope, workspaceDir: File) {
        if (_isRecording.value) return
        if (!workspaceDir.exists()) workspaceDir.mkdirs()

        val sampleRate = 44100
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )

        val file = File(workspaceDir, "rec_${System.currentTimeMillis()}.wav")
        outputFile = file
        _isRecording.value = true
        _elapsedMs.value = 0L

        recordJob = scope.launch(Dispatchers.IO) {
            val startedAt = System.currentTimeMillis()
            val buf = ByteArray(minBuf)
            try {
                recorder.startRecording()
                BufferedOutputStream(FileOutputStream(file), 32768).use { out ->
                    WavCodec.writeHeader(out, sampleRate, 1, 0L)
                    while (isActive && _isRecording.value) {
                        val read = recorder.read(buf, 0, buf.size)
                        if (read > 0) {
                            out.write(buf, 0, read)
                            var peak = 0
                            var i = 0
                            while (i + 1 < read) {
                                val s = ((buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)).toShort()
                                val a = abs(s.toInt())
                                if (a > peak) peak = a
                                i += 2
                            }
                            _amplitude.value = (peak / 32768f).coerceIn(0f, 1f)
                            _elapsedMs.value = System.currentTimeMillis() - startedAt
                        }
                    }
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                if (file.exists() && file.length() > 44L) {
                    WavCodec.finalizeHeader(file, sampleRate, 1)
                }
                _amplitude.value = 0f
                _isRecording.value = false
            }
        }
    }

    suspend fun stopRecording(): File? {
        _isRecording.value = false
        recordJob?.join()
        recordJob = null
        return outputFile?.takeIf { it.exists() && it.length() > 44L }
    }
}
