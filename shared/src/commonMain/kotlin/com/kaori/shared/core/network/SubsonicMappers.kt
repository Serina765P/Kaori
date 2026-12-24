package com.kaori.shared.core.network

import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.ArtistRef
import com.kaori.shared.core.model.Contributor
import com.kaori.shared.core.model.DiscTitle
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.LyricLine
import com.kaori.shared.core.model.Lyrics
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.ReplayGainInfo
import com.kaori.shared.core.model.Track
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

internal typealias CoverUrlBuilder = (String?, Int?) -> String?

internal fun JsonElement?.isStarred(): Boolean = when (this) {
    null, JsonNull -> false
    is JsonPrimitive -> when {
        isString -> content.isNotBlank()
        booleanOrNull != null -> booleanOrNull == true
        else -> content.isNotBlank() && content != "null" && content != "false"
    }
    else -> false
}

internal fun ChildDto.toDomain(coverUrl: CoverUrlBuilder): Track = Track(
    id = id,
    title = title,
    artist = artist.orEmpty(),
    artistId = artistId,
    album = album.orEmpty(),
    albumId = albumId,
    durationSeconds = duration.coerceAtLeast(0),
    year = year,
    genre = genre?.takeIf { it.isNotBlank() },
    trackNumber = track,
    discNumber = discNumber,
    coverArtId = coverArt,
    artworkUrl = coverUrl(coverArt, 200),
    highResArtworkUrl = coverUrl(coverArt, 1000),
    suffix = suffix,
    bitRate = bitRate,
    sampleRate = samplingRate,
    bitDepth = bitDepth,
    channels = channelCount,
    sizeBytes = size,
    starred = starred.isStarred(),
    contentType = contentType,
    displayArtist = displayArtist?.takeIf { it.isNotBlank() },
    artists = artists.map { it.toDomain() },
    albumArtists = albumArtists.map { it.toDomain() },
    contributors = contributors.map { it.toDomain() },
    displayComposer = displayComposer?.takeIf { it.isNotBlank() },
    replayGain = replayGain?.toDomain(),
)

internal fun ArtistRefDto.toDomain(): ArtistRef = ArtistRef(
    id = id,
    name = name,
)

internal fun ContributorDto.toDomain(): Contributor = Contributor(
    role = role,
    name = artist?.name?.takeIf { it.isNotBlank() } ?: name.orEmpty(),
    artistId = artist?.id?.takeIf { it.isNotBlank() } ?: artistId?.takeIf { it.isNotBlank() },
    subRole = subRole?.takeIf { it.isNotBlank() },
)

internal fun ReplayGainDto.toDomain(): ReplayGainInfo? {
    if (
        trackGain == null &&
        albumGain == null &&
        trackPeak == null &&
        albumPeak == null &&
        baseGain == null &&
        fallbackGain == null
    ) {
        return null
    }
    return ReplayGainInfo(
        trackGain = trackGain,
        albumGain = albumGain,
        trackPeak = trackPeak,
        albumPeak = albumPeak,
        baseGain = baseGain,
        fallbackGain = fallbackGain,
    )
}

internal fun DiscTitleDto.toDomain(coverUrl: CoverUrlBuilder): DiscTitle = DiscTitle(
    disc = disc,
    title = title,
    coverArtId = coverArt,
    artworkUrl = coverUrl(coverArt, 400),
)

internal fun AlbumDto.toDomain(coverUrl: CoverUrlBuilder): Album = Album(
    id = id,
    name = name,
    artist = displayArtist?.takeIf { it.isNotBlank() } ?: artist.orEmpty(),
    artistId = artistId,
    coverArtId = coverArt,
    artworkUrl = coverUrl(coverArt, 400),
    highResArtworkUrl = coverUrl(coverArt, 1000),
    songCount = songCount,
    durationSeconds = duration.coerceAtLeast(0),
    year = year,
    genre = genre?.takeIf { it.isNotBlank() } ?: genres.firstOrNull()?.name?.takeIf { it.isNotBlank() },
    starred = starred.isStarred(),
    playCount = playCount,
    created = created,
    tracks = songs.map { it.toDomain(coverUrl) },
    discTitles = discTitles.map { it.toDomain(coverUrl) },
    artists = artists.map { it.toDomain() },
    displayArtist = displayArtist?.takeIf { it.isNotBlank() },
)

internal fun ArtistDto.toDomain(coverUrl: CoverUrlBuilder): Artist = Artist(
    id = id,
    name = name,
    albumCount = albumCount,
    coverArtId = coverArt,
    artworkUrl = coverUrl(coverArt, 400) ?: artistImageUrl?.takeIf { it.isNotBlank() },
    starred = starred.isStarred(),
    albums = albums.map { it.toDomain(coverUrl) },
)

internal fun PlaylistDto.toDomain(coverUrl: CoverUrlBuilder): Playlist = Playlist(
    id = id,
    name = name,
    comment = comment?.takeIf { it.isNotBlank() },
    owner = owner?.takeIf { it.isNotBlank() },
    songCount = songCount,
    durationSeconds = duration.coerceAtLeast(0),
    isPublic = isPublic,
    coverArtId = coverArt,
    artworkUrl = coverUrl(coverArt, 400),
    tracks = entries.map { it.toDomain(coverUrl) },
    changed = changed?.takeIf { it.isNotBlank() },
    created = created?.takeIf { it.isNotBlank() },
    readonly = readonly,
)

internal fun GenreDto.toDomain(): Genre = Genre(
    name = value,
    songCount = songCount,
    albumCount = albumCount,
)

internal fun StructuredLyricsDto.toDomain(): Lyrics = Lyrics(
    lines = lines.map { line ->
        LyricLine(
            startMillis = line.start,
            endMillis = line.end,
            text = line.value,
        )
    },
    synced = synced,
    language = lang?.takeIf { it.isNotBlank() && it != "xxx" },
    displayTitle = displayTitle?.takeIf { it.isNotBlank() },
    displayArtist = displayArtist?.takeIf { it.isNotBlank() },
    offsetMillis = offset ?: 0L,
    structured = true,
)

internal fun LegacyLyricsDto.toDomain(): Lyrics? {
    val text = value?.takeIf { it.isNotBlank() } ?: return null
    return Lyrics(
        lines = text.split('\n').map { LyricLine(text = it) },
        synced = false,
        displayTitle = title?.takeIf { it.isNotBlank() },
        displayArtist = artist?.takeIf { it.isNotBlank() },
        structured = false,
    )
}

internal fun List<StructuredLyricsDto>.pickBestLyrics(): Lyrics? {
    if (isEmpty()) return null
    val candidates = filter { it.lines.isNotEmpty() }
    if (candidates.isEmpty()) return null
    val best = candidates.firstOrNull { it.kind == "main" && it.synced }
        ?: candidates.firstOrNull { it.synced }
        ?: candidates.firstOrNull { it.kind == "main" }
        ?: candidates.first()
    return best.toDomain()
}
