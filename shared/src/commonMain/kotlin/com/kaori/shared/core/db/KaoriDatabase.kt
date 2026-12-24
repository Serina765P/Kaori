package com.kaori.shared.core.db

import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.ReplayGainInfo
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.KaoriJson
import com.kaori.shared.core.playback.PlaybackSourceKey
import com.kaori.shared.core.playback.currentEpochMillis
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

expect fun createPlatformKaoriDatabase(): KaoriDatabase?

data class CatalogSnapshot(
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val genres: List<Genre> = emptyList(),
) {
    val isEmpty: Boolean
        get() = albums.isEmpty() && artists.isEmpty() && playlists.isEmpty() && genres.isEmpty()
}

@Serializable
data class CreditEntry(
    val personName: String,
    val role: String,
)

@Serializable
data class IndexedTrackRecord(
    val id: String,
    val albumId: String? = null,
    val title: String = "",
    val outerArtist: String = "",
    val json: String = "",
    val credits: List<CreditEntry> = emptyList(),
    val indexedAtMillis: Long = 0L,
)

data class CreditHitRecord(
    val trackId: String,
    val albumId: String? = null,
    val title: String,
    val outerArtist: String,
    val json: String,
    val matchedRoles: Set<String> = emptySet(),
    val matchedPersons: Set<String> = emptySet(),
)

data class DbIndexStats(
    val trackCount: Int = 0,
    val personCount: Int = 0,
    val indexedAlbumIds: Set<String> = emptySet(),
)

@Serializable
data class SearchHistoryEntry(
    val query: String,
    val itemType: String = TYPE_QUERY,
    val itemId: String = "",
    val subtitle: String = "",
    val coverArtId: String? = null,
    val timestampMillis: Long = 0L,
) {
    companion object {
        const val TYPE_QUERY = "query"
        const val TYPE_TRACK = "track"
        const val TYPE_ALBUM = "album"
        const val TYPE_ARTIST = "artist"
        const val TYPE_PERSON = "person"
    }
}

data class PlayHistoryRecord(
    val id: Long,
    val serverId: String,
    val trackId: String,
    val albumId: String?,
    val trackJson: String,
    val playedAtMillis: Long,
)

interface KaoriDatabase {
    fun saveCatalog(
        serverId: String,
        albums: List<Album>,
        artists: List<Artist>,
        playlists: List<Playlist>,
        genres: List<Genre>,
        updatedAtMillis: Long = currentEpochMillis(),
    )

    fun loadCatalog(
        serverId: String,
        coverUrlBuilder: (String?, Int?) -> String? = { _, _ -> null },
    ): CatalogSnapshot

    fun clearCatalog(serverId: String)

    fun upsertTracks(serverId: String, tracks: List<IndexedTrackRecord>)

    fun markAlbumsIndexed(serverId: String, albumIds: Collection<String>)

    fun clearIndexedAlbums(serverId: String)

    fun searchCredits(serverId: String, query: String, limit: Int = 80): List<CreditHitRecord>

    fun findByPerson(serverId: String, name: String, role: String? = null): List<CreditHitRecord>

    fun listTracks(serverId: String, limit: Int = 2000): List<IndexedTrackRecord> = emptyList()

    fun indexStats(serverId: String): DbIndexStats

    fun clearTracks(serverId: String)

    fun recordSearchHistory(serverId: String, entry: SearchHistoryEntry)

    fun getSearchHistory(serverId: String, limit: Int = 20): List<SearchHistoryEntry>

    fun deleteSearchHistory(serverId: String, entry: SearchHistoryEntry)

    fun clearSearchHistory(serverId: String)

    fun recordPlayHistory(
        serverId: String,
        trackJson: String,
        trackId: String,
        albumId: String?,
        playedAtMillis: Long,
    )

    fun getRecentPlayed(serverId: String, limit: Int = 40): List<PlayHistoryRecord>

    fun getLastPlayedAlbumIds(serverId: String): Map<String, Long>

    fun recordLibraryPlayback(serverId: String, source: PlaybackSourceKey, playedAtMillis: Long)

    fun getLastPlayedLibrarySources(serverId: String): Map<PlaybackSourceKey, Long>

