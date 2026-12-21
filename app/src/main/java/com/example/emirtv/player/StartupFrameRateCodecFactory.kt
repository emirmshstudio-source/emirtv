package com.example.emirtv.player

import android.media.MediaCodec
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.ThrowingRunnable
import androidx.media3.decoder.CryptoInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter

/** Observe accepted video input; retain Media3's adapter, renderer, audio and codec selection. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class StartupFrameRateCodecFactory(
    private val delegate: MediaCodecAdapter.Factory,
    private val input: StartupFrameRateInput,
) : MediaCodecAdapter.Factory {
    override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
        val adapter = delegate.createAdapter(configuration)
        if (!MimeTypes.isVideo(configuration.format.sampleMimeType)) return adapter
        return StartupFrameRateCodecAdapter(adapter, input)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal class StartupFrameRateCodecAdapter(
    private val adapter: MediaCodecAdapter,
    private val input: StartupFrameRateInput,
) : MediaCodecAdapter by adapter {
    // Kotlin delegation does not forward Java interface default methods.
    override fun <E : Exception> useBuffer(runnable: ThrowingRunnable<E>) = adapter.useBuffer(runnable)

    override fun registerOnBufferAvailableListener(listener: MediaCodecAdapter.OnBufferAvailableListener): Boolean =
        adapter.registerOnBufferAvailableListener(listener)

    override fun queueInputBuffer(index: Int, offset: Int, size: Int, presentationTimeUs: Long, flags: Int) {
        adapter.queueInputBuffer(index, offset, size, presentationTimeUs, flags)
        if (size > 0 && isFrame(flags)) input.onSample(presentationTimeUs)
    }

    override fun queueSecureInputBuffer(index: Int, offset: Int, info: CryptoInfo, presentationTimeUs: Long, flags: Int) {
        adapter.queueSecureInputBuffer(index, offset, info, presentationTimeUs, flags)
        if (isFrame(flags)) input.onSample(presentationTimeUs)
    }
    private fun isFrame(flags: Int) = flags and (MediaCodec.BUFFER_FLAG_END_OF_STREAM or MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
}
