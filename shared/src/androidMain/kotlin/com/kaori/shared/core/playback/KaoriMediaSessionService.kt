package com.kaori.shared.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@OptIn(UnstableApi::class)
class KaoriMediaSessionService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()
        val dataSourceFactory = KaoriAndroidAudioCache.createDataSourceFactory(this)
        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        val player = object : ForwardingPlayer(exoPlayer) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    -> KaoriMediaSessionActions.onSkipNext != null || super.isCommandAvailable(command)
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    -> KaoriMediaSessionActions.onSkipPrevious != null || super.isCommandAvailable(command)
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasNextMediaItem(): Boolean = KaoriMediaSessionActions.onSkipNext != null

            override fun hasPreviousMediaItem(): Boolean = KaoriMediaSessionActions.onSkipPrevious != null

            override fun seekToNext() {
                val action = KaoriMediaSessionActions.onSkipNext
                if (action != null) action.invoke() else super.seekToNext()
            }

            override fun seekToNextMediaItem() {
                val action = KaoriMediaSessionActions.onSkipNext
                if (action != null) action.invoke() else super.seekToNextMediaItem()
            }

            override fun seekToPrevious() {
                val action = KaoriMediaSessionActions.onSkipPrevious
                if (action != null) action.invoke() else super.seekToPrevious()
            }

            override fun seekToPreviousMediaItem() {
                val action = KaoriMediaSessionActions.onSkipPrevious
                if (action != null) action.invoke() else super.seekToPreviousMediaItem()
            }
        }
        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
