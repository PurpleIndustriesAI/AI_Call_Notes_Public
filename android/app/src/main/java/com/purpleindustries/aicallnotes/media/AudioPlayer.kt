package com.purpleindustries.aicallnotes.media

import android.media.MediaPlayer
import com.purpleindustries.aicallnotes.storage.ArchiveStore
import java.io.Closeable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Uses an anonymous memfd; decrypted customer audio never becomes a named plaintext file. */
class AudioPlayer(private val archive: ArchiveStore) : Closeable {
    data class State(val callId: String? = null, val playing: Boolean = false, val positionMs: Int = 0, val error: String? = null)

    private var player: MediaPlayer? = null
    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    @Synchronized
    fun play(id: String, seekMs: Int = 0) {
        stop()
        try {
            archive.withDecryptedAudio(id) { fd, _ ->
                val media = MediaPlayer()
                player = media
                media.setDataSource(fd)
                media.setOnCompletionListener {
                    _state.value = _state.value.copy(playing = false, positionMs = 0)
                }
                media.setOnErrorListener { _, _, _ ->
                    _state.value = _state.value.copy(playing = false, error = "Playback failed for this recording")
                    false
                }
                media.prepare()
                media.seekTo(seekMs.coerceAtLeast(0))
                media.start()
                _state.value = State(id, true, media.currentPosition)
            }
        } catch (_: Exception) {
            stop()
            _state.value = State(id, false, error = "Unable to decrypt or play this recording; available memory and format must be checked")
            throw IllegalStateException(_state.value.error!!)
        }
    }

    @Synchronized
    fun pause() {
        player?.let {
            if (it.isPlaying) it.pause()
            _state.value = _state.value.copy(playing = false, positionMs = it.currentPosition)
        }
    }

    @Synchronized
    fun resume() {
        player?.let {
            it.start()
            _state.value = _state.value.copy(playing = true, positionMs = it.currentPosition)
        }
    }

    @Synchronized
    fun seek(milliseconds: Int) {
        player?.seekTo(milliseconds.coerceAtLeast(0))
        player?.let { _state.value = _state.value.copy(positionMs = it.currentPosition) }
    }

    @Synchronized
    fun stop() {
        runCatching { player?.stop() }
        player?.release()
        player = null
        _state.value = State()
    }

    override fun close() = stop()
}
