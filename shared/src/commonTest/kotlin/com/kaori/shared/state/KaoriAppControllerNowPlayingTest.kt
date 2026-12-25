package com.kaori.shared.state

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.lyrics.LyricsSourceKind
import com.kaori.shared.core.lyrics.NeteaseLyricsClient
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.ReplayGainInfo
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.LrclibClient
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.playback.AudioPlayerEngine
import com.kaori.shared.core.playback.PlaybackRequest
import com.kaori.shared.core.playback.PlaybackSnapshot
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.playback.ReplayGainMode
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
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaoriAppControllerNowPlayingTest {
    @Test
    fun overlayAndBackStackCloseInTopmostOrder() = runTest {
        val track = sampleTrack(id = "np-1", albumId = "alb-1")
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = listOf(track),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            clientFactory = mockClientFactory(),
            audioEngine = RecordingAudioEngine(),
        )
        try {
            controller.openAlbum("alb-1")
            controller.openNowPlaying()
            controller.setNowPlayingLyricsOpen(true)
            controller.toggleQueue()
            controller.openCredits(track)
            controller.openArtistPicker(track)
            controller.openTrackActions(track)

            assertEquals(track, controller.state.value.trackActionsTrack)
            assertEquals(track, controller.state.value.artistPickerTrack)
            assertEquals(track, controller.state.value.creditsTrack)
            assertTrue(controller.state.value.queueOpen)
            assertTrue(controller.state.value.nowPlayingLyricsOpen)
            assertTrue(controller.state.value.nowPlayingOpen)
            assertEquals("alb-1", controller.state.value.albumDetailId)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.trackActionsTrack)
            assertEquals(track, controller.state.value.artistPickerTrack)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.artistPickerTrack)
            assertEquals(track, controller.state.value.creditsTrack)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.creditsTrack)
            assertTrue(controller.state.value.queueOpen)

            assertTrue(controller.handleBack())
            assertFalse(controller.state.value.queueOpen)
            assertTrue(controller.state.value.nowPlayingLyricsOpen)
            assertTrue(controller.state.value.nowPlayingOpen)

            assertTrue(controller.handleBack())
            assertFalse(controller.state.value.nowPlayingLyricsOpen)
            assertTrue(controller.state.value.nowPlayingOpen)

            assertTrue(controller.handleBack())
            assertFalse(controller.state.value.nowPlayingOpen)
            assertEquals("alb-1", controller.state.value.albumDetailId)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.albumDetailId)

            assertFalse(controller.handleBack())
        } finally {
            controller.close()
        }
    }

    @Test
    fun toggleQueueWhileNowPlayingOpenKeepsNowPlayingOpen() = runTest {
        val track = sampleTrack(id = "q-1", albumId = "alb-q")
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = listOf(track),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            clientFactory = mockClientFactory(),
            audioEngine = RecordingAudioEngine(),
        )
        try {
            controller.openNowPlaying()
            assertTrue(controller.state.value.nowPlayingOpen)
            assertFalse(controller.state.value.queueOpen)

            controller.toggleQueue()
            assertTrue(controller.state.value.queueOpen)
            assertTrue(controller.state.value.nowPlayingOpen)

            controller.toggleQueue()
            assertFalse(controller.state.value.queueOpen)
            assertTrue(controller.state.value.nowPlayingOpen)
        } finally {
            controller.close()
        }
    }

    @Test
    fun openPlaybackSourceRoutesAlbumPlaylistArtistAndClosesNowPlaying() = runTest {
        val track = sampleTrack(id = "src-1", albumId = "alb-src")
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = listOf(track),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            clientFactory = mockClientFactory(),
            audioEngine = RecordingAudioEngine(),
        )
        try {
            controller.playTrack(
                track = track,
                context = listOf(track),
                source = PlaybackSource(PlaybackSourceType.Album, "alb-src", "Test Album"),
            )
            controller.openNowPlaying()
            controller.toggleQueue()
            assertTrue(controller.openPlaybackSource())
            assertFalse(controller.state.value.nowPlayingOpen)
            assertFalse(controller.state.value.queueOpen)
            assertEquals("alb-src", controller.state.value.albumDetailId)
            controller.closeAlbum()

            controller.playTrack(
                track = track,
                context = listOf(track),
                source = PlaybackSource(PlaybackSourceType.Playlist, "pl-9", "My List"),
            )
            controller.openNowPlaying()
            assertTrue(controller.openPlaybackSource())
            assertFalse(controller.state.value.nowPlayingOpen)
            assertEquals("pl-9", controller.state.value.playlistDetailId)
            controller.closePlaylist()

            controller.playTrack(
                track = track,
                context = listOf(track),
                source = PlaybackSource(PlaybackSourceType.Artist, "art-7", "天海春香"),
            )
            controller.openNowPlaying()
            assertTrue(controller.openPlaybackSource())
            assertFalse(controller.state.value.nowPlayingOpen)
            assertEquals("天海春香", controller.state.value.artistDetailName)
            assertEquals("art-7", controller.state.value.artistDetailId)
        } finally {
            controller.close()
        }
    }

    @Test
    fun searchByCreditPersonClosesOverlaysAndTriggersSearch() = runTest {
        val capturedQueries = mutableListOf<String>()
        val track = sampleTrack(id = "np-2", albumId = "alb-2")
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = listOf(track),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
                selectedTab = KaoriTab.Home,
            ),
            clientFactory = mockClientFactory(onSearch = { capturedQueries += it }),
            audioEngine = RecordingAudioEngine(),
        )
        try {
            controller.openAlbum("alb-2")
            controller.toggleQueue()
            controller.openNowPlaying()
            controller.openCredits(track)

            controller.searchByCreditPerson(" 佐藤貴文 ")

            val state = controller.state.value
            assertNull(state.creditsTrack)
            assertFalse(state.nowPlayingOpen)
            assertFalse(state.queueOpen)
            assertNull(state.albumDetailId)
            assertEquals(KaoriTab.Search, state.selectedTab)
            assertEquals("佐藤貴文", state.searchQuery)

            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (capturedQueries.isEmpty()) delay(20L)
                }
            }
            assertEquals(listOf("佐藤貴文"), capturedQueries)
        } finally {
            controller.close()
        }
    }

    @Test
    fun replayGainLimitsPeakAndPreservesUserVolume() = runTest {
        val engine = RecordingAudioEngine()
        val settingsRepo = KaoriSettingsRepository(InMemorySettingsStorage())
        val peak = 1.061983
        val track = sampleTrack(
            id = "rg-1",
            albumId = "alb-rg",
            replayGain = ReplayGainInfo(
                trackGain = 0.0,
                trackPeak = peak,
                albumGain = -2.0,
                albumPeak = 0.9,
            ),
        )
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = listOf(track),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
                userVolume = 0.8f,
                playbackPreferences = PlaybackPreferences(
                    replayGainMode = ReplayGainMode.Track,
                    replayGainPreventClipping = true,
                ),
            ),
            settingsRepository = null,
            clientFactory = mockClientFactory(),
            audioEngine = engine,
        )
        try {
            controller.playTrack(0)

            val expectedLimited = (0.8 / peak).toFloat()
            assertEquals(0.8f, controller.state.value.userVolume)
            assertTrue(engine.volumes.isEmpty(), "Expected ReplayGain volume to be passed atomically via load(initialVolume)")
            assertTrue(engine.loadedVolumes.isNotEmpty())
            assertTrue(
                abs(engine.loadedVolumes.last() - expectedLimited) < 0.001f,
                "Expected ~${expectedLimited}, got ${engine.loadedVolumes.last()}",
            )

            controller.setVolume(0.6f)
            assertEquals(0.6f, controller.state.value.userVolume)
            assertTrue(abs(engine.volumes.last() - (0.6 / peak).toFloat()) < 0.001f)

            controller.updatePlaybackPreferences { it.copy(replayGainMode = ReplayGainMode.Off) }
            assertEquals(0.6f, controller.state.value.userVolume)
            assertTrue(abs(engine.volumes.last() - 0.6f) < 0.001f)
            assertNotNull(settingsRepo)
        } finally {
            controller.close()
        }
    }

    @Test
    fun toggleCurrentTrackStarSyncsQueueAndCreditsTrack() = runTest {
        val starPaths = mutableListOf<String>()
        val track = sampleTrack(id = "star-1", albumId = "alb-star", starred = false)
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = listOf(track),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            clientFactory = mockClientFactory(onStar = { starPaths += it }),
            audioEngine = RecordingAudioEngine(),
        )
        try {
            controller.openCredits(track)
            controller.toggleCurrentTrackStar()

            controller.awaitState { it.currentTrack?.starred == true }
            assertTrue(controller.state.value.queue.single().starred)
            assertTrue(controller.state.value.creditsTrack?.starred == true)
            assertEquals(listOf("/rest/star"), starPaths)

            controller.toggleCurrentTrackStar()
            controller.awaitState { it.currentTrack?.starred == false }
            assertFalse(controller.state.value.queue.single().starred)
            assertFalse(controller.state.value.creditsTrack?.starred == true)
            assertEquals(listOf("/rest/star", "/rest/unstar"), starPaths)
        } finally {
            controller.close()
        }
    }

    @Test
    fun lrclibFallbackOnlyRunsForMissingServerLyricsWhenEnabled() = runTest {
        val calls = MutableStateFlow(0)
        val lrclibClient = LrclibClient(
            httpClient = HttpClient(
                MockEngine { _ ->
                    calls.update { it + 1 }
                    respond(
                        content = """
                            {
                              "id": 1,
                              "trackName": "Track lyrics-track",
                              "artistName": "天海春香",
                              "syncedLyrics": "[00:01.00]Lrclib line"
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                },
            ),
        )
        val missingController = lyricsController(lyricsServerEngine(70), lrclibClient)
        try {
            missingController.playTrack(0)
            missingController.awaitState { it.currentLyrics != null && !it.lyricsLoading }
            val lyrics = missingController.state.value.currentLyrics
            assertNotNull(lyrics)
            assertTrue(lyrics.synced)
            assertEquals(listOf("Lrclib line"), lyrics.lines.map { it.text })
            assertEquals(1, calls.value)
        } finally {
            missingController.close()
        }

        val credentialCalls = MutableStateFlow(0)
        val credentialLrclib = LrclibClient(
            httpClient = HttpClient(
                MockEngine { _ ->
                    credentialCalls.update { it + 1 }
                    respond(
                        content = """{"id":2,"trackName":"Track lyrics-track","artistName":"天海春香","plainLyrics":"bad"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                },
            ),
        )
        val credentialController = lyricsController(lyricsServerEngine(40), credentialLrclib)
        try {
            credentialController.playTrack(0)
            credentialController.awaitState { !it.lyricsLoading && it.currentTrack?.id == "lyrics-track" }
            withContext(Dispatchers.Default) { delay(80L) }
            assertNull(credentialController.state.value.currentLyrics)
            assertEquals(0, credentialCalls.value)
        } finally {
            credentialController.close()
        }

        val disabledCalls = MutableStateFlow(0)
        val disabledLrclib = LrclibClient(
            httpClient = HttpClient(
                MockEngine { _ ->
                    disabledCalls.update { it + 1 }
                    respond(
                        content = """{"id":3,"trackName":"Track lyrics-track","artistName":"天海春香","plainLyrics":"disabled"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                },
            ),
        )
        val disabledController = lyricsController(
            serverEngine = lyricsServerEngine(70),
            lrclibClient = disabledLrclib,
            preferences = PlaybackPreferences(lrclibFallbackEnabled = false),
        )
        try {
            disabledController.playTrack(0)
            disabledController.awaitState { !it.lyricsLoading && it.currentTrack?.id == "lyrics-track" }
            withContext(Dispatchers.Default) { delay(80L) }
            assertNull(disabledController.state.value.currentLyrics)
            assertEquals(0, disabledCalls.value)
        } finally {
            disabledController.close()
        }
    }

    @Test
    fun replayGainPreampAndFallbackPreampAffectAtomicallyLoadedVolume() = runTest {
        val engine = RecordingAudioEngine()
        val gainTrack = sampleTrack(id = "preamp-gain", albumId = "alb-gain").copy(
            replayGain = ReplayGainInfo(trackGain = -6.0, trackPeak = 1.0),
        )
        val fallbackTrack = sampleTrack(id = "preamp-fallback", albumId = "alb-gain")
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = listOf(gainTrack, fallbackTrack),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
                userVolume = 1f,
                playbackPreferences = PlaybackPreferences(
                    replayGainMode = ReplayGainMode.Track,
                    replayGainPreAmpDb = 3.0,
                    replayGainFallbackPreAmpDb = -6.0,
                    replayGainPreventClipping = false,
                ),
            ),
            clientFactory = mockClientFactory(),
            audioEngine = engine,
        )
        try {
            controller.playTrack(0)
            val gainVolume = engine.loadedVolumes.last()
            val expectedGain = 10.0.pow(-3.0 / 20.0).toFloat()
            assertTrue(
                abs(gainVolume - expectedGain) < 0.002f,
                "Expected preamp-adjusted ~$expectedGain, got $gainVolume",
            )

            controller.playTrack(1)
            val fallbackVolume = engine.loadedVolumes.last()
            val expectedFallback = 10.0.pow(-6.0 / 20.0).toFloat()
            assertTrue(
                abs(fallbackVolume - expectedFallback) < 0.002f,
                "Expected fallback preamp ~$expectedFallback, got $fallbackVolume",
            )
        } finally {
            controller.close()
        }
    }

    @Test
    fun initComputesDefaultAudioCacheLimitWhenZero() {
        val storage = InMemorySettingsStorage()
        val repo = KaoriSettingsRepository(storage)
        val controller = KaoriAppController(
            settingsRepository = repo,
            clientFactory = mockClientFactory(),
            audioEngine = RecordingAudioEngine(),
        )
        try {
            assertTrue(controller.state.value.playbackPreferences.audioCacheLimitBytes > 0L)
            assertEquals(
                controller.state.value.playbackPreferences.audioCacheLimitBytes,
                repo.load().audioCacheLimitBytes,
            )
        } finally {
            controller.close()
        }
    }

    @Test
    fun cachedAndStarredPagesCloseViaHandleBack() = runTest {
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            clientFactory = mockClientFactory(),
            audioEngine = RecordingAudioEngine(),
        )
        try {
            controller.openCached()
            assertTrue(controller.state.value.cachedOpen)
            assertTrue(controller.handleBack())
            assertFalse(controller.state.value.cachedOpen)

            controller.openStarred()
            assertTrue(controller.state.value.starredOpen)
            assertTrue(controller.handleBack())
            assertFalse(controller.state.value.starredOpen)
        } finally {
            controller.close()
        }
    }

    @Test
    fun lyricsCacheKeyTracksMetadataChangesForSameTrackId() = runTest {
        val lyricsRequestCount = MutableStateFlow(0)
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/rest/getLyricsBySongId" -> {
                    val requestNumber = lyricsRequestCount.value + 1
                    lyricsRequestCount.value = requestNumber
                    val body = if (requestNumber == 1) {
                        """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true,"lyricsList":{"structuredLyrics":[]}}}"""
                    } else {
                        """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true,"lyricsList":{"structuredLyrics":[{"synced":true,"line":[{"start":1000,"value":"Hydrated line"}]}]}}}"""
                    }
                    respond(
                        content = body,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
                "/rest/stream" -> respond(
                    content = "",
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("audio/mpeg"),
                        HttpHeaders.AcceptRanges to listOf("bytes"),
                    ),
                )
                else -> respond(
                    content = okEnvelope(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
        val initialTrack = Track(
            id = "lyrics-cache-meta",
            title = "Paper Lanterns",
            artist = "Old Choir",
            displayArtist = "Old Choir",
            album = "Old Album",
            albumId = "alb-cache-meta",
            durationSeconds = 200,
        )
        val hydratedTrack = initialTrack.copy(
            title = "Paper Lanterns (Hydrated)",
            artist = "New Choir",
            displayArtist = "New Choir",
            album = "Glass Garden",
            durationSeconds = 201,
            contributors = listOf(Contributor(role = "performer", name = "Voice K")),
        )
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = listOf(initialTrack),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
                playbackPreferences = PlaybackPreferences(lrclibFallbackEnabled = false),
            ),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(engine),
                saltProvider = { "test-salt" },
            ),
            audioEngine = RecordingAudioEngine(),
        )
        try {
            controller.playTrack(initialTrack, listOf(initialTrack))
            controller.awaitState { it.currentTrack?.id == initialTrack.id && !it.lyricsLoading }
            assertNull(controller.state.value.richLyrics)
            assertEquals(1, lyricsRequestCount.value)

            controller.playTrack(hydratedTrack, listOf(hydratedTrack))
            controller.awaitState { it.currentTrack?.title == hydratedTrack.title && !it.lyricsLoading }
            val rich = assertNotNull(controller.state.value.richLyrics)
            assertEquals(listOf("Hydrated line"), rich.lines.map { it.text })
            assertEquals(2, lyricsRequestCount.value)
        } finally {
            controller.close()
        }
    }

    @Test
    fun selectLyricsSourceSwitchesBetweenServerAndNetease() = runTest {
        val track = sampleTrack(id = "switch-1", albumId = "alb-sw")
        val neteaseEngine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/search/get/web" -> respond(
                    content = """{"code":200,"result":{"songs":[{"id":123,"name":"Track switch-1","duration":210000,"artists":[{"id":1,"name":"天海春香"}]}]}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                "/api/song/lyric" -> respond(
                    content = """{"code":200,"yrc":{"lyric":"[1000,2000](1000,1000,0)言葉(2000,1000,0)を"},"tlyric":{"lyric":"[00:01.00]话语"}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                else -> respond("{}", HttpStatusCode.NotFound)
            }
        }
        val serverEngine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/rest/getLyricsBySongId" -> respond(
                    content = """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true,"lyricsList":{"structuredLyrics":[{"synced":true,"line":[{"start":1000,"value":"Server line"}]}]}}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                "/rest/stream" -> respond(
                    content = "",
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("audio/mpeg"),
                        HttpHeaders.AcceptRanges to listOf("bytes"),
                    ),
                )
                else -> respond(okEnvelope(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = listOf(track),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(serverEngine),
                saltProvider = { "test-salt" },
            ),
            audioEngine = RecordingAudioEngine(),
            neteaseLyricsClient = NeteaseLyricsClient(httpClient = HttpClient(neteaseEngine)),
        )
        try {
            controller.playTrack(0)
            controller.awaitState { it.richLyrics != null && !it.lyricsLoading }
            assertEquals(LyricsSourceKind.Server, controller.state.value.lyricsSourceUsed)
            assertEquals(listOf("Server line"), controller.state.value.richLyrics?.lines?.map { it.text })

            controller.selectLyricsSource(LyricsSourceKind.Netease)
            controller.awaitState {
                it.lyricsSourceUsed == LyricsSourceKind.Netease && it.lyricsSourceLoading == null
            }
            val netease = controller.state.value.richLyrics
            assertNotNull(netease)
            assertTrue(netease.wordSynced)
            assertEquals("话语", netease.lines.single().translation)
            assertEquals(listOf("言葉", "を"), netease.lines.single().words.map { it.text })
            assertEquals(listOf("言葉を", "话语"), controller.state.value.currentLyrics?.lines?.map { it.text })

            controller.selectLyricsSource(LyricsSourceKind.Server)
            assertEquals(LyricsSourceKind.Server, controller.state.value.lyricsSourceUsed)
            assertEquals(listOf("Server line"), controller.state.value.richLyrics?.lines?.map { it.text })
        } finally {
            controller.close()
        }
    }
}

private class RecordingAudioEngine : AudioPlayerEngine {
    private val _state = MutableStateFlow(PlaybackSnapshot())
    override val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    val volumes = mutableListOf<Float>()
    val loadedVolumes = mutableListOf<Float>()

    override fun load(request: PlaybackRequest, autoPlay: Boolean) {
        loadedVolumes += request.initialVolume
        _state.value = _state.value.copy(
            status = if (autoPlay) PlaybackStatus.Playing else PlaybackStatus.Paused,
            positionMillis = request.startPositionMillis,
            durationMillis = request.track.durationSeconds * 1000L,
            volume = request.initialVolume,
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
        volumes += volume
        _state.value = _state.value.copy(volume = volume)
    }

    override fun release() = Unit
}

private val testServer = ServerConfig(
    id = "srv-np",
    name = "Test",
    baseUrl = "http://localhost:4533",
    authMode = AuthMode.ApiKey,
    apiKey = "nds_test",
)

private fun sampleTrack(
    id: String,
    albumId: String,
    starred: Boolean = false,
    replayGain: ReplayGainInfo? = null,
): Track = Track(
    id = id,
    title = "Track $id",
    artist = "天海春香",
    displayArtist = "天海春香",
    album = "Test Album",
    albumId = albumId,
    durationSeconds = 210,
    starred = starred,
    replayGain = replayGain,
    contributors = listOf(
        Contributor(role = "performer", name = "中村繪里子"),
        Contributor(role = "composer", name = "佐藤貴文"),
    ),
)

private fun mockClientFactory(
    onSearch: (String) -> Unit = {},
    onStar: (String) -> Unit = {},
): OpenSubsonicClientFactory {
    val engine = MockEngine { request ->
        when (request.url.encodedPath) {
            "/rest/search3" -> {
                request.url.parameters["query"]?.let(onSearch)
                respond(
                    content = """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true,"searchResult3":{}}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
            "/rest/star", "/rest/unstar" -> {
                onStar(request.url.encodedPath)
                respond(okEnvelope(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
            "/rest/getLyricsBySongId" -> {
                respond(
                    content = """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true,"lyricsList":{"structuredLyrics":[]}}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
            "/rest/stream" -> {
                respond(
                    content = "",
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("audio/mp4"),
                        HttpHeaders.AcceptRanges to listOf("bytes"),
                    ),
                )
            }
            else -> respond(okEnvelope(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
    }
    return OpenSubsonicClientFactory(
        httpClient = HttpClient(engine),
        saltProvider = { "test-salt" },
    )
}

private fun lyricsController(
    serverEngine: MockEngine,
    lrclibClient: LrclibClient? = null,
    preferences: PlaybackPreferences = PlaybackPreferences(),
): KaoriAppController {
    val track = sampleTrack(id = "lyrics-track", albumId = "alb-lyrics")
    return KaoriAppController(
        initialState = KaoriUiState(
            queue = listOf(track),
            currentTrackIndex = 0,
            servers = listOf(testServer),
            activeServerId = testServer.id,
            playbackPreferences = preferences,
        ),
        clientFactory = OpenSubsonicClientFactory(
            httpClient = HttpClient(serverEngine),
            saltProvider = { "test-salt" },
        ),
        audioEngine = RecordingAudioEngine(),
        lrclibClient = lrclibClient,
    )
}

private fun lyricsServerEngine(errorCode: Int): MockEngine = MockEngine { request ->
    when (request.url.encodedPath) {
        "/rest/getLyricsBySongId" -> respond(
            content = """{"subsonic-response":{"status":"failed","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true,"error":{"code":$errorCode,"message":"denied"}}}""",
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
        "/rest/stream" -> respond(
            content = "",
            status = HttpStatusCode.OK,
            headers = headersOf(
                HttpHeaders.ContentType to listOf("audio/mpeg"),
                HttpHeaders.AcceptRanges to listOf("bytes"),
            ),
        )
        else -> respond(
            content = okEnvelope(),
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }
}

private fun okEnvelope(): String =
    """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true}}"""

private suspend fun KaoriAppController.awaitState(predicate: (KaoriUiState) -> Boolean) {
    withContext(Dispatchers.Default) {
        withTimeout(5_000L) { state.first(predicate) }
    }
}
