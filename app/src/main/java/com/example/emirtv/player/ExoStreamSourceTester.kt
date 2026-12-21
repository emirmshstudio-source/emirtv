package com.example.emirtv.player

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.view.Surface
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.example.emirtv.model.Channel
import com.example.emirtv.model.SourceTestResult
import com.example.emirtv.model.SourceTestStatus
import com.example.emirtv.model.StreamSource
import com.example.emirtv.player.network.PlaybackTransportMode
import com.example.emirtv.player.network.LiveTransportStartupBudget
import com.example.emirtv.player.network.canFallbackLiveTransport
import com.example.emirtv.player.network.isVodPlaybackRequest
import com.example.emirtv.player.network.selectPlaybackTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One muted playback probe at a time, using the same headers and SDK media sources as playback. */
class ExoStreamSourceTester(context: Context) : StreamSourceTester {
    private val appContext = context.applicationContext

    override suspend fun test(channel: Channel, source: StreamSource): SourceTestResult = withContext(Dispatchers.Main.immediate) {
        val startedAt = SystemClock.elapsedRealtime()
        if (com.example.emirtv.player.torrent.TorrentEngine.isTorrentUrl(source.url) ||
            source.cloudPlayback?.link?.type in setOf(com.lagradost.cloudstream3.utils.ExtractorLinkType.TORRENT,
                com.lagradost.cloudstream3.utils.ExtractorLinkType.MAGNET) ||
            source.url.toUri().scheme?.lowercase() !in setOf("http", "https", "file", "content")) {
            return@withContext SourceTestResult(SourceTestStatus.UNSUPPORTED)
        }
        val initialTransport = selectPlaybackTransport(channel.preferIpv4)
        val fallbackAllowed = canFallbackLiveTransport(source.url,
            isVodPlaybackRequest(channel.category, source.url),
            // Denetle tests an isolated source; the normal IPTV reconnect loop is not running.
            isIptv = false, initialMode = initialTransport, hasInterceptor = source.cloudPlayback?.interceptor != null)
        if (!fallbackAllowed) return@withContext probe(source, initialTransport, startedAt)

        val budget = LiveTransportStartupBudget { SystemClock.elapsedRealtime() }
        budget.start()
        val first = withTimeoutOrNull(LiveTransportStartupBudget.AUTO_WINDOW_MS) {
            probe(source, initialTransport, startedAt)
        }
        if (first != null) return@withContext first

        // The cancelled Cronet probe releases its player/surface before another is created.
        // Release/setup time consumes the same six-second window.
        val remainingMs = budget.remainingMs()
        if (remainingMs == 0L) return@withContext SourceTestResult(SourceTestStatus.TIMED_OUT)
        android.util.Log.i("SourceTest", "Kaynak IPv4/OkHttp ile denetleniyor; kalan süre: $remainingMs ms")
        withTimeoutOrNull(remainingMs) {
            probe(source, PlaybackTransportMode.IPV4_OKHTTP, startedAt)
        } ?: SourceTestResult(SourceTestStatus.TIMED_OUT)
    }

    private suspend fun probe(source: StreamSource, transport: PlaybackTransportMode, startedAt: Long): SourceTestResult {
        val firstAttempt = probeOnce(source, transport, startedAt, forceHlsFallback = false)
        if (firstAttempt != null) return firstAttempt
        android.util.Log.i("SourceTest", "Uzantısız yayın HLS olarak tekrar denetleniyor")
        return probeOnce(source, transport, startedAt, forceHlsFallback = true)
            ?: SourceTestResult(SourceTestStatus.FAILED)
    }