    fun getMeta(key: String): String?

    fun setMeta(key: String, value: String)

    fun close() {}

    companion object {
        const val ROLE_IDOL = "idol"
        const val ROLE_PERFORMER = "performer"
        const val ROLE_COMPOSER = "composer"
        const val ROLE_LYRICIST = "lyricist"
        const val ROLE_ARRANGER = "arranger"
        const val ROLE_OTHER = "other"
        const val MAX_SEARCH_HISTORY_PER_SERVER = 50
        const val MAX_PLAY_HISTORY_PER_SERVER = 500
    }
}

object KaoriDatabaseSchema {
    const val DB_FILE_NAME = "kaori.db"
    const val SCHEMA_VERSION = 2

    val RECORD_LIBRARY_PLAYBACK = """
        INSERT OR REPLACE INTO library_play_history (server_id, source_type, source_id, played_at_ms)
        VALUES (?1, ?2, ?3, MAX(?4, COALESCE((
            SELECT played_at_ms FROM library_play_history
            WHERE server_id = ?1 AND source_type = ?2 AND source_id = ?3
        ), ?4)))
    """.trimIndent()

    val GET_LIBRARY_PLAYBACK = """
        SELECT source_type, source_id, played_at_ms FROM library_play_history WHERE server_id = ?
    """.trimIndent()

