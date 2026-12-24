package com.kaori.shared.core.cache

import com.kaori.shared.core.network.KaoriJson
import com.kaori.shared.core.network.Md5
import com.kaori.shared.core.playback.currentEpochMillis
import com.kaori.shared.core.util.synchronizedBlock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

expect fun getAvailableStorageBytes(): Long

expect fun createPlatformAudioCacheFileSystem(): AudioCacheFileSystem

expect fun platformAudioCacheSizeBytes(): Long

expect fun platformAudioCacheStats(): CacheDirectoryStats

expect fun platformClearAudioCache()

const val MIN_AUDIO_CACHE_LIMIT_BYTES: Long = 512L * 1024 * 1024
const val MAX_AUDIO_CACHE_LIMIT_BYTES: Long = 8L * 1024 * 1024 * 1024
const val FALLBACK_AUDIO_CACHE_LIMIT_BYTES: Long = 1L * 1024 * 1024 * 1024

fun defaultAudioCacheLimitBytes(availableBytes: Long): Long {
    if (availableBytes <= 0L) return FALLBACK_AUDIO_CACHE_LIMIT_BYTES
    return (availableBytes / 10L).coerceIn(MIN_AUDIO_CACHE_LIMIT_BYTES, MAX_AUDIO_CACHE_LIMIT_BYTES)
}

fun audioCacheKey(
    serverId: String,
    trackId: String,
    format: String? = null,
    maxBitRate: Int? = null,
): String = Md5.hash("$serverId:$trackId:${format ?: "orig"}:${maxBitRate ?: 0}")

fun audioCacheFileName(
    serverId: String,
    trackId: String,
    format: String? = null,
    maxBitRate: Int? = null,
): String = "${audioCacheKey(serverId, trackId, format, maxBitRate)}.bin"

interface AudioCacheFileSystem {
    val isPlatformStorage: Boolean get() = false

    fun directoryPath(): String
    fun readIndexText(): String?
    fun writeIndexText(text: String)
    fun exists(fileName: String): Boolean
    fun sizeOf(fileName: String): Long
    fun delete(fileName: String): Boolean
    fun listFileNames(): List<String>
    fun moveFile(sourcePath: String, targetFileName: String): Boolean
    fun pathOf(fileName: String): String
}

@Serializable
data class CacheEntry(
    val key: String,
    val sizeBytes: Long,
    val lastAccessMillis: Long,
)

@Serializable
private data class AudioCacheIndex(
    val version: Int = 1,
    val entries: List<CacheEntry> = emptyList(),
)

