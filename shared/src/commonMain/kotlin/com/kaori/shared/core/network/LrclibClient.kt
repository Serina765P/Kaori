package com.kaori.shared.core.network

import com.kaori.shared.core.model.LyricLine
import com.kaori.shared.core.model.Lyrics
import com.kaori.shared.core.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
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
internal data class LrclibRecord(
    val id: Long = 0L,
    val trackName: String = "",
    val artistName: String = "",
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
)

class LrclibClient(
    baseUrl: String = DEFAULT_BASE_URL,
    httpClient: HttpClient? = null,
) {
    private val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')
    private val httpClient by lazy { httpClient ?: createLrclibHttpClient() }

    suspend fun fetchLyrics(track: Track): Lyrics? = fetchLyrics(
        artist = track.outerArtist,
        title = track.title,
        album = track.album.takeIf { it.isNotBlank() },
        durationSeconds = track.durationSeconds,
    )

    suspend fun fetchLyrics(
        artist: String,
        title: String,
        album: String? = null,
        durationSeconds: Int? = null,
    ): Lyrics? {
        if (artist.isBlank() || title.isBlank()) return null
        return withContext(Dispatchers.Default) {
            withTimeoutOrNull(TIMEOUT_MILLIS) {
                try {
                    fetchDirect(
                        artist = artist,
                        title = title,
                        album = album,
                        durationSeconds = durationSeconds,
                    ) ?: fetchFromSearch(
                        artist = artist,
                        title = title,
                        durationSeconds = durationSeconds,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private suspend fun fetchDirect(
        artist: String,
        title: String,
        album: String?,
        durationSeconds: Int?,
    ): Lyrics? {
        val response = try {
            httpClient.get("$normalizedBaseUrl/api/get") {
                parameter("artist_name", artist)
                parameter("track_name", title)
                album?.takeIf { it.isNotBlank() }?.let { parameter("album_name", it) }
                durationSeconds?.takeIf { it > 0 }?.let { parameter("duration", it.toString()) }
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
        val record = runCatching { KaoriJson.decodeFromString<LrclibRecord>(body) }.getOrNull()
        return record?.toLyrics()
    }

    private suspend fun fetchFromSearch(
        artist: String,
        title: String,
        durationSeconds: Int?,
    ): Lyrics? {
        val query = buildString {
            append(artist.trim())
            append(' ')
            append(title.trim())
        }.trim()
        if (query.isEmpty()) return null
        val response = try {
            httpClient.get("$normalizedBaseUrl/api/search") {
                parameter("q", query)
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
        val records = runCatching { KaoriJson.decodeFromString<List<LrclibRecord>>(body) }.getOrNull()
            ?: return null
        val candidates = records.filter { it.matchesQuery(artist, title, durationSeconds) }
        val chosen = candidates.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
            ?: candidates.firstOrNull { !it.plainLyrics.isNullOrBlank() }
        return chosen?.toLyrics()
    }

    companion object {
        const val DEFAULT_BASE_URL: String = "https://lrclib.net"
        const val TIMEOUT_MILLIS: Long = 8_000L
    }
}

fun createLrclibHttpClient(timeoutMillis: Long = LrclibClient.TIMEOUT_MILLIS): HttpClient = HttpClient {
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = timeoutMillis.coerceAtLeast(1_000L)
        connectTimeoutMillis = timeoutMillis.coerceAtLeast(1_000L)
        socketTimeoutMillis = timeoutMillis.coerceAtLeast(1_000L)
    }
}

private val lrcTimestampRegex = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
private val bracketAliasRegex = Regex("""[\(\[（【][^\)\]）】]*[\)\]）】]""")
private val whitespaceRegex = Regex("""\s+""")

internal fun parseLrcLines(raw: String): List<LyricLine> {
    val entries = ArrayList<Pair<Long, String>>()
    raw.lineSequence().forEach { rawLine ->
        val line = rawLine.trim()
        if (line.isEmpty()) return@forEach
        val matches = lrcTimestampRegex.findAll(line).toList()
        if (matches.isEmpty()) return@forEach
        val text = line.substring(matches.last().range.last + 1).trim()
        if (text.isEmpty()) return@forEach
        for (match in matches) {
            val minutes = match.groupValues[1].toLongOrNull() ?: continue
            val seconds = match.groupValues[2].toLongOrNull() ?: continue
            val fraction = match.groupValues[3]
            val millis = if (fraction.isEmpty()) {
                0L
            } else {
                fraction.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            }
            entries += ((minutes * 60L + seconds) * 1000L + millis) to text
        }
    }
    return entries
        .sortedBy { it.first }
        .map { (startMillis, text) -> LyricLine(startMillis = startMillis, text = text) }
}

internal fun parsePlainLyrics(raw: String): List<LyricLine> {
    val lines = raw.lines()
        .map { it.trimEnd() }
        .dropWhile { it.isBlank() }
        .dropLastWhile { it.isBlank() }
    if (lines.isEmpty()) return emptyList()
    return lines.map { LyricLine(text = it) }
}

internal fun LrclibRecord.toLyrics(): Lyrics? {
    val syncedText = syncedLyrics?.takeIf { it.isNotBlank() }
    if (syncedText != null) {
        val lines = parseLrcLines(syncedText)
        if (lines.isNotEmpty()) {
            return Lyrics(
                lines = lines,
                synced = true,
                displayTitle = trackName.takeIf { it.isNotBlank() },
                displayArtist = artistName.takeIf { it.isNotBlank() },
                structured = false,
            )
        }
    }
    val plainText = plainLyrics?.takeIf { it.isNotBlank() } ?: return null
    val lines = parsePlainLyrics(plainText)
    if (lines.isEmpty()) return null
    return Lyrics(
        lines = lines,
        synced = false,
        displayTitle = trackName.takeIf { it.isNotBlank() },
        displayArtist = artistName.takeIf { it.isNotBlank() },
        structured = false,
    )
}

private fun LrclibRecord.matchesQuery(
    artist: String,
    title: String,
    durationSeconds: Int?,
): Boolean {
    val wantedTitle = normalizeLrclibName(title)
    val gotTitle = normalizeLrclibName(trackName)
    if (wantedTitle.isEmpty() || gotTitle.isEmpty()) return false
    val titleMatches = gotTitle == wantedTitle ||
        gotTitle.contains(wantedTitle) ||
        wantedTitle.contains(gotTitle)
    if (!titleMatches) return false

    val wantedArtist = normalizeLrclibName(artist)
    val gotArtist = normalizeLrclibName(artistName)
    val artistMatches = wantedArtist.isEmpty() ||
        gotArtist.isEmpty() ||
        gotArtist == wantedArtist ||
        gotArtist.contains(wantedArtist) ||
        wantedArtist.contains(gotArtist)
    if (!artistMatches) return false

    if (durationSeconds != null && durationSeconds > 0 && duration != null && duration > 0.0) {
        if (abs(duration - durationSeconds.toDouble()) > 3.0) return false
    }
    return true
}

private fun normalizeLrclibName(raw: String): String =
    raw.replace(bracketAliasRegex, " ")
        .replace(whitespaceRegex, " ")
        .trim()
        .lowercase()
