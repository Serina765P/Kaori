package com.kaori.shared.core.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openani.mediamp.MediaStatus
import org.openani.mediamp.PlaybackEvent
import org.openani.mediamp.PlayerState
import org.openani.mediamp.features.AudioLevelController
import org.openani.mediamp.features.Buffering
import org.openani.mediamp.metadata.MediaProperties
import org.openani.mediamp.mpv.JvmMpvMediampPlayer
import org.openani.mediamp.source.UriMediaData
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

actual fun createPlatformAudioPlayerEngine(): AudioPlayerEngine = DesktopAudioPlayerEngine()

/**
 * Audio-only libmpv player backed by [JvmMpvMediampPlayer].
 *
 * Extending [JvmMpvMediampPlayer] directly instead of `MpvMediampPlayer` keeps
 * `ensureRenderContextForLoad()` returning `true` without allocating a Skia/D3D11/OpenGL
 * video render surface, since Kaori only plays audio streams.
 */
private class AudioOnlyMpvPlayer(
    context: Any,
    parentCoroutineContext: kotlin.coroutines.CoroutineContext,
    mainDispatcher: CoroutineDispatcher,
) : JvmMpvMediampPlayer(
    context = context,
    parentCoroutineContext = parentCoroutineContext,
    mainDispatcher = mainDispatcher,
    configureOptions = { handle ->
        runCatching { handle.option("vid", "no") }
        runCatching { handle.option("vo", "null") }
    },
)

