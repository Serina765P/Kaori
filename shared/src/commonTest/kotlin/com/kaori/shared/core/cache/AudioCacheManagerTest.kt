package com.kaori.shared.core.cache

import com.kaori.shared.core.network.Md5
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioCacheManagerTest {
    @Test
    fun defaultAudioCacheLimitUsesTenPercentClampedBetween512MbAnd8Gb() {
        assertEquals(512L * MB, defaultAudioCacheLimitBytes(1L * GB))
        assertEquals(2L * GB, defaultAudioCacheLimitBytes(20L * GB))
        assertEquals(8L * GB, defaultAudioCacheLimitBytes(200L * GB))
        assertEquals(1L * GB, defaultAudioCacheLimitBytes(0L))
        assertEquals(1L * GB, defaultAudioCacheLimitBytes(-1L))
        assertEquals(512L * MB, MIN_AUDIO_CACHE_LIMIT_BYTES)
        assertEquals(8L * GB, MAX_AUDIO_CACHE_LIMIT_BYTES)
    }

    @Test
    fun cacheKeyUsesMd5OfIdentityTupleAndProducesSafeFileName() {
        val key = audioCacheKey("srv-1", "track/1:2?x=1", format = "mp3", maxBitRate = 320)
        assertEquals(Md5.hash("srv-1:track/1:2?x=1:mp3:320"), key)
        assertEquals("$key.bin", audioCacheFileName("srv-1", "track/1:2?x=1", format = "mp3", maxBitRate = 320))

        val defaultKey = AudioCacheManager.cacheKey("srv-1", "track-1")
        assertEquals(Md5.hash("srv-1:track-1:orig:0"), defaultKey)

        val fileName = AudioCacheManager.cacheFileName("srv-1", "track-1")
        assertEquals("$defaultKey.bin", fileName)
        assertTrue(fileName.all { it.isLetterOrDigit() || it == '.' })
        assertFalse(fileName.contains("/"))
        assertFalse(fileName.contains(":"))
        assertFalse(fileName.contains("?"))
    }

    @Test
    fun putEvictsLeastRecentlyUsedEntryUntilWithinLimit() {
        val fileSystem = InMemoryAudioCacheFileSystem()
        var now = 1_000L
        val manager = AudioCacheManager(
            fileSystem = fileSystem,
            maxBytes = 300L,
            clock = { now },
        )

        assertTrue(manager.put("key-a", fileSystem.createTempFileOfSize(100L), 100L))
        now += 1_000L
        assertTrue(manager.put("key-b", fileSystem.createTempFileOfSize(100L), 100L))
        now += 1_000L
        assertTrue(manager.put("key-c", fileSystem.createTempFileOfSize(100L), 100L))
        assertEquals(300L, manager.totalSizeBytes())

        now += 1_000L
        manager.touch("key-a")
        now += 1_000L
        assertTrue(manager.put("key-d", fileSystem.createTempFileOfSize(100L), 100L))

        assertEquals(300L, manager.totalSizeBytes())
        assertNull(manager.lookupPath("key-b"))
        assertFalse(fileSystem.exists("key-b.bin"))
        assertEquals(fileSystem.pathOf("key-a.bin"), assertNotNull(manager.lookupPath("key-a")))
        assertNotNull(manager.lookupPath("key-c"))
        assertNotNull(manager.lookupPath("key-d"))

        val reloaded = AudioCacheManager(fileSystem = fileSystem, maxBytes = 300L, clock = { now })
        assertEquals(300L, reloaded.totalSizeBytes())
        assertNull(reloaded.lookupPath("key-b"))
        assertNotNull(reloaded.lookupPath("key-a"))
        assertNotNull(reloaded.lookupPath("key-d"))
    }

    @Test
    fun shrinkingLimitImmediatelyEvictsOldestEntries() {
        val fileSystem = InMemoryAudioCacheFileSystem()
        var now = 1_000L
        val manager = AudioCacheManager(
            fileSystem = fileSystem,
            maxBytes = 300L,
            clock = { now },
        )

        assertTrue(manager.put("key-a", fileSystem.createTempFileOfSize(100L), 100L))
        now += 1_000L
        assertTrue(manager.put("key-b", fileSystem.createTempFileOfSize(100L), 100L))
        now += 1_000L
        assertTrue(manager.put("key-c", fileSystem.createTempFileOfSize(100L), 100L))

        manager.setLimitBytes(150L)

        assertEquals(150L, manager.currentLimitBytes)
        assertEquals(100L, manager.totalSizeBytes())
        assertNull(manager.lookupPath("key-a"))
        assertNull(manager.lookupPath("key-b"))
        assertNotNull(manager.lookupPath("key-c"))
        assertFalse(fileSystem.exists("key-a.bin"))
        assertFalse(fileSystem.exists("key-b.bin"))
        assertTrue(fileSystem.exists("key-c.bin"))

        manager.setLimitBytes(0L)
        assertEquals(0L, manager.totalSizeBytes())
        assertTrue(fileSystem.cacheFilesSnapshot().isEmpty())
    }

    @Test
    fun clearRemovesAllEntriesAndCacheFiles() {
        val fileSystem = InMemoryAudioCacheFileSystem()
        var now = 1_000L
        val manager = AudioCacheManager(
            fileSystem = fileSystem,
            maxBytes = 1_000L,
            clock = { now },
        )
        assertTrue(manager.put("key-a", fileSystem.createTempFileOfSize(120L), 120L))
        now += 1_000L
        assertTrue(manager.put("key-b", fileSystem.createTempFileOfSize(80L), 80L))
        assertEquals(200L, manager.totalSizeBytes())

        manager.clear()

        assertEquals(0L, manager.totalSizeBytes())
        assertNull(manager.lookupPath("key-a"))
        assertNull(manager.lookupPath("key-b"))
        assertTrue(fileSystem.cacheFilesSnapshot().isEmpty())
        assertFalse(fileSystem.exists("key-a.bin"))
        assertFalse(fileSystem.exists("key-b.bin"))
        val emptyIndex = assertNotNull(fileSystem.readIndexText())
        assertTrue(emptyIndex.contains("\"entries\":[]"))
    }

    @Test
    fun putFailsWhenTempFileIsMissing() {
        val fileSystem = InMemoryAudioCacheFileSystem()
        val manager = AudioCacheManager(fileSystem = fileSystem, maxBytes = 1_000L, clock = { 1_000L })

        assertFalse(manager.put("key-missing", "memory://kaori-audio-cache/missing.tmp", 100L))
        assertEquals(0L, manager.totalSizeBytes())
        assertNull(manager.lookupPath("key-missing"))
    }

    @Test
    fun totalSizeAndClearRefreshIndexWrittenByAnotherManager() {
        val fileSystem = InMemoryAudioCacheFileSystem()
        var now = 1_000L
        val first = AudioCacheManager(
            fileSystem = fileSystem,
            maxBytes = 1_000L,
            clock = { now },
        )
        assertTrue(first.put("key-a", fileSystem.createTempFileOfSize(120L), 120L))

        now += 1_000L
        val second = AudioCacheManager(
            fileSystem = fileSystem,
            maxBytes = 1_000L,
            clock = { now },
        )
        assertTrue(second.put("key-b", fileSystem.createTempFileOfSize(80L), 80L))

        assertEquals(200L, first.totalSizeBytes())

        first.clear()
        assertEquals(0L, first.totalSizeBytes())
        assertEquals(0L, second.totalSizeBytes())
        assertTrue(fileSystem.cacheFilesSnapshot().isEmpty())
    }

    private companion object {
        const val MB = 1024L * 1024L
        const val GB = 1024L * MB
    }
}
