package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.domain.model.ExportFormat
import com.example.domain.model.ExportQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * Exports processed WAV stems to WAV (Lossless), M4A (Hardware AAC 128/192/320 kbps),
 * or FLAC (Lossless on API 27+) and writes cleanly to MediaStore Music/IR Music Studio or SAF URI.
 */
class AudioExporter(private val context: Context) {

    data class ExportResult(
        val savedUri: Uri,
        val displayFileName: String,
        val actualFormat: ExportFormat,
        val note: String? = null
    )

    suspend fun exportToMediaStore(
        wavSource: File,
        baseName: String,
        format: ExportFormat,
        quality: ExportQuality
    ): ExportResult = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val (encodedFile, actualFormat, note) = encodeToTempFile(wavSource, baseName, format, quality, tempDir)
        val finalName = encodedFile.name

        val savedUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, finalName)
                put(MediaStore.Audio.Media.MIME_TYPE, actualFormat.mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/IR Music Studio")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values)
                ?: error("Unable to create MediaStore audio entry")
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(encodedFile).use { input ->
                    input.copyTo(out, bufferSize = 32768)
                }
            }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } else {
            val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "IR Music Studio")
                .apply { mkdirs() }
            val dest = File(outDir, finalName)
            encodedFile.copyTo(dest, overwrite = true)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
        }

        ExportResult(
            savedUri = savedUri,
            displayFileName = finalName,
            actualFormat = actualFormat,
            note = note
        )
    }

    suspend fun exportToSafUri(
        wavSource: File,
        targetUri: Uri,
        baseName: String,
        format: ExportFormat,
        quality: ExportQuality
    ): ExportResult = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val (encodedFile, actualFormat, note) = encodeToTempFile(wavSource, baseName, format, quality, tempDir)
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
            FileInputStream(encodedFile).use { input ->
                input.copyTo(out, bufferSize = 32768)
            }
        } ?: error("Cannot write to selected destination")

        ExportResult(
            savedUri = targetUri,
            displayFileName = encodedFile.name,
            actualFormat = actualFormat,
            note = note
        )
    }

    suspend fun createShareUri(
        wavSource: File,
        baseName: String,
        format: ExportFormat,
        quality: ExportQuality
    ): Pair<Uri, ExportFormat> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val (encodedFile, actualFormat, _) = encodeToTempFile(wavSource, baseName, format, quality, tempDir)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", encodedFile)
        uri to actualFormat
    }

    private fun encodeToTempFile(
        wavSource: File,
        baseName: String,
        requestedFormat: ExportFormat,
        quality: ExportQuality,
        tempDir: File
    ): Triple<File, ExportFormat, String?> {
        val cleanName = baseName.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "IR_Studio_Audio" }
        return when (requestedFormat) {
            ExportFormat.WAV -> {
                val out = File(tempDir, "$cleanName.wav")
                wavSource.copyTo(out, overwrite = true)
                Triple(out, ExportFormat.WAV, null)
            }
            ExportFormat.M4A -> {
                val out = File(tempDir, "$cleanName.m4a")
                encodeWavToAacM4a(wavSource, out, quality.bitrateKbps * 1000)
                Triple(out, ExportFormat.M4A, null)
            }
            ExportFormat.FLAC -> {
                val out = File(tempDir, "$cleanName.flac")
                val flacSuccess = runCatching {
                    encodeWavToFlac(wavSource, out)
                    out.exists() && out.length() > 64L
                }.getOrDefault(false)
                if (flacSuccess) {
                    Triple(out, ExportFormat.FLAC, null)
                } else {
                    val wavOut = File(tempDir, "$cleanName.wav")
                    wavSource.copyTo(wavOut, overwrite = true)
                    Triple(wavOut, ExportFormat.WAV, "FLAC encoder unavailable on device; exported lossless WAV instead.")
                }
            }
            ExportFormat.MP3 -> {
                // Offline fallback to high-compatibility M4A AAC unless cloud backend already produced MP3
                val out = File(tempDir, "$cleanName.m4a")
                encodeWavToAacM4a(wavSource, out, quality.bitrateKbps * 1000)
                Triple(
                    out,
                    ExportFormat.M4A,
                    "Offline device encoder exported AAC (.m4a) at ${quality.bitrateKbps} kbps. Enable Online FastAPI Server for native MP3 encoding."
                )
            }
        }
    }

    private fun encodeWavToAacM4a(wavFile: File, outM4a: File, bitrateBps: Int) {
        val fmt = WavCodec.parseHeader(wavFile)
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            fmt.sampleRate,
            fmt.channels
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outM4a.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var trackIndex = -1

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            BufferedInputStream(FileInputStream(wavFile), 32768).use { bis ->
                var skipped = 0L
                while (skipped < fmt.dataOffset) {
                    val s = bis.skip(fmt.dataOffset - skipped)
                    if (s <= 0) break
                    skipped += s
                }

                val bufferInfo = MediaCodec.BufferInfo()
                val readBuf = ByteArray(4096)
                var inputDone = false
                var outputDone = false
                var totalFramesSent = 0L
                val bytesPerFrame = fmt.channels * 2

                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            inBuf.clear()
                            val maxRead = minOf(readBuf.size, inBuf.remaining())
                            val read = bis.read(readBuf, 0, maxRead)
                            if (read <= 0) {
                                val ptsUs = (totalFramesSent * 1_000_000L) / fmt.sampleRate
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                inBuf.put(readBuf, 0, read)
                                val ptsUs = (totalFramesSent * 1_000_000L) / fmt.sampleRate
                                totalFramesSent += read / bytesPerFrame
                                codec.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun encodeWavToFlac(wavFile: File, outFlac: File) {
        val fmt = WavCodec.parseHeader(wavFile)
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_FLAC,
            fmt.sampleRate,
            fmt.channels
        ).apply {
            setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_FLAC)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            FileOutputStream(outFlac).use { fos ->
                BufferedInputStream(FileInputStream(wavFile), 32768).use { bis ->
                    var skipped = 0L
                    while (skipped < fmt.dataOffset) {
                        val s = bis.skip(fmt.dataOffset - skipped)
                        if (s <= 0) break
                        skipped += s
                    }
                    val info = MediaCodec.BufferInfo()
                    val readBuf = ByteArray(4096)
                    var inDone = false
                    var outDone = false
                    while (!outDone) {
                        if (!inDone) {
                            val inIdx = codec.dequeueInputBuffer(10_000L)
                            if (inIdx >= 0) {
                                val buf = codec.getInputBuffer(inIdx)!!
                                buf.clear()
                                val r = bis.read(readBuf, 0, minOf(readBuf.size, buf.remaining()))
                                if (r <= 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inDone = true
                                } else {
                                    buf.put(readBuf, 0, r)
                                    codec.queueInputBuffer(inIdx, 0, r, 0L, 0)
                                }
                            }
                        }
                        val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                        if (outIdx >= 0) {
                            val outBuf: ByteBuffer? = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val chunk = ByteArray(info.size)
                                outBuf.get(chunk)
                                fos.write(chunk)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outDone = true
                            }
                        }
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
    }
}
