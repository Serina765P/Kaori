package com.kaori.shared.state

import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.playback.PlaybackSourceKey
import com.kaori.shared.core.playback.PlaybackSourceType

internal sealed class LibraryEntry(
    val source: PlaybackSourceKey,
    val name: String,
    val created: String? = null,
    val creator: String? = null,
    val year: Int? = null,
) {
    class AlbumEntry(val album: Album) : LibraryEntry(
        source = PlaybackSourceKey(PlaybackSourceType.Album, album.id),
        name = album.name,
        created = album.created,
        creator = album.displayArtist?.takeIf { it.isNotBlank() } ?: album.artist,
        year = album.year,
    )

    class ArtistEntry(val artist: Artist) : LibraryEntry(
        source = PlaybackSourceKey(PlaybackSourceType.Artist, artist.id),
        name = artist.name,
        creator = artist.name,
    )

    class PlaylistEntry(val playlist: Playlist) : LibraryEntry(
        source = PlaybackSourceKey(PlaybackSourceType.Playlist, playlist.id),
        name = playlist.name,
        created = playlist.created,
        creator = playlist.owner,
    )

    val key: String get() = "${source.type.name}:${source.id}"
}

internal fun KaoriUiState.sortedLibraryEntries(): List<LibraryEntry> {
    val sections = librarySection.contentSections
    val entries = buildList {
        if (LibrarySection.Albums in sections) libraryAlbums.mapTo(this) { LibraryEntry.AlbumEntry(it) }
        if (LibrarySection.Artists in sections) libraryArtists.mapTo(this) { LibraryEntry.ArtistEntry(it) }
        if (LibrarySection.Playlists in sections) libraryPlaylists.mapTo(this) { LibraryEntry.PlaylistEntry(it) }
    }
    val alphabetical = compareBy<LibraryEntry> { it.name.lowercase() }
        .thenBy { it.source.type }
        .thenBy { it.source.id }
    val order = when (librarySort) {
        LibrarySort.RecentPlayed ->
            compareByDescending<LibraryEntry> { lastPlayedLibrarySources[it.source] ?: Long.MIN_VALUE }.then(alphabetical)
        LibrarySort.RecentlyAdded -> compareByDescending<LibraryEntry> { it.created.orEmpty() }.then(alphabetical)
        LibrarySort.Alphabetical -> alphabetical
        LibrarySort.Creator -> compareBy<LibraryEntry> { it.creator?.lowercase() ?: it.name.lowercase() }.then(alphabetical)
        LibrarySort.Year -> compareByDescending<LibraryEntry> { it.year ?: Int.MIN_VALUE }.then(alphabetical)
    }
    return entries.sortedWith(order)
}
