package com.example.emirtv.player

import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cronet.CronetDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import com.example.emirtv.player.audio.DelayAudioProcessor
import com.example.emirtv.player.subtitles.CustomSubtitleDecoderFactory
import com.example.emirtv.player.subtitles.CustomSubtitleParserFactory
import com.example.emirtv.player.subtitles.SubtitleOffsetRenderer
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.chromium.net.CronetEngine
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import com.example.emirtv.player.network.RequestHeaderPolicy
import com.example.emirtv.player.network.CronetEngineProvider
import com.example.emirtv.player.network.PlaybackCallRegistry
import com.example.emirtv.player.network.PlaybackTransportMode
import com.example.emirtv.player.network.SmartIpv4Dns
import com.example.emirtv.player.network.DohDnsProvider
import com.example.emirtv.player.network.SSLTrustManager
import com.example.emirtv.player.network.SSLTrustManager.Companion.ignoreAllSSLErrors
import com.example.emirtv.util.NetworkLogSanitizer

@OptIn(UnstableApi::class)
object ExoPlayerConfig {

    init {
        SSLTrustManager.applyDefaultHttpsURLConnectionBypass()
    }

    fun createAudioAttributes(): AudioAttributes {
        return AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()
    }

    // Ultra Hızlı Zaplama ve Kesintisiz Canlı Yayın Tampon Ayarları
    const val MIN_BUFFER_MS = 10000 // VOD için 10 sn güvenli tampon (Wi-Fi dalgalanmalarına karşı koruma)
    const val MAX_BUFFER_MS = 60000 // VOD için 60 sn'ye kadar genişleyen maksimum tampon
    const val BUFFER_FOR_PLAYBACK_MS = 500 // 500ms eşiğinde anında başlat (Ultra hızlı zaplama korunur)
    const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 3000 // VOD yeniden tamponlamada güvenli toparlanma (3 sn)
    const val BACK_BUFFER_DURATION_MS = 30000 // VOD geri sarma ve duraklatma için 30sn arka tampon

    // Canlı TV için hafif RAM tampon profili (geri sarma olmadığından 0 ms arka tampon, 20 sn tavan)
    const val LIVE_MIN_BUFFER_MS = 8000
    const val LIVE_MAX_BUFFER_MS = 20000
    const val LIVE_BUFFER_FOR_PLAYBACK_MS = 500
    const val LIVE_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 2500
    const val LIVE_BACK_BUFFER_DURATION_MS = 0

    const val LIVE_TARGET_OFFSET_MS = 10000L // 6 sn'lik HLS segmentleri için güvenli canlı gecikme payı (Canlı duvarına çarpmayı önler)
    const val LIVE_MAX_PLAYBACK_SPEED = 1.02f // Canlıyı yakalarken hafif ve pürüzsüz hızlanma
    const val LIVE_MIN_PLAYBACK_SPEED = 0.98f

    const val HTTP_CONNECT_TIMEOUT_MS = 10000
    const val HTTP_READ_TIMEOUT_MS = 15000

