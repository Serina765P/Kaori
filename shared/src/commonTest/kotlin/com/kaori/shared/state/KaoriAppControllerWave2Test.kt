package com.kaori.shared.state

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.index.LibraryCatalogStore
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.playback.AudioPlayerEngine
import com.kaori.shared.core.playback.NoOpAudioPlayerEngine
import com.kaori.shared.core.playback.PlaybackRequest
import com.kaori.shared.core.playback.PlaybackSessionStore
import com.kaori.shared.core.playback.PlaybackSnapshot
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.playback.ReconnectedMediaInfo
import com.kaori.shared.core.playback.ReconnectedMediaProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaoriAppControllerWave2Test {
    @Test
    fun settingsSectionAndArtistDetailFollowBackStackOrder() = runTest {
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = emptyList(),
                currentTrackIndex = -1,
            ),
            audioEngine = NoOpAudioPlayerEngine(),
        )
        try {
            controller.openSettingsSection(SettingsSection.Playback)
            assertEquals(SettingsSection.Playback, controller.state.value.settingsSection)
            assertTrue(controller.handleBack())
            assertNull(controller.state.value.settingsSection)
            assertFalse(controller.handleBack())

            controller.openSettingsSection(SettingsSection.Cache)
            controller.selectTab(KaoriTab.Home)
            assertNull(controller.state.value.settingsSection)
            controller.selectTab(KaoriTab.Settings)

            controller.openAlbum("al-1")
            val track = Track(id = "t-credits", title = "Track", artist = "Artist")
            controller.openArtist("天海春香", id = null)
            controller.openCredits(track)

            assertEquals("al-1", controller.state.value.albumDetailId)
            assertEquals("天海春香", controller.state.value.artistDetailName)
            assertEquals(track, controller.state.value.creditsTrack)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.creditsTrack)
            assertEquals("天海春香", controller.state.value.artistDetailName)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.artistDetailName)
            assertEquals("al-1", controller.state.value.albumDetailId)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.albumDetailId)
            assertFalse(controller.handleBack())
        } finally {
            controller.close()
        }
    }

    @Test
    fun reconnectedMediaRestoresPlayerBarWhenCurrentTrackIsMissing() = runTest {
        val engine = ReconnectFakeEngine()
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = emptyList(),
                currentTrackIndex = -1,
                activeServerId = "srv-live",
            ),
            audioEngine = engine,
            playbackSessionStore = PlaybackSessionStore(InMemorySettingsStorage()),
        )
        try {
            assertNull(controller.state.value.currentTrack)

            engine.setReconnectedMedia(
                ReconnectedMediaInfo(
                    mediaId = "t-live",
                    title = "Live Song",
                    artist = "天海春香",
                    albumTitle = "After Rain",
                    artworkUri = "https://cover.example.test/getCoverArt?id=live-cover&size=400",
                    durationMillis = 210_000L,
                ),
            )
            engine.emit(
                PlaybackSnapshot(
                    status = PlaybackStatus.Playing,
                    positionMillis = 12_000L,
                    durationMillis = 210_000L,
                ),
            )

            val state = controller.awaitState { it.currentTrack?.id == "t-live" }
            assertEquals(listOf("t-live"), state.queue.map { it.id })
            assertEquals(0, state.currentTrackIndex)
            val track = assertNotNull(state.currentTrack)
            assertEquals("Live Song", track.title)
            assertEquals("天海春香", track.artist)
            assertEquals("After Rain", track.album)
            assertEquals(210, track.durationSeconds)
            assertEquals(
                "https://cover.example.test/getCoverArt?id=live-cover&size=400",
                track.artworkUrl,
            )
            assertTrue(state.isPlaying)
            assertEquals(12_000L, state.playback.positionMillis)
            assertEquals(210_000L, state.playback.durationMillis)
        } finally {
            controller.close()
        }
    }

    @Test
    fun artistDetailMergesRemoteAlbumsLocalFallbackAndCreditWorks() = runTest {
        val server = ServerConfig(
            id = "srv-artist",
            name = "Test",
            baseUrl = "http://localhost:4533",
            authMode = AuthMode.ApiKey,
            apiKey = "nds_test",
        )
        val catalogStore = LibraryCatalogStore(InMemorySettingsStorage())
        catalogStore.saveAlbums(
            server.id,
            listOf(
                Album(id = "al-remote", name = "Remote Album", artist = "天海春香", artistId = "a-haruka"),
                Album(id = "al-local", name = "Local Album", artist = "天海春香 • 高槻やよい"),
                Album(id = "al-other", name = "Other", artist = "島村卯月", artistId = "a-uzuki"),
            ),
        )
        catalogStore.saveArtists(
            server.id,
            listOf(
                Artist(
                    id = "a-haruka",
                    name = "天海春香",
                    albumCount = 2,
                    albums = listOf(
                        Album(id = "al-remote", name = "Remote Album", artist = "天海春香"),
                    ),
                ),
            ),
        )
        val index = ContributorIndex(InMemorySettingsStorage())
        index.upsertTracks(
            server.id,
            listOf(
                Track(
                    id = "t-perf-comp",
                    title = "双角色",
                    artist = "天海春香",
                    album = "Remote Album",
                    albumId = "al-remote",
                    coverArtId = "cover-1",
                    artists = listOf(ArtistRef(id = "a-haruka", name = "天海春香")),
                    contributors = listOf(
                        Contributor(role = "performer", name = "天海春香", artistId = "a-haruka"),
                        Contributor(role = "composer", name = "天海春香", artistId = "a-haruka"),
                    ),
                ),
                Track(
                    id = "t-lyric",
                    title = "作词曲目",
                    artist = "高槻やよい",
                    album = "Local Album",
                    albumId = "al-local",
                    coverArtId = "cover-2",
                    contributors = listOf(
                        Contributor(role = "lyricist", name = "天海春香", artistId = "a-haruka"),
                    ),
                ),
                Track(
                    id = "t-arrange",
                    title = "编曲曲目",
                    artist = "高槻やよい",
                    album = "Remote Album",
                    albumId = "al-remote",
                    coverArtId = "cover-3",
                    contributors = listOf(
                        Contributor(role = "arranger", name = "天海春香", artistId = "a-haruka"),
                    ),
                ),
                Track(
                    id = "t-unrelated",
                    title = "无关",
                    artist = "島村卯月",
                    album = "Other",
                    contributors = listOf(
                        Contributor(role = "performer", name = "島村卯月", artistId = "a-uzuki"),
                    ),
                ),
            ),
        )
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/rest/getArtist" -> respond(
                    jsonEnvelope(
                        """"artist":{"id":"a-haruka","name":"天海春香","coverArt":"artist-cover","albumCount":1,""" +
                            """"album":[{"id":"al-remote","name":"Remote Album","artist":"天海春香",""" +
                            """"artistId":"a-haruka","coverArt":"album-cover","songCount":10,"duration":2000}]}""",
                    ),
                    HttpStatusCode.OK,
                    jsonHeaders(),
                )
                else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }
        }
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(server),
                activeServerId = server.id,
            ),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(engine),
                saltProvider = { "test-salt" },
            ),
            audioEngine = NoOpAudioPlayerEngine(),
            contributorIndex = index,
            libraryCatalogStore = catalogStore,
        )
        try {
            controller.openArtist("天海春香", "a-haruka")
            val state = controller.awaitState { current ->
                !current.artistDetailLoading &&
                    current.artistDetail?.let { it.id == "a-haruka" && it.albums.isNotEmpty() } == true
            }
            assertEquals("天海春香", state.artistDetailName)
            assertEquals("a-haruka", state.artistDetailId)
            assertNull(state.artistDetailError)
            val artist = assertNotNull(state.artistDetail)
            assertEquals(listOf("al-remote", "al-local"), artist.albums.map { it.id })
            assertEquals(2, artist.albumCount)
            assertTrue(artist.albums.none { it.id == "al-other" })
            assertEquals("artist-cover", artist.coverArtId)

            assertEquals(3, state.artistCreditWorks.size)
            val byTrack = state.artistCreditWorks.associateBy { it.track.id }
            assertEquals(setOf("performer", "composer"), byTrack.getValue("t-perf-comp").matchedRoles)
            assertEquals(setOf("lyricist"), byTrack.getValue("t-lyric").matchedRoles)
            assertEquals(setOf("arranger"), byTrack.getValue("t-arrange").matchedRoles)
            assertNull(byTrack["t-unrelated"])
            val artworkUrl = assertNotNull(byTrack.getValue("t-perf-comp").track.artworkUrl)
            assertTrue(artworkUrl.contains("cover-1"))
            assertTrue(artworkUrl.contains("size=200"))
            assertTrue(assertNotNull(byTrack.getValue("t-perf-comp").track.highResArtworkUrl).contains("size=1000"))
        } finally {
            controller.close()
        }
    }
}

