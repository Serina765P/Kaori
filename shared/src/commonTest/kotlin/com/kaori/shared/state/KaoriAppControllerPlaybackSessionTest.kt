package com.kaori.shared.state

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.KaoriSettingsStorage
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.playback.AudioPlayerEngine
import com.kaori.shared.core.playback.PlaybackRequest
import com.kaori.shared.core.playback.PlaybackSession
import com.kaori.shared.core.playback.PlaybackSessionStore
import com.kaori.shared.core.playback.PlaybackSnapshot
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.playback.ReconnectedMediaInfo
import com.kaori.shared.core.playback.ReconnectedMediaProvider
import com.kaori.shared.core.playback.SeekMode
import com.kaori.shared.core.settings.PlaybackPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KaoriAppControllerPlaybackSessionTest {
    @Test
    fun playTrackPersistsSanitizedSessionAndNewControllerRestoresIt() = runTest {
        val server = ServerConfig(
            id = "srv-session",
            name = "Test",
            baseUrl = "http://localhost:4533",
            authMode = AuthMode.ApiKey,
            apiKey = "nds_secret_key",
        )
        val settingsStorage = InMemorySettingsStorage()
        KaoriSettingsRepository(settingsStorage).save(
            PersistedSettings(servers = listOf(server), activeServerId = server.id),
        )
        val sessionStorage = InMemorySettingsStorage()
        val engine = SessionFakeEngine()
        val tracks = listOf(
            sessionTrack(
                id = "t-1",
                artworkUrl = "http://example.test/rest/getCoverArt?id=cover-1&apiKey=nds_secret_key&size=200",
                highResArtworkUrl = "http://example.test/rest/getCoverArt?id=cover-1&apiKey=nds_secret_key&size=1000",
            ),
            sessionTrack(
                id = "t-2",
                artworkUrl = "http://example.test/rest/getCoverArt?id=cover-1&apiKey=nds_secret_key&size=200",
                highResArtworkUrl = "http://example.test/rest/getCoverArt?id=cover-1&apiKey=nds_secret_key&size=1000",
            ),
        )
        val source = PlaybackSource(PlaybackSourceType.Album, "al-1", "After Rain")
        val controller = KaoriAppController(
            settingsRepository = KaoriSettingsRepository(settingsStorage),
            clientFactory = sessionClientFactory(),
            audioEngine = engine,
            artworkBytesFetcher = { null },
            playbackSessionStore = PlaybackSessionStore(sessionStorage),
        )
        try {
            controller.playTrack(tracks[0], tracks, source = source)

            val raw = sessionStorage.read().orEmpty()
            assertTrue(raw.contains(server.id))
            assertTrue(raw.contains("t-1"))
            assertTrue(raw.contains("t-2"))
            assertFalse(raw.contains("getCoverArt"))
            assertFalse(raw.contains("apiKey"))
            assertFalse(raw.contains("nds_secret_key"))
            assertFalse(raw.contains("http://"))
            assertFalse(raw.contains("artworkUrl"))

            val saved = assertNotNull(PlaybackSessionStore(sessionStorage).load(server.id))
            assertEquals(server.id, saved.activeServerId)
            assertEquals(listOf("t-1", "t-2"), saved.queue.map { it.id })
            assertEquals(0, saved.currentTrackIndex)
            assertEquals(source, saved.playbackSource)

            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Paused,
                    positionMillis = 42_000L,
                    durationMillis = 210_000L,
                ),
            )
            waitUntil {
                PlaybackSessionStore(sessionStorage).load(server.id)?.positionMillis == 42_000L
            }
        } finally {
            controller.close()
        }

        val restoredEngine = SessionFakeEngine()
        val restoredStore = PlaybackSessionStore(sessionStorage)
        val restored = KaoriAppController(
            settingsRepository = KaoriSettingsRepository(settingsStorage),
            clientFactory = sessionClientFactory(),
            audioEngine = restoredEngine,
            artworkBytesFetcher = { null },
            playbackSessionStore = restoredStore,
        )
        try {
            withContext(Dispatchers.Default) { delay(80L) }
            val state = restored.state.value
            assertEquals(listOf("t-1", "t-2"), state.queue.map { it.id })
            assertEquals(0, state.currentTrackIndex)
            assertEquals("t-1", state.currentTrack?.id)
            assertEquals(source, state.playbackSource)
            assertEquals(42_000L, state.playback.positionMillis)
            assertFalse(state.isPlaying)
            assertTrue(restoredEngine.loads.isEmpty())

            val restoredTrack = assertNotNull(state.currentTrack)
            assertTrue(assertNotNull(restoredTrack.artworkUrl).contains("cover-1"))
            assertTrue(assertNotNull(restoredTrack.artworkUrl).contains("size=200"))
            assertTrue(assertNotNull(restoredTrack.highResArtworkUrl).contains("size=1000"))

            restored.togglePlayback()
            val load = restoredEngine.loads.single()
            assertEquals("t-1", load.request.track.id)
            assertEquals(42_000L, load.request.startPositionMillis)
            assertTrue(load.autoPlay)
        } finally {
            restored.close()
        }
    }

    @Test
    fun reconnectSnapshotRestoresSavedSessionWhenNoTrackIsLoaded() = runTest {
        val server = ServerConfig(
            id = "srv-reconnect",
            name = "Test",
            baseUrl = "http://localhost:4533",
            authMode = AuthMode.ApiKey,
            apiKey = "nds_test",
        )
        val settingsStorage = InMemorySettingsStorage()
        KaoriSettingsRepository(settingsStorage).save(
            PersistedSettings(servers = listOf(server), activeServerId = server.id),
        )
        val sessionStorage = InMemorySettingsStorage()
        val engine = SessionFakeEngine()
        val controller = KaoriAppController(
            settingsRepository = KaoriSettingsRepository(settingsStorage),
            clientFactory = sessionClientFactory(),
            audioEngine = engine,
            artworkBytesFetcher = { null },
            playbackSessionStore = PlaybackSessionStore(sessionStorage),
        )
        try {
            withContext(Dispatchers.Default) { delay(80L) }
            assertEquals(null, controller.state.value.currentTrack)
            assertTrue(controller.state.value.queue.isEmpty())

            val source = PlaybackSource(PlaybackSourceType.Playlist, "pl-1", "夜行")
            PlaybackSessionStore(sessionStorage).save(
                PlaybackSession(
                    activeServerId = server.id,
                    queue = listOf(sessionTrack("t-1"), sessionTrack("t-2")),
                    currentTrackIndex = 1,
                    playbackSource = source,
                    positionMillis = 33_000L,
                ),
            )

            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 33_500L,
                    durationMillis = 210_000L,
                ),
            )

            val state = controller.awaitState { it.currentTrack?.id == "t-2" }
            assertEquals(listOf("t-1", "t-2"), state.queue.map { it.id })
            assertEquals(1, state.currentTrackIndex)
            assertEquals(source, state.playbackSource)
            assertEquals(33_500L, state.playback.positionMillis)
            assertEquals(PlaybackStatus.Playing, state.playback.status)
            assertTrue(state.isPlaying)
        } finally {
            controller.close()
        }
    }

    @Test
    fun reconnectingToAnotherTrackPreservesItsLiveGainWhenSeeking() = runTest {
        val server = ServerConfig(
            id = "srv-reconnect",
            name = "Test",
            baseUrl = "http://localhost:4533",
            authMode = AuthMode.ApiKey,
        )
        val sessionStore = PlaybackSessionStore(InMemorySettingsStorage())
        sessionStore.save(
            PlaybackSession(
                activeServerId = server.id,
                queue = listOf(sessionTrack("saved")),
                currentTrackIndex = 0,
                playbackSource = null,
                positionMillis = 0L,
            ),
        )
        val engine = ReconnectingSessionFakeEngine()
        val controller = KaoriAppController(
            initialState = KaoriUiState(servers = listOf(server), activeServerId = server.id),
            clientFactory = sessionClientFactory(),
            audioEngine = engine,
            playbackSessionStore = sessionStore,
        )
        try {
            assertEquals("saved", controller.state.value.currentTrack?.id)
            engine.reconnectedMedia.value = ReconnectedMediaInfo(
                mediaId = "live",
                title = "Live",
                artist = null,
                albumTitle = null,
                artworkUri = null,
                durationMillis = 210_000L,
            )
            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 33_500L,
                    durationMillis = 210_000L,
                    volume = 0.25f,
                    seekMode = SeekMode.TimeOffset,
                    requestId = "previous-session",
                ),
            )
            controller.awaitState { it.currentTrack?.id == "live" && it.playback.status == PlaybackStatus.Playing }

            controller.seekTo(50_000L)

            val reload = engine.loads.single().request
            assertEquals("live", reload.track.id)
            assertEquals(50, reload.timeOffsetSeconds)
            assertEquals(0.25f, reload.initialVolume)
        } finally {
            controller.close()
        }
    }

    @Test
    fun syncLibraryIndexSkipsIndexedAlbumsAndRebuildRefetchesAllInBatches() = runTest {
        val server = ServerConfig(
            id = "srv-index",
            name = "Test",
            baseUrl = "http://localhost:4533",
            authMode = AuthMode.ApiKey,
            apiKey = "nds_test",
        )
        val countingStorage = CountingStorage()
        val index = ContributorIndex(countingStorage)
        index.markAlbumIndexed(server.id, "al-1")

        val albumIds = (1..26).map { "al-$it" }
        val fetchedIds = MutableStateFlow<List<String>>(emptyList())
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/rest/getAlbumList2" -> {
                    val albums = albumIds.joinToString(",") { id -> """{"id":"$id","name":"Album $id"}""" }
                    respond(
                        jsonEnvelope(""""albumList2":{"album":[$albums]}"""),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                }
                "/rest/getAlbum" -> {
                    val albumId = request.url.parameters["id"].orEmpty()
                    fetchedIds.update { it + albumId }
                    respond(
                        jsonEnvelope(
                            """"album":{"id":"$albumId","name":"Album $albumId","song":[{""" +
                                """"id":"t-$albumId","title":"Track $albumId","artist":"Idol",""" +
                                """"album":"Album $albumId","duration":200,"contributors":[{""" +
                                """"role":"composer","artist":{"id":"c-1","name":"佐藤貴文"}}]}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                }
                else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }
        }
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(server),
                activeServerId = server.id,
                playbackPreferences = PlaybackPreferences(autoSyncLibraryOnStart = false),
            ),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(engine),
                saltProvider = { "test-salt" },
            ),
            audioEngine = SessionFakeEngine(),
            contributorIndex = index,
        )
        try {
            val writesBefore = countingStorage.writes.value
            controller.syncLibraryIndex()

            val state = controller.awaitState {
                !it.indexSyncing && it.indexStats.indexedAlbumIds.size == albumIds.size
            }
            val fetched = fetchedIds.value.toSet()
            assertFalse("al-1" in fetched)
            assertEquals(albumIds.drop(1).toSet(), fetched)
            assertEquals(albumIds.toSet(), state.indexStats.indexedAlbumIds)
            assertEquals(25, state.indexStats.trackCount)
            assertTrue(countingStorage.writes.value - writesBefore in 1..3)
            assertEquals(25, index.searchByQuery(server.id, "佐藤貴文").size)

            fetchedIds.update { emptyList() }
            controller.rebuildLibraryIndex()
            controller.awaitState {
                !it.indexSyncing && it.indexStats.trackCount == albumIds.size
            }
            assertEquals(albumIds.toSet(), fetchedIds.value.toSet())
            assertEquals(albumIds.toSet(), index.stats(server.id).indexedAlbumIds)
            assertEquals(26, index.stats(server.id).trackCount)
        } finally {
            controller.close()
        }
    }
}

private class CountingStorage : KaoriSettingsStorage {
    private var value: String? = null
    val writes = MutableStateFlow(0)

    override fun read(): String? = value

    override fun write(value: String) {
        this.value = value
        writes.update { it + 1 }
    }
}

private open class SessionFakeEngine : AudioPlayerEngine {
    data class Loaded(val request: PlaybackRequest, val autoPlay: Boolean)

    private val _state = MutableStateFlow(PlaybackSnapshot())
    override val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()
    val loads = mutableListOf<Loaded>()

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

private class ReconnectingSessionFakeEngine : SessionFakeEngine(), ReconnectedMediaProvider {
    override val reconnectedMedia = MutableStateFlow<ReconnectedMediaInfo?>(null)
}

private fun sessionTrack(
    id: String,
    artworkUrl: String? = null,
    highResArtworkUrl: String? = null,
): Track = Track(
    id = id,
    title = "Track $id",
    artist = "天海春香",
    album = "After Rain",
    albumId = "al-1",
    durationSeconds = 210,
    coverArtId = "cover-1",
    artworkUrl = artworkUrl,
    highResArtworkUrl = highResArtworkUrl,
)

private fun sessionClientFactory(): OpenSubsonicClientFactory {
    val engine = MockEngine { request ->
        when (request.url.encodedPath) {
            "/rest/stream" -> respond(
                content = "",
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("audio/mpeg"),
                    HttpHeaders.AcceptRanges to listOf("bytes"),
                ),
            )
            else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
        }
    }
    return OpenSubsonicClientFactory(
        httpClient = HttpClient(engine),
        saltProvider = { "test-salt" },
    )
}

private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, "application/json")

private fun jsonEnvelope(body: String): String =
    """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true,$body}}"""

private fun okEnvelope(): String =
    """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true}}"""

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

private suspend fun KaoriAppController.awaitState(
    predicate: (KaoriUiState) -> Boolean,
): KaoriUiState = withContext(Dispatchers.Default) {
    withTimeout(5_000L) { state.first(predicate) }
}
