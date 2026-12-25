package com.kaori.shared.core.playback

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlin.math.abs

internal const val EXTRA_INITIAL_VOLUME = "com.kaori.playback.INITIAL_VOLUME"

internal open class GainAwarePlayer(
    private val output: Player,
    private val itemVolume: (MediaItem) -> Float? = { item ->
        item.mediaMetadata.extras?.takeIf { it.containsKey(EXTRA_INITIAL_VOLUME) }
            ?.getFloat(EXTRA_INITIAL_VOLUME)
    },
) : ForwardingPlayer(output) {
    private var desiredVolume = output.volume.coerceIn(0f, 1f)
    private val volumeListener = object : Player.Listener {
        override fun onVolumeChanged(volume: Float) {
            restoreVolume()
        }
    }

    init {
        output.addListener(volumeListener)
    }

    private fun restoreVolume() {
        if (abs(output.volume - desiredVolume) > 0.0001f) output.volume = desiredVolume
    }

    private fun beforeMediaChange(item: MediaItem?) {
        // Apply the incoming gain only after the outgoing audio has stopped, inside the service.
        if (output.currentMediaItem != null) output.stop()
        item?.let(itemVolume)?.takeIf { it.isFinite() }?.let { desiredVolume = it.coerceIn(0f, 1f) }
        restoreVolume()
    }

    override fun setVolume(volume: Float) {
        if (!volume.isFinite()) return
        desiredVolume = volume.coerceIn(0f, 1f)
        restoreVolume()
    }

    override fun getVolume(): Float = desiredVolume

    override fun setMediaItem(mediaItem: MediaItem) {
        beforeMediaChange(mediaItem)
        output.setMediaItem(mediaItem)
    }

    override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
        beforeMediaChange(mediaItem)
        output.setMediaItem(mediaItem, startPositionMs)
    }

    override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) {
        beforeMediaChange(mediaItem)
        output.setMediaItem(mediaItem, resetPosition)
    }

    override fun setMediaItems(mediaItems: MutableList<MediaItem>) {
        beforeMediaChange(mediaItems.firstOrNull())
        output.setMediaItems(mediaItems)
    }

    override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
        val index = if (resetPosition) 0 else output.currentMediaItemIndex.coerceAtLeast(0)
        beforeMediaChange(mediaItems.getOrNull(index))
        output.setMediaItems(mediaItems, resetPosition)
    }

    override fun setMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) {
        beforeMediaChange(mediaItems.getOrNull(startIndex.coerceAtLeast(0)))
        output.setMediaItems(mediaItems, startIndex, startPositionMs)
    }

    override fun prepare() {
        restoreVolume()
        output.prepare()
    }

    override fun play() {
        restoreVolume()
        output.play()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) restoreVolume()
        output.playWhenReady = playWhenReady
    }

    override fun seekTo(positionMs: Long) {
        restoreVolume()
        output.seekTo(positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        restoreVolume()
        output.seekTo(mediaItemIndex, positionMs)
    }

    override fun seekToDefaultPosition() {
        restoreVolume()
        output.seekToDefaultPosition()
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        restoreVolume()
        output.seekToDefaultPosition(mediaItemIndex)
    }

    override fun seekBack() {
        restoreVolume()
        output.seekBack()
    }

    override fun seekForward() {
        restoreVolume()
        output.seekForward()
    }

    override fun seekToPrevious() {
        restoreVolume()
        output.seekToPrevious()
    }

    override fun seekToPreviousMediaItem() {
        restoreVolume()
        output.seekToPreviousMediaItem()
    }

    override fun seekToNext() {
        restoreVolume()
        output.seekToNext()
    }

    override fun seekToNextMediaItem() {
        restoreVolume()
        output.seekToNextMediaItem()
    }

    override fun release() {
        output.removeListener(volumeListener)
        output.release()
    }
}
