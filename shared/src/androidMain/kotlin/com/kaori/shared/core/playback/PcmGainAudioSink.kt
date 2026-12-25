package com.kaori.shared.core.playback

import android.content.Context
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

internal class PcmGainRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink = createPcmGainAudioSink { processors ->
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(false)
            .setEnableAudioOutputPlaybackParameters(false)
            .setAudioProcessors(processors)
            .build()
    }
}

internal fun createPcmGainAudioSink(outputFactory: (Array<AudioProcessor>) -> AudioSink): AudioSink {
    val processor = PcmGainAudioProcessor()
    return PcmGainAudioSink(outputFactory(arrayOf(processor)), processor)
}

private class PcmGainAudioSink(
    private val output: AudioSink,
    private val processor: PcmGainAudioProcessor,
) : ForwardingAudioSink(output) {
    override fun setVolume(volume: Float) {
        processor.gain = if (volume.isFinite()) volume.coerceIn(0f, 1f) else 0f
        output.setVolume(1f)
    }

    override fun supportsFormat(format: Format): Boolean =
        format.sampleMimeType == MimeTypes.AUDIO_RAW && output.supportsFormat(format)

    override fun getFormatSupport(format: Format): Int =
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW) output.getFormatSupport(format)
        else AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport =
        AudioOffloadSupport.DEFAULT_UNSUPPORTED

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        if (audioSinkConfig.format.sampleMimeType != MimeTypes.AUDIO_RAW) {
            throw AudioSink.ConfigurationException(IllegalArgumentException(), audioSinkConfig.format)
        }
        output.configure(audioSinkConfig)
    }

    override fun setOffloadMode(offloadMode: Int) {
        output.setOffloadMode(AudioSink.OFFLOAD_MODE_DISABLED)
    }

    override fun enableTunnelingV21() {
        output.disableTunneling()
    }
}
