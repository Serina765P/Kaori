package com.kaori.shared.core.db

import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.playback.PlaybackSourceKey
import com.kaori.shared.core.playback.PlaybackSourceType
import com.kaori.shared.core.playback.currentEpochMillis
import com.kaori.shared.core.util.synchronizedBlock

class InMemoryKaoriDatabase : KaoriDatabase {
    private val lock = Any()
    private val albumsByServer = LinkedHashMap<String, LinkedHashMap<String, StoredAlbum>>()
    private val artistsByServer = LinkedHashMap<String, LinkedHashMap<String, StoredArtist>>()
    private val playlistsByServer = LinkedHashMap<String, LinkedHashMap<String, StoredPlaylist>>()
    private val genresByServer = LinkedHashMap<String, LinkedHashMap<String, Genre>>()
    private val tracksByServer = LinkedHashMap<String, LinkedHashMap<String, StoredTrack>>()
    private val creditsByServer = LinkedHashMap<String, LinkedHashMap<String, List<StoredCredit>>>()
    private val indexedAlbumsByServer = LinkedHashMap<String, LinkedHashSet<String>>()
    private val searchHistoryByServer = LinkedHashMap<String, LinkedHashMap<SearchHistoryKey, StoredSearchHistory>>()
    private val playHistoryByServer = LinkedHashMap<String, MutableList<PlayHistoryRecord>>()
    private val libraryPlayHistoryByServer = mutableMapOf<String, MutableMap<PlaybackSourceKey, Long>>()
    private val meta = LinkedHashMap<String, String>()
    private var nextSearchRowId = 1L
    private var nextPlayHistoryId = 1L

    override fun saveCatalog(
        serverId: String,
        albums: List<Album>,
        artists: List<Artist>,
        playlists: List<Playlist>,
        genres: List<Genre>,
        updatedAtMillis: Long,
    ) {
        if (serverId.isBlank()) return
        synchronizedBlock(lock) {
            val albumMap = LinkedHashMap<String, StoredAlbum>(albums.size)
            albums.forEach { album ->
                if (album.id.isBlank()) return@forEach
                albumMap[album.id] = StoredAlbum(
                    id = album.id,
                    sortName = album.name.trim().lowercase(),
                    json = encodeSanitizedAlbumJson(album),
                )
            }
            albumsByServer[serverId] = albumMap

            val artistMap = LinkedHashMap<String, StoredArtist>(artists.size)
            artists.forEach { artist ->
                if (artist.id.isBlank()) return@forEach
                artistMap[artist.id] = StoredArtist(
                    id = artist.id,
                    name = artist.name,
                    json = encodeSanitizedArtistJson(artist),
                )
            }
            artistsByServer[serverId] = artistMap

            val playlistMap = LinkedHashMap<String, StoredPlaylist>(playlists.size)
            playlists.forEach { playlist ->
                if (playlist.id.isBlank()) return@forEach
                playlistMap[playlist.id] = StoredPlaylist(
                    id = playlist.id,
                    name = playlist.name,
                    json = encodeSanitizedPlaylistJson(playlist),
                )
            }
            playlistsByServer[serverId] = playlistMap

            val genreMap = LinkedHashMap<String, Genre>(genres.size)
            genres.forEach { genre ->
                if (genre.name.isBlank()) return@forEach
                genreMap[genre.name] = genre
            }
            genresByServer[serverId] = genreMap
        }
    }

    override fun loadCatalog(
        serverId: String,
        coverUrlBuilder: (String?, Int?) -> String?,
    ): CatalogSnapshot {
        if (serverId.isBlank()) return CatalogSnapshot()
        return synchronizedBlock(lock) {
            val albums = albumsByServer[serverId]
                ?.values
                ?.sortedWith(compareBy({ it.sortName.lowercase() }, { it.id }))
                ?.mapNotNull { decodeSanitizedAlbumJson(it.json, coverUrlBuilder) }
                .orEmpty()
            val artists = artistsByServer[serverId]
                ?.values
                ?.sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
                ?.mapNotNull { decodeSanitizedArtistJson(it.json, coverUrlBuilder) }
                .orEmpty()
            val playlists = playlistsByServer[serverId]
                ?.values
                ?.sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
                ?.mapNotNull { decodeSanitizedPlaylistJson(it.json, coverUrlBuilder) }
                .orEmpty()
            val genres = genresByServer[serverId]
                ?.values
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
            CatalogSnapshot(
                albums = albums,
                artists = artists,
                playlists = playlists,
                genres = genres,
            )
        }
    }

