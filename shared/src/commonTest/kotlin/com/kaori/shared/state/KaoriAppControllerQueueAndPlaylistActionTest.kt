package com.kaori.shared.state

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.playback.AudioPlayerEngine
import com.kaori.shared.core.playback.PlaybackRequest
import com.kaori.shared.core.playback.PlaybackSessionStore
import com.kaori.shared.core.playback.PlaybackSnapshot
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.playback.ReconnectedMediaInfo
import com.kaori.shared.core.playback.ReconnectedMediaProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaoriAppControllerQueueAndPlaylistActionTest {
    @Test
    fun playNextOnEmptyQueueLoadsAndPlaysImmediately() = runTest {
        val engine = QueueTestAudioEngine()
        val store = PlaybackSessionStore(InMemorySettingsStorage())
        val trackA = testTrack("t-a")
        val controller = queueController(
            initialState = KaoriUiState(
                queue = emptyList(),
                currentTrackIndex = -1,
                servers = listOf(queueTestServer),
                activeServerId = queueTestServer.id,
            ),
            audioEngine = engine,
            sessionStore = store,
        )
        try {
            controller.playNext(trackA)
            val state = controller.state.value
            assertEquals(listOf("t-a"), state.queue.map { it.id })
            assertEquals(0, state.currentTrackIndex)
            assertEquals("t-a", state.currentTrack?.id)
            assertTrue(engine.loads.single().autoPlay)
            controller.awaitState { it.isPlaying && it.playback.status == PlaybackStatus.Playing }
            assertEquals(listOf("t-a"), store.load(queueTestServer.id)?.queue?.map { it.id })
        } finally {
            controller.close()
        }
    }

    @Test
    fun playNextInsertsAfterCurrentAndMovesExistingWithoutDuplicating() = runTest {
        val store = PlaybackSessionStore(InMemorySettingsStorage())
        val a = testTrack("t-a")
        val b = testTrack("t-b")
        val c = testTrack("t-c")
        val d = testTrack("t-d")
        val x = testTrack("t-x")
        val controller = queueController(
            initialState = KaoriUiState(
                queue = listOf(a, b, c, d),
                currentTrackIndex = 1,
                servers = listOf(queueTestServer),
                activeServerId = queueTestServer.id,
            ),
            sessionStore = store,
        )
        try {
            // Insert new track after current (b at index 1)
            controller.playNext(x)
            assertEquals(listOf("t-a", "t-b", "t-x", "t-c", "t-d"), controller.state.value.queue.map { it.id })
            assertEquals(1, controller.state.value.currentTrackIndex)
            assertEquals("t-b", controller.state.value.currentTrack?.id)

            // Move later track (d) right after current without duplicating
            controller.playNext(d)
            assertEquals(listOf("t-a", "t-b", "t-d", "t-x", "t-c"), controller.state.value.queue.map { it.id })
            assertEquals(1, controller.state.value.currentTrackIndex)
            assertEquals("t-b", controller.state.value.currentTrack?.id)

            // Move earlier track (a) right after current without duplicating
            controller.playNext(a)
            assertEquals(listOf("t-b", "t-a", "t-d", "t-x", "t-c"), controller.state.value.queue.map { it.id })
            assertEquals(0, controller.state.value.currentTrackIndex)
            assertEquals("t-b", controller.state.value.currentTrack?.id)
            assertEquals(listOf("t-b", "t-a", "t-d", "t-x", "t-c"), store.load(queueTestServer.id)?.queue?.map { it.id })
            assertEquals(0, store.load(queueTestServer.id)?.currentTrackIndex)
        } finally {
            controller.close()
        }
    }

    @Test
    fun addToQueuePlaysWhenEmptyAndAppendsWhenNonEmpty() = runTest {
        val engine = QueueTestAudioEngine()
        val store = PlaybackSessionStore(InMemorySettingsStorage())
        val a = testTrack("t-a")
        val b = testTrack("t-b")
        val controller = queueController(
            initialState = KaoriUiState(
                queue = emptyList(),
                currentTrackIndex = -1,
                servers = listOf(queueTestServer),
                activeServerId = queueTestServer.id,
            ),
            audioEngine = engine,
            sessionStore = store,
        )
        try {
            controller.addToQueue(a)
            assertEquals(listOf("t-a"), controller.state.value.queue.map { it.id })
            assertEquals(0, controller.state.value.currentTrackIndex)
            assertTrue(engine.loads.single().autoPlay)
            controller.awaitState { it.isPlaying && it.playback.status == PlaybackStatus.Playing }

            controller.addToQueue(b)
            assertEquals(listOf("t-a", "t-b"), controller.state.value.queue.map { it.id })
            assertEquals(0, controller.state.value.currentTrackIndex)
            assertEquals("t-a", controller.state.value.currentTrack?.id)
            assertEquals(1, engine.loads.size)
            assertEquals(listOf("t-a", "t-b"), store.load(queueTestServer.id)?.queue?.map { it.id })
        } finally {
            controller.close()
        }
    }

    @Test
    fun removeFromQueueAdjustsIndexAdvancesAndClearsWhenLast() = runTest {
        val engine = QueueTestAudioEngine()
        val store = PlaybackSessionStore(InMemorySettingsStorage())
        val a = testTrack("t-a")
        val b = testTrack("t-b")
        val c = testTrack("t-c")
        val controller = queueController(
            initialState = KaoriUiState(
                queue = listOf(a, b, c),
                currentTrackIndex = 1,
                isPlaying = true,
                playbackSource = PlaybackSource(PlaybackSourceType.Album, "al-1", "Album"),
                queueOpen = true,
                nowPlayingOpen = true,
                servers = listOf(queueTestServer),
                activeServerId = queueTestServer.id,
            ),
            audioEngine = engine,
            sessionStore = store,
        )
        try {
            // Remove before current: currentTrackIndex decrements, currentTrack stays b
            controller.removeFromQueue(0)
            assertEquals(listOf("t-b", "t-c"), controller.state.value.queue.map { it.id })
            assertEquals(0, controller.state.value.currentTrackIndex)
            assertEquals("t-b", controller.state.value.currentTrack?.id)
            assertEquals(0, engine.loads.size)

            // Remove current: advances to c and loads it
            controller.removeFromQueue(0)
            assertEquals(listOf("t-c"), controller.state.value.queue.map { it.id })
            assertEquals(0, controller.state.value.currentTrackIndex)
            assertEquals("t-c", controller.state.value.currentTrack?.id)
            assertEquals(1, engine.loads.size)
            assertEquals("t-c", engine.loads.last().request.track.id)

            // Remove last remaining item: clears queue, stops engine, closes overlays
            controller.removeFromQueue(0)
            val cleared = controller.state.value
            assertTrue(cleared.queue.isEmpty())
            assertEquals(-1, cleared.currentTrackIndex)
            assertNull(cleared.currentTrack)
            assertFalse(cleared.isPlaying)
            assertFalse(cleared.queueOpen)
            assertFalse(cleared.nowPlayingOpen)
            assertNull(cleared.playbackSource)
            assertTrue(engine.stopCalls >= 1)
            assertNull(store.load(queueTestServer.id))
        } finally {
            controller.close()
        }
    }

    @Test
    fun moveQueueItemTracksCurrentAndCrossings() = runTest {
        val store = PlaybackSessionStore(InMemorySettingsStorage())
        val a = testTrack("t-a")
        val b = testTrack("t-b")
        val c = testTrack("t-c")
        val d = testTrack("t-d")
        val controller = queueController(
            initialState = KaoriUiState(
                queue = listOf(a, b, c, d),
                currentTrackIndex = 1,
                servers = listOf(queueTestServer),
                activeServerId = queueTestServer.id,
            ),
            sessionStore = store,
        )
        try {
            // Move current (b: 1 -> 3)
            controller.moveQueueItem(1, 3)
            assertEquals(listOf("t-a", "t-c", "t-d", "t-b"), controller.state.value.queue.map { it.id })
            assertEquals(3, controller.state.value.currentTrackIndex)
            assertEquals("t-b", controller.state.value.currentTrack?.id)

            // Move current back (b: 3 -> 1)
            controller.moveQueueItem(3, 1)
            assertEquals(listOf("t-a", "t-b", "t-c", "t-d"), controller.state.value.queue.map { it.id })
            assertEquals(1, controller.state.value.currentTrackIndex)
            assertEquals("t-b", controller.state.value.currentTrack?.id)

            // Move before current to after current (a: 0 -> 2)
            controller.moveQueueItem(0, 2)
            assertEquals(listOf("t-b", "t-c", "t-a", "t-d"), controller.state.value.queue.map { it.id })
            assertEquals(0, controller.state.value.currentTrackIndex)
            assertEquals("t-b", controller.state.value.currentTrack?.id)

            // Move after current to before current (d: 3 -> 0)
            controller.moveQueueItem(3, 0)
            assertEquals(listOf("t-d", "t-b", "t-c", "t-a"), controller.state.value.queue.map { it.id })
            assertEquals(1, controller.state.value.currentTrackIndex)
            assertEquals("t-b", controller.state.value.currentTrack?.id)
            assertEquals(1, store.load(queueTestServer.id)?.currentTrackIndex)
        } finally {
            controller.close()
        }
    }

    @Test
    fun clearQueueStopsEngineAndResetsStateAndStore() = runTest {
        val engine = QueueTestAudioEngine()
        val store = PlaybackSessionStore(InMemorySettingsStorage())
        val a = testTrack("t-a")
        val b = testTrack("t-b")
        val controller = queueController(
            initialState = KaoriUiState(
                queue = listOf(a, b),
                currentTrackIndex = 0,
                isPlaying = true,
                queueOpen = true,
                nowPlayingOpen = true,
                nowPlayingLyricsOpen = true,
                playbackSource = PlaybackSource(PlaybackSourceType.Playlist, "pl-1", "My List"),
                servers = listOf(queueTestServer),
                activeServerId = queueTestServer.id,
            ),
            audioEngine = engine,
            sessionStore = store,
        )
        try {
            controller.playTrack(0)
            assertNotNull(store.load(queueTestServer.id))

            controller.clearQueue()
            val state = controller.state.value
            assertTrue(state.queue.isEmpty())
            assertEquals(-1, state.currentTrackIndex)
            assertNull(state.currentTrack)
            assertFalse(state.isPlaying)
            assertFalse(state.queueOpen)
            assertFalse(state.nowPlayingOpen)
            assertFalse(state.nowPlayingLyricsOpen)
            assertNull(state.playbackSource)
            assertTrue(engine.stopCalls >= 1)
            assertNull(store.load(queueTestServer.id))
        } finally {
            controller.close()
        }
    }

    @Test
    fun addTrackToPlaylistUpdatesWritablePlaylistAndRejectsReadonly() = runTest {
        val track = testTrack("t-add", durationSeconds = 180)
        val addedSongIds = MutableStateFlow<List<String>>(emptyList())
        val updateCalls = MutableStateFlow(0)
        val controller = queueController(
            initialState = KaoriUiState(
                servers = listOf(queueTestServer),
                activeServerId = queueTestServer.id,
            ),
            httpEngine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/getPlaylists" -> respond(
                        queueJsonEnvelope(
                            """"playlists":{"playlist":[{"id":"pl-w","name":"Writable","songCount":${if (updateCalls.value > 0) 2 else 1},"duration":${if (updateCalls.value > 0) 380 else 200},"readonly":false},""" +
                                """{"id":"pl-r","name":"Readonly","songCount":2,"duration":400,"readonly":true}]}""",
                        ),
                        HttpStatusCode.OK,
                        queueJsonHeaders(),
                    )
                    "/rest/getPlaylist" -> respond(
                        queueJsonEnvelope(
                            """"playlist":{"id":"pl-w","name":"Writable","songCount":1,"duration":200,"readonly":false,"entry":[{""" +
                                """"id":"t-old","title":"Old","artist":"Artist","album":"Album","duration":200}]}""",
                        ),
                        HttpStatusCode.OK,
                        queueJsonHeaders(),
                    )
                    "/rest/updatePlaylist" -> {
                        updateCalls.update { it + 1 }
                        addedSongIds.value = request.url.parameters.getAll("songIdToAdd").orEmpty()
                        respond(queueOkEnvelope(), HttpStatusCode.OK, queueJsonHeaders())
                    }
                    else -> respond(queueOkEnvelope(), HttpStatusCode.OK, queueJsonHeaders())
                }
            },
        )
        try {
            controller.selectLibrarySection(LibrarySection.Playlists)
            controller.awaitState {
                LibrarySection.Playlists in it.loadedLibrarySections && it.libraryPlaylists.size == 2
            }
            controller.openPlaylist("pl-w")
            controller.awaitState { it.playlistDetail?.id == "pl-w" && !it.playlistDetailLoading }

            // Readonly rejected without HTTP call
            controller.openAddToPlaylist(track)
            controller.addTrackToPlaylist("pl-r", track)
            withContext(Dispatchers.Default) { delay(80L) }
            assertEquals(0, updateCalls.value)
            assertNotNull(controller.state.value.addToPlaylistError)
            assertFalse(controller.state.value.addToPlaylistErrorIsCredential)

            // Writable succeeds, updates detail & library counts, closes sheet
            controller.addTrackToPlaylist("pl-w", track)
            val state = controller.awaitState { it.addToPlaylistTrack == null && it.playlistDetail?.songCount == 2 }
            assertEquals(1, updateCalls.value)
            assertEquals(listOf("t-add"), addedSongIds.value)
            assertEquals(2, state.libraryPlaylists.first { it.id == "pl-w" }.songCount)
            assertEquals(380, state.libraryPlaylists.first { it.id == "pl-w" }.durationSeconds)
            assertEquals(listOf("t-old", "t-add"), state.playlistDetail?.tracks?.map { it.id })
            assertNull(state.addToPlaylistError)
        } finally {
            controller.close()
        }
    }

    @Test
    fun addTrackToPlaylistFlagsCredentialErrorWithoutRetry() = runTest {
        val track = testTrack("t-auth")
        val updateCalls = MutableStateFlow(0)
        val controller = queueController(
            initialState = KaoriUiState(
                servers = listOf(queueTestServer),
                activeServerId = queueTestServer.id,
            ),
            httpEngine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/getPlaylists" -> respond(
                        queueJsonEnvelope(
                            """"playlists":{"playlist":[{"id":"pl-w","name":"Writable","songCount":0,"readonly":false}]}""",
                        ),
                        HttpStatusCode.OK,
                        queueJsonHeaders(),
                    )
                    "/rest/updatePlaylist" -> {
                        updateCalls.update { it + 1 }
                        respond(
                            queueJsonEnvelope(
                                body = "",
                                status = "failed",
                                error = """"error":{"code":40,"message":"denied"}""",
                            ),
                            HttpStatusCode.OK,
                            queueJsonHeaders(),
                        )
                    }
                    else -> respond(queueOkEnvelope(), HttpStatusCode.OK, queueJsonHeaders())
                }
            },
        )
        try {
            controller.openAddToPlaylist(track)
            controller.awaitState { LibrarySection.Playlists in it.loadedLibrarySections }
            controller.addTrackToPlaylist("pl-w", track)
            val state = controller.awaitState { it.addToPlaylistError != null && !it.addToPlaylistSubmitting }
            withContext(Dispatchers.Default) { delay(80L) }
            assertEquals(1, updateCalls.value)
            assertTrue(state.addToPlaylistErrorIsCredential)
            assertTrue(state.addToPlaylistError.orEmpty().contains("40"))
            assertEquals(track, state.addToPlaylistTrack)
        } finally {
            controller.close()
        }
    }

    @Test
    fun latePlaybackSnapshotCannotRestoreAClearedQueue() = runTest {
        val track = testTrack("t-a")
        val lateSnapshot = PlaybackSnapshot(status = PlaybackStatus.Playing, positionMillis = 123L)
        val lateSnapshotProcessed = CompletableDeferred<Unit>()
        val engine = QueueTestAudioEngine {
            if (it == lateSnapshot) lateSnapshotProcessed.complete(Unit)
        }
        val media = MutableStateFlow<ReconnectedMediaInfo?>(null)
        val reconnectingEngine = object : AudioPlayerEngine by engine, ReconnectedMediaProvider {
            override val reconnectedMedia = media
        }
        val store = PlaybackSessionStore(InMemorySettingsStorage())
        val controller = queueController(
            initialState = KaoriUiState(servers = listOf(queueTestServer), activeServerId = queueTestServer.id),
            audioEngine = reconnectingEngine,
            sessionStore = store,
        )
        try {
            controller.addToQueue(track)
            controller.awaitState { it.isPlaying }
            media.value = ReconnectedMediaInfo(track.id, track.title, track.artist, track.album, null, 0L)

            controller.clearQueue()
            engine.emit(lateSnapshot)
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) { lateSnapshotProcessed.await() }
            }

            val cleared = controller.state.value
            assertTrue(cleared.queue.isEmpty())
            assertFalse(cleared.isPlaying)
            assertEquals(PlaybackStatus.Idle, cleared.playback.status)
            assertNull(store.load(queueTestServer.id))
        } finally {
            controller.close()
        }
    }

    @Test
    fun createPlaylistAndAddTrackCreatesPlaylistWithSongIdAndClosesSheet() = runTest {
        val track = testTrack("t-new")
        val createdSongIds = MutableStateFlow<List<String>>(emptyList())
        val createdName = MutableStateFlow<String?>(null)
        val controller = queueController(
            initialState = KaoriUiState(
                servers = listOf(queueTestServer),
                activeServerId = queueTestServer.id,
                addToPlaylistTrack = track,
            ),
            httpEngine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/createPlaylist" -> {
                        createdName.value = request.url.parameters["name"]
                        createdSongIds.value = request.url.parameters.getAll("songId").orEmpty()
                        respond(
                            queueJsonEnvelope(
                                """"playlist":{"id":"pl-new","name":"My New","songCount":1,"duration":210,"readonly":false}""",
                            ),
                            HttpStatusCode.OK,
                            queueJsonHeaders(),
                        )
                    }
                    "/rest/getPlaylists" -> respond(
                        queueJsonEnvelope(
                            """"playlists":{"playlist":[{"id":"pl-new","name":"My New","songCount":1,"duration":210,"readonly":false}]}""",
                        ),
                        HttpStatusCode.OK,
                        queueJsonHeaders(),
                    )
                    else -> respond(queueOkEnvelope(), HttpStatusCode.OK, queueJsonHeaders())
                }
            },
        )
        try {
            controller.createPlaylistAndAddTrack("  My New  ", track)
            val state = controller.awaitState {
                it.addToPlaylistTrack == null && it.libraryPlaylists.any { pl -> pl.id == "pl-new" }
            }
            assertEquals("My New", createdName.value)
            assertEquals(listOf("t-new"), createdSongIds.value)
            assertEquals(1, state.libraryPlaylists.single().songCount)
        } finally {
            controller.close()
        }
    }

    @Test
    fun handleBackClosesAddToPlaylistBeforeTrackActions() = runTest {
        val track = testTrack("t-back")
        val controller = queueController(
            initialState = KaoriUiState(
                trackActionsTrack = track,
                addToPlaylistTrack = track,
            ),
        )
        try {
            assertTrue(controller.handleBack())
            assertNull(controller.state.value.addToPlaylistTrack)
            assertEquals(track, controller.state.value.trackActionsTrack)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.trackActionsTrack)
        } finally {
            controller.close()
        }
    }
}

