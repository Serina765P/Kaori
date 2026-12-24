package com.kaori.shared.core.playback

import com.kaori.shared.core.model.Track

data class StreamInfo(
    val url: String,
    val contentType: String?,
    val acceptRanges: Boolean,
    val contentLength: Long?,
)

enum class SeekMode {
    Range,
    TimeOffset,
}

enum class RepeatMode {
    Off,
    All,
    One,
}

enum class PlaybackStatus {
    Idle,
    Loading,
    Playing,
    Paused,
    Ended,
    Error,
}

data class PlaybackSourceKey(val type: PlaybackSourceType, val id: String)

data class PlaybackRequest(
    val track: Track,
    val streamUrl: String,
    val acceptRanges: Boolean,
    val startPositionMillis: Long = 0L,
    val timeOffsetSeconds: Int = 0,
    val initialVolume: Float = 1f,
    val requestId: String? = null,
)

data class PlaybackSnapshot(
    val status: PlaybackStatus = PlaybackStatus.Idle,
    val positionMillis: Long = 0L,
    val durationMillis: Long = 0L,
    val bufferedPositionMillis: Long = 0L,
    val volume: Float = 1f,
    val seekMode: SeekMode = SeekMode.Range,
    val errorMessage: String? = null,
    val requestId: String? = null,
    val playWhenReady: Boolean? = null,
)
