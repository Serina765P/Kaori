package com.kaori.shared.state

import com.kaori.shared.core.cache.AudioCacheManager
import com.kaori.shared.core.cache.InMemoryAudioCacheFileSystem
import com.kaori.shared.core.cache.audioCacheKey
import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.db.InMemoryKaoriDatabase
import com.kaori.shared.core.db.IndexedTrackRecord
import com.kaori.shared.core.db.KaoriDatabase
import com.kaori.shared.core.db.KaoriDatabaseMigrator
import com.kaori.shared.core.db.SearchHistoryEntry
import com.kaori.shared.core.db.toIndexedTrackRecord
import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.index.LibraryCatalogStore
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.playback.AudioPlayerEngine
import com.kaori.shared.core.playback.NoOpAudioPlayerEngine
import com.kaori.shared.core.playback.PlaybackRequest
import com.kaori.shared.core.playback.PlaybackSnapshot
import com.kaori.shared.core.playback.PlaybackSource
import com.kaori.shared.core.playback.PlaybackSourceKey
import com.kaori.shared.core.playback.PlaybackSourceType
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaoriAppControllerDatabaseTest {

    @Test
    fun migratesLegacyJsonStoresIntoSqliteOnceWithoutModifyingLegacyStorage() {
        val server = sampleServer("srv-mig")
        val catalogStorage = InMemorySettingsStorage()
        val indexStorage = InMemorySettingsStorage()
        val catalogStore = LibraryCatalogStore(catalogStorage)
        val contributorIndex = ContributorIndex(indexStorage)

        val leakedUrl = "https://music.example/rest/getCoverArt?id=cov-1&apiKey=nds_secret"
        val album = Album(
            id = "al-1",
            name = "Starlight",
            artist = "Lumen",
            coverArtId = "cov-al-1",
            artworkUrl = leakedUrl,
            highResArtworkUrl = leakedUrl,
            year = 2025,
        )
        val artist = Artist(id = "ar-1", name = "Lumen", albumCount = 1, coverArtId = "cov-ar-1")
        val playlist = Playlist(id = "pl-1", name = "Night Mix", songCount = 2)
        val genre = Genre(name = "Pop", songCount = 10, albumCount = 1)
        val track = Track(
            id = "t-1",
            title = "Sakura Signal",
            artist = "Unit A",
            album = "Starlight",
            albumId = "al-1",
            coverArtId = "cov-t-1",
            artworkUrl = leakedUrl,
            artists = listOf(ArtistRef(id = "a-1", name = "Haruka")),
            contributors = listOf(
                Contributor(role = "composer", name = "Kensuke Ushio"),
                Contributor(role = "lyricist", name = "Aoi Matsuda"),
            ),
        )

        catalogStore.saveAlbums(server.id, listOf(album))
        catalogStore.saveArtists(server.id, listOf(artist))
        catalogStore.savePlaylists(server.id, listOf(playlist))
        catalogStore.saveGenres(server.id, listOf(genre))
        contributorIndex.upsertTracks(server.id, listOf(track))
        contributorIndex.markAlbumIndexed(server.id, "al-1")

        val catalogRawBefore = assertNotNull(catalogStorage.read())
        val indexRawBefore = assertNotNull(indexStorage.read())

        val db = InMemoryKaoriDatabase()
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(server),
                activeServerId = server.id,
            ),
            clientFactory = okEmptyClientFactory(),
            contributorIndex = contributorIndex,
            libraryCatalogStore = catalogStore,
            database = db,
        )
        try {
            assertEquals("true", db.getMeta(KaoriDatabaseMigrator.serverMigrationKey(server.id)))
            assertEquals(listOf("al-1"), controller.state.value.libraryAlbums.map { it.id })
            assertEquals(listOf("ar-1"), controller.state.value.libraryArtists.map { it.id })
            assertEquals(listOf("pl-1"), controller.state.value.libraryPlaylists.map { it.id })
            assertEquals(listOf("Pop"), controller.state.value.libraryGenres.map { it.name })
            assertEquals(1, controller.state.value.indexStats.trackCount)
            assertEquals(setOf("al-1"), controller.state.value.indexStats.indexedAlbumIds)

            val rawCatalog = db.loadCatalog(server.id)
            assertNull(rawCatalog.albums.single().artworkUrl)
            val hits = db.findByPerson(server.id, "Kensuke Ushio", "composer")
            assertEquals(listOf("t-1"), hits.map { it.trackId })
            assertFalse(hits.single().json.contains("nds_secret"))
            assertFalse(hits.single().json.contains("artworkUrl"))

            // Legacy JSON files stay intact as rollback fallback.
            assertEquals(catalogRawBefore, catalogStorage.read())
            assertEquals(indexRawBefore, indexStorage.read())

            // Re-running migration is a no-op once marked migrated.
            val second = KaoriDatabaseMigrator.migrateIfNeeded(
                database = db,
                serverId = server.id,
                libraryCatalogStore = catalogStore,
                contributorIndex = contributorIndex,
            )
            assertFalse(second.migrated)
        } finally {
            controller.close()
        }
    }

    @Test
    fun migratorRespectsGlobalMigratedFlag() {
        val db = InMemoryKaoriDatabase()
        db.setMeta(KaoriDatabaseMigrator.META_MIGRATED_JSON_V1, "true")

        val catalogStore = LibraryCatalogStore(InMemorySettingsStorage())
        catalogStore.saveAlbums("srv-1", listOf(Album(id = "al-1", name = "Ignored")))

        val result = KaoriDatabaseMigrator.migrateIfNeeded(
            database = db,
            serverId = "srv-1",
            libraryCatalogStore = catalogStore,
        )
        assertFalse(result.migrated)
        assertTrue(db.loadCatalog("srv-1").isEmpty)
    }

    @Test
    fun searchHistoryRecordDeleteAndClearPersistInDatabase() {
        val server = sampleServer("srv-hist")
        val db = InMemoryKaoriDatabase()
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(server),
                activeServerId = server.id,
            ),
            clientFactory = okEmptyClientFactory(),
            database = db,
        )
        try {
            controller.recordSearch(query = "Lumen")
            controller.recordSearch(
                query = "Kensuke Ushio",
                itemType = SearchHistoryEntry.TYPE_PERSON,
                itemId = "person-1",
                subtitle = "作曲",
                coverArtId = "cov-1",
            )
            val afterInsert = controller.state.value.searchHistory
            assertEquals(2, afterInsert.size)
            assertEquals("Kensuke Ushio", afterInsert[0].query)
            assertEquals(SearchHistoryEntry.TYPE_PERSON, afterInsert[0].itemType)
            assertEquals("person-1", afterInsert[0].itemId)
            assertEquals("作曲", afterInsert[0].subtitle)
            assertEquals("cov-1", afterInsert[0].coverArtId)
            assertEquals("Lumen", afterInsert[1].query)

            controller.deleteSearchHistory(afterInsert[0])
            assertEquals(listOf("Lumen"), controller.state.value.searchHistory.map { it.query })
            assertEquals(listOf("Lumen"), db.getSearchHistory(server.id).map { it.query })

            controller.clearSearchHistory()
            assertTrue(controller.state.value.searchHistory.isEmpty())
            assertTrue(db.getSearchHistory(server.id).isEmpty())
        } finally {
            controller.close()
        }
    }

    @Test
    fun libraryPlaybackHistoryUsesAcceptedPageSourcesAndPersistsLayout() = runTest {
        val server = sampleServer("srv-play")
        val db = InMemoryKaoriDatabase()
        val settings = KaoriSettingsRepository(InMemorySettingsStorage())
        settings.save(PersistedSettings(servers = listOf(server), activeServerId = server.id, audioCacheLimitBytes = 64L))
        val albumA = Album(id = "a", name = "Alpha", artist = "A", year = 2022)
        val albumB = Album(id = "b", name = "Beta", artist = "B", year = 2025)
        val artist = Artist(id = "b", name = "Gamma")
        val playlist = Playlist(id = "c", name = "Delta")
        db.saveCatalog(server.id, listOf(albumA, albumB), listOf(artist), listOf(playlist), emptyList())
        val audio = LibraryHistoryEngine()
        val controller = KaoriAppController(
            settingsRepository = settings,
            clientFactory = okEmptyClientFactory(),
            audioEngine = audio,
            database = db,
        )
        val trackA = Track(id = "real-t-a", title = "Song A", artist = "A", albumId = albumA.id)
        val trackB = Track(id = "real-t-b", title = "Song B", artist = "B", albumId = albumB.id)
        val albumAKey = PlaybackSourceKey(PlaybackSourceType.Album, albumA.id)
        val artistKey = PlaybackSourceKey(PlaybackSourceType.Artist, artist.id)
        val playlistKey = PlaybackSourceKey(PlaybackSourceType.Playlist, playlist.id)
        try {
            assertEquals(LibrarySection.All, controller.state.value.librarySection)
            assertFalse(controller.state.value.libraryGridView)
            controller.playTrack(trackA, source = PlaybackSource(PlaybackSourceType.Search, "Song A", "Song A"))
            audio.publish(PlaybackStatus.Playing)
            controller.awaitLibraryState { it.playback.status == PlaybackStatus.Playing }
            assertTrue(controller.state.value.lastPlayedLibrarySources.isEmpty())

            controller.playTrack(trackA, source = PlaybackSource(PlaybackSourceType.Playlist, playlist.id, "Pinned", isCatalogEntry = false))
            audio.publish(PlaybackStatus.Playing)
            controller.awaitLibraryState { it.playback.status == PlaybackStatus.Playing && it.playbackSource?.isCatalogEntry == false }
            assertTrue(controller.state.value.lastPlayedLibrarySources.isEmpty())

            controller.playTrack(trackA, source = PlaybackSource(PlaybackSourceType.Album, albumA.id, albumA.name))
            val replacedRequest = audio.requests.value.last()
            controller.playTrack(trackA, source = PlaybackSource(PlaybackSourceType.Playlist, playlist.id, playlist.name))
            audio.publish(PlaybackStatus.Playing, replacedRequest)
            audio.publish(PlaybackStatus.Error)
            controller.awaitLibraryState { it.playback.status == PlaybackStatus.Error }
            audio.publish(PlaybackStatus.Playing)
            controller.awaitLibraryState { it.playback.status == PlaybackStatus.Playing }
            assertTrue(controller.state.value.lastPlayedLibrarySources.isEmpty())

            controller.playTrack(trackB, listOf(trackB, trackA), PlaybackSource(PlaybackSourceType.Artist, artist.id, artist.name))
            val accepted = audio.requests.value.last()
            audio.publish(PlaybackStatus.Playing)
            controller.awaitLibraryState { artistKey in it.lastPlayedLibrarySources }
            audio.publish(PlaybackStatus.Ended, accepted)
            withContext(Dispatchers.Default) {
                withTimeout(3_000) { audio.requests.first { it.last().track.id == trackA.id } }
            }
            audio.publish(PlaybackStatus.Playing)
            controller.awaitLibraryState { it.playback.status == PlaybackStatus.Playing && it.currentTrack?.id == trackA.id }
            assertEquals(setOf(artistKey), controller.state.value.lastPlayedLibrarySources.keys)

            controller.playTrack(trackA, source = PlaybackSource(PlaybackSourceType.Album, albumA.id, albumA.name))
            audio.publish(PlaybackStatus.Playing)
            controller.awaitLibraryState { albumAKey in it.lastPlayedLibrarySources }
            assertEquals(
                listOf(albumAKey, artistKey, PlaybackSourceKey(PlaybackSourceType.Album, albumB.id), playlistKey),
                controller.state.value.sortedLibraryEntries().map { it.source },
            )
            assertEquals(listOf(trackA.id, trackB.id), controller.state.value.recentPlayedTracks.map { it.id })
            withContext(Dispatchers.Default) {
                withTimeout(3_000) {
                    while (db.getLastPlayedLibrarySources(server.id).keys != setOf(albumAKey, artistKey)) delay(5)
                }
            }

            controller.setLibraryGridView(true)
            controller.setLibrarySort(LibrarySort.Year)
            assertEquals("Year", db.getMeta("library_sort"))
            assertEquals(albumB.id, controller.state.value.sortedLibraryEntries().first().source.id)
            controller.refreshLibrarySection(LibrarySection.All)
            assertTrue(controller.state.value.libraryGridView)
        } finally {
            controller.close()
        }

        val restored = KaoriAppController(
            settingsRepository = settings,
            clientFactory = okEmptyClientFactory(),
            database = db,
        )
        try {
            assertTrue(restored.state.value.libraryGridView)
            assertEquals(LibrarySort.Year, restored.state.value.librarySort)
            assertEquals(setOf(albumAKey, artistKey), restored.state.value.lastPlayedLibrarySources.keys)
        } finally {
            restored.close()
        }
    }

    private suspend fun KaoriAppController.awaitLibraryState(predicate: (KaoriUiState) -> Boolean) {
        withContext(Dispatchers.Default) { withTimeout(3_000) { state.first(predicate) } }
    }

    @Test
    fun searchCombinesSearch3WithSqliteCreditsWithoutDuplicates() = runTest {
        val server = sampleServer("srv-search")
        val db = InMemoryKaoriDatabase()
        val overlap = Track(
            id = "t-overlap",
            title = "Shared Melody",
            artist = "Unit A",
            album = "Album 1",
            coverArtId = "cov-overlap",
            contributors = listOf(Contributor(role = "composer", name = "Kensuke Ushio")),
        )
        val localOnly = Track(
            id = "t-local",
            title = "Hidden Gem",
            artist = "Unit B",
            album = "Album 2",
            coverArtId = "cov-local",
            contributors = listOf(Contributor(role = "arranger", name = "Kensuke Ushio")),
        )
        db.upsertTracks(
            server.id,
            listOf(
                overlap.toIndexedTrackRecord(indexedAtMillis = 100L),
                localOnly.toIndexedTrackRecord(indexedAtMillis = 200L),
            ),
        )

        val engine = MockEngine { request ->
            val body = if (request.url.encodedPath.endsWith("/search3")) {
                """
                {"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.55.0","openSubsonic":true,
                  "searchResult3":{"song":[
                    {"id":"t-overlap","title":"Shared Melody","artist":"Unit A","album":"Album 1","coverArt":"cov-overlap"}
                  ]}
                }}
                """.trimIndent()
            } else {
                """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.55.0","openSubsonic":true}}"""
            }
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(server),
                activeServerId = server.id,
            ),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(engine),
                saltProvider = { "salt" },
            ),
            database = db,
        )
        try {
            controller.setSearchQuery("Kensuke Ushio")
            val state = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first {
                        !it.searchLoading && it.searchResult.tracks.isNotEmpty()
                    }
                }
            }
            assertEquals(listOf("t-overlap"), state.searchResult.tracks.map { it.id })
            assertEquals(listOf("t-local"), state.creditSearchMatches.map { it.track.id })
            assertEquals(setOf("arranger"), state.creditSearchMatches.single().matchedRoles)
            assertNotNull(state.creditSearchMatches.single().track.artworkUrl)
        } finally {
            controller.close()
        }
    }

    @Test
    fun searchShowsLocalHitsAndHydratedLibraryMatchesBeforeRemoteCompletes() = runTest {
        val server = sampleServer("srv-search-local")
        val db = InMemoryKaoriDatabase()
        val localTrack = Track(
            id = "t-local",
            title = "Local Lantern",
            artist = "Local Artist",
            album = "Local Album",
            coverArtId = "cov-local",
            contributors = listOf(Contributor(role = "composer", name = "Kensuke Ushio")),
        )
        db.upsertTracks(server.id, listOf(localTrack.toIndexedTrackRecord(indexedAtMillis = 1L)))
        db.saveCatalog(
            serverId = server.id,
            albums = listOf(Album(id = "al-local", name = "Local Lantern Album", artist = "Local Artist")),
            artists = listOf(Artist(id = "ar-local", name = "Local Artist")),
            playlists = listOf(Playlist(id = "pl-local", name = "Local Mix", owner = "Local Owner")),
            genres = emptyList(),
        )
        db.recordSearchHistory(server.id, SearchHistoryEntry(query = "Local history"))
        val firstFrame = CompletableDeferred<Unit>()
        val remoteGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/rest/search3") {
                remoteGate.await()
                respond(
                    content = jsonEnvelope(
                        "",
                        status = "failed",
                        error = """"error":{"code":70,"message":"not found"}""",
                    ),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
            } else {
                respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }
        }
        val controller = KaoriAppController(
            preloadedSettings = PersistedSettings(
                servers = listOf(server),
                activeServerId = server.id,
                audioCacheLimitBytes = 64L,
                autoSyncLibraryOnStart = false,
            ),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(engine),
                saltProvider = { "test-salt" },
            ),
            database = db,
            awaitInitialFrame = { firstFrame.await() },
        )
        try {
            controller.setSearchQuery("Local")
            controller.awaitLibraryState { it.searchResult.tracks.isNotEmpty() }
            assertTrue(controller.state.value.searchAlbumMatches.isEmpty())
            firstFrame.complete(Unit)
            val localState = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { state ->
                        state.searchResult.tracks.isNotEmpty() &&
                            state.searchAlbumMatches.isNotEmpty() &&
                            state.searchArtistMatches.isNotEmpty() &&
                            state.searchPlaylistMatches.isNotEmpty() &&
                            state.searchSuggestions.any { it.text == "Local history" && it.fromHistory }
                    }
                }
            }
            assertTrue(localState.searchLoading)
            assertEquals(listOf("t-local"), localState.searchResult.tracks.map { it.id })
            assertTrue(localState.creditSearchMatches.isEmpty())
            assertNotNull(localState.searchResult.tracks.single().artworkUrl)
            assertEquals(listOf("al-local"), localState.searchAlbumMatches.map { it.id })
            assertEquals(listOf("ar-local"), localState.searchArtistMatches.map { it.id })
            assertEquals(listOf("pl-local"), localState.searchPlaylistMatches.map { it.id })
            assertTrue(localState.searchSuggestions.any { it.text == "Local history" && it.fromHistory })

            remoteGate.complete(Unit)
            val finalState = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { state -> !state.searchLoading }
                }
            }
            assertNotNull(finalState.searchError)
            assertEquals(listOf("t-local"), finalState.searchResult.tracks.map { it.id })
            assertEquals(listOf("al-local"), finalState.searchAlbumMatches.map { it.id })
            assertEquals(listOf("ar-local"), finalState.searchArtistMatches.map { it.id })
            assertEquals(listOf("pl-local"), finalState.searchPlaylistMatches.map { it.id })
        } finally {
            firstFrame.complete(Unit)
            remoteGate.complete(Unit)
            controller.close()
        }
    }

    @Test
    fun searchMergesLocalAlbumAndArtistMatchesWithRemoteIds() = runTest {
        val server = sampleServer("srv-search-merge")
        val db = InMemoryKaoriDatabase()
        db.saveCatalog(
            serverId = server.id,
            albums = listOf(
                Album(id = "al-1", name = "Shared Album"),
                Album(id = "al-2", name = "Shared Other Album"),
            ),
            artists = listOf(
                Artist(id = "ar-1", name = "Shared Artist"),
                Artist(id = "ar-2", name = "Shared Other Artist"),
            ),
            playlists = listOf(Playlist(id = "pl-1", name = "Shared Mix")),
            genres = emptyList(),
        )
        val firstFrame = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/rest/search3") {
                respond(
                    content = jsonEnvelope(
                        """"searchResult3":{"album":[{"id":"al-1","name":"Shared Album"}],""" +
                            """"artist":[{"id":"ar-1","name":"Shared Artist"}]}""",
                    ),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
            } else {
                respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }
        }
        val controller = KaoriAppController(
            preloadedSettings = PersistedSettings(
                servers = listOf(server),
                activeServerId = server.id,
                audioCacheLimitBytes = 64L,
                autoSyncLibraryOnStart = false,
            ),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(engine),
                saltProvider = { "test-salt" },
            ),
            database = db,
            awaitInitialFrame = { firstFrame.await() },
        )
        try {
            controller.setSearchQuery("Shared")
            controller.awaitLibraryState { !it.searchLoading && it.searchResult.albums.isNotEmpty() }
            assertTrue(controller.state.value.searchAlbumMatches.isEmpty())
            firstFrame.complete(Unit)
            val state = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { current ->
                        current.searchAlbumMatches.isNotEmpty() &&
                            current.searchArtistMatches.isNotEmpty() &&
                            current.searchPlaylistMatches.isNotEmpty()
                    }
                }
            }
            assertFalse(state.searchLoading)
            assertEquals(listOf("al-1"), state.searchResult.albums.map { it.id })
            assertEquals(listOf("ar-1"), state.searchResult.artists.map { it.id })
            assertEquals(listOf("al-2"), state.searchAlbumMatches.map { it.id })
            assertEquals(listOf("ar-2"), state.searchArtistMatches.map { it.id })
            assertEquals(listOf("pl-1"), state.searchPlaylistMatches.map { it.id })
        } finally {
            firstFrame.complete(Unit)
            controller.close()
        }
    }

    @Test
    fun searchRapidQueryChangeKeepsLatestRemoteResult() = runTest {
        val server = sampleServer("srv-search-rapid")
        val slowStarted = CompletableDeferred<Unit>()
        val slowGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/rest/search3") {
                val query = request.url.parameters["query"].orEmpty()
                if (query == "slow") {
                    slowStarted.complete(Unit)
                    slowGate.await()
                    respond(
                        content = jsonEnvelope(
                            """"searchResult3":{"song":[{"id":"t-slow","title":"Slow","artist":"A"}]}""",
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders(),
                    )
                } else {
                    respond(
                        content = jsonEnvelope(
                            """"searchResult3":{"song":[{"id":"t-fast","title":"Fast","artist":"A"}]}""",
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders(),
                    )
                }
            } else {
                respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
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
        )
        try {
            controller.setSearchQuery("slow")
            withContext(Dispatchers.Default) {
                withTimeout(5_000) { slowStarted.await() }
            }
            controller.setSearchQuery("fast")
            withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { state ->
                        state.searchQuery == "fast" &&
                            !state.searchLoading &&
                            state.searchResult.tracks.map { it.id } == listOf("t-fast")
                    }
                }
            }
            slowGate.complete(Unit)
            withContext(Dispatchers.Default) { delay(80L) }
            assertEquals(listOf("t-fast"), controller.state.value.searchResult.tracks.map { it.id })
            assertFalse(controller.state.value.searchLoading)
        } finally {
            slowGate.complete(Unit)
            controller.close()
        }
    }

    @Test
    fun searchClearIgnoresLateRemoteResponse() = runTest {
        val server = sampleServer("srv-search-clear")
        val slowStarted = CompletableDeferred<Unit>()
        val slowGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/rest/search3") {
                slowStarted.complete(Unit)
                slowGate.await()
                respond(
                    content = jsonEnvelope(
                        """"searchResult3":{"song":[{"id":"t-late","title":"Late","artist":"A"}]}""",
                    ),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
            } else {
                respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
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
        )
        try {
            controller.setSearchQuery("slow")
            withContext(Dispatchers.Default) {
                withTimeout(5_000) { slowStarted.await() }
            }
            controller.setSearchQuery("")
            withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { state ->
                        state.searchQuery.isEmpty() &&
                            !state.searchLoading &&
                            state.searchResult.isEmpty
                    }
                }
            }
            slowGate.complete(Unit)
            withContext(Dispatchers.Default) { delay(80L) }
            val finalState = controller.state.value
            assertTrue(finalState.searchQuery.isEmpty())
            assertTrue(finalState.searchResult.isEmpty)
            assertFalse(finalState.searchLoading)
        } finally {
            slowGate.complete(Unit)
            controller.close()
        }
    }

    @Test
    fun searchServerSwitchRestartsQueryAndIgnoresOldServerResponse() = runTest {
        val serverA = sampleServer("srv-switch-a").copy(baseUrl = "https://a.example")
        val serverB = sampleServer("srv-switch-b").copy(baseUrl = "https://b.example")
        val slowStarted = CompletableDeferred<Unit>()
        val slowGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/rest/search3") {
                if (request.url.host == "a.example") {
                    slowStarted.complete(Unit)
                    slowGate.await()
                    respond(
                        content = jsonEnvelope(
                            """"searchResult3":{"song":[{"id":"t-a","title":"Old","artist":"A"}]}""",
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders(),
                    )
                } else {
                    respond(
                        content = jsonEnvelope(
                            """"searchResult3":{"song":[{"id":"t-b","title":"New","artist":"B"}]}""",
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders(),
                    )
                }
            } else {
                respond(okEnvelope(), HttpStatusCode.OK, jsonHeaders())
            }
        }
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(serverA, serverB),
                activeServerId = serverA.id,
                playbackPreferences = PlaybackPreferences(autoSyncLibraryOnStart = false),
            ),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(engine),
                saltProvider = { "test-salt" },
            ),
        )
        try {
            controller.setSearchQuery("shared")
            withContext(Dispatchers.Default) {
                withTimeout(5_000) { slowStarted.await() }
            }
            assertTrue(controller.selectServer(serverB.id))
            withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { state ->
                        state.activeServerId == serverB.id &&
                            !state.searchLoading &&
                            state.searchResult.tracks.map { it.id } == listOf("t-b")
                    }
                }
            }
            slowGate.complete(Unit)
            withContext(Dispatchers.Default) { delay(80L) }
            assertEquals(listOf("t-b"), controller.state.value.searchResult.tracks.map { it.id })
        } finally {
            slowGate.complete(Unit)
            controller.close()
        }
    }

    @Test
    fun syncLibraryIndexMarksAlbumOnlyAfterTracksAreWrittenAndIndexesAllTracks() = runTest {
        val server = sampleServer("srv-index-write")
        val db = FailingUpsertDatabase()
        val albumId = "al-many"
        val songs = (1..45).joinToString(",") { index ->
            """{"id":"t-$index","title":"Track $index","artist":"Idol","album":"Many","duration":100}"""
        }
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/rest/getAlbumList2" -> respond(
                    content = jsonEnvelope(""""albumList2":{"album":[{"id":"$albumId","name":"Many"}]}"""),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                "/rest/getAlbum" -> respond(
                    content = jsonEnvelope(""""album":{"id":"$albumId","name":"Many","song":[$songs]}"""),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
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
            database = db,
        )
        try {
            controller.syncLibraryIndex()
            val failed = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { state -> !state.indexSyncing }
                }
            }
            assertTrue(failed.indexStats.indexedAlbumIds.isEmpty())
            assertEquals(0, failed.indexStats.trackCount)
            assertTrue(db.markedAlbumIds.value.isEmpty())
            assertEquals(0, db.indexStats(server.id).trackCount)

            db.failUpserts.value = false
            controller.syncLibraryIndex()
            val indexed = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { state ->
                        !state.indexSyncing && state.indexStats.trackCount == 45
                    }
                }
            }
            assertEquals(setOf(albumId), indexed.indexStats.indexedAlbumIds)
            assertEquals(45, db.listTracks(server.id, limit = 100).size)
            assertEquals(listOf(albumId), db.markedAlbumIds.value)
        } finally {
            controller.close()
        }
    }

    @Test
    fun cachedTracksAndStarredTracksLoadCleanly() = runTest {
        val server = sampleServer("srv-extra")
        val db = InMemoryKaoriDatabase()
        val cached = Track(id = "t-cached", title = "Cached Song", artist = "Artist A")
        val uncached = Track(id = "t-uncached", title = "Remote Song", artist = "Artist B")
        db.upsertTracks(
            server.id,
            listOf(
                cached.toIndexedTrackRecord(indexedAtMillis = 10L),
                uncached.toIndexedTrackRecord(indexedAtMillis = 20L),
            ),
        )

        val fs = InMemoryAudioCacheFileSystem()
        val manager = AudioCacheManager(fileSystem = fs, maxBytes = 10L * 1024 * 1024, clock = { 100L })
        val key = audioCacheKey(server.id, cached.id)
        assertTrue(manager.put(key, fs.createTempFileOfSize(256L), 256L))

        val engine = MockEngine { request ->
            val body = if (request.url.encodedPath.endsWith("/getStarred2")) {
                """
                {"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.55.0","openSubsonic":true,
                  "starred2":{"song":[
                    {"id":"t-star","title":"Starred Song","artist":"Star Artist","starred":"2026-01-01T00:00:00Z"}
                  ]}
                }}
                """.trimIndent()
            } else {
                """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.55.0","openSubsonic":true}}"""
            }
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(server),
                activeServerId = server.id,
            ),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(engine),
                saltProvider = { "salt" },
            ),
            audioCacheManager = manager,
            database = db,
        )
        try {
            val cachedState = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { it.cachedTracks.isNotEmpty() }
                }
            }
            assertEquals(listOf("t-cached"), cachedState.cachedTracks.map { it.id })

            controller.openStarred()
            assertTrue(controller.state.value.starredOpen)
            val starredState = withContext(Dispatchers.Default) {
                withTimeout(5_000) {
                    controller.state.first { !it.starredLoading && it.starredTracks.isNotEmpty() }
                }
            }
            assertEquals(listOf("t-star"), starredState.starredTracks.map { it.id })
            assertTrue(controller.handleBack())
            assertFalse(controller.state.value.starredOpen)
        } finally {
            controller.close()
        }
    }
}

