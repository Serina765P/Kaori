package com.kaori.shared.core.db

import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.playback.PlaybackSourceKey
import com.kaori.shared.core.playback.PlaybackSourceType
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopSqliteDatabaseTest {

    private fun withTempDatabase(block: (File, DesktopSqliteDatabase) -> Unit) {
        val dir = Files.createTempDirectory("kaori-db-test").toFile()
        val dbFile = File(dir, KaoriDatabaseSchema.DB_FILE_NAME)
        val db = DesktopSqliteDatabase(dbFile)
        try {
            block(dbFile, db)
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun initializesWalModeSchemaVersionAndReopensCleanly() = withTempDatabase { dbFile, db ->
        assertEquals("wal", db.journalMode().lowercase())
        assertEquals(KaoriDatabaseSchema.SCHEMA_VERSION, db.userVersion())
        db.setMeta("last_sync", "2026-12-24T00:00:00Z")
        db.close()

        val reopened = DesktopSqliteDatabase(dbFile)
        try {
            assertEquals("wal", reopened.journalMode().lowercase())
            assertEquals(KaoriDatabaseSchema.SCHEMA_VERSION, reopened.userVersion())
            assertEquals("2026-12-24T00:00:00Z", reopened.getMeta("last_sync"))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun catalogBatchTransactionRoundTripStoresZeroAuthUrls() = withTempDatabase { dbFile, db ->
        val leakedUrl = "https://music.example/rest/getCoverArt?id=cov-secret&apiKey=nds_do_not_persist"
        db.saveCatalog(
            serverId = "srv-1",
            albums = listOf(
                Album(
                    id = "al-2",
                    name = "Zeta",
                    artist = "Artist B",
                    coverArtId = "cov-al-2",
                    artworkUrl = leakedUrl,
                    highResArtworkUrl = leakedUrl,
                    year = 2024,
                ),
                Album(
                    id = "al-1",
                    name = "Alpha",
                    artist = "Artist A",
                    coverArtId = "cov-al-1",
                    artworkUrl = leakedUrl,
                    highResArtworkUrl = leakedUrl,
                    year = 2025,
                ),
            ),
            artists = listOf(
                Artist(
                    id = "ar-1",
                    name = "Artist A",
                    albumCount = 5,
                    coverArtId = "cov-ar-1",
                    artworkUrl = leakedUrl,
                ),
            ),
            playlists = listOf(
                Playlist(
                    id = "pl-1",
                    name = "Morning",
                    coverArtId = "cov-pl-1",
                    artworkUrl = leakedUrl,
                    readonly = true,
                    changed = "2026-12-01",
                ),
            ),
            genres = listOf(Genre(name = "Rock", songCount = 20, albumCount = 4)),
            updatedAtMillis = 123_456L,
        )

        val snapshot = db.loadCatalog("srv-1") { id, size -> "https://cdn.local/$id/$size" }
        assertEquals(listOf("al-1", "al-2"), snapshot.albums.map { it.id })
        assertEquals("https://cdn.local/cov-al-1/400", snapshot.albums.first().artworkUrl)
        assertEquals("https://cdn.local/cov-al-1/1000", snapshot.albums.first().highResArtworkUrl)
        assertEquals("https://cdn.local/cov-ar-1/400", snapshot.artists.single().artworkUrl)
        assertEquals("https://cdn.local/cov-pl-1/400", snapshot.playlists.single().artworkUrl)
        assertTrue(snapshot.playlists.single().readonly)
        assertEquals(listOf(Genre("Rock", 20, 4)), snapshot.genres)

        assertNoLeakedUrlInTable(dbFile, "catalog_albums", "json")
        assertNoLeakedUrlInTable(dbFile, "catalog_artists", "json")
        assertNoLeakedUrlInTable(dbFile, "catalog_playlists", "json")
    }

    @Test
    fun batchUpsertIndexesAllContributorRolesAndReplacesDuplicates() = withTempDatabase { dbFile, db ->
        val leakedUrl = "https://music.example/rest/getCoverArt?id=cov-t&apiKey=nds_track_secret"
        val tracks = listOf(
            Track(
                id = "t-1",
                title = "Blue Horizon",
                artist = "765PRO",
                displayArtist = "765PRO ALLSTARS",
                album = "Live 01",
                albumId = "al-1",
                coverArtId = "cov-t-1",
                artworkUrl = leakedUrl,
                highResArtworkUrl = leakedUrl,
                artists = listOf(ArtistRef("i-1", "Chihaya Kisaragi")),
                contributors = listOf(
                    Contributor(role = "composer", name = "Satoru Kosaki"),
                    Contributor(role = "lyricist", name = "Yumi Takahashi"),
                    Contributor(role = "arranger", name = "Keiichi Okabe"),
                    Contributor(role = "performer", name = "Asami Imai"),
                ),
            ).toIndexedTrackRecord(indexedAtMillis = 1_000L),
            Track(
                id = "t-2",
                title = "100% Pure_Heart",
                artist = "Solo",
                album = "Live 02",
                albumId = "al-2",
                coverArtId = "cov-t-2",
                artworkUrl = leakedUrl,
                contributors = listOf(
                    Contributor(role = "composer", name = "Satoru Kosaki"),
                ),
            ).toIndexedTrackRecord(indexedAtMillis = 1_000L),
            // Duplicate track ID in same batch: only the latest credits should persist.
            Track(
                id = "t-2",
                title = "100% Pure_Heart",
                artist = "Solo",
                album = "Live 02",
                albumId = "al-2",
                coverArtId = "cov-t-2",
                artworkUrl = leakedUrl,
                contributors = listOf(
                    Contributor(role = "composer", name = "Go Shiina"),
                ),
            ).toIndexedTrackRecord(indexedAtMillis = 2_000L),
        )

        db.upsertTracks("srv-1", tracks)
        db.markAlbumsIndexed("srv-1", listOf("al-1", "al-2"))

        val stats = db.indexStats("srv-1")
        assertEquals(2, stats.trackCount)
        assertEquals(7, stats.personCount)
        assertEquals(setOf("al-1", "al-2"), stats.indexedAlbumIds)

        assertEquals(listOf("t-1"), db.findByPerson("srv-1", "satoru kosaki", "composer").map { it.trackId })
        assertEquals(listOf("t-1"), db.findByPerson("srv-1", "Yumi Takahashi", "lyricist").map { it.trackId })
        assertEquals(listOf("t-1"), db.findByPerson("srv-1", "KEIICHI OKABE", "arranger").map { it.trackId })
        assertEquals(listOf("t-1"), db.findByPerson("srv-1", "Asami Imai", "performer").map { it.trackId })
        assertEquals(listOf("t-2"), db.findByPerson("srv-1", "Go Shiina", "composer").map { it.trackId })

        // SQL LIKE wildcards in query must be escaped literally.
        assertEquals(listOf("t-2"), db.searchCredits("srv-1", "100%").map { it.trackId })
        assertEquals(listOf("t-2"), db.searchCredits("srv-1", "pure_heart").map { it.trackId })
        assertEquals(listOf("t-1"), db.searchCredits("srv-1", "765pro").map { it.trackId })
        assertEquals(listOf("t-1"), db.searchCredits("srv-1", "kosaki").map { it.trackId })

        val decoded = assertNotNull(
            decodeSanitizedTrackJson(db.findByPerson("srv-1", "Asami Imai").single().json) { id, size ->
                "https://cdn.local/$id/$size"
            },
        )
        assertEquals("https://cdn.local/cov-t-1/200", decoded.artworkUrl)
        assertEquals("https://cdn.local/cov-t-1/1000", decoded.highResArtworkUrl)
        assertNoLeakedUrlInTable(dbFile, "tracks", "json")
    }

    @Test
    fun searchCreditsRespectsLimitWhileCompleteIndexStaysStored() = withTempDatabase { _, db ->
        val tracks = (1..120).map { index ->
            Track(
                id = "t-$index",
                title = "Song $index",
                artist = "Artist",
                album = "Album",
            ).toIndexedTrackRecord(indexedAtMillis = 1_000L)
        }
        db.upsertTracks("srv-1", tracks)

        assertEquals(10, db.searchCredits("srv-1", "song", limit = 10).size)
        assertEquals(120, db.indexStats("srv-1").trackCount)
        assertEquals(120, db.listTracks("srv-1", limit = 500).size)
        assertEquals(listOf("t-120"), db.searchCredits("srv-1", "song 120", limit = 10).map { it.trackId })
    }

    @Test
    fun searchHistoryPrunesToFiftyAndPlayHistoryOrdersAndSanitizes() = withTempDatabase { dbFile, db ->
        repeat(65) { index ->
            db.recordSearchHistory(
                serverId = "srv-1",
                entry = SearchHistoryEntry(
                    query = "term-$index",
                    itemType = if (index % 2 == 0) SearchHistoryEntry.TYPE_QUERY else SearchHistoryEntry.TYPE_PERSON,
                    itemId = if (index % 2 == 0) "" else "p-$index",
                    subtitle = "sub-$index",
                    timestampMillis = 100L + index,
                ),
            )
        }
        val history = db.getSearchHistory("srv-1", limit = 100)
        assertEquals(50, history.size)
        assertEquals("term-64", history.first().query)
        assertEquals("term-15", history.last().query)

        db.deleteSearchHistory("srv-1", history.first())
        assertEquals("term-63", db.getSearchHistory("srv-1", limit = 1).single().query)

        repeat(510) { index ->
            db.recordPlayHistory(
                serverId = "srv-1",
                trackJson = """{"id":"t-$index","title":"Track $index","artworkUrl":"https://leak?apiKey=nds_play_secret","highResArtworkUrl":"https://leak"}""",
                trackId = "t-$index",
                albumId = if (index % 4 == 0) null else "al-${index % 4}",
                playedAtMillis = 5_000L + index,
            )
        }
        val recent = db.getRecentPlayed("srv-1", limit = 600)
        assertEquals(500, recent.size)
        assertEquals("t-509", recent.first().trackId)
        assertEquals("t-10", recent.last().trackId)
        assertNull(db.getRecentPlayed("srv-1", limit = 5).firstOrNull { it.trackId == "t-508" }?.albumId)

        val lastAlbums = db.getLastPlayedAlbumIds("srv-1")
        assertEquals(listOf("al-1", "al-3", "al-2"), lastAlbums.keys.toList())
        assertEquals(5_509L, lastAlbums["al-1"])
        assertEquals(5_507L, lastAlbums["al-3"])
        assertEquals(5_506L, lastAlbums["al-2"])
        assertFalse(lastAlbums.containsKey("al-0"))

        assertNoLeakedUrlInTable(dbFile, "play_history", "track_json")
    }

    @Test
    fun libraryPlaybackMigrationPreservesTrackHistoryAndScopesSourceKeys() = withTempDatabase { dbFile, db ->
        db.recordPlayHistory("srv-a", encodeSanitizedTrackJson(Track("track", "Track", "Artist")), "track", "same", 900L)
        db.close()
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute("DROP TABLE library_play_history")
                stmt.execute("PRAGMA user_version = 1")
            }
        }

        val album = PlaybackSourceKey(PlaybackSourceType.Album, "same")
        val artist = PlaybackSourceKey(PlaybackSourceType.Artist, "same")
        val migrated = DesktopSqliteDatabase(dbFile)
        try {
            assertEquals(2, migrated.userVersion())
            assertEquals("track", migrated.getRecentPlayed("srv-a").single().trackId)
            assertTrue(migrated.getLastPlayedLibrarySources("srv-a").isEmpty())
            migrated.recordLibraryPlayback("srv-a", album, 300L)
            migrated.recordLibraryPlayback("srv-a", album, 200L)
            migrated.recordLibraryPlayback("srv-a", artist, 400L)
            migrated.recordLibraryPlayback("srv-b", album, 500L)
        } finally {
            migrated.close()
        }
        val reopened = DesktopSqliteDatabase(dbFile)
        try {
            assertEquals(mapOf(album to 300L, artist to 400L), reopened.getLastPlayedLibrarySources("srv-a"))
            assertEquals(mapOf(album to 500L), reopened.getLastPlayedLibrarySources("srv-b"))
        } finally {
            reopened.close()
        }
    }

    private fun assertNoLeakedUrlInTable(dbFile: File, table: String, column: String) {
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.executeQuery("SELECT $column FROM $table").use { rs ->
                    while (rs.next()) {
                        val value = rs.getString(1).orEmpty()
                        assertFalse(value.contains("apiKey"), "Found apiKey in $table.$column")
                        assertFalse(value.contains("nds_"), "Found nds_ token in $table.$column")
                        assertFalse(value.contains("artworkUrl"), "Found artworkUrl in $table.$column")
                        assertFalse(value.contains("highResArtworkUrl"), "Found highResArtworkUrl in $table.$column")
                        assertFalse(value.contains("getCoverArt"), "Found getCoverArt URL in $table.$column")
                    }
                }
            }
        }
    }
}
