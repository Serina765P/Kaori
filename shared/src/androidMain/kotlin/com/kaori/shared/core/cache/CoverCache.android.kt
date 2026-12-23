package com.kaori.shared.core.cache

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
