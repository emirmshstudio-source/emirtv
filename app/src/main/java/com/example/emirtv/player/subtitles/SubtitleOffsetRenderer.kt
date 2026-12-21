package com.example.emirtv.player.subtitles

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererConfiguration
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream

/**
 * TextRenderer'a iletilen oynatma zamanını kullanıcının altyazı gecikme (senkron)
 * ayarına göre gerçek zamanlı kaydırır.
 *
 * - Pozitif gecikme (+500 ms): Altyazı videoya göre 0.5 sn daha GEÇ görünür.
 * - Negatif gecikme (-500 ms): Altyazı videoya göre 0.5 sn daha ERKEN görünür.
 */
@OptIn(UnstableApi::class)
class SubtitleOffsetRenderer(
    private val delegate: Renderer,
    private val delayMsProvider: () -> Long,
) : Renderer by delegate {

    private var streamOffsetUs: Long = 0L

    @Throws(ExoPlaybackException::class)
    override fun enable(
        configuration: RendererConfiguration,
        formats: Array<Format>,
        stream: SampleStream,
        positionUs: Long,
        joining: Boolean,
        mayRenderStartOfStream: Boolean,
        startPositionUs: Long,
        offsetUs: Long,
        mediaPeriodId: MediaSource.MediaPeriodId,
    ) {
        streamOffsetUs = offsetUs
        delegate.enable(
            configuration,
            formats,
            stream,
            positionUs,
            joining,
            mayRenderStartOfStream,
            startPositionUs,
            offsetUs,
            mediaPeriodId,
        )
    }

    @Throws(ExoPlaybackException::class)
    override fun replaceStream(
        formats: Array<Format>,
        stream: SampleStream,
        startPositionUs: Long,
        offsetUs: Long,
        mediaPeriodId: MediaSource.MediaPeriodId,
    ) {
        streamOffsetUs = offsetUs
        delegate.replaceStream(formats, stream, startPositionUs, offsetUs, mediaPeriodId)
    }

    @Throws(ExoPlaybackException::class)
    override fun resetPosition(positionUs: Long, sampleStreamIsResetToKeyFrame: Boolean) {
        delegate.resetPosition(
            computeShiftedPositionUs(positionUs, delayMsProvider(), streamOffsetUs),
            sampleStreamIsResetToKeyFrame,
        )
    }

    @Throws(ExoPlaybackException::class)
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        delegate.render(
            computeShiftedPositionUs(positionUs, delayMsProvider(), streamOffsetUs),
            elapsedRealtimeUs,
        )
    }

    companion object {
        const val MIN_DELAY_MS = -5_000L
        const val MAX_DELAY_MS = 5_000L

        internal fun computeShiftedPositionUs(
            positionUs: Long,
            delayMs: Long,
            minPositionUs: Long = 0L,
        ): Long {
            val clampedDelayUs = delayMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS) * 1_000L
            return (positionUs - clampedDelayUs).coerceAtLeast(minPositionUs)
        }
    }
}