@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class QueueTestAudioEngine(
    private val onSnapshotProcessed: (PlaybackSnapshot) -> Unit = {},
) : AudioPlayerEngine {
    data class Loaded(val request: PlaybackRequest, val autoPlay: Boolean)

    private val _state = MutableStateFlow(PlaybackSnapshot())
    override val state: StateFlow<PlaybackSnapshot> = object : StateFlow<PlaybackSnapshot> by _state {
        override suspend fun collect(collector: FlowCollector<PlaybackSnapshot>): Nothing =
            _state.collect(FlowCollector { snapshot ->
                collector.emit(snapshot)
                onSnapshotProcessed(snapshot)
            })
    }
    val loads = mutableListOf<Loaded>()
    var stopCalls = 0

    override fun load(request: PlaybackRequest, autoPlay: Boolean) {
        loads += Loaded(request, autoPlay)
        _state.value = _state.value.copy(
            status = if (autoPlay) PlaybackStatus.Playing else PlaybackStatus.Paused,
            positionMillis = request.startPositionMillis,
            durationMillis = request.track.durationSeconds.coerceAtLeast(0) * 1000L,
        )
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
        _state.value = _state.value.copy(positionMillis = positionMillis)
    }

    override fun setVolume(volume: Float) {
        _state.value = _state.value.copy(volume = volume)
    }

    override fun release() = Unit

    fun emit(snapshot: PlaybackSnapshot) {
        _state.value = snapshot
    }
}

