package com.kaori.shared.core.playback

import com.kaori.shared.core.data.InMemorySettingsStorage
import com.kaori.shared.core.network.SubsonicApiException
import com.kaori.shared.core.network.SubsonicNetworkException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScrobbleQueueTest {
    @Test
    fun shouldScrobbleAppliesDurationAndPositionThresholds() {
        assertFalse(shouldScrobble(positionMillis = 600_000L, durationMillis = 29_999L))
        assertFalse(shouldScrobble(positionMillis = 14_999L, durationMillis = 30_000L))
        assertTrue(shouldScrobble(positionMillis = 15_000L, durationMillis = 30_000L))
        assertFalse(shouldScrobble(positionMillis = 49_999L, durationMillis = 100_000L))
        assertTrue(shouldScrobble(positionMillis = 50_000L, durationMillis = 100_000L))
        assertFalse(shouldScrobble(positionMillis = 239_999L, durationMillis = 1_000_000L))
        assertTrue(shouldScrobble(positionMillis = 240_000L, durationMillis = 1_000_000L))
        assertTrue(ScrobbleQueue.shouldScrobble(positionMillis = 15_000L, durationMillis = 30_000L))
        val queue = ScrobbleQueue(InMemorySettingsStorage())
        assertTrue(queue.shouldScrobble(positionMillis = 15_000L, durationMillis = 30_000L))
    }

    @Test
    fun dedupeKeyPreventsDuplicateEnqueueAndResend() = runTest {
        val storage = InMemorySettingsStorage()
        val queue = ScrobbleQueue(storage)
        val item = PendingScrobble(
            dedupeKey = ScrobbleQueue.dedupeKey("srv", "t-1", "session"),
            serverId = "srv",
            trackId = "t-1",
            playedAtMillis = 1_000L,
        )
        assertEquals("srv:t-1:session", item.dedupeKey)

        assertTrue(queue.enqueue(item))
        assertFalse(queue.enqueue(item.copy(playedAtMillis = 2_000L)))
        assertEquals(1, queue.pending.size)

        val sent = mutableListOf<String>()
        assertEquals(1, queue.flush("srv") { sent += it.dedupeKey })
        assertEquals(listOf("srv:t-1:session"), sent)
        assertTrue(queue.pending.isEmpty())

        assertFalse(queue.enqueue(item))
        assertFalse(ScrobbleQueue(storage).enqueue(item))
        assertEquals(0, ScrobbleQueue(storage).flush("srv") { sent += it.dedupeKey })
        assertEquals(1, sent.size)
    }

    @Test
    fun queuePersistsAcrossRestartsAndFlushesPerServer() = runTest {
        val storage = InMemorySettingsStorage()
        val queue = ScrobbleQueue(storage)
        assertTrue(queue.enqueue("s1", "t1", "p1", 1L))
        assertTrue(queue.enqueue("s1", "t2", "p1", 2L))
        assertTrue(queue.enqueue("s2", "t3", "p1", 3L))

        val restored = ScrobbleQueue(storage)
        assertEquals(3, restored.pending.size)
        assertEquals("s1:t1:p1", restored.pending.first().dedupeKey)

        val sent = mutableListOf<String>()
        assertEquals(2, restored.flush("s1") { sent += it.trackId })
        assertEquals(listOf("t1", "t2"), sent)
        assertEquals(listOf("s2:t3:p1"), restored.pending.map { it.dedupeKey })
    }

    @Test
    fun networkFailureKeepsQueueForNextFlush() = runTest {
        val queue = ScrobbleQueue(InMemorySettingsStorage())
        assertTrue(queue.enqueue("s1", "t1", "p1", 1L))
        assertTrue(queue.enqueue("s1", "t2", "p1", 2L))

        val attempted = mutableListOf<String>()
        val failed = queue.flush("s1") {
            attempted += it.trackId
            throw SubsonicNetworkException()
        }
        assertEquals(0, failed)
        assertEquals(listOf("t1"), attempted)
        assertEquals(2, queue.pending.size)

        val sent = mutableListOf<String>()
        assertEquals(2, queue.flush("s1") { sent += it.trackId })
        assertEquals(listOf("t1", "t2"), sent)
        assertTrue(queue.pending.isEmpty())
    }

    @Test
    fun credentialErrorAbortsFlushAndKeepsQueue() = runTest {
        listOf(40, 44).forEach { code ->
            val queue = ScrobbleQueue(InMemorySettingsStorage())
            assertTrue(queue.enqueue("s1", "t1", "p1", 1L))
            assertTrue(queue.enqueue("s1", "t2", "p1", 2L))

            var attempts = 0
            val sentCount = queue.flush("s1") {
                attempts++
                throw SubsonicApiException(code = code, serverMessage = "denied")
            }
            assertEquals(0, sentCount)
            assertEquals(1, attempts)
            assertEquals(2, queue.pending.size)
        }
    }

    @Test
    fun notFoundErrorDiscardsItemAndContinuesFlush() = runTest {
        val queue = ScrobbleQueue(InMemorySettingsStorage())
        assertTrue(queue.enqueue("s1", "t1", "p1", 1L))
        assertTrue(queue.enqueue("s1", "t2", "p1", 2L))
        assertTrue(queue.enqueue("s1", "t3", "p1", 3L))

        val attempted = mutableListOf<String>()
        val sentCount = queue.flush("s1") { item ->
            attempted += item.trackId
            if (item.trackId == "t2") {
                throw SubsonicApiException(code = 70, serverMessage = "missing")
            }
        }

        assertEquals(2, sentCount)
        assertEquals(listOf("t1", "t2", "t3"), attempted)
        assertTrue(queue.pending.isEmpty())
    }
}
