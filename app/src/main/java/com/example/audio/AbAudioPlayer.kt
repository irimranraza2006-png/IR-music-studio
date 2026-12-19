package com.example.audio

import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import com.example.domain.model.PlaybackChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Synchronized Multi-Stem Audio Player for instant glitch-free A/B Comparison
 * between Original, Primary Processed (Vocal/Instrumental/Cleaned/Edited), and Secondary Stem.
 */
class AbAudioPlayer {
    private var originalPlayer: MediaPlayer? = null
    private var primaryPlayer: MediaPlayer? = null
    private var secondaryPlayer: MediaPlayer? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _activeChannel = MutableStateFlow(PlaybackChannel.ORIGINAL)
    val activeChannel: StateFlow<PlaybackChannel> = _activeChannel.asStateFlow()

    private val _speed = MutableStateFlow(1.0f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    private var tickerJob: Job? = null

    fun loadTracks(
        originalPath: String?,
        primaryProcessedPath: String?,
        secondaryStemPath: String? = null,
        initialChannel: PlaybackChannel = PlaybackChannel.ORIGINAL
    ) {
        release()
        originalPlayer = originalPath?.let(::createPreparedPlayer)
        primaryPlayer = primaryProcessedPath?.let(::createPreparedPlayer)
        secondaryPlayer = secondaryStemPath?.let(::createPreparedPlayer)

        val master = activeOrAnyPlayer()
        _durationMs.value = master?.duration?.toLong() ?: 0L
        _positionMs.value = 0L

        val chosen = when {
            initialChannel == PlaybackChannel.PRIMARY_PROCESSED && primaryPlayer != null -> PlaybackChannel.PRIMARY_PROCESSED
            initialChannel == PlaybackChannel.SECONDARY_STEM && secondaryPlayer != null -> PlaybackChannel.SECONDARY_STEM
            originalPlayer != null -> PlaybackChannel.ORIGINAL
            primaryPlayer != null -> PlaybackChannel.PRIMARY_PROCESSED
            else -> PlaybackChannel.ORIGINAL
        }
        selectChannel(chosen)

        master?.setOnCompletionListener {
            pause()
            seekTo(0L)
        }
    }

    private fun createPreparedPlayer(path: String): MediaPlayer? {
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
            }
        }.getOrNull()
    }

    fun selectChannel(channel: PlaybackChannel) {
        _activeChannel.value = channel
        originalPlayer?.setVolume(
            if (channel == PlaybackChannel.ORIGINAL) 1f else 0f,
            if (channel == PlaybackChannel.ORIGINAL) 1f else 0f
        )
        primaryPlayer?.setVolume(
            if (channel == PlaybackChannel.PRIMARY_PROCESSED) 1f else 0f,
            if (channel == PlaybackChannel.PRIMARY_PROCESSED) 1f else 0f
        )
        secondaryPlayer?.setVolume(
            if (channel == PlaybackChannel.SECONDARY_STEM) 1f else 0f,
            if (channel == PlaybackChannel.SECONDARY_STEM) 1f else 0f
        )
    }

    fun togglePlayPause(scope: CoroutineScope) {
        if (_isPlaying.value) pause() else play(scope)
    }

    fun play(scope: CoroutineScope) {
        val master = currentPlayer() ?: return
        val pos = master.currentPosition
        listOfNotNull(originalPlayer, primaryPlayer, secondaryPlayer).forEach { player ->
            runCatching {
                if (kotlin.math.abs(player.currentPosition - pos) > 80) {
                    player.seekTo(pos)
                }
                applySpeedToPlayer(player, _speed.value)
                if (!player.isPlaying) player.start()
            }
        }
        _isPlaying.value = true
        tickerJob?.cancel()
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive && _isPlaying.value) {
                val p = currentPlayer()?.currentPosition?.toLong() ?: _positionMs.value
                _positionMs.value = p
                delay(60L)
            }
        }
    }

    fun pause() {
        tickerJob?.cancel()
        tickerJob = null
        listOfNotNull(originalPlayer, primaryPlayer, secondaryPlayer).forEach { player ->
            runCatching { if (player.isPlaying) player.pause() }
        }
        _isPlaying.value = false
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, _durationMs.value.coerceAtLeast(0L)).toInt()
        listOfNotNull(originalPlayer, primaryPlayer, secondaryPlayer).forEach { player ->
            runCatching { player.seekTo(clamped) }
        }
        _positionMs.value = clamped.toLong()
    }

    fun setPlaybackSpeed(newSpeed: Float) {
        val clamped = newSpeed.coerceIn(0.5f, 2.0f)
        _speed.value = clamped
        if (_isPlaying.value) {
            listOfNotNull(originalPlayer, primaryPlayer, secondaryPlayer).forEach {
                applySpeedToPlayer(it, clamped)
            }
        }
    }

    private fun applySpeedToPlayer(player: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                player.playbackParams = PlaybackParams().setSpeed(speed)
            }
        }
    }

    private fun currentPlayer(): MediaPlayer? = when (_activeChannel.value) {
        PlaybackChannel.ORIGINAL -> originalPlayer ?: activeOrAnyPlayer()
        PlaybackChannel.PRIMARY_PROCESSED -> primaryPlayer ?: activeOrAnyPlayer()
        PlaybackChannel.SECONDARY_STEM -> secondaryPlayer ?: activeOrAnyPlayer()
    }

    private fun activeOrAnyPlayer(): MediaPlayer? =
        originalPlayer ?: primaryPlayer ?: secondaryPlayer

    fun release() {
        tickerJob?.cancel()
        tickerJob = null
        _isPlaying.value = false
        listOfNotNull(originalPlayer, primaryPlayer, secondaryPlayer).forEach { player ->
            runCatching {
                if (player.isPlaying) player.stop()
                player.release()
            }
        }
        originalPlayer = null
        primaryPlayer = null
        secondaryPlayer = null
    }
}
