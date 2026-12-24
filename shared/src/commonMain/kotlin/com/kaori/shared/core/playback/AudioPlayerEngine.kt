package com.kaori.shared.core.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface AudioPlayerEngine {
    val state: StateFlow<PlaybackSnapshot>

    fun load(request: PlaybackRequest, autoPlay: Boolean = true)

    fun play()

    fun pause()

    fun stop()

    fun seekTo(positionMillis: Long)

    fun setVolume(volume: Float)

    fun release()
}

data class ReconnectedMediaInfo(
    val mediaId: String,
    val title: String?,
    val artist: String?,
    val albumTitle: String?,
    val artworkUri: String?,
    val durationMillis: Long,
)

interface ReconnectedMediaProvider {
    val reconnectedMedia: StateFlow<ReconnectedMediaInfo?>
}

class NoOpAudioPlayerEngine(
    initial: PlaybackSnapshot = PlaybackSnapshot(),
) : AudioPlayerEngine {
    private val _state = MutableStateFlow(initial)

    override val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    override fun load(request: PlaybackRequest, autoPlay: Boolean) = Unit

    override fun play() = Unit

    override fun pause() = Unit

    override fun stop() = Unit

    override fun seekTo(positionMillis: Long) = Unit

    override fun setVolume(volume: Float) = Unit

    override fun release() = Unit
}

expect fun createPlatformAudioPlayerEngine(): AudioPlayerEngine
