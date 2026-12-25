package com.kaori.shared.core.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

internal class PcmGainAudioProcessor : BaseAudioProcessor() {
    @Volatile
    var gain: Float = 1f
        set(value) { field = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f }
    private var pendingBits = 0
    private var pendingBytes = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val floatPcm = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (floatPcm) 4 else 2
        val outputBytes = (inputBuffer.remaining() + pendingBytes) / bytesPerSample * bytesPerSample
        val output = replaceOutputBuffer(outputBytes).order(ByteOrder.LITTLE_ENDIAN)
        val bufferGain = gain
        while (inputBuffer.hasRemaining()) {
            pendingBits = pendingBits or ((inputBuffer.get().toInt() and 0xff) shl (pendingBytes * 8))
            pendingBytes++
            if (pendingBytes != bytesPerSample) continue
            if (floatPcm) {
                val sample = Float.fromBits(pendingBits)
                output.putFloat(if (sample.isFinite()) (sample * bufferGain).coerceIn(-1f, 1f) else 0f)
            } else {
                val sample = pendingBits.toShort().toInt()
                output.putShort((sample * bufferGain).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            pendingBits = 0
            pendingBytes = 0
        }
        output.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) { clearPartialSample() }

    override fun onReset() { clearPartialSample() }

    override fun onQueueEndOfStream() { clearPartialSample() }

    private fun clearPartialSample() {
        pendingBits = 0
        pendingBytes = 0
    }
}
