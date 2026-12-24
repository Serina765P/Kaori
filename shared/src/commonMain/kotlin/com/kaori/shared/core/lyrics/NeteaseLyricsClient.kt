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
)

@Serializable
internal data class NeteaseLyricResponse(
    val code: Int = 0,
    val lrc: NeteaseLyricBody? = null,
    val tlyric: NeteaseLyricBody? = null,
    val romalrc: NeteaseLyricBody? = null,
    val yrc: NeteaseLyricBody? = null,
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
    )

    suspend fun fetchLyrics(
        artist: String,
        title: String,
        album: String? = null,
        durationSeconds: Int? = null,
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
    ): Long? {
        val query = listOf(artist.trim(), title.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        if (query.isEmpty()) return null
        val response = httpClient.get("$normalizedBaseUrl/api/search/get/web") {
            header("Referer", REFERER)
            header("User-Agent", USER_AGENT)
            parameter("s", query)
            parameter("type", "1")
            parameter("limit", SEARCH_LIMIT.toString())
        }
        if (!response.status.isSuccess()) return null
        val body = response.bodyAsText()
        val payload = runCatching { KaoriJson.decodeFromString<NeteaseSearchResponse>(body) }.getOrNull()
            ?: return null
        if (payload.code != 0 && payload.code != 200) return null
        val best = pickBestNeteaseSong(
            songs = payload.result?.songs.orEmpty(),
            artist = artist,
            title = title,
            album = album,
            durationSeconds = durationSeconds,
        )
        return best?.id?.takeIf { it > 0L }
    }

    private suspend fun fetchSongLyrics(songId: Long): RichLyrics? {
        val response = httpClient.get("$normalizedBaseUrl/api/song/lyric") {
            header("Referer", REFERER)
            header("User-Agent", USER_AGENT)
            parameter("id", songId.toString())
            parameter("lv", "1")
            parameter("tv", "1")
            parameter("rv", "1")
            parameter("yv", "1")
        }
        if (!response.status.isSuccess()) return null
        val body = response.bodyAsText()
        val payload = runCatching { KaoriJson.decodeFromString<NeteaseLyricResponse>(body) }.getOrNull()
            ?: return null
        if (payload.code != 0 && payload.code != 200) return null
        return parseNeteaseLyricsPayload(payload)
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
private val neteaseWhitespaceRegex = Regex("""\s+""")

internal fun pickBestNeteaseSong(
    songs: List<NeteaseSong>,
    artist: String,
    title: String,
    album: String? = null,
    durationSeconds: Int? = null,
): NeteaseSong? {
    val wantedTitle = normalizeNeteaseText(title)
    if (wantedTitle.isEmpty()) return null
    val wantedArtist = normalizeNeteaseText(artist)
    val wantedAlbum = album?.let(::normalizeNeteaseText).orEmpty()
    val targetDurationMillis = durationSeconds?.takeIf { it > 0 }?.let { it * 1_000L }

    var bestSong: NeteaseSong? = null
    var bestScore = Int.MIN_VALUE
    var bestDurationDiff = Long.MAX_VALUE

    for (song in songs) {
        if (song.id <= 0L) continue
        val gotTitle = normalizeNeteaseText(song.name)
        if (gotTitle.isEmpty()) continue
        val titleScore = when {
            gotTitle == wantedTitle -> 100
            gotTitle.contains(wantedTitle) || wantedTitle.contains(gotTitle) -> 60
            else -> continue
        }

        val artistScore = if (wantedArtist.isEmpty()) {
            0
        } else {
            val artistNames = song.artists.mapNotNull { normalizeNeteaseText(it.name).takeIf(String::isNotEmpty) }
            val joinedArtists = artistNames.joinToString(" ")
            when {
                artistNames.isEmpty() -> 0
                artistNames.any { it == wantedArtist } || joinedArtists == wantedArtist -> 50
                artistNames.any { it.contains(wantedArtist) || wantedArtist.contains(it) } ||
                    joinedArtists.contains(wantedArtist) || wantedArtist.contains(joinedArtists) -> 30
                else -> continue
            }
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

    val translations = payload.tlyric?.lyric
        ?.takeIf { it.isNotBlank() }
        ?.let(::parseOverlayLrcLines)
        .orEmpty()
    val romajis = payload.romalrc?.lyric
        ?.takeIf { it.isNotBlank() }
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
