package com.example.audio

import com.example.domain.model.ProcessingTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real streaming On-Device DSP & Spectral AI-style Separation Engine.
 * Processes 16-bit PCM WAV files chunk-by-chunk with STFT Overlap-Add to keep RAM usage minimal.
 */
class AudioSeparationEngine {

    data class SeparationOutput(
        val primaryWav: File,
        val secondaryWav: File? = null,
        val primaryWaveform: List<Float>,
        val durationMs: Long
    )

    suspend fun process(
        inputWav: File,
        outputDir: File,
        tool: ProcessingTool,
        lowRamMode: Boolean,
        onProgress: suspend (Int, String) -> Unit
    ): SeparationOutput = withContext(Dispatchers.Default) {
        if (!outputDir.exists()) outputDir.mkdirs()
        val fmt = WavCodec.parseHeader(inputWav)
        val fftSize = if (lowRamMode) 1024 else 2048
        val hopSize = fftSize / 2
        val stamp = System.currentTimeMillis()
        val primaryFile = File(outputDir, "${tool.id}_primary_$stamp.wav")
        val secondaryFile = if (tool == ProcessingTool.BOTH_STEMS) {
            File(outputDir, "${tool.id}_secondary_$stamp.wav")
        } else null

        when (tool) {
            ProcessingTool.VOCAL_REMOVER,
            ProcessingTool.MUSIC_REMOVER,
            ProcessingTool.BOTH_STEMS -> {
                runSpectralSeparation(
                    inputWav = inputWav,
                    fmt = fmt,
                    primaryOut = primaryFile,
                    secondaryOut = secondaryFile,
                    tool = tool,
                    fftSize = fftSize,
                    hopSize = hopSize,
                    onProgress = onProgress
                )
            }
            ProcessingTool.NOISE_REMOVER -> {
                runSpectralNoiseReduction(
                    inputWav = inputWav,
                    fmt = fmt,
                    outputWav = primaryFile,
                    fftSize = fftSize,
                    hopSize = hopSize,
                    onProgress = onProgress
                )
            }
            ProcessingTool.VOICE_ENHANCER -> {
                runVoiceEnhancer(
                    inputWav = inputWav,
                    fmt = fmt,
                    outputWav = primaryFile,
                    onProgress = onProgress
                )
            }
            ProcessingTool.AUDIO_EDITOR -> {
                inputWav.copyTo(primaryFile, overwrite = true)
            }
        }

        val waveform = WavCodec.extractWaveform(primaryFile)
        val outFmt = WavCodec.parseHeader(primaryFile)
        SeparationOutput(
            primaryWav = primaryFile,
            secondaryWav = secondaryFile,
            primaryWaveform = waveform,
            durationMs = outFmt.durationMs
        )
    }