    fun createLoadControl(): DefaultLoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                BUFFER_FOR_PLAYBACK_MS,
                BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
            )
            .setBackBuffer(BACK_BUFFER_DURATION_MS, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }

    /**
     * Canlı TV ve VOD arasında aynı ExoPlayer örneğinde dinamik tampon profili uygular:
     * - Canlı TV: 0 ms arka tampon ve 8–20 sn ileri tampon (2 GB RAM'li TV Box'larda düşük bellek yükü).
     * - VOD: 30 sn arka tampon ve 10–60 sn ileri tampon (hızlı geri/ileri sarma).
     */
    fun createLiveAwareLoadControl(isLiveStream: () -> Boolean): LoadControl {
        val sharedAllocator = DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)
        val liveControl = DefaultLoadControl.Builder()
            .setAllocator(sharedAllocator)
            .setBufferDurationsMs(
                LIVE_MIN_BUFFER_MS,
                LIVE_MAX_BUFFER_MS,
                LIVE_BUFFER_FOR_PLAYBACK_MS,
                LIVE_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
            )
            .setBackBuffer(LIVE_BACK_BUFFER_DURATION_MS, false)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val vodControl = DefaultLoadControl.Builder()
            .setAllocator(sharedAllocator)
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                BUFFER_FOR_PLAYBACK_MS,
                BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
            )
            .setBackBuffer(BACK_BUFFER_DURATION_MS, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        return object : LoadControl {
            private fun active(): DefaultLoadControl = if (isLiveStream()) liveControl else vodControl

            override fun onPrepared(playerId: PlayerId) {
                liveControl.onPrepared(playerId)
                vodControl.onPrepared(playerId)
            }

            override fun onTracksSelected(
                parameters: LoadControl.Parameters,
                trackGroups: TrackGroupArray,
                trackSelections: Array<out ExoTrackSelection?>
            ) {
                liveControl.onTracksSelected(parameters, trackGroups, trackSelections)
                vodControl.onTracksSelected(parameters, trackGroups, trackSelections)
            }

            override fun onStopped(playerId: PlayerId) {
                liveControl.onStopped(playerId)
                vodControl.onStopped(playerId)
            }

            override fun onReleased(playerId: PlayerId) {
                liveControl.onReleased(playerId)
                vodControl.onReleased(playerId)
            }

            override fun getAllocator(playerId: PlayerId): Allocator = sharedAllocator

            override fun getBackBufferDurationUs(playerId: PlayerId): Long =
                active().getBackBufferDurationUs(playerId)

            override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean =
                active().retainBackBufferFromKeyframe(playerId)

            override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
                active().shouldContinueLoading(parameters)

            override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
                active().shouldStartPlayback(parameters)
        }
    }

    fun createTrackSelector(context: Context): DefaultTrackSelector {
        return DefaultTrackSelector(context).apply {
            setParameters(
                keepAdaptiveBitrateEnabled(
                    buildUponParameters().setPreferredAudioLanguage("tur")
                ).build()
            )
        }
    }

    internal fun keepAdaptiveBitrateEnabled(
        builder: DefaultTrackSelector.Parameters.Builder
    ): DefaultTrackSelector.Parameters.Builder {
        return builder.setForceHighestSupportedBitrate(false)
    }

    fun createBandwidthMeter(context: Context): DefaultBandwidthMeter {
        return DefaultBandwidthMeter.Builder(context).build()
    }

    fun createRenderersFactory(
        context: Context,
        delayAudioProcessor: DelayAudioProcessor? = null,
        frameRateInput: StartupFrameRateInput? = null,
        subtitleDelayMsProvider: (() -> Long)? = null,
    ): DefaultRenderersFactory {
        return object : DefaultRenderersFactory(context) {
            override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory {
                val factory = super.getCodecAdapterFactory()
                return if (frameRateInput == null) factory else StartupFrameRateCodecFactory(factory, frameRateInput)
            }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink? {
                val processors = if (delayAudioProcessor != null) {
                    arrayOf(delayAudioProcessor)
                } else emptyArray()
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(processors)
                    .build()
            }

            @OptIn(androidx.media3.common.util.ExperimentalApi::class)
            override fun buildTextRenderers(
                context: Context,
                output: TextOutput,
                outputLooper: Looper,
                extensionRendererMode: Int,
                out: ArrayList<Renderer>
            ) {
                // CloudStream stili: Karakter kodlamalarını (Windows-1254, ISO-8859-9, UTF-8)
                // otomatik algılayan ve bozuk başlıkları tolere eden altyazı çözücüsü
                val decoderFactory = CustomSubtitleDecoderFactory()
                val textRenderer = TextRenderer(output, outputLooper, decoderFactory)
                @Suppress("DEPRECATION")
                textRenderer.experimentalSetLegacyDecodingEnabled(true)
                out.add(
                    if (subtitleDelayMsProvider != null) {
                        SubtitleOffsetRenderer(textRenderer, subtitleDelayMsProvider)
                    } else {
                        textRenderer
                    }
                )
            }
        }.apply {
            setEnableDecoderFallback(true)
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        }
    }

    /**
     * CloudStream stili: Sabit bit hızında (CBR) arama, parçalı MP4 (fMP4) indeks birleştirme
     * ve akıllı Türkçe altyazı desteği sunan gelişmiş ayıklayıcı fabrikası.
     */
    fun createExtractorsFactory(): DefaultExtractorsFactory {
        return DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_MERGE_FRAGMENTED_SIDX)
            .setSubtitleParserFactory(CustomSubtitleParserFactory())
    }

    /**
     * RequestHeaderPolicy ile User-Agent, Client Hints ve özel başlıkları tutarlı bir şekilde üretir.
     */
    fun buildRequestHeaders(
        headers: Map<String, String> = emptyMap(),
        userAgent: String? = null
    ): Map<String, String> {
        return RequestHeaderPolicy.buildHeaders(headers, userAgent)
    }

    fun createHttpDataSourceFactory(
        bandwidthMeter: androidx.media3.datasource.TransferListener? = null,
        userAgent: String,
        headers: Map<String, String> = emptyMap()
    ): DefaultHttpDataSource.Factory {
        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(HTTP_CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(HTTP_READ_TIMEOUT_MS)
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(buildRequestHeaders(headers, userAgent))

        if (bandwidthMeter != null) {
            factory.setTransferListener(bandwidthMeter)
        }
        return factory
    }

    private const val TAG = "ExoPlayerConfig"

    val cronetExecutor get() = CronetEngineProvider.cronetExecutor

    fun registerQuicHost(hostOrUrl: String?) {
        CronetEngineProvider.registerQuicHost(hostOrUrl)
    }

    fun getCronetEngine(context: Context, extraHost: String? = null): CronetEngine? {
        return CronetEngineProvider.getOrCreate(context, extraHost)
    }

    /**
     * DoH (DNS-over-HTTPS) + HTTP/2 ALPN protokolüyle çalışan OkHttpDataSource
     * CloudStream stili: Bozuk SSL sertifikalarına sahip akış sunucuları için SSL bypass (ignoreAllSSLErrors)
     */
    val okHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(HTTP_CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(HTTP_READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .dns(SmartIpv4Dns(DohDnsProvider.dohDns))
            .ignoreAllSSLErrors()
            .build()
    }

    val okHttpClientIpv4 by lazy {
        okHttpClient.newBuilder()
            .dns(SmartIpv4Dns(DohDnsProvider.dohDns))
            .ignoreAllSSLErrors()
            .build()
    }

    private fun buildOkHttpDataSourceFactory(
        callFactory: okhttp3.Call.Factory,
        bandwidthMeter: androidx.media3.datasource.TransferListener?,
        userAgent: String,
        requestHeaders: Map<String, String>,
        callRegistry: PlaybackCallRegistry? = null,
    ): DataSource.Factory {
        val builder: (okhttp3.Call.Factory) -> DataSource.Factory = { cf ->
            OkHttpDataSource.Factory(cf)
                .setUserAgent(userAgent)
                .setDefaultRequestProperties(requestHeaders)
                .also { factory ->
                    if (bandwidthMeter != null) factory.setTransferListener(bandwidthMeter)
                }
        }
        return callRegistry?.wrapDataSourceFactory(callFactory, builder) ?: builder(callFactory)
    }

    fun createOkHttpDataSourceFactory(
        bandwidthMeter: androidx.media3.datasource.TransferListener? = null,
        userAgent: String,
        headers: Map<String, String> = emptyMap(),
        callRegistry: PlaybackCallRegistry? = null,
    ): DataSource.Factory {
        val requestHeaders = buildRequestHeaders(headers, userAgent)
        return buildOkHttpDataSourceFactory(okHttpClient, bandwidthMeter, userAgent, requestHeaders, callRegistry)
    }

    fun createOkHttpIpv4DataSourceFactory(
        bandwidthMeter: androidx.media3.datasource.TransferListener? = null,
        userAgent: String,
        headers: Map<String, String> = emptyMap(),
        callRegistry: PlaybackCallRegistry? = null,
    ): DataSource.Factory {
        val requestHeaders = buildRequestHeaders(headers, userAgent)
        return buildOkHttpDataSourceFactory(okHttpClientIpv4, bandwidthMeter, userAgent, requestHeaders, callRegistry)
    }

    /**
     * Cronet DataSource Factory (QUIC / HTTP/2 / HTTP/1.1 destekli).
     * Chromium ağ motoruyla sunucunun desteklediği HTTP protokolünü müzakere eder.
     * CloudStream stili: Yönlendirmelerde zaman aşımını sıfırlama ve Set-Cookie başlıklarını işleme.
     */
    fun createCronetDataSourceFactory(
        context: Context,
        bandwidthMeter: androidx.media3.datasource.TransferListener? = null,
        userAgent: String,
        headers: Map<String, String> = emptyMap(),
        targetHost: String? = null,
        callRegistry: PlaybackCallRegistry? = null,
    ): DataSource.Factory {
        val engine = getCronetEngine(context, targetHost)
        if (engine == null) {
            Log.w(TAG, "CronetEngine oluşturulamadı, OkHttpDataSource fallback'e geçiliyor.")
            return createOkHttpDataSourceFactory(bandwidthMeter, userAgent, headers, callRegistry)
        }

        val requestHeaders = buildRequestHeaders(headers, userAgent)
        val factory = CronetDataSource.Factory(engine, cronetExecutor)
            .setConnectionTimeoutMs(HTTP_CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(HTTP_READ_TIMEOUT_MS)
            .setResetTimeoutOnRedirects(true)
            .setHandleSetCookieRequests(true)
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(requestHeaders)

        if (bandwidthMeter != null) {
            factory.setTransferListener(bandwidthMeter)
        }
        return factory
    }

    /**
     * Akış için en uygun DataSource fabrikasını üretir:
     * 1. Chromium Cronet (QUIC + Brotli + HTTP/2)
     * 2. Cronet motoru kurulamazsa OkHttp (HTTP/2 ALPN)
     */
    fun createDataSourceFactory(
        context: Context,
        bandwidthMeter: androidx.media3.datasource.TransferListener? = null,
        userAgent: String,
        headers: Map<String, String> = emptyMap(),
        targetHost: String? = null,
        transportMode: PlaybackTransportMode,
        interceptor: okhttp3.Interceptor? = null,
        callRegistry: PlaybackCallRegistry? = null,
    ): DataSource.Factory {
        val requestHeaders = buildRequestHeaders(headers, userAgent)
        if (interceptor != null) {
            val client = (if (transportMode == PlaybackTransportMode.IPV4_OKHTTP) okHttpClientIpv4 else okHttpClient)
                .newBuilder()
                .ignoreAllSSLErrors()
                .addInterceptor(interceptor)
                .build()
            return buildOkHttpDataSourceFactory(client, bandwidthMeter, userAgent, requestHeaders, callRegistry)
        }
        val safeHeaders = NetworkLogSanitizer.sanitizeHeaders(requestHeaders)
        val safeHost = targetHost ?: "default"
        val transportName = when (transportMode) {
            PlaybackTransportMode.AUTO -> "Cronet/AUTO"
            PlaybackTransportMode.IPV4_OKHTTP -> "OkHttp/IPV4_OKHTTP"
        }
        if (CronetEngineProvider.isDebuggable(context)) {
            Log.d(
                TAG,
                "createDataSourceFactory ($transportName) -> Host: $safeHost, UA: $userAgent, Headers: $safeHeaders"
            )
        }
        return when (transportMode) {
            PlaybackTransportMode.AUTO -> {
                createCronetDataSourceFactory(context, bandwidthMeter, userAgent, headers, targetHost, callRegistry)
            }
            PlaybackTransportMode.IPV4_OKHTTP -> {
                createOkHttpIpv4DataSourceFactory(bandwidthMeter, userAgent, headers, callRegistry)
            }
        }
    }

    @Volatile
    private var vodCacheInstance: SimpleCache? = null

    /**
     * VOD (Film / Dizi) için 300MB LRU disk önbelleği (SimpleCache singleton).
     */
    fun getVodCache(context: Context): SimpleCache? {
        return vodCacheInstance ?: synchronized(this) {
            vodCacheInstance ?: run {
                try {
                    val cacheDir = File(context.applicationContext.cacheDir, "vod_media_cache")
                    if (!cacheDir.exists()) cacheDir.mkdirs()
                    val evictor = LeastRecentlyUsedCacheEvictor(300L * 1024L * 1024L)
                    val databaseProvider = StandaloneDatabaseProvider(context.applicationContext)
                    SimpleCache(cacheDir, evictor, databaseProvider).also {
                        vodCacheInstance = it
                    }
                } catch (e: Exception) {
                    Log.e("ExoPlayerConfig", "SimpleCache başlatılamadı, önbelleksiz devam ediliyor: ${e.message}")
                    null
                }
            }
        }
    }

    /**
     * VOD akışlarını diskte önbelleğe alarak tekrarlayan indirmeleri ve ağ trafiğini önler.
     */
    fun createVodCacheDataSourceFactory(
        context: Context,
        upstreamFactory: DataSource.Factory
    ): DataSource.Factory {
        val cache = getVodCache(context) ?: return upstreamFactory
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}
