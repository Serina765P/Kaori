package com.kaori.shared.state

import com.kaori.shared.core.cache.AudioCacheManager
import com.kaori.shared.core.cache.InMemoryAudioCacheFileSystem
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KaoriAppControllerCacheTest {
    @Test
    fun updatePlaybackPreferencesSyncsAudioCacheLimitAndClearEmptiesCache() = runTest {
        val fileSystem = InMemoryAudioCacheFileSystem()
        val manager = AudioCacheManager(
            fileSystem = fileSystem,
            maxBytes = 512L * 1024 * 1024,
            clock = { 1_000L },
        )
        val tempFile = fileSystem.createTempFileOfSize(400L)
        assertTrue(manager.put("cached-track", tempFile, 400L))

        val controller = KaoriAppController(audioCacheManager = manager)
        try {
            assertEquals(400L, controller.audioCacheSizeBytes())

            val newLimit = 2L * 1024 * 1024 * 1024
            controller.updatePlaybackPreferences { it.copy(audioCacheLimitBytes = newLimit) }
            assertEquals(newLimit, controller.state.value.playbackPreferences.audioCacheLimitBytes)
            assertEquals(newLimit, manager.currentLimitBytes)

            controller.clearAudioCache()
            assertEquals(0L, controller.audioCacheSizeBytes())
            assertEquals(0L, manager.totalSizeBytes())
        } finally {
            controller.close()
        }
    }
}
