package com.kaori.shared.core.index

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.PersistedSettings
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.OpenSubsonicClientFactory
import com.kaori.shared.core.playback.NoOpAudioPlayerEngine
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.LibrarySection
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryCatalogStoreTest {
    @Test
    fun snapshotStoresOnlyCoverArtIdsAndRebuildsUrlsOnRestore() {
        val storage = InMemorySettingsStorage()
        val store = LibraryCatalogStore(storage)
        val leakedUrl = "http://music.test/rest/getCoverArt?id=cover-album&apiKey=nds_secret_key&size=400"
        store.saveAlbums(
            "srv-1",
            listOf(
                Album(
                    id = "al-1",
                    name = "After Rain",
                    artist = "Lumen",
                    coverArtId = "cover-album",
                    artworkUrl = leakedUrl,
                    highResArtworkUrl = leakedUrl.replace("size=400", "size=1000"),
                    songCount = 8,
                    durationSeconds = 1_954,
                    year = 2024,
                    genre = "Dream Pop",
                ),
            ),
        )
        store.saveArtists(
            "srv-1",
            listOf(
                Artist(
                    id = "ar-1",
                    name = "Lumen",
                    albumCount = 3,
                    coverArtId = "cover-artist",
                    artworkUrl = leakedUrl,
                ),
            ),
        )
        store.savePlaylists(
            "srv-1",
            listOf(
                Playlist(
                    id = "pl-1",
                    name = "Night Drive",
                    owner = "demo",
                    songCount = 1,
                    durationSeconds = 200,
                    coverArtId = "cover-pl",
                    artworkUrl = leakedUrl,
                    tracks = listOf(
                        Track(
                            id = "t-1",
                            title = "Blue Hour",
                            artist = "Lumen",
                            coverArtId = "cover-track",
                            artworkUrl = leakedUrl,
                        ),
                    ),
                ),
            ),
        )
        store.saveGenres("srv-1", listOf(Genre(name = "Indie", songCount = 12, albumCount = 3)))

        val raw = assertNotNull(storage.read())
        assertTrue(raw.contains("cover-album"))
        assertTrue(raw.contains("cover-artist"))
        assertFalse(raw.contains("getCoverArt"))
        assertFalse(raw.contains("apiKey"))
        assertFalse(raw.contains("nds_secret_key"))
        assertFalse(raw.contains("http://"))
        assertFalse(raw.contains("artworkUrl"))
        assertFalse(raw.contains("cover-track"))

        val restored = LibraryCatalogStore(storage)
        val catalog = assertNotNull(
            restored.load("srv-1") { id, size -> "https://cdn.test/$id?size=$size" },
        )
        val album = catalog.albums.single()
        assertEquals(8, album.songCount)
        assertEquals("https://cdn.test/cover-album?size=400", album.artworkUrl)
        assertEquals("https://cdn.test/cover-album?size=1000", album.highResArtworkUrl)
        assertTrue(album.tracks.isEmpty())
        assertEquals("https://cdn.test/cover-artist?size=400", catalog.artists.single().artworkUrl)
        val playlist = catalog.playlists.single()
        assertEquals("https://cdn.test/cover-pl?size=400", playlist.artworkUrl)
        assertTrue(playlist.tracks.isEmpty())
        assertEquals(listOf(Genre(name = "Indie", songCount = 12, albumCount = 3)), catalog.genres)
        assertNull(restored.load("other-server") { _, _ -> null })
    }

    @Test
    fun controllerBindRestoresCatalogSnapshotBeforeBackgroundRefresh() {
        val server = ServerConfig(
            id = "srv-catalog",
            name = "Test",
            baseUrl = "http://localhost:4533",
            authMode = AuthMode.ApiKey,
            apiKey = "nds_test",
        )
        val settingsStorage = InMemorySettingsStorage()
        KaoriSettingsRepository(settingsStorage).save(
            PersistedSettings(servers = listOf(server), activeServerId = server.id),
        )
        val catalogStorage = InMemorySettingsStorage()
        LibraryCatalogStore(catalogStorage).saveAlbums(
            server.id,
            listOf(
                Album(
                    id = "al-snap",
                    name = "Snapshot Album",
                    artist = "Lumen",
                    coverArtId = "cover-snap",
                    songCount = 12,
                ),
            ),
        )
        val httpEngine = MockEngine {
            respond(
                content = """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.64.2","openSubsonic":true,"albumList2":{"album":[]}}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val controller = KaoriAppController(
            settingsRepository = KaoriSettingsRepository(settingsStorage),
            clientFactory = OpenSubsonicClientFactory(
                httpClient = HttpClient(httpEngine),
                saltProvider = { "test-salt" },
            ),
            audioEngine = NoOpAudioPlayerEngine(),
            libraryCatalogStore = LibraryCatalogStore(catalogStorage),
        )
        try {
            val state = controller.state.value
            val album = state.libraryAlbums.single()
            assertEquals("al-snap", album.id)
            assertTrue(assertNotNull(album.artworkUrl).contains("cover-snap"))
            assertTrue(assertNotNull(album.artworkUrl).contains("size=400"))
            assertTrue(assertNotNull(album.highResArtworkUrl).contains("size=1000"))
            assertTrue(LibrarySection.Albums !in state.loadedLibrarySections)
        } finally {
            controller.close()
        }
    }
}
