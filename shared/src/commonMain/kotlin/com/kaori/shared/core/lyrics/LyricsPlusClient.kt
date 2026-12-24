package com.kaori.shared.core.lyrics

import com.kaori.shared.core.model.Track
import com.kaori.shared.core.network.KaoriJson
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
internal data class LyricsPlusResponse(
    val type: String? = null,
    val lyrics: List<LyricsPlusLine> = emptyList(),
    val metadata: LyricsPlusMetadata? = null,
)

@Serializable
internal data class LyricsPlusLine(
    val time: Double? = null,
    val duration: Double? = null,
    val text: String = "",
    val syllabus: List<LyricsPlusSyllable> = emptyList(),
    val translation: JsonElement? = null,
    val romanization: JsonElement? = null,
)

@Serializable
internal data class LyricsPlusSyllable(
    val time: Double? = null,
    val duration: Double? = null,
    val text: String = "",
)

@Serializable
internal data class LyricsPlusMetadata(
    val language: String? = null,
)

class LyricsPlusClient(
    baseUrl: String = DEFAULT_BASE_URL,
    httpClient: HttpClient? = null,
) {
    private val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')
    private val httpClient by lazy { httpClient ?: createLyricsPlusHttpClient() }

    suspend fun fetchLyrics(track: Track): RichLyrics? = fetchLyrics(
        title = track.title,
        artist = track.outerArtist,
        album = track.album.takeIf { it.isNotBlank() },
        durationSeconds = track.durationSeconds.takeIf { it > 0 },
    )

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Int? = null,
    ): RichLyrics? {
        if (title.isBlank() || artist.isBlank()) return null
        return withContext(Dispatchers.Default) {
            withTimeoutOrNull(TIMEOUT_MILLIS) {
                try {
                    val response = httpClient.get("$normalizedBaseUrl/v2/lyrics/get") {
                        parameter("title", title)
                        parameter("artist", artist)
                        album?.takeIf { it.isNotBlank() }?.let { parameter("album", it) }
                        durationSeconds?.takeIf { it > 0 }?.let { parameter("duration", it.toString()) }
                    }
                    if (!response.status.isSuccess()) return@withTimeoutOrNull null
                    val body = response.bodyAsText()
                    val payload = runCatching { KaoriJson.decodeFromString<LyricsPlusResponse>(body) }.getOrNull()
                        ?: return@withTimeoutOrNull null
                    parseLyricsPlusPayload(payload)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    companion object {
        const val DEFAULT_BASE_URL: String = "https://lyricsplus.binimum.org"
        const val TIMEOUT_MILLIS: Long = 8_000L
    }
}

fun createLyricsPlusHttpClient(timeoutMillis: Long = LyricsPlusClient.TIMEOUT_MILLIS): HttpClient = HttpClient {
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = timeoutMillis.coerceAtLeast(1_000L)
        connectTimeoutMillis = timeoutMillis.coerceAtLeast(1_000L)
        socketTimeoutMillis = timeoutMillis.coerceAtLeast(1_000L)
    }
}

internal fun parseLyricsPlusPayload(payload: LyricsPlusResponse): RichLyrics? {
    if (payload.lyrics.isEmpty()) return null
    val isStatic = payload.type.equals("Static", ignoreCase = true)
    val lines = payload.lyrics.mapNotNull { entry ->
        val words = if (isStatic) {
            emptyList()
        } else {
            entry.syllabus.mapNotNull { syllable ->
                val start = syllable.time?.toLong() ?: return@mapNotNull null
                val duration = (syllable.duration?.toLong() ?: 0L).coerceAtLeast(0L)
                if (syllable.text.isEmpty()) return@mapNotNull null
                LyricWord(
                    startMillis = start,
                    endMillis = start + duration,
                    text = syllable.text,
                )
            }
        }
        val lineText = entry.text.ifBlank { words.joinToString("") { it.text } }.trimEnd('\r')
        if (lineText.isBlank()) return@mapNotNull null
        val startMillis = if (isStatic) null else entry.time?.toLong() ?: words.firstOrNull()?.startMillis
        val endMillis = if (isStatic) {
            null
        } else {
            entry.duration?.toLong()?.let { duration -> startMillis?.plus(duration.coerceAtLeast(0L)) }
                ?: words.lastOrNull()?.endMillis
        }
        RichLyricLine(
            startMillis = startMillis,
            endMillis = endMillis,
            text = lineText,
            translation = entry.translation.extractJsonText(),
            romaji = entry.romanization.extractJsonText(),
            words = words,
        )
    }
    if (lines.isEmpty()) return null
    val wordSynced = !isStatic && lines.any { it.words.isNotEmpty() }
    val synced = !isStatic && lines.any { it.startMillis != null }
    return RichLyrics(
        source = LyricsSourceKind.LyricsPlus,
        lines = lines,
        synced = synced,
        wordSynced = wordSynced,
        language = payload.metadata?.language?.takeIf { it.isNotBlank() },
    )
}

private fun JsonElement?.extractJsonText(): String? = when (this) {
    is JsonPrimitive -> if (isString) content.takeIf { it.isNotBlank() } else null
    is JsonObject -> (this["text"] as? JsonPrimitive)
        ?.takeIf { it.isString }
        ?.content
        ?.takeIf { it.isNotBlank() }
    else -> null
}
