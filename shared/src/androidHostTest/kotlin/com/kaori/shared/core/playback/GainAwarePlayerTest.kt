package com.kaori.shared.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GainAwarePlayerTest {
    @Test
    fun incomingGainIsAppliedAfterStoppingOutgoingAudioForEveryLoadOverload() {
        val incoming = MediaItem.Builder().setMediaId("new").build()
        val loads: List<(Player) -> Unit> = listOf(
            { it.setMediaItem(incoming) },
            { it.setMediaItem(incoming, 200L) },
            { it.setMediaItem(incoming, false) },
            { it.setMediaItems(mutableListOf(incoming)) },
            { it.setMediaItems(mutableListOf(incoming), true) },
            { it.setMediaItems(mutableListOf(incoming), 0, 200L) },
        )
        loads.forEach { load ->
            val output = FakeGainOutput(0.25f)
            val player = GainAwarePlayer(output.player) { 1f }
            load(player)
            assertEquals("stop:0.25", output.events[0])
            assertEquals("volume:1.0", output.events[1])
            assertTrue(output.events[2].startsWith("setMedia"))
        }
    }

    @Test
    fun transportCommandsRestoreDesiredGainWithoutOverwritingExplicitVolume() {
        val operations: List<(Player) -> Unit> = listOf(
            { it.prepare() },
            { it.play() },
            { it.playWhenReady = true },
            { it.seekTo(100L) },
            { it.seekTo(0, 100L) },
            { it.seekToDefaultPosition() },
            { it.seekToDefaultPosition(0) },
            { it.seekBack() },
            { it.seekForward() },
            { it.seekToPrevious() },
            { it.seekToPreviousMediaItem() },
            { it.seekToNext() },
            { it.seekToNextMediaItem() },
        )
        operations.forEach { operation ->
            val output = FakeGainOutput(1f)
            val player = GainAwarePlayer(output.player) { 0.25f }
            player.setMediaItem(MediaItem.Builder().setMediaId("new").build())
            player.volume = 0.4f
            output.actualVolume = 1f
            output.events.clear()
            operation(player)
            assertEquals("volume:0.4", output.events.first())
            assertEquals(0.4f, output.actualVolume)
            assertEquals(0.4f, player.volume)
        }
    }

    @Test
    fun nativeAndDelayedVolumeCallbacksCannotChangeTheDesiredGain() {
        val output = FakeGainOutput(1f)
        val player = GainAwarePlayer(output.player) { 0.25f }
        player.setMediaItem(MediaItem.Builder().setMediaId("new").build())
        output.actualVolume = 1f
        output.listeners.toList().forEach { it.onVolumeChanged(1f) }
        assertEquals(0.25f, output.actualVolume)
        player.volume = 0.5f
        output.listeners.toList().forEach { it.onVolumeChanged(0.25f) }
        assertEquals(0.5f, output.actualVolume)
        assertEquals(0.5f, player.volume)
        player.release()
        assertTrue(output.listeners.isEmpty())
    }
}

private class FakeGainOutput(initialVolume: Float) {
    var actualVolume = initialVolume
    var currentItem: MediaItem? = MediaItem.Builder().setMediaId("old").build()
    val events = mutableListOf<String>()
    val listeners = mutableListOf<Player.Listener>()
    val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "getVolume" -> actualVolume
            "getCurrentMediaItem" -> currentItem
            "getCurrentMediaItemIndex" -> 0
            "addListener" -> { listeners.add(args[0] as Player.Listener); null }
            "removeListener" -> { listeners.remove(args[0] as Player.Listener); null }
            "setVolume" -> {
                actualVolume = args[0] as Float
                events.add("volume:$actualVolume")
                listeners.toList().forEach { it.onVolumeChanged(actualVolume) }
                null
            }
            "stop" -> { events.add("stop:$actualVolume"); null }
            "setMediaItem" -> { currentItem = args[0] as MediaItem; events.add(method.name); null }
            "setMediaItems" -> {
                @Suppress("UNCHECKED_CAST")
                val items = args[0] as List<MediaItem>
                currentItem = items.firstOrNull()
                events.add(method.name)
                null
            }
            else -> { events.add(method.name); null }
        }
    } as Player
}
