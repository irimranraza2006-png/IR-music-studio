package com.example.audio

import com.example.domain.model.AudioEditParams
import com.example.domain.model.EditCutMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Streaming Audio Editor Engine:
 * Supports Trimming (Keep Range), Cutting (Cut Out Middle), Merging (Append 2nd Track),
 * Volume Gain, Cosine Fade-In/Out, and Speed Resampling (0.5x - 2.0x).
 */
class AudioEditorEngine {

    data class EditResult(
        val outputWav: File,
        val durationMs: Long,
        val waveform: List<Float>
    )

    suspend fun renderEdits(
        primaryWav: File,
        params: AudioEditParams,
        outputDir: File,
        onProgress: suspend (Int) -> Unit
    ): EditResult = withContext(Dispatchers.Default) {
        if (!outputDir.exists()) outputDir.mkdirs()
        val fmt = WavCodec.parseHeader(primaryWav)
        val channels = fmt.channels
        val sampleRate = fmt.sampleRate
        val bytesPerFrame = channels * 2
        val totalFrames = (fmt.dataSizeBytes / bytesPerFrame).coerceAtLeast(1L)

        val effectiveEndMs = if (params.endMs <= 0L || params.endMs > fmt.durationMs) fmt.durationMs else params.endMs
        val startFrame = ((params.startMs.coerceIn(0L, effectiveEndMs) * sampleRate) / 1000L).coerceIn(0L, totalFrames)
        val endFrame = ((effectiveEndMs * sampleRate) / 1000L).coerceIn(startFrame, totalFrames)

        // Step 1: Build trimmed/cut + merged intermediate PCM WAV
        val stitchedWav = File(outputDir, "edit_stitch_${System.currentTimeMillis()}.wav")
        val mergeFile = params.mergeFilePath?.let { File(it) }?.takeIf { it.exists() }

        BufferedOutputStream(FileOutputStream(stitchedWav), 65536).use { out ->
            WavCodec.writeHeader(out, sampleRate, channels, 0L)

            if (params.cutMode == EditCutMode.KEEP_RANGE) {
                copyFrameRange(primaryWav, fmt, startFrame, endFrame, out) { pct ->
                    onProgress((pct * 0.4f).roundToInt())
                }
            } else {
                // CUT_OUT_RANGE: keep [0..startFrame) and [endFrame..totalFrames)
                copyFrameRange(primaryWav, fmt, 0L, startFrame, out) { pct ->
                    onProgress((pct * 0.2f).roundToInt())
                }
                copyFrameRange(primaryWav, fmt, endFrame, totalFrames, out) { pct ->
                    onProgress(20 + (pct * 0.2f).roundToInt())
                }
            }

            // Append second track if merging (resampling + channel matching on the fly)
            if (mergeFile != null) {
                appendMatchedAudio(mergeFile, sampleRate, channels, out)
            }
        }
        WavCodec.finalizeHeader(stitchedWav, sampleRate, channels)
        onProgress(50)

        // Step 2: Apply Speed, Volume Gain, and Cosine Fade In / Fade Out
        val finalWav = File(outputDir, "edited_${System.currentTimeMillis()}.wav")
        val stitchedFmt = WavCodec.parseHeader(stitchedWav)
        val stitchedFrames = (stitchedFmt.dataSizeBytes / bytesPerFrame).coerceAtLeast(1L)
        val speed = params.speed.coerceIn(0.5f, 2.0f)
        val outTotalFrames = (stitchedFrames / speed).toLong().coerceAtLeast(1L)
        val fadeInFrames = (params.fadeInSec * sampleRate).toLong().coerceIn(0L, outTotalFrames / 2)
        val fadeOutFrames = (params.fadeOutSec * sampleRate).toLong().coerceIn(0L, outTotalFrames / 2)

        applyDynamicsAndSpeed(
            inputWav = stitchedWav,
            fmt = stitchedFmt,
            outputWav = finalWav,
            speed = speed,
            gain = params.volumeGain.coerceIn(0.1f, 2.5f),
            fadeInFrames = fadeInFrames,
            fadeOutFrames = fadeOutFrames,
            outTotalFrames = outTotalFrames
        ) { pct ->
            onProgress(50 + (pct * 0.5f).roundToInt())
        }

        // Clean up temporary stitched file
        runCatching { stitchedWav.delete() }

        val finalFmt = WavCodec.parseHeader(finalWav)
        val waveform = WavCodec.extractWaveform(finalWav)
        onProgress(100)
        EditResult(
            outputWav = finalWav,
            durationMs = finalFmt.durationMs,
            waveform = waveform
        )
    }

