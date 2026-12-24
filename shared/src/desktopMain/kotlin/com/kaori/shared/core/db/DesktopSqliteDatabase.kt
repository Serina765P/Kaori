package com.kaori.shared.core.db

import com.kaori.shared.core.playback.PlaybackSourceKey
import com.kaori.shared.core.playback.PlaybackSourceType

import com.kaori.shared.core.data.kaoriDataDir
import com.kaori.shared.core.data.restrictFilePermissionsToOwner
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.util.synchronizedBlock
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.Types

actual fun createPlatformKaoriDatabase(): KaoriDatabase? =
    runCatching { DesktopSqliteDatabase(defaultKaoriDatabaseFile()) }.getOrNull()

internal fun defaultKaoriDatabaseFile(): File = File(kaoriDataDir(), KaoriDatabaseSchema.DB_FILE_NAME)

class DesktopSqliteDatabase(
    private val dbFile: File,
) : KaoriDatabase {
    private val lock = Any()
    private var connection: Connection? = null
    private var closed = false

    override fun saveCatalog(
        serverId: String,
        albums: List<Album>,
        artists: List<Artist>,
        playlists: List<Playlist>,
        genres: List<Genre>,
        updatedAtMillis: Long,
    ) {
        if (serverId.isBlank()) return
        inTransaction { conn ->
            deleteCatalogForServer(conn, serverId)

            conn.prepareStatement(
                """
                INSERT OR REPLACE INTO catalog_albums
                    (server_id, id, json, sort_name, artist, year, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                albums.forEach { album ->
                    if (album.id.isBlank()) return@forEach
                    stmt.setString(1, serverId)
                    stmt.setString(2, album.id)
                    stmt.setString(3, encodeSanitizedAlbumJson(album))
                    stmt.setString(4, album.name.trim().lowercase())
                    stmt.setString(5, album.artist)
                    stmt.setNullableInt(6, album.year)
                    stmt.setLong(7, updatedAtMillis)
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }

            conn.prepareStatement(
                """
                INSERT OR REPLACE INTO catalog_artists
                    (server_id, id, name, json)
                VALUES (?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                artists.forEach { artist ->
                    if (artist.id.isBlank()) return@forEach
                    stmt.setString(1, serverId)
                    stmt.setString(2, artist.id)
                    stmt.setString(3, artist.name)
                    stmt.setString(4, encodeSanitizedArtistJson(artist))
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }

            conn.prepareStatement(
                """
                INSERT OR REPLACE INTO catalog_playlists
                    (server_id, id, name, json, changed, readonly)
                VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                playlists.forEach { playlist ->
                    if (playlist.id.isBlank()) return@forEach
                    stmt.setString(1, serverId)
                    stmt.setString(2, playlist.id)
                    stmt.setString(3, playlist.name)
                    stmt.setString(4, encodeSanitizedPlaylistJson(playlist))
                    stmt.setNullableString(5, playlist.changed)
                    stmt.setInt(6, if (playlist.readonly) 1 else 0)
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }

            conn.prepareStatement(
                """
                INSERT OR REPLACE INTO catalog_genres
                    (server_id, name, song_count, album_count)
                VALUES (?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                genres.forEach { genre ->
                    if (genre.name.isBlank()) return@forEach
                    stmt.setString(1, serverId)
                    stmt.setString(2, genre.name)
                    stmt.setInt(3, genre.songCount)
                    stmt.setInt(4, genre.albumCount)
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }
        }
    }

    override fun loadCatalog(
        serverId: String,
        coverUrlBuilder: (String?, Int?) -> String?,
    ): CatalogSnapshot {
        if (serverId.isBlank()) return CatalogSnapshot()
        return withConnection { conn ->
            val albums = ArrayList<Album>()
            conn.prepareStatement(
                """
                SELECT json FROM catalog_albums
                WHERE server_id = ?
                ORDER BY sort_name COLLATE NOCASE ASC, id ASC
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        decodeSanitizedAlbumJson(rs.getString(1), coverUrlBuilder)?.let(albums::add)
                    }
                }
            }

            val artists = ArrayList<Artist>()
            conn.prepareStatement(
                """
                SELECT json FROM catalog_artists
                WHERE server_id = ?
                ORDER BY name COLLATE NOCASE ASC, id ASC
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        decodeSanitizedArtistJson(rs.getString(1), coverUrlBuilder)?.let(artists::add)
                    }
                }
            }

            val playlists = ArrayList<Playlist>()
            conn.prepareStatement(
                """
                SELECT json FROM catalog_playlists
                WHERE server_id = ?
                ORDER BY name COLLATE NOCASE ASC, id ASC
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        decodeSanitizedPlaylistJson(rs.getString(1), coverUrlBuilder)?.let(playlists::add)
                    }
                }
            }

            val genres = ArrayList<Genre>()
            conn.prepareStatement(
                """
                SELECT name, song_count, album_count FROM catalog_genres
                WHERE server_id = ?
                ORDER BY name COLLATE NOCASE ASC
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        genres += Genre(
                            name = rs.getString(1),
                            songCount = rs.getInt(2),
                            albumCount = rs.getInt(3),
                        )
                    }
                }
            }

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
        inTransaction { conn ->
            deleteCatalogForServer(conn, serverId)
        }
    }

    override fun upsertTracks(serverId: String, tracks: List<IndexedTrackRecord>) {
        if (serverId.isBlank() || tracks.isEmpty()) return
        inTransaction { conn ->
            conn.prepareStatement(
                """
                INSERT OR REPLACE INTO tracks
                    (server_id, id, album_id, title, outer_artist, json, indexed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { trackStmt ->
                conn.prepareStatement(
                    "DELETE FROM track_credits WHERE server_id = ? AND track_id = ?",
                ).use { deleteCreditsStmt ->
                    conn.prepareStatement(
                        """
                        INSERT OR REPLACE INTO track_credits
                            (server_id, track_id, person_name, person_lower, role)
                        VALUES (?, ?, ?, ?, ?)
                        """.trimIndent(),
                    ).use { insertCreditStmt ->
                        val dedupedTracks = LinkedHashMap<String, IndexedTrackRecord>(tracks.size)
                        tracks.forEach { track ->
                            if (track.id.isNotBlank()) {
                                dedupedTracks[track.id] = track
                            }
                        }
                        dedupedTracks.values.forEach { track ->
                            trackStmt.setString(1, serverId)
                            trackStmt.setString(2, track.id)
                            trackStmt.setNullableString(3, track.albumId?.takeIf { it.isNotBlank() })
                            trackStmt.setString(4, track.title)
                            trackStmt.setString(5, track.outerArtist)
                            trackStmt.setString(6, sanitizeTrackJson(track.json))
                            trackStmt.setLong(7, track.indexedAtMillis)
                            trackStmt.addBatch()

                            deleteCreditsStmt.setString(1, serverId)
                            deleteCreditsStmt.setString(2, track.id)
                            deleteCreditsStmt.addBatch()

                            normalizeCreditEntries(track.credits).forEach { credit ->
                                insertCreditStmt.setString(1, serverId)
                                insertCreditStmt.setString(2, track.id)
                                insertCreditStmt.setString(3, credit.personName)
                                insertCreditStmt.setString(4, credit.personName.lowercase())
                                insertCreditStmt.setString(5, credit.role)
                                insertCreditStmt.addBatch()
                            }
                        }
                        trackStmt.executeBatch()
                        deleteCreditsStmt.executeBatch()
                        insertCreditStmt.executeBatch()
                    }
                }
            }
        }
    }

    override fun markAlbumsIndexed(serverId: String, albumIds: Collection<String>) {
        if (serverId.isBlank() || albumIds.isEmpty()) return
        inTransaction { conn ->
            conn.prepareStatement(
                "INSERT OR IGNORE INTO indexed_albums (server_id, album_id) VALUES (?, ?)",
            ).use { stmt ->
                albumIds.forEach { albumId ->
                    if (albumId.isBlank()) return@forEach
                    stmt.setString(1, serverId)
                    stmt.setString(2, albumId)
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }
        }
    }

    override fun clearIndexedAlbums(serverId: String) {
        if (serverId.isBlank()) return
        withConnection { conn ->
            conn.prepareStatement("DELETE FROM indexed_albums WHERE server_id = ?").use { stmt ->
                stmt.setString(1, serverId)
                stmt.executeUpdate()
            }
        }
    }

    override fun searchCredits(serverId: String, query: String, limit: Int): List<CreditHitRecord> {
        val trimmed = query.trim()
        if (serverId.isBlank() || trimmed.isEmpty() || limit <= 0) return emptyList()
        val pattern = "%${escapeSqlLikePattern(trimmed.lowercase())}%"
        return withConnection { conn ->
            val baseHits = ArrayList<BaseHit>()
            conn.prepareStatement(
                """
                SELECT DISTINCT t.id, t.album_id, t.title, t.outer_artist, t.json
                FROM tracks t
                WHERE t.server_id = ?
                  AND (
                      EXISTS (
                          SELECT 1 FROM track_credits c
                          WHERE c.server_id = t.server_id
                            AND c.track_id = t.id
                            AND c.person_lower LIKE ? ESCAPE '\'
                      )
                      OR LOWER(t.title) LIKE ? ESCAPE '\'
                      OR LOWER(t.outer_artist) LIKE ? ESCAPE '\'
                  )
                ORDER BY t.title COLLATE NOCASE ASC, t.id ASC
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setString(2, pattern)
                stmt.setString(3, pattern)
                stmt.setString(4, pattern)
                stmt.setInt(5, limit)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        baseHits += BaseHit(
                            trackId = rs.getString(1),
                            albumId = rs.getString(2),
                            title = rs.getString(3),
                            outerArtist = rs.getString(4),
                            json = rs.getString(5),
                        )
                    }
                }
            }
            if (baseHits.isEmpty()) return@withConnection emptyList()
            attachMatchedCredits(
                conn = conn,
                serverId = serverId,
                baseHits = baseHits,
                creditPredicateSql = "person_lower LIKE ? ESCAPE '\\'",
                creditPredicateArgs = listOf(pattern),
            )
        }
    }

    override fun findByPerson(serverId: String, name: String, role: String?): List<CreditHitRecord> {
        val normalizedName = name.trim().lowercase()
        if (serverId.isBlank() || normalizedName.isEmpty()) return emptyList()
        val roleFilter = resolveDbRoleFilter(role)
        val (predicateSql, predicateArgs) = if (roleFilter == null) {
            "person_lower = ?" to listOf(normalizedName)
        } else {
            val roles = roleFilter.toList()
            val placeholders = roles.joinToString(",") { "?" }
            "person_lower = ? AND role IN ($placeholders)" to (listOf(normalizedName) + roles)
        }
        return withConnection { conn ->
            val baseHits = ArrayList<BaseHit>()
            conn.prepareStatement(
                """
                SELECT DISTINCT t.id, t.album_id, t.title, t.outer_artist, t.json
                FROM tracks t
                INNER JOIN track_credits c
                    ON c.server_id = t.server_id AND c.track_id = t.id
                WHERE t.server_id = ?
                  AND c.server_id = ?
                  AND c.$predicateSql
                ORDER BY t.title COLLATE NOCASE ASC, t.id ASC
                """.trimIndent(),
            ).use { stmt ->
                var idx = 1
                stmt.setString(idx++, serverId)
                stmt.setString(idx++, serverId)
                predicateArgs.forEach { stmt.setString(idx++, it) }
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        baseHits += BaseHit(
                            trackId = rs.getString(1),
                            albumId = rs.getString(2),
                            title = rs.getString(3),
                            outerArtist = rs.getString(4),
                            json = rs.getString(5),
                        )
                    }
                }
            }
            if (baseHits.isEmpty()) return@withConnection emptyList()
            attachMatchedCredits(
                conn = conn,
                serverId = serverId,
                baseHits = baseHits,
                creditPredicateSql = predicateSql,
                creditPredicateArgs = predicateArgs,
            )
        }
    }

    override fun listTracks(serverId: String, limit: Int): List<IndexedTrackRecord> {
        if (serverId.isBlank() || limit <= 0) return emptyList()
        return withConnection { conn ->
            val results = ArrayList<IndexedTrackRecord>()
            conn.prepareStatement(
                """
                SELECT id, album_id, title, outer_artist, json, indexed_at
                FROM tracks
                WHERE server_id = ?
                ORDER BY indexed_at DESC, id ASC
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setInt(2, limit)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        results += IndexedTrackRecord(
                            id = rs.getString(1),
                            albumId = rs.getString(2),
                            title = rs.getString(3),
                            outerArtist = rs.getString(4),
                            json = rs.getString(5),
                            indexedAtMillis = rs.getLong(6),
                        )
                    }
                }
            }
            results
        }
    }

    override fun indexStats(serverId: String): DbIndexStats {
        if (serverId.isBlank()) return DbIndexStats()
        return withConnection { conn ->
            val trackCount = querySingleInt(
                conn,
                "SELECT COUNT(*) FROM tracks WHERE server_id = ?",
                serverId,
            )
            val personCount = querySingleInt(
                conn,
                "SELECT COUNT(DISTINCT person_lower) FROM track_credits WHERE server_id = ?",
                serverId,
            )
            val indexedAlbumIds = LinkedHashSet<String>()
            conn.prepareStatement(
                "SELECT album_id FROM indexed_albums WHERE server_id = ?",
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        indexedAlbumIds.add(rs.getString(1))
                    }
                }
            }
            DbIndexStats(
                trackCount = trackCount,
                personCount = personCount,
                indexedAlbumIds = indexedAlbumIds,
            )
        }
    }

    override fun clearTracks(serverId: String) {
        if (serverId.isBlank()) return
        inTransaction { conn ->
            for (table in listOf("track_credits", "tracks", "indexed_albums")) {
                conn.prepareStatement("DELETE FROM $table WHERE server_id = ?").use { stmt ->
                    stmt.setString(1, serverId)
                    stmt.executeUpdate()
                }
            }
        }
    }

    override fun recordSearchHistory(serverId: String, entry: SearchHistoryEntry) {
        val query = entry.query.trim()
        if (serverId.isBlank() || query.isEmpty()) return
        val itemType = entry.itemType.trim().ifEmpty { SearchHistoryEntry.TYPE_QUERY }
        val itemId = entry.itemId.trim()
        val subtitle = entry.subtitle.trim()
        val coverArtId = entry.coverArtId?.takeIf { it.isNotBlank() }
        val timestampMillis = entry.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        inTransaction { conn ->
            conn.prepareStatement(
                """
                INSERT OR REPLACE INTO search_history
                    (server_id, query, item_type, item_id, subtitle, cover_art_id, timestamp_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setString(2, query)
                stmt.setString(3, itemType)
                stmt.setString(4, itemId)
                stmt.setString(5, subtitle)
                stmt.setNullableString(6, coverArtId)
                stmt.setLong(7, timestampMillis)
                stmt.executeUpdate()
            }
            conn.prepareStatement(
                """
                DELETE FROM search_history
                WHERE server_id = ?
                  AND rowid NOT IN (
                      SELECT rowid FROM search_history
                      WHERE server_id = ?
                      ORDER BY timestamp_ms DESC, rowid DESC
                      LIMIT ${KaoriDatabase.MAX_SEARCH_HISTORY_PER_SERVER}
                  )
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setString(2, serverId)
                stmt.executeUpdate()
            }
        }
    }

    override fun getSearchHistory(serverId: String, limit: Int): List<SearchHistoryEntry> {
        if (serverId.isBlank() || limit <= 0) return emptyList()
        return withConnection { conn ->
            val results = ArrayList<SearchHistoryEntry>()
            conn.prepareStatement(
                """
                SELECT query, item_type, item_id, subtitle, cover_art_id, timestamp_ms
                FROM search_history
                WHERE server_id = ?
                ORDER BY timestamp_ms DESC, rowid DESC
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setInt(2, limit)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        results += SearchHistoryEntry(
                            query = rs.getString(1),
                            itemType = rs.getString(2),
                            itemId = rs.getString(3),
                            subtitle = rs.getString(4),
                            coverArtId = rs.getString(5),
                            timestampMillis = rs.getLong(6),
                        )
                    }
                }
            }
            results
        }
    }

    override fun deleteSearchHistory(serverId: String, entry: SearchHistoryEntry) {
        if (serverId.isBlank()) return
        val itemType = entry.itemType.trim().ifEmpty { SearchHistoryEntry.TYPE_QUERY }
        withConnection { conn ->
            conn.prepareStatement(
                """
                DELETE FROM search_history
                WHERE server_id = ? AND query = ? AND item_type = ? AND item_id = ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setString(2, entry.query.trim())
                stmt.setString(3, itemType)
                stmt.setString(4, entry.itemId.trim())
                stmt.executeUpdate()
            }
        }
    }

    override fun clearSearchHistory(serverId: String) {
        if (serverId.isBlank()) return
        withConnection { conn ->
            conn.prepareStatement("DELETE FROM search_history WHERE server_id = ?").use { stmt ->
                stmt.setString(1, serverId)
                stmt.executeUpdate()
            }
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
        inTransaction { conn ->
            conn.prepareStatement(
                """
                INSERT INTO play_history
                    (server_id, track_id, album_id, track_json, played_at_ms)
                VALUES (?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setString(2, trackId)
                stmt.setNullableString(3, normalizedAlbumId)
                stmt.setString(4, sanitizedJson)
                stmt.setLong(5, playedAtMillis)
                stmt.executeUpdate()
            }
            conn.prepareStatement(
                """
                DELETE FROM play_history
                WHERE server_id = ?
                  AND id NOT IN (
                      SELECT id FROM play_history
                      WHERE server_id = ?
                      ORDER BY played_at_ms DESC, id DESC
                      LIMIT ${KaoriDatabase.MAX_PLAY_HISTORY_PER_SERVER}
                  )
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setString(2, serverId)
                stmt.executeUpdate()
            }
        }
    }

    override fun getRecentPlayed(serverId: String, limit: Int): List<PlayHistoryRecord> {
        if (serverId.isBlank() || limit <= 0) return emptyList()
        return withConnection { conn ->
            val results = ArrayList<PlayHistoryRecord>()
            conn.prepareStatement(
                """
                SELECT id, server_id, track_id, album_id, track_json, played_at_ms
                FROM play_history
                WHERE server_id = ?
                ORDER BY played_at_ms DESC, id DESC
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setInt(2, limit)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        results += PlayHistoryRecord(
                            id = rs.getLong(1),
                            serverId = rs.getString(2),
                            trackId = rs.getString(3),
                            albumId = rs.getString(4),
                            trackJson = rs.getString(5),
                            playedAtMillis = rs.getLong(6),
                        )
                    }
                }
            }
            results
        }
    }

    override fun getLastPlayedAlbumIds(serverId: String): Map<String, Long> {
        if (serverId.isBlank()) return emptyMap()
        return withConnection { conn ->
            val result = LinkedHashMap<String, Long>()
            conn.prepareStatement(
                """
                SELECT album_id, MAX(played_at_ms) AS last_played
                FROM play_history
                WHERE server_id = ? AND album_id IS NOT NULL AND album_id != ''
                GROUP BY album_id
                ORDER BY last_played DESC
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, serverId)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        result[rs.getString(1)] = rs.getLong(2)
                    }
                }
            }
            result
        }
    }

    override fun recordLibraryPlayback(serverId: String, source: PlaybackSourceKey, playedAtMillis: Long) {
        if (serverId.isBlank() || source.id.isBlank() || source.type == PlaybackSourceType.Search) return
        withConnection { conn ->
            conn.prepareStatement(KaoriDatabaseSchema.RECORD_LIBRARY_PLAYBACK).use { stmt ->
                stmt.setString(1, serverId)
                stmt.setString(2, source.type.name)
                stmt.setString(3, source.id)
                stmt.setLong(4, playedAtMillis)
                stmt.executeUpdate()
            }
        }
    }

    override fun getLastPlayedLibrarySources(serverId: String): Map<PlaybackSourceKey, Long> {
        if (serverId.isBlank()) return emptyMap()
        return withConnection { conn ->
            buildMap {
                conn.prepareStatement(KaoriDatabaseSchema.GET_LIBRARY_PLAYBACK).use { stmt ->
                    stmt.setString(1, serverId)
                    stmt.executeQuery().use { rs ->
                        while (rs.next()) {
                            val type = PlaybackSourceType.entries.firstOrNull { it.name == rs.getString(1) } ?: continue
                            put(PlaybackSourceKey(type, rs.getString(2)), rs.getLong(3))
                        }
                    }
                }
            }
        }
    }

    override fun getMeta(key: String): String? {
        if (key.isBlank()) return null
        return withConnection { conn ->
            conn.prepareStatement("SELECT value FROM meta WHERE key = ?").use { stmt ->
                stmt.setString(1, key)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) rs.getString(1) else null
                }
            }
        }
    }

    override fun setMeta(key: String, value: String) {
        if (key.isBlank()) return
        withConnection { conn ->
            conn.prepareStatement("INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)").use { stmt ->
                stmt.setString(1, key)
                stmt.setString(2, value)
                stmt.executeUpdate()
            }
        }
    }

    override fun close() {
        synchronizedBlock(lock) {
            closed = true
            runCatching { connection?.close() }
            connection = null
        }
    }

    internal fun journalMode(): String = withConnection { conn ->
        conn.createStatement().use { stmt ->
            stmt.executeQuery("PRAGMA journal_mode").use { rs ->
                if (rs.next()) rs.getString(1).orEmpty() else ""
            }
        }
    }

    internal fun userVersion(): Int = withConnection { conn ->
        conn.createStatement().use { stmt ->
            stmt.executeQuery("PRAGMA user_version").use { rs ->
                if (rs.next()) rs.getInt(1) else 0
            }
        }
    }

    private fun deleteCatalogForServer(conn: Connection, serverId: String) {
        for (table in listOf("catalog_albums", "catalog_artists", "catalog_playlists", "catalog_genres")) {
            conn.prepareStatement("DELETE FROM $table WHERE server_id = ?").use { stmt ->
                stmt.setString(1, serverId)
                stmt.executeUpdate()
            }
        }
    }

    private fun attachMatchedCredits(
        conn: Connection,
        serverId: String,
        baseHits: List<BaseHit>,
        creditPredicateSql: String,
        creditPredicateArgs: List<String>,
    ): List<CreditHitRecord> {
        val rolesByTrack = HashMap<String, LinkedHashSet<String>>()
        val personsByTrack = HashMap<String, LinkedHashSet<String>>()
        baseHits.map { it.trackId }.chunked(SQL_VARIABLE_CHUNK_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            conn.prepareStatement(
                """
                SELECT track_id, person_name, role
                FROM track_credits
                WHERE server_id = ?
                  AND track_id IN ($placeholders)
                  AND $creditPredicateSql
                """.trimIndent(),
            ).use { stmt ->
                var idx = 1
                stmt.setString(idx++, serverId)
                chunk.forEach { stmt.setString(idx++, it) }
                creditPredicateArgs.forEach { stmt.setString(idx++, it) }
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        val trackId = rs.getString(1)
                        personsByTrack.getOrPut(trackId) { LinkedHashSet() }.add(rs.getString(2))
                        rolesByTrack.getOrPut(trackId) { LinkedHashSet() }.add(rs.getString(3))
                    }
                }
            }
        }
        return baseHits.map { hit ->
            CreditHitRecord(
                trackId = hit.trackId,
                albumId = hit.albumId,
                title = hit.title,
                outerArtist = hit.outerArtist,
                json = hit.json,
                matchedRoles = rolesByTrack[hit.trackId].orEmpty(),
                matchedPersons = personsByTrack[hit.trackId].orEmpty(),
            )
        }
    }

    private fun querySingleInt(conn: Connection, sql: String, serverId: String): Int {
        conn.prepareStatement(sql).use { stmt ->
            stmt.setString(1, serverId)
            stmt.executeQuery().use { rs ->
                return if (rs.next()) rs.getInt(1) else 0
            }
        }
    }

    private fun <T> withConnection(block: (Connection) -> T): T = synchronizedBlock(lock) {
        block(ensureConnectionLocked())
    }

    private fun <T> inTransaction(block: (Connection) -> T): T = synchronizedBlock(lock) {
        val conn = ensureConnectionLocked()
        val previousAutoCommit = conn.autoCommit
        conn.autoCommit = false
        try {
            val result = block(conn)
            conn.commit()
            result
        } catch (t: Throwable) {
            runCatching { conn.rollback() }
            throw t
        } finally {
            conn.autoCommit = previousAutoCommit
        }
    }

    private fun ensureConnectionLocked(): Connection {
        check(!closed) { "DesktopSqliteDatabase has been closed" }
        val existing = connection
        if (existing != null && !existing.isClosed) return existing
        dbFile.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        runCatching { Class.forName("org.sqlite.JDBC") }
        val conn = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
        try {
            configureAndMigrate(conn)
            restrictFilePermissionsToOwner(dbFile)
            connection = conn
            return conn
        } catch (t: Throwable) {
            runCatching { conn.close() }
            throw t
        }
    }

    private fun configureAndMigrate(conn: Connection) {
        conn.createStatement().use { stmt ->
            stmt.executeQuery("PRAGMA journal_mode=WAL").use { rs -> rs.next() }
            stmt.execute("PRAGMA synchronous=NORMAL")
            stmt.executeQuery("PRAGMA busy_timeout=5000").use { rs -> rs.next() }
            stmt.execute("PRAGMA foreign_keys=ON")
            val currentVersion = stmt.executeQuery("PRAGMA user_version").use { rs ->
                if (rs.next()) rs.getInt(1) else 0
            }
            if (currentVersion < KaoriDatabaseSchema.SCHEMA_VERSION) {
                val previousAutoCommit = conn.autoCommit
                conn.autoCommit = false
                try {
                    KaoriDatabaseSchema.ALL_CREATE_STATEMENTS.forEach(stmt::execute)
                    stmt.execute("PRAGMA user_version = ${KaoriDatabaseSchema.SCHEMA_VERSION}")
                    conn.commit()
                } catch (t: Throwable) {
                    runCatching { conn.rollback() }
                    throw t
                } finally {
                    conn.autoCommit = previousAutoCommit
                }
            }
        }
    }

    private data class BaseHit(
        val trackId: String,
        val albumId: String?,
        val title: String,
        val outerArtist: String,
        val json: String,
    )
}

private fun PreparedStatement.setNullableString(index: Int, value: String?) {
    if (value == null) setNull(index, Types.VARCHAR) else setString(index, value)
}

private fun PreparedStatement.setNullableInt(index: Int, value: Int?) {
    if (value == null) setNull(index, Types.INTEGER) else setInt(index, value)
}
