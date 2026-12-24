package com.kaori.shared.state

import com.kaori.shared.core.cache.AudioCacheManager
import com.kaori.shared.core.cache.InMemoryAudioCacheFileSystem
import com.kaori.shared.core.cache.audioCacheKey
import com.kaori.shared.core.data.InMemorySettingsStorage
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
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    fun playHistoryPopulatesRecentPlayedAndRecentPlayedLibrarySortOrdersAlbums() = runTest {
        val server = sampleServer("srv-play")
        val db = InMemoryKaoriDatabase()
        val albumA = Album(id = "al-a", name = "Alpha", artist = "A", year = 2022, created = "2022-01-01T00:00:00Z")
        val albumB = Album(id = "al-b", name = "Beta", artist = "B", year = 2025, created = "2025-01-01T00:00:00Z")
        val albumC = Album(id = "al-c", name = "Gamma", artist = "C", year = 2023, created = "2023-01-01T00:00:00Z")
        db.saveCatalog(
            serverId = server.id,
            albums = listOf(albumA, albumB, albumC),
            artists = emptyList(),
            playlists = emptyList(),
            genres = emptyList(),
        )
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(server),
                activeServerId = server.id,
            ),
            clientFactory = okEmptyClientFactory(),
            database = db,
        )
        try {
            val trackA = Track(id = "real-t-a", title = "Song A", artist = "A", album = "Alpha", albumId = "al-a")
            val trackC = Track(id = "real-t-c", title = "Song C", artist = "C", album = "Gamma", albumId = "al-c")

            controller.playTrack(trackA)
            withContext(Dispatchers.Default) { delay(5) }
            controller.playTrack(trackC)

            val recentIds = controller.state.value.recentPlayedTracks.map { it.id }
            assertEquals(listOf("real-t-c", "real-t-a"), recentIds)
            assertEquals(
                listOf("al-c", "al-a", "al-b"),
                controller.state.value.sortedLibraryAlbums.map { it.id },
            )
            assertTrue(controller.state.value.lastPlayedAlbumIds.containsKey("al-c"))
            assertTrue(controller.state.value.lastPlayedAlbumIds.containsKey("al-a"))

            controller.setLibrarySort(LibrarySort.Year)
            assertEquals("Year", db.getMeta("library_sort"))
            assertEquals(
                listOf("al-b", "al-c", "al-a"),
                controller.state.value.sortedLibraryAlbums.map { it.id },
            )
        } finally {
            controller.close()
        }

        // Sort preference persists across controller restarts.
        val restored = KaoriAppController(
            initialState = KaoriUiState(
                servers = listOf(server),
                activeServerId = server.id,
            ),
            clientFactory = okEmptyClientFactory(),
            database = db,
        )
        try {
            assertEquals(LibrarySort.Year, restored.state.value.librarySort)
            assertEquals(listOf("real-t-c", "real-t-a"), restored.state.value.recentPlayedTracks.map { it.id })
        } finally {
            restored.close()
        }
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