    /** Returns null only when an extensionless URL should be retried once as HLS. */
    private suspend fun probeOnce(
        source: StreamSource,
        transport: PlaybackTransportMode,
        startedAt: Long,
        forceHlsFallback: Boolean,
    ): SourceTestResult? {
        val result = CompletableDeferred<SourceTestResult?>()
        var texture: SurfaceTexture? = null
        var surface: Surface? = null
        var player: ExoPlayer? = null
        val currentKind = if (forceHlsFallback) MediaSourceKind.HLS else MediaSourceResolver.initialKind(source.url)
        try {
            val headers = source.headers
            val userAgent = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
                ?: com.lagradost.cloudstream3.USER_AGENT
            fun factory(extra: Map<String, String>, url: String) = DefaultDataSource.Factory(appContext,
                ExoPlayerConfig.createDataSourceFactory(appContext, userAgent = userAgent,
                    headers = extra, targetHost = url.toUri().host, transportMode = transport,
                    interceptor = source.cloudPlayback?.interceptor))
            // Keep the probe small: it only needs enough media to start, never the VOD cache.
            val loadControl = DefaultLoadControl.Builder().setBufferDurationsMs(1_000, 2_000, 250, 500).build()
            val probe = ExoPlayer.Builder(appContext, ExoPlayerConfig.createRenderersFactory(appContext))
                .setLoadControl(loadControl).build()
            player = probe
            // A detached texture accepts decoder output without adding a visible player to the UI.
            texture = SurfaceTexture(false).apply { setDefaultBufferSize(16, 16) }
            surface = Surface(texture)
            probe.setVideoSurface(surface)
            probe.volume = 0f
            probe.trackSelectionParameters = probe.trackSelectionParameters.buildUpon()
                .setForceHighestSupportedBitrate(true).build()
            probe.setHandleAudioBecomingNoisy(false)
            var frame = false
            var audio = false
            fun completeIfPlaying() {
                val tracks = probe.currentTracks
                val hasVideo = tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
                val hasAudio = tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)
                if (probe.isPlaying && (if (hasVideo) frame else hasAudio) && (!hasAudio || audio)) {
                    val height = resolveMeasuredVideoHeight(probe.videoSize.height, probe.videoFormat?.height)
                    result.complete(SourceTestResult(SourceTestStatus.WORKING, height,
                        startupMs = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0)))
                }
            }
            probe.addAnalyticsListener(object : AnalyticsListener {
                override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
                    audio = true
                    completeIfPlaying()
                }
            })
            probe.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { frame = true; completeIfPlaying() }
                override fun onIsPlayingChanged(isPlaying: Boolean) { completeIfPlaying() }
                override fun onPlayerError(error: PlaybackException) {
                    if (MediaSourceResolver.shouldTryHlsFallback(
                            url = source.url,
                            currentKind = currentKind,
                            fallbackAlreadyAttempted = forceHlsFallback,
                            inputFormatUnrecognized = error.hasUnrecognizedInputFormatCause(),
                        )
                    ) {
                        result.complete(null)
                        return
                    }
                    android.util.Log.w("SourceTest", "Oynatma denetimi başarısız: ${error.errorCodeName}")
                    result.complete(SourceTestResult(SourceTestStatus.FAILED))
                }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED && !result.isCompleted) result.complete(SourceTestResult(SourceTestStatus.FAILED))
                }
            })
            val mime = when (currentKind) {
                MediaSourceKind.HLS -> MimeTypes.APPLICATION_M3U8
                MediaSourceKind.DASH -> MimeTypes.APPLICATION_MPD
                MediaSourceKind.AUTO -> null
            }
            val item = MediaItem.Builder().setUri(source.url).setMimeType(mime).build()
            val errorPolicy = DefaultLoadErrorHandlingPolicy(0)
            val dataSource = factory(headers, source.url)
            val mediaSource = if (forceHlsFallback) {
                DefaultMediaSourceFactory(dataSource, ExoPlayerConfig.createExtractorsFactory())
                    .setLoadErrorHandlingPolicy(errorPolicy).createMediaSource(item)
            } else {
                source.cloudPlayback?.let {
                    CloudStreamMediaSourceFactory.create(item, it, dataSource, ::factory, errorPolicy)
                } ?: DefaultMediaSourceFactory(dataSource, ExoPlayerConfig.createExtractorsFactory())
                    .setLoadErrorHandlingPolicy(errorPolicy).createMediaSource(item)
            }
            probe.setMediaSource(mediaSource)
            probe.prepare()
            probe.play()
            return result.await()
        } finally {
            try { player?.release() } finally {
                try { surface?.release() } finally { texture?.release() }
            }
        }
    }
}

internal fun resolveMeasuredVideoHeight(videoSizeHeight: Int, videoFormatHeight: Int?): Int =
    videoSizeHeight.takeIf { it > 0 } ?: videoFormatHeight?.takeIf { it > 0 } ?: 0

internal fun Throwable.hasUnrecognizedInputFormatCause(): Boolean {
    var current: Throwable? = this
    var inspected = 0
    while (current != null && inspected < 20) {
        if (current is UnrecognizedInputFormatException) return true
        current = current.cause
        inspected++
    }
    return false
}