    override fun clearCatalog(serverId: String) {
        if (serverId.isBlank()) return
        synchronizedBlock(lock) {
            albumsByServer.remove(serverId)
            artistsByServer.remove(serverId)
            playlistsByServer.remove(serverId)
            genresByServer.remove(serverId)
        }
    }

    override fun upsertTracks(serverId: String, tracks: List<IndexedTrackRecord>) {
        if (serverId.isBlank() || tracks.isEmpty()) return
        synchronizedBlock(lock) {
            val trackMap = tracksByServer.getOrPut(serverId) { LinkedHashMap() }
            val creditMap = creditsByServer.getOrPut(serverId) { LinkedHashMap() }
            tracks.forEach { track ->
                if (track.id.isBlank()) return@forEach
                val sanitized = sanitizeTrackJson(track.json)
                trackMap[track.id] = StoredTrack(
                    id = track.id,
                    albumId = track.albumId?.takeIf { it.isNotBlank() },
                    title = track.title,
                    outerArtist = track.outerArtist,
                    json = sanitized,
                )
                creditMap[track.id] = normalizeCreditEntries(track.credits).map { entry ->
                    StoredCredit(
                        personName = entry.personName,
                        personLower = entry.personName.lowercase(),
                        role = entry.role,
                    )
                }
            }
        }
    }

    override fun markAlbumsIndexed(serverId: String, albumIds: Collection<String>) {
        if (serverId.isBlank() || albumIds.isEmpty()) return
        synchronizedBlock(lock) {
            val indexed = indexedAlbumsByServer.getOrPut(serverId) { LinkedHashSet() }
            albumIds.forEach { albumId ->
                if (albumId.isNotBlank()) indexed.add(albumId)
            }
        }
    }

    override fun clearIndexedAlbums(serverId: String) {
        if (serverId.isBlank()) return
        synchronizedBlock(lock) {
            indexedAlbumsByServer.remove(serverId)
        }
    }

    override fun searchCredits(serverId: String, query: String, limit: Int): List<CreditHitRecord> {
        val trimmed = query.trim()
        if (serverId.isBlank() || trimmed.isEmpty() || limit <= 0) return emptyList()
        val needle = trimmed.lowercase()
        return synchronizedBlock(lock) {
            val trackMap = tracksByServer[serverId] ?: return@synchronizedBlock emptyList()
            val creditMap = creditsByServer[serverId].orEmpty()
            trackMap.values
                .sortedWith(compareBy({ it.title.lowercase() }, { it.id }))
                .mapNotNull { track ->
                    val matchingCredits = creditMap[track.id].orEmpty()
                        .filter { it.personLower.contains(needle) }
                    val titleOrArtistMatch = track.title.contains(trimmed, ignoreCase = true) ||
                        track.outerArtist.contains(trimmed, ignoreCase = true)
                    if (matchingCredits.isEmpty() && !titleOrArtistMatch) {
                        null
                    } else {
                        CreditHitRecord(
                            trackId = track.id,
                            albumId = track.albumId,
                            title = track.title,
                            outerArtist = track.outerArtist,
                            json = track.json,
                            matchedRoles = matchingCredits.mapTo(LinkedHashSet()) { it.role },
                            matchedPersons = matchingCredits.mapTo(LinkedHashSet()) { it.personName },
                        )
                    }
                }
                .take(limit)
        }
    }

    override fun findByPerson(serverId: String, name: String, role: String?): List<CreditHitRecord> {
        val normalizedName = name.trim().lowercase()
        if (serverId.isBlank() || normalizedName.isEmpty()) return emptyList()
        val roleFilter = resolveDbRoleFilter(role)
        return synchronizedBlock(lock) {
            val trackMap = tracksByServer[serverId] ?: return@synchronizedBlock emptyList()
            val creditMap = creditsByServer[serverId].orEmpty()
            trackMap.values
                .sortedWith(compareBy({ it.title.lowercase() }, { it.id }))
                .mapNotNull { track ->
                    val matchingCredits = creditMap[track.id].orEmpty().filter { credit ->
                        credit.personLower == normalizedName && (roleFilter == null || credit.role in roleFilter)
                    }
                    if (matchingCredits.isEmpty()) {
                        null
                    } else {
                        CreditHitRecord(
                            trackId = track.id,
                            albumId = track.albumId,
                            title = track.title,
                            outerArtist = track.outerArtist,
                            json = track.json,
                            matchedRoles = matchingCredits.mapTo(LinkedHashSet()) { it.role },
                            matchedPersons = matchingCredits.mapTo(LinkedHashSet()) { it.personName },
                        )
                    }
                }
        }
    }

