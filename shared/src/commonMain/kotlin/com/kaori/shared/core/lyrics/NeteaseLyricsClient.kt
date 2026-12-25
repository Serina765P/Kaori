package com.kaori.shared.core.lyrics

import com.kaori.shared.core.model.LyricLine
import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.KaoriJson
import com.kaori.shared.core.network.parseLrcLines
import com.kaori.shared.core.network.parsePlainLyrics
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
internal data class NeteaseSearchResponse(
    val code: Int = 0,
    val result: NeteaseSearchResult? = null,
)

@Serializable
internal data class NeteaseSearchResult(
    val songs: List<NeteaseSong> = emptyList(),
    val albums: List<NeteaseAlbum> = emptyList(),
)

@Serializable
internal data class NeteaseSong(
    val id: Long = 0L,
    val name: String = "",
    val duration: Long = 0L,
    val artists: List<NeteaseArtist> = emptyList(),
    val album: NeteaseAlbum? = null,
)

@Serializable
internal data class NeteaseArtist(
    val id: Long = 0L,
    val name: String = "",
)

@Serializable
internal data class NeteaseAlbum(
    val id: Long = 0L,
    val name: String = "",
    val artists: List<NeteaseArtist> = emptyList(),
    val artist: NeteaseArtist? = null,
)

@Serializable
internal data class NeteaseAlbumDetailResponse(
    val code: Int = 0,
    val album: NeteaseAlbumDetail? = null,
)

@Serializable
internal data class NeteaseAlbumDetail(
    val id: Long = 0L,
    val name: String = "",
    val artists: List<NeteaseArtist> = emptyList(),
    val artist: NeteaseArtist? = null,
    val songs: List<NeteaseSong> = emptyList(),
)

@Serializable
internal data class NeteaseLyricResponse(
    val code: Int = 0,
    val lrc: NeteaseLyricBody? = null,
    val tlyric: NeteaseLyricBody? = null,
    val romalrc: NeteaseLyricBody? = null,
    val yrc: NeteaseLyricBody? = null,
    val ytlrc: NeteaseLyricBody? = null,
    val yromalrc: NeteaseLyricBody? = null,
)

@Serializable
internal data class NeteaseLyricBody(
    val lyric: String? = null,
)

