package com.kaori.shared.core.playback

import com.kaori.shared.core.data.KaoriSettingsStorage
import com.kaori.shared.core.data.createScrobbleQueueStorage
import com.kaori.shared.core.network.KaoriJson
import com.kaori.shared.core.network.SubsonicApiException
import com.kaori.shared.core.network.SubsonicErrorCodes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlin.math.min

@Serializable
data class PendingScrobble(
    val dedupeKey: String,
    val serverId: String,
    val trackId: String,
    val playedAtMillis: Long,
)

@Serializable
private data class ScrobbleQueueSnapshot(
    val pending: List<PendingScrobble> = emptyList(),
    val sentKeys: List<String> = emptyList(),
)

fun shouldScrobble(positionMillis: Long, durationMillis: Long): Boolean {
    if (durationMillis < 30_000L) return false
    val threshold = min(durationMillis / 2L, 240_000L)
    return positionMillis >= threshold
}

fun scrobbleDedupeKey(serverId: String, trackId: String, playSessionId: String): String =
    "$serverId:$trackId:$playSessionId"

class ScrobbleQueue(
    private val storage: KaoriSettingsStorage = createScrobbleQueueStorage(),
) {
    private val mutex = Mutex()
    private val pendingItems = mutableListOf<PendingScrobble>()
    private val sentKeys = mutableSetOf<String>()
    private val sentOrder = mutableListOf<String>()

    init {
        val raw = storage.read()
        if (!raw.isNullOrBlank()) {
            runCatching { KaoriJson.decodeFromString<ScrobbleQueueSnapshot>(raw) }
                .getOrNull()
                ?.let { snapshot ->
                    snapshot.pending.forEach { item ->
                        if (pendingItems.none { it.dedupeKey == item.dedupeKey }) {
                            pendingItems.add(item)
                        }
                    }
                    snapshot.sentKeys.forEach(::rememberSentKey)
                }
        }
    }

    val pending: List<PendingScrobble>
        get() = pendingItems.toList()

    fun shouldScrobble(positionMillis: Long, durationMillis: Long): Boolean =
        com.kaori.shared.core.playback.shouldScrobble(positionMillis, durationMillis)

    fun enqueue(scrobble: PendingScrobble): Boolean {
        if (scrobble.dedupeKey.isBlank()) return false
        if (scrobble.dedupeKey in sentKeys) return false
        if (pendingItems.any { it.dedupeKey == scrobble.dedupeKey }) return false
        pendingItems.add(scrobble)
        persist()
        return true
    }

    fun enqueue(
        serverId: String,
        trackId: String,
        playSessionId: String,
        playedAtMillis: Long,
    ): Boolean = enqueue(
        PendingScrobble(
            dedupeKey = scrobbleDedupeKey(serverId, trackId, playSessionId),
            serverId = serverId,
            trackId = trackId,
            playedAtMillis = playedAtMillis,
        ),
    )

    suspend fun flush(
        serverId: String,
        sender: suspend (PendingScrobble) -> Unit,
    ): Int = mutex.withLock {
        var sent = 0
        while (true) {
            val next = pendingItems.firstOrNull { it.serverId == serverId } ?: break
            try {
                sender(next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SubsonicApiException) {
                if (e.isCredentialError) {
                    persist()
                    return@withLock sent
                }
                if (e.code == SubsonicErrorCodes.NOT_FOUND) {
                    pendingItems.remove(next)
                    persist()
                    continue
                }
                persist()
                return@withLock sent
            } catch (_: Exception) {
                persist()
                return@withLock sent
            }
            pendingItems.remove(next)
            rememberSentKey(next.dedupeKey)
            persist()
            sent++
        }
        sent
    }

    private fun rememberSentKey(key: String) {
        if (sentKeys.add(key)) {
            sentOrder.add(key)
            while (sentOrder.size > MAX_SENT_KEYS) {
                val oldest = sentOrder.removeAt(0)
                sentKeys.remove(oldest)
            }
        }
    }

    private fun persist() {
        val snapshot = ScrobbleQueueSnapshot(
            pending = pendingItems.toList(),
            sentKeys = sentOrder.toList(),
        )
        runCatching { storage.write(KaoriJson.encodeToString(snapshot)) }
    }

    companion object {
        private const val MAX_SENT_KEYS = 256

        fun shouldScrobble(positionMillis: Long, durationMillis: Long): Boolean =
            com.kaori.shared.core.playback.shouldScrobble(positionMillis, durationMillis)

        fun dedupeKey(serverId: String, trackId: String, playSessionId: String): String =
            scrobbleDedupeKey(serverId, trackId, playSessionId)
    }
}
