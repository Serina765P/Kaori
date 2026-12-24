package com.kaori.shared.core.index

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.ReplayGainInfo
import com.kaori.shared.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ContributorIndexTest {
    @Test
    fun allContributorRolesAreReverseSearchable() {
        val index = ContributorIndex(InMemorySettingsStorage())
        index.upsertTracks("srv-1", listOf(koiTrack, ratTrack))

        val lyricistMatches = index.searchByQuery("srv-1", "モモキエイジ")
        assertEquals(setOf("t-koi", "t-rat"), lyricistMatches.map { it.track.id }.toSet())
        assertTrue(lyricistMatches.all { "lyricist" in it.matchedRoles })
        assertTrue(lyricistMatches.none { "composer" in it.matchedRoles })

        val composerMatches = index.searchByQuery("srv-1", "佐藤貴文")
        assertEquals(setOf("t-koi", "t-rat"), composerMatches.map { it.track.id }.toSet())
        assertTrue(composerMatches.all { "composer" in it.matchedRoles })

        val arrangerMatches = index.searchByQuery("srv-1", "半田翼")
        assertEquals(2, arrangerMatches.size)
        assertTrue(arrangerMatches.all { "arranger" in it.matchedRoles })

        val performerMatches = index.searchByQuery("srv-1", "井口裕香")
        assertEquals(listOf("t-koi"), performerMatches.map { it.track.id })
        assertEquals(setOf("performer"), performerMatches.single().matchedRoles)

        val producerMatches = index.searchByQuery("srv-1", "制作P")
        assertEquals(setOf("other"), producerMatches.single().matchedRoles)

        val idolMatches = index.searchByQuery("srv-1", "高槻やよい")
        assertEquals(setOf("idol"), idolMatches.single().matchedRoles)

        val titleMatches = index.searchByQuery("srv-1", "恋だもん")
        assertEquals("t-koi", titleMatches.single().track.id)
        assertTrue(titleMatches.single().matchedRoles.isEmpty())

        val albumMatches = index.searchByQuery("srv-1", "starlight")
        assertEquals("t-rat", albumMatches.single().track.id)
    }

    @Test
    fun findByPersonSupportsRoleFilteringAndCaseInsensitiveNames() {
        val index = ContributorIndex(InMemorySettingsStorage())
        val dualRole = Track(
            id = "t-dual",
            title = "Dual Role",
            artist = "Solo",
            album = "Dual Album",
            contributors = listOf(
                Contributor(role = "performer", name = "井口裕香", artistId = "a-iguchi"),
                Contributor(role = "composer", name = "井口裕香", artistId = "a-iguchi"),
            ),
        )
        index.upsertTracks("srv-1", listOf(koiTrack, dualRole, ratTrack))

        assertEquals(setOf("t-koi", "t-dual"), index.findByPerson("srv-1", "井口裕香").map { it.id }.toSet())
        assertEquals(
            setOf("t-koi", "t-dual"),
            index.findByPerson("srv-1", " 井口裕香 ", role = "PERFORMER").map { it.id }.toSet(),
        )
        assertEquals(
            listOf("t-dual"),
            index.findByPerson("srv-1", "井口裕香", role = "composer").map { it.id },
        )
        assertTrue(index.findByPerson("srv-1", "井口裕香", role = "arranger").isEmpty())
        assertTrue(index.findByPerson("srv-1", "井口裕香", role = "unknown").isEmpty())
        assertTrue(index.findByPerson("srv-1", "不存在的人").isEmpty())
        assertEquals(
            setOf("t-koi", "t-rat"),
            index.findByPerson("srv-1", "佐藤貴文", role = "composers").map { it.id }.toSet(),
        )
    }

    @Test
    fun upsertMergesByTrackIdAndRemovesStaleInvertedEntries() {
        val index = ContributorIndex(InMemorySettingsStorage())
        index.upsertTracks("srv-1", listOf(koiTrack))
        assertEquals(1, index.stats("srv-1").trackCount)

        val replacement = koiTrack.copy(
            title = "恋だもん (Remaster)",
            contributors = listOf(
                Contributor(role = "composer", name = "新作曲者", artistId = "c-new"),
            ),
            artists = emptyList(),
            displayArtist = "新偶像",
            artist = "新偶像",
        )
        index.upsertTracks("srv-1", listOf(replacement))

        val stats = index.stats("srv-1")
        assertEquals(1, stats.trackCount)
        assertEquals(listOf("恋だもん (Remaster)"), index.searchByQuery("srv-1", "新偶像").map { it.track.title })
        assertEquals(setOf("composer"), index.searchByQuery("srv-1", "新作曲者").single().matchedRoles)
        assertTrue(index.searchByQuery("srv-1", "佐藤貴文").isEmpty())
        assertTrue(index.findByPerson("srv-1", "モモキエイジ").isEmpty())

        index.markAlbumIndexed("srv-1", "al-million")
        index.markAlbumIndexed("srv-1", "al-million")
        assertEquals(setOf("al-million"), index.stats("srv-1").indexedAlbumIds)
    }

    @Test
    fun persistenceRoundTripPreservesSummariesAndRegeneratesCoverUrls() {
        val storage = InMemorySettingsStorage()
        val index = ContributorIndex(storage)
        index.upsertTracks("srv-1", listOf(koiTrack, ratTrack))
        index.markAlbumIndexed("srv-1", "al-million")

        val stats = index.stats("srv-1")
        assertEquals(2, stats.trackCount)
        assertEquals(10, stats.personCount)
        assertEquals(setOf("al-million"), stats.indexedAlbumIds)

        val raw = storage.read().orEmpty()
        assertTrue(raw.contains("天海春香"))
        assertTrue(raw.contains("井口裕香"))
        assertTrue(raw.contains("replayGain"))
        assertFalse(raw.contains("artworkUrl"))
        assertFalse(raw.contains("highResArtworkUrl"))
        assertFalse(raw.contains("streamUrl"))
        assertFalse(raw.contains("getCoverArt"))
        assertFalse(raw.contains("nds_secret_key"))
        assertFalse(raw.contains("apiKey"))
        assertFalse(raw.contains("token="))

        val restored = ContributorIndex(
            storage = storage,
            coverUrlProvider = { coverId, size -> "https://cover.example.test/$coverId?size=$size" },
        )
        val restoredStats = restored.stats("srv-1")
        assertEquals(2, restoredStats.trackCount)
        assertEquals(10, restoredStats.personCount)
        assertEquals(setOf("al-million"), restoredStats.indexedAlbumIds)

        val restoredTrack = restored.findByPerson("srv-1", "井口裕香").single()
        assertEquals("恋だもん", restoredTrack.title)
        assertEquals("https://cover.example.test/cover-koi?size=200", restoredTrack.artworkUrl)
        assertEquals("https://cover.example.test/cover-koi?size=1000", restoredTrack.highResArtworkUrl)
        assertEquals(1.061983, restoredTrack.replayGain?.trackPeak)
        assertEquals(2017, restoredTrack.year)
        assertEquals(3, restoredTrack.trackNumber)
        assertEquals(setOf("performer"), restored.searchByQuery("srv-1", "井口裕香").single().matchedRoles)

        val withoutProvider = ContributorIndex(storage)
        assertNull(withoutProvider.findByPerson("srv-1", "井口裕香").single().artworkUrl)

        restored.clearServer("srv-1")
        assertEquals(0, restored.stats("srv-1").trackCount)
        assertEquals(0, restored.stats("srv-1").personCount)
        assertTrue(restored.stats("srv-1").indexedAlbumIds.isEmpty())
        assertTrue(restored.findByPerson("srv-1", "井口裕香").isEmpty())
        assertFalse(storage.read().orEmpty().contains("井口裕香"))
    }

    @Test
    fun customHighResCoverUrlBuilderOverridesDefaultAndBatchFlushPersistsOnce() {
        val storage = InMemorySettingsStorage()
        val index = ContributorIndex(
            storage = storage,
            coverUrlProvider = { id, size -> "thumb/$id?size=$size" },
            highResCoverUrlBuilder = { id, size -> "hi/$id?size=$size" },
        )
        index.upsertTracks("srv-1", listOf(koiTrack, ratTrack), persist = false)
        index.markAlbumIndexed("srv-1", "al-million", persist = false)
        assertNull(storage.read())

        index.flush()
        assertNotNull(storage.read())

        val restored = ContributorIndex(
            storage = storage,
            coverUrlProvider = { id, size -> "thumb/$id?size=$size" },
            highResCoverUrlBuilder = { id, size -> "hi/$id?size=$size" },
        )
        val track = restored.findByPerson("srv-1", "井口裕香").single()
        assertTrue(assertNotNull(track.artworkUrl).startsWith("thumb/cover-koi"))
        assertTrue(assertNotNull(track.highResArtworkUrl).startsWith("hi/cover-koi"))
        assertTrue(assertNotNull(track.highResArtworkUrl).contains("size=1000"))

        restored.clearIndexedAlbumIds("srv-1")
        assertTrue(restored.stats("srv-1").indexedAlbumIds.isEmpty())
        assertEquals(2, restored.stats("srv-1").trackCount)
    }

    private companion object {
        val koiTrack = Track(
            id = "t-koi",
            title = "恋だもん",
            artist = "天海春香 • 高槻やよい",
            displayArtist = "天海春香 • 高槻やよい",
            album = "MILLION THE@TER",
            albumId = "al-million",
            durationSeconds = 245,
            year = 2017,
            genre = "MILLION",
            coverArtId = "cover-koi",
            artworkUrl = "http://music.example/rest/getCoverArt?id=cover-koi&apiKey=nds_secret_key&u=demo&t=token&s=salt",
            suffix = "m4a",
            bitRate = 320,
            bitDepth = 16,
            sampleRate = 44100,
            channels = 2,
            starred = true,
            discNumber = 1,
            trackNumber = 3,
            replayGain = ReplayGainInfo(
                trackGain = -7.2,
                albumGain = -8.4,
                trackPeak = 1.061983,
                albumPeak = 0.98,
            ),
            artists = listOf(
                ArtistRef(id = "a-haruka", name = "天海春香"),
                ArtistRef(id = "a-yayoi", name = "高槻やよい"),
                ArtistRef(id = "a-iguchi", name = "井口裕香"),
            ),
            contributors = listOf(
                Contributor(role = "performer", name = "井口裕香", artistId = "a-iguchi"),
                Contributor(role = "performer", name = "中村繪里子", artistId = "a-nakamura"),
                Contributor(role = "composer", name = "佐藤貴文", artistId = "c-sato"),
                Contributor(role = "lyricist", name = "モモキエイジ", artistId = "l-momo"),
                Contributor(role = "arranger", name = "半田翼", artistId = "r-handa"),
                Contributor(role = "producer", name = "制作P", artistId = "p-prod"),
            ),
        )

        val ratTrack = Track(
            id = "t-rat",
            title = "Rat A Tat!!!",
            artist = "島村卯月",
            displayArtist = "島村卯月",
            album = "STARLIGHT MASTER",
            albumId = "al-starlight",
            coverArtId = "cover-rat",
            artists = listOf(ArtistRef(id = "a-uzuki", name = "島村卯月")),
            contributors = listOf(
                Contributor(role = "performer", name = "大橋彩香", artistId = "a-ohashi"),
                Contributor(role = "composer", name = "佐藤貴文", artistId = "c-sato"),
                Contributor(role = "lyricist", name = "モモキエイジ", artistId = "l-momo"),
                Contributor(role = "arranger", name = "半田翼", artistId = "r-handa"),
            ),
        )
    }
}
