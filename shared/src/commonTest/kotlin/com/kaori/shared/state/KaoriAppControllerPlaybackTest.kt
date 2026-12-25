package com.kaori.shared.state

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ReplayGainInfo
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.playback.AudioPlayerEngine
import com.kaori.shared.core.playback.KaoriMediaSessionActions
import com.kaori.shared.core.playback.PlaybackRequest
import com.kaori.shared.core.playback.PlaybackSnapshot
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.playback.RepeatMode
import com.kaori.shared.core.playback.ReplayGainMode
import com.kaori.shared.core.playback.ScrobbleQueue
import com.kaori.shared.core.playback.SeekMode
import com.kaori.shared.core.settings.PlaybackPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KaoriAppControllerPlaybackTest {
    @Test
    fun playTrackLoadsImmediatelyWithoutWaitingForProbe() = runTest {
        val engine = FakeAudioPlayerEngine()
        val probeStarted = CompletableDeferred<Unit>()
        val probeGate = CompletableDeferred<Unit>()
        val factory = testClientFactory(probeStarted = probeStarted, probeGate = probeGate)
        val controller = createController(
            engine = engine,
            queue = listOf(realTrack("t-1"), realTrack("t-2")),
            factory = factory,
        )
        try {
            controller.playTrack(0)

            assertEquals(1, engine.loads.size)
            val loaded = engine.loads.single()
            assertEquals("t-1", loaded.request.track.id)
            assertTrue(loaded.request.streamUrl.contains("/rest/stream"))
            assertTrue(loaded.request.acceptRanges)
            assertTrue(loaded.autoPlay)
            assertFalse(probeGate.isCompleted)

            withContext(Dispatchers.Default) {
                withTimeout(5_000L) { probeStarted.await() }
            }
            assertTrue(probeStarted.isCompleted)
            assertFalse(probeGate.isCompleted)
        } finally {
            probeGate.complete(Unit)
            controller.close()
        }
    }

    @Test
    fun seekToUsesDirectForRangeStreamsAndReloadForTimeOffsetStreams() = runTest {
        val tracks = listOf(
            realTrack("t-1", durationSeconds = 200).copy(
                replayGain = ReplayGainInfo(trackGain = -12.0, trackPeak = 1.0),
            ),
        )

        val rangeEngine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val rangeController = createController(rangeEngine, tracks, testClientFactory(acceptRanges = "bytes"))
        try {
            rangeController.playTrack(0)
            rangeController.awaitState { it.playback.status == PlaybackStatus.Playing }

            rangeController.seekTo(60_000L)

            assertEquals(listOf(60_000L), rangeEngine.seeks)
            assertEquals(1, rangeEngine.loads.size)
        } finally {
            rangeController.close()
        }

        val probeDone = CompletableDeferred<Unit>()
        val timeOffsetEngine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val timeOffsetController = createController(
            timeOffsetEngine,
            tracks,
            testClientFactory(acceptRanges = "none", probeCompleted = probeDone),
        )
        try {
            timeOffsetController.playTrack(0)
            timeOffsetController.awaitState { it.playback.status == PlaybackStatus.Playing }
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) { probeDone.await() }
                delay(200L)
            }

            timeOffsetController.seekTo(90_500L)

            assertEquals(2, timeOffsetEngine.loads.size)
            val reload = timeOffsetEngine.loads[1]
            assertFalse(reload.request.acceptRanges)
            assertEquals(90, reload.request.timeOffsetSeconds)
            assertEquals(90_500L, reload.request.startPositionMillis)
            assertTrue(reload.request.streamUrl.contains("timeOffset=90"))
            assertEquals(timeOffsetEngine.loads.first().request.initialVolume, reload.request.initialVolume)
            assertTrue(reload.autoPlay)
            assertTrue(timeOffsetEngine.seeks.isEmpty())

            timeOffsetEngine.emit(timeOffsetEngine.state.value.copy(status = PlaybackStatus.Loading, playWhenReady = true))
            timeOffsetController.awaitState { it.playback.status == PlaybackStatus.Loading }
            timeOffsetController.seekTo(112_000L)

            val secondReload = timeOffsetEngine.loads.last()
            assertEquals(112, secondReload.request.timeOffsetSeconds)
            assertEquals(reload.request.initialVolume, secondReload.request.initialVolume)
            assertTrue(secondReload.autoPlay)
        } finally {
            timeOffsetController.close()
        }
    }

    @Test
    fun endedAutoAdvancesAndStopsAtQueueEndForRepeatOff() = runTest {
        val engine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val tracks = listOf(realTrack("t-1"), realTrack("t-2"))
        val controller = createController(engine, tracks, testClientFactory())
        try {
            controller.playTrack(0)
            controller.awaitState { it.playback.status == PlaybackStatus.Playing }

            engine.emit(endedSnapshot(tracks[0], requestId = engine.loads.last().request.requestId))
            controller.awaitState {
                it.currentTrackIndex == 1 && it.playback.status == PlaybackStatus.Playing
            }
            assertEquals(2, engine.loads.size)
            assertEquals("t-2", engine.loads[1].request.track.id)
            assertTrue(engine.loads[1].autoPlay)

            engine.emit(endedSnapshot(tracks[1], requestId = engine.loads.last().request.requestId))
            waitUntil { engine.stopCalls == 1 }
            controller.awaitState { it.playback.status == PlaybackStatus.Idle }
            assertEquals(1, controller.state.value.currentTrackIndex)
            assertFalse(controller.state.value.isPlaying)
            assertEquals(2, engine.loads.size)
        } finally {
            controller.close()
        }
    }

    @Test
    fun endedLoopsWithRepeatAllAndReplaysCurrentWithRepeatOneWithoutDuplicateTriggers() = runTest {
        val tracks = listOf(realTrack("t-1"), realTrack("t-2"))

        val allEngine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val allController = createController(allEngine, tracks, testClientFactory())
        try {
            allController.cycleRepeatMode()
            assertEquals(RepeatMode.All, allController.state.value.repeatMode)
            allController.playTrack(0)
            allController.awaitState { it.playback.status == PlaybackStatus.Playing }

            allEngine.emit(endedSnapshot(tracks[0], requestId = allEngine.loads.last().request.requestId))
            allController.awaitState {
                it.currentTrackIndex == 1 && it.playback.status == PlaybackStatus.Playing
            }
            allEngine.emit(endedSnapshot(tracks[1], requestId = allEngine.loads.last().request.requestId))
            allController.awaitState {
                it.currentTrackIndex == 0 && it.playback.status == PlaybackStatus.Playing
            }
            assertEquals(3, allEngine.loads.size)
            assertEquals("t-1", allEngine.loads[2].request.track.id)
        } finally {
            allController.close()
        }

        val oneEngine = FakeAudioPlayerEngine(autoEmitOnLoad = false)
        val oneController = createController(oneEngine, tracks, testClientFactory())
        try {
            oneController.cycleRepeatMode()
            oneController.cycleRepeatMode()
            assertEquals(RepeatMode.One, oneController.state.value.repeatMode)
            oneController.playTrack(0)

            val firstRequestId = oneEngine.loads.last().request.requestId
            oneEngine.emit(endedSnapshot(tracks[0], requestId = firstRequestId))
            waitUntil { oneEngine.loads.size == 2 }
            assertEquals("t-1", oneEngine.loads[1].request.track.id)
            assertEquals(0, oneController.state.value.currentTrackIndex)

            oneEngine.emit(endedSnapshot(tracks[0], requestId = firstRequestId))
            withContext(Dispatchers.Default) { delay(150L) }
            assertEquals(2, oneEngine.loads.size)

            oneEngine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 10_000L,
                    durationMillis = 200_000L,
                ),
            )
            oneController.awaitState { it.playback.status == PlaybackStatus.Playing }
            oneEngine.emit(endedSnapshot(tracks[0], requestId = oneEngine.loads.last().request.requestId))
            waitUntil { oneEngine.loads.size == 3 }
            assertEquals("t-1", oneEngine.loads[2].request.track.id)
        } finally {
            oneController.close()
        }
    }

    @Test
    fun previousTrackSeeksToStartWhenPositionExceedsThreeSeconds() = runTest {
        val engine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val tracks = listOf(realTrack("t-1"), realTrack("t-2"))
        val controller = createController(engine, tracks, testClientFactory())
        try {
            controller.playTrack(1)
            controller.awaitState { it.playback.status == PlaybackStatus.Playing }

            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 4_000L,
                    durationMillis = 200_000L,
                    seekMode = SeekMode.Range,
                ),
            )
            controller.awaitState { it.playback.positionMillis == 4_000L }

            controller.previousTrack()

            assertEquals(listOf(0L), engine.seeks)
            assertEquals(1, controller.state.value.currentTrackIndex)
            assertEquals(1, engine.loads.size)
        } finally {
            controller.close()
        }
    }

    @Test
    fun scrobbleIsEnqueuedOnlyOncePerSessionAfterThreshold() = runTest {
        val scrobbleCalls = MutableStateFlow(0)
        val queue = ScrobbleQueue(InMemorySettingsStorage())
        val engine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val track = realTrack("t-1", durationSeconds = 200)
        val controller = createController(
            engine = engine,
            queue = listOf(track),
            factory = testClientFactory(scrobbleCalls = scrobbleCalls),
            scrobbleQueue = queue,
        )
        try {
            controller.playTrack(0)
            controller.awaitState { it.playback.status == PlaybackStatus.Playing }

            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 10_000L,
                    durationMillis = 200_000L,
                ),
            )
            controller.awaitState { it.playback.positionMillis == 10_000L }
            withContext(Dispatchers.Default) { delay(100L) }
            assertEquals(0, scrobbleCalls.value)
            assertTrue(queue.pending.isEmpty())

            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 100_000L,
                    durationMillis = 200_000L,
                ),
            )
            controller.awaitState { it.playback.positionMillis == 100_000L }
            waitUntil { scrobbleCalls.value == 1 && queue.pending.isEmpty() }

            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 120_000L,
                    durationMillis = 200_000L,
                ),
            )
            controller.awaitState { it.playback.positionMillis == 120_000L }
            withContext(Dispatchers.Default) { delay(150L) }
            assertEquals(1, scrobbleCalls.value)
            assertTrue(queue.pending.isEmpty())
        } finally {
            controller.close()
        }
    }

    @Test
    fun scrobbleDisabledSkipsEnqueueAndKeepsPendingRecordsUntilManualFlush() = runTest {
        val scrobbleCalls = MutableStateFlow(0)
        val queue = ScrobbleQueue(InMemorySettingsStorage())
        assertTrue(queue.enqueue(testServer.id, "t-pending", "old-session", 1L))
        val engine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val track = realTrack("t-1", durationSeconds = 200)
        val controller = createController(
            engine = engine,
            queue = listOf(track),
            factory = testClientFactory(scrobbleCalls = scrobbleCalls),
            scrobbleQueue = queue,
            playbackPreferences = PlaybackPreferences(scrobbleEnabled = false),
        )
        try {
            assertEquals(1, controller.state.value.scrobblePendingCount)
            controller.playTrack(0)
            controller.awaitState { it.playback.status == PlaybackStatus.Playing }

            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 100_000L,
                    durationMillis = 200_000L,
                ),
            )
            controller.awaitState { it.playback.positionMillis == 100_000L }
            withContext(Dispatchers.Default) { delay(120L) }
            assertEquals(0, scrobbleCalls.value)
            assertEquals(1, queue.pending.size)
            assertEquals(1, controller.state.value.scrobblePendingCount)

            controller.flushScrobbleQueue()
            waitUntil { scrobbleCalls.value == 1 && queue.pending.isEmpty() }
            controller.awaitState { it.scrobblePendingCount == 0 }
        } finally {
            controller.close()
        }
    }

    @Test
    fun closeReleasesAudioEngine() {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(
            engine = engine,
            queue = listOf(realTrack("t-1")),
            factory = testClientFactory(),
        )

        controller.playTrack(0)
        controller.close()

        assertEquals(1, engine.releaseCalls)
    }

    @Test
    fun trackSwitchPassesReplayGainVolumeAtomicallyInsideLoadWithoutPreBoost() = runTest {
        val engine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val quietTrack = realTrack("quiet").copy(
            replayGain = ReplayGainInfo(trackGain = -12.0, trackPeak = 1.0),
        )
        val loudTrack = realTrack("loud").copy(
            replayGain = ReplayGainInfo(trackGain = 0.0, trackPeak = 1.0),
        )
        val controller = createController(
            engine = engine,
            queue = listOf(quietTrack, loudTrack),
            factory = testClientFactory(),
        )
        try {
            controller.updatePlaybackPreferences {
                it.copy(replayGainMode = ReplayGainMode.Track, replayGainPreAmpDb = 0.0)
            }
            engine.volumeCalls.clear()
            engine.events.clear()

            controller.playTrack(0)
            controller.awaitState { it.playback.status == PlaybackStatus.Playing }
            assertEquals(1, engine.loads.size)
            val quietExpected = engine.loads[0].request.initialVolume
            assertTrue(quietExpected < 0.3f, "Expected attenuated ReplayGain volume for -12dB track, got $quietExpected")
            assertTrue(
                engine.events.first() == "load:quiet",
                "Expected load() to be called directly without pre-load setVolume(), events=${engine.events}",
            )

            engine.events.clear()
            controller.nextTrack()
            controller.awaitState { it.currentTrackIndex == 1 }
            assertEquals(2, engine.loads.size)
            val loudExpected = engine.loads[1].request.initialVolume
            assertTrue(loudExpected > 0.9f, "Expected full ReplayGain volume for 0dB track, got $loudExpected")
            assertTrue(
                engine.events.first() == "load:loud",
                "Expected nextTrack() NOT to call setVolume() before load() (avoids outgoing blast), events=${engine.events}",
            )
            assertTrue(
                engine.volumeCalls.isEmpty(),
                "Expected zero standalone setVolume() calls during track switches, got ${engine.volumeCalls}",
            )
        } finally {
            controller.close()
        }
    }

    @Test
    fun replayingTheSameTrackKeepsItsOriginalSmartGain() = runTest {
        val engine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val track = realTrack("t-1").copy(
            albumId = "album-1",
            replayGain = ReplayGainInfo(trackGain = -12.0, albumGain = 0.0),
        )
        val controller = createController(engine, listOf(track), testClientFactory())
        try {
            controller.playTrack(0)
            controller.awaitState { it.playback.status == PlaybackStatus.Playing }

            controller.playTrack(0)

            assertEquals(2, engine.loads.size)
            val initialGain = engine.loads.first().request.initialVolume
            assertTrue(initialGain < 0.3f)
            assertEquals(initialGain, engine.loads.last().request.initialVolume)
        } finally {
            controller.close()
        }
    }

    @Test
    fun staleEndedSnapshotWithoutRequestIdDuringNextLoadDoesNotSkipTrack() = runTest {
        val engine = FakeAudioPlayerEngine(autoEmitOnLoad = false)
        val tracks = listOf(realTrack("t-1"), realTrack("t-2"), realTrack("t-3"))
        val controller = createController(engine, tracks, testClientFactory())
        try {
            controller.playTrack(0)
            val firstRequestId = engine.loads[0].request.requestId
            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 10_000L,
                    durationMillis = 200_000L,
                    requestId = firstRequestId,
                ),
            )
            controller.awaitState { it.currentTrackIndex == 0 && it.playback.status == PlaybackStatus.Playing }

            controller.nextTrack()
            assertEquals(2, engine.loads.size)
            assertEquals("t-2", engine.loads[1].request.track.id)
            val loadingRequestId = engine.loads[1].request.requestId
            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Loading,
                    positionMillis = 0L,
                    durationMillis = 200_000L,
                    requestId = loadingRequestId,
                ),
            )
            controller.awaitState {
                it.currentTrackIndex == 1 && it.playback.status == PlaybackStatus.Loading
            }

            engine.emit(endedSnapshot(tracks[0]))

            withContext(Dispatchers.Default) { delay(200L) }
            assertEquals(1, controller.state.value.currentTrackIndex)
            assertEquals("t-2", controller.state.value.currentTrack?.id)
            assertEquals(2, engine.loads.size)
            assertTrue(controller.state.value.playback.status != PlaybackStatus.Ended)
        } finally {
            controller.close()
        }
    }

    @Test
    fun matchingEndedSnapshotForLoadingTrackStillAdvancesQueue() = runTest {
        val engine = FakeAudioPlayerEngine(autoEmitOnLoad = false)
        val tracks = listOf(realTrack("t-1"), realTrack("t-2"), realTrack("t-3"))
        val controller = createController(engine, tracks, testClientFactory())
        try {
            controller.playTrack(0)
            controller.nextTrack()
            assertEquals(2, engine.loads.size)
            val loadingRequestId = engine.loads[1].request.requestId
            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Loading,
                    positionMillis = 0L,
                    durationMillis = 200_000L,
                    requestId = loadingRequestId,
                ),
            )
            controller.awaitState {
                it.currentTrackIndex == 1 && it.playback.status == PlaybackStatus.Loading
            }

            engine.emit(endedSnapshot(tracks[1], requestId = loadingRequestId))

            controller.awaitState {
                it.currentTrackIndex == 2 && it.currentTrack?.id == "t-3"
            }
            waitUntil { engine.loads.size == 3 }
            assertEquals("t-3", engine.loads[2].request.track.id)
        } finally {
            controller.close()
        }
    }

    @Test
    fun mediaSessionSkipActionsDelegateToControllerQueueAndClearOnClose() = runTest {
        val engine = FakeAudioPlayerEngine(autoEmitOnLoad = true)
        val controller = createController(
            engine = engine,
            queue = listOf(realTrack("t-1"), realTrack("t-2")),
            factory = testClientFactory(),
        )
        controller.playTrack(0)
        controller.awaitState { it.currentTrackIndex == 0 }

        KaoriMediaSessionActions.onSkipNext?.invoke()
        controller.awaitState { it.currentTrackIndex == 1 }

        KaoriMediaSessionActions.onSkipPrevious?.invoke()
        controller.awaitState { it.currentTrackIndex == 0 }

        controller.close()
        assertEquals(null, KaoriMediaSessionActions.onSkipNext)
        assertEquals(null, KaoriMediaSessionActions.onSkipPrevious)
    }
}

