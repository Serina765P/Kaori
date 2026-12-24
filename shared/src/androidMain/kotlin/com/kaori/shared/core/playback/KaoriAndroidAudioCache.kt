package com.kaori.shared.core.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.kaori.shared.core.cache.CacheDirectoryStats
import com.kaori.shared.core.cache.FALLBACK_AUDIO_CACHE_LIMIT_BYTES
import com.kaori.shared.core.cache.audioCacheKey
import com.kaori.shared.core.cache.defaultAudioCacheLimitBytes
import com.kaori.shared.core.cache.getAvailableStorageBytes
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.createPlatformSettingsStorage
import com.kaori.shared.core.data.initKaoriAndroidSettingsStorage
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

@OptIn(UnstableApi::class)
object KaoriAndroidAudioCache {
    const val CACHE_DIR_NAME: String = "kaori_audio"
    const val NO_CACHE_KEY_PREFIX: String = "kaori-nocache:"

    private val lock = Any()

    @Volatile
    private var simpleCache: SimpleCache? = null

    fun cacheDirectory(context: Context): File = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)

    fun get(context: Context): SimpleCache {
        simpleCache?.let { return it }
        synchronized(lock) {
            simpleCache?.let { return it }
            val appContext = context.applicationContext
            val dir = cacheDirectory(appContext).apply { mkdirs() }
            val limitBytes = resolveInitialLimitBytes(appContext)
            val created = SimpleCache(
                dir,
                LeastRecentlyUsedCacheEvictor(limitBytes),
                StandaloneDatabaseProvider(appContext),
            )
            simpleCache = created
            return created
        }
    }

    fun cacheSpaceBytes(context: Context? = null): Long {
        val cache = simpleCache ?: context?.let { runCatching { get(it) }.getOrNull() } ?: return 0L
        return runCatching { cache.cacheSpace.coerceAtLeast(0L) }.getOrDefault(0L)
    }

    fun cacheStats(context: Context? = null): CacheDirectoryStats {
        val appContext = context?.applicationContext
        val dir = appContext?.let { cacheDirectory(it) }
        val cache = simpleCache ?: appContext?.let { runCatching { get(it) }.getOrNull() }
        if (cache == null) {
            return CacheDirectoryStats(path = dir?.absolutePath.orEmpty())
        }
        val bytes = runCatching { cache.cacheSpace.coerceAtLeast(0L) }.getOrDefault(0L)
        val count = runCatching { ArrayList(cache.keys).size }.getOrDefault(0)
        return CacheDirectoryStats(
            path = dir?.absolutePath.orEmpty(),
            fileCount = count,
            totalBytes = bytes,
        )
    }

    fun clear(context: Context? = null) {
        val cache = simpleCache ?: context?.let { runCatching { get(it) }.getOrNull() } ?: return
        synchronized(lock) {
            val keys = runCatching { ArrayList(cache.keys) }.getOrDefault(emptyList())
            for (key in keys) {
                runCatching { cache.removeResource(key) }
            }
        }
    }

    fun createDataSourceFactory(context: Context): DataSource.Factory {
        val appContext = context.applicationContext
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
        val directFactory = DefaultDataSource.Factory(appContext, httpFactory)
        val cacheFactory = lazy {
            CacheDataSource.Factory()
                .setCache(get(appContext))
                .setUpstreamDataSourceFactory(httpFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        }
        return RoutingAudioDataSourceFactory(
            cacheFactory = cacheFactory,
            directFactory = directFactory,
        )
    }

    fun noCacheKey(trackId: String): String = "$NO_CACHE_KEY_PREFIX$trackId"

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

    private fun resolveInitialLimitBytes(appContext: Context): Long {
        return runCatching {
            initKaoriAndroidSettingsStorage(appContext)
            val saved = KaoriSettingsRepository(createPlatformSettingsStorage()).load().audioCacheLimitBytes
            if (saved > 0L) saved else defaultAudioCacheLimitBytes(getAvailableStorageBytes())
        }.getOrElse {
            FALLBACK_AUDIO_CACHE_LIMIT_BYTES
        }
    }

    private class RoutingAudioDataSourceFactory(
        private val cacheFactory: Lazy<DataSource.Factory>,
        private val directFactory: DataSource.Factory,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = RoutingAudioDataSource(
            cacheDataSource = cacheFactory.value.createDataSource(),
            directDataSource = directFactory.createDataSource(),
        )
    }

    private class RoutingAudioDataSource(
        private val cacheDataSource: DataSource,
        private val directDataSource: DataSource,
    ) : DataSource {
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            cacheDataSource.addTransferListener(transferListener)
            directDataSource.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val scheme = dataSpec.uri.scheme?.lowercase()
            val isHttp = scheme == "http" || scheme == "https"
            val key = dataSpec.key
            val bypassCache = !isHttp || key == null || key.startsWith(NO_CACHE_KEY_PREFIX)
            val chosen = if (bypassCache) directDataSource else cacheDataSource
            active = chosen
            return chosen.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            return active?.read(buffer, offset, length) ?: -1
        }

        override fun getUri() = active?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            active?.responseHeaders ?: emptyMap()

        override fun close() {
            val current = active
            active = null
            current?.close()
        }
    }
}

fun clearKaoriAndroidAudioCache(context: Context? = null) {
    KaoriAndroidAudioCache.clear(context)
}

fun kaoriAndroidAudioCacheSizeBytes(context: Context? = null): Long {
    return KaoriAndroidAudioCache.cacheSpaceBytes(context)
}

fun kaoriAndroidAudioCacheStats(context: Context? = null): CacheDirectoryStats {
    return KaoriAndroidAudioCache.cacheStats(context)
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
