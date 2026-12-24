package com.kaori.shared.core.db

import com.kaori.shared.core.playback.PlaybackSourceKey
import com.kaori.shared.core.playback.PlaybackSourceType

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.database.sqlite.SQLiteStatement
import com.kaori.shared.core.data.kaoriAndroidApplicationContext
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.playback.currentEpochMillis
import java.io.File

actual fun createPlatformKaoriDatabase(): KaoriDatabase? {
    val context = kaoriAndroidApplicationContext() ?: return null
    val filesDir = context.filesDir ?: return null
    if (!filesDir.exists()) filesDir.mkdirs()
    return AndroidSqliteDatabase(
        context = context,
        dbFile = File(filesDir, KaoriDatabaseSchema.DB_FILE_NAME),
    )
}

class AndroidSqliteDatabase(
    context: Context,
    dbFile: File,
) : KaoriDatabase {
    private val helper = KaoriSqliteOpenHelper(context.applicationContext, dbFile.absolutePath)

    override fun saveCatalog(
        serverId: String,
        albums: List<Album>,
        artists: List<Artist>,
        playlists: List<Playlist>,
        genres: List<Genre>,
        updatedAtMillis: Long,
    ) {
        if (serverId.isBlank()) return
        inTransaction { db ->
            deleteCatalogForServer(db, serverId)

            db.compileStatement(
                """
                INSERT OR REPLACE INTO catalog_albums
                    (server_id, id, json, sort_name, artist, year, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                albums.forEach { album ->
                    if (album.id.isBlank()) return@forEach
                    stmt.clearBindings()
                    stmt.bindString(1, serverId)
                    stmt.bindString(2, album.id)
                    stmt.bindString(3, encodeSanitizedAlbumJson(album))
                    stmt.bindString(4, album.name.trim().lowercase())
                    stmt.bindString(5, album.artist)
                    stmt.bindNullableInt(6, album.year)
                    stmt.bindLong(7, updatedAtMillis)
                    stmt.executeInsert()
                }
            }

            db.compileStatement(
                """
                INSERT OR REPLACE INTO catalog_artists
                    (server_id, id, name, json)
                VALUES (?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                artists.forEach { artist ->
                    if (artist.id.isBlank()) return@forEach
                    stmt.clearBindings()
                    stmt.bindString(1, serverId)
                    stmt.bindString(2, artist.id)
                    stmt.bindString(3, artist.name)
                    stmt.bindString(4, encodeSanitizedArtistJson(artist))
                    stmt.executeInsert()
                }
            }

            db.compileStatement(
                """
                INSERT OR REPLACE INTO catalog_playlists
                    (server_id, id, name, json, changed, readonly)
                VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                playlists.forEach { playlist ->
                    if (playlist.id.isBlank()) return@forEach
                    stmt.clearBindings()
                    stmt.bindString(1, serverId)
                    stmt.bindString(2, playlist.id)
                    stmt.bindString(3, playlist.name)
                    stmt.bindString(4, encodeSanitizedPlaylistJson(playlist))
                    stmt.bindNullableString(5, playlist.changed)
                    stmt.bindLong(6, if (playlist.readonly) 1L else 0L)
                    stmt.executeInsert()
                }
            }

            db.compileStatement(
                """
                INSERT OR REPLACE INTO catalog_genres
                    (server_id, name, song_count, album_count)
                VALUES (?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                genres.forEach { genre ->
                    if (genre.name.isBlank()) return@forEach
                    stmt.clearBindings()
                    stmt.bindString(1, serverId)
                    stmt.bindString(2, genre.name)
                    stmt.bindLong(3, genre.songCount.toLong())
                    stmt.bindLong(4, genre.albumCount.toLong())
                    stmt.executeInsert()
                }
            }
        }
    }

    override fun loadCatalog(
        serverId: String,
        coverUrlBuilder: (String?, Int?) -> String?,
    ): CatalogSnapshot {
        if (serverId.isBlank()) return CatalogSnapshot()
        val db = helper.readableDatabase
        val albums = ArrayList<Album>()
        db.rawQuery(
            """
            SELECT json FROM catalog_albums
            WHERE server_id = ?
            ORDER BY sort_name COLLATE NOCASE ASC, id ASC
            """.trimIndent(),
            arrayOf(serverId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                decodeSanitizedAlbumJson(cursor.getString(0), coverUrlBuilder)?.let(albums::add)
            }
        }

        val artists = ArrayList<Artist>()
        db.rawQuery(
            """
            SELECT json FROM catalog_artists
            WHERE server_id = ?
            ORDER BY name COLLATE NOCASE ASC, id ASC
            """.trimIndent(),
            arrayOf(serverId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                decodeSanitizedArtistJson(cursor.getString(0), coverUrlBuilder)?.let(artists::add)
            }
        }

        val playlists = ArrayList<Playlist>()
        db.rawQuery(
            """
            SELECT json FROM catalog_playlists
            WHERE server_id = ?
            ORDER BY name COLLATE NOCASE ASC, id ASC
            """.trimIndent(),
            arrayOf(serverId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                decodeSanitizedPlaylistJson(cursor.getString(0), coverUrlBuilder)?.let(playlists::add)
            }
        }

        val genres = ArrayList<Genre>()
        db.rawQuery(
            """
            SELECT name, song_count, album_count FROM catalog_genres
            WHERE server_id = ?
            ORDER BY name COLLATE NOCASE ASC
            """.trimIndent(),
            arrayOf(serverId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                genres += Genre(
                    name = cursor.getString(0),
                    songCount = cursor.getInt(1),
                    albumCount = cursor.getInt(2),
                )
            }
        }

        return CatalogSnapshot(
            albums = albums,
            artists = artists,
            playlists = playlists,
            genres = genres,
        )
    }

    override fun clearCatalog(serverId: String) {
        if (serverId.isBlank()) return
        inTransaction { db ->
            deleteCatalogForServer(db, serverId)
        }
    }

    override fun upsertTracks(serverId: String, tracks: List<IndexedTrackRecord>) {
        if (serverId.isBlank() || tracks.isEmpty()) return
        inTransaction { db ->
            db.compileStatement(
                """
                INSERT OR REPLACE INTO tracks
                    (server_id, id, album_id, title, outer_artist, json, indexed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { trackStmt ->
                db.compileStatement(
                    "DELETE FROM track_credits WHERE server_id = ? AND track_id = ?",
                ).use { deleteCreditsStmt ->
                    db.compileStatement(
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
                            trackStmt.clearBindings()
                            trackStmt.bindString(1, serverId)
                            trackStmt.bindString(2, track.id)
                            trackStmt.bindNullableString(3, track.albumId?.takeIf { it.isNotBlank() })
                            trackStmt.bindString(4, track.title)
                            trackStmt.bindString(5, track.outerArtist)
                            trackStmt.bindString(6, sanitizeTrackJson(track.json))
                            trackStmt.bindLong(7, track.indexedAtMillis)
                            trackStmt.executeInsert()

                            deleteCreditsStmt.clearBindings()
                            deleteCreditsStmt.bindString(1, serverId)
                            deleteCreditsStmt.bindString(2, track.id)
                            deleteCreditsStmt.executeUpdateDelete()

                            normalizeCreditEntries(track.credits).forEach { credit ->
                                insertCreditStmt.clearBindings()
                                insertCreditStmt.bindString(1, serverId)
                                insertCreditStmt.bindString(2, track.id)
                                insertCreditStmt.bindString(3, credit.personName)
                                insertCreditStmt.bindString(4, credit.personName.lowercase())
                                insertCreditStmt.bindString(5, credit.role)
                                insertCreditStmt.executeInsert()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun markAlbumsIndexed(serverId: String, albumIds: Collection<String>) {
        if (serverId.isBlank() || albumIds.isEmpty()) return
        inTransaction { db ->
            db.compileStatement(
                "INSERT OR IGNORE INTO indexed_albums (server_id, album_id) VALUES (?, ?)",
            ).use { stmt ->
                albumIds.forEach { albumId ->
                    if (albumId.isBlank()) return@forEach
                    stmt.clearBindings()
                    stmt.bindString(1, serverId)
                    stmt.bindString(2, albumId)
                    stmt.executeInsert()
                }
            }
        }
    }

    override fun clearIndexedAlbums(serverId: String) {
        if (serverId.isBlank()) return
        helper.writableDatabase.delete("indexed_albums", "server_id = ?", arrayOf(serverId))
    }

    override fun searchCredits(serverId: String, query: String, limit: Int): List<CreditHitRecord> {
        val trimmed = query.trim()
        if (serverId.isBlank() || trimmed.isEmpty() || limit <= 0) return emptyList()
        val pattern = "%${escapeSqlLikePattern(trimmed.lowercase())}%"
        val db = helper.readableDatabase
        val baseHits = ArrayList<BaseHit>()
        db.rawQuery(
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
            LIMIT $limit
            """.trimIndent(),
            arrayOf(serverId, pattern, pattern, pattern),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                baseHits += BaseHit(
                    trackId = cursor.getString(0),
                    albumId = cursor.getNullableString(1),
                    title = cursor.getString(2),
                    outerArtist = cursor.getString(3),
                    json = cursor.getString(4),
                )
            }
        }
        if (baseHits.isEmpty()) return emptyList()
        return attachMatchedCredits(
            db = db,
            serverId = serverId,
            baseHits = baseHits,
            creditPredicateSql = "person_lower LIKE ? ESCAPE '\\'",
            creditPredicateArgs = arrayOf(pattern),
        )
    }

    override fun findByPerson(serverId: String, name: String, role: String?): List<CreditHitRecord> {
        val normalizedName = name.trim().lowercase()
        if (serverId.isBlank() || normalizedName.isEmpty()) return emptyList()
        val roleFilter = resolveDbRoleFilter(role)
        val db = helper.readableDatabase
        val baseHits = ArrayList<BaseHit>()
        val (predicateSql, predicateArgs) = if (roleFilter == null) {
            "person_lower = ?" to arrayOf(normalizedName)
        } else {
            val roles = roleFilter.toList()
            val placeholders = roles.joinToString(",") { "?" }
            "person_lower = ? AND role IN ($placeholders)" to (arrayOf(normalizedName) + roles.toTypedArray())
        }
        val queryArgs = arrayOf(serverId, serverId) + predicateArgs
        db.rawQuery(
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
            queryArgs,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                baseHits += BaseHit(
                    trackId = cursor.getString(0),
                    albumId = cursor.getNullableString(1),
                    title = cursor.getString(2),
                    outerArtist = cursor.getString(3),
                    json = cursor.getString(4),
                )
            }
        }
        if (baseHits.isEmpty()) return emptyList()
        return attachMatchedCredits(
            db = db,
            serverId = serverId,
            baseHits = baseHits,
            creditPredicateSql = predicateSql,
            creditPredicateArgs = predicateArgs,
        )
    }

    override fun listTracks(serverId: String, limit: Int): List<IndexedTrackRecord> {
        if (serverId.isBlank() || limit <= 0) return emptyList()
        val results = ArrayList<IndexedTrackRecord>()
        helper.readableDatabase.rawQuery(
            """
            SELECT id, album_id, title, outer_artist, json, indexed_at
            FROM tracks
            WHERE server_id = ?
            ORDER BY indexed_at DESC, id ASC
            LIMIT $limit
            """.trimIndent(),
            arrayOf(serverId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                results += IndexedTrackRecord(
                    id = cursor.getString(0),
                    albumId = cursor.getNullableString(1),
                    title = cursor.getString(2),
                    outerArtist = cursor.getString(3),
                    json = cursor.getString(4),
                    indexedAtMillis = cursor.getLong(5),
                )
            }
        }
        return results
    }

    override fun indexStats(serverId: String): DbIndexStats {
        if (serverId.isBlank()) return DbIndexStats()
        val db = helper.readableDatabase
        val trackCount = querySingleInt(
            db,
            "SELECT COUNT(*) FROM tracks WHERE server_id = ?",
            arrayOf(serverId),
        )
        val personCount = querySingleInt(
            db,
            "SELECT COUNT(DISTINCT person_lower) FROM track_credits WHERE server_id = ?",
            arrayOf(serverId),
        )
        val indexedAlbumIds = LinkedHashSet<String>()
        db.rawQuery(
            "SELECT album_id FROM indexed_albums WHERE server_id = ?",
            arrayOf(serverId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                indexedAlbumIds.add(cursor.getString(0))
            }
        }
        return DbIndexStats(
            trackCount = trackCount,
            personCount = personCount,
            indexedAlbumIds = indexedAlbumIds,
        )
    }

    override fun clearTracks(serverId: String) {
        if (serverId.isBlank()) return
        inTransaction { db ->
            val args = arrayOf(serverId)
            db.delete("track_credits", "server_id = ?", args)
            db.delete("tracks", "server_id = ?", args)
            db.delete("indexed_albums", "server_id = ?", args)
        }
    }

    override fun recordSearchHistory(serverId: String, entry: SearchHistoryEntry) {
        val query = entry.query.trim()
        if (serverId.isBlank() || query.isEmpty()) return
        val itemType = entry.itemType.trim().ifEmpty { SearchHistoryEntry.TYPE_QUERY }
        val itemId = entry.itemId.trim()
        val subtitle = entry.subtitle.trim()
        val coverArtId = entry.coverArtId?.takeIf { it.isNotBlank() }
        val timestampMillis = entry.timestampMillis.takeIf { it > 0L } ?: currentEpochMillis()
        inTransaction { db ->
            db.compileStatement(
                """
                INSERT OR REPLACE INTO search_history
                    (server_id, query, item_type, item_id, subtitle, cover_art_id, timestamp_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                stmt.bindString(1, serverId)
                stmt.bindString(2, query)
                stmt.bindString(3, itemType)
                stmt.bindString(4, itemId)
                stmt.bindString(5, subtitle)
                stmt.bindNullableString(6, coverArtId)
                stmt.bindLong(7, timestampMillis)
                stmt.executeInsert()
            }
            db.execSQL(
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
                arrayOf(serverId, serverId),
            )
        }
    }

    override fun getSearchHistory(serverId: String, limit: Int): List<SearchHistoryEntry> {
        if (serverId.isBlank() || limit <= 0) return emptyList()
        val results = ArrayList<SearchHistoryEntry>()
        helper.readableDatabase.rawQuery(
            """
            SELECT query, item_type, item_id, subtitle, cover_art_id, timestamp_ms
            FROM search_history
            WHERE server_id = ?
            ORDER BY timestamp_ms DESC, rowid DESC
            LIMIT $limit
            """.trimIndent(),
            arrayOf(serverId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                results += SearchHistoryEntry(
                    query = cursor.getString(0),
                    itemType = cursor.getString(1),
                    itemId = cursor.getString(2),
                    subtitle = cursor.getString(3),
                    coverArtId = cursor.getNullableString(4),
                    timestampMillis = cursor.getLong(5),
                )
            }
        }
        return results
    }

    override fun deleteSearchHistory(serverId: String, entry: SearchHistoryEntry) {
        if (serverId.isBlank()) return
        val itemType = entry.itemType.trim().ifEmpty { SearchHistoryEntry.TYPE_QUERY }
        helper.writableDatabase.delete(
            "search_history",
            "server_id = ? AND query = ? AND item_type = ? AND item_id = ?",
            arrayOf(serverId, entry.query.trim(), itemType, entry.itemId.trim()),
        )
    }

    override fun clearSearchHistory(serverId: String) {
        if (serverId.isBlank()) return
        helper.writableDatabase.delete("search_history", "server_id = ?", arrayOf(serverId))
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
        inTransaction { db ->
            db.compileStatement(
                """
                INSERT INTO play_history
                    (server_id, track_id, album_id, track_json, played_at_ms)
                VALUES (?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                stmt.bindString(1, serverId)
                stmt.bindString(2, trackId)
                stmt.bindNullableString(3, normalizedAlbumId)
                stmt.bindString(4, sanitizedJson)
                stmt.bindLong(5, playedAtMillis)
                stmt.executeInsert()
            }
            db.execSQL(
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
                arrayOf(serverId, serverId),
            )
        }
    }

    override fun getRecentPlayed(serverId: String, limit: Int): List<PlayHistoryRecord> {
        if (serverId.isBlank() || limit <= 0) return emptyList()
        val results = ArrayList<PlayHistoryRecord>()
        helper.readableDatabase.rawQuery(
            """
            SELECT id, server_id, track_id, album_id, track_json, played_at_ms
            FROM play_history
            WHERE server_id = ?
            ORDER BY played_at_ms DESC, id DESC
            LIMIT $limit
            """.trimIndent(),
            arrayOf(serverId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                results += PlayHistoryRecord(
                    id = cursor.getLong(0),
                    serverId = cursor.getString(1),
                    trackId = cursor.getString(2),
                    albumId = cursor.getNullableString(3),
                    trackJson = cursor.getString(4),
                    playedAtMillis = cursor.getLong(5),
                )
            }
        }
        return results
    }

    override fun getLastPlayedAlbumIds(serverId: String): Map<String, Long> {
        if (serverId.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, Long>()
        helper.readableDatabase.rawQuery(
            """
            SELECT album_id, MAX(played_at_ms) AS last_played
            FROM play_history
            WHERE server_id = ? AND album_id IS NOT NULL AND album_id != ''
            GROUP BY album_id
            ORDER BY last_played DESC
            """.trimIndent(),
            arrayOf(serverId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getString(0)] = cursor.getLong(1)
            }
        }
        return result
    }

    override fun recordLibraryPlayback(serverId: String, source: PlaybackSourceKey, playedAtMillis: Long) {
        if (serverId.isBlank() || source.id.isBlank() || source.type == PlaybackSourceType.Search) return
        helper.writableDatabase.compileStatement(KaoriDatabaseSchema.RECORD_LIBRARY_PLAYBACK).use { stmt ->
            stmt.bindString(1, serverId)
            stmt.bindString(2, source.type.name)
            stmt.bindString(3, source.id)
            stmt.bindLong(4, playedAtMillis)
            stmt.executeInsert()
        }
    }

    override fun getLastPlayedLibrarySources(serverId: String): Map<PlaybackSourceKey, Long> = buildMap {
        if (serverId.isBlank()) return@buildMap
        helper.readableDatabase.rawQuery(KaoriDatabaseSchema.GET_LIBRARY_PLAYBACK, arrayOf(serverId)).use { cursor ->
            while (cursor.moveToNext()) {
                val type = PlaybackSourceType.entries.firstOrNull { it.name == cursor.getString(0) } ?: continue
                put(PlaybackSourceKey(type, cursor.getString(1)), cursor.getLong(2))
            }
        }
    }

    override fun getMeta(key: String): String? {
        if (key.isBlank()) return null
        helper.readableDatabase.rawQuery(
            "SELECT value FROM meta WHERE key = ?",
            arrayOf(key),
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    override fun setMeta(key: String, value: String) {
        if (key.isBlank()) return
        helper.writableDatabase.compileStatement(
            "INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)",
        ).use { stmt ->
            stmt.bindString(1, key)
            stmt.bindString(2, value)
            stmt.executeInsert()
        }
    }

    override fun close() {
        helper.close()
    }

    private fun deleteCatalogForServer(db: SQLiteDatabase, serverId: String) {
        val args = arrayOf(serverId)
        db.delete("catalog_albums", "server_id = ?", args)
        db.delete("catalog_artists", "server_id = ?", args)
        db.delete("catalog_playlists", "server_id = ?", args)
        db.delete("catalog_genres", "server_id = ?", args)
    }

    private fun attachMatchedCredits(
        db: SQLiteDatabase,
        serverId: String,
        baseHits: List<BaseHit>,
        creditPredicateSql: String,
        creditPredicateArgs: Array<String>,
    ): List<CreditHitRecord> {
        val rolesByTrack = HashMap<String, LinkedHashSet<String>>()
        val personsByTrack = HashMap<String, LinkedHashSet<String>>()
        baseHits.map { it.trackId }.chunked(SQL_VARIABLE_CHUNK_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val args = arrayOf(serverId) + chunk.toTypedArray() + creditPredicateArgs
            db.rawQuery(
                """
                SELECT track_id, person_name, role
                FROM track_credits
                WHERE server_id = ?
                  AND track_id IN ($placeholders)
                  AND $creditPredicateSql
                """.trimIndent(),
                args,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val trackId = cursor.getString(0)
                    personsByTrack.getOrPut(trackId) { LinkedHashSet() }.add(cursor.getString(1))
                    rolesByTrack.getOrPut(trackId) { LinkedHashSet() }.add(cursor.getString(2))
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

    private fun querySingleInt(db: SQLiteDatabase, sql: String, args: Array<String>): Int {
        db.rawQuery(sql, args).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    private fun <T> inTransaction(block: (SQLiteDatabase) -> T): T {
        val db = helper.writableDatabase
        db.beginTransactionNonExclusive()
        return try {
            val result = block(db)
            db.setTransactionSuccessful()
            result
        } finally {
            db.endTransaction()
        }
    }

    private data class BaseHit(
        val trackId: String,
        val albumId: String?,
        val title: String,
        val outerArtist: String,
        val json: String,
    )

    private class KaoriSqliteOpenHelper(
        context: Context,
        dbPath: String,
    ) : SQLiteOpenHelper(context, dbPath, null, KaoriDatabaseSchema.SCHEMA_VERSION) {
        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            db.enableWriteAheadLogging()
            if (!db.isReadOnly) {
                db.execSQL("PRAGMA synchronous=NORMAL")
                db.rawQuery("PRAGMA busy_timeout=5000", null).use { cursor ->
                    cursor.moveToFirst()
                }
            }
        }

        override fun onCreate(db: SQLiteDatabase) {
            KaoriDatabaseSchema.ALL_CREATE_STATEMENTS.forEach(db::execSQL)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            KaoriDatabaseSchema.ALL_CREATE_STATEMENTS.forEach(db::execSQL)
        }
    }
}

private fun SQLiteStatement.bindNullableString(index: Int, value: String?) {
    if (value == null) bindNull(index) else bindString(index, value)
}

private fun SQLiteStatement.bindNullableInt(index: Int, value: Int?) {
    if (value == null) bindNull(index) else bindLong(index, value.toLong())
}

private fun android.database.Cursor.getNullableString(index: Int): String? =
    if (isNull(index)) null else getString(index)
