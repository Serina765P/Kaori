package com.kaori.shared.core.db

import com.kaori.shared.core.index.ContributorIndex
import com.kaori.shared.core.index.LibraryCatalogStore
import com.kaori.shared.core.playback.currentEpochMillis

data class KaoriMigrationResult(
    val migrated: Boolean,
    val catalogMigrated: Boolean = false,
    val tracksMigrated: Int = 0,
    val indexedAlbumsMigrated: Int = 0,
)

object KaoriDatabaseMigrator {
    const val META_MIGRATED_JSON_V1 = "migrated_json_v1"
    private const val TRACK_BATCH_SIZE = 500

    fun serverMigrationKey(serverId: String): String = "$META_MIGRATED_JSON_V1:$serverId"

    /**
     * One-time idempotent migration from legacy JSON stores into [KaoriDatabase].
     * Legacy JSON files are intentionally left untouched as a rollback fallback.
     */
    fun migrateIfNeeded(
        database: KaoriDatabase,
        serverId: String,
        libraryCatalogStore: LibraryCatalogStore? = null,
        contributorIndex: ContributorIndex? = null,
        nowMillis: Long = currentEpochMillis(),
    ): KaoriMigrationResult {
        if (serverId.isBlank()) return KaoriMigrationResult(migrated = false)
        if (database.getMeta(META_MIGRATED_JSON_V1) == "true") {
            return KaoriMigrationResult(migrated = false)
        }
        val serverKey = serverMigrationKey(serverId)
        if (database.getMeta(serverKey) == "true") {
            return KaoriMigrationResult(migrated = false)
        }

        var catalogMigrated = false
        var tracksMigrated = 0
        var indexedAlbumsMigrated = 0

        val legacyCatalog = libraryCatalogStore?.load(serverId) { _, _ -> null }
        if (legacyCatalog != null && !legacyCatalog.isEmpty && database.loadCatalog(serverId).isEmpty) {
            database.saveCatalog(
                serverId = serverId,
                albums = legacyCatalog.albums,
                artists = legacyCatalog.artists,
                playlists = legacyCatalog.playlists,
                genres = legacyCatalog.genres,
                updatedAtMillis = nowMillis,
            )
            catalogMigrated = true
        }

        val legacyIndex = contributorIndex?.exportSnapshot(serverId, includeCoverUrls = false)
        if (legacyIndex != null) {
            if (legacyIndex.tracks.isNotEmpty()) {
                legacyIndex.tracks.chunked(TRACK_BATCH_SIZE).forEach { chunk ->
                    val records = chunk.map { it.toIndexedTrackRecord(indexedAtMillis = nowMillis) }
                    database.upsertTracks(serverId, records)
                }
                tracksMigrated = legacyIndex.tracks.size
            }
            if (legacyIndex.indexedAlbumIds.isNotEmpty()) {
                database.markAlbumsIndexed(serverId, legacyIndex.indexedAlbumIds)
                indexedAlbumsMigrated = legacyIndex.indexedAlbumIds.size
            }
        }

        database.setMeta(serverKey, "true")
        return KaoriMigrationResult(
            migrated = true,
            catalogMigrated = catalogMigrated,
            tracksMigrated = tracksMigrated,
            indexedAlbumsMigrated = indexedAlbumsMigrated,
        )
    }
}