private val queueTestServer = ServerConfig(
    id = "srv-queue",
    name = "Queue Test",
    baseUrl = "http://localhost:4533",
    authMode = AuthMode.ApiKey,
    apiKey = "nds_test",
)

private fun testTrack(id: String, durationSeconds: Int = 210): Track = Track(
    id = id,
    title = "Track $id",
    artist = "Artist",
    album = "Album",
    durationSeconds = durationSeconds,
)

private fun queueController(
    initialState: KaoriUiState,
    httpEngine: MockEngine = MockEngine { respond(queueOkEnvelope(), HttpStatusCode.OK, queueJsonHeaders()) },
    audioEngine: AudioPlayerEngine = QueueTestAudioEngine(),
    sessionStore: PlaybackSessionStore? = null,
): KaoriAppController = KaoriAppController(
    initialState = initialState,
    clientFactory = OpenSubsonicClientFactory(
        httpClient = HttpClient(httpEngine),
        saltProvider = { "test-salt" },
    ),
    audioEngine = audioEngine,
    playbackSessionStore = sessionStore,
)

private fun queueJsonHeaders() = headersOf(HttpHeaders.ContentType, "application/json")

private fun queueJsonEnvelope(
    body: String,
    status: String = "ok",
    error: String = "",
): String {
    val fields = buildList {
        add("\"status\":\"$status\"")
        add("\"version\":\"1.16.1\"")
        add("\"type\":\"navidrome\"")
        add("\"serverVersion\":\"0.64.2\"")
        add("\"openSubsonic\":true")
        if (error.isNotBlank()) add(error)
        if (body.isNotBlank()) add(body)
    }
    return "{\"subsonic-response\":{${fields.joinToString(",")}}}"
}

private fun queueOkEnvelope(): String = queueJsonEnvelope("")

private suspend fun KaoriAppController.awaitState(
    predicate: (KaoriUiState) -> Boolean,
): KaoriUiState = withContext(Dispatchers.Default) {
    withTimeout(5_000L) { state.first(predicate) }
}
