package com.kaori.shared.core.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

internal class AndroidAudioPlayerEngine(
    private val context: Context,
) : AudioPlayerEngine, ReconnectedMediaProvider {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackSnapshot())
    override val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    private val _reconnectedMedia = MutableStateFlow<ReconnectedMediaInfo?>(null)
    override val reconnectedMedia: StateFlow<ReconnectedMediaInfo?> = _reconnectedMedia.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var isConnecting: Boolean = false
    @Volatile
    private var isReleased: Boolean = false
    private val pendingCommands = ArrayDeque<(MediaController) -> Unit>()

    private var currentRequest: PlaybackRequest? = null
    private var timeOffsetMillis: Long = 0L
    private var currentVolume: Float = 1f
    private var hasExplicitVolume: Boolean = false
    private var lastAppVolumeSetAtMs: Long = 0L
    private var lastErrorMessage: String? = null
    private var isLoadingRequest: Boolean = false
    private var pollJob: Job? = null

    init {
        scope.launch {
            ensureConnected()
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                isLoadingRequest = false
            }
            if (playbackState == Player.STATE_ENDED) {
                lastErrorMessage = null
            }
            updateSnapshotFromController()
            syncPolling()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                isLoadingRequest = false
                lastErrorMessage = null
            }
            updateSnapshotFromController()
            syncPolling()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            updateSnapshotFromController()
            syncPolling()
        }

        override fun onVolumeChanged(volume: Float) {
            val clamped = volume.coerceIn(0f, 1f)
            val elapsed = SystemClock.elapsedRealtime() - lastAppVolumeSetAtMs
            if (hasExplicitVolume && elapsed < APP_VOLUME_GUARD_MS && abs(clamped - currentVolume) > 0.001f) {
                // Ignore stale IPC volume callbacks fired right after connect or track transition.
                updateSnapshotFromController()
                return
            }
            currentVolume = clamped
            updateSnapshotFromController()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncReconnectedMediaFromController()
            updateSnapshotFromController()
            syncPolling()
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            syncReconnectedMediaFromController()
            updateSnapshotFromController()
        }

        override fun onPlayerError(error: PlaybackException) {
            isLoadingRequest = false
            // Only expose the error code name so authenticated stream URLs are never leaked.
            lastErrorMessage = "播放失败（${error.errorCodeName}）"
            _state.value = _state.value.copy(
                status = PlaybackStatus.Error,
                errorMessage = lastErrorMessage,
            )
            syncPolling()
        }
    }

    override fun load(request: PlaybackRequest, autoPlay: Boolean) {
        val targetVolume = request.initialVolume.coerceIn(0f, 1f)
        scope.launch {
            if (isReleased) return@launch
            currentRequest = request
            hasExplicitVolume = true
            currentVolume = targetVolume
            lastAppVolumeSetAtMs = SystemClock.elapsedRealtime()
            timeOffsetMillis = if (request.acceptRanges) {
                0L
            } else {
                request.timeOffsetSeconds.coerceAtLeast(0) * 1000L
            }
            lastErrorMessage = null
            isLoadingRequest = true
            val initialDuration = request.track.durationSeconds.coerceAtLeast(0) * 1000L
            val initialPosition = if (request.acceptRanges) {
                request.startPositionMillis.coerceAtLeast(0L)
            } else {
                timeOffsetMillis
            }
            _state.value = PlaybackSnapshot(
                status = PlaybackStatus.Loading,
                positionMillis = initialPosition,
                durationMillis = initialDuration,
                bufferedPositionMillis = initialPosition,
                volume = targetVolume,
                seekMode = currentSeekMode(request),
                errorMessage = null,
                requestId = request.requestId,
                playWhenReady = autoPlay,
            )

            withController { player ->
                val metadataBuilder = MediaMetadata.Builder()
                    .setTitle(request.track.title)
                    .setArtist(request.track.artist)
                    .setAlbumTitle(request.track.album)
                    .setExtras(Bundle().apply {
                        putString(EXTRA_REQUEST_ID, request.requestId)
                        if (!request.acceptRanges) {
                            putInt(EXTRA_TIME_OFFSET_SECONDS, request.timeOffsetSeconds.coerceAtLeast(0))
                            putLong(EXTRA_TRACK_DURATION_MILLIS, initialDuration)
                        }
                    })
                (request.track.highResArtworkUrl?.takeIf { it.isNotBlank() }
                    ?: request.track.artworkUrl?.takeIf { it.isNotBlank() })
                    ?.let { metadataBuilder.setArtworkUri(Uri.parse(it)) }

                val customCacheKey = KaoriAndroidAudioCache.buildCacheKey(request)
                    ?: KaoriAndroidAudioCache.noCacheKey(request.track.id)
                val mediaItem = MediaItem.Builder()
                    .setMediaId(request.track.id)
                    .setCustomCacheKey(customCacheKey)
                    .setUri(Uri.parse(request.streamUrl))
                    .setMediaMetadata(metadataBuilder.build())
                    .build()

                val startPos = if (request.acceptRanges) {
                    request.startPositionMillis.coerceAtLeast(0L)
                } else {
                    0L
                }
                currentVolume = targetVolume
                lastAppVolumeSetAtMs = SystemClock.elapsedRealtime()
                player.loadMediaItemWithVolume(mediaItem, startPos, targetVolume, autoPlay)
                syncReconnectedMediaFromController()
                updateSnapshotFromController()
                syncPolling()
            }
        }
    }

    override fun play() {
        scope.launch {
            if (isReleased) return@launch
            lastErrorMessage = null
            withController { player ->
                if (player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(0L)
                }
                player.play()
                updateSnapshotFromController()
                syncPolling()
            }
        }
    }

    override fun pause() {
        scope.launch {
            if (isReleased) return@launch
            withController { player ->
                player.pause()
                updateSnapshotFromController()
                syncPolling()
            }
        }
    }

    override fun stop() {
        scope.launch {
            if (isReleased) return@launch
            isLoadingRequest = false
            lastErrorMessage = null
            timeOffsetMillis = 0L
            pollJob?.cancel()
            pollJob = null
            withController { player ->
                player.stop()
                player.clearMediaItems()
                _state.value = PlaybackSnapshot(
                    status = PlaybackStatus.Idle,
                    positionMillis = 0L,
                    durationMillis = 0L,
                    bufferedPositionMillis = 0L,
                    volume = currentVolume,
                    seekMode = currentRequest?.let(::currentSeekMode) ?: SeekMode.Range,
                    errorMessage = null,
                )
            }
        }
    }

    override fun seekTo(positionMillis: Long) {
        scope.launch {
            if (isReleased) return@launch
            val request = currentRequest
            if (request != null && !request.acceptRanges) {
                // Non-Range streams require a reload with timeOffsetSeconds (handled at controller layer).
                return@launch
            }
            val safeTarget = positionMillis.coerceAtLeast(0L)
            withController { player ->
                if (request == null && (player.currentMediaItem == null || !player.isCurrentMediaItemSeekable)) {
                    return@withController
                }
                player.seekTo(safeTarget)
                updateSnapshotFromController()
            }
        }
    }

    override fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        scope.launch {
            if (isReleased) return@launch
            hasExplicitVolume = true
            currentVolume = clamped
            lastAppVolumeSetAtMs = SystemClock.elapsedRealtime()
            _state.value = _state.value.copy(volume = clamped)
            withController { player ->
                currentVolume = clamped
                lastAppVolumeSetAtMs = SystemClock.elapsedRealtime()
                player.volume = clamped
            }
        }
    }

    override fun release() {
        if (isReleased) return
        isReleased = true
        scope.launch {
            pendingCommands.clear()
            pollJob?.cancel()
            pollJob = null
            // Disconnect MediaController WITHOUT stopping KaoriMediaSessionService playback.
            controller?.removeListener(playerListener)
            controller = null
            controllerFuture?.let { future ->
                MediaController.releaseFuture(future)
            }
            controllerFuture = null
            scope.cancel()
        }
    }

    private fun withController(command: (MediaController) -> Unit) {
        if (isReleased) return
        val active = controller
        if (active != null) {
            command(active)
            return
        }
        pendingCommands.addLast(command)
        ensureConnected()
    }

    private fun ensureConnected() {
        if (isReleased || isConnecting || controller != null) return
        isConnecting = true
        val sessionToken = SessionToken(
            context,
            ComponentName(context, KaoriMediaSessionService::class.java),
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                isConnecting = false
                if (isReleased) {
                    MediaController.releaseFuture(future)
                    return@addListener
                }
                val resolved = runCatching { future.get() }.getOrElse {
                    pendingCommands.clear()
                    isLoadingRequest = false
                    lastErrorMessage = "无法连接音频播放服务"
                    _state.value = _state.value.copy(
                        status = PlaybackStatus.Error,
                        errorMessage = lastErrorMessage,
                    )
                    return@addListener
                }
                controller = resolved
                resolved.addListener(playerListener)
                if (!hasExplicitVolume) {
                    currentVolume = resolved.volume.coerceIn(0f, 1f)
                }
                while (pendingCommands.isNotEmpty() && !isReleased) {
                    pendingCommands.removeFirst().invoke(resolved)
                }
                syncReconnectedMediaFromController()
                updateSnapshotFromController()
                syncPolling()
            },
            context.mainExecutor,
        )
    }

    private fun syncReconnectedMediaFromController() {
        val player = controller ?: return
        val mediaItem = player.currentMediaItem
        if (mediaItem == null) {
            _reconnectedMedia.value = null
            return
        }
        val metadata = mediaItem.mediaMetadata
        val rawDuration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val trackDurationMillis = currentRequest?.track?.durationSeconds?.coerceAtLeast(0)?.times(1000L) ?: 0L
        val durationMillis = if (rawDuration > 0L) rawDuration else trackDurationMillis
        _reconnectedMedia.value = ReconnectedMediaInfo(
            mediaId = mediaItem.mediaId,
            title = metadata.title?.toString(),
            artist = metadata.artist?.toString(),
            albumTitle = metadata.albumTitle?.toString(),
            artworkUri = metadata.artworkUri?.toString(),
            durationMillis = durationMillis,
        )
    }

    private fun updateSnapshotFromController() {
        val player = controller ?: return
        val request = currentRequest
        val extras = player.currentMediaItem?.mediaMetadata?.extras
        val seekMode = request?.let(::currentSeekMode)
            ?: if (extras?.containsKey(EXTRA_TIME_OFFSET_SECONDS) == true) SeekMode.TimeOffset else SeekMode.Range
        val positionOffsetMillis = if (request == null) {
            (extras?.getInt(EXTRA_TIME_OFFSET_SECONDS) ?: 0) * 1000L
        } else {
            timeOffsetMillis
        }
        val trackDurationMillis = request?.track?.durationSeconds?.coerceAtLeast(0)?.times(1000L)
            ?: extras?.getLong(EXTRA_TRACK_DURATION_MILLIS) ?: 0L
        val rawDuration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val durationMillis = when {
            seekMode == SeekMode.TimeOffset && trackDurationMillis > 0L -> trackDurationMillis
            rawDuration > 0L -> positionOffsetMillis + rawDuration
            else -> trackDurationMillis
        }
        val rawPosition = player.currentPosition.coerceAtLeast(0L)
        val rawBuffered = player.bufferedPosition.coerceAtLeast(0L)
        val positionMillis = (positionOffsetMillis + rawPosition).let { pos ->
            if (durationMillis > 0L) pos.coerceAtMost(durationMillis) else pos
        }
        val bufferedPositionMillis = (positionOffsetMillis + rawBuffered).let { buf ->
            if (durationMillis > 0L) buf.coerceAtMost(durationMillis) else buf
        }

        val status = when {
            lastErrorMessage != null -> PlaybackStatus.Error
            player.playbackState == Player.STATE_ENDED -> PlaybackStatus.Ended
            player.playbackState == Player.STATE_BUFFERING -> PlaybackStatus.Loading
            player.playbackState == Player.STATE_READY && player.isPlaying -> PlaybackStatus.Playing
            player.playbackState == Player.STATE_READY && player.playWhenReady && isLoadingRequest -> PlaybackStatus.Loading
            player.playbackState == Player.STATE_READY -> PlaybackStatus.Paused
            player.playbackState == Player.STATE_IDLE && isLoadingRequest -> PlaybackStatus.Loading
            else -> PlaybackStatus.Idle
        }

        _state.value = PlaybackSnapshot(
            status = status,
            positionMillis = positionMillis,
            durationMillis = durationMillis,
            bufferedPositionMillis = bufferedPositionMillis,
            volume = currentVolume,
            seekMode = seekMode,
            errorMessage = lastErrorMessage,
            requestId = extras?.getString(EXTRA_REQUEST_ID),
            playWhenReady = player.playWhenReady,
        )
    }

    private fun syncPolling() {
        val player = controller
        val shouldPoll = player != null && !isReleased &&
            (player.isPlaying || player.playbackState == Player.STATE_BUFFERING)
        if (shouldPoll && pollJob?.isActive != true) {
            pollJob = scope.launch {
                while (isActive) {
                    delay(POSITION_POLL_INTERVAL_MS)
                    updateSnapshotFromController()
                }
            }
        } else if (!shouldPoll) {
            pollJob?.cancel()
            pollJob = null
        }
    }

    private fun currentSeekMode(request: PlaybackRequest): SeekMode {
        return if (request.acceptRanges) SeekMode.Range else SeekMode.TimeOffset
    }

    private companion object {
        const val EXTRA_REQUEST_ID = "com.kaori.playback.REQUEST_ID"
        const val EXTRA_TIME_OFFSET_SECONDS = "com.kaori.playback.TIME_OFFSET_SECONDS"
        const val EXTRA_TRACK_DURATION_MILLIS = "com.kaori.playback.TRACK_DURATION_MILLIS"
        const val POSITION_POLL_INTERVAL_MS = 250L
        const val APP_VOLUME_GUARD_MS = 1_000L
    }
}

internal fun Player.loadMediaItemWithVolume(
    mediaItem: MediaItem,
    startPositionMillis: Long,
    volume: Float,
    autoPlay: Boolean,
) {
    if (currentMediaItem != null) stop()
    setMediaItem(mediaItem, startPositionMillis)
    this.volume = volume
    playWhenReady = autoPlay
    prepare()
}
