package com.kaori.shared.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class OpenSubsonicExtensionDto(
    val name: String = "",
    val versions: List<Int> = emptyList(),
)

@Serializable
data class SubsonicErrorDto(
    val code: Int = 0,
    val message: String? = null,
    val helpUrl: String? = null,
)

@Serializable
data class SubsonicEnvelope(
    @SerialName("subsonic-response")
    val response: SubsonicResponseDto,
)

@Serializable
data class SubsonicResponseDto(
    val status: String = "unknown",
    val version: String = "",
    val type: String = "",
    val serverVersion: String = "",
    val openSubsonic: Boolean = false,
    val error: SubsonicErrorDto? = null,
    @SerialName("openSubsonicExtensions")
    val openSubsonicExtensions: List<OpenSubsonicExtensionDto> = emptyList(),
    @SerialName("albumList2")
    val albumList2: AlbumList2Dto? = null,
    val artists: ArtistsDto? = null,
    val artist: ArtistDto? = null,
    val album: AlbumDto? = null,
    val song: ChildDto? = null,
    @SerialName("topSongs")
    val topSongs: TopSongsDto? = null,
    val genres: GenresDto? = null,
    val playlists: PlaylistsDto? = null,
    val playlist: PlaylistDto? = null,
    @SerialName("searchResult3")
    val searchResult3: SearchResult3Dto? = null,
    @SerialName("starred2")
    val starred2: Starred2Dto? = null,
    @SerialName("lyricsList")
    val lyricsList: LyricsListDto? = null,
    val lyrics: LegacyLyricsDto? = null,
)

@Serializable
data class AlbumList2Dto(
    @SerialName("album")
    val albums: List<AlbumDto> = emptyList(),
)

@Serializable
data class ArtistsDto(
    val ignoredArticles: String = "",
    val index: List<ArtistIndexDto> = emptyList(),
)

@Serializable
data class ArtistIndexDto(
    val name: String = "",
    @SerialName("artist")
    val artists: List<ArtistDto> = emptyList(),
)

@Serializable
data class ArtistDto(
    val id: String = "",
    val name: String = "",
    val coverArt: String? = null,
    val albumCount: Int = 0,
    val artistImageUrl: String? = null,
    val starred: JsonElement? = null,
    @SerialName("album")
    val albums: List<AlbumDto> = emptyList(),
)

@Serializable
data class ArtistRefDto(
    val id: String = "",
    val name: String = "",
)

@Serializable
data class ContributorDto(
    val role: String = "",
    val subRole: String? = null,
    val artist: ArtistRefDto? = null,
    val name: String? = null,
    val artistId: String? = null,
)

@Serializable
data class ReplayGainDto(
    val trackGain: Double? = null,
    val albumGain: Double? = null,
    val trackPeak: Double? = null,
    val albumPeak: Double? = null,
    val baseGain: Double? = null,
    val fallbackGain: Double? = null,
)

@Serializable
data class DiscTitleDto(
    val disc: Int = 0,
    val title: String = "",
    val coverArt: String? = null,
)

@Serializable
data class AlbumDto(
    val id: String = "",
    val name: String = "",
    val version: String? = null,
    val artist: String? = null,
    val artistId: String? = null,
    val coverArt: String? = null,
    val songCount: Int = 0,
    val duration: Int = 0,
    val playCount: Long? = null,
    val created: String? = null,
    val year: Int? = null,
    val genre: String? = null,
    val starred: JsonElement? = null,
    val displayArtist: String? = null,
    val genres: List<ItemGenreDto> = emptyList(),
    @SerialName("song")
    val songs: List<ChildDto> = emptyList(),
    val artists: List<ArtistRefDto> = emptyList(),
    val discTitles: List<DiscTitleDto> = emptyList(),
)

@Serializable
data class ItemGenreDto(
    val name: String = "",
)

@Serializable
data class ChildDto(
    val id: String = "",
    val parent: String? = null,
    val isDir: Boolean = false,
    val title: String = "",
    val album: String? = null,
    val artist: String? = null,
    val track: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val coverArt: String? = null,
    val size: Long? = null,
    val contentType: String? = null,
    val suffix: String? = null,
    val duration: Int = 0,
    val bitRate: Int? = null,
    val bitDepth: Int? = null,
    val samplingRate: Int? = null,
    val channelCount: Int? = null,
    val discNumber: Int? = null,
    val starred: JsonElement? = null,
    val albumId: String? = null,
    val artistId: String? = null,
    val played: String? = null,
    val displayArtist: String? = null,
    val artists: List<ArtistRefDto> = emptyList(),
    val albumArtists: List<ArtistRefDto> = emptyList(),
    val contributors: List<ContributorDto> = emptyList(),
    val displayComposer: String? = null,
    val replayGain: ReplayGainDto? = null,
)

@Serializable
data class GenresDto(
    @SerialName("genre")
    val genres: List<GenreDto> = emptyList(),
)

@Serializable
data class GenreDto(
    val value: String = "",
    val songCount: Int = 0,
    val albumCount: Int = 0,
)

@Serializable
data class PlaylistsDto(
    @SerialName("playlist")
    val playlists: List<PlaylistDto> = emptyList(),
)

@Serializable
data class PlaylistDto(
    val id: String = "",
    val name: String = "",
    val comment: String? = null,
    val owner: String? = null,
    @SerialName("public")
    val isPublic: Boolean = false,
    val songCount: Int = 0,
    val duration: Int = 0,
    val coverArt: String? = null,
    @SerialName("entry")
    val entries: List<ChildDto> = emptyList(),
    val changed: String? = null,
    val created: String? = null,
    val readonly: Boolean = false,
)

@Serializable
data class TopSongsDto(
    @SerialName("song")
    val songs: List<ChildDto> = emptyList(),
)

@Serializable
data class SearchResult3Dto(
    @SerialName("artist")
    val artists: List<ArtistDto> = emptyList(),
    @SerialName("album")
    val albums: List<AlbumDto> = emptyList(),
    @SerialName("song")
    val songs: List<ChildDto> = emptyList(),
)

@Serializable
data class Starred2Dto(
    @SerialName("artist")
    val artists: List<ArtistDto> = emptyList(),
    @SerialName("album")
    val albums: List<AlbumDto> = emptyList(),
    @SerialName("song")
    val songs: List<ChildDto> = emptyList(),
)

@Serializable
data class LyricsListDto(
    @SerialName("structuredLyrics")
    val structuredLyrics: List<StructuredLyricsDto> = emptyList(),
)

@Serializable
data class StructuredLyricsDto(
    val displayArtist: String? = null,
    val displayTitle: String? = null,
    val lang: String? = null,
    val offset: Long? = null,
    val synced: Boolean = false,
    val kind: String? = null,
    @SerialName("line")
    val lines: List<LyricLineDto> = emptyList(),
)

@Serializable
data class LyricLineDto(
    val start: Long? = null,
    val end: Long? = null,
    val value: String = "",
)

@Serializable
data class LegacyLyricsDto(
    val artist: String? = null,
    val title: String? = null,
    val value: String? = null,
)