internal class DesktopAudioPlayerEngine : AudioPlayerEngine {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "kaori-mpv-player").apply { isDaemon = true }
    }
    private val playerDispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + playerDispatcher)

    private val _state = MutableStateFlow(PlaybackSnapshot())
    override val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    private var player: JvmMpvMediampPlayer? = null
    private var observationJobs: List<Job> = emptyList()
    private var loadJob: Job? = null
    private var cacheJob: Job? = null
    @Volatile
    private var isReleased: Boolean = false

    private var currentRequest: PlaybackRequest? = null
    private var currentMediaData: UriMediaData? = null
    private var timeOffsetMillis: Long = 0L
    private val volumeLock = Any()
    @Volatile
    private var currentVolume: Float = 1f
    private var lastErrorMessage: String? = null
    private var isLoadingRequest: Boolean = false

    private var latestPlayerState: PlayerState = PlayerState.Initial
    private var latestRawPositionMillis: Long = 0L
    private var latestRawBufferedMillis: Long = Buffering.UNKNOWN_POSITION
    private var latestMediaProperties: MediaProperties = MediaProperties.Empty

    override fun load(request: PlaybackRequest, autoPlay: Boolean) {
        val targetVolume = request.initialVolume.coerceIn(0f, 1f)
        synchronized(volumeLock) {
            currentVolume = targetVolume
        }
        scope.launch {
            if (isReleased) return@launch
            loadJob?.cancel()
            cacheJob?.cancel()
            cacheJob = null
            currentRequest = request
            currentMediaData = null
            timeOffsetMillis = if (request.acceptRanges) {
                0L
            } else {
                request.timeOffsetSeconds.coerceAtLeast(0) * 1000L
            }
            lastErrorMessage = null
            isLoadingRequest = true
            latestRawPositionMillis = if (request.acceptRanges) {
                request.startPositionMillis.coerceAtLeast(0L)
            } else {
                0L
            }
            latestRawBufferedMillis = Buffering.UNKNOWN_POSITION
            latestMediaProperties = MediaProperties.Empty

            val initialDuration = request.track.durationSeconds.coerceAtLeast(0) * 1000L
            val initialPosition = if (request.acceptRanges) {
                request.startPositionMillis.coerceAtLeast(0L)
            } else {
                timeOffsetMillis
            }
            val effectiveVolume = synchronized(volumeLock) { currentVolume }
            _state.value = PlaybackSnapshot(
                status = PlaybackStatus.Loading,
                positionMillis = initialPosition,
                durationMillis = initialDuration,
                bufferedPositionMillis = initialPosition,
                volume = effectiveVolume,
                seekMode = currentSeekMode(request),
                errorMessage = null,
                requestId = request.requestId,
            )

            val activePlayer = ensurePlayerInitialized() ?: return@launch
            val startPos = if (request.acceptRanges) {
                request.startPositionMillis.coerceAtLeast(0L)
            } else {
                0L
            }

            loadJob = scope.launch loadMedia@{
                try {
                    val cacheKey = DesktopAudioStreamCache.buildCacheKey(request)
                    val cachedUri = if (cacheKey != null) {
                        withContext(Dispatchers.IO) {
                            DesktopAudioStreamCache.lookupCachedFileUri(cacheKey)
                        }
                    } else {
                        null
                    }
                    val targetUri = cachedUri ?: request.streamUrl
                    val volumeToApply = synchronized(volumeLock) { currentVolume }
                    activePlayer.features[AudioLevelController.Key]?.setVolume(volumeToApply)
                    val mediaData = UriMediaData(uri = targetUri)
                    activePlayer.setMediaData(
                        data = mediaData,
                        playWhenReady = autoPlay,
                        startPositionMillis = startPos,
                    )
                    if (currentRequest !== request) return@loadMedia
                    currentMediaData = mediaData
                    latestPlayerState = activePlayer.state.value
                    updateSnapshot()
                    if (cacheKey != null && cachedUri == null) {
                        cacheJob = scope.launch(Dispatchers.IO) {
                            DesktopAudioStreamCache.downloadAndCache(cacheKey, request.streamUrl)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    isLoadingRequest = false
                    // Never expose raw exception messages that may contain authenticated stream URLs.
                    lastErrorMessage = "播放失败（${t::class.simpleName ?: "ERROR"}）"
                    _state.value = _state.value.copy(
                        status = PlaybackStatus.Error,
                        errorMessage = lastErrorMessage,
                    )
                }
            }
        }
    }

    override fun play() {
        scope.launch {
            if (isReleased) return@launch
            val activePlayer = player ?: return@launch
            lastErrorMessage = null
            val request = currentRequest
            if (activePlayer.state.value.mediaStatus is MediaStatus.Ended && request?.acceptRanges != false) {
                activePlayer.seekTo(0L)
            }
            activePlayer.play()
            updateSnapshot()
        }
    }

    override fun pause() {
        scope.launch {
            if (isReleased) return@launch
            val activePlayer = player ?: return@launch
            activePlayer.pause()
            updateSnapshot()
        }
    }

    override fun stop() {
        scope.launch {
            if (isReleased) return@launch
            loadJob?.cancel()
            loadJob = null
            cacheJob?.cancel()
            cacheJob = null
            isLoadingRequest = false
            lastErrorMessage = null
            timeOffsetMillis = 0L
            latestRawPositionMillis = 0L
            latestRawBufferedMillis = Buffering.UNKNOWN_POSITION
            latestMediaProperties = MediaProperties.Empty
            player?.stopPlayback()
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

    override fun seekTo(positionMillis: Long) {
        scope.launch {
            if (isReleased) return@launch
            val request = currentRequest ?: return@launch
            if (!request.acceptRanges) {
                // Non-Range streams require a reload with timeOffsetSeconds (handled at controller layer).
                return@launch
            }
            val activePlayer = player ?: return@launch
            val safeTarget = positionMillis.coerceAtLeast(0L)
            activePlayer.seekTo(safeTarget)
            latestRawPositionMillis = safeTarget
            updateSnapshot()
        }
    }

    override fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        synchronized(volumeLock) {
            currentVolume = clamped
        }
        scope.launch {
            if (isReleased) return@launch
            val latest = synchronized(volumeLock) { currentVolume }
            _state.value = _state.value.copy(volume = latest)
            player?.features?.get(AudioLevelController.Key)?.setVolume(latest)
        }
    }

    override fun release() {
        if (isReleased) return
        isReleased = true
        scope.launch {
            loadJob?.cancel()
            loadJob = null
            cacheJob?.cancel()
            cacheJob = null
            observationJobs.forEach { it.cancel() }
            observationJobs = emptyList()
            val activePlayer = player
            player = null
            if (activePlayer != null) {
                runCatching { activePlayer.close() }
            }
            scope.cancel()
            playerDispatcher.close()
            executor.shutdown()
        }.invokeOnCompletion {
            if (!executor.isShutdown) {
                playerDispatcher.close()
                executor.shutdown()
            }
        }
    }

    private fun ensurePlayerInitialized(): JvmMpvMediampPlayer? {
        player?.let { return it }
        return try {
            val created = AudioOnlyMpvPlayer(
                context = Any(),
                parentCoroutineContext = scope.coroutineContext,
                mainDispatcher = playerDispatcher,
            )
            player = created
            created.features[AudioLevelController.Key]?.setVolume(currentVolume)
            observePlayer(created)
            created
        } catch (t: Throwable) {
            isLoadingRequest = false
            // Never expose raw native/library loader messages or filesystem paths.
            lastErrorMessage = "桌面音频引擎初始化失败（${t::class.simpleName ?: "ERROR"}）"
            _state.value = _state.value.copy(
                status = PlaybackStatus.Error,
                errorMessage = lastErrorMessage,
            )
            null
        }
    }

    private fun observePlayer(activePlayer: JvmMpvMediampPlayer) {
        val stateJob = scope.launch {
            activePlayer.state.collectLatest { playerState ->
                latestPlayerState = playerState
                when (val status = playerState.mediaStatus) {
                    is MediaStatus.Ready -> {
                        if (!playerState.isBuffering) {
                            isLoadingRequest = false
                        }
                        if (playerState.isPlaying) {
                            lastErrorMessage = null
                        }
                    }

                    is MediaStatus.Ended -> {
                        isLoadingRequest = false
                        lastErrorMessage = null
                    }

                    is MediaStatus.Error -> {
                        isLoadingRequest = false
                        lastErrorMessage = "播放失败（${status.error.code.name}）"
                    }

                    is MediaStatus.Opening -> {
                        isLoadingRequest = true
                    }

                    is MediaStatus.Idle,
                    is MediaStatus.Released,
                    -> Unit
                }
                updateSnapshot()
            }
        }

        val positionJob = scope.launch {
            activePlayer.currentPositionMillis.collectLatest { position ->
                latestRawPositionMillis = position.coerceAtLeast(0L)
                updateSnapshot()
            }
        }

        val propertiesJob = scope.launch {
            activePlayer.mediaProperties.collectLatest { properties ->
                latestMediaProperties = properties ?: MediaProperties.Empty
                updateSnapshot()
            }
        }

        val eventsJob = scope.launch {
            activePlayer.events.collect { event ->
                when (event) {
                    is PlaybackEvent.ErrorOccurred -> {
                        isLoadingRequest = false
                        lastErrorMessage = "播放失败（${event.error.code.name}）"
                        updateSnapshot()
                    }

                    is PlaybackEvent.MediaEnded -> {
                        isLoadingRequest = false
                        lastErrorMessage = null
                        updateSnapshot()
                    }

                    else -> Unit
                }
            }
        }

        val bufferingJob = activePlayer.features[Buffering.Key]?.bufferedPositionMillis?.let { flow ->
            scope.launch {
                flow.collectLatest { buffered ->
                    latestRawBufferedMillis = buffered
                    updateSnapshot()
                }
            }
        }

        observationJobs = listOfNotNull(stateJob, positionJob, propertiesJob, eventsJob, bufferingJob)
    }

    private fun updateSnapshot() {
        val request = currentRequest
        val mediaData = currentMediaData
        val requestId = request?.requestId?.takeIf { mediaData != null && player?.mediaData?.value === mediaData }
        val seekMode = request?.let(::currentSeekMode) ?: SeekMode.Range
        val trackDurationMillis = request?.track?.durationSeconds?.coerceAtLeast(0)?.times(1000L) ?: 0L
        val mediaDurationMillis = latestMediaProperties.durationMillis?.takeIf { it > 0L } ?: 0L
        val durationMillis = when {
            request != null && !request.acceptRanges && trackDurationMillis > 0L -> trackDurationMillis
            mediaDurationMillis > 0L -> mediaDurationMillis
            else -> trackDurationMillis
        }

        val positionMillis = (timeOffsetMillis + latestRawPositionMillis.coerceAtLeast(0L)).let { pos ->
            if (durationMillis > 0L) pos.coerceAtMost(durationMillis) else pos
        }
        val bufferedPositionMillis = if (
            latestRawBufferedMillis != Buffering.UNKNOWN_POSITION && latestRawBufferedMillis >= 0L
        ) {
            (timeOffsetMillis + latestRawBufferedMillis).let { buf ->
                if (durationMillis > 0L) buf.coerceAtMost(durationMillis) else buf
            }
        } else {
            positionMillis
        }

        val ps = latestPlayerState
        val status = when {
            lastErrorMessage != null || ps.mediaStatus is MediaStatus.Error -> PlaybackStatus.Error
            ps.mediaStatus is MediaStatus.Ended -> PlaybackStatus.Ended
            ps.mediaStatus is MediaStatus.Opening || ps.isBuffering -> PlaybackStatus.Loading
            ps.mediaStatus is MediaStatus.Ready && ps.isPlaying -> PlaybackStatus.Playing
            ps.mediaStatus is MediaStatus.Ready && ps.playWhenReady && isLoadingRequest -> PlaybackStatus.Loading
            ps.mediaStatus is MediaStatus.Ready -> PlaybackStatus.Paused
            isLoadingRequest -> PlaybackStatus.Loading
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
            requestId = requestId,
        )
    }

    private fun currentSeekMode(request: PlaybackRequest): SeekMode {
        return if (request.acceptRanges) SeekMode.Range else SeekMode.TimeOffset
    }
}
