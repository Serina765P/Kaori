package com.kaori.shared.core.index

import com.kaori.shared.core.data.KaoriSettingsStorage
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.ReplayGainInfo
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.KaoriJson
import com.kaori.shared.core.util.synchronizedBlock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

expect fun createContributorIndexStorage(): KaoriSettingsStorage

@Serializable
data class IndexedTrack(
    val id: String,
    val title: String = "",
    val artist: String = "",
    val displayArtist: String? = null,
    val album: String = "",
    val albumId: String? = null,
    val durationSeconds: Int = 0,
    val year: Int? = null,
    val genre: String? = null,
    val coverArtId: String? = null,
    val suffix: String? = null,
    val bitRate: Int? = null,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
    val channels: Int? = null,
    val starred: Boolean = false,
    val idols: List<ArtistRef> = emptyList(),
    val performers: List<Contributor> = emptyList(),
    val composers: List<Contributor> = emptyList(),
    val lyricists: List<Contributor> = emptyList(),
    val arrangers: List<Contributor> = emptyList(),
    val others: List<Contributor> = emptyList(),
    val discNumber: Int? = null,
    val trackNumber: Int? = null,
    val replayGain: ReplayGainInfo? = null,
)

data class CreditMatch(
    val track: Track,
    val matchedRoles: Set<String>,
)

data class ContributorIndexStats(
    val trackCount: Int = 0,
    val personCount: Int = 0,
    val indexedAlbumIds: Set<String> = emptySet(),
)

data class ContributorServerSnapshot(
    val tracks: List<Track> = emptyList(),
    val indexedAlbumIds: Set<String> = emptySet(),
)

@Serializable
private data class ContributorIndexSnapshot(
    val version: Int = 1,
    val servers: Map<String, PersistedServerIndex> = emptyMap(),
)

@Serializable
private data class PersistedServerIndex(
    val tracks: List<IndexedTrack> = emptyList(),
    val indexedAlbumIds: Set<String> = emptySet(),
)

