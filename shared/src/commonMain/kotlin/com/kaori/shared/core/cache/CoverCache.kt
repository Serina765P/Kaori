package com.kaori.shared.core.cache

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.Uri
import coil3.disk.DiskCache
import coil3.intercept.Interceptor
import coil3.key.Keyer
import coil3.memory.MemoryCache
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ImageResult
import coil3.request.Options

const val DEFAULT_COVER_DISK_CACHE_BYTES: Long = 256L * 1024 * 1024
const val COVER_MEMORY_CACHE_PERCENT: Double = 0.25

data class CacheDirectoryStats(
    val path: String = "",
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
)

expect fun coverCacheDirectoryPath(): String

expect fun clearCoverCache()

expect fun coverCacheSizeBytes(): Long

expect fun coverCacheStats(): CacheDirectoryStats

expect fun readCoverCacheBytes(url: String): ByteArray?

internal expect fun createPlatformCoverDiskCache(maxDiskCacheBytes: Long): DiskCache

/**
 * Produces a stable, credential-free cache key for Subsonic `getCoverArt` URLs so
 * Coil memory and disk caches survive app restarts, salt rotations, and token refresh.
 * Non-`getCoverArt` URLs are returned unchanged.
 */
fun stableCoverCacheKey(url: String): String = parseStableCoverCacheKey(url) ?: url

private fun parseStableCoverCacheKey(url: String): String? {
    if (url.isBlank()) return null
    val schemeSep = url.indexOf("://")
    if (schemeSep <= 0) return null
    val scheme = url.substring(0, schemeSep).lowercase()
    if (scheme != "http" && scheme != "https") return null

    val afterScheme = schemeSep + 3
    val fragmentIdx = url.indexOf('#', startIndex = afterScheme)
    val withoutFragment = if (fragmentIdx >= 0) url.substring(0, fragmentIdx) else url

    val pathStart = withoutFragment.indexOf('/', startIndex = afterScheme)
    val queryStart = withoutFragment.indexOf('?', startIndex = afterScheme)
    val authorityEnd = when {
        pathStart >= 0 && queryStart >= 0 -> minOf(pathStart, queryStart)
        pathStart >= 0 -> pathStart
        queryStart >= 0 -> queryStart
        else -> withoutFragment.length
    }
    val rawAuthority = withoutFragment.substring(afterScheme, authorityEnd)
    val atIdx = rawAuthority.lastIndexOf('@')
    val hostPort = if (atIdx >= 0) rawAuthority.substring(atIdx + 1) else rawAuthority
    if (hostPort.isEmpty()) return null

    val host: String
    val rawPort: String?
    if (hostPort.startsWith('[')) {
        val closeBracket = hostPort.indexOf(']')
        if (closeBracket <= 1) return null
        host = hostPort.substring(0, closeBracket + 1).lowercase()
        rawPort = when {
            closeBracket == hostPort.lastIndex -> null
            hostPort[closeBracket + 1] == ':' -> hostPort.substring(closeBracket + 2)
            else -> return null
        }
    } else {
        val colonIdx = hostPort.indexOf(':')
        if (colonIdx >= 0) {
            if (hostPort.indexOf(':', startIndex = colonIdx + 1) >= 0) return null
            host = hostPort.substring(0, colonIdx).lowercase()
            rawPort = hostPort.substring(colonIdx + 1)
        } else {
            host = hostPort.lowercase()
            rawPort = null
        }
    }
    if (host.isEmpty()) return null

    val portSuffix = if (!rawPort.isNullOrEmpty()) {
        if (!rawPort.all { it in '0'..'9' }) return null
        val port = rawPort.toIntOrNull() ?: return null
        val defaultPort = if (scheme == "https") 443 else 80
        if (port == defaultPort) "" else ":$port"
    } else {
        ""
    }

    val rawPath = if (pathStart >= 0 && (queryStart < 0 || pathStart < queryStart)) {
        val pathEnd = if (queryStart >= 0) queryStart else withoutFragment.length
        withoutFragment.substring(pathStart, pathEnd)
    } else {
        ""
    }
    val cleanPath = rawPath.trimEnd('/')
    if (
        !cleanPath.endsWith("/getCoverArt", ignoreCase = true) &&
        !cleanPath.endsWith("/getCoverArt.view", ignoreCase = true)
    ) {
        return null
    }

    val rawQuery = if (queryStart >= 0 && queryStart + 1 < withoutFragment.length) {
        withoutFragment.substring(queryStart + 1)
    } else {
        ""
    }
    var idValue: String? = null
    var sizeValue: String? = null
    for (pair in rawQuery.split('&')) {
        if (pair.isEmpty()) continue
        val eqIdx = pair.indexOf('=')
        if (eqIdx <= 0) continue
        val key = pair.substring(0, eqIdx)
        val value = pair.substring(eqIdx + 1)
        if (value.isEmpty()) continue
        when (key) {
            "id" -> if (idValue == null) idValue = value
            "size" -> if (sizeValue == null) sizeValue = value
        }
    }
    val id = idValue ?: return null
    val normalizedQuery = if (sizeValue != null) "id=$id&size=$sizeValue" else "id=$id"
    return "$scheme://$host$portSuffix$cleanPath?$normalizedQuery"
}

object KaoriCoverKeyer : Keyer<String> {
    override fun key(data: String, options: Options): String? = parseStableCoverCacheKey(data)
}

private object KaoriCoverUriKeyer : Keyer<Uri> {
    override fun key(data: Uri, options: Options): String? = parseStableCoverCacheKey(data.toString())
}

private object KaoriCoverCacheKeyInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val rawUrl = when (val data = request.data) {
            is String -> data
            is Uri -> data.toString()
            else -> null
        }
        val stableKey = rawUrl?.let(::parseStableCoverCacheKey) ?: return chain.proceed()
        val needsMemoryKey = request.memoryCacheKey == null
        val needsDiskKey = request.diskCacheKey == null
        if (!needsMemoryKey && !needsDiskKey) {
            return chain.proceed()
        }
        val updated = request.newBuilder()
            .apply {
                if (needsMemoryKey) memoryCacheKey(stableKey)
                if (needsDiskKey) diskCacheKey(stableKey)
            }
            .build()
        return chain.withRequest(updated).proceed()
    }
}

fun buildKaoriImageLoader(
    context: PlatformContext,
    maxDiskCacheBytes: Long = DEFAULT_COVER_DISK_CACHE_BYTES,
): ImageLoader = ImageLoader.Builder(context)
    .memoryCache {
        MemoryCache.Builder()
            .maxSizePercent(context, COVER_MEMORY_CACHE_PERCENT)
            .build()
    }
    .diskCache {
        createPlatformCoverDiskCache(maxDiskCacheBytes.coerceAtLeast(0L))
    }
    .components {
        add(KaoriCoverCacheKeyInterceptor)
        add(KaoriCoverKeyer, String::class)
        add(KaoriCoverUriKeyer, Uri::class)
        add(KtorNetworkFetcherFactory())
    }
    .build()
