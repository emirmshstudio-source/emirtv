package com.example.emirtv.player

import android.os.Handler
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener

/** Application-thread owner; only the short-lived estimator runs on the playback thread. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class StartupFrameRateMonitor(private val player: ExoPlayer, private val input: StartupFrameRateInput) : AnalyticsListener {
    private val handler = Handler(player.applicationLooper)
    private var mediaId: String? = null
    private var inputFormat: Format? = null
    private var onChanged: (() -> Unit)? = null
    private var measurement: StartupFrameRateInput.Measurement? = null
    var frameRate = 0f
        private set
    val isMeasuring: Boolean get() = measurement?.let { !it.cancelled && !it.finished } == true

    init { player.addAnalyticsListener(this) }

    fun start(mediaId: String, onChanged: () -> Unit) {
        stop()
        this.mediaId = mediaId
        this.onChanged = onChanged
        measure()
    }

    fun stop() {
        measurement?.cancelled = true
        measurement = null
        mediaId = null
        inputFormat = null
        onChanged = null
        frameRate = 0f
    }

    override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?) {
        if (mediaId == null || player.currentMediaItem?.mediaId != mediaId ||
            eventTime.mediaPeriodId != eventTime.currentMediaPeriodId) return
        val previous = inputFormat
        inputFormat = format
        if (previous == null || sameVideoFormat(previous, format)) return
        frameRate = 0f
        measure()
        onChanged?.invoke()
    }

    private fun measure() {
        measurement?.cancelled = true
        val expectedMediaId = mediaId
        lateinit var next: StartupFrameRateInput.Measurement
        next = StartupFrameRateInput.Measurement { result ->
            handler.post {
                if (measurement !== next || next.cancelled || player.currentMediaItem?.mediaId != expectedMediaId) return@post
                frameRate = result ?: 0f
                onChanged?.invoke()
            }
        }
        measurement = next
        // Serialize activation with source changes on the playback thread. Old frames/results
        // cannot seed the next request, including two channels which share the same address.
        player.createMessage { _, _ -> input.install(next) }.send()
    }

    fun close() {
        stop()
        handler.removeCallbacksAndMessages(null)
        player.removeAnalyticsListener(this)
    }

    private fun sameVideoFormat(a: Format, b: Format): Boolean =
        a.width == b.width && a.height == b.height && a.frameRate == b.frameRate &&
            a.sampleMimeType == b.sampleMimeType && a.codecs == b.codecs
}
