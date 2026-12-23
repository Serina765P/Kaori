package com.kaori.shared.core.cache

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.ktor3.KtorNetworkFetcherFactory

const val DEFAULT_COVER_DISK_CACHE_BYTES: Long = 256L * 1024 * 1024
const val COVER_MEMORY_CACHE_PERCENT: Double = 0.25

expect fun coverCacheDirectoryPath(): String

expect fun clearCoverCache()

expect fun coverCacheSizeBytes(): Long

internal expect fun createPlatformCoverDiskCache(maxDiskCacheBytes: Long): DiskCache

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
        add(KtorNetworkFetcherFactory())
    }
    .build()