private class FakeAudioPlayerEngine(
    var autoEmitOnLoad: Boolean = false,
) : AudioPlayerEngine {
    data class LoadedRequest(
        val request: PlaybackRequest,
        val autoPlay: Boolean,
    )

    private val _state = MutableStateFlow(PlaybackSnapshot())
    override val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    val loads = mutableListOf<LoadedRequest>()
    val seeks = mutableListOf<Long>()
    val volumeCalls = mutableListOf<Float>()
    val events = mutableListOf<String>()
    var stopCalls = 0
    var releaseCalls = 0

    override fun load(request: PlaybackRequest, autoPlay: Boolean) {
        events += "load:${request.track.id}"
        loads += LoadedRequest(request, autoPlay)
        if (autoEmitOnLoad) {
            _state.value = PlaybackSnapshot(
                status = if (autoPlay) PlaybackStatus.Playing else PlaybackStatus.Paused,
                positionMillis = request.startPositionMillis,
                durationMillis = request.track.durationSeconds.coerceAtLeast(0) * 1000L,
                seekMode = if (request.acceptRanges) SeekMode.Range else SeekMode.TimeOffset,
                volume = request.initialVolume,
            )
        }
    }

    override fun play() {
        _state.value = _state.value.copy(status = PlaybackStatus.Playing)
    }

    override fun pause() {
        _state.value = _state.value.copy(status = PlaybackStatus.Paused)
    }

    override fun stop() {
        stopCalls++
        _state.value = PlaybackSnapshot(volume = _state.value.volume)
    }

    override fun seekTo(positionMillis: Long) {
        seeks += positionMillis
        _state.value = _state.value.copy(positionMillis = positionMillis)
    }

    override fun setVolume(volume: Float) {
        events += "setVolume:$volume"
        volumeCalls += volume
        _state.value = _state.value.copy(volume = volume)
    }

    override fun release() {
        releaseCalls++
    }

    fun emit(snapshot: PlaybackSnapshot) {
        _state.value = snapshot
    }
}