    private suspend fun copyFrameRange(
        wavFile: File,
        fmt: WavFormat,
        fromFrame: Long,
        toFrame: Long,
        out: BufferedOutputStream,
        onPct: suspend (Int) -> Unit
    ) {
        if (toFrame <= fromFrame) return
        val bytesPerFrame = fmt.channels * 2
        val startByte = fmt.dataOffset + fromFrame * bytesPerFrame
        var remainingBytes = (toFrame - fromFrame) * bytesPerFrame
        val totalBytes = remainingBytes.coerceAtLeast(1L)
        val buf = ByteArray(32768)

        BufferedInputStream(FileInputStream(wavFile), 65536).use { bis ->
            var skipped = 0L
            while (skipped < startByte) {
                val s = bis.skip(startByte - skipped)
                if (s <= 0) break
                skipped += s
            }
            var copied = 0L
            while (remainingBytes > 0) {
                coroutineContext.ensureActive()
                val toRead = min(buf.size.toLong(), remainingBytes).toInt()
                val read = bis.read(buf, 0, toRead)
                if (read <= 0) break
                out.write(buf, 0, read)
                remainingBytes -= read
                copied += read
                onPct(((copied * 100L) / totalBytes).toInt().coerceIn(0, 100))
            }
        }
    }

    private suspend fun appendMatchedAudio(
        mergeWav: File,
        targetSampleRate: Int,
        targetChannels: Int,
        out: BufferedOutputStream
    ) {
        val mFmt = WavCodec.parseHeader(mergeWav)
        val mChannels = mFmt.channels
        val mFrames = (mFmt.dataSizeBytes / (mChannels * 2)).coerceAtLeast(1L)
        val ratio = mFmt.sampleRate.toDouble() / targetSampleRate.toDouble()
        val outFrames = (mFrames / ratio).toLong().coerceAtLeast(1L)

        // Stream chunk-by-chunk with a sliding 4096-frame source window
        val chunkSrcFrames = 4096
        val srcBuf = ByteArray(chunkSrcFrames * mChannels * 2)
        val srcL = FloatArray(chunkSrcFrames)
        val srcR = FloatArray(chunkSrcFrames)
        val outBytes = ByteArray(4096 * targetChannels * 2)

        BufferedInputStream(FileInputStream(mergeWav), 65536).use { bis ->
            var skipped = 0L
            while (skipped < mFmt.dataOffset) {
                val s = bis.skip(mFmt.dataOffset - skipped)
                if (s <= 0) break
                skipped += s
            }
            var globalOutIdx = 0L
            var srcWindowStart = 0L
            var srcWindowCount = loadSourceChunk(bis, srcBuf, srcL, srcR, mChannels)

            while (srcWindowCount > 0 && globalOutIdx < outFrames) {
                coroutineContext.ensureActive()
                var outInBuf = 0
                while (outInBuf < 4096 && globalOutIdx < outFrames) {
                    val srcPos = globalOutIdx * ratio
                    val localIdx = (srcPos - srcWindowStart).toInt()
                    if (localIdx >= srcWindowCount - 1) {
                        // Shift last sample & load next window
                        if (srcWindowCount < chunkSrcFrames) {
                            break
                        }
                        srcWindowStart += srcWindowCount - 1
                        val lastL = srcL[srcWindowCount - 1]
                        val lastR = srcR[srcWindowCount - 1]
                        srcL[0] = lastL
                        srcR[0] = lastR
                        val loaded = loadSourceChunkOffset(bis, srcBuf, srcL, srcR, mChannels, 1)
                        srcWindowCount = loaded + 1
                        if (loaded == 0) break
                        continue
                    }
                    val frac = (srcPos - srcWindowStart - localIdx).toFloat().coerceIn(0f, 1f)
                    val lVal = srcL[localIdx] + (srcL[localIdx + 1] - srcL[localIdx]) * frac
                    val rVal = srcR[localIdx] + (srcR[localIdx + 1] - srcR[localIdx]) * frac

                    val outBase = outInBuf * targetChannels * 2
                    val sL = (lVal.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    outBytes[outBase] = (sL.toInt() and 0xFF).toByte()
                    outBytes[outBase + 1] = ((sL.toInt() shr 8) and 0xFF).toByte()
                    if (targetChannels == 2) {
                        val sR = (rVal.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                        outBytes[outBase + 2] = (sR.toInt() and 0xFF).toByte()
                        outBytes[outBase + 3] = ((sR.toInt() shr 8) and 0xFF).toByte()
                    }
                    outInBuf++
                    globalOutIdx++
                }
                if (outInBuf > 0) {
                    out.write(outBytes, 0, outInBuf * targetChannels * 2)
                } else break
            }
        }
    }

    private suspend fun applyDynamicsAndSpeed(
        inputWav: File,
        fmt: WavFormat,
        outputWav: File,
        speed: Float,
        gain: Float,
        fadeInFrames: Long,
        fadeOutFrames: Long,
        outTotalFrames: Long,
        onPct: suspend (Int) -> Unit
    ) {
        val channels = fmt.channels
        val chunkFrames = 4096
        val srcBuf = ByteArray(chunkFrames * channels * 2)
        val srcL = FloatArray(chunkFrames)
        val srcR = FloatArray(chunkFrames)
        val outBytes = ByteArray(4096 * channels * 2)

        BufferedInputStream(FileInputStream(inputWav), 65536).use { bis ->
            var skipped = 0L
            while (skipped < fmt.dataOffset) {
                val s = bis.skip(fmt.dataOffset - skipped)
                if (s <= 0) break
                skipped += s
            }
            BufferedOutputStream(FileOutputStream(outputWav), 65536).use { out ->
                WavCodec.writeHeader(out, fmt.sampleRate, channels, 0L)

                var outFrameIdx = 0L
                var srcWindowStart = 0L
                var srcWindowCount = loadSourceChunk(bis, srcBuf, srcL, srcR, channels)
                var lastPct = -1

                while (srcWindowCount > 0 && outFrameIdx < outTotalFrames) {
                    coroutineContext.ensureActive()
                    var outInBuf = 0
                    while (outInBuf < 4096 && outFrameIdx < outTotalFrames) {
                        val srcPos = outFrameIdx * speed.toDouble()
                        val localIdx = (srcPos - srcWindowStart).toInt()
                        if (localIdx >= srcWindowCount - 1) {
                            if (srcWindowCount < chunkFrames) break
                            srcWindowStart += srcWindowCount - 1
                            srcL[0] = srcL[srcWindowCount - 1]
                            srcR[0] = srcR[srcWindowCount - 1]
                            val loaded = loadSourceChunkOffset(bis, srcBuf, srcL, srcR, channels, 1)
                            srcWindowCount = loaded + 1
                            if (loaded == 0) break
                            continue
                        }

                        val frac = (srcPos - srcWindowStart - localIdx).toFloat().coerceIn(0f, 1f)
                        val lRaw = srcL[localIdx] + (srcL[localIdx + 1] - srcL[localIdx]) * frac
                        val rRaw = srcR[localIdx] + (srcR[localIdx + 1] - srcR[localIdx]) * frac

                        // Cosine Fade-In & Fade-Out envelope
                        var env = 1.0f
                        if (fadeInFrames > 0 && outFrameIdx < fadeInFrames) {
                            val t = outFrameIdx.toDouble() / fadeInFrames.toDouble()
                            env *= (0.5 * (1.0 - cos(PI * t))).toFloat()
                        }
                        val framesRemaining = outTotalFrames - outFrameIdx
                        if (fadeOutFrames > 0 && framesRemaining <= fadeOutFrames) {
                            val t = framesRemaining.toDouble() / fadeOutFrames.toDouble()
                            env *= (0.5 * (1.0 - cos(PI * t))).toFloat()
                        }

                        val lFinal = tanh(lRaw * gain * env)
                        val rFinal = tanh(rRaw * gain * env)

                        val outBase = outInBuf * channels * 2
                        val sL = (lFinal * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                        outBytes[outBase] = (sL.toInt() and 0xFF).toByte()
                        outBytes[outBase + 1] = ((sL.toInt() shr 8) and 0xFF).toByte()
                        if (channels == 2) {
                            val sR = (rFinal * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                            outBytes[outBase + 2] = (sR.toInt() and 0xFF).toByte()
                            outBytes[outBase + 3] = ((sR.toInt() shr 8) and 0xFF).toByte()
                        }
                        outInBuf++
                        outFrameIdx++
                    }
                    if (outInBuf > 0) {
                        out.write(outBytes, 0, outInBuf * channels * 2)
                        val pct = ((outFrameIdx * 100L) / outTotalFrames).toInt().coerceIn(0, 100)
                        if (pct != lastPct && pct % 5 == 0) {
                            lastPct = pct
                            onPct(pct)
                        }
                    } else break
                }
            }
        }
        WavCodec.finalizeHeader(outputWav, fmt.sampleRate, channels)
    }

    private fun loadSourceChunk(
        bis: BufferedInputStream,
        buf: ByteArray,
        dstL: FloatArray,
        dstR: FloatArray,
        channels: Int
    ): Int = loadSourceChunkOffset(bis, buf, dstL, dstR, channels, 0)

    private fun loadSourceChunkOffset(
        bis: BufferedInputStream,
        buf: ByteArray,
        dstL: FloatArray,
        dstR: FloatArray,
        channels: Int,
        dstOffset: Int
    ): Int {
        val framesCapacity = dstL.size - dstOffset
        val bytesWanted = framesCapacity * channels * 2
        var totalRead = 0
        while (totalRead < bytesWanted) {
            val r = bis.read(buf, totalRead, bytesWanted - totalRead)
            if (r <= 0) break
            totalRead += r
        }
        val framesRead = totalRead / (channels * 2)
        for (i in 0 until framesRead) {
            val b = i * channels * 2
            val sL = ((buf[b].toInt() and 0xFF) or (buf[b + 1].toInt() shl 8)).toShort()
            dstL[dstOffset + i] = sL / 32768f
            dstR[dstOffset + i] = if (channels == 2) {
                val sR = ((buf[b + 2].toInt() and 0xFF) or (buf[b + 3].toInt() shl 8)).toShort()
                sR / 32768f
            } else dstL[dstOffset + i]
        }
        return framesRead
    }
}
