package com.kaori.shared.core.network

import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Artist
import com.kaori.shared.core.model.Genre
import com.kaori.shared.core.model.Lyrics
import com.kaori.shared.core.model.Playlist
import com.kaori.shared.core.model.SearchResult
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.playback.StreamInfo
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.request.prepareHead
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import kotlinx.coroutines.CancellationException

enum class AlbumListType(val apiValue: String) {
    Random("random"),
    Newest("newest"),
    Frequent("frequent"),
    Recent("recent"),
    Starred("starred"),
    AlphabeticalByName("alphabeticalByName"),
    AlphabeticalByArtist("alphabeticalByArtist"),
    ByYear("byYear"),
    ByGenre("byGenre"),
}

data class ServerPingInfo(
    val version: String,
    val type: String,
    val serverVersion: String,
    val openSubsonic: Boolean,
)

data class StarredResult(
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
)

data class ServerConnectionInfo(
    val apiVersion: String,
    val serverType: String,
    val serverVersion: String,
    val openSubsonic: Boolean,
    val extensions: List<OpenSubsonicExtensionDto> = emptyList(),
) {
    val supportsSongLyrics: Boolean
        get() = extensions.any { it.name == "songLyrics" && 1 in it.versions }

    val supportsApiKeyAuth: Boolean
        get() = extensions.any { it.name == "apiKeyAuthentication" && 1 in it.versions }

    val supportsPlaybackReport: Boolean
        get() = extensions.any {
            it.name.equals("playbackReport", ignoreCase = true) ||
                it.name.equals("reportPlayback", ignoreCase = true)
        }
}

sealed interface ConnectionTestResult {
    data class Success(val info: ServerConnectionInfo) : ConnectionTestResult
    data class Failure(val message: String, val code: Int? = null) : ConnectionTestResult
}

