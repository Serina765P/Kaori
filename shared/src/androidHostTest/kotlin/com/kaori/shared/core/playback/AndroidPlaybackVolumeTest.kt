package com.kaori.shared.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidPlaybackVolumeTest {
    @Test
    fun switchingTracksStopsOutgoingAudioBeforeSettingIncomingVolume() {
        val oldItem = MediaItem.Builder().setMediaId("old").build()
        val newItem = MediaItem.Builder().setMediaId("new").build()
        val commands = mutableListOf<String>()
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, arguments ->
            when (method.name) {
                "getCurrentMediaItem" -> oldItem
                "stop", "prepare" -> commands.add(method.name)
                "setMediaItem" -> commands.add("setMediaItem:${(arguments[0] as MediaItem).mediaId}:${arguments[1]}")
                "setVolume", "setPlayWhenReady" -> commands.add("${method.name}:${arguments[0]}")
                else -> error(method.name)
            }
        } as Player

        player.loadMediaItemWithVolume(newItem, startPositionMillis = 500L, volume = 0.25f, autoPlay = true)

        assertEquals(listOf("stop", "setMediaItem:new:500", "setVolume:0.25", "setPlayWhenReady:true", "prepare"), commands)
    }
}
