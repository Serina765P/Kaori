package com.kaori.shared.core.cache

import coil3.disk.DiskCache
import okio.Path.Companion.toOkioPath
import java.io.File

private fun coverCacheDirectory(): File {
    val home = System.getProperty("user.home")?.takeIf { it.isNotBlank() } ?: "."
    return File(home, ".kaori/cache/covers")
}

actual fun coverCacheDirectoryPath(): String = coverCacheDirectory().absolutePath

actual fun clearCoverCache() {
    runCatching { coverCacheDirectory().deleteRecursively() }
}

actual fun coverCacheSizeBytes(): Long = runCatching {
    val directory = coverCacheDirectory()
    if (!directory.exists()) return@runCatching 0L
    directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}.getOrDefault(0L)

internal actual fun createPlatformCoverDiskCache(maxDiskCacheBytes: Long): DiskCache =
    DiskCache.Builder()
        .directory(coverCacheDirectory().toOkioPath())
        .maxSizeBytes(maxDiskCacheBytes.coerceAtLeast(0L))
        .build()
