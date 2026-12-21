package com.example.emirtv.player.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/**
 * Medya dudak senkronu (lipsync) kaymalarını düzeltmek için
 * gecikmeli ses (PCM buffer silence insertion) işlemcisi.
 */
@OptIn(UnstableApi::class)
class DelayAudioProcessor : BaseAudioProcessor() {

    // The UI publishes the target; only the playback thread changes the applied offset.
    @Volatile private var delayMs: Long = 0L
    private var appliedDelayFrames: Long = 0L

    fun setDelayMs(ms: Long) {
        delayMs = ms.coerceIn(0L, 2000L)
    }

    fun getDelayMs(): Long = delayMs

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val bytesPerFrame = outputAudioFormat.bytesPerFrame
        val targetFrames = delayMs * outputAudioFormat.sampleRate / 1000
        val adjustmentFrames = targetFrames - appliedDelayFrames
        if (adjustmentFrames > 0) {
            val silenceFrames = minOf(
                adjustmentFrames,
                maxOf(1, inputBuffer.remaining() / bytesPerFrame).toLong()
            ).toInt()
            val silenceBytes = silenceFrames * bytesPerFrame
            val buffer = replaceOutputBuffer(silenceBytes)
            buffer.limit(silenceBytes)
            while (buffer.remaining() >= Long.SIZE_BYTES) buffer.putLong(0L)
            while (buffer.hasRemaining()) buffer.put(0.toByte())
            buffer.flip()
            appliedDelayFrames += silenceFrames
            return
        }

        if (adjustmentFrames < 0) {
            // Catch up by exactly the removed delay, without splitting a PCM frame.
            val skippedFrames = minOf(-adjustmentFrames, (inputBuffer.remaining() / bytesPerFrame).toLong()).toInt()
            inputBuffer.position(inputBuffer.position() + skippedFrames * bytesPerFrame)
            appliedDelayFrames -= skippedFrames
        }

        val buffer = replaceOutputBuffer(inputBuffer.remaining())
        buffer.put(inputBuffer)
        buffer.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        super.onFlush(streamMetadata)
        appliedDelayFrames = 0L
    }

    override fun onReset() {
        super.onReset()
        appliedDelayFrames = 0L
    }
}
