package com.kaori.shared.core.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ToInt16PcmAudioProcessor
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.math.abs

class PcmGainAudioProcessorTest {
    @Test
    fun seekFlushKeepsTheSamplesAttenuatedWithoutAnotherVolumeCommand() {
        val processor = PcmGainAudioProcessor()
        val pipeline = AudioProcessingPipeline(ImmutableList.of(processor))
        pipeline.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        processor.gain = 0.25f
        assertEquals(listOf(3000, -3000), processShorts(pipeline, 12_000, -12_000))
        repeat(25) {
            pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
            assertTrue(pipeline.isOperational)
            assertEquals(listOf(3000, -3000), processShorts(pipeline, 12_000, -12_000))
        }
    }

    @Test
    fun reloadResetAndReconfigureDoNotLoseTheEffectiveGain() {
        val processor = PcmGainAudioProcessor()
        val pipeline = AudioProcessingPipeline(ImmutableList.of(processor))
        processor.gain = 0.5f
        repeat(5) {
            pipeline.reset()
            pipeline.configure(AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
            pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
            assertEquals(listOf(4000, -4000), processShorts(pipeline, 8000, -8000))
        }
    }

    @Test
    fun unityStaysActiveAndLaterAttenuationAndMuteApplyWithoutReconfigure() {
        val processor = PcmGainAudioProcessor()
        val pipeline = AudioProcessingPipeline(ImmutableList.of(processor))
        pipeline.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(pipeline.isOperational)
        assertEquals(listOf(32767, -32768), processShorts(pipeline, 32767, -32768))
        processor.gain = 0.5f
        assertEquals(listOf(16384, -16384), processShorts(pipeline, 32767, -32768))
        processor.gain = Float.NaN
        assertEquals(listOf(0, 0), processShorts(pipeline, 32767, -32768))
        processor.gain = Float.POSITIVE_INFINITY
        assertEquals(listOf(0, 0), processShorts(pipeline, 32767, -32768))
        processor.gain = 1f
        assertEquals(listOf(32767, -32768), processShorts(pipeline, 32767, -32768))
    }

    @Test
    fun floatPcmPreservesStereoAndSaturatesWithoutNonFiniteOutput() {
        val processor = PcmGainAudioProcessor()
        val pipeline = AudioProcessingPipeline(ImmutableList.of(processor))
        pipeline.configure(AudioProcessor.AudioFormat(96_000, 2, C.ENCODING_PCM_FLOAT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        processor.gain = 0.25f
        val samples = floatArrayOf(0.8f, -0.4f, 8f, -8f, Float.NaN, Float.POSITIVE_INFINITY)
        val input = ByteBuffer.allocateDirect(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { input.putFloat(it) }
        input.flip()
        pipeline.queueInput(input)
        val output = pipeline.output.order(ByteOrder.LITTLE_ENDIAN)
        val actual = buildList { while (output.remaining() >= 4) add(output.float) }
        assertEquals(listOf(0.2f, -0.1f, 1f, -1f, 0f, 0f), actual)
    }

    @Test
    fun partialSamplesSpanBuffersAndFlushDiscardsOnlyTheIncompleteTail() {
        val processor = PcmGainAudioProcessor()
        processor.gain = 0.5f
        val pipeline = AudioProcessingPipeline(ImmutableList.of(processor))
        pipeline.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val bytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putShort(12000).putShort(-8000).array()
        pipeline.queueInput(ByteBuffer.wrap(bytes.copyOfRange(0, 3)))
        assertEquals(6000, pipeline.output.order(ByteOrder.LITTLE_ENDIAN).short.toInt())
        pipeline.queueInput(ByteBuffer.wrap(bytes.copyOfRange(3, 4)))
        assertEquals(-4000, pipeline.output.order(ByteOrder.LITTLE_ENDIAN).short.toInt())
        pipeline.queueInput(ByteBuffer.wrap(byteArrayOf(0x7f)))
        assertEquals(0, pipeline.output.remaining())
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertEquals(listOf(6000, -4000), processShorts(pipeline, 12000, -8000))
        pipeline.queueInput(ByteBuffer.wrap(byteArrayOf(0x7f)))
        pipeline.queueEndOfStream()
        assertEquals(0, pipeline.output.remaining())
        assertTrue(pipeline.isEnded)
    }

    @Test
    fun unsupportedInputIsRejectedInsteadOfBecomingAnInactiveBypass() {
        val processor = PcmGainAudioProcessor()
        assertFailsWith<AudioProcessor.UnhandledAudioFormatException> {
            processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_24BIT))
        }
    }

    @Test
    fun defaultConversionAndSpeedChainRetainTheAttenuatedPeak() {
        val processor = PcmGainAudioProcessor()
        processor.gain = 0.25f
        val chain = DefaultAudioSink.DefaultAudioProcessorChain(processor)
        chain.applyPlaybackParameters(PlaybackParameters(1.5f))
        val processors = listOf(ToInt16PcmAudioProcessor()) + chain.audioProcessors
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(processors))
        pipeline.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val input = ByteBuffer.allocateDirect(8192 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(8192) { input.putFloat(((it % 101) - 50) / 100f) }
        input.flip()
        pipeline.queueInput(input)
        val values = mutableListOf<Int>()
        fun drain() {
            val output = pipeline.output.order(ByteOrder.LITTLE_ENDIAN)
            while (output.remaining() >= 2) values.add(output.short.toInt())
        }
        drain()
        pipeline.queueEndOfStream()
        repeat(10) { drain() }
        assertTrue(values.isNotEmpty())
        assertTrue(values.all { abs(it) <= 5000 })
        assertTrue(pipeline.isEnded)
    }

    @Test
    fun highResolutionIntegerInputIsConvertedBeforeGainWithoutBypass() {
        val fixtures = listOf(
            C.ENCODING_PCM_8BIT to byteArrayOf(0xc0.toByte(), 0x40),
            C.ENCODING_PCM_24BIT to byteArrayOf(0, 0, 0x40, 0, 0, 0xc0.toByte()),
            C.ENCODING_PCM_32BIT to byteArrayOf(0, 0, 0, 0x40, 0, 0, 0, 0xc0.toByte()),
        )
        fixtures.forEach { (encoding, bytes) ->
            val processor = PcmGainAudioProcessor()
            processor.gain = 0.25f
            val pipeline = AudioProcessingPipeline(ImmutableList.of(ToInt16PcmAudioProcessor(), processor))
            pipeline.configure(AudioProcessor.AudioFormat(48_000, 2, encoding))
            pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
            pipeline.queueInput(ByteBuffer.wrap(bytes))
            val output = pipeline.output.order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(4096, output.short.toInt())
            assertEquals(-4096, output.short.toInt())
        }
    }
}

private fun processShorts(pipeline: AudioProcessingPipeline, vararg samples: Int): List<Int> {
    val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    samples.forEach { input.putShort(it.toShort()) }
    input.flip()
    pipeline.queueInput(input)
    val output = pipeline.output.order(ByteOrder.LITTLE_ENDIAN)
    return buildList { while (output.remaining() >= 2) add(output.short.toInt()) }
}