class ContributorIndex(
    private val storage: KaoriSettingsStorage = createContributorIndexStorage(),
    coverUrlProvider: (String?, Int?) -> String? = { _, _ -> null },
    highResCoverUrlBuilder: ((String?, Int?) -> String?)? = null,
) {
    private val lock = Any()
    private var loaded = false
    private var dirty = false
    private var coverUrlProvider: (String?, Int?) -> String? = coverUrlProvider
    private var highResCoverUrlProvider: (String?, Int?) -> String? =
        highResCoverUrlBuilder ?: coverUrlProvider
    private val usesDefaultHighResProvider: Boolean = highResCoverUrlBuilder == null
    private val serverStates = LinkedHashMap<String, ServerState>()
    private val inverted = LinkedHashMap<String, MutableMap<String, MutableMap<String, MutableSet<String>>>>()

    fun updateCoverUrlProvider(provider: (String?, Int?) -> String?) {
        synchronizedBlock(lock) {
            coverUrlProvider = provider
            if (usesDefaultHighResProvider) {
                highResCoverUrlProvider = provider
            }
        }
    }

    fun upsertTracks(serverId: String, tracks: List<Track>, persist: Boolean = true) {
        if (serverId.isBlank() || tracks.isEmpty()) return
        synchronizedBlock(lock) {
            ensureLoadedLocked()
            val state = serverStates.getOrPut(serverId) { ServerState() }
            val personIndex = inverted.getOrPut(serverId) { LinkedHashMap() }
            var changed = false
            tracks.forEach { track ->
                if (track.id.isBlank()) return@forEach
                val summary = track.toIndexedTrack()
                val previous = state.tracks.put(summary.id, summary)
                if (previous != null) {
                    removeIndexedTrackFromInverted(personIndex, previous)
                }
                addIndexedTrackToInverted(personIndex, summary)
                changed = true
            }
            if (changed) {
                dirty = true
                if (persist) persistLocked()
            }
        }
    }

    fun searchByQuery(serverId: String, query: String): List<CreditMatch> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val normalizedQuery = trimmed.lowercase()
        return synchronizedBlock(lock) {
            ensureLoadedLocked()
            val state = serverStates[serverId] ?: return@synchronizedBlock emptyList()
            val personIndex = inverted[serverId].orEmpty()
            val rolesByTrack = HashMap<String, MutableSet<String>>()
            personIndex.forEach { (person, roles) ->
                if (person.contains(normalizedQuery)) {
                    roles.forEach { (role, trackIds) ->
                        trackIds.forEach { trackId ->
                            rolesByTrack.getOrPut(trackId) { LinkedHashSet() }.add(role)
                        }
                    }
                }
            }
            val results = ArrayList<CreditMatch>()
            state.tracks.values.forEach { track ->
                val matchedRoles = rolesByTrack[track.id]
                val textMatched = track.title.contains(trimmed, ignoreCase = true) ||
                    track.album.contains(trimmed, ignoreCase = true)
                if (matchedRoles != null || textMatched) {
                    results += CreditMatch(
                        track = track.toTrack(),
                        matchedRoles = matchedRoles?.toSet() ?: emptySet(),
                    )
                }
            }
            results
        }
    }

    fun searchTracksByQuery(serverId: String, query: String): List<Track> =
        searchByQuery(serverId, query).map { it.track }

    fun findByPerson(serverId: String, name: String, role: String? = null): List<Track> {
        val normalizedName = normalizePerson(name)
        if (normalizedName.isEmpty()) return emptyList()
        return synchronizedBlock(lock) {
            ensureLoadedLocked()
            val state = serverStates[serverId] ?: return@synchronizedBlock emptyList()
            val roles = inverted[serverId]?.get(normalizedName) ?: return@synchronizedBlock emptyList()
            val roleFilter = resolveRoleFilter(role)
            if (roleFilter != null && roleFilter.isEmpty()) return@synchronizedBlock emptyList()
            val matchingIds = LinkedHashSet<String>()
            roles.forEach { (roleKey, trackIds) ->
                if (roleFilter == null || roleKey in roleFilter) {
                    matchingIds.addAll(trackIds)
                }
            }
            if (matchingIds.isEmpty()) return@synchronizedBlock emptyList()
            state.tracks.values
                .filter { it.id in matchingIds }
                .map { it.toTrack() }
        }
    }

    fun findCreditMatchesByPerson(serverId: String, name: String): List<CreditMatch> {
        val normalizedName = normalizePerson(name)
        if (normalizedName.isEmpty()) return emptyList()
        return synchronizedBlock(lock) {
            ensureLoadedLocked()
            val state = serverStates[serverId] ?: return@synchronizedBlock emptyList()
            val roles = inverted[serverId]?.get(normalizedName) ?: return@synchronizedBlock emptyList()
            val rolesByTrack = HashMap<String, MutableSet<String>>()
            roles.forEach { (roleKey, trackIds) ->
                trackIds.forEach { trackId ->
                    rolesByTrack.getOrPut(trackId) { LinkedHashSet() }.add(roleKey)
                }
            }
            if (rolesByTrack.isEmpty()) return@synchronizedBlock emptyList()
            state.tracks.values
                .filter { it.id in rolesByTrack }
                .map { track ->
                    CreditMatch(
                        track = track.toTrack(),
                        matchedRoles = rolesByTrack[track.id]?.toSet() ?: emptySet(),
                    )
                }
        }
    }

    fun exportSnapshot(
        serverId: String,
        includeCoverUrls: Boolean = true,
    ): ContributorServerSnapshot {
        if (serverId.isBlank()) return ContributorServerSnapshot()
        return synchronizedBlock(lock) {
            ensureLoadedLocked()
            val state = serverStates[serverId] ?: return@synchronizedBlock ContributorServerSnapshot()
            ContributorServerSnapshot(
                tracks = state.tracks.values.map { it.toTrack(includeCoverUrls = includeCoverUrls) },
                indexedAlbumIds = state.indexedAlbumIds.toSet(),
            )
        }
    }

    fun stats(serverId: String): ContributorIndexStats = synchronizedBlock(lock) {
        ensureLoadedLocked()
        val state = serverStates[serverId]
        if (state == null) {
            ContributorIndexStats(
                trackCount = 0,
                personCount = 0,
                indexedAlbumIds = emptySet(),
            )
        } else {
            ContributorIndexStats(
                trackCount = state.tracks.size,
                personCount = inverted[serverId]?.size ?: 0,
                indexedAlbumIds = state.indexedAlbumIds.toSet(),
            )
        }
    }

    fun markAlbumIndexed(serverId: String, albumId: String, persist: Boolean = true) {
        if (serverId.isBlank() || albumId.isBlank()) return
        synchronizedBlock(lock) {
            ensureLoadedLocked()
            val state = serverStates.getOrPut(serverId) { ServerState() }
            if (state.indexedAlbumIds.add(albumId)) {
                dirty = true
                if (persist) persistLocked()
            }
        }
    }

    fun clearIndexedAlbumIds(serverId: String) {
        if (serverId.isBlank()) return
        synchronizedBlock(lock) {
            ensureLoadedLocked()
            val state = serverStates[serverId] ?: return@synchronizedBlock
            if (state.indexedAlbumIds.isNotEmpty()) {
                state.indexedAlbumIds.clear()
                dirty = true
                persistLocked()
            }
        }
    }

    fun flush() {
        synchronizedBlock(lock) {
            if (loaded && dirty) {
                persistLocked()
            }
        }
    }

    fun clearServer(serverId: String) {
        synchronizedBlock(lock) {
            ensureLoadedLocked()
            val removed = serverStates.remove(serverId)
            inverted.remove(serverId)
            if (removed != null) {
                persistLocked()
            }
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        dirty = false
        val raw = storage.read()?.takeIf { it.isNotBlank() } ?: return
        val snapshot = runCatching {
            KaoriJson.decodeFromString<ContributorIndexSnapshot>(raw)
        }.getOrNull() ?: return
        snapshot.servers.forEach { (serverId, persisted) ->
            val state = ServerState()
            persisted.tracks.forEach { indexed ->
                if (indexed.id.isNotBlank()) {
                    state.tracks[indexed.id] = indexed
                }
            }
            state.indexedAlbumIds.addAll(persisted.indexedAlbumIds)
            serverStates[serverId] = state
            val personIndex = LinkedHashMap<String, MutableMap<String, MutableSet<String>>>()
            state.tracks.values.forEach { addIndexedTrackToInverted(personIndex, it) }
            inverted[serverId] = personIndex
        }
    }

    private fun persistLocked() {
        val snapshot = ContributorIndexSnapshot(
            servers = serverStates.mapValues { (_, state) ->
                PersistedServerIndex(
                    tracks = state.tracks.values.toList(),
                    indexedAlbumIds = state.indexedAlbumIds.toSet(),
                )
            },
        )
        val encoded = KaoriJson.encodeToString(snapshot)
        if (runCatching { storage.write(encoded) }.isSuccess) {
            dirty = false
        }
    }

    private fun addIndexedTrackToInverted(
        personIndex: MutableMap<String, MutableMap<String, MutableSet<String>>>,
        track: IndexedTrack,
    ) {
        addPersons(personIndex, ROLE_IDOL, track.idols.map { it.name }, track.id)
        addPersons(personIndex, ROLE_PERFORMER, track.performers.map { it.name }, track.id)
        addPersons(personIndex, ROLE_COMPOSER, track.composers.map { it.name }, track.id)
        addPersons(personIndex, ROLE_LYRICIST, track.lyricists.map { it.name }, track.id)
        addPersons(personIndex, ROLE_ARRANGER, track.arrangers.map { it.name }, track.id)
        addPersons(personIndex, ROLE_OTHER, track.others.map { it.name }, track.id)
    }

    private fun removeIndexedTrackFromInverted(
        personIndex: MutableMap<String, MutableMap<String, MutableSet<String>>>,
        track: IndexedTrack,
    ) {
        removePersons(personIndex, ROLE_IDOL, track.idols.map { it.name }, track.id)
        removePersons(personIndex, ROLE_PERFORMER, track.performers.map { it.name }, track.id)
        removePersons(personIndex, ROLE_COMPOSER, track.composers.map { it.name }, track.id)
        removePersons(personIndex, ROLE_LYRICIST, track.lyricists.map { it.name }, track.id)
        removePersons(personIndex, ROLE_ARRANGER, track.arrangers.map { it.name }, track.id)
        removePersons(personIndex, ROLE_OTHER, track.others.map { it.name }, track.id)
    }

    private fun addPersons(
        personIndex: MutableMap<String, MutableMap<String, MutableSet<String>>>,
        role: String,
        names: List<String>,
        trackId: String,
    ) {
        names.forEach { name ->
            val key = normalizePerson(name)
            if (key.isEmpty()) return@forEach
            personIndex.getOrPut(key) { LinkedHashMap() }
                .getOrPut(role) { LinkedHashSet() }
                .add(trackId)
        }
    }

    private fun removePersons(
        personIndex: MutableMap<String, MutableMap<String, MutableSet<String>>>,
        role: String,
        names: List<String>,
        trackId: String,
    ) {
        names.forEach { name ->
            val key = normalizePerson(name)
            if (key.isEmpty()) return@forEach
            val roles = personIndex[key] ?: return@forEach
            val trackIds = roles[role] ?: return@forEach
            trackIds.remove(trackId)
            if (trackIds.isEmpty()) roles.remove(role)
            if (roles.isEmpty()) personIndex.remove(key)
        }
    }

    private fun IndexedTrack.toTrack(includeCoverUrls: Boolean = true): Track {
        val coverId = coverArtId?.takeIf { it.isNotBlank() }
        return Track(
            id = id,
            title = title,
            artist = artist,
            album = album,
            albumId = albumId,
            durationSeconds = durationSeconds,
            year = year,
            genre = genre,
            trackNumber = trackNumber,
            discNumber = discNumber,
            coverArtId = coverArtId,
            artworkUrl = if (includeCoverUrls) coverId?.let { coverUrlProvider(it, 200) } else null,
            highResArtworkUrl = if (includeCoverUrls) coverId?.let { highResCoverUrlProvider(it, 1000) } else null,
            suffix = suffix,
            bitRate = bitRate,
            sampleRate = sampleRate,
            bitDepth = bitDepth,
            channels = channels,
            starred = starred,
            displayArtist = displayArtist,
            artists = idols,
            contributors = performers + composers + lyricists + arrangers + others,
            replayGain = replayGain,
        )
    }

    private fun Track.toIndexedTrack(): IndexedTrack {
        val credits = creditGroups()
        return IndexedTrack(
            id = id,
            title = title,
            artist = artist,
            displayArtist = displayArtist,
            album = album,
            albumId = albumId,
            durationSeconds = durationSeconds,
            year = year,
            genre = genre,
            coverArtId = coverArtId,
            suffix = suffix,
            bitRate = bitRate,
            bitDepth = bitDepth,
            sampleRate = sampleRate,
            channels = channels,
            starred = starred,
            idols = credits.idols,
            performers = credits.performers,
            composers = credits.composers,
            lyricists = credits.lyricists,
            arrangers = credits.arrangers,
            others = credits.others,
            discNumber = discNumber,
            trackNumber = trackNumber,
            replayGain = replayGain,
        )
    }

    private fun resolveRoleFilter(role: String?): Set<String>? {
        val normalized = role?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty()) return null
        return when (normalized) {
            "idol", "idols", "artist", "artists" -> setOf(ROLE_IDOL)
            "performer", "performers", "voice", "voiceactor", "voice_actor" -> setOf(ROLE_PERFORMER)
            "composer", "composers" -> setOf(ROLE_COMPOSER)
            "lyricist", "lyricists", "lyric" -> setOf(ROLE_LYRICIST)
            "arranger", "arrangers" -> setOf(ROLE_ARRANGER)
            "other", "others" -> setOf(ROLE_OTHER)
            else -> emptySet()
        }
    }

    private fun normalizePerson(name: String): String = name.trim().lowercase()

    private class ServerState {
        val tracks = LinkedHashMap<String, IndexedTrack>()
        val indexedAlbumIds = LinkedHashSet<String>()
    }

    companion object {
        const val ROLE_IDOL = "idol"
        const val ROLE_PERFORMER = "performer"
        const val ROLE_COMPOSER = "composer"
        const val ROLE_LYRICIST = "lyricist"
        const val ROLE_ARRANGER = "arranger"
        const val ROLE_OTHER = "other"
    }
}
