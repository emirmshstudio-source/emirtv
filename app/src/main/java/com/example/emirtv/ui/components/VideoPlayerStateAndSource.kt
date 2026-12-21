package com.example.emirtv.ui.components

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.ui.PlayerView
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.model.AudioTrackOption
import com.example.emirtv.model.Channel
import com.example.emirtv.model.MediaSubtitle
import com.example.emirtv.model.StreamDetails
import com.example.emirtv.model.SubtitleTrackOption
import com.example.emirtv.model.VideoTrackOption
import com.example.emirtv.player.CloudStreamMediaSourceFactory
import com.example.emirtv.player.ExoPlayerConfig
import com.example.emirtv.player.IptvReconnectBudget
import com.example.emirtv.player.MediaSourceKind
import com.example.emirtv.player.network.PlaybackCallRegistry
import com.example.emirtv.player.network.PlaybackTransportMode
import com.example.emirtv.plugin.model.CloudStreamPlayback
import kotlinx.coroutines.Job

internal data class PlaybackSourceRequest(
    val url: String,
    val iptvChannelId: String?,
    val headers: Map<String, String>,
    val userAgent: String,
    val sourceKind: MediaSourceKind,
    val manualRetryGeneration: Int,
    val transportMode: PlaybackTransportMode,
    val sessionId: Long,
    val startPositionMs: Long,
    val subtitles: List<MediaSubtitle> = emptyList(),
    val cloudPlayback: CloudStreamPlayback? = null,
)

internal class VideoPlayerRuntimeState {
    var retryJob: Job? = null
    var diagnosisJob: Job? = null
    var isBuffering by mutableStateOf(true)
    var hasRenderedFirstFrame by mutableStateOf(false)
    var startupStutterCount by mutableIntStateOf(0)
    val midStreamStutterTimestamps = mutableStateListOf<Long>()
    var lastUserSeekTimestamp by mutableLongStateOf(0L)
    var errorMessage by mutableStateOf<String?>(null)
    var recoveryStatusMessage by mutableStateOf<String?>(null)
    var retryTrigger by mutableIntStateOf(0)
    var autoRetryCount by mutableIntStateOf(0)
    var hlsFallbackAttemptedUrl by mutableStateOf<String?>(null)
    var iptvReconnectPending by mutableStateOf(false)
    var reconnectPlayWhenReady by mutableStateOf<Boolean?>(null)
    var pendingReconnectPositionMs by mutableStateOf<Long?>(null)
    var isPlayWhenReady by mutableStateOf(true)

    var activePlaybackRequest by mutableStateOf<PlaybackSourceRequest?>(null)
    var activeMediaId by mutableStateOf<String?>(null)
    var mediaSourceGeneration by mutableLongStateOf(0L)
    var loadedSessionId by mutableLongStateOf(0L)
    var loadedChannelId by mutableStateOf<String?>(null)
    var lastNonNullChannelId by mutableStateOf<String?>(null)
    var loadedStreamUrl by mutableStateOf<String?>(null)
    var wasPlayingBeforePause by mutableStateOf(true)
    var playerViewInstance by mutableStateOf<PlayerView?>(null)

    // Snapshot-backed inputs observed by snapshotFlow inside recovery coroutines.
    var latestIsPausedByApp by mutableStateOf(false)
    var latestIsResolving by mutableStateOf(false)
}

internal class VideoPlayerLatestInputs {
    var channel: Channel? = null
    var playbackRequest: PlaybackSourceRequest? = null
    var isVodRequest: Boolean = false
    var isIptvPlayback: Boolean = false
    var playbackSpeed: Float = 1.0f
    var aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT
    var hasAlternativeSources: Boolean = false
    var iptvBudget: IptvReconnectBudget = IptvReconnectBudget()
    var pluginSoftBudget: IptvReconnectBudget = IptvReconnectBudget()
    var vodSoftBudget: IptvReconnectBudget = IptvReconnectBudget(maxAttempts = 1)
    var canResumePlayback: (Channel?) -> Boolean = { true }
    var onProgressUpdate: ((Long, Long, Boolean) -> Unit)? = null
    var onSessionProgressUpdate: ((Long, Long, Long, Boolean) -> Unit)? = null
    var onStreamDetailsUpdate: ((StreamDetails?) -> Unit)? = null
    var onVideoEnded: (() -> Unit)? = null
    var onDynamicStreamRefresh: ((Channel, (Boolean) -> Unit) -> Unit)? = null
    var onAutoFallbackToNextSource: (() -> Boolean)? = null
    var onSourcePlaybackStarted: ((Channel, Int) -> Unit)? = null
    var onAvailableQualityOptionsChanged: ((List<VideoTrackOption>) -> Unit)? = null
    var onAvailableAudioTracksChanged: ((List<AudioTrackOption>) -> Unit)? = null
    var onAvailableSubtitleTracksChanged: ((List<SubtitleTrackOption>) -> Unit)? = null
    var externalErrorMessage: String? = null
    var onDiagnosePlaybackError: (suspend (Int?, String) -> String?)? = null