    override fun listTracks(serverId: String, limit: Int): List<IndexedTrackRecord> {
        if (serverId.isBlank() || limit <= 0) return emptyList()
        return synchronizedBlock(lock) {
            tracksByServer[serverId]
                ?.values
                ?.take(limit)
                ?.map { track ->
                    IndexedTrackRecord(
                        id = track.id,
                        albumId = track.albumId,
                        title = track.title,
                        outerArtist = track.outerArtist,
                        json = track.json,
                    )
                }
                .orEmpty()
        }
    }

    override fun indexStats(serverId: String): DbIndexStats {
        if (serverId.isBlank()) return DbIndexStats()
        return synchronizedBlock(lock) {
            val trackCount = tracksByServer[serverId]?.size ?: 0
            val persons = HashSet<String>()
            creditsByServer[serverId]?.values?.forEach { credits ->
                credits.forEach { persons.add(it.personLower) }
            }
            val indexedAlbumIds = indexedAlbumsByServer[serverId]?.toSet().orEmpty()
            DbIndexStats(
                trackCount = trackCount,
                personCount = persons.size,
                indexedAlbumIds = indexedAlbumIds,
            )
        }
    }

    override fun clearTracks(serverId: String) {
        if (serverId.isBlank()) return
        synchronizedBlock(lock) {
            tracksByServer.remove(serverId)
            creditsByServer.remove(serverId)
            indexedAlbumsByServer.remove(serverId)
        }
    }

    override fun recordSearchHistory(serverId: String, entry: SearchHistoryEntry) {
        val query = entry.query.trim()
        if (serverId.isBlank() || query.isEmpty()) return
        val normalized = entry.copy(
            query = query,
            itemType = entry.itemType.trim().ifEmpty { SearchHistoryEntry.TYPE_QUERY },
            itemId = entry.itemId.trim(),
            subtitle = entry.subtitle.trim(),
            coverArtId = entry.coverArtId?.takeIf { it.isNotBlank() },
            timestampMillis = entry.timestampMillis.takeIf { it > 0L } ?: currentEpochMillis(),
        )
        val key = SearchHistoryKey(normalized.query, normalized.itemType, normalized.itemId)
        synchronizedBlock(lock) {
            val map = searchHistoryByServer.getOrPut(serverId) { LinkedHashMap() }
            map[key] = StoredSearchHistory(normalized, nextSearchRowId++)
            if (map.size > KaoriDatabase.MAX_SEARCH_HISTORY_PER_SERVER) {
                val keepKeys = map.entries
                    .sortedWith(
                        compareByDescending<Map.Entry<SearchHistoryKey, StoredSearchHistory>> {
                            it.value.entry.timestampMillis
                        }.thenByDescending { it.value.rowId },
                    )
                    .take(KaoriDatabase.MAX_SEARCH_HISTORY_PER_SERVER)
                    .mapTo(HashSet()) { it.key }
                map.keys.retainAll(keepKeys)
            }
        }
    }

    override fun getSearchHistory(serverId: String, limit: Int): List<SearchHistoryEntry> {
        if (serverId.isBlank() || limit <= 0) return emptyList()
        return synchronizedBlock(lock) {
            searchHistoryByServer[serverId]
                ?.values
                ?.sortedWith(
                    compareByDescending<StoredSearchHistory> { it.entry.timestampMillis }
                        .thenByDescending { it.rowId },
                )
                ?.take(limit)
                ?.map { it.entry }
                .orEmpty()
        }
    }

    override fun deleteSearchHistory(serverId: String, entry: SearchHistoryEntry) {
        if (serverId.isBlank()) return
        val key = SearchHistoryKey(
            query = entry.query.trim(),
            itemType = entry.itemType.trim().ifEmpty { SearchHistoryEntry.TYPE_QUERY },
            itemId = entry.itemId.trim(),
        )
        synchronizedBlock(lock) {
            searchHistoryByServer[serverId]?.remove(key)
        }
    }