    private suspend fun runSpectralSeparation(
        inputWav: File,
        fmt: WavFormat,
        primaryOut: File,
        secondaryOut: File?,
        tool: ProcessingTool,
        fftSize: Int,
        hopSize: Int,
        onProgress: suspend (Int, String) -> Unit
    ) {
        val window = FftProcessor.hannWindow(fftSize)
        val channels = fmt.channels
        val sampleRate = fmt.sampleRate.toFloat()
        val totalFrames = (fmt.dataSizeBytes / (2L * channels)).coerceAtLeast(1L)

        // Stereo overlap-add buffers
        val inRingL = FloatArray(fftSize)
        val inRingR = FloatArray(fftSize)
        val outAccPrimL = FloatArray(fftSize)
        val outAccPrimR = FloatArray(fftSize)
        val outAccSecL = if (secondaryOut != null) FloatArray(fftSize) else null
        val outAccSecR = if (secondaryOut != null) FloatArray(fftSize) else null

        val reL = FloatArray(fftSize)
        val imL = FloatArray(fftSize)
        val reR = FloatArray(fftSize)
        val imR = FloatArray(fftSize)
        val reVoc = FloatArray(fftSize)
        val imVoc = FloatArray(fftSize)
        val reInstL = FloatArray(fftSize)
        val imInstL = FloatArray(fftSize)
        val reInstR = FloatArray(fftSize)
        val imInstR = FloatArray(fftSize)

        val hopBytes = hopSize * channels * 2
        val readBuf = ByteArray(hopBytes)
        val writeBufPrim = ByteArray(hopBytes)
        val writeBufSec = if (secondaryOut != null) ByteArray(hopBytes) else null

        BufferedInputStream(FileInputStream(inputWav), 65536).use { bis ->
            var skipped = 0L
            while (skipped < fmt.dataOffset) {
                val s = bis.skip(fmt.dataOffset - skipped)
                if (s <= 0) break
                skipped += s
            }
            BufferedOutputStream(FileOutputStream(primaryOut), 65536).use { outPrim ->
                WavCodec.writeHeader(outPrim, fmt.sampleRate, channels, 0L)
                val outSec = secondaryOut?.let { BufferedOutputStream(FileOutputStream(it), 65536) }
                if (outSec != null) {
                    WavCodec.writeHeader(outSec, fmt.sampleRate, channels, 0L)
                }

                try {
                    var processedFrames = 0L
                    var lastReportedPct = -1
                    var firstHop = true

                    while (true) {
                        coroutineContext.ensureActive()
                        val bytesRead = readExactOrEof(bis, readBuf)
                        if (bytesRead <= 0) break

                        // Shift input ring left by hopSize
                        System.arraycopy(inRingL, hopSize, inRingL, 0, fftSize - hopSize)
                        System.arraycopy(inRingR, hopSize, inRingR, 0, fftSize - hopSize)

                        val framesInChunk = bytesRead / (2 * channels)
                        for (i in 0 until hopSize) {
                            if (i < framesInChunk) {
                                val base = i * channels * 2
                                val sL = ((readBuf[base].toInt() and 0xFF) or (readBuf[base + 1].toInt() shl 8)).toShort()
                                val fL = sL / 32768f
                                val fR = if (channels == 2) {
                                    val sR = ((readBuf[base + 2].toInt() and 0xFF) or (readBuf[base + 3].toInt() shl 8)).toShort()
                                    sR / 32768f
                                } else fL
                                inRingL[fftSize - hopSize + i] = fL
                                inRingR[fftSize - hopSize + i] = fR
                            } else {
                                inRingL[fftSize - hopSize + i] = 0f
                                inRingR[fftSize - hopSize + i] = 0f
                            }
                        }

                        // Window and FFT
                        for (i in 0 until fftSize) {
                            reL[i] = inRingL[i] * window[i]
                            imL[i] = 0f
                            reR[i] = inRingR[i] * window[i]
                            imR[i] = 0f
                        }
                        FftProcessor.fft(reL, imL)
                        FftProcessor.fft(reR, imR)

                        // Spectral Mid-Side + Vocal Formant Wiener Soft Mask
                        for (k in 0 until fftSize) {
                            val binIdx = if (k <= fftSize / 2) k else fftSize - k
                            val freq = (binIdx * sampleRate) / fftSize

                            val midR = 0.5f * (reL[k] + reR[k])
                            val midI = 0.5f * (imL[k] + imR[k])
                            val sideR = 0.5f * (reL[k] - reR[k])
                            val sideI = 0.5f * (imL[k] - imR[k])

                            val midPow = midR * midR + midI * midI + 1e-12f
                            val sidePow = sideR * sideR + sideI * sideI + 1e-12f

                            // Center dominance ratio in [0..1]
                            val centerRatio = if (channels == 2) {
                                (midPow / (midPow + sidePow * 1.45f)).coerceIn(0f, 1f)
                            } else {
                                // Mono source fallback: spectral vocal band prominence
                                if (freq in 140f..4600f) 0.78f else 0.15f
                            }

                            // Vocal frequency band weight (strongest 160 Hz - 4.8 kHz, soft rolloff outside)
                            val bandWeight = when {
                                freq < 85f -> 0.04f
                                freq < 180f -> 0.04f + 0.76f * ((freq - 85f) / 95f)
                                freq <= 4200f -> 1.0f
                                freq <= 7500f -> 1.0f - 0.75f * ((freq - 4200f) / 3300f)
                                else -> 0.25f
                            }

                            // Wiener-like soft vocal mask
                            val rawMask = (centerRatio * bandWeight)
                            val vocalMask = (rawMask * rawMask * 1.25f).coerceIn(0.02f, 0.98f)
                            val instMask = (1f - vocalMask).coerceIn(0.05f, 1.0f)

                            // Vocal output: center-weighted spectral mask
                            reVoc[k] = midR * vocalMask
                            imVoc[k] = midI * vocalMask

                            // Instrumental output: preserve stereo side + attenuated center + sub-bass
                            if (channels == 2) {
                                reInstL[k] = sideR + midR * instMask
                                imInstL[k] = sideI + midI * instMask
                                reInstR[k] = -sideR + midR * instMask
                                imInstR[k] = -sideI + midI * instMask
                            } else {
                                reInstL[k] = reL[k] * instMask
                                imInstL[k] = imL[k] * instMask
                                reInstR[k] = reInstL[k]
                                imInstR[k] = imInstL[k]
                            }
                        }

                        // Inverse FFT depending on tool
                        when (tool) {
                            ProcessingTool.VOCAL_REMOVER -> {
                                FftProcessor.ifft(reInstL, imInstL)
                                if (channels == 2) FftProcessor.ifft(reInstR, imInstR)
                                overlapAddWrite(
                                    reInstL, if (channels == 2) reInstR else reInstL,
                                    window, outAccPrimL, outAccPrimR, hopSize, fftSize, channels, writeBufPrim
                                )
                                if (!firstHop) {
                                    outPrim.write(writeBufPrim, 0, framesInChunk * channels * 2)
                                }
                            }
                            ProcessingTool.MUSIC_REMOVER -> {
                                FftProcessor.ifft(reVoc, imVoc)
                                overlapAddWrite(
                                    reVoc, reVoc,
                                    window, outAccPrimL, outAccPrimR, hopSize, fftSize, channels, writeBufPrim
                                )
                                if (!firstHop) {
                                    outPrim.write(writeBufPrim, 0, framesInChunk * channels * 2)
                                }
                            }
                            ProcessingTool.BOTH_STEMS -> {
                                FftProcessor.ifft(reVoc, imVoc)
                                FftProcessor.ifft(reInstL, imInstL)
                                if (channels == 2) FftProcessor.ifft(reInstR, imInstR)
                                // Primary = Vocal
                                overlapAddWrite(
                                    reVoc, reVoc,
                                    window, outAccPrimL, outAccPrimR, hopSize, fftSize, channels, writeBufPrim
                                )
                                // Secondary = Instrumental
                                overlapAddWrite(
                                    reInstL, if (channels == 2) reInstR else reInstL,
                                    window, outAccSecL!!, outAccSecR!!, hopSize, fftSize, channels, writeBufSec!!
                                )
                                if (!firstHop) {
                                    outPrim.write(writeBufPrim, 0, framesInChunk * channels * 2)
                                    outSec?.write(writeBufSec, 0, framesInChunk * channels * 2)
                                }
                            }
                            else -> Unit
                        }

                        firstHop = false
                        processedFrames += framesInChunk
                        val pct = ((processedFrames * 98L) / totalFrames).toInt().coerceIn(1, 98)
                        if (pct != lastReportedPct && pct % 2 == 0) {
                            lastReportedPct = pct
                            onProgress(pct, "STFT Spectral Separation ($pct%)")
                        }
                    }

                    // Flush remaining half-window tail
                    val tailBytes = hopSize * channels * 2
                    for (i in 0 until hopSize) {
                        val l = (tanh(outAccPrimL[i] * 0.95f) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                        val idx = i * channels * 2
                        writeBufPrim[idx] = (l.toInt() and 0xFF).toByte()
                        writeBufPrim[idx + 1] = ((l.toInt() shr 8) and 0xFF).toByte()
                        if (channels == 2) {
                            val r = (tanh(outAccPrimR[i] * 0.95f) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                            writeBufPrim[idx + 2] = (r.toInt() and 0xFF).toByte()
                            writeBufPrim[idx + 3] = ((r.toInt() shr 8) and 0xFF).toByte()
                        }
                    }
                    outPrim.write(writeBufPrim, 0, tailBytes)

                    if (outSec != null && outAccSecL != null && outAccSecR != null && writeBufSec != null) {
                        for (i in 0 until hopSize) {
                            val l = (tanh(outAccSecL[i] * 0.95f) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                            val idx = i * channels * 2
                            writeBufSec[idx] = (l.toInt() and 0xFF).toByte()
                            writeBufSec[idx + 1] = ((l.toInt() shr 8) and 0xFF).toByte()
                            if (channels == 2) {
                                val r = (tanh(outAccSecR[i] * 0.95f) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                                writeBufSec[idx + 2] = (r.toInt() and 0xFF).toByte()
                                writeBufSec[idx + 3] = ((r.toInt() shr 8) and 0xFF).toByte()
                            }
                        }
                        outSec.write(writeBufSec, 0, tailBytes)
                    }
                } finally {
                    outSec?.flush()
                    outSec?.close()
                }
            }
        }
        WavCodec.finalizeHeader(primaryOut, fmt.sampleRate, channels)
        secondaryOut?.let { WavCodec.finalizeHeader(it, fmt.sampleRate, channels) }
        onProgress(100, "Separation Complete")
    }

    private fun overlapAddWrite(
        frameL: FloatArray,
        frameR: FloatArray,
        window: FloatArray,
        accL: FloatArray,
        accR: FloatArray,
        hopSize: Int,
        fftSize: Int,
        channels: Int,
        outBytes: ByteArray
    ) {
        // Normalization factor for 50% Hann overlap-add is ~1.0 (sum of squared Hann = 1.0)
        for (i in 0 until fftSize) {
            accL[i] += frameL[i] * window[i]
            accR[i] += frameR[i] * window[i]
        }
        for (i in 0 until hopSize) {
            val idx = i * channels * 2
            val sL = (tanh(accL[i]) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            outBytes[idx] = (sL.toInt() and 0xFF).toByte()
            outBytes[idx + 1] = ((sL.toInt() shr 8) and 0xFF).toByte()
            if (channels == 2) {
                val sR = (tanh(accR[i]) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                outBytes[idx + 2] = (sR.toInt() and 0xFF).toByte()
                outBytes[idx + 3] = ((sR.toInt() shr 8) and 0xFF).toByte()
            }
        }
        System.arraycopy(accL, hopSize, accL, 0, fftSize - hopSize)
        System.arraycopy(accR, hopSize, accR, 0, fftSize - hopSize)
        java.util.Arrays.fill(accL, fftSize - hopSize, fftSize, 0f)
        java.util.Arrays.fill(accR, fftSize - hopSize, fftSize, 0f)
    }

    /**
     * Two-pass streaming Spectral Subtraction + Soft Noise Gate.
     */
    private suspend fun runSpectralNoiseReduction(
        inputWav: File,
        fmt: WavFormat,
        outputWav: File,
        fftSize: Int,
        hopSize: Int,
        onProgress: suspend (Int, String) -> Unit
    ) {
        val window = FftProcessor.hannWindow(fftSize)
        val channels = fmt.channels
        val totalFrames = (fmt.dataSizeBytes / (2L * channels)).coerceAtLeast(1L)

        // Pass 1: Estimate noise floor magnitude from quietest frames
        onProgress(5, "Profiling background noise floor...")
        val noiseProfile = FloatArray(fftSize) { Float.MAX_VALUE }
        val tmpRe = FloatArray(fftSize)
        val tmpIm = FloatArray(fftSize)
        val sampleHopBytes = hopSize * channels * 2
        val buf = ByteArray(sampleHopBytes)
        val ring = FloatArray(fftSize)

        BufferedInputStream(FileInputStream(inputWav), 65536).use { bis ->
            skipToData(bis, fmt.dataOffset)
            var frameCount = 0
            while (true) {
                coroutineContext.ensureActive()
                val read = readExactOrEof(bis, buf)
                if (read <= 0) break
                val framesInChunk = read / (2 * channels)
                System.arraycopy(ring, hopSize, ring, 0, fftSize - hopSize)
                for (i in 0 until hopSize) {
                    ring[fftSize - hopSize + i] = if (i < framesInChunk) {
                        val base = i * channels * 2
                        val sL = ((buf[base].toInt() and 0xFF) or (buf[base + 1].toInt() shl 8)).toShort()
                        sL / 32768f
                    } else 0f
                }
                for (i in 0 until fftSize) {
                    tmpRe[i] = ring[i] * window[i]
                    tmpIm[i] = 0f
                }
                FftProcessor.fft(tmpRe, tmpIm)
                val frameEnergy = tmpRe.indices.sumOf { (tmpRe[it] * tmpRe[it] + tmpIm[it] * tmpIm[it]).toDouble() }
                if (frameEnergy > 1e-6) {
                    for (k in 0 until fftSize) {
                        val mag = FftProcessor.magnitude(tmpRe[k], tmpIm[k])
                        // Running minimum smoothed percentile estimate
                        noiseProfile[k] = min(noiseProfile[k], mag * 1.15f + 1e-5f)
                    }
                }
                frameCount++
                if (frameCount % 60 == 0) {
                    val p = ((frameCount * hopSize.toLong() * 25L) / totalFrames).toInt().coerceIn(5, 25)
                    onProgress(p, "Analyzing noise floor ($p%)")
                }
            }
        }
        for (k in noiseProfile.indices) {
            if (noiseProfile[k] == Float.MAX_VALUE) noiseProfile[k] = 0.002f
        }

        // Pass 2: Spectral Subtraction with oversubtraction & spectral floor
        val inRingL = FloatArray(fftSize)
        val inRingR = FloatArray(fftSize)
        val accL = FloatArray(fftSize)
        val accR = FloatArray(fftSize)
        val reL = FloatArray(fftSize)
        val imL = FloatArray(fftSize)
        val reR = FloatArray(fftSize)
        val imR = FloatArray(fftSize)
        val outBytes = ByteArray(sampleHopBytes)

        BufferedInputStream(FileInputStream(inputWav), 65536).use { bis ->
            skipToData(bis, fmt.dataOffset)
            BufferedOutputStream(FileOutputStream(outputWav), 65536).use { out ->
                WavCodec.writeHeader(out, fmt.sampleRate, channels, 0L)
                var processed = 0L
                var firstHop = true
                var lastPct = 25

                while (true) {
                    coroutineContext.ensureActive()
                    val read = readExactOrEof(bis, buf)
                    if (read <= 0) break
                    val framesInChunk = read / (2 * channels)
                    System.arraycopy(inRingL, hopSize, inRingL, 0, fftSize - hopSize)
                    System.arraycopy(inRingR, hopSize, inRingR, 0, fftSize - hopSize)
                    for (i in 0 until hopSize) {
                        if (i < framesInChunk) {
                            val base = i * channels * 2
                            val sL = ((buf[base].toInt() and 0xFF) or (buf[base + 1].toInt() shl 8)).toShort()
                            inRingL[fftSize - hopSize + i] = sL / 32768f
                            inRingR[fftSize - hopSize + i] = if (channels == 2) {
                                val sR = ((buf[base + 2].toInt() and 0xFF) or (buf[base + 3].toInt() shl 8)).toShort()
                                sR / 32768f
                            } else inRingL[fftSize - hopSize + i]
                        } else {
                            inRingL[fftSize - hopSize + i] = 0f
                            inRingR[fftSize - hopSize + i] = 0f
                        }
                    }

                    for (i in 0 until fftSize) {
                        reL[i] = inRingL[i] * window[i]; imL[i] = 0f
                        reR[i] = inRingR[i] * window[i]; imR[i] = 0f
                    }
                    FftProcessor.fft(reL, imL)
                    if (channels == 2) FftProcessor.fft(reR, imR)

                    val alpha = 1.65f
                    val floorRatio = 0.08f
                    for (k in 0 until fftSize) {
                        val magL = FftProcessor.magnitude(reL[k], imL[k]).coerceAtLeast(1e-8f)
                        val cleanMagL = max(magL - alpha * noiseProfile[k], floorRatio * magL)
                        val gainL = (cleanMagL / magL).coerceIn(0.05f, 1.0f)
                        reL[k] *= gainL; imL[k] *= gainL

                        if (channels == 2) {
                            val magR = FftProcessor.magnitude(reR[k], imR[k]).coerceAtLeast(1e-8f)
                            val cleanMagR = max(magR - alpha * noiseProfile[k], floorRatio * magR)
                            val gainR = (cleanMagR / magR).coerceIn(0.05f, 1.0f)
                            reR[k] *= gainR; imR[k] *= gainR
                        }
                    }

                    FftProcessor.ifft(reL, imL)
                    if (channels == 2) FftProcessor.ifft(reR, imR)
                    overlapAddWrite(
                        reL, if (channels == 2) reR else reL,
                        window, accL, accR, hopSize, fftSize, channels, outBytes
                    )
                    if (!firstHop) {
                        out.write(outBytes, 0, framesInChunk * channels * 2)
                    }
                    firstHop = false
                    processed += framesInChunk
                    val pct = (25 + ((processed * 73L) / totalFrames)).toInt().coerceIn(25, 98)
                    if (pct != lastPct && pct % 3 == 0) {
                        lastPct = pct
                        onProgress(pct, "Cleaning background noise ($pct%)")
                    }
                }
            }
        }
        WavCodec.finalizeHeader(outputWav, fmt.sampleRate, channels)
        onProgress(100, "Noise Reduction Complete")
    }

    /**
     * Multi-band Broadcast Voice Enhancer:
     * 80Hz High-Pass -> +2.5dB Warmth (220Hz) -> +4dB Presence (2.8kHz) -> -3dB De-esser (6.5kHz) -> Soft Compressor.
     */
    private suspend fun runVoiceEnhancer(
        inputWav: File,
        fmt: WavFormat,
        outputWav: File,
        onProgress: suspend (Int, String) -> Unit
    ) {
        val sr = fmt.sampleRate.toDouble()
        val channels = fmt.channels
        val totalSamples = (fmt.dataSizeBytes / 2L).coerceAtLeast(1L)

        // Biquad states per channel
        val hpfL = BiquadFilter.highPass(sr, 80.0, 0.707)
        val hpfR = BiquadFilter.highPass(sr, 80.0, 0.707)
        val warmL = BiquadFilter.peakingEq(sr, 220.0, 0.9, 2.5)
        val warmR = BiquadFilter.peakingEq(sr, 220.0, 0.9, 2.5)
        val presL = BiquadFilter.peakingEq(sr, 2800.0, 1.1, 4.0)
        val presR = BiquadFilter.peakingEq(sr, 2800.0, 1.1, 4.0)
        val deEssL = BiquadFilter.peakingEq(sr, 6500.0, 2.0, -3.0)
        val deEssR = BiquadFilter.peakingEq(sr, 6500.0, 2.0, -3.0)

        var env = 0f
        val attackCoeff = 0.02f
        val releaseCoeff = 0.002f

        val buf = ByteArray(16384)
        BufferedInputStream(FileInputStream(inputWav), 65536).use { bis ->
            skipToData(bis, fmt.dataOffset)
            BufferedOutputStream(FileOutputStream(outputWav), 65536).use { out ->
                WavCodec.writeHeader(out, fmt.sampleRate, channels, 0L)
                var processed = 0L
                var lastPct = -1
                while (true) {
                    coroutineContext.ensureActive()
                    val read = bis.read(buf)
                    if (read <= 1) break
                    val evenRead = read and 1.inv()
                    var i = 0
                    while (i < evenRead) {
                        val sL = ((buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)).toShort() / 32768f
                        var yL = deEssL.process(presL.process(warmL.process(hpfL.process(sL))))

                        var yR = yL
                        if (channels == 2 && i + 3 < evenRead) {
                            val sR = ((buf[i + 2].toInt() and 0xFF) or (buf[i + 3].toInt() shl 8)).toShort() / 32768f
                            yR = deEssR.process(presR.process(warmR.process(hpfR.process(sR))))
                        }

                        // Soft-knee Compressor + Makeup Gain
                        val peak = max(abs(yL), abs(yR))
                        env = if (peak > env) env + attackCoeff * (peak - env) else env + releaseCoeff * (peak - env)
                        val threshold = 0.28f
                        val compGain = if (env > threshold) {
                            val over = env / threshold
                            (threshold * over.pow(0.42f)) / env
                        } else 1.0f
                        val makeup = 1.28f

                        val outL = (tanh(yL * compGain * makeup) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                        buf[i] = (outL.toInt() and 0xFF).toByte()
                        buf[i + 1] = ((outL.toInt() shr 8) and 0xFF).toByte()
                        if (channels == 2 && i + 3 < evenRead) {
                            val outR = (tanh(yR * compGain * makeup) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                            buf[i + 2] = (outR.toInt() and 0xFF).toByte()
                            buf[i + 3] = ((outR.toInt() shr 8) and 0xFF).toByte()
                            i += 4
                            processed += 2
                        } else {
                            i += 2
                            processed += 1
                        }
                    }
                    out.write(buf, 0, evenRead)
                    val pct = ((processed * 99L) / totalSamples).toInt().coerceIn(1, 99)
                    if (pct != lastPct && pct % 4 == 0) {
                        lastPct = pct
                        onProgress(pct, "Enhancing vocal clarity ($pct%)")
                    }
                }
            }
        }
        WavCodec.finalizeHeader(outputWav, fmt.sampleRate, channels)
        onProgress(100, "Voice Enhancement Complete")
    }

    private fun skipToData(bis: BufferedInputStream, dataOffset: Long) {
        var skipped = 0L
        while (skipped < dataOffset) {
            val s = bis.skip(dataOffset - skipped)
            if (s <= 0) break
            skipped += s
        }
    }

    private fun readExactOrEof(bis: BufferedInputStream, buf: ByteArray): Int {
        var offset = 0
        while (offset < buf.size) {
            val r = bis.read(buf, offset, buf.size - offset)
            if (r < 0) break
            offset += r
        }
        return offset
    }
}

private class BiquadFilter(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double
) {
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    fun process(input: Float): Float {
        val x0 = input.toDouble()
        val y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x0
        y2 = y1; y1 = y0
        return y0.toFloat()
    }

    companion object {
        fun highPass(sampleRate: Double, freq: Double, q: Double): BiquadFilter {
            val w0 = 2.0 * PI * freq / sampleRate
            val alpha = sin(w0) / (2.0 * q)
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = ((1.0 + cosW0) / 2.0) / a0,
                b1 = -(1.0 + cosW0) / a0,
                b2 = ((1.0 + cosW0) / 2.0) / a0,
                a1 = (-2.0 * cosW0) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }

        fun peakingEq(sampleRate: Double, freq: Double, q: Double, gainDb: Double): BiquadFilter {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * freq / sampleRate
            val alpha = sin(w0) / (2.0 * q)
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha / a
            return BiquadFilter(
                b0 = (1.0 + alpha * a) / a0,
                b1 = (-2.0 * cosW0) / a0,
                b2 = (1.0 - alpha * a) / a0,
                a1 = (-2.0 * cosW0) / a0,
                a2 = (1.0 - alpha / a) / a0
            )
        }
    }
}
