package com.kaori.shared.state

import com.kaori.shared.core.cache.AudioCacheManager
import com.kaori.shared.core.cache.InMemoryAudioCacheFileSystem
import com.kaori.shared.core.cache.audioCacheKey
import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.db.InMemoryKaoriDatabase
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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

private fun sampleServer(id: String): ServerConfig = ServerConfig(
    id = id,
    name = "Test Server",
    baseUrl = "https://music.example",
    authMode = AuthMode.ApiKey,
    apiKey = "nds_test_key",
)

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