class OpenSubsonicClient(
    baseUrl: String,
    private val auth: SubsonicAuth,
    private val httpClient: HttpClient = createKaoriHttpClient(),
    private val saltProvider: () -> String = { SubsonicAuth.generateSalt() },
) {
    private val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')
    private val coverArtSalt: String by lazy { saltProvider() }
    private val streamSalt: String by lazy { saltProvider() }

    suspend fun getOpenSubsonicExtensions(): List<OpenSubsonicExtensionDto> =
        execute("getOpenSubsonicExtensions", authenticated = false).openSubsonicExtensions

    suspend fun ping(): ServerPingInfo {
        val payload = execute("ping")
        return ServerPingInfo(
            version = payload.version,
            type = payload.type,
            serverVersion = payload.serverVersion,
            openSubsonic = payload.openSubsonic,
        )
    }

    suspend fun testConnection(): ConnectionTestResult {
        val extensions = try {
            getOpenSubsonicExtensions()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        return try {
            val info = ping()
            ConnectionTestResult.Success(
                ServerConnectionInfo(
                    apiVersion = info.version,
                    serverType = info.type,
                    serverVersion = info.serverVersion,
                    openSubsonic = info.openSubsonic,
                    extensions = extensions,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: SubsonicException) {
            ConnectionTestResult.Failure(e.message ?: "无法连接服务器", e.apiCode)
        } catch (e: Exception) {
            ConnectionTestResult.Failure(e.message ?: "无法连接服务器")
        }
    }

    suspend fun getAlbumList2(
        type: AlbumListType,
        size: Int = 20,
        offset: Int = 0,
        fromYear: Int? = null,
        toYear: Int? = null,
        genre: String? = null,
    ): List<Album> {
        val params = buildList {
            add("type" to type.apiValue)
            add("size" to size.coerceIn(1, 500).toString())
            add("offset" to offset.coerceAtLeast(0).toString())
            fromYear?.let { add("fromYear" to it.toString()) }
            toYear?.let { add("toYear" to it.toString()) }
            genre?.takeIf { it.isNotBlank() }?.let { add("genre" to it) }
        }
        val payload = execute("getAlbumList2", params)
        return payload.albumList2?.albums.orEmpty().map { it.toDomain(coverUrlBuilder) }
    }

    suspend fun getAllAlbums(pageSize: Int = 500): List<Album> {
        val effectivePageSize = pageSize.coerceIn(1, 500)
        val collected = LinkedHashMap<String, Album>()
        var offset = 0
        var pageCount = 0
        while (pageCount < MAX_ALBUM_PAGES) {
            val batch = getAlbumList2(
                type = AlbumListType.AlphabeticalByName,
                size = effectivePageSize,
                offset = offset,
            )
            if (batch.isEmpty()) break
            var added = 0
            batch.forEach { album ->
                if (album.id.isNotBlank() && collected.put(album.id, album) == null) {
                    added++
                }
            }
            offset += batch.size
            pageCount++
            if (batch.size < effectivePageSize || added == 0) break
        }
        return collected.values.toList()
    }

    suspend fun getArtists(): List<Artist> {
        val payload = execute("getArtists")
        return payload.artists?.index?.flatMap { it.artists }.orEmpty().map { it.toDomain(coverUrlBuilder) }
    }

    suspend fun getArtist(id: String): Artist {
        val payload = execute("getArtist", listOf("id" to id))
        val artist = payload.artist ?: throw SubsonicProtocolException()
        return artist.toDomain(coverUrlBuilder)
    }

    suspend fun getAlbum(id: String): Album {
        val payload = execute("getAlbum", listOf("id" to id))
        val album = payload.album ?: throw SubsonicProtocolException()
        return album.toDomain(coverUrlBuilder)
    }

    suspend fun getSong(id: String): Track {
        val payload = execute("getSong", listOf("id" to id))
        val song = payload.song ?: throw SubsonicProtocolException()
        return song.toDomain(coverUrlBuilder)
    }

    suspend fun getTopSongs(artist: String, count: Int = 20): List<Track> {
        val payload = execute(
            "getTopSongs",
            listOf(
                "artist" to artist,
                "count" to count.coerceAtLeast(1).toString(),
            ),
        )
        return payload.topSongs?.songs.orEmpty().map { it.toDomain(coverUrlBuilder) }
    }

    suspend fun getGenres(): List<Genre> {
        val payload = execute("getGenres")
        return payload.genres?.genres.orEmpty().map { it.toDomain() }
    }

    suspend fun getPlaylists(): List<Playlist> {
        val payload = execute("getPlaylists")
        return payload.playlists?.playlists.orEmpty().map { it.toDomain(coverUrlBuilder) }
    }

    suspend fun getPlaylist(id: String): Playlist {
        val payload = execute("getPlaylist", listOf("id" to id))
        val playlist = payload.playlist ?: throw SubsonicProtocolException()
        return playlist.toDomain(coverUrlBuilder)
    }

    suspend fun createPlaylist(name: String, songIds: List<String> = emptyList()): Playlist? {
        val params = buildList {
            add("name" to name)
            songIds.forEach { add("songId" to it) }
        }
        val payload = execute("createPlaylist", params)
        return payload.playlist?.toDomain(coverUrlBuilder)
    }

    suspend fun updatePlaylist(
        playlistId: String,
        name: String? = null,
        comment: String? = null,
        isPublic: Boolean? = null,
        songIdsToAdd: List<String> = emptyList(),
        songIndexesToRemove: List<Int> = emptyList(),
    ) {
        val params = buildList {
            add("playlistId" to playlistId)
            name?.let { add("name" to it) }
            comment?.let { add("comment" to it) }
            isPublic?.let { add("public" to it.toString()) }
            songIdsToAdd.forEach { add("songIdToAdd" to it) }
            songIndexesToRemove.forEach { add("songIndexToRemove" to it.toString()) }
        }
        execute("updatePlaylist", params)
    }

    suspend fun deletePlaylist(playlistId: String) {
        execute("deletePlaylist", listOf("id" to playlistId))
    }

    suspend fun search3(
        query: String,
        artistCount: Int = 8,
        albumCount: Int = 20,
        songCount: Int = 40,
        artistOffset: Int = 0,
        albumOffset: Int = 0,
        songOffset: Int = 0,
    ): SearchResult {
        if (query.isBlank()) return SearchResult()
        val params = listOf(
            "query" to query,
            "artistCount" to artistCount.coerceAtLeast(0).toString(),
            "artistOffset" to artistOffset.coerceAtLeast(0).toString(),
            "albumCount" to albumCount.coerceAtLeast(0).toString(),
            "albumOffset" to albumOffset.coerceAtLeast(0).toString(),
            "songCount" to songCount.coerceAtLeast(0).toString(),
            "songOffset" to songOffset.coerceAtLeast(0).toString(),
        )
        val payload = execute("search3", params)
        val result = payload.searchResult3
        return SearchResult(
            tracks = result?.songs.orEmpty().map { it.toDomain(coverUrlBuilder) },
            albums = result?.albums.orEmpty().map { it.toDomain(coverUrlBuilder) },
            artists = result?.artists.orEmpty().map { it.toDomain(coverUrlBuilder) },
        )
    }

    suspend fun star(
        songIds: List<String> = emptyList(),
        albumIds: List<String> = emptyList(),
        artistIds: List<String> = emptyList(),
    ) {
        modifyStar("star", songIds, albumIds, artistIds)
    }

    suspend fun unstar(
        songIds: List<String> = emptyList(),
        albumIds: List<String> = emptyList(),
        artistIds: List<String> = emptyList(),
    ) {
        modifyStar("unstar", songIds, albumIds, artistIds)
    }

    suspend fun getStarred2(): StarredResult {
        val payload = execute("getStarred2")
        val starred = payload.starred2
        return StarredResult(
            tracks = starred?.songs.orEmpty().map { it.toDomain(coverUrlBuilder) },
            albums = starred?.albums.orEmpty().map { it.toDomain(coverUrlBuilder) },
            artists = starred?.artists.orEmpty().map { it.toDomain(coverUrlBuilder) },
        )
    }

    suspend fun getLyricsBySongId(
        songId: String,
        artist: String? = null,
        title: String? = null,
    ): Lyrics? {
        val structured = try {
            val payload = execute("getLyricsBySongId", listOf("id" to songId))
            payload.lyricsList?.structuredLyrics?.pickBestLyrics()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SubsonicApiException) {
            if (e.isCredentialError) throw e
            null
        } catch (_: SubsonicHttpException) {
            null
        }

        if (structured != null) return structured
        if (!artist.isNullOrBlank() && !title.isNullOrBlank()) {
            return getLyrics(artist, title)
        }
        return null
    }

    suspend fun getLyrics(artist: String, title: String): Lyrics? {
        val payload = execute("getLyrics", listOf("artist" to artist, "title" to title))
        return payload.lyrics?.toDomain()
    }

    fun coverArtUrl(coverArtId: String?, size: Int? = null): String? {
        val id = coverArtId?.takeIf { it.isNotBlank() } ?: return null
        val params = buildList {
            add("id" to id)
            size?.let { add("size" to it.coerceAtLeast(1).toString()) }
        }
        return buildUrl("getCoverArt", params, authenticated = true, overrideSaltProvider = { coverArtSalt })
    }

    fun streamUrl(
        id: String,
        timeOffsetSeconds: Int? = null,
        maxBitRate: Int? = null,
        format: String? = null,
        estimateContentLength: Boolean? = null,
    ): String {
        val params = buildList {
            add("id" to id)
            timeOffsetSeconds?.let { add("timeOffset" to it.coerceAtLeast(0).toString()) }
            maxBitRate?.let { add("maxBitRate" to it.toString()) }
            format?.takeIf { it.isNotBlank() }?.let { add("format" to it) }
            estimateContentLength?.let { add("estimateContentLength" to it.toString()) }
        }
        return buildUrl("stream", params, authenticated = true, overrideSaltProvider = { streamSalt })
    }

    suspend fun probeStream(
        id: String,
        maxBitRate: Int? = null,
        format: String? = null,
    ): StreamInfo {
        val url = streamUrl(id = id, maxBitRate = maxBitRate, format = format)
        val head = try {
            httpClient.prepareHead(url).execute { response ->
                val status = response.status.value
                when {
                    status == 405 || status == 501 -> ProbeHeadOutcome.Fallback
                    status == 401 || status == 403 -> throw SubsonicHttpException(status)
                    status !in 200..299 -> throw SubsonicHttpException(status)
                    response.isJsonResponse() -> throwJsonStreamError(response.bodyAsText())
                    else -> ProbeHeadOutcome.Success(parseStreamInfo(url, response, status))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SubsonicException) {
            throw e
        } catch (e: Exception) {
            throw SubsonicNetworkException(cause = e)
        }

        if (head is ProbeHeadOutcome.Success) return head.info

        return try {
            httpClient.prepareGet(url) {
                header(HttpHeaders.Range, "bytes=0-0")
            }.execute { response ->
                val status = response.status.value
                when {
                    status == 401 || status == 403 -> throw SubsonicHttpException(status)
                    status !in 200..299 -> throw SubsonicHttpException(status)
                    response.isJsonResponse() -> throwJsonStreamError(response.bodyAsText())
                    else -> parseStreamInfo(url, response, status)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SubsonicException) {
            throw e
        } catch (e: Exception) {
            throw SubsonicNetworkException(cause = e)
        }
    }

    suspend fun scrobble(
        id: String,
        submission: Boolean = true,
        timeMillis: Long? = null,
    ) {
        val params = buildList {
            add("id" to id)
            add("submission" to submission.toString())
            timeMillis?.let { add("time" to it.toString()) }
        }
        execute("scrobble", params)
    }

    suspend fun reportPlayback(
        id: String,
        positionMillis: Long,
        state: String,
        ignoreScrobble: Boolean = true,
    ) {
        val params = buildList {
            add("id" to id)
            add("position" to positionMillis.toString())
            add("state" to state)
            add("ignoreScrobble" to ignoreScrobble.toString())
        }
        execute("reportPlayback", params)
    }

    private val coverUrlBuilder: CoverUrlBuilder = { id, size -> coverArtUrl(id, size) }

    private suspend fun modifyStar(
        endpoint: String,
        songIds: List<String>,
        albumIds: List<String>,
        artistIds: List<String>,
    ) {
        val params = buildList {
            songIds.forEach { add("id" to it) }
            albumIds.forEach { add("albumId" to it) }
            artistIds.forEach { add("artistId" to it) }
        }
        if (params.isEmpty()) return
        execute(endpoint, params)
    }

    private fun buildUrl(
        endpoint: String,
        extraParameters: List<Pair<String, String>> = emptyList(),
        authenticated: Boolean = true,
        overrideSaltProvider: (() -> String)? = null,
    ): String {
        val builder = URLBuilder("$normalizedBaseUrl/rest/$endpoint")
        if (authenticated) {
            SubsonicAuth.queryParameters(auth, overrideSaltProvider ?: saltProvider).forEach { (key, value) ->
                builder.parameters.append(key, value)
            }
        }
        builder.parameters.append("v", API_VERSION)
        builder.parameters.append("c", CLIENT_NAME)
        builder.parameters.append("f", "json")
        extraParameters.forEach { (key, value) ->
            builder.parameters.append(key, value)
        }
        return builder.buildString()
    }

    private suspend fun execute(
        endpoint: String,
        extraParameters: List<Pair<String, String>> = emptyList(),
        authenticated: Boolean = true,
    ): SubsonicResponseDto {
        val url = buildUrl(endpoint, extraParameters, authenticated)
        val response = try {
            httpClient.get(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SubsonicNetworkException(cause = e)
        }

        if (response.status.value !in 200..299) {
            throw SubsonicHttpException(response.status.value)
        }

        val body = try {
            response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SubsonicNetworkException(cause = e)
        }

        val payload = try {
            KaoriJson.decodeFromString<SubsonicEnvelope>(body).response
        } catch (e: Exception) {
            throw SubsonicProtocolException(cause = e)
        }

        if (payload.status != "ok" || payload.error != null) {
            val error = payload.error
            throw SubsonicApiException(
                code = error?.code ?: SubsonicErrorCodes.GENERIC,
                serverMessage = error?.message,
                helpUrl = error?.helpUrl,
            )
        }
        return payload
    }

    companion object {
        const val API_VERSION = "1.16.1"
        const val CLIENT_NAME = "Kaori"
        private const val MAX_ALBUM_PAGES = 50
    }
}

class OpenSubsonicClientFactory(
    private val httpClient: HttpClient = createKaoriHttpClient(),
    private val saltProvider: () -> String = { SubsonicAuth.generateSalt() },
) {
    fun create(config: ServerConfig): OpenSubsonicClient = OpenSubsonicClient(
        baseUrl = config.normalizedBaseUrl,
        auth = config.toAuth(),
        httpClient = httpClient,
        saltProvider = saltProvider,
    )
}

private sealed interface ProbeHeadOutcome {
    data object Fallback : ProbeHeadOutcome
    data class Success(val info: StreamInfo) : ProbeHeadOutcome
}

private fun HttpResponse.isJsonResponse(): Boolean =
    headers[HttpHeaders.ContentType]?.contains("json", ignoreCase = true) == true

private fun parseStreamInfo(
    url: String,
    response: HttpResponse,
    status: Int,
): StreamInfo {
    val headers = response.headers
    val contentType = headers[HttpHeaders.ContentType]?.trim()?.takeIf { it.isNotEmpty() }
    val acceptRanges = headers[HttpHeaders.AcceptRanges]
        ?.trim()
        ?.equals("bytes", ignoreCase = true) == true
    val contentLength = if (status == 206) {
        parseContentRangeTotal(headers[HttpHeaders.ContentRange])
            ?: headers[HttpHeaders.ContentLength]?.toLongOrNull()
    } else {
        headers[HttpHeaders.ContentLength]?.toLongOrNull()
    }
    return StreamInfo(
        url = url,
        contentType = contentType,
        acceptRanges = acceptRanges,
        contentLength = contentLength,
    )
}

private fun parseContentRangeTotal(value: String?): Long? {
    val total = value?.substringAfterLast('/', missingDelimiterValue = "")?.trim().orEmpty()
    if (total.isEmpty() || total == "*") return null
    return total.toLongOrNull()?.takeIf { it >= 0L }
}

private fun throwJsonStreamError(body: String): Nothing {
    val payload = try {
        KaoriJson.decodeFromString<SubsonicEnvelope>(body).response
    } catch (e: Exception) {
        throw SubsonicProtocolException(cause = e)
    }
    val error = payload.error
    if (payload.status != "ok" || error != null) {
        throw SubsonicApiException(
            code = error?.code ?: SubsonicErrorCodes.GENERIC,
            serverMessage = error?.message,
            helpUrl = error?.helpUrl,
        )
    }
    throw SubsonicProtocolException()
}