private val testServer = ServerConfig(
    id = "srv-1",
    name = "Test",
    baseUrl = "http://localhost:4533",
    authMode = AuthMode.ApiKey,
    apiKey = "nds_test",
)

private fun realTrack(id: String, durationSeconds: Int = 200): Track = Track(
    id = id,
    title = "Track $id",
    artist = "Artist",
    album = "Album",
    durationSeconds = durationSeconds,
)

private fun endedSnapshot(
    track: Track,
    requestId: String? = null,
): PlaybackSnapshot = PlaybackSnapshot(
    status = PlaybackStatus.Ended,
    positionMillis = track.durationSeconds * 1000L,
    durationMillis = track.durationSeconds * 1000L,
    requestId = requestId,
)

private fun createController(
    engine: FakeAudioPlayerEngine,
    queue: List<Track>,
    factory: OpenSubsonicClientFactory,
    scrobbleQueue: ScrobbleQueue? = null,
    playbackPreferences: PlaybackPreferences = PlaybackPreferences(),
): KaoriAppController = KaoriAppController(
    initialState = KaoriUiState(
        queue = queue,
        currentTrackIndex = 0,
        servers = listOf(testServer),
        activeServerId = testServer.id,
        playbackPreferences = playbackPreferences,
    ),
    clientFactory = factory,
    audioEngine = engine,
    scrobbleQueue = scrobbleQueue,
)