    fun playbackAllowed(): Boolean = canResumePlayback(channel)
}

@OptIn(UnstableApi::class)
internal fun buildVideoPlayerMediaSource(
    context: Context,
    bandwidthMeter: DefaultBandwidthMeter,
    playbackCallRegistry: PlaybackCallRegistry,
    playbackRequest: PlaybackSourceRequest,
    mediaId: String,
    isLiveStream: Boolean,
    loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
): MediaSource {
    val targetHost = try { playbackRequest.url.toUri().host } catch (_: Exception) { null }
    val baseHttpFactory = ExoPlayerConfig.createDataSourceFactory(
        context = context,
        bandwidthMeter = bandwidthMeter,
        userAgent = playbackRequest.userAgent,
        headers = playbackRequest.headers,
        targetHost = targetHost,
        transportMode = playbackRequest.transportMode,
        interceptor = playbackRequest.cloudPlayback?.interceptor,
        callRegistry = playbackCallRegistry,
    )

    val baseDataSourceFactory: DataSource.Factory = DefaultDataSource.Factory(context, baseHttpFactory)
    val dataSourceFactory: DataSource.Factory = if (!isLiveStream) {
        ExoPlayerConfig.createVodCacheDataSourceFactory(context, baseDataSourceFactory)
    } else {
        baseDataSourceFactory
    }

    val isHls = playbackRequest.sourceKind == MediaSourceKind.HLS
    val isDash = playbackRequest.sourceKind == MediaSourceKind.DASH
    val mediaItemBuilder = MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(playbackRequest.url)

    if (playbackRequest.subtitles.isNotEmpty()) {
        val subtitleConfigs = playbackRequest.subtitles.map { sub ->
            MediaItem.SubtitleConfiguration.Builder(sub.url.toUri())
                .setMimeType(sub.mimeType)
                .setLanguage(sub.language)
                .setLabel(sub.label)
                .setSelectionFlags(if (sub.isDefault) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        mediaItemBuilder.setSubtitleConfigurations(subtitleConfigs)
    }

    if (isLiveStream) {
        mediaItemBuilder.setLiveConfiguration(
            MediaItem.LiveConfiguration.Builder()
                .setTargetOffsetMs(ExoPlayerConfig.LIVE_TARGET_OFFSET_MS)
                .setMaxPlaybackSpeed(ExoPlayerConfig.LIVE_MAX_PLAYBACK_SPEED)
                .setMinPlaybackSpeed(ExoPlayerConfig.LIVE_MIN_PLAYBACK_SPEED)
                .build()
        )
    }
    if (isHls) {
        mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
    } else if (isDash) {
        mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
    }
    val mediaItem = mediaItemBuilder.build()

    return when {
        playbackRequest.cloudPlayback != null -> CloudStreamMediaSourceFactory.create(
            mediaItem,
            playbackRequest.cloudPlayback,
            dataSourceFactory,
            auxiliaryFactory = { headers, url ->
                DefaultDataSource.Factory(
                    context,
                    ExoPlayerConfig.createDataSourceFactory(
                        context,
                        bandwidthMeter,
                        playbackRequest.userAgent,
                        headers,
                        targetHost = url.toUri().host,
                        transportMode = playbackRequest.transportMode,
                        interceptor = playbackRequest.cloudPlayback.interceptor,
                        callRegistry = playbackCallRegistry,
                    ),
                )
            },
            errorPolicy = loadErrorHandlingPolicy,
        )
        isHls -> HlsMediaSource.Factory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
            .setAllowChunklessPreparation(true)
            .createMediaSource(mediaItem)
        isDash -> DashMediaSource.Factory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
            .createMediaSource(mediaItem)
        else -> DefaultMediaSourceFactory(dataSourceFactory, ExoPlayerConfig.createExtractorsFactory())
            .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
            .createMediaSource(mediaItem)
    }
}
