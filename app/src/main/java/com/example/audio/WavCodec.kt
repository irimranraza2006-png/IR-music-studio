package com.example.audio

import android.os.StatFs
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class WavFormat(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val dataOffset: Long,
    val dataSizeBytes: Long
) {
    val durationMs: Long
        get() {
            val bytesPerSec = sampleRate.toLong() * channels * (bitsPerSample / 8)
            return if (bytesPerSec > 0) (dataSizeBytes * 1000L) / bytesPerSec else 0L
        }
}

object WavCodec {

    fun parseHeader(file: File): WavFormat {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(12)
            raf.readFully(header)
            val riff = String(header, 0, 4, Charsets.US_ASCII)
            val wave = String(header, 8, 4, Charsets.US_ASCII)
            require(riff == "RIFF" && wave == "WAVE") { "Not a valid WAV file" }

            var sampleRate = 44100
            var channels = 2
            var bitsPerSample = 16
            var dataOffset = 44L
            var dataSize = max(0L, file.length() - 44L)

            var pos = 12L
            val chunkHeader = ByteArray(8)
            while (pos + 8 <= raf.length()) {
                raf.seek(pos)
                raf.readFully(chunkHeader)
                val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (chunkId == "fmt ") {
                    val fmtBytes = ByteArray(min(chunkSize.toInt(), 40))
                    raf.readFully(fmtBytes)
                    val bb = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
                    bb.short // audioFormat
                    channels = bb.short.toInt() and 0xFFFF
                    sampleRate = bb.int
                    bb.int // byteRate
                    bb.short // blockAlign
                    bitsPerSample = bb.short.toInt() and 0xFFFF
                } else if (chunkId == "data") {
                    dataOffset = pos + 8L
                    dataSize = min(chunkSize, max(0L, file.length() - dataOffset))
                    break
                }
                pos += 8L + chunkSize + (chunkSize and 1L)
            }
            return WavFormat(sampleRate, channels, bitsPerSample, dataOffset, dataSize)
        }
    }

    fun writeHeader(out: OutputStream, sampleRate: Int, channels: Int, dataSizeBytes: Long) {
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val totalDataLen = dataSizeBytes + 36L
        val buffer = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(totalDataLen.toInt())
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16) // PCM chunk size
        buffer.putShort(1) // PCM format
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(byteRate)
        buffer.putShort(blockAlign)
        buffer.putShort(bitsPerSample.toShort())
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSizeBytes.toInt())
        out.write(buffer.array())
    }

    fun finalizeHeader(file: File, sampleRate: Int, channels: Int) {
        val dataSize = max(0L, file.length() - 44L)
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            val buffer = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            val byteRate = sampleRate * channels * 2
            val blockAlign = (channels * 2).toShort()
            buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
            buffer.putInt((dataSize + 36L).toInt())
            buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
            buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
            buffer.putInt(16)
            buffer.putShort(1)
            buffer.putShort(channels.toShort())
            buffer.putInt(sampleRate)
            buffer.putInt(byteRate)
            buffer.putShort(blockAlign)
            buffer.putShort(16)
            buffer.put("data".toByteArray(Charsets.US_ASCII))
            buffer.putInt(dataSize.toInt())
            raf.write(buffer.array())
        }
    }

    /**
     * Extracts downsampled peak amplitude envelope (0.05f .. 1.0f) by streaming the WAV file.
     */
    fun extractWaveform(wavFile: File, barsCount: Int = 140): List<Float> {
        if (!wavFile.exists() || wavFile.length() <= 44L) return List(barsCount) { 0.1f }
        val fmt = parseHeader(wavFile)
        val totalSamples = (fmt.dataSizeBytes / 2L).coerceAtLeast(1L)
        val samplesPerBar = (totalSamples / barsCount).coerceAtLeast(1L)
        val peaks = FloatArray(barsCount)

        BufferedInputStream(FileInputStream(wavFile), 32768).use { bis ->
            var skipped = 0L
            while (skipped < fmt.dataOffset) {
                val s = bis.skip(fmt.dataOffset - skipped)
                if (s <= 0) break
                skipped += s
            }
            val buf = ByteArray(16384)
            var sampleIdx = 0L
            var barIdx = 0
            var currentPeak = 0f
            while (barIdx < barsCount) {
                val read = bis.read(buf)
                if (read <= 1) break
                val evenRead = read and 1.inv()
                var i = 0
                while (i < evenRead && barIdx < barsCount) {
                    val s = ((buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)).toShort()
                    val amp = abs(s.toInt()) / 32768f
                    if (amp > currentPeak) currentPeak = amp
                    sampleIdx++
                    if (sampleIdx >= samplesPerBar) {
                        peaks[barIdx] = currentPeak
                        barIdx++
                        sampleIdx = 0L
                        currentPeak = 0f
                    }
                    i += 2
                }
            }
            if (barIdx < barsCount) {
                peaks[barIdx] = currentPeak
            }
        }
        val maxPeak = peaks.maxOrNull()?.takeIf { it > 0.01f } ?: 1f
        return peaks.map { (it / maxPeak).coerceIn(0.06f, 1.0f) }
    }

    fun waveformToCsv(values: List<Float>): String =
        values.joinToString(",") { "%.3f".format(it) }

    fun csvToWaveform(csv: String): List<Float> =
        csv.split(",").mapNotNull { it.toFloatOrNull() }.ifEmpty { List(100) { 0.15f } }

    fun checkFreeSpaceBytes(dir: File): Long {
        return runCatching {
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes
        }.getOrDefault(Long.MAX_VALUE)
    }
}
