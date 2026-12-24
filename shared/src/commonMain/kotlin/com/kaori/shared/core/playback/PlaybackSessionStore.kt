package com.kaori.shared.core.playback

import com.kaori.shared.core.data.KaoriSettingsStorage
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.ReplayGainInfo
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.KaoriJson
import com.kaori.shared.core.util.synchronizedBlock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

expect fun createPlaybackSessionStorage(): KaoriSettingsStorage

@Serializable
enum class PlaybackSourceType {
    Album,
    Playlist,
    Artist,
    Search,
}

@Serializable
data class PlaybackSource(
    val type: PlaybackSourceType,
    val id: String,
    val title: String,
    val isCatalogEntry: Boolean = true,
)

data class PlaybackSession(
    val activeServerId: String?,
    val queue: List<Track>,
    val currentTrackIndex: Int,
    val playbackSource: PlaybackSource? = null,
    val positionMillis: Long = 0L,
)

class PlaybackSessionStore(
    private val storage: KaoriSettingsStorage = createPlaybackSessionStorage(),
    coverUrlProvider: (String?, Int?) -> String? = { _, _ -> null },
) {
    private val lock = Any()
    private var coverUrlProvider: (String?, Int?) -> String? = coverUrlProvider

    fun updateCoverUrlProvider(provider: (String?, Int?) -> String?) {
        synchronizedBlock(lock) {
            coverUrlProvider = provider
        }
    }

    fun load(serverId: String? = null): PlaybackSession? = synchronizedBlock(lock) {
        val raw = storage.read()?.takeIf { it.isNotBlank() } ?: return@synchronizedBlock null
        val persisted = runCatching {
            KaoriJson.decodeFromString<PersistedPlaybackSession>(raw)
        }.getOrNull() ?: return@synchronizedBlock null
        if (serverId != null && persisted.activeServerId != serverId) {
            return@synchronizedBlock null
        }
        if (persisted.queue.isEmpty()) return@synchronizedBlock null
        val provider = coverUrlProvider
        PlaybackSession(
            activeServerId = persisted.activeServerId,
            queue = persisted.queue.map { it.toTrack(provider) },
            currentTrackIndex = persisted.currentTrackIndex,
            playbackSource = persisted.playbackSource,
            positionMillis = persisted.positionMillis.coerceAtLeast(0L),
        )
    }

    fun save(session: PlaybackSession) {
        val persisted = PersistedPlaybackSession(
            activeServerId = session.activeServerId,
            queue = session.queue.map { it.toPersisted() },
            currentTrackIndex = session.currentTrackIndex,
            playbackSource = session.playbackSource,
            positionMillis = session.positionMillis.coerceAtLeast(0L),
        )
        val encoded = KaoriJson.encodeToString(persisted)
        synchronizedBlock(lock) {
            runCatching { storage.write(encoded) }
        }
    }

    fun clear() {
        synchronizedBlock(lock) {
            runCatching { storage.write("{}") }
        }
    }
}

@Serializable
private data class PersistedPlaybackSession(
    val version: Int = 1,
    val activeServerId: String? = null,
    val queue: List<PersistedPlaybackTrack> = emptyList(),
    val currentTrackIndex: Int = -1,
    val playbackSource: PlaybackSource? = null,
    val positionMillis: Long = 0L,
)

@Serializable
private data class PersistedPlaybackTrack(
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
)

private fun PersistedPlaybackTrack.toTrack(
    provider: (String?, Int?) -> String?,
): Track {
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
        artworkUrl = coverId?.let { provider(it, 200) },
        highResArtworkUrl = coverId?.let { provider(it, 1000) },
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

private fun Track.toPersisted(): PersistedPlaybackTrack = PersistedPlaybackTrack(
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