    override fun clearSearchHistory(serverId: String) {
        if (serverId.isBlank()) return
        synchronizedBlock(lock) {
            searchHistoryByServer.remove(serverId)
        }
    }

    override fun recordPlayHistory(
        serverId: String,
        trackJson: String,
        trackId: String,
        albumId: String?,
        playedAtMillis: Long,
    ) {
        if (serverId.isBlank() || trackId.isBlank()) return
        val sanitizedJson = sanitizeTrackJson(trackJson)
        val normalizedAlbumId = albumId?.takeIf { it.isNotBlank() }
        synchronizedBlock(lock) {
            val list = playHistoryByServer.getOrPut(serverId) { ArrayList() }
            list += PlayHistoryRecord(
                id = nextPlayHistoryId++,
                serverId = serverId,
                trackId = trackId,
                albumId = normalizedAlbumId,
                trackJson = sanitizedJson,
                playedAtMillis = playedAtMillis,
            )
            if (list.size > KaoriDatabase.MAX_PLAY_HISTORY_PER_SERVER) {
                val sorted = list.sortedWith(
                    compareByDescending<PlayHistoryRecord> { it.playedAtMillis }
                        .thenByDescending { it.id },
                ).take(KaoriDatabase.MAX_PLAY_HISTORY_PER_SERVER)
                list.clear()
                list.addAll(sorted)
            }
        }
    }

    override fun getRecentPlayed(serverId: String, limit: Int): List<PlayHistoryRecord> {
        if (serverId.isBlank() || limit <= 0) return emptyList()
        return synchronizedBlock(lock) {
            playHistoryByServer[serverId]
                ?.sortedWith(
                    compareByDescending<PlayHistoryRecord> { it.playedAtMillis }
                        .thenByDescending { it.id },
                )
                ?.take(limit)
                .orEmpty()
        }
    }

    override fun getLastPlayedAlbumIds(serverId: String): Map<String, Long> {
        if (serverId.isBlank()) return emptyMap()
        return synchronizedBlock(lock) {
            val maxByAlbum = HashMap<String, Long>()
            playHistoryByServer[serverId]?.forEach { record ->
                val albumId = record.albumId ?: return@forEach
                val previous = maxByAlbum[albumId]
                if (previous == null || record.playedAtMillis > previous) {
                    maxByAlbum[albumId] = record.playedAtMillis
                }
            }
            maxByAlbum.entries
                .sortedByDescending { it.value }
                .associateTo(LinkedHashMap()) { it.key to it.value }
        }
    }

    override fun recordLibraryPlayback(serverId: String, source: PlaybackSourceKey, playedAtMillis: Long) {
        if (serverId.isBlank() || source.id.isBlank() || source.type == PlaybackSourceType.Search) return
        synchronizedBlock(lock) {
            val history = libraryPlayHistoryByServer.getOrPut(serverId) { mutableMapOf() }
            history[source] = maxOf(history[source] ?: playedAtMillis, playedAtMillis)
        }
    }

    override fun getLastPlayedLibrarySources(serverId: String): Map<PlaybackSourceKey, Long> =
        synchronizedBlock(lock) { libraryPlayHistoryByServer[serverId]?.toMap().orEmpty() }

    override fun getMeta(key: String): String? {
        if (key.isBlank()) return null
        return synchronizedBlock(lock) { meta[key] }
    }

    override fun setMeta(key: String, value: String) {
        if (key.isBlank()) return
        synchronizedBlock(lock) { meta[key] = value }
    }

    private data class StoredAlbum(
        val id: String,
        val sortName: String,
        val json: String,
    )

    private data class StoredArtist(
        val id: String,
        val name: String,
        val json: String,
    )

    private data class StoredPlaylist(
        val id: String,
        val name: String,
        val json: String,
    )

    private data class StoredTrack(
        val id: String,
        val albumId: String?,
        val title: String,
        val outerArtist: String,
        val json: String,
    )

    private data class StoredCredit(
        val personName: String,
        val personLower: String,
        val role: String,
    )

    private data class SearchHistoryKey(
        val query: String,
        val itemType: String,
        val itemId: String,
    )

    private data class StoredSearchHistory(
        val entry: SearchHistoryEntry,
        val rowId: Long,
    )
}
