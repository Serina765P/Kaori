package com.kaori.shared.core.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.openani.mediamp.source.UriMediaData

class DesktopPlaybackVolumeTest {
    @Test
    fun loadKeepsNewMediaPausedUntilTheEffectiveVolumeIsApplied() = runTest {
        val output = FakeDesktopGainOutput()
        val prepared = prepareDesktopPlayback(
            output, UriMediaData("test://fixture"), 250L, { true }, { 0.25f }, { true },
        )
        assertTrue(prepared)
        assertEquals(listOf("pause", "load:false:250", "volume:0.25", "play"), output.events)
    }

    @Test
    fun supersededLoadNeverAppliesVolumeOrStartsPlayback() = runTest {
        val output = FakeDesktopGainOutput(suspendLoad = true)
        var current = true
        var prepared = true
        val job = launch {
            prepared = prepareDesktopPlayback(
                output, UriMediaData("test://fixture"), 0L, { current }, { 1f }, { true },
            )
        }
        runCurrent()
        assertEquals(listOf("pause", "load:false:0"), output.events)
        current = false
        output.loadGate.complete(Unit)
        job.join()
        assertFalse(prepared)
        assertEquals(listOf("pause", "load:false:0"), output.events)
    }

    @Test
    fun volumeAndPauseChangesDuringLoadAreRespectedBeforeAnyOutput() = runTest {
        val output = FakeDesktopGainOutput(suspendLoad = true)
        var desiredVolume = 0.25f
        var desiredPlay = true
        val job = launch {
            prepareDesktopPlayback(
                output, UriMediaData("test://fixture"), 0L, { true },
                { desiredVolume }, { desiredPlay },
            )
        }
        runCurrent()
        desiredVolume = 0.4f
        desiredPlay = false
        output.loadGate.complete(Unit)
        job.join()
        assertEquals(listOf("pause", "load:false:0", "volume:0.4"), output.events)
    }
}

private class FakeDesktopGainOutput(private val suspendLoad: Boolean = false) : DesktopPlaybackOutput {
    val events = mutableListOf<String>()
    val loadGate = CompletableDeferred<Unit>()

    override fun pause() { events.add("pause") }

    override suspend fun loadPaused(data: UriMediaData, startPositionMillis: Long) {
        events.add("load:false:$startPositionMillis")
        if (suspendLoad) loadGate.await()
    }

    override fun setVolume(volume: Float) { events.add("volume:$volume") }

    override fun play() { events.add("play") }
}
