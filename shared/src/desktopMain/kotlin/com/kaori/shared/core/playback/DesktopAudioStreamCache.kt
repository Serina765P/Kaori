package com.kaori.shared.core.playback

import com.kaori.shared.core.cache.AudioCacheManager
import com.kaori.shared.core.cache.FALLBACK_AUDIO_CACHE_LIMIT_BYTES
import com.kaori.shared.core.cache.audioCacheKey
import com.kaori.shared.core.cache.createPlatformAudioCacheFileSystem
import com.kaori.shared.core.cache.defaultAudioCacheLimitBytes
import com.kaori.shared.core.cache.getAvailableStorageBytes
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.createPlatformSettingsStorage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object DesktopAudioStreamCache {
    private const val BUFFER_SIZE = 16 * 1024

    private val httpClient: HttpClient by lazy {
        HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build()
    }

    /**
     * Derives a stable, auth-free cache key from [request] by stripping query credentials
     * (`s`, `t`, `u`, `p`, `apiKey`, etc.) and ephemeral parameters.
     *
     * Returns `null` for non-HTTP URIs or partial/transcoded `timeOffset` streams so they
     * never collide with or pollute the full-track cache.
     */
    fun buildCacheKey(request: PlaybackRequest): String? {
        if (!request.acceptRanges || request.timeOffsetSeconds > 0) return null
        return buildAuthFreeAudioCacheKey(
            streamUrl = request.streamUrl,
            fallbackTrackId = request.track.id,
        )
    }

    fun lookupCachedFileUri(cacheKey: String): String? {
        return runCatching {
            val manager = freshCacheManager()
            val path = manager.lookupPath(cacheKey) ?: return@runCatching null
            val file = File(path)
            if (!file.isFile || file.length() <= 0L) return@runCatching null
            manager.touch(cacheKey)
            file.toURI().toString()
        }.getOrNull()
    }

    suspend fun downloadAndCache(cacheKey: String, streamUrl: String) {
        if (lookupCachedFileUri(cacheKey) != null) return
        val fileSystem = createPlatformAudioCacheFileSystem()
        val cacheDir = File(fileSystem.directoryPath())
        if (!cacheDir.exists() && !cacheDir.mkdirs()) return
        val tempFile = File(cacheDir, ".kaori-dl-${UUID.randomUUID()}.tmp")

        try {
            val request = HttpRequest.newBuilder()
                .uri(URI(streamUrl))
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build()
            val response = sendAsyncCancellable(request)
            val statusCode = response.statusCode()
            if (statusCode !in 200..299) {
                // Never retry on HTTP errors (including auth/rate-limit codes 40/44).
                runCatching { response.body().close() }
                return
            }

            val contentType = response.headers().firstValue("content-type").orElse("").lowercase()
            if (isNonAudioErrorContentType(contentType)) {
                // Subsonic may return error codes (e.g. 40/44) as HTTP 200 JSON/XML payloads.
                runCatching { response.body().close() }
                return
            }

            val expectedLength = response.headers()
                .firstValueAsLong("content-length")
                .let { if (it.isPresent && it.asLong > 0L) it.asLong else -1L }

            var totalBytes = 0L
            response.body().use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            output.write(buffer, 0, read)
                            totalBytes += read
                        }
                    }
                    output.flush()
                }
            }

            currentCoroutineContext().ensureActive()
            if (totalBytes <= 0L) return
            if (expectedLength > 0L && totalBytes != expectedLength) return

            freshCacheManager().put(
                key = cacheKey,
                tempFile = tempFile.absolutePath,
                sizeBytes = totalBytes,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Silently skip caching failures; never log authenticated stream URLs.
        } finally {
            if (tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
        }
    }

    private suspend fun sendAsyncCancellable(request: HttpRequest): HttpResponse<InputStream> =
        suspendCancellableCoroutine { cont ->
            val future = httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
            cont.invokeOnCancellation {
                future.cancel(true)
            }
            future.whenComplete { response, error ->
                if (error != null) {
                    if (cont.isActive) {
                        cont.resumeWithException(error)
                    }
                } else if (cont.isActive) {
                    cont.resume(response)
                } else {
                    runCatching { response.body().close() }
                }
            }
        }

    private fun freshCacheManager(): AudioCacheManager {
        return AudioCacheManager(
            fileSystem = createPlatformAudioCacheFileSystem(),
            maxBytes = resolveLimitBytes(),
        )
    }

    private fun resolveLimitBytes(): Long {
        return runCatching {
            val saved = KaoriSettingsRepository(createPlatformSettingsStorage()).load().audioCacheLimitBytes
            if (saved > 0L) saved else defaultAudioCacheLimitBytes(getAvailableStorageBytes())
        }.getOrElse {
            FALLBACK_AUDIO_CACHE_LIMIT_BYTES
        }
    }

    private fun isNonAudioErrorContentType(contentType: String): Boolean {
        return contentType.contains("application/json") ||
            contentType.contains("text/json") ||
            contentType.contains("application/xml") ||
            contentType.contains("text/xml") ||
            contentType.contains("text/html")
    }
}

internal fun buildAuthFreeAudioCacheKey(
    streamUrl: String,
    fallbackTrackId: String,
): String? {
    val uri = runCatching { URI(streamUrl) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "http" && scheme != "https") return null
    val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    val defaultPort = if (scheme == "https") 443 else 80
    val portSuffix = if (uri.port != -1 && uri.port != defaultPort) ":${uri.port}" else ""
    val normalizedPath = uri.rawPath.orEmpty().trimEnd('/')
    val serverId = "$scheme://$host$portSuffix$normalizedPath"

    val queryParams = parseQueryParams(uri.rawQuery)
    val timeOffset = queryParams["timeOffset"]?.toIntOrNull() ?: 0
    if (timeOffset > 0) return null

    val trackId = queryParams["id"]?.takeIf { it.isNotBlank() } ?: fallbackTrackId
    if (trackId.isBlank()) return null
    val format = queryParams["format"]?.takeIf { it.isNotBlank() }?.lowercase()
    val maxBitRate = queryParams["maxBitRate"]?.toIntOrNull()?.takeIf { it > 0 }
    return audioCacheKey(
        serverId = serverId,
        trackId = trackId,
        format = format,
        maxBitRate = maxBitRate,
    )
}

private fun parseQueryParams(rawQuery: String?): Map<String, String> {
    if (rawQuery.isNullOrBlank()) return emptyMap()
    val result = HashMap<String, String>()
    for (pair in rawQuery.split('&')) {
        if (pair.isEmpty()) continue
        val eqIdx = pair.indexOf('=')
        val rawKey = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
        val rawValue = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
        val key = decodeQueryComponent(rawKey)
        if (key.isEmpty() || result.containsKey(key)) continue
        result[key] = decodeQueryComponent(rawValue)
    }
    return result
}

private fun decodeQueryComponent(value: String): String =
    runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