    val ALL_CREATE_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS catalog_albums (
            server_id TEXT NOT NULL,
            id TEXT NOT NULL,
            json TEXT NOT NULL,
            sort_name TEXT NOT NULL,
            artist TEXT NOT NULL,
            year INTEGER,
            updated_at INTEGER NOT NULL,
            PRIMARY KEY (server_id, id)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_catalog_albums_sort ON catalog_albums(server_id, sort_name)",
        "CREATE INDEX IF NOT EXISTS idx_catalog_albums_artist ON catalog_albums(server_id, artist)",
        "CREATE INDEX IF NOT EXISTS idx_catalog_albums_year ON catalog_albums(server_id, year)",
        """
        CREATE TABLE IF NOT EXISTS catalog_artists (
            server_id TEXT NOT NULL,
            id TEXT NOT NULL,
            name TEXT NOT NULL,
            json TEXT NOT NULL,
            PRIMARY KEY (server_id, id)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_catalog_artists_name ON catalog_artists(server_id, name)",
        """
        CREATE TABLE IF NOT EXISTS catalog_playlists (
            server_id TEXT NOT NULL,
            id TEXT NOT NULL,
            name TEXT NOT NULL,
            json TEXT NOT NULL,
            changed TEXT,
            readonly INTEGER NOT NULL DEFAULT 0,
            PRIMARY KEY (server_id, id)
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS catalog_genres (
            server_id TEXT NOT NULL,
            name TEXT NOT NULL,
            song_count INTEGER NOT NULL DEFAULT 0,
            album_count INTEGER NOT NULL DEFAULT 0,
            PRIMARY KEY (server_id, name)
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS tracks (
            server_id TEXT NOT NULL,
            id TEXT NOT NULL,
            album_id TEXT,
            title TEXT NOT NULL,
            outer_artist TEXT NOT NULL,
            json TEXT NOT NULL,
            indexed_at INTEGER NOT NULL,
            PRIMARY KEY (server_id, id)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_tracks_album ON tracks(server_id, album_id)",
        "CREATE INDEX IF NOT EXISTS idx_tracks_title ON tracks(server_id, title)",
        """
        CREATE TABLE IF NOT EXISTS track_credits (
            server_id TEXT NOT NULL,
            track_id TEXT NOT NULL,
            person_name TEXT NOT NULL,
            person_lower TEXT NOT NULL,
            role TEXT NOT NULL,
            PRIMARY KEY (server_id, track_id, person_name, role)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_track_credits_person ON track_credits(server_id, person_lower)",
        "CREATE INDEX IF NOT EXISTS idx_track_credits_role ON track_credits(server_id, role)",
        """
        CREATE TABLE IF NOT EXISTS indexed_albums (
            server_id TEXT NOT NULL,
            album_id TEXT NOT NULL,
            PRIMARY KEY (server_id, album_id)
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS search_history (
            server_id TEXT NOT NULL,
            query TEXT NOT NULL,
            item_type TEXT NOT NULL,
            item_id TEXT NOT NULL,
            subtitle TEXT NOT NULL DEFAULT '',
            cover_art_id TEXT,
            timestamp_ms INTEGER NOT NULL,
            PRIMARY KEY (server_id, query, item_type, item_id)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_search_history_ts ON search_history(server_id, timestamp_ms DESC)",
        """
        CREATE TABLE IF NOT EXISTS play_history (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            server_id TEXT NOT NULL,
            track_id TEXT NOT NULL,
            album_id TEXT,
            track_json TEXT NOT NULL,
            played_at_ms INTEGER NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_play_history_time ON play_history(server_id, played_at_ms DESC)",
        """
        CREATE TABLE IF NOT EXISTS library_play_history (
            server_id TEXT NOT NULL,
            source_type TEXT NOT NULL,
            source_id TEXT NOT NULL,
            played_at_ms INTEGER NOT NULL,
            PRIMARY KEY (server_id, source_type, source_id)
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS meta (
            key TEXT PRIMARY KEY,
            value TEXT NOT NULL
        )
        """.trimIndent(),
    )
}

@Serializable
private data class DbAlbumDto(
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
    fun toDomain(coverUrlBuilder: (String?, Int?) -> String?): Album = Album(
        id = id,
        name = name,
        artist = artist,
        artistId = artistId,
        coverArtId = coverArtId,
        artworkUrl = coverUrlBuilder(coverArtId, 400),
        highResArtworkUrl = coverUrlBuilder(coverArtId, 1000),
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
private data class DbArtistDto(
    val id: String,
    val name: String = "",
    val albumCount: Int = 0,
    val coverArtId: String? = null,
    val starred: Boolean = false,
) {
    fun toDomain(coverUrlBuilder: (String?, Int?) -> String?): Artist = Artist(
        id = id,
        name = name,
        albumCount = albumCount,
        coverArtId = coverArtId,
        artworkUrl = coverUrlBuilder(coverArtId, 400),
        starred = starred,
    )
}

@Serializable
private data class DbPlaylistDto(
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
    fun toDomain(coverUrlBuilder: (String?, Int?) -> String?): Playlist = Playlist(
        id = id,
        name = name,
        comment = comment,
        owner = owner,
        songCount = songCount,
        durationSeconds = durationSeconds,
        isPublic = isPublic,
        coverArtId = coverArtId,
        artworkUrl = coverUrlBuilder(coverArtId, 400),
        changed = changed,
        created = created,
        readonly = readonly,
    )
}

@Serializable
private data class DbTrackDto(
    val id: String,
    val title: String = "",
    val artist: String = "",
    val artistId: String? = null,
    val album: String = "",
    val albumId: String? = null,
    val durationSeconds: Int = 0,
    val year: Int? = null,
    val genre: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val coverArtId: String? = null,
    val suffix: String? = null,
    val bitRate: Int? = null,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
    val sizeBytes: Long? = null,
    val starred: Boolean = false,
    val contentType: String? = null,
    val displayArtist: String? = null,
    val artists: List<ArtistRef> = emptyList(),
    val albumArtists: List<ArtistRef> = emptyList(),
    val contributors: List<Contributor> = emptyList(),
    val displayComposer: String? = null,
    val replayGain: ReplayGainInfo? = null,
) {
    fun toDomain(coverUrlBuilder: (String?, Int?) -> String?): Track {
        val coverId = coverArtId?.takeIf { it.isNotBlank() }
        return Track(
            id = id,
            title = title,
            artist = artist,
            artistId = artistId,
            album = album,
            albumId = albumId,
            durationSeconds = durationSeconds,
            year = year,
            genre = genre,
            trackNumber = trackNumber,
            discNumber = discNumber,
            coverArtId = coverArtId,
            artworkUrl = coverId?.let { coverUrlBuilder(it, 200) },
            highResArtworkUrl = coverId?.let { coverUrlBuilder(it, 1000) },
            suffix = suffix,
            bitRate = bitRate,
            sampleRate = sampleRate,
            bitDepth = bitDepth,
            channels = channels,
            sizeBytes = sizeBytes,
            starred = starred,
            contentType = contentType,
            displayArtist = displayArtist,
            artists = artists,
            albumArtists = albumArtists,
            contributors = contributors,
            displayComposer = displayComposer,
            replayGain = replayGain,
        )
    }
}

private val FORBIDDEN_URL_KEYS: Set<String> = setOf("artworkUrl", "highResArtworkUrl")

internal fun encodeSanitizedAlbumJson(album: Album): String = KaoriJson.encodeToString(
    DbAlbumDto(
        id = album.id,
        name = album.name,
        artist = album.artist,
        artistId = album.artistId,
        coverArtId = album.coverArtId,
        songCount = album.songCount,
        durationSeconds = album.durationSeconds,
        year = album.year,
        genre = album.genre,
        starred = album.starred,
        playCount = album.playCount,
        created = album.created,
        artists = album.artists,
        displayArtist = album.displayArtist,
    ),
)

internal fun decodeSanitizedAlbumJson(
    json: String,
    coverUrlBuilder: (String?, Int?) -> String?,
): Album? = runCatching {
    KaoriJson.decodeFromString<DbAlbumDto>(json).toDomain(coverUrlBuilder)
}.getOrNull()

internal fun encodeSanitizedArtistJson(artist: Artist): String = KaoriJson.encodeToString(
    DbArtistDto(
        id = artist.id,
        name = artist.name,
        albumCount = artist.albumCount,
        coverArtId = artist.coverArtId,
        starred = artist.starred,
    ),
)

internal fun decodeSanitizedArtistJson(
    json: String,
    coverUrlBuilder: (String?, Int?) -> String?,
): Artist? = runCatching {
    KaoriJson.decodeFromString<DbArtistDto>(json).toDomain(coverUrlBuilder)
}.getOrNull()

internal fun encodeSanitizedPlaylistJson(playlist: Playlist): String = KaoriJson.encodeToString(
    DbPlaylistDto(
        id = playlist.id,
        name = playlist.name,
        comment = playlist.comment,
        owner = playlist.owner,
        songCount = playlist.songCount,
        durationSeconds = playlist.durationSeconds,
        isPublic = playlist.isPublic,
        coverArtId = playlist.coverArtId,
        changed = playlist.changed,
        created = playlist.created,
        readonly = playlist.readonly,
    ),
)

internal fun decodeSanitizedPlaylistJson(
    json: String,
    coverUrlBuilder: (String?, Int?) -> String?,
): Playlist? = runCatching {
    KaoriJson.decodeFromString<DbPlaylistDto>(json).toDomain(coverUrlBuilder)
}.getOrNull()

fun encodeSanitizedTrackJson(track: Track): String = KaoriJson.encodeToString(
    DbTrackDto(
        id = track.id,
        title = track.title,
        artist = track.artist,
        artistId = track.artistId,
        album = track.album,
        albumId = track.albumId,
        durationSeconds = track.durationSeconds,
        year = track.year,
        genre = track.genre,
        trackNumber = track.trackNumber,
        discNumber = track.discNumber,
        coverArtId = track.coverArtId,
        suffix = track.suffix,
        bitRate = track.bitRate,
        sampleRate = track.sampleRate,
        bitDepth = track.bitDepth,
        channels = track.channels,
        sizeBytes = track.sizeBytes,
        starred = track.starred,
        contentType = track.contentType,
        displayArtist = track.displayArtist,
        artists = track.artists,
        albumArtists = track.albumArtists,
        contributors = track.contributors,
        displayComposer = track.displayComposer,
        replayGain = track.replayGain,
    ),
)

fun decodeSanitizedTrackJson(
    json: String,
    coverUrlBuilder: (String?, Int?) -> String? = { _, _ -> null },
): Track? = runCatching {
    KaoriJson.decodeFromString<DbTrackDto>(json).toDomain(coverUrlBuilder)
}.getOrNull()

fun Track.toIndexedTrackRecord(indexedAtMillis: Long = currentEpochMillis()): IndexedTrackRecord {
    val groups = creditGroups()
    val entries = buildList {
        groups.idols.forEach { add(CreditEntry(it.name, KaoriDatabase.ROLE_IDOL)) }
        groups.performers.forEach { add(CreditEntry(it.name, KaoriDatabase.ROLE_PERFORMER)) }
        groups.composers.forEach { add(CreditEntry(it.name, KaoriDatabase.ROLE_COMPOSER)) }
        groups.lyricists.forEach { add(CreditEntry(it.name, KaoriDatabase.ROLE_LYRICIST)) }
        groups.arrangers.forEach { add(CreditEntry(it.name, KaoriDatabase.ROLE_ARRANGER)) }
        groups.others.forEach { add(CreditEntry(it.name, KaoriDatabase.ROLE_OTHER)) }
    }
    return IndexedTrackRecord(
        id = id,
        albumId = albumId,
        title = title,
        outerArtist = outerArtist,
        json = encodeSanitizedTrackJson(this),
        credits = normalizeCreditEntries(entries),
        indexedAtMillis = indexedAtMillis,
    )
}

internal fun sanitizeTrackJson(rawJson: String): String {
    if (rawJson.isBlank()) return rawJson
    val element = runCatching { KaoriJson.parseToJsonElement(rawJson) }.getOrNull() ?: return rawJson
    val stripped = stripArtworkUrlFields(element)
    return KaoriJson.encodeToString(JsonElement.serializer(), stripped)
}

private fun stripArtworkUrlFields(element: JsonElement): JsonElement = when (element) {
    is JsonObject -> JsonObject(
        buildMap(element.size) {
            element.forEach { (key, value) ->
                if (key !in FORBIDDEN_URL_KEYS) {
                    put(key, stripArtworkUrlFields(value))
                }
            }
        },
    )
    is JsonArray -> JsonArray(element.map(::stripArtworkUrlFields))
    else -> element
}

internal fun normalizeCreditEntries(entries: List<CreditEntry>): List<CreditEntry> {
    val seen = LinkedHashSet<Pair<String, String>>()
    val result = ArrayList<CreditEntry>(entries.size)
    entries.forEach { entry ->
        val name = entry.personName.trim()
        val role = entry.role.trim().lowercase()
        if (name.isEmpty() || role.isEmpty()) return@forEach
        if (seen.add(name to role)) {
            result += CreditEntry(personName = name, role = role)
        }
    }
    return result
}

internal fun resolveDbRoleFilter(role: String?): Set<String>? {
    val normalized = role?.trim()?.lowercase().orEmpty()
    if (normalized.isEmpty()) return null
    return when (normalized) {
        "idol", "idols", "artist", "artists" -> setOf(KaoriDatabase.ROLE_IDOL)
        "performer", "performers", "voice", "voiceactor", "voice_actor" -> setOf(KaoriDatabase.ROLE_PERFORMER)
        "composer", "composers" -> setOf(KaoriDatabase.ROLE_COMPOSER)
        "lyricist", "lyricists", "lyric" -> setOf(KaoriDatabase.ROLE_LYRICIST)
        "arranger", "arrangers" -> setOf(KaoriDatabase.ROLE_ARRANGER)
        "other", "others" -> setOf(KaoriDatabase.ROLE_OTHER)
        else -> setOf(normalized)
    }
}

internal fun escapeSqlLikePattern(raw: String): String = buildString(raw.length + 4) {
    raw.forEach { ch ->
        when (ch) {
            '\\', '%', '_' -> {
                append('\\')
                append(ch)
            }
            else -> append(ch)
        }
    }
}

internal const val SQL_VARIABLE_CHUNK_SIZE = 500

internal val searchIndexedTracksSql = """
    SELECT t.id, t.album_id, t.title, t.outer_artist, t.json
    FROM tracks t
    WHERE t.server_id = ?
      AND (
          LOWER(t.title) LIKE ? ESCAPE '\'
          OR LOWER(t.outer_artist) LIKE ? ESCAPE '\'
          OR t.id IN (
              SELECT c.track_id FROM track_credits c
              WHERE c.server_id = ? AND c.person_lower LIKE ? ESCAPE '\'
          )
      )
    ORDER BY t.title COLLATE NOCASE ASC, t.id ASC
    LIMIT ?
""".trimIndent()