class AudioCacheManager(
    private val fileSystem: AudioCacheFileSystem,
    maxBytes: Long = defaultAudioCacheLimitBytes(getAvailableStorageBytes()),
    private val clock: () -> Long = { currentEpochMillis() },
    loadOnInit: Boolean = true,
) {
    private val lock = Any()
    private val entries = LinkedHashMap<String, CacheEntry>()
    private var limitBytes: Long = maxBytes.coerceAtLeast(0L)
    private var lastTimestamp: Long = 0L
    private var loaded = false

    init {
        if (loadOnInit) {
            synchronizedBlock(lock) {
                ensureLoadedLocked()
            }
        }
    }

    val currentLimitBytes: Long
        get() = synchronizedBlock(lock) {
            ensureLoadedLocked()
            limitBytes
        }

    val usesPlatformStorage: Boolean
        get() = fileSystem.isPlatformStorage

    fun touch(key: String) {
        synchronizedBlock(lock) {
            ensureLoadedLocked()
            val existing = entries[key] ?: return@synchronizedBlock
            if (!fileSystem.exists(fileName(key))) {
                entries.remove(key)
                persistLocked()
                return@synchronizedBlock
            }
            entries[key] = existing.copy(lastAccessMillis = nextTimestampLocked())
            persistLocked()
        }
    }

    fun lookupPath(key: String): String? = synchronizedBlock(lock) {
        ensureLoadedLocked()
        entries[key] ?: return@synchronizedBlock null
        val name = fileName(key)
        if (!fileSystem.exists(name)) {
            entries.remove(key)
            persistLocked()
            return@synchronizedBlock null
        }
        fileSystem.pathOf(name)
    }

    fun put(key: String, tempFile: String, sizeBytes: Long): Boolean = synchronizedBlock(lock) {
        ensureLoadedLocked()
        if (key.isBlank() || tempFile.isBlank()) return@synchronizedBlock false
        val safeSize = sizeBytes.coerceAtLeast(0L)
        if (!fileSystem.moveFile(tempFile, fileName(key))) {
            return@synchronizedBlock false
        }
        entries.remove(key)
        entries[key] = CacheEntry(
            key = key,
            sizeBytes = safeSize,
            lastAccessMillis = nextTimestampLocked(),
        )
        evictUntilWithinLimitLocked()
        persistLocked()
        entries.containsKey(key)
    }

    fun totalSizeBytes(): Long = synchronizedBlock(lock) {
        ensureLoadedLocked()
        refreshFromDiskLocked()
        totalSizeLocked()
    }

    fun fileCount(): Int = synchronizedBlock(lock) {
        ensureLoadedLocked()
        refreshFromDiskLocked()
        entries.size
    }

    fun directoryPath(): String = fileSystem.directoryPath()

    fun cachedKeys(): Set<String> = synchronizedBlock(lock) {
        if (fileSystem.isPlatformStorage) {
            val raw = fileSystem.readIndexText()?.takeIf { it.isNotBlank() }
                ?: return@synchronizedBlock if (loaded) entries.keys.toSet() else emptySet()
            val decoded = runCatching {
                KaoriJson.decodeFromString<AudioCacheIndex>(raw)
            }.getOrNull() ?: return@synchronizedBlock if (loaded) entries.keys.toSet() else emptySet()
            return@synchronizedBlock buildSet {
                decoded.entries.forEach { entry ->
                    if (entry.key.isNotBlank() && fileSystem.exists(fileName(entry.key))) {
                        add(entry.key)
                    }
                }
            }
        }
        ensureLoadedLocked()
        entries.keys.toSet()
    }

    fun stats(): CacheDirectoryStats = synchronizedBlock(lock) {
        ensureLoadedLocked()
        refreshFromDiskLocked()
        CacheDirectoryStats(
            path = fileSystem.directoryPath(),
            fileCount = entries.size,
            totalBytes = totalSizeLocked(),
        )
    }

    fun clear() {
        synchronizedBlock(lock) {
            ensureLoadedLocked()
            refreshFromDiskLocked()
            val names = entries.keys.map { fileName(it) }.toMutableSet()
            names.addAll(fileSystem.listFileNames().filter { it.endsWith(".bin") })
            names.forEach { fileSystem.delete(it) }
            entries.clear()
            persistLocked()
        }
    }

    fun setLimitBytes(bytes: Long) {
        synchronizedBlock(lock) {
            ensureLoadedLocked()
            limitBytes = bytes.coerceAtLeast(0L)
            evictUntilWithinLimitLocked()
            persistLocked()
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        val raw = fileSystem.readIndexText()?.takeIf { it.isNotBlank() } ?: return
        val decoded = runCatching {
            KaoriJson.decodeFromString<AudioCacheIndex>(raw)
        }.getOrNull() ?: return
        var changed = false
        decoded.entries.forEach { entry ->
            if (entry.key.isBlank()) {
                changed = true
                return@forEach
            }
            if (!fileSystem.exists(fileName(entry.key))) {
                changed = true
                return@forEach
            }
            if (entries.put(entry.key, entry) != null) {
                changed = true
            }
        }
        lastTimestamp = entries.values.maxOfOrNull { it.lastAccessMillis } ?: 0L
        if (evictUntilWithinLimitLocked()) {
            changed = true
        }
        if (changed) {
            persistLocked()
        }
    }

    /**
     * Re-reads the persisted index so external cache writers (e.g. the desktop stream cache
     * running during playback) are reflected in settings without restarting the app.
     */
    private fun refreshFromDiskLocked() {
        val raw = fileSystem.readIndexText()?.takeIf { it.isNotBlank() }
        entries.clear()
        if (raw == null) return
        val decoded = runCatching {
            KaoriJson.decodeFromString<AudioCacheIndex>(raw)
        }.getOrNull() ?: return
        var changed = false
        decoded.entries.forEach { entry ->
            if (entry.key.isBlank()) {
                changed = true
                return@forEach
            }
            if (!fileSystem.exists(fileName(entry.key))) {
                changed = true
                return@forEach
            }
            if (entries.put(entry.key, entry) != null) {
                changed = true
            }
        }
        lastTimestamp = maxOf(lastTimestamp, entries.values.maxOfOrNull { it.lastAccessMillis } ?: 0L)
        if (evictUntilWithinLimitLocked()) {
            changed = true
        }
        if (changed) {
            persistLocked()
        }
    }

    private fun nextTimestampLocked(): Long {
        val raw = clock()
        val next = if (raw > lastTimestamp) raw else lastTimestamp + 1L
        lastTimestamp = next
        return next
    }

    private fun totalSizeLocked(): Long = entries.values.sumOf { it.sizeBytes }

    private fun evictUntilWithinLimitLocked(): Boolean {
        var total = totalSizeLocked()
        if (total <= limitBytes) return false
        var changed = false
        val evictionOrder = entries.values.sortedWith(
            compareBy<CacheEntry> { it.lastAccessMillis }.thenBy { it.key },
        )
        for (entry in evictionOrder) {
            if (total <= limitBytes) break
            entries.remove(entry.key)
            fileSystem.delete(fileName(entry.key))
            total -= entry.sizeBytes
            changed = true
        }
        return changed
    }

    private fun persistLocked() {
        val index = AudioCacheIndex(entries = entries.values.toList())
        val encoded = KaoriJson.encodeToString(index)
        runCatching { fileSystem.writeIndexText(encoded) }
    }

    private fun fileName(key: String): String = "$key.bin"

    companion object {
        const val INDEX_FILE_NAME = "cache_index.json"

        fun cacheKey(
            serverId: String,
            trackId: String,
            format: String? = null,
            maxBitRate: Int? = null,
        ): String = audioCacheKey(serverId, trackId, format, maxBitRate)

        fun cacheFileName(
            serverId: String,
            trackId: String,
            format: String? = null,
            maxBitRate: Int? = null,
        ): String = audioCacheFileName(serverId, trackId, format, maxBitRate)
    }
}

class InMemoryAudioCacheFileSystem(
    private val directory: String = "memory://kaori-audio-cache",
) : AudioCacheFileSystem {
    private val cacheFiles = LinkedHashMap<String, Long>()
    private val tempFiles = LinkedHashMap<String, Long>()
    private var indexText: String? = null
    private var tempCounter = 0

    fun createTempFile(name: String, sizeBytes: Long): String {
        val path = "${directory.trimEnd('/')}/$name"
        tempFiles[path] = sizeBytes.coerceAtLeast(0L)
        return path
    }

    fun createTempFileOfSize(sizeBytes: Long): String =
        createTempFile("temp-${tempCounter++}.tmp", sizeBytes)

    fun cacheFilesSnapshot(): Map<String, Long> = cacheFiles.toMap()

    fun indexTextSnapshot(): String? = indexText

    override fun directoryPath(): String = directory

    override fun readIndexText(): String? = indexText

    override fun writeIndexText(text: String) {
        indexText = text
    }

    override fun exists(fileName: String): Boolean = cacheFiles.containsKey(fileName)

    override fun sizeOf(fileName: String): Long = cacheFiles[fileName] ?: 0L

    override fun delete(fileName: String): Boolean = cacheFiles.remove(fileName) != null

    override fun listFileNames(): List<String> = cacheFiles.keys.toList()

    override fun moveFile(sourcePath: String, targetFileName: String): Boolean {
        val size = tempFiles.remove(sourcePath) ?: return false
        cacheFiles[targetFileName] = size
        return true
    }

    override fun pathOf(fileName: String): String = "${directory.trimEnd('/')}/$fileName"
}
