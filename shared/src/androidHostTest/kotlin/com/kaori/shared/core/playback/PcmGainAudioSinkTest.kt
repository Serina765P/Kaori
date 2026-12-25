package com.kaori.shared.core.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import com.google.common.collect.ImmutableList
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PcmGainAudioSinkTest {
    @Test
    fun factoryChainKeepsOutputAttenuatedWhenSeekRecreatesUnityOutputWithoutAnotherVolumeMessage() {
        lateinit var output: PipelineAudioOutput
        val sink = createPcmGainAudioSink { processors ->
            output = PipelineAudioOutput(processors)
            output.sink
        }
        sink.setVolume(0.25f)
        assertEquals(listOf(1f), output.platformVolumeCommands)
        assertEquals(listOf(3000, -3000), output.render(sink, 12_000, -12_000))
        repeat(25) {
            sink.flush()
            assertEquals(listOf(3000, -3000), output.render(sink, 12_000, -12_000))
        }
        assertEquals(listOf(1f), output.platformVolumeCommands)
        sink.setVolume(0.1f)
        assertEquals(listOf(1200, -1200), output.render(sink, 12_000, -12_000))
        sink.reset()
        output.configure()
        assertEquals(listOf(1200, -1200), output.render(sink, 12_000, -12_000))
    }

    @Test
    fun factoryNeverAdvertisesOrAcceptsEncodedBypassOffloadOrTunneling() {
        lateinit var output: PipelineAudioOutput
        val sink = createPcmGainAudioSink { processors ->
            output = PipelineAudioOutput(processors)
            output.sink
        }
        val encoded = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).build()
        val raw = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT).setSampleRate(48_000).setChannelCount(2).build()
        assertFalse(sink.supportsFormat(encoded))
        assertEquals(AudioSink.SINK_FORMAT_UNSUPPORTED, sink.getFormatSupport(encoded))
        assertFalse(sink.getFormatOffloadSupport(encoded).isFormatSupported)
        assertTrue(sink.supportsFormat(raw))
        assertFailsWith<AudioSink.ConfigurationException> {
            sink.configure(AudioSink.AudioSinkConfig.Builder(encoded).build())
        }
        sink.setOffloadMode(AudioSink.OFFLOAD_MODE_ENABLED_GAPLESS_NOT_REQUIRED)
        assertEquals(AudioSink.OFFLOAD_MODE_DISABLED, output.offloadMode)
        sink.enableTunnelingV21()
        assertFalse(output.tunnelingEnabled)
    }
}

private class PipelineAudioOutput(processors: Array<AudioProcessor>) {
    private val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(processors))
    private var platformVolume = 1f
    private val rendered = mutableListOf<Int>()
    val platformVolumeCommands = mutableListOf<Float>()
    var offloadMode = -1
    var tunnelingEnabled = true

    init { configure() }

    fun configure() {
        pipeline.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
    }

    fun render(sink: AudioSink, vararg samples: Int): List<Int> {
        rendered.clear()
        val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { input.putShort(it.toShort()) }
        input.flip()
        assertTrue(sink.handleBuffer(input, 0L, 1))
        return rendered.toList()
    }

    val sink = Proxy.newProxyInstance(AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)) { _, method, args ->
        when (method.name) {
            "setVolume" -> {
                platformVolume = args[0] as Float
                platformVolumeCommands.add(platformVolume)
                null
            }
            "handleBuffer" -> {
                pipeline.queueInput(args[0] as ByteBuffer)
                val output = pipeline.output.order(ByteOrder.LITTLE_ENDIAN)
                while (output.remaining() >= 2) rendered.add((output.short * platformVolume).toInt())
                true
            }
            "flush" -> {
                pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
                platformVolume = 1f
                null
            }
            "reset" -> { pipeline.reset(); platformVolume = 1f; null }
            "supportsFormat" -> true
            "getFormatSupport" -> AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
            "setOffloadMode" -> { offloadMode = args[0] as Int; null }
            "disableTunneling" -> { tunnelingEnabled = false; null }
            "configure" -> null
            else -> error(method.name)
        }
    } as AudioSink
}
