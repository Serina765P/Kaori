package com.kaori.shared.core.index

import com.kaori.shared.core.data.KaoriSettingsStorage
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.network.KaoriJson
import com.kaori.shared.core.util.synchronizedBlock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

expect fun createLibraryCatalogStorage(): KaoriSettingsStorage

data class LibraryCatalog(
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val genres: List<Genre> = emptyList(),
) {
    val isEmpty: Boolean
        get() = albums.isEmpty() && artists.isEmpty() && playlists.isEmpty() && genres.isEmpty()
}

class LibraryCatalogStore(
    private val storage: KaoriSettingsStorage = createLibraryCatalogStorage(),
) {
    private val lock = Any()
    private var loaded = false
    private val servers = LinkedHashMap<String, PersistedServerCatalog>()

    fun load(
        serverId: String,
        coverUrl: (String?, Int?) -> String?,
    ): LibraryCatalog? {
        if (serverId.isBlank()) return null
        return synchronizedBlock(lock) {
            ensureLoadedLocked()
            val persisted = servers[serverId] ?: return@synchronizedBlock null
            LibraryCatalog(
                albums = persisted.albums.map { it.toDomain(coverUrl) },
                artists = persisted.artists.map { it.toDomain(coverUrl) },
                playlists = persisted.playlists.map { it.toDomain(coverUrl) },
                genres = persisted.genres.map { it.toDomain() },
            ).takeUnless { it.isEmpty }
        }
    }

    fun saveAlbums(serverId: String, albums: List<Album>) {
        update(serverId) { current ->
            current.copy(albums = albums.map { it.toPersisted() })
        }
    }

    fun saveArtists(serverId: String, artists: List<Artist>) {
        update(serverId) { current ->
            current.copy(artists = artists.map { it.toPersisted() })
        }
    }

    fun savePlaylists(serverId: String, playlists: List<Playlist>) {
        update(serverId) { current ->
            current.copy(playlists = playlists.map { it.toPersisted() })
        }
    }

    fun saveGenres(serverId: String, genres: List<Genre>) {
        update(serverId) { current ->
            current.copy(genres = genres.map { it.toPersisted() })
        }
    }

    private fun update(
        serverId: String,
        transform: (PersistedServerCatalog) -> PersistedServerCatalog,
    ) {
        if (serverId.isBlank()) return
        synchronizedBlock(lock) {
            ensureLoadedLocked()
            val current = servers[serverId] ?: PersistedServerCatalog()
            val updated = transform(current)
            if (updated == current) return@synchronizedBlock
            servers[serverId] = updated
            persistLocked()
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        val raw = storage.read()?.takeIf { it.isNotBlank() } ?: return
        val snapshot = runCatching {
            KaoriJson.decodeFromString<LibraryCatalogFile>(raw)
        }.getOrNull() ?: return
        servers.putAll(snapshot.servers)
    }

    private fun persistLocked() {
        val file = LibraryCatalogFile(servers = servers.toMap())
        runCatching { storage.write(KaoriJson.encodeToString(file)) }
    }
}

@Serializable
private data class LibraryCatalogFile(
    val version: Int = 1,
    val servers: Map<String, PersistedServerCatalog> = emptyMap(),
)

@Serializable
private data class PersistedServerCatalog(
    val albums: List<PersistedAlbum> = emptyList(),
    val artists: List<PersistedArtist> = emptyList(),
    val playlists: List<PersistedPlaylist> = emptyList(),
    val genres: List<PersistedGenre> = emptyList(),
)

@Serializable
private data class PersistedAlbum(
    val id: String,
    val name: String = "",
    val artist: String = "",
    val artistId: String? = null,
    val coverArtId: String? = null,
    val songCount: Int = 0,
    val durationSeconds: Int = 0,
    val year: Int? = null,
    val genre: String? = null,
    val starred: Boolean = false,
    val playCount: Long? = null,
    val created: String? = null,
    val artists: List<ArtistRef> = emptyList(),
    val displayArtist: String? = null,
) {
    fun toDomain(coverUrl: (String?, Int?) -> String?): Album = Album(
        id = id,
        name = name,
        artist = artist,
        artistId = artistId,
        coverArtId = coverArtId,
        artworkUrl = coverUrl(coverArtId, 400),
        highResArtworkUrl = coverUrl(coverArtId, 1000),
        songCount = songCount,
        durationSeconds = durationSeconds,
        year = year,
        genre = genre,
        starred = starred,
        playCount = playCount,
        created = created,
        artists = artists,
        displayArtist = displayArtist,
    )
}

@Serializable
private data class PersistedArtist(
    val id: String,
    val name: String = "",
    val albumCount: Int = 0,
    val coverArtId: String? = null,
    val starred: Boolean = false,
) {
    fun toDomain(coverUrl: (String?, Int?) -> String?): Artist = Artist(
        id = id,
        name = name,
        albumCount = albumCount,
        coverArtId = coverArtId,
        artworkUrl = coverUrl(coverArtId, 400),
        starred = starred,
    )
}

@Serializable
private data class PersistedPlaylist(
    val id: String,
    val name: String = "",
    val comment: String? = null,
    val owner: String? = null,
    val songCount: Int = 0,
    val durationSeconds: Int = 0,
    val isPublic: Boolean = false,
    val coverArtId: String? = null,
    val changed: String? = null,
    val created: String? = null,
    val readonly: Boolean = false,
) {
    fun toDomain(coverUrl: (String?, Int?) -> String?): Playlist = Playlist(
        id = id,
        name = name,
        comment = comment,
        owner = owner,
        songCount = songCount,
        durationSeconds = durationSeconds,
        isPublic = isPublic,
        coverArtId = coverArtId,
        artworkUrl = coverUrl(coverArtId, 400),
        changed = changed,
        created = created,
        readonly = readonly,
    )
}

@Serializable
private data class PersistedGenre(
    val name: String = "",
    val songCount: Int = 0,
    val albumCount: Int = 0,
) {
    fun toDomain(): Genre = Genre(
        name = name,
        songCount = songCount,
        albumCount = albumCount,
    )
}

private fun Album.toPersisted(): PersistedAlbum = PersistedAlbum(
    id = id,
    name = name,
    artist = artist,
    artistId = artistId,
    coverArtId = coverArtId,
    songCount = songCount,
    durationSeconds = durationSeconds,
    year = year,
    genre = genre,
    starred = starred,
    playCount = playCount,
    created = created,
    artists = artists,
    displayArtist = displayArtist,
)

private fun Artist.toPersisted(): PersistedArtist = PersistedArtist(
    id = id,
    name = name,
    albumCount = albumCount,
    coverArtId = coverArtId,
    starred = starred,
)

private fun Playlist.toPersisted(): PersistedPlaylist = PersistedPlaylist(
    id = id,
    name = name,
    comment = comment,
    owner = owner,
    songCount = songCount,
    durationSeconds = durationSeconds,
    isPublic = isPublic,
    coverArtId = coverArtId,
    changed = changed,
    created = created,
    readonly = readonly,
)

private fun Genre.toPersisted(): PersistedGenre = PersistedGenre(
    name = name,
    songCount = songCount,
    albumCount = albumCount,
)
