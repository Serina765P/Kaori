package com.kaori.shared.core.db

import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaoriDatabaseTest {

    @Test
    fun catalogRoundTripStripsAuthUrlsAndIsolatesServers() {
        val db = InMemoryKaoriDatabase()
        val leakedUrl = "https://music.example/rest/getCoverArt?id=cov-1&apiKey=nds_secret_123"
        val album = Album(
            id = "al-1",
            name = "Starlight",
            artist = "Lumen",
            coverArtId = "cov-al-1",
            artworkUrl = leakedUrl,
            highResArtworkUrl = "$leakedUrl&size=1000",
            songCount = 10,
            durationSeconds = 2400,
            year = 2025,
            genre = "Pop",
            tracks = listOf(Track(id = "t-nested", title = "Nested", artist = "Lumen", artworkUrl = leakedUrl)),
        )
        val artist = Artist(
            id = "ar-1",
            name = "Lumen",
            albumCount = 2,
            coverArtId = "cov-ar-1",
            artworkUrl = leakedUrl,
        )
        val playlist = Playlist(
            id = "pl-1",
            name = "Favorites",
            owner = "demo",
            songCount = 3,
            durationSeconds = 600,
            coverArtId = "cov-pl-1",
            artworkUrl = leakedUrl,
            changed = "2026-01-01T00:00:00Z",
            readonly = true,
            tracks = listOf(Track(id = "t-nested", title = "Nested", artist = "Lumen", artworkUrl = leakedUrl)),
        )
        val genre = Genre(name = "Dream Pop", songCount = 12, albumCount = 2)

        db.saveCatalog(
            serverId = "srv-1",
            albums = listOf(album),
            artists = listOf(artist),
            playlists = listOf(playlist),
            genres = listOf(genre),
            updatedAtMillis = 1_000L,
        )

        val rawLoaded = db.loadCatalog("srv-1")
        assertNull(rawLoaded.albums.single().artworkUrl)
        assertNull(rawLoaded.albums.single().highResArtworkUrl)
        assertTrue(rawLoaded.albums.single().tracks.isEmpty())
        assertNull(rawLoaded.artists.single().artworkUrl)
        assertNull(rawLoaded.playlists.single().artworkUrl)
        assertTrue(rawLoaded.playlists.single().tracks.isEmpty())

        val rebuilt = db.loadCatalog("srv-1") { id, size -> "https://cdn.example/$id?s=$size" }
        assertEquals("https://cdn.example/cov-al-1?s=400", rebuilt.albums.single().artworkUrl)
        assertEquals("https://cdn.example/cov-al-1?s=1000", rebuilt.albums.single().highResArtworkUrl)
        assertEquals("https://cdn.example/cov-ar-1?s=400", rebuilt.artists.single().artworkUrl)
        assertEquals("https://cdn.example/cov-pl-1?s=400", rebuilt.playlists.single().artworkUrl)
        assertEquals(listOf(genre), rebuilt.genres)
        assertTrue(db.loadCatalog("srv-2").isEmpty)

        db.clearCatalog("srv-1")
        assertTrue(db.loadCatalog("srv-1").isEmpty)
    }

    @Test
    fun tracksAndCreditsSupportUpsertSearchRoleLookupAndStats() {
        val db = InMemoryKaoriDatabase()
        val leakedUrl = "https://music.example/rest/getCoverArt?id=cov-t&u=alice&t=tok&s=salt"
        val track = Track(
            id = "t-1",
            title = "Sakura Melody",
            artist = "Unit A",
            displayArtist = "Unit A · Starlight",
            album = "Spring",
            albumId = "al-1",
            coverArtId = "cov-t",
            artworkUrl = leakedUrl,
            highResArtworkUrl = leakedUrl,
            artists = listOf(ArtistRef(id = "a-1", name = "Haruka")),
            contributors = listOf(
                Contributor(role = "composer", name = "Kensuke Ushio"),
                Contributor(role = "lyricist", name = "Aoi Matsuda"),
                Contributor(role = "arranger", name = "Kensuke Ushio"),
                Contributor(role = "performer", name = "Eriko Nakamura"),
            ),
        )

        db.upsertTracks("srv-1", listOf(track.toIndexedTrackRecord(indexedAtMillis = 100L)))
        db.markAlbumsIndexed("srv-1", listOf("al-1", "al-2"))

        val stats = db.indexStats("srv-1")
        assertEquals(1, stats.trackCount)
        assertEquals(4, stats.personCount)
        assertEquals(setOf("al-1", "al-2"), stats.indexedAlbumIds)

        val composerHits = db.findByPerson("srv-1", "kensuke ushio", "composer")
        assertEquals(listOf("t-1"), composerHits.map { it.trackId })
        assertEquals(setOf(KaoriDatabase.ROLE_COMPOSER), composerHits.single().matchedRoles)
        assertFalse(composerHits.single().json.contains("artworkUrl"))
        assertFalse(composerHits.single().json.contains("apiKey"))
        assertFalse(composerHits.single().json.contains("tok"))

        val restored = assertNotNull(
            decodeSanitizedTrackJson(composerHits.single().json) { id, size -> "https://img/$id/$size" },
        )
        assertEquals("https://img/cov-t/200", restored.artworkUrl)
        assertEquals("https://img/cov-t/1000", restored.highResArtworkUrl)

        val searchHits = db.searchCredits("srv-1", "matsuda")
        assertEquals(listOf("t-1"), searchHits.map { it.trackId })
        assertEquals(setOf(KaoriDatabase.ROLE_LYRICIST), searchHits.single().matchedRoles)

        val outerArtistHits = db.searchCredits("srv-1", "unit a")
        assertEquals(listOf("t-1"), outerArtistHits.map { it.trackId })

        // Re-upsert replaces old credits cleanly.
        val updated = track.copy(
            contributors = listOf(Contributor(role = "performer", name = "New Singer")),
        )
        db.upsertTracks("srv-1", listOf(updated.toIndexedTrackRecord(indexedAtMillis = 200L)))
        assertTrue(db.findByPerson("srv-1", "Kensuke Ushio").isEmpty())
        assertEquals(listOf("t-1"), db.findByPerson("srv-1", "new singer", "performer").map { it.trackId })

        db.clearIndexedAlbums("srv-1")
        assertTrue(db.indexStats("srv-1").indexedAlbumIds.isEmpty())

        db.clearTracks("srv-1")
        assertEquals(DbIndexStats(), db.indexStats("srv-1"))
    }

    @Test
    fun searchCreditsLimitsUiHitsWithoutTruncatingCompleteIndex() {
        val db = InMemoryKaoriDatabase()
        val tracks = (1..120).map { index ->
            Track(
                id = "t-$index",
                title = "Song $index",
                artist = "Artist",
                album = "Album",
            ).toIndexedTrackRecord(indexedAtMillis = index.toLong())
        }
        db.upsertTracks("srv-1", tracks)

        val hits = db.searchCredits("srv-1", "song", limit = 10)
        assertEquals(10, hits.size)
        assertEquals(120, db.indexStats("srv-1").trackCount)
        assertEquals(120, db.listTracks("srv-1", limit = 500).size)
        assertEquals(listOf("t-120"), db.searchCredits("srv-1", "song 120", limit = 10).map { it.trackId })
    }

    @Test
    fun searchHistoryUpsertsPrunesBeyondFiftyAndDeletes() {
        val db = InMemoryKaoriDatabase()
        repeat(60) { index ->
            db.recordSearchHistory(
                serverId = "srv-1",
                entry = SearchHistoryEntry(
                    query = "query-$index",
                    itemType = SearchHistoryEntry.TYPE_QUERY,
                    timestampMillis = 1_000L + index,
                ),
            )
        }
        val all = db.getSearchHistory("srv-1", limit = 100)
        assertEquals(50, all.size)
        assertEquals("query-59", all.first().query)
        assertEquals("query-10", all.last().query)

        // Upsert an older item moves it to the top.
        db.recordSearchHistory(
            serverId = "srv-1",
            entry = SearchHistoryEntry(
                query = "query-10",
                itemType = SearchHistoryEntry.TYPE_QUERY,
                timestampMillis = 9_999L,
            ),
        )
        assertEquals("query-10", db.getSearchHistory("srv-1", limit = 1).single().query)
        assertEquals(50, db.getSearchHistory("srv-1", limit = 100).size)

        db.deleteSearchHistory("srv-1", SearchHistoryEntry(query = "query-10"))
        assertEquals("query-59", db.getSearchHistory("srv-1", limit = 1).single().query)

        db.clearSearchHistory("srv-1")
        assertTrue(db.getSearchHistory("srv-1").isEmpty())
    }

    @Test
    fun playHistoryOrdersSanitizesPrunesAndComputesLastPlayedAlbums() {
        val db = InMemoryKaoriDatabase()
        repeat(520) { index ->
            db.recordPlayHistory(
                serverId = "srv-1",
                trackJson = """{"id":"t-$index","title":"Song $index","artworkUrl":"https://secret?apiKey=nds_leak"}""",
                trackId = "t-$index",
                albumId = "al-${index % 3}",
                playedAtMillis = 10_000L + index,
            )
        }

        val recent = db.getRecentPlayed("srv-1", limit = 600)
        assertEquals(500, recent.size)
        assertEquals("t-519", recent.first().trackId)
        assertEquals("t-20", recent.last().trackId)
        assertFalse(recent.first().trackJson.contains("nds_leak"))
        assertFalse(recent.first().trackJson.contains("artworkUrl"))

        val lastPlayedAlbums = db.getLastPlayedAlbumIds("srv-1")
        assertEquals(listOf("al-0", "al-2", "al-1"), lastPlayedAlbums.keys.toList())
        assertEquals(10_519L, lastPlayedAlbums["al-0"])
        assertEquals(10_518L, lastPlayedAlbums["al-2"])
        assertEquals(10_517L, lastPlayedAlbums["al-1"])
    }

    @Test
    fun metaStoresAndOverwritesValues() {
        val db = InMemoryKaoriDatabase()
        assertNull(db.getMeta("schema_note"))
        db.setMeta("schema_note", "v1")
        assertEquals("v1", db.getMeta("schema_note"))
        db.setMeta("schema_note", "v2")
        assertEquals("v2", db.getMeta("schema_note"))
    }
}
