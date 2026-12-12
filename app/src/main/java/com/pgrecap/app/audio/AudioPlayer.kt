package com.pgrecap.app.audio

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

data class AudioState(
    val source: String? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val buffering: Boolean = false,
    val error: String? = null
) {
    val hasAudio: Boolean get() = source != null
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * Small ExoPlayer wrapper for listening to generated voice-overs.
 * One instance per screen; call [release] when the screen goes away.
 */
class AudioPlayer(context: Context) {

    private val player = ExoPlayer.Builder(context.applicationContext).build()

    private val _state = MutableStateFlow(AudioState())
    val state: StateFlow<AudioState> = _state.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(playing = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.update {
                it.copy(
                    buffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = player.duration.takeIf { d -> d > 0 } ?: it.durationMs
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(error = "Could not play this audio: ${error.errorCodeName}") }
        }
    }

    init {
        player.addListener(listener)
    }

    /** Loads a file and starts playing it. */
    fun load(file: File, label: String = file.name, autoPlay: Boolean = true) {
        _state.value = AudioState(source = label, buffering = true)
        player.setMediaItem(MediaItem.fromUri(file.toURI().toString()))
        player.prepare()
        player.playWhenReady = autoPlay
    }

    fun togglePlay() {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }

    fun seekTo(fraction: Float) {
        val duration = player.duration
        if (duration > 0) player.seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
    }

    fun stop() {
        player.stop()
        player.clearMediaItems()
        _state.value = AudioState()
    }

    /** Called from a ticker so the progress bar moves while playing. */
    fun syncPosition() {
        _state.update {
            it.copy(
                positionMs = player.currentPosition.coerceAtLeast(0),
                durationMs = player.duration.takeIf { d -> d > 0 } ?: it.durationMs
            )
        }
    }

    fun release() {
        player.removeListener(listener)
        player.release()
    }
}

/** Remembers an [AudioPlayer] for this screen and keeps its position in sync. */
@Composable
fun rememberAudioPlayer(): AudioPlayer {
    val context = LocalContext.current
    val player = remember { AudioPlayer(context) }
    val state = player.state
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    LaunchedEffect(player) {
        while (true) {
            if (state.value.playing) player.syncPosition()
            delay(200)
        }
    }
    return player
}