private class LibraryHistoryEngine : AudioPlayerEngine by NoOpAudioPlayerEngine() {
    override val state = MutableStateFlow(PlaybackSnapshot())
    val requests = MutableStateFlow(emptyList<PlaybackRequest>())

    override fun load(request: PlaybackRequest, autoPlay: Boolean) {
        state.value = PlaybackSnapshot(PlaybackStatus.Loading, requestId = request.requestId)
        requests.value = requests.value + request
    }

    fun publish(status: PlaybackStatus, request: PlaybackRequest = requests.value.last()) {
        state.value = PlaybackSnapshot(status, requestId = request.requestId)
    }
}

private class FailingUpsertDatabase(
    private val delegate: InMemoryKaoriDatabase = InMemoryKaoriDatabase(),
) : KaoriDatabase by delegate {
    val failUpserts = MutableStateFlow(true)
    val markedAlbumIds = MutableStateFlow<List<String>>(emptyList())

    override fun upsertTracks(serverId: String, tracks: List<IndexedTrackRecord>) {
        if (failUpserts.value) throw IllegalStateException("write failed")
        delegate.upsertTracks(serverId, tracks)
    }

    override fun markAlbumsIndexed(serverId: String, albumIds: Collection<String>) {
        markedAlbumIds.update { it + albumIds }
        delegate.markAlbumsIndexed(serverId, albumIds)
    }
}

private fun sampleServer(id: String): ServerConfig = ServerConfig(
    id = id,
    name = "Test Server",
    baseUrl = "https://music.example",
    authMode = AuthMode.ApiKey,
    apiKey = "nds_test_key",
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
        add("\"serverVersion\":\"0.55.0\"")
        add("\"openSubsonic\":true")
        if (error.isNotBlank()) add(error)
        if (body.isNotBlank()) add(body)
    }
    return "{\"subsonic-response\":{${fields.joinToString(",")}}}"
}

private fun okEnvelope(): String = jsonEnvelope("")

private fun okEmptyClientFactory(): OpenSubsonicClientFactory {
    val engine = MockEngine {
        respond(
            content = """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.55.0","openSubsonic":true}}""",
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }
    return OpenSubsonicClientFactory(
        httpClient = HttpClient(engine),
        saltProvider = { "test-salt" },
    )
}
