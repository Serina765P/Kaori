package com.kaori.shared.core.cache

import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import com.kaori.shared.core.data.kaoriAndroidApplicationContext
import okio.Path.Companion.toOkioPath
import java.io.File

private fun coverCacheDirectory(): File {
    val context = kaoriAndroidApplicationContext()
    val cacheDir = context?.cacheDir
    if (cacheDir != null) return File(cacheDir, "kaori_covers")
    val tempDir = System.getProperty("java.io.tmpdir")?.takeIf { it.isNotBlank() } ?: "."
    return File(tempDir, "kaori_covers")
}

actual fun coverCacheDirectoryPath(): String = coverCacheDirectory().absolutePath

actual fun clearCoverCache() {
    val context = kaoriAndroidApplicationContext()
    if (context != null) {
        val cleared = runCatching {
            val loader = SingletonImageLoader.get(context)
            loader.memoryCache?.clear()
            val diskCache = loader.diskCache
            if (diskCache != null) {
                diskCache.clear()
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (cleared) return
    }
    runCatching { coverCacheDirectory().deleteRecursively() }
}

actual fun coverCacheSizeBytes(): Long = coverCacheStats().totalBytes

actual fun coverCacheStats(): CacheDirectoryStats {
    val directory = coverCacheDirectory()
    return runCatching {
        if (!directory.exists()) {
            CacheDirectoryStats(path = directory.absolutePath)
        } else {
            var count = 0
            var bytes = 0L
            directory.walkTopDown().forEach { file ->
                if (file.isFile) {
                    bytes += file.length()
                    if (file.name.endsWith(".1")) {
                        count++
                    }
                }
            }
            CacheDirectoryStats(
                path = directory.absolutePath,
                fileCount = count,
                totalBytes = bytes,
            )
        }
    }.getOrElse {
        CacheDirectoryStats(path = directory.absolutePath)
    }
}

actual fun readCoverCacheBytes(url: String): ByteArray? {
    val context = kaoriAndroidApplicationContext() ?: return null
    val key = stableCoverCacheKey(url)
    return runCatching {
        val diskCache = SingletonImageLoader.get(context).diskCache ?: return@runCatching null
        val snapshot = diskCache.openSnapshot(key) ?: return@runCatching null
        try {
            snapshot.data.toFile().readBytes()
        } finally {
            snapshot.close()
        }
    }.getOrNull()
}

internal actual fun createPlatformCoverDiskCache(maxDiskCacheBytes: Long): DiskCache =
    DiskCache.Builder()
        .directory(coverCacheDirectory().toOkioPath())
        .maxSizeBytes(maxDiskCacheBytes.coerceAtLeast(0L))
        .build()