private fun testClientFactory(
    acceptRanges: String = "bytes",
    scrobbleCalls: MutableStateFlow<Int>? = null,
    probeStarted: CompletableDeferred<Unit>? = null,
    probeGate: CompletableDeferred<Unit>? = null,
    probeCompleted: CompletableDeferred<Unit>? = null,
): OpenSubsonicClientFactory {
    val engine = MockEngine { request ->
        when (request.url.encodedPath) {
            "/rest/stream" -> {
                if (request.method == HttpMethod.Head) {
                    probeStarted?.complete(Unit)
                    probeGate?.await()
                }
                val response = respond(
                    content = "",
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("audio/mpeg"),
                        HttpHeaders.AcceptRanges to listOf(acceptRanges),
                        HttpHeaders.ContentLength to listOf("1000"),
                    ),
                )
                probeCompleted?.complete(Unit)
                response
            }

            "/rest/scrobble" -> {
                scrobbleCalls?.update { it + 1 }
                respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }

            "/rest/reportPlayback" -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
        }
    }
    return OpenSubsonicClientFactory(
        httpClient = HttpClient(engine),
        saltProvider = { "test-salt" },
    )
}

private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, "application/json")

private fun okEnvelope(): String =
    """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.55.0","openSubsonic":true}}"""

private suspend fun waitUntil(
    timeoutMillis: Long = 5_000L,
    condition: () -> Boolean,
) {
    withContext(Dispatchers.Default) {
        withTimeout(timeoutMillis) {
            while (!condition()) {
                delay(10L)
            }
        }
    }
}

private suspend fun KaoriAppController.awaitState(predicate: (KaoriUiState) -> Boolean) {
    withContext(Dispatchers.Default) {
        withTimeout(5_000L) { state.first(predicate) }
    }
}