class NeteaseLyricsClient(
    baseUrl: String = DEFAULT_BASE_URL,
    httpClient: HttpClient? = null,
) {
    private val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')
    private val httpClient by lazy { httpClient ?: createNeteaseHttpClient() }

    suspend fun fetchLyrics(track: Track): RichLyrics? = fetchLyrics(
        artist = track.outerArtist,
        title = track.title,
        album = track.album.takeIf { it.isNotBlank() },
        durationSeconds = track.durationSeconds.takeIf { it > 0 },
        performers = track.contributors
            .filter { it.role.equals("performer", ignoreCase = true) }
            .map { it.name },
    )

    suspend fun fetchLyrics(
        artist: String,
        title: String,
        album: String? = null,
        durationSeconds: Int? = null,
        performers: List<String> = emptyList(),
    ): RichLyrics? {
        if (title.isBlank()) return null
        return withContext(Dispatchers.Default) {
            withTimeoutOrNull(TIMEOUT_MILLIS) {
                try {
                    val songId = searchBestSongId(
                        artist = artist,
                        title = title,
                        album = album,
                        durationSeconds = durationSeconds,
                        performers = performers,
                    ) ?: return@withTimeoutOrNull null
                    fetchSongLyrics(songId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private suspend fun searchBestSongId(
        artist: String,
        title: String,
        album: String?,
        durationSeconds: Int?,
        performers: List<String>,
    ): Long? {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return null
        val trimmedArtist = artist.trim()
        val primaryQuery = buildNeteaseQuery(trimmedArtist, trimmedTitle)
        if (primaryQuery.isNotEmpty()) {
            val primaryMatch = pickBestNeteaseSong(
                songs = searchNeteaseSongs(primaryQuery),
                artist = trimmedArtist,
                title = trimmedTitle,
                album = album,
                durationSeconds = durationSeconds,
            )
            primaryMatch?.id?.takeIf { it > 0L }?.let { return it }
        }

        val uniquePerformers = normalizeNeteasePerformers(performers, trimmedArtist)
        for (performer in uniquePerformers.take(MAX_PERFORMER_SEARCHES)) {
            val match = pickBestNeteaseSong(
                songs = searchNeteaseSongs(buildNeteaseQuery(performer, trimmedTitle)),
                artist = performer,
                title = trimmedTitle,
                album = album,
                durationSeconds = durationSeconds,
                alternateArtists = listOf(trimmedArtist),
            )
            match?.id?.takeIf { it > 0L }?.let { return it }
        }

        val albumName = album?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return searchNeteaseSongInAlbum(
            albumName = albumName,
            title = trimmedTitle,
            durationSeconds = durationSeconds,
            preferredArtists = (listOf(trimmedArtist) + uniquePerformers).filter { it.isNotBlank() },
        )
    }

    private suspend fun searchNeteaseSongInAlbum(
        albumName: String,
        title: String,
        durationSeconds: Int?,
        preferredArtists: List<String>,
    ): Long? {
        val wantedAlbum = normalizeNeteaseAlbumName(albumName)
        if (wantedAlbum.isEmpty()) return null
        val payload = getNeteaseJson(
            path = SEARCH_PATH,
            deserializer = NeteaseSearchResponse.serializer(),
            parameters = listOf(
                "s" to albumName,
                "type" to "10",
                "limit" to ALBUM_SEARCH_LIMIT.toString(),
            ),
        ) ?: return null
        if (payload.code != 0 && payload.code != 200) return null
        val albums = payload.result?.albums.orEmpty()
            .filter { it.id > 0L && normalizeNeteaseAlbumName(it.name) == wantedAlbum }
            .sortedByDescending { neteaseAlbumArtistScore(it, preferredArtists) }
            .take(MAX_ALBUM_DETAILS)
        for (album in albums) {
            val detail = fetchNeteaseAlbumDetail(album.id) ?: continue
            val detailName = detail.name.takeIf { it.isNotBlank() }
            if (detailName != null && normalizeNeteaseAlbumName(detailName) != wantedAlbum) continue
            val match = pickBestNeteaseSong(
                songs = detail.songs,
                artist = "",
                title = title,
                album = detailName ?: albumName,
                durationSeconds = durationSeconds,
            ) ?: continue
            match.id.takeIf { it > 0L }?.let { return it }
        }
        return null
    }

    private suspend fun fetchNeteaseAlbumDetail(albumId: Long): NeteaseAlbumDetail? {
        val payload = getNeteaseJson(
            path = "$ALBUM_PATH_PREFIX$albumId",
            deserializer = NeteaseAlbumDetailResponse.serializer(),
        ) ?: return null
        if (payload.code != 0 && payload.code != 200) return null
        return payload.album
    }

    private suspend fun searchNeteaseSongs(query: String): List<NeteaseSong> {
        if (query.isBlank()) return emptyList()
        val payload = getNeteaseJson(
            path = SEARCH_PATH,
            deserializer = NeteaseSearchResponse.serializer(),
            parameters = listOf(
                "s" to query,
                "type" to "1",
                "limit" to SEARCH_LIMIT.toString(),
            ),
        ) ?: return emptyList()
        if (payload.code != 0 && payload.code != 200) return emptyList()
        return payload.result?.songs.orEmpty()
    }

    private suspend fun fetchSongLyrics(songId: Long): RichLyrics? {
        val v1Payload = getNeteaseJson(
            path = LYRIC_V1_PATH,
            deserializer = NeteaseLyricResponse.serializer(),
            parameters = listOf(
                "id" to songId.toString(),
                "cp" to "false",
                "lv" to "0",
                "kv" to "0",
                "tv" to "0",
                "rv" to "0",
                "yv" to "0",
                "ytv" to "0",
                "yrv" to "0",
            ),
        )?.takeIf { it.code == 0 || it.code == 200 }
        if (v1Payload != null) {
            parseNeteaseLyricsPayload(v1Payload)?.let { return it }
        }
        val legacyPayload = getNeteaseJson(
            path = LYRIC_LEGACY_PATH,
            deserializer = NeteaseLyricResponse.serializer(),
            parameters = listOf(
                "id" to songId.toString(),
                "lv" to "1",
                "tv" to "1",
                "rv" to "1",
                "yv" to "1",
            ),
        )?.takeIf { it.code == 0 || it.code == 200 } ?: return null
        return parseNeteaseLyricsPayload(legacyPayload)
    }

    private suspend fun <T> getNeteaseJson(
        path: String,
        deserializer: DeserializationStrategy<T>,
        parameters: List<Pair<String, String>> = emptyList(),
    ): T? {
        val response = try {
            httpClient.get("$normalizedBaseUrl$path") {
                header("Referer", REFERER)
                header("User-Agent", USER_AGENT)
                parameters.forEach { (name, value) -> parameter(name, value) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        if (!response.status.isSuccess()) return null
        val body = try {
            response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return runCatching { KaoriJson.decodeFromString(deserializer, body) }.getOrNull()
    }

    companion object {
        const val DEFAULT_BASE_URL: String = "https://music.163.com"
        const val REFERER: String = "https://music.163.com/"
        const val USER_AGENT: String =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        const val TIMEOUT_MILLIS: Long = 8_000L
        const val MAX_DURATION_DIFF_MILLIS: Long = 8_000L
        const val ALIGN_TOLERANCE_MILLIS: Long = 400L
        private const val SEARCH_LIMIT: Int = 5
        private const val ALBUM_SEARCH_LIMIT: Int = 10
        private const val MAX_PERFORMER_SEARCHES: Int = 3
        private const val MAX_ALBUM_DETAILS: Int = 3
        private const val SEARCH_PATH: String = "/api/search/get/web"
        private const val LYRIC_V1_PATH: String = "/api/song/lyric/v1"
        private const val LYRIC_LEGACY_PATH: String = "/api/song/lyric"
        private const val ALBUM_PATH_PREFIX: String = "/api/v1/album/"
    }
}

fun createNeteaseHttpClient(timeoutMillis: Long = NeteaseLyricsClient.TIMEOUT_MILLIS): HttpClient = HttpClient {
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = timeoutMillis.coerceAtLeast(1_000L)
        connectTimeoutMillis = timeoutMillis.coerceAtLeast(1_000L)
        socketTimeoutMillis = timeoutMillis.coerceAtLeast(1_000L)
    }
}

private val yrcLineRegex = Regex("""^\[(\d+),(\d+)](.*)$""")
private val yrcWordRegex = Regex("""\((\d+),(\d+),-?\d+\)(.*?)(?=\(\d+,\d+,-?\d+\)|$)""")
private val neteaseBracketRegex = Regex("""[\(\[（【][^\)\]）】]*[\)\]）】]""")
private val neteaseBracketContentRegex = Regex("""[\(\[（【]([^\)\]）】]*)[\)\]）】]""")
private val neteaseWhitespaceRegex = Regex("""\s+""")
private val neteaseArtistSeparatorRegex = Regex("""[•·、;；/|]""")
private val neteaseInstWordRegex = Regex("""\binst\b""")
private val neteaseDjWordRegex = Regex("""\bdj\b""")
private val neteaseMixWordRegex = Regex("""\bmix\b""")
private val neteaseLiveWordRegex = Regex("""(?i)\b(?:live|concert)\b""")
private val neteaseBracketSpacingRegex = Regex("""\s*([()\[\]])\s*""")
private val neteaseTrailingInstrumentalRegex =
    Regex("""(?i)(?:\b(?:instrumental|inst|off[-\s]?vocal|karaoke|backing\s+track)|伴奏|纯音乐|消音|インスト|カラオケ)\s*[.!?。！？]*\s*$""")
private val neteaseTrailingLiveRegex =
    Regex("""(?i)(?:\b(?:live|concert)|现场|現場|ライブ|ライヴ|演唱会)\s*[.!?。！？]*\s*$""")
private val neteaseTrailingRemixRegex =
    Regex("""(?i)(?:\b(?:remix|rmx|mashup|bootleg|dj|mix)|リミックス|重混|混音)\s*[.!?。！？]*\s*$""")
private val neteaseVersionSuffixSeparators = listOf(" - ", " – ", " — ", " ~ ")

private enum class NeteaseVersionMarker {
    Instrumental,
    Live,
    Remix,
}

private fun detectNeteaseVersionMarkers(raw: String): Set<NeteaseVersionMarker> {
    if (raw.isBlank()) return emptySet()
    val segments = ArrayList<String>()
    neteaseBracketContentRegex.findAll(raw).forEach { match ->
        val content = match.groupValues[1]
        if (content.isNotBlank()) segments += content
    }
    val unbracketed = neteaseBracketContentRegex.replace(raw, " ")
    for (separator in neteaseVersionSuffixSeparators) {
        val index = unbracketed.lastIndexOf(separator)
        if (index < 0) continue
        val suffix = unbracketed.substring(index + separator.length)
        if (suffix.isNotBlank()) segments += suffix
    }
    val markers = HashSet<NeteaseVersionMarker>()
    for (segment in segments) {
        val text = segment.lowercase()
        if (
            listOf(
                "instrumental",
                "off vocal",
                "off-vocal",
                "offvocal",
                "karaoke",
                "backing track",
                "伴奏",
                "纯音乐",
                "消音",
                "インスト",
                "カラオケ",
            ).any(text::contains) || neteaseInstWordRegex.containsMatchIn(text)
        ) {
            markers += NeteaseVersionMarker.Instrumental
        }
        if (
            listOf("现场", "現場", "ライブ", "ライヴ", "演唱会").any(text::contains) ||
            neteaseLiveWordRegex.containsMatchIn(text)
        ) {
            markers += NeteaseVersionMarker.Live
        }
        if (
            listOf(
                "remix",
                "rmx",
                "mashup",
                "bootleg",
                "dj版",
                "重混",
                "混音",
                "リミックス",
            ).any(text::contains) ||
            neteaseDjWordRegex.containsMatchIn(text) ||
            neteaseMixWordRegex.containsMatchIn(text)
        ) {
            markers += NeteaseVersionMarker.Remix
        }
    }
    val trimmed = raw.trim()
    if (neteaseTrailingInstrumentalRegex.containsMatchIn(trimmed)) {
        markers += NeteaseVersionMarker.Instrumental
    }
    if (neteaseTrailingLiveRegex.containsMatchIn(trimmed)) {
        markers += NeteaseVersionMarker.Live
    }
    if (neteaseTrailingRemixRegex.containsMatchIn(trimmed)) {
        markers += NeteaseVersionMarker.Remix
    }
    return markers
}

private fun buildNeteaseQuery(artist: String, title: String): String =
    listOf(artist.trim(), title.trim())
        .filter { it.isNotEmpty() }
        .joinToString(" ")

private fun splitNeteaseArtistTokens(raw: String): List<String> =
    normalizeNeteaseText(raw)
        .split(neteaseArtistSeparatorRegex)
        .map { it.replace(neteaseWhitespaceRegex, " ").trim() }
        .filter { it.isNotEmpty() }
        .distinct()

private fun normalizeNeteasePerformers(performers: List<String>, primaryArtist: String): List<String> {
    val excludedKeys = splitNeteaseArtistTokens(primaryArtist).toMutableSet()
    val seenKeys = HashSet<String>()
    val result = ArrayList<String>()
    for (raw in performers) {
        val pieces = raw
            .replace(neteaseWhitespaceRegex, " ")
            .split(neteaseArtistSeparatorRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        for (piece in pieces) {
            val key = normalizeNeteaseText(piece)
            if (key.isEmpty()) continue
            if (key in excludedKeys) continue
            if (!seenKeys.add(key)) continue
            result += piece
        }
    }
    return result
}

private fun neteaseArtistScore(
    songArtists: List<NeteaseArtist>,
    wantedArtists: List<String>,
): Int {
    val candidateNames = songArtists
        .mapNotNull { normalizeNeteaseText(it.name).takeIf(String::isNotEmpty) }
    if (candidateNames.isEmpty()) return 0
    val joined = candidateNames.joinToString(" ")
    val compactJoined = candidateNames.joinToString("").filterNot { it.isWhitespace() }
    var best = Int.MIN_VALUE
    for ((index, raw) in wantedArtists.withIndex()) {
        val wanted = normalizeNeteaseText(raw)
        if (wanted.isEmpty()) continue
        val penalty = if (index == 0) 0 else 10
        val wantedParts = splitNeteaseArtistTokens(raw)
        val compactWanted = wanted.filterNot { it.isWhitespace() || it in "•·、;；/|" }
        val exact = candidateNames.any { it == wanted } ||
            joined == wanted ||
            compactJoined == compactWanted
        val allParts = wantedParts.size > 1 && wantedParts.all { part ->
            candidateNames.any { it == part || it.contains(part) } || joined.contains(part)
        }
        val contains = candidateNames.any { it.contains(wanted) || wanted.contains(it) } ||
            joined.contains(wanted) || wanted.contains(joined) ||
            (wantedParts.size > 1 && wantedParts.any { part ->
                candidateNames.any { it.contains(part) || part.contains(it) } || joined.contains(part)
            })
        val score = when {
            exact -> 50 - penalty
            allParts -> 45 - penalty
            contains -> 30 - penalty
            else -> Int.MIN_VALUE
        }
        if (score > best) best = score
    }
    return best
}

private fun neteaseAlbumArtistScore(album: NeteaseAlbum, preferredArtists: List<String>): Int {
    if (preferredArtists.isEmpty()) return 0
    val albumArtists = album.artists.ifEmpty { listOfNotNull(album.artist) }
    return neteaseArtistScore(albumArtists, preferredArtists).coerceAtLeast(0)
}

internal fun pickBestNeteaseSong(
    songs: List<NeteaseSong>,
    artist: String,
    title: String,
    album: String? = null,
    durationSeconds: Int? = null,
    alternateArtists: List<String> = emptyList(),
): NeteaseSong? {
    val wantedTitle = normalizeNeteaseText(title)
    if (wantedTitle.isEmpty()) return null
    val wantedMarkers = detectNeteaseVersionMarkers(title)
    val wantedArtists = buildList {
        if (artist.isNotBlank()) add(artist)
        alternateArtists.filter { it.isNotBlank() }.forEach { add(it) }
    }
    val wantedAlbum = album?.let(::normalizeNeteaseText).orEmpty()
    val targetDurationMillis = durationSeconds?.takeIf { it > 0 }?.let { it * 1_000L }

    var bestSong: NeteaseSong? = null
    var bestScore = Int.MIN_VALUE
    var bestDurationDiff = Long.MAX_VALUE

    for (song in songs) {
        if (song.id <= 0L) continue
        val gotTitle = normalizeNeteaseText(song.name)
        if (gotTitle.isEmpty()) continue
        if (detectNeteaseVersionMarkers(song.name) != wantedMarkers) continue
        val titleScore = when {
            gotTitle == wantedTitle -> 100
            gotTitle.contains(wantedTitle) || wantedTitle.contains(gotTitle) -> 60
            else -> continue
        }

        val artistScore = if (wantedArtists.isEmpty()) {
            0
        } else {
            val score = neteaseArtistScore(song.artists, wantedArtists)
            if (score == Int.MIN_VALUE) continue
            score
        }

        val durationDiff: Long
        val durationScore: Int
        if (targetDurationMillis != null && song.duration > 0L) {
            durationDiff = abs(song.duration - targetDurationMillis)
            if (durationDiff > NeteaseLyricsClient.MAX_DURATION_DIFF_MILLIS) continue
            durationScore = ((NeteaseLyricsClient.MAX_DURATION_DIFF_MILLIS - durationDiff) / 100L).toInt()
        } else {
            durationDiff = Long.MAX_VALUE / 2
            durationScore = 0
        }

        val albumScore = if (wantedAlbum.isNotEmpty()) {
            val gotAlbum = song.album?.name?.let(::normalizeNeteaseText).orEmpty()
            if (gotAlbum.isNotEmpty() && (gotAlbum == wantedAlbum || gotAlbum.contains(wantedAlbum) || wantedAlbum.contains(gotAlbum))) {
                15
            } else {
                0
            }
        } else {
            0
        }

        val totalScore = titleScore + artistScore + durationScore + albumScore
        if (totalScore > bestScore || (totalScore == bestScore && durationDiff < bestDurationDiff)) {
            bestScore = totalScore
            bestDurationDiff = durationDiff
            bestSong = song
        }
    }
    return bestSong
}

internal fun parseYrcLines(raw: String): List<RichLyricLine> {
    val lines = ArrayList<RichLyricLine>()
    raw.lineSequence().forEach { rawLine ->
        val trimmed = rawLine.trimEnd('\r').trimStart()
        val lineMatch = yrcLineRegex.matchEntire(trimmed) ?: return@forEach
        val lineStart = lineMatch.groupValues[1].toLongOrNull() ?: return@forEach
        val lineDuration = lineMatch.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val body = lineMatch.groupValues[3]
        val words = ArrayList<LyricWord>()
        yrcWordRegex.findAll(body).forEach { wordMatch ->
            val wordStart = wordMatch.groupValues[1].toLongOrNull() ?: return@forEach
            val wordDuration = wordMatch.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val wordText = wordMatch.groupValues[3]
            if (wordText.isNotEmpty()) {
                words += LyricWord(
                    startMillis = wordStart,
                    endMillis = wordStart + wordDuration,
                    text = wordText,
                )
            }
        }
        if (words.isEmpty()) return@forEach
        val fullText = words.joinToString("") { it.text }
        if (fullText.isBlank()) return@forEach
        lines += RichLyricLine(
            startMillis = lineStart,
            endMillis = lineStart + lineDuration,
            text = fullText,
            words = words,
        )
    }
    return lines.sortedBy { it.startMillis ?: Long.MAX_VALUE }
}

internal fun parseNeteaseLyricsPayload(
    payload: NeteaseLyricResponse,
    alignToleranceMillis: Long = NeteaseLyricsClient.ALIGN_TOLERANCE_MILLIS,
): RichLyrics? {
    val yrcRaw = payload.yrc?.lyric?.takeIf { it.isNotBlank() }
    val lrcRaw = payload.lrc?.lyric?.takeIf { it.isNotBlank() }
    val yrcLines = yrcRaw?.let(::parseYrcLines).orEmpty()

    val baseLines: List<RichLyricLine>
    val synced: Boolean
    val wordSynced: Boolean
    if (yrcLines.isNotEmpty()) {
        baseLines = yrcLines
        synced = true
        wordSynced = true
    } else if (lrcRaw != null) {
        val timedLrc = parseLrcLines(lrcRaw)
        if (timedLrc.isNotEmpty()) {
            baseLines = timedLrc.map { line ->
                RichLyricLine(
                    startMillis = line.startMillis,
                    endMillis = line.endMillis,
                    text = line.text,
                )
            }
            synced = true
            wordSynced = false
        } else {
            val plain = parsePlainLyrics(lrcRaw)
            if (plain.isEmpty()) return null
            return RichLyrics(
                source = LyricsSourceKind.Netease,
                lines = plain.map { line ->
                    RichLyricLine(startMillis = null, endMillis = null, text = line.text)
                },
                synced = false,
                wordSynced = false,
            )
        }
    } else {
        return null
    }

    val yrcTranslation = payload.ytlrc?.lyric?.takeIf { it.isNotBlank() }
    val lrcTranslation = payload.tlyric?.lyric?.takeIf { it.isNotBlank() }
    val yrcRomaji = payload.yromalrc?.lyric?.takeIf { it.isNotBlank() }
    val lrcRomaji = payload.romalrc?.lyric?.takeIf { it.isNotBlank() }
    val translationRaw = if (wordSynced) {
        yrcTranslation ?: lrcTranslation
    } else {
        lrcTranslation ?: yrcTranslation
    }
    val romajiRaw = if (wordSynced) {
        yrcRomaji ?: lrcRomaji
    } else {
        lrcRomaji ?: yrcRomaji
    }
    val translations = translationRaw
        ?.let(::parseOverlayLrcLines)
        .orEmpty()
    val romajis = romajiRaw
        ?.let(::parseOverlayLrcLines)
        .orEmpty()

    val alignedTranslations = alignTimedOverlays(baseLines, translations, alignToleranceMillis)
    val alignedRomajis = alignTimedOverlays(baseLines, romajis, alignToleranceMillis)

    val merged = baseLines.mapIndexed { index, line ->
        line.copy(
            translation = alignedTranslations[index],
            romaji = alignedRomajis[index],
        )
    }

    return RichLyrics(
        source = LyricsSourceKind.Netease,
        lines = merged,
        synced = synced,
        wordSynced = wordSynced,
    )
}

private fun parseOverlayLrcLines(raw: String): List<LyricLine> =
    parseLrcLines(raw).filter { it.text.isNotBlank() && it.text.trim() != "//" }

internal fun alignTimedOverlays(
    baseLines: List<RichLyricLine>,
    overlays: List<LyricLine>,
    toleranceMillis: Long = NeteaseLyricsClient.ALIGN_TOLERANCE_MILLIS,
): List<String?> {
    val result = arrayOfNulls<String>(baseLines.size)
    if (baseLines.isEmpty() || overlays.isEmpty()) return result.toList()
    val tolerance = toleranceMillis.coerceAtLeast(0L)

    data class MatchCandidate(val baseIndex: Int, val overlayIndex: Int, val deltaMillis: Long)

    val candidates = ArrayList<MatchCandidate>()
    var overlayWindowStart = 0
    for (baseIndex in baseLines.indices) {
        val baseTime = baseLines[baseIndex].startMillis ?: continue
        while (overlayWindowStart < overlays.size) {
            val overlayTime = overlays[overlayWindowStart].startMillis
            if (overlayTime == null || overlayTime < baseTime - tolerance) {
                overlayWindowStart++
            } else {
                break
            }
        }
        var cursor = overlayWindowStart
        while (cursor < overlays.size) {
            val overlayTime = overlays[cursor].startMillis ?: break
            if (overlayTime > baseTime + tolerance) break
            candidates += MatchCandidate(
                baseIndex = baseIndex,
                overlayIndex = cursor,
                deltaMillis = abs(overlayTime - baseTime),
            )
            cursor++
        }
    }

    candidates.sortBy { it.deltaMillis }
    val usedBase = BooleanArray(baseLines.size)
    val usedOverlay = BooleanArray(overlays.size)
    for (candidate in candidates) {
        if (usedBase[candidate.baseIndex] || usedOverlay[candidate.overlayIndex]) continue
        usedBase[candidate.baseIndex] = true
        usedOverlay[candidate.overlayIndex] = true
        result[candidate.baseIndex] = overlays[candidate.overlayIndex].text
    }
    return result.toList()
}

private fun normalizeNeteaseAlbumName(raw: String): String =
    raw
        .replace('（', '(')
        .replace('）', ')')
        .replace('【', '[')
        .replace('】', ']')
        .replace('［', '[')
        .replace('］', ']')
        .replace(neteaseWhitespaceRegex, " ")
        .replace(neteaseBracketSpacingRegex) { it.groupValues[1] }
        .trim()
        .lowercase()

private fun normalizeNeteaseText(raw: String): String {
    val stripped = raw
        .replace(neteaseBracketRegex, " ")
        .replace(neteaseWhitespaceRegex, " ")
        .trim()
        .lowercase()
    return stripped.ifEmpty {
        raw.replace(neteaseWhitespaceRegex, " ").trim().lowercase()
    }
}