private class ReconnectFakeEngine : AudioPlayerEngine, ReconnectedMediaProvider {
    private val _state = MutableStateFlow(PlaybackSnapshot())
    override val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    private val _reconnectedMedia = MutableStateFlow<ReconnectedMediaInfo?>(null)
    override val reconnectedMedia: StateFlow<ReconnectedMediaInfo?> = _reconnectedMedia.asStateFlow()

    override fun load(request: PlaybackRequest, autoPlay: Boolean) = Unit

    override fun play() = Unit

    override fun pause() = Unit

    override fun stop() = Unit

    override fun seekTo(positionMillis: Long) = Unit

    override fun setVolume(volume: Float) = Unit

    override fun release() = Unit

    fun setReconnectedMedia(media: ReconnectedMediaInfo?) {
        _reconnectedMedia.value = media
    }

    fun emit(snapshot: PlaybackSnapshot) {
        _state.value = snapshot
    }
}

private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, "application/json")

private fun jsonEnvelope(body: String): String =
    """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true,$body}}"""

private fun okEnvelope(): String =
    """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true}}"""

private suspend fun KaoriAppController.awaitState(
    predicate: (KaoriUiState) -> Boolean,
): KaoriUiState = withContext(Dispatchers.Default) {
    withTimeout(5_000L) { state.first(predicate) }
}
