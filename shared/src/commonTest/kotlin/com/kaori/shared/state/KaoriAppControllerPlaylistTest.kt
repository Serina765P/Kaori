package com.kaori.shared.state

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.playback.AudioPlayerEngine
import com.kaori.shared.core.playback.PlaybackRequest
import com.kaori.shared.core.playback.PlaybackSnapshot
import com.kaori.shared.core.playback.PlaybackStatus
import com.kaori.shared.core.settings.PlaybackPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaoriAppControllerPlaylistTest {
    @Test
    fun playlistAndAlbumBackStackCloseInTopmostOrder() = runTest {
        val track = track("np-track")
        val cached = Playlist(id = "pl-1", name = "Cached Playlist")
        val controller = controller(
            initialState = KaoriUiState(
                queue = listOf(track),
                currentTrackIndex = 0,
                servers = listOf(testServer),
                activeServerId = testServer.id,
                libraryPlaylists = listOf(cached),
            ),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/getAlbum" -> respond(
                        jsonEnvelope(""""album":{"id":"al-1","name":"Album","song":[]}"""),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    "/rest/getPlaylist" -> respond(
                        jsonEnvelope(""""playlist":{"id":"pl-1","name":"Fresh Playlist","entry":[]}"""),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            },
        )
        try {
            controller.openAlbum("al-1")
            controller.openPlaylist("pl-1")
            controller.toggleQueue()
            controller.openNowPlaying()
            controller.openCredits(track)

            assertEquals(track, controller.state.value.creditsTrack)
            assertTrue(controller.state.value.nowPlayingOpen)
            assertTrue(controller.state.value.queueOpen)
            assertEquals("pl-1", controller.state.value.playlistDetailId)
            assertEquals("al-1", controller.state.value.albumDetailId)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.creditsTrack)
            assertTrue(controller.state.value.queueOpen)
            assertTrue(controller.state.value.nowPlayingOpen)

            assertTrue(controller.handleBack())
            assertFalse(controller.state.value.queueOpen)
            assertTrue(controller.state.value.nowPlayingOpen)

            assertTrue(controller.handleBack())
            assertFalse(controller.state.value.nowPlayingOpen)
            assertEquals("pl-1", controller.state.value.playlistDetailId)
            assertEquals("al-1", controller.state.value.albumDetailId)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.playlistDetailId)
            assertNull(controller.state.value.playlistDetail)
            assertEquals("al-1", controller.state.value.albumDetailId)

            assertTrue(controller.handleBack())
            assertNull(controller.state.value.albumDetailId)
            assertFalse(controller.handleBack())

            controller.openPlaylist("pl-1")
            assertEquals("pl-1", controller.state.value.playlistDetailId)
            controller.closePlaylist()
            assertNull(controller.state.value.playlistDetailId)
            assertNull(controller.state.value.playlistDetail)
            assertFalse(controller.state.value.playlistDetailLoading)
            assertNull(controller.state.value.playlistDetailError)
        } finally {
            controller.close()
        }
    }

    @Test
    fun openPlaylistShowsCacheThenFetchesFreshTracksIntoIndex() = runTest {
        val index = ContributorIndex(InMemorySettingsStorage())
        val allowPlaylistResponse = CompletableDeferred<Unit>()
        val freshTrack = Track(
            id = "t-fresh",
            title = "Fresh Track",
            artist = "Idol",
            album = "Test Album",
            albumId = "al-1",
            durationSeconds = 200,
            coverArtId = "cover-fresh",
            contributors = listOf(Contributor(role = "composer", name = "佐藤貴文")),
        )
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/getPlaylists" -> respond(
                        jsonEnvelope(
                            """"playlists":{"playlist":[{"id":"pl-1","name":"Cached","changed":"c1"}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    "/rest/getPlaylist" -> {
                        allowPlaylistResponse.await()
                        respond(
                            jsonEnvelope(
                                """"playlist":{"id":"pl-1","name":"Fresh","songCount":1,"duration":200,"changed":"c2","entry":[{""" +
                                    """"id":"t-fresh","title":"Fresh Track","artist":"Idol","album":"Test Album","albumId":"al-1",""" +
                                    """"duration":200,"coverArt":"cover-fresh","track":1,"discNumber":1,""" +
                                    """"contributors":[{"role":"composer","artist":{"id":"c-1","name":"佐藤貴文"}}]}]}""",
                            ),
                            HttpStatusCode.OK,
                            jsonHeaders(),
                        )
                    }
                    else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            },
            contributorIndex = index,
        )
        try {
            controller.selectLibrarySection(LibrarySection.Playlists)
            val loadedState = controller.awaitState {
                LibrarySection.Playlists in it.loadedLibrarySections && it.libraryPlaylists.isNotEmpty()
            }
            val cached = loadedState.libraryPlaylists.single()

            controller.openPlaylist("pl-1")
            assertEquals(cached, controller.state.value.playlistDetail)
            assertTrue(controller.state.value.playlistDetailLoading)
            allowPlaylistResponse.complete(Unit)

            controller.awaitState { it.playlistDetail?.name == "Fresh" && !it.playlistDetailLoading }
            val state = controller.state.value
            assertEquals(listOf("t-fresh"), state.playlistDetail?.tracks?.map { it.id })
            assertEquals("Fresh", state.libraryPlaylists.single().name)
            assertEquals(1, state.indexStats.trackCount)
            assertEquals(1, index.stats(testServer.id).trackCount)
            assertTrue(index.searchByQuery(testServer.id, "佐藤貴文").any { it.track.id == freshTrack.id })
            assertNotEquals(null, freshTrack.coverArtId)
        } finally {
            controller.close()
        }
    }

    @Test
    fun openPlaylistSkipsUpdateWhenChangedMatchesAndTracksCached() = runTest {
        val index = ContributorIndex(InMemorySettingsStorage())
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/getPlaylists" -> respond(
                        jsonEnvelope(
                            """"playlists":{"playlist":[{"id":"pl-1","name":"Cached","changed":"c1","entry":[{""" +
                                """"id":"t-cached","title":"Cached Track","artist":"Idol","album":"A","duration":210}]}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    "/rest/getPlaylist" -> respond(
                        jsonEnvelope(
                            """"playlist":{"id":"pl-1","name":"Fresh But Same","changed":"c1","entry":[{""" +
                                """"id":"t-other","title":"Fresh Unique","artist":"Idol","album":"A","duration":100}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            },
            contributorIndex = index,
        )
        try {
            controller.selectLibrarySection(LibrarySection.Playlists)
            controller.awaitState {
                LibrarySection.Playlists in it.loadedLibrarySections && it.libraryPlaylists.isNotEmpty()
            }
            controller.openPlaylist("pl-1")
            val state = controller.awaitState { !it.playlistDetailLoading }
            assertEquals(listOf("t-cached"), state.playlistDetail?.tracks?.map { it.id })
            assertEquals("Cached", state.playlistDetail?.name)
            assertTrue(index.searchByQuery(testServer.id, "Fresh Unique").isEmpty())
        } finally {
            controller.close()
        }
    }

    @Test
    fun openPlaylistCredentialErrorFlagsCredentialFailure() = runTest {
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            engine = MockEngine {
                respond(
                    jsonEnvelope("", status = "failed", error = """"error":{"code":40,"message":"denied"}"""),
                    HttpStatusCode.OK,
                    jsonHeaders(),
                )
            },
        )
        try {
            controller.openPlaylist("pl-1")
            val state = controller.awaitState { it.playlistDetailError != null && !it.playlistDetailLoading }
            assertTrue(state.playlistDetailErrorIsCredential)
            assertTrue(state.playlistDetailError.orEmpty().contains("40"))
        } finally {
            controller.close()
        }
    }

    @Test
    fun readonlyPlaylistRejectsRenameDeleteAndRemoveRequests() = runTest {
        val mutationPaths = MutableStateFlow<List<String>>(emptyList())
        val readonlyBody =
            """"playlist":{"id":"pl-ro","name":"Imported","readonly":true,"songCount":2,"duration":420,"entry":[{""" +
                """"id":"t-1","title":"Track t-1","artist":"Artist","album":"Album","duration":210},""" +
                """{"id":"t-2","title":"Track t-2","artist":"Artist","album":"Album","duration":210}]}"""
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            engine = MockEngine { request ->
                val path = request.url.encodedPath
                if (path == "/rest/updatePlaylist" || path == "/rest/deletePlaylist") {
                    mutationPaths.update { it + path }
                }
                when (path) {
                    "/rest/getPlaylists" -> respond(
                        jsonEnvelope(""""playlists":{"playlist":[{"id":"pl-ro","name":"Imported","readonly":true,"songCount":2,"duration":420}]}"""),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    "/rest/getPlaylist" -> respond(
                        jsonEnvelope(readonlyBody),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            },
        )
        try {
            controller.selectLibrarySection(LibrarySection.Playlists)
            controller.awaitState {
                LibrarySection.Playlists in it.loadedLibrarySections && it.libraryPlaylists.isNotEmpty()
            }
            controller.openPlaylist("pl-ro")
            val loadedState = controller.awaitState {
                it.playlistDetail != null && !it.playlistDetailLoading
            }
            val readonly = loadedState.playlistDetail ?: error("playlist missing")
            assertTrue(readonly.readonly)

            controller.renamePlaylist(readonly, "Renamed")
            controller.deletePlaylist(readonly.id)
            controller.removeTrackFromPlaylist(readonly, 0)

            withContext(Dispatchers.Default) { delay(120L) }

            assertTrue(mutationPaths.value.isEmpty())
            val state = controller.state.value
            assertEquals(readonly, state.playlistDetail)
            assertEquals("Imported", state.libraryPlaylists.single().name)
            assertEquals("pl-ro", state.playlistDetailId)
            assertEquals(2, state.playlistDetail?.tracks?.size)
            assertNull(state.playlistDetailError)
            assertNull(state.libraryError)
        } finally {
            controller.close()
        }
    }

    @Test
    fun removeTrackRollsBackAndFlagsCredentialError() = runTest {
        val playlistBody =
            """"playlist":{"id":"pl-1","name":"Editable","songCount":2,"duration":420,"entry":[{""" +
                """"id":"t-1","title":"Track t-1","artist":"Artist","album":"Album","duration":210},""" +
                """{"id":"t-2","title":"Track t-2","artist":"Artist","album":"Album","duration":210}]}"""
        val updateCalls = MutableStateFlow(0)
        val updateRequested = CompletableDeferred<Unit>()
        val allowFailure = CompletableDeferred<Unit>()
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/getPlaylists" -> respond(
                        jsonEnvelope(
                            """"playlists":{"playlist":[{"id":"pl-1","name":"Editable","songCount":2,"duration":420}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    "/rest/getPlaylist" -> respond(
                        jsonEnvelope(playlistBody),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    "/rest/updatePlaylist" -> {
                        updateCalls.update { it + 1 }
                        updateRequested.complete(Unit)
                        allowFailure.await()
                        respond(
                            jsonEnvelope("", status = "failed", error = """"error":{"code":40,"message":"denied"}"""),
                            HttpStatusCode.OK,
                            jsonHeaders(),
                        )
                    }
                    else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            },
        )
        try {
            controller.selectLibrarySection(LibrarySection.Playlists)
            controller.awaitState {
                LibrarySection.Playlists in it.loadedLibrarySections && it.libraryPlaylists.isNotEmpty()
            }
            controller.openPlaylist("pl-1")
            val loadedState = controller.awaitState {
                it.playlistDetail != null && !it.playlistDetailLoading
            }
            val playlist = loadedState.playlistDetail ?: error("playlist missing")

            controller.removeTrackFromPlaylist(playlist, 0)
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) { updateRequested.await() }
            }
            assertEquals(listOf("t-2"), controller.state.value.playlistDetail?.tracks?.map { it.id })

            allowFailure.complete(Unit)
            val state = controller.awaitState { it.playlistDetailError != null }
            assertEquals(1, updateCalls.value)
            assertTrue(state.playlistDetailErrorIsCredential)
            assertEquals(listOf("t-1", "t-2"), state.playlistDetail?.tracks?.map { it.id })
            assertEquals(2, state.playlistDetail?.songCount)
            assertEquals(2, state.libraryPlaylists.single().songCount)
        } finally {
            allowFailure.complete(Unit)
            controller.close()
        }
    }

    @Test
    fun creditSearchMatchesMergeLocalHitsAndDeduplicateSearch3() = runTest {
        val index = ContributorIndex(InMemorySettingsStorage())
        index.upsertTracks(
            testServer.id,
            listOf(
                Track(
                    id = "local-1",
                    title = "Local Credit Track",
                    artist = "Idol",
                    album = "Album",
                    coverArtId = "cover-local",
                    contributors = listOf(Contributor(role = "composer", name = "佐藤貴文")),
                ),
                Track(
                    id = "remote-1",
                    title = "Remote Track",
                    artist = "Idol",
                    album = "Album",
                    coverArtId = "cover-remote",
                    contributors = listOf(Contributor(role = "composer", name = "佐藤貴文")),
                ),
            ),
        )
        val searchQueries = MutableStateFlow<List<String>>(emptyList())
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/search3" -> {
                        request.url.parameters["query"]?.let { query ->
                            searchQueries.update { it + query }
                        }
                        respond(
                            jsonEnvelope(
                                """"searchResult3":{"song":[{"id":"remote-1","title":"Remote Track","artist":"Idol",""" +
                                    """"album":"Album","duration":180,"coverArt":"cover-remote"}]}""",
                            ),
                            HttpStatusCode.OK,
                            jsonHeaders(),
                        )
                    }
                    else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            },
            contributorIndex = index,
        )
        try {
            controller.setSearchQuery("佐藤貴文")
            val state = controller.awaitState {
                it.searchQuery == "佐藤貴文" &&
                    !it.searchLoading &&
                    it.searchResult.tracks.isNotEmpty()
            }

            assertEquals(listOf("佐藤貴文"), searchQueries.value)
            assertEquals(listOf("remote-1"), state.searchResult.tracks.map { it.id })
            val match = state.creditSearchMatches.single()
            assertEquals("local-1", match.track.id)
            assertEquals(setOf(ContributorIndex.ROLE_COMPOSER), match.matchedRoles)
            val artworkUrl = match.track.artworkUrl
            assertNotNull(artworkUrl)
            assertTrue(artworkUrl.contains("getCoverArt"))
            assertTrue(artworkUrl.contains("cover-local"))
            assertTrue(artworkUrl.contains("size=200"))
            assertTrue(state.creditSearchMatches.none { it.track.id == "remote-1" })
            assertEquals(2, state.indexStats.trackCount)
        } finally {
            controller.close()
        }
    }

    @Test
    fun transcodeBitRateZeroOmitsParameterAndPositiveValueAddsIt() = runTest {
        val audioEngine = RecordingEngine()
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
                queue = listOf(track("t-stream")),
                currentTrackIndex = 0,
                playbackPreferences = PlaybackPreferences(transcodeMaxBitRate = 0),
            ),
            engine = MockEngine { request ->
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
            },
            audioEngine = audioEngine,
        )
        try {
            controller.playTrack(0)
            val firstUrl = audioEngine.loads.single().request.streamUrl
            assertTrue(firstUrl.contains("/rest/stream"))
            assertFalse(firstUrl.contains("maxBitRate"))

            controller.updatePlaybackPreferences { it.copy(transcodeMaxBitRate = 256) }
            controller.playTrack(0)
            val secondUrl = audioEngine.loads[1].request.streamUrl
            assertTrue(secondUrl.contains("maxBitRate=256"))
        } finally {
            controller.close()
        }
    }

    @Test
    fun transcodeFormatIsSentOnlyWithPositiveBitRate() = runTest {
        val audioEngine = RecordingEngine()
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
                queue = listOf(track("t-stream")),
                currentTrackIndex = 0,
                playbackPreferences = PlaybackPreferences(
                    transcodeMaxBitRate = 256,
                    transcodeFormat = "opus",
                ),
            ),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/stream" -> respond(
                        content = "",
                        status = HttpStatusCode.OK,
                        headers = headersOf(
                            HttpHeaders.ContentType to listOf("audio/ogg"),
                            HttpHeaders.AcceptRanges to listOf("bytes"),
                        ),
                    )
                    else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            },
            audioEngine = audioEngine,
        )
        try {
            controller.playTrack(0)
            val firstUrl = audioEngine.loads.single().request.streamUrl
            assertTrue(firstUrl.contains("maxBitRate=256"))
            assertTrue(firstUrl.contains("format=opus"))

            controller.updatePlaybackPreferences { it.copy(transcodeMaxBitRate = 0) }
            controller.playTrack(0)
            val secondUrl = audioEngine.loads[1].request.streamUrl
            assertFalse(secondUrl.contains("maxBitRate"))
            assertFalse(secondUrl.contains("format="))
        } finally {
            controller.close()
        }
    }

    @Test
    fun autoSyncLibraryOnStartIndexesOnStartupWhenEnabled() = runTest {
        val repository = KaoriSettingsRepository(InMemorySettingsStorage())
        assertTrue(
            repository.save(
                PersistedSettings(
                    servers = listOf(testServer),
                    activeServerId = testServer.id,
                    autoSyncLibraryOnStart = true,
                ),
            ),
        )
        val index = ContributorIndex(InMemorySettingsStorage())
        val controller = KaoriAppController(
            settingsRepository = repository,
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(
                    MockEngine { request ->
                        when (request.url.encodedPath) {
                            "/rest/getAlbumList2" -> respond(
                                jsonEnvelope(""""albumList2":{"album":[{"id":"al-auto","name":"Auto"}]}"""),
                                HttpStatusCode.OK,
                                jsonHeaders(),
                            )
                            "/rest/getAlbum" -> respond(
                                jsonEnvelope(
                                    """"album":{"id":"al-auto","name":"Auto","song":[{"id":"t-auto",""" +
                                        """"title":"Auto Track","artist":"Idol","album":"Auto","duration":100}]}""",
                                ),
                                HttpStatusCode.OK,
                                jsonHeaders(),
                            )
                            else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                        }
                    },
                ),
                saltProvider = { "test-salt" },
            ),
            audioEngine = RecordingEngine(),
            contributorIndex = index,
        )
        try {
            val state = controller.awaitState { !it.indexSyncing && it.indexStats.trackCount == 1 }
            assertEquals(setOf("al-auto"), state.indexStats.indexedAlbumIds)
            assertEquals(1, index.stats(testServer.id).trackCount)
        } finally {
            controller.close()
        }
    }

    @Test
    fun autoSyncDefaultsEnabledAndFollowsServerSwitch() = runTest {
        val serverA = ServerConfig(
            id = "srv-auto-a",
            name = "A",
            baseUrl = "https://a.example",
            authMode = AuthMode.ApiKey,
            apiKey = "nds_a",
        )
        val serverB = ServerConfig(
            id = "srv-auto-b",
            name = "B",
            baseUrl = "https://b.example",
            authMode = AuthMode.ApiKey,
            apiKey = "nds_b",
        )
        val index = ContributorIndex(InMemorySettingsStorage())
        val engine = MockEngine { request ->
            val host = request.url.host
            when (request.url.encodedPath) {
                "/rest/getAlbumList2" -> {
                    val albumId = if (host == "a.example") "al-a" else "al-b"
                    respond(
                        jsonEnvelope(""""albumList2":{"album":[{"id":"$albumId","name":"Album $albumId"}]}"""),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                }
                "/rest/getAlbum" -> {
                    val albumId = request.url.parameters["id"].orEmpty()
                    respond(
                        jsonEnvelope(
                            """"album":{"id":"$albumId","name":"Album","song":[{"id":"t-$albumId",""" +
                                """"title":"Track","artist":"Idol","album":"Album","duration":100}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                }
                else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }
        }
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(serverA, serverB),
                activeServerId = serverA.id,
            ),
            engine = engine,
            contributorIndex = index,
        )
        try {
            val first = controller.awaitState {
                !it.indexSyncing && it.indexStats.indexedAlbumIds == setOf("al-a")
            }
            assertEquals(1, first.indexStats.trackCount)
            assertTrue(controller.selectServer(serverB.id))
            val second = controller.awaitState {
                it.activeServerId == serverB.id &&
                    !it.indexSyncing &&
                    it.indexStats.indexedAlbumIds == setOf("al-b")
            }
            assertEquals(1, second.indexStats.trackCount)
            assertEquals(setOf("al-a"), index.stats(serverA.id).indexedAlbumIds)
            assertEquals(setOf("al-b"), index.stats(serverB.id).indexedAlbumIds)
        } finally {
            controller.close()
        }
    }

    @Test
    fun autoSyncStartsWhenEnabledAfterStartup() = runTest {
        val index = ContributorIndex(InMemorySettingsStorage())
        val albumCalls = MutableStateFlow(0)
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/rest/getAlbumList2" -> respond(
                    jsonEnvelope(""""albumList2":{"album":[{"id":"al-enable","name":"Enable"}]}"""),
                    HttpStatusCode.OK,
                    jsonHeaders(),
                )
                "/rest/getAlbum" -> {
                    albumCalls.update { it + 1 }
                    respond(
                        jsonEnvelope(
                            """"album":{"id":"al-enable","name":"Enable","song":[{"id":"t-enable",""" +
                                """"title":"Track","artist":"Idol","album":"Enable","duration":100}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                }
                else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }
        }
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
                playbackPreferences = PlaybackPreferences(autoSyncLibraryOnStart = false),
            ),
            engine = engine,
            contributorIndex = index,
        )
        try {
            withContext(Dispatchers.Default) { delay(100L) }
            assertEquals(0, albumCalls.value)
            assertFalse(controller.state.value.indexSyncing)

            controller.updatePlaybackPreferences { it.copy(autoSyncLibraryOnStart = true) }
            val state = controller.awaitState {
                !it.indexSyncing && it.indexStats.indexedAlbumIds == setOf("al-enable")
            }
            assertEquals(1, state.indexStats.trackCount)
            assertEquals(1, albumCalls.value)
        } finally {
            controller.close()
        }
    }

    @Test
    fun manualSyncLibraryIndexStillWorksWhenAutoSyncDisabled() = runTest {
        val index = ContributorIndex(InMemorySettingsStorage())
        val albumCalls = MutableStateFlow(0)
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/rest/getAlbumList2" -> respond(
                    jsonEnvelope(""""albumList2":{"album":[{"id":"al-manual","name":"Manual"}]}"""),
                    HttpStatusCode.OK,
                    jsonHeaders(),
                )
                "/rest/getAlbum" -> {
                    albumCalls.update { it + 1 }
                    respond(
                        jsonEnvelope(
                            """"album":{"id":"al-manual","name":"Manual","song":[{"id":"t-manual",""" +
                                """"title":"Track","artist":"Idol","album":"Manual","duration":100}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                }
                else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }
        }
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
                playbackPreferences = PlaybackPreferences(autoSyncLibraryOnStart = false),
            ),
            engine = engine,
            contributorIndex = index,
        )
        try {
            withContext(Dispatchers.Default) { delay(100L) }
            assertEquals(0, albumCalls.value)

            controller.syncLibraryIndex()
            val state = controller.awaitState {
                !it.indexSyncing && it.indexStats.indexedAlbumIds == setOf("al-manual")
            }
            assertEquals(1, state.indexStats.trackCount)
            assertEquals(1, albumCalls.value)
        } finally {
            controller.close()
        }
    }

    @Test
    fun disablingAutoSyncCancelsRunningIndexSync() = runTest {
        val index = ContributorIndex(InMemorySettingsStorage())
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/rest/getAlbumList2" -> respond(
                    jsonEnvelope(""""albumList2":{"album":[{"id":"al-cancel","name":"Cancel"}]}"""),
                    HttpStatusCode.OK,
                    jsonHeaders(),
                )
                "/rest/getAlbum" -> {
                    started.complete(Unit)
                    gate.await()
                    respond(
                        jsonEnvelope(
                            """"album":{"id":"al-cancel","name":"Cancel","song":[{"id":"t-cancel",""" +
                                """"title":"Track","artist":"Idol","album":"Cancel","duration":100}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                }
                else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }
        }
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
            ),
            engine = engine,
            contributorIndex = index,
        )
        try {
            withContext(Dispatchers.Default) {
                withTimeout(5_000) { started.await() }
            }
            controller.updatePlaybackPreferences { it.copy(autoSyncLibraryOnStart = false) }
            val state = controller.awaitState { !it.indexSyncing }
            assertFalse(state.indexSyncing)
            gate.complete(Unit)
            withContext(Dispatchers.Default) { delay(80L) }
            assertTrue(index.stats(testServer.id).indexedAlbumIds.isEmpty())
            assertEquals(0, index.stats(testServer.id).trackCount)
        } finally {
            gate.complete(Unit)
            controller.close()
        }
    }

    @Test
    fun savedAutoSyncFalseIsRespectedOnStartup() = runTest {
        val repository = KaoriSettingsRepository(InMemorySettingsStorage())
        assertTrue(
            repository.save(
                PersistedSettings(
                    servers = listOf(testServer),
                    activeServerId = testServer.id,
                    autoSyncLibraryOnStart = false,
                ),
            ),
        )
        val albumCalls = MutableStateFlow(0)
        val index = ContributorIndex(InMemorySettingsStorage())
        val controller = KaoriAppController(
            settingsRepository = repository,
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(
                    MockEngine { request ->
                        when (request.url.encodedPath) {
                            "/rest/getAlbumList2" -> respond(
                                jsonEnvelope(""""albumList2":{"album":[{"id":"al-saved","name":"Saved"}]}"""),
                                HttpStatusCode.OK,
                                jsonHeaders(),
                            )
                            "/rest/getAlbum" -> {
                                albumCalls.update { it + 1 }
                                respond(
                                    jsonEnvelope(
                                        """"album":{"id":"al-saved","name":"Saved","song":[{"id":"t-saved",""" +
                                            """"title":"Track","artist":"Idol","album":"Saved","duration":100}]}""",
                                    ),
                                    HttpStatusCode.OK,
                                    jsonHeaders(),
                                )
                            }
                            else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                        }
                    },
                ),
                saltProvider = { "test-salt" },
            ),
            audioEngine = RecordingEngine(),
            contributorIndex = index,
        )
        try {
            withContext(Dispatchers.Default) { delay(120L) }
            assertFalse(controller.state.value.indexSyncing)
            assertEquals(0, albumCalls.value)
            assertTrue(index.stats(testServer.id).indexedAlbumIds.isEmpty())
        } finally {
            controller.close()
        }
    }

    @Test
    fun autoSyncDoesNotRetryAutomaticallyOnCredentialError() = runTest {
        listOf(40, 44).forEach { code ->
            val listCalls = MutableStateFlow(0)
            val index = ContributorIndex(InMemorySettingsStorage())
            val engine = MockEngine { request ->
                if (request.url.encodedPath == "/rest/getAlbumList2") {
                    if (request.url.parameters["type"] == "alphabeticalByName") {
                        listCalls.update { it + 1 }
                    }
                    respond(
                        jsonEnvelope(
                            "",
                            status = "failed",
                            error = """"error":{"code":$code,"message":"denied"}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                } else {
                    respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            }
            val controller = controller(
                initialState = KaoriUiState(
                    servers = listOf(testServer),
                    activeServerId = testServer.id,
                ),
                engine = engine,
                contributorIndex = index,
            )
            try {
                controller.awaitState { !it.indexSyncing }
                withContext(Dispatchers.Default) { delay(120L) }
                assertEquals(1, listCalls.value, "code=$code")
                assertTrue(index.stats(testServer.id).indexedAlbumIds.isEmpty())
            } finally {
                controller.close()
            }
        }
    }

    @Test
    fun syncLibraryIndexIndexesUnindexedAlbumsAndUpdatesStats() = runTest {
        val index = ContributorIndex(InMemorySettingsStorage())
        val albumCalls = MutableStateFlow(0)
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
                playbackPreferences = PlaybackPreferences(autoSyncLibraryOnStart = false),
            ),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/getAlbumList2" -> respond(
                        jsonEnvelope(
                            """"albumList2":{"album":[{"id":"al-1","name":"One"},{"id":"al-2","name":"Two"}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    "/rest/getAlbum" -> {
                        albumCalls.update { it + 1 }
                        val albumId = request.url.parameters["id"].orEmpty()
                        respond(
                            jsonEnvelope(
                                """"album":{"id":"$albumId","name":"Album","song":[{"id":"t-$albumId",""" +
                                    """"title":"Track $albumId","artist":"Idol","album":"Album","duration":120,""" +
                                    """"contributors":[{"role":"composer","artist":{"id":"c-1","name":"佐藤貴文"}}]}]}""",
                            ),
                            HttpStatusCode.OK,
                            jsonHeaders(),
                        )
                    }
                    else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            },
            contributorIndex = index,
        )
        try {
            controller.syncLibraryIndex()
            assertTrue(controller.state.value.indexSyncing)

            val state = controller.awaitState { !it.indexSyncing && it.indexStats.trackCount == 2 }
            assertEquals(2, albumCalls.value)
            assertEquals(setOf("al-1", "al-2"), state.indexStats.indexedAlbumIds)
            assertNull(state.indexSyncProgress)
            assertEquals(setOf("al-1", "al-2"), index.stats(testServer.id).indexedAlbumIds)
            assertEquals(2, index.searchByQuery(testServer.id, "佐藤貴文").size)
        } finally {
            controller.close()
        }
    }

    @Test
    fun syncLibraryIndexAbortsImmediatelyOnCredentialError() = runTest {
        val index = ContributorIndex(InMemorySettingsStorage())
        val albumCalls = MutableStateFlow(0)
        val controller = controller(
            initialState = KaoriUiState(
                servers = listOf(testServer),
                activeServerId = testServer.id,
                playbackPreferences = PlaybackPreferences(autoSyncLibraryOnStart = false),
            ),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/rest/getAlbumList2" -> respond(
                        jsonEnvelope(
                            """"albumList2":{"album":[{"id":"al-1","name":"One"},{"id":"al-2","name":"Two"},""" +
                                """{"id":"al-3","name":"Three"}]}""",
                        ),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                    "/rest/getAlbum" -> {
                        albumCalls.update { it + 1 }
                        respond(
                            jsonEnvelope("", status = "failed", error = """"error":{"code":44,"message":"denied"}"""),
                            HttpStatusCode.OK,
                            jsonHeaders(),
                        )
                    }
                    else -> respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
                }
            },
            contributorIndex = index,
        )
        try {
            controller.syncLibraryIndex()
            val state = controller.awaitState { !it.indexSyncing }
            withContext(Dispatchers.Default) { delay(120L) }
            assertTrue(albumCalls.value in 1..3, "albumCalls=${albumCalls.value}")
            assertEquals(0, state.indexStats.trackCount)
            assertTrue(index.stats(testServer.id).indexedAlbumIds.isEmpty())
            assertNull(state.indexSyncProgress)
        } finally {
            controller.close()
        }
    }
}

private class RecordingEngine : AudioPlayerEngine {
    data class Loaded(val request: PlaybackRequest)

    private val _state = MutableStateFlow(PlaybackSnapshot())
    override val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()
    val loads = mutableListOf<Loaded>()

    override fun load(request: PlaybackRequest, autoPlay: Boolean) {
        loads += Loaded(request)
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
}

private val testServer = ServerConfig(
    id = "srv-test",
    name = "Test",
    baseUrl = "http://localhost:4533",
    authMode = AuthMode.ApiKey,
    apiKey = "nds_test",
)

private fun track(id: String): Track = Track(
    id = id,
    title = "Track $id",
    artist = "Artist",
    album = "Album",
    durationSeconds = 210,
)

private fun controller(
    initialState: KaoriUiState,
    engine: MockEngine,
    contributorIndex: ContributorIndex? = null,
    audioEngine: AudioPlayerEngine = RecordingEngine(),
): KaoriAppController = KaoriAppController(
    initialState = initialState,
    clientFactory = OpenSubsonicClientFactory(
        httpClient = HttpClient(engine),
        saltProvider = { "test-salt" },
    ),
    audioEngine = audioEngine,
    contributorIndex = contributorIndex,
)

private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, "application/json")

private fun jsonEnvelope(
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

private fun okEnvelope(): String = jsonEnvelope("")

private suspend fun KaoriAppController.awaitState(
    predicate: (KaoriUiState) -> Boolean,
): KaoriUiState = withContext(Dispatchers.Default) {
    withTimeout(5_000L) { state.first(predicate) }
}
