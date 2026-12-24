package com.kaori.shared.state

import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.playback.NoOpAudioPlayerEngine
import com.kaori.shared.ui.SecondaryPage
import com.kaori.shared.ui.resolveSecondaryPage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaoriAppControllerDetailNavigationTest {
    private val albumA = Album(
        id = "al-a",
        name = "Album A",
        artist = "Artist One",
        artistId = "artist-1",
    )
    private val albumB = Album(
        id = "al-b",
        name = "Album B",
        artist = "Artist One",
        artistId = "artist-1",
    )
    private val artist = Artist(
        id = "artist-1",
        name = "Artist One",
        albumCount = 2,
        albums = listOf(albumA, albumB),
    )
    private val playlist = Playlist(id = "pl-1", name = "Playlist One")

    @Test
    fun albumArtistAlbumNavigationPushesAndRestoresEachDetailPage() = runTest {
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = emptyList(),
                currentTrackIndex = -1,
                libraryAlbums = listOf(albumA, albumB),
                libraryArtists = listOf(artist),
                libraryPlaylists = listOf(playlist),
            ),
            audioEngine = NoOpAudioPlayerEngine(),
        )
        try {
            controller.openAlbum("al-a")
            assertEquals(SecondaryPage.Album("al-a"), resolveSecondaryPage(controller.state.value))
            assertEquals("al-a", controller.state.value.albumDetail?.id)

            controller.openArtist("Artist One", "artist-1")
            assertEquals(
                SecondaryPage.Artist("Artist One", "artist-1"),
                resolveSecondaryPage(controller.state.value),
            )
            assertEquals("al-a", controller.state.value.albumDetailId)

            controller.openAlbum("al-b")
            assertEquals(SecondaryPage.Album("al-b"), resolveSecondaryPage(controller.state.value))
            assertEquals("al-b", controller.state.value.albumDetail?.id)
            assertEquals("Artist One", controller.state.value.artistDetailName)
            assertEquals("artist-1", controller.state.value.artistDetailId)

            assertTrue(controller.handleBack())
            assertEquals(
                SecondaryPage.Artist("Artist One", "artist-1"),
                resolveSecondaryPage(controller.state.value),
            )
            assertEquals("al-a", controller.state.value.albumDetailId)
            assertEquals("al-a", controller.state.value.albumDetail?.id)

            assertTrue(controller.handleBack())
            assertEquals(SecondaryPage.Album("al-a"), resolveSecondaryPage(controller.state.value))
            assertNull(controller.state.value.artistDetailName)
            assertEquals("al-a", controller.state.value.albumDetail?.id)

            assertTrue(controller.handleBack())
            assertNull(resolveSecondaryPage(controller.state.value))
            assertNull(controller.state.value.albumDetailId)
            assertFalse(controller.handleBack())
        } finally {
            controller.close()
        }
    }

    @Test
    fun detailRoutesReuseStackSemanticsAcrossAlbumsArtistsAndPlaylists() = runTest {
        val controller = KaoriAppController(
            initialState = KaoriUiState(
                queue = emptyList(),
                currentTrackIndex = -1,
                libraryAlbums = listOf(albumA, albumB),
                libraryArtists = listOf(artist),
                libraryPlaylists = listOf(playlist),
            ),
            audioEngine = NoOpAudioPlayerEngine(),
        )
        try {
            controller.openAlbum("al-a")
            controller.openAlbum("al-b")
            assertEquals(listOf("al-a", "al-b"), controller.state.value.detailBackStack.map { route ->
                (route as DetailRoute.Album).albumId
            })
            assertTrue(controller.handleBack())
            assertEquals(SecondaryPage.Album("al-a"), resolveSecondaryPage(controller.state.value))
            assertEquals("al-a", controller.state.value.albumDetail?.id)
            assertTrue(controller.handleBack())
            assertNull(resolveSecondaryPage(controller.state.value))

            controller.openArtist("Artist One", "artist-1")
            controller.openArtist("Artist Two", "artist-2")
            assertEquals(
                SecondaryPage.Artist("Artist Two", "artist-2"),
                resolveSecondaryPage(controller.state.value),
            )
            assertTrue(controller.handleBack())
            assertEquals(
                SecondaryPage.Artist("Artist One", "artist-1"),
                resolveSecondaryPage(controller.state.value),
            )
            assertTrue(controller.handleBack())
            assertNull(resolveSecondaryPage(controller.state.value))

            controller.openPlaylist("pl-1")
            controller.openAlbum("al-a")
            controller.openPlaylist("pl-2")
            assertEquals(SecondaryPage.Playlist("pl-2"), resolveSecondaryPage(controller.state.value))
            assertTrue(controller.handleBack())
            assertEquals(SecondaryPage.Album("al-a"), resolveSecondaryPage(controller.state.value))
            assertTrue(controller.handleBack())
            assertEquals(SecondaryPage.Playlist("pl-1"), resolveSecondaryPage(controller.state.value))
            assertTrue(controller.handleBack())
            assertNull(resolveSecondaryPage(controller.state.value))

            controller.openAlbum("al-a")
            controller.openAlbum("al-a")
            assertEquals(1, controller.state.value.detailBackStack.size)
            assertTrue(controller.handleBack())
            assertFalse(controller.handleBack())
        } finally {
            controller.close()
        }
    }
}
