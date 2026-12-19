package com.example.audio

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.model.AudioTrackInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

/**
 * Decodes MP3, WAV, M4A, AAC, FLAC, and OGG audio files into disk-backed 16-bit PCM WAV
 * using Android MediaExtractor + MediaCodec streaming (zero OOM on large files).
 */
class AudioDecoder(private val context: Context) {

    fun isLowRamDevice(): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return am?.isLowRamDevice == true
    }

    fun hasSufficientStorage(requiredBytes: Long = 40L * 1024L * 1024L): Boolean {
        return WavCodec.checkFreeSpaceBytes(context.filesDir) >= requiredBytes
    }

    fun resolveDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx) ?: "Audio Track"
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Audio Track"
    }

    suspend fun importUriToWorkspace(
        uri: Uri,
        workspaceDir: File,
        onProgress: (Int) -> Unit = {}
    ): AudioTrackInfo = withContext(Dispatchers.IO) {
        if (!workspaceDir.exists()) workspaceDir.mkdirs()
        val displayName = resolveDisplayName(uri)
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val rawSourceFile = File(workspaceDir, "src_${System.currentTimeMillis()}_$safeName")

        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(rawSourceFile).use { output ->
                input.copyTo(output, bufferSize = 32768)
            }
        } ?: error("Unable to open selected audio file.")

        decodeFileToWav(rawSourceFile, displayName, workspaceDir, onProgress)
    }

    suspend fun decodeFileToWav(
        sourceFile: File,
        title: String,
        workspaceDir: File,
        onProgress: (Int) -> Unit = {}
    ): AudioTrackInfo = withContext(Dispatchers.IO) {
        if (!workspaceDir.exists()) workspaceDir.mkdirs()
        val pcmWavFile = File(workspaceDir, "pcm_${System.currentTimeMillis()}.wav")

        // Fast-path if already standard 16-bit PCM WAV
        if (sourceFile.extension.equals("wav", ignoreCase = true)) {
            val fastWav = runCatching { WavCodec.parseHeader(sourceFile) }.getOrNull()
            if (fastWav != null && fastWav.bitsPerSample == 16 && fastWav.channels in 1..2) {
                sourceFile.copyTo(pcmWavFile, overwrite = true)
                onProgress(100)
                val waveform = WavCodec.extractWaveform(pcmWavFile)
                return@withContext AudioTrackInfo(
                    title = title,
                    sourcePath = sourceFile.absolutePath,
                    pcmPath = pcmWavFile.absolutePath,
                    durationMs = fastWav.durationMs,
                    sampleRate = fastWav.sampleRate,
                    channels = fastWav.channels,
                    fileSizeBytes = sourceFile.length(),
                    waveform = waveform
                )
            }
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(sourceFile.absolutePath)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }
            require(audioTrackIndex >= 0 && format != null) { "No audio track found in file." }
            extractor.selectTrack(audioTrackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else 0L

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            BufferedOutputStream(FileOutputStream(pcmWavFile), 65536).use { out ->
                // Placeholder 44-byte WAV header
                WavCodec.writeHeader(out, sampleRate, channels, 0L)

                val bufferInfo = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false
                val timeoutUs = 10_000L

                while (!sawOutputEos) {
                    coroutineContext.ensureActive()
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(timeoutUs)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                sawInputEos = true
                            } else {
                                val pts = extractor.sampleTime
                                codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                if (durationUs > 0) {
                                    onProgress(((pts * 95L) / durationUs).toInt().coerceIn(0, 95))
                                }
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                    when {
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val chunk = ByteArray(bufferInfo.size)
                                outBuf.get(chunk)
                                // Handle float PCM output if codec outputs 32-bit float on newer APIs
                                val outFormat = codec.outputFormat
                                val encoding = if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                    outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                } else {
                                    android.media.AudioFormat.ENCODING_PCM_16BIT
                                }
                                if (encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT) {
                                    val floatBuf = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                    val pcm16 = ByteArray(floatBuf.remaining() * 2)
                                    val outShort = ByteBuffer.wrap(pcm16).order(ByteOrder.LITTLE_ENDIAN)
                                    while (floatBuf.hasRemaining()) {
                                        val s = (floatBuf.get().coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                                        outShort.putShort(s)
                                    }
                                    out.write(pcm16)
                                } else {
                                    out.write(chunk)
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val newFmt = codec.outputFormat
                            sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        }
                    }
                }
            }

            WavCodec.finalizeHeader(pcmWavFile, sampleRate, channels)
            onProgress(100)
            val parsed = WavCodec.parseHeader(pcmWavFile)
            val waveform = WavCodec.extractWaveform(pcmWavFile)
            AudioTrackInfo(
                title = title,
                sourcePath = sourceFile.absolutePath,
                pcmPath = pcmWavFile.absolutePath,
                durationMs = parsed.durationMs,
                sampleRate = sampleRate,
                channels = channels,
                fileSizeBytes = sourceFile.length(),
                waveform = waveform
            )
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
