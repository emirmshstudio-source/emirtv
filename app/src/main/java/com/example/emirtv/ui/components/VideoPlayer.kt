package com.example.emirtv.ui.components

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.model.AudioTrackOption
import com.example.emirtv.model.Channel
import com.example.emirtv.model.StreamDetails
import com.example.emirtv.model.SubtitleStyleConfig
import com.example.emirtv.model.SubtitleTrackOption
import com.example.emirtv.model.VideoTrackOption
import com.example.emirtv.player.ExoPlayerConfig
import com.example.emirtv.player.IptvReconnectBudget
import com.example.emirtv.player.MediaSourceKind
import com.example.emirtv.player.MediaSourceResolver
import com.example.emirtv.player.PlaybackRetryPolicy
import com.example.emirtv.player.StartupFrameRateInput
import com.example.emirtv.player.StartupFrameRateMonitor
import com.example.emirtv.player.audio.DelayAudioProcessor
import com.example.emirtv.player.network.LiveTransportStartupBudget
import com.example.emirtv.player.network.PlaybackCallRegistry
import com.example.emirtv.player.network.PlaybackTransportMode
import com.example.emirtv.player.network.RequestHeaderPolicy
import com.example.emirtv.player.network.canFallbackLiveTransport
import com.example.emirtv.player.network.isVodPlaybackRequest
import com.example.emirtv.player.network.selectPlaybackTransport
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(
    channel: Channel?,
    modifier: Modifier = Modifier,
    fallbackUrl: String = "",
    aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    seekEvent: SharedFlow<Long>? = null,
    playPauseEvent: SharedFlow<Unit>? = null,
    canResumePlayback: (Channel?) -> Boolean = { true },
    onProgressUpdate: ((positionMs: Long, durationMs: Long, isPlaying: Boolean) -> Unit)? = null,
    onStreamDetailsUpdate: ((StreamDetails?) -> Unit)? = null,
    onVideoEnded: (() -> Unit)? = null,
    seekHudMessage: String? = null,
    statusMessage: String? = null,
    isResolving: Boolean = false,
    onNextChannel: (() -> Unit)? = null,
    onPreviousChannel: (() -> Unit)? = null,
    areErrorActionsEnabled: Boolean = true,
    showErrorCard: Boolean = true,
    onDynamicStreamRefresh: ((Channel, (Boolean) -> Unit) -> Unit)? = null,
    isPausedByApp: Boolean = false,
    sourceScanWaitingForStop: Boolean = false,
    onSourceScanPlaybackStopped: () -> Unit = {},
    onAvailableQualityOptionsChanged: ((List<VideoTrackOption>) -> Unit)? = null,
    qualitySelectionEvent: SharedFlow<VideoTrackOption>? = null,
    onAvailableAudioTracksChanged: ((List<AudioTrackOption>) -> Unit)? = null,
    audioSelectionEvent: SharedFlow<AudioTrackOption>? = null,
    onAvailableSubtitleTracksChanged: ((List<SubtitleTrackOption>) -> Unit)? = null,
    subtitleSelectionEvent: SharedFlow<SubtitleTrackOption>? = null,
    playbackSpeed: Float = 1.0f,
    playbackSpeedEvent: SharedFlow<Float>? = null,
    subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    audioDelayMs: Long = 0L,
    onAutoFallbackToNextSource: (() -> Boolean)? = null,
    onSessionProgressUpdate: ((sessionId: Long, positionMs: Long, durationMs: Long, isPlaying: Boolean) -> Unit)? = null,
    isIptvPlayback: Boolean = false,
    onSourcePlaybackStarted: ((Channel, Int) -> Unit)? = null,
    isTv: Boolean = true,
    hasAlternativeSources: Boolean = false,
    externalErrorMessage: String? = null,
    onDiagnosePlaybackError: (suspend (Int?, String) -> String?)? = null,
    onPlaybackErrorChanged: ((Boolean) -> Unit)? = null,
    onRetryPlayback: (() -> Unit)? = null,
    onOpenSources: (() -> Unit)? = null,
    onToggleOsd: (() -> Unit)? = null,
    onOpenMenu: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val state = remember { VideoPlayerRuntimeState() }
    val inputs = remember { VideoPlayerLatestInputs() }

    val targetUrl = channel?.streamUrl?.takeIf { it.isNotBlank() } ?: fallbackUrl
    val iptvReconnectBudget = remember(channel?.id, channel?.playbackSessionId, channel?.resolverUrl ?: targetUrl) { IptvReconnectBudget() }
    val pluginSoftReconnectBudget = remember(channel?.id, channel?.playbackSessionId, channel?.resolverUrl ?: targetUrl) { IptvReconnectBudget() }
    val vodSoftReconnectBudget = remember(channel?.id, channel?.playbackSessionId, channel?.resolverUrl ?: targetUrl) {
        IptvReconnectBudget(maxAttempts = 1)
    }

    val currentHeaders = channel?.headers ?: emptyMap()
    val isVodOrCloud = channel?.category == "Diziler" || channel?.category == "Filmler" || channel?.cloudPlayback != null
    val defaultUserAgent = if (isVodOrCloud) {
        com.lagradost.cloudstream3.USER_AGENT
    } else {
        RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT
    }
    val currentUserAgent = channel?.userAgent?.takeIf { it.isNotBlank() } ?: defaultUserAgent
    val sourceKind = if (state.hlsFallbackAttemptedUrl == targetUrl) {
        MediaSourceKind.HLS
    } else {
        MediaSourceResolver.initialKind(targetUrl)
    }
    val isVodRequest = isVodPlaybackRequest(channel?.category, targetUrl)
    val isLiveStreamFlag = remember { AtomicBoolean(!isVodRequest) }
    isLiveStreamFlag.set(!isVodRequest)

    val initialTransport = selectPlaybackTransport(channel?.preferIpv4 == true)
    val canTryIpv4 = canFallbackLiveTransport(
        targetUrl,
        isVodRequest,
        isIptvPlayback,
        initialTransport,
        channel?.cloudPlayback?.interceptor != null,
    )
    val transportBudget = remember(
        channel?.id,
        channel?.playbackSessionId,
        targetUrl,
        currentHeaders,
        currentUserAgent,
        state.retryTrigger,
        canTryIpv4,
    ) { LiveTransportStartupBudget { SystemClock.elapsedRealtime() } }
    var useIpv4Fallback by remember(transportBudget) { mutableStateOf(false) }
    val transportMode = if (useIpv4Fallback) PlaybackTransportMode.IPV4_OKHTTP else initialTransport

    val playbackRequest = PlaybackSourceRequest(
        url = targetUrl,
        iptvChannelId = channel?.id.takeIf { isIptvPlayback },
        headers = currentHeaders,
        userAgent = currentUserAgent,
        sourceKind = sourceKind,
        manualRetryGeneration = state.retryTrigger,
        transportMode = transportMode,
        sessionId = channel?.playbackSessionId ?: 0L,
        startPositionMs = channel?.startPositionMs ?: 0L,
        subtitles = channel?.subtitles.orEmpty(),
        cloudPlayback = channel?.cloudPlayback,
    )

    state.latestIsPausedByApp = isPausedByApp
    state.latestIsResolving = isResolving
    inputs.channel = channel
    inputs.playbackRequest = playbackRequest
    inputs.isVodRequest = isVodRequest
    inputs.isIptvPlayback = isIptvPlayback
    inputs.playbackSpeed = playbackSpeed
    inputs.aspectRatioMode = aspectRatioMode
    inputs.hasAlternativeSources = hasAlternativeSources
    inputs.iptvBudget = iptvReconnectBudget
    inputs.pluginSoftBudget = pluginSoftReconnectBudget
    inputs.vodSoftBudget = vodSoftReconnectBudget
    inputs.canResumePlayback = canResumePlayback
    inputs.onProgressUpdate = onProgressUpdate
    inputs.onSessionProgressUpdate = onSessionProgressUpdate
    inputs.onStreamDetailsUpdate = onStreamDetailsUpdate
    inputs.onVideoEnded = onVideoEnded
    inputs.onDynamicStreamRefresh = onDynamicStreamRefresh
    inputs.onAutoFallbackToNextSource = onAutoFallbackToNextSource
    inputs.onSourcePlaybackStarted = onSourcePlaybackStarted
    inputs.onAvailableQualityOptionsChanged = onAvailableQualityOptionsChanged
    inputs.onAvailableAudioTracksChanged = onAvailableAudioTracksChanged
    inputs.onAvailableSubtitleTracksChanged = onAvailableSubtitleTracksChanged
    inputs.externalErrorMessage = externalErrorMessage
    inputs.onDiagnosePlaybackError = onDiagnosePlaybackError

    LaunchedEffect(externalErrorMessage, isResolving) {
        if (!isResolving && !externalErrorMessage.isNullOrBlank() && state.errorMessage != null) {
            state.errorMessage = externalErrorMessage
        }
    }

    LaunchedEffect(channel?.id) {
        state.recoveryStatusMessage = null
    }

    var showAspectHud by remember { mutableStateOf(false) }
    var isFirstAspectRun by remember { mutableStateOf(true) }
    LaunchedEffect(aspectRatioMode) {
        if (isFirstAspectRun) {
            isFirstAspectRun = false
        } else {
            showAspectHud = true
            delay(2000)
            showAspectHud = false
        }
    }

    val bandwidthMeter = remember { ExoPlayerConfig.createBandwidthMeter(context) }
    val loadErrorHandlingPolicy = remember {
        PlaybackRetryPolicy.createLoadErrorHandlingPolicy(
            isPlaybackActive = { state.hasRenderedFirstFrame }
        )
    }
    val delayAudioProcessor = remember { DelayAudioProcessor() }
    val subtitleDelayMsRef = remember { AtomicLong(subtitleStyle.delayMs) }
    subtitleDelayMsRef.set(subtitleStyle.delayMs)

    val frameRateInput = remember { StartupFrameRateInput() }
    val exoPlayer = remember {
        val renderersFactory = ExoPlayerConfig.createRenderersFactory(
            context = context,
            delayAudioProcessor = delayAudioProcessor,
            frameRateInput = frameRateInput,
            subtitleDelayMsProvider = { subtitleDelayMsRef.get() },
        )
        val loadControl = ExoPlayerConfig.createLiveAwareLoadControl { isLiveStreamFlag.get() }
        val trackSelector = ExoPlayerConfig.createTrackSelector(context)
        val audioAttributes = ExoPlayerConfig.createAudioAttributes()

        ExoPlayer.Builder(context, renderersFactory)
            .setBandwidthMeter(bandwidthMeter)
            .setLoadControl(loadControl)
            .setTrackSelector(trackSelector)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                playWhenReady = inputs.playbackAllowed()
            }
    }

    val frameRateMonitor = remember(exoPlayer) { StartupFrameRateMonitor(exoPlayer, frameRateInput) }
    val playbackCallRegistry = remember(exoPlayer) { PlaybackCallRegistry() }
    val controller = remember(exoPlayer, coroutineScope) {
        VideoPlayerController(
            state = state,
            inputs = inputs,
            exoPlayer = exoPlayer,
            bandwidthMeter = bandwidthMeter,
            frameRateMonitor = frameRateMonitor,
            playbackCallRegistry = playbackCallRegistry,
            coroutineScope = coroutineScope,
        )
    }

    VideoPlayerListenerEffect(controller)
    VideoPlayerLifecycleEffect(controller)
    VideoPlayerControlEventsEffect(
        controller = controller,
        delayAudioProcessor = delayAudioProcessor,
        audioDelayMs = audioDelayMs,
        subtitleStyle = subtitleStyle,
        isTv = isTv,
        playbackSpeed = playbackSpeed,
        isVodRequest = isVodRequest,
        seekEvent = seekEvent,
        playPauseEvent = playPauseEvent,
        qualitySelectionEvent = qualitySelectionEvent,
        audioSelectionEvent = audioSelectionEvent,
        subtitleSelectionEvent = subtitleSelectionEvent,
        playbackSpeedEvent = playbackSpeedEvent,
    )
    VideoPlayerPauseAndScanEffect(
        controller = controller,
        playbackRequest = playbackRequest,
        transportBudget = transportBudget,
        isPausedByApp = isPausedByApp,
        isResolving = isResolving,
        sourceScanWaitingForStop = sourceScanWaitingForStop,
        onSourceScanPlaybackStopped = onSourceScanPlaybackStopped,
    )
    VideoPlayerSourceLoaderEffect(
        controller = controller,
        channel = channel,
        playbackRequest = playbackRequest,
        loadErrorHandlingPolicy = loadErrorHandlingPolicy,
        transportBudget = transportBudget,
        canTryIpv4 = canTryIpv4,
        isPausedByApp = isPausedByApp,
        isResolving = isResolving,
    )
    VideoPlayerWatchdogs(
        controller = controller,
        playbackRequest = playbackRequest,
        isVodRequest = isVodRequest,
        isIptvPlayback = isIptvPlayback,
        isResolving = isResolving,
        isPausedByApp = isPausedByApp,
        canTryIpv4 = canTryIpv4,
        transportBudget = transportBudget,
        iptvReconnectBudget = iptvReconnectBudget,
        pluginSoftReconnectBudget = pluginSoftReconnectBudget,
        vodSoftReconnectBudget = vodSoftReconnectBudget,
        onEnableIpv4Fallback = { useIpv4Fallback = true },
    )

    val isPlaybackErrorShowing = state.errorMessage != null && !isResolving
    LaunchedEffect(isPlaybackErrorShowing) {
        onPlaybackErrorChanged?.invoke(isPlaybackErrorShowing)
    }
    DisposableEffect(Unit) {
        onDispose { onPlaybackErrorChanged?.invoke(false) }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    keepScreenOn = true
                    isClickable = false
                    isFocusable = false
                    setKeepContentOnPlayerReset(false)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    state.playerViewInstance = this
                    applyAspectRatioToPlayerView(this, aspectRatioMode, exoPlayer.videoSize)
                    applySubtitleStyleToPlayerView(this, subtitleStyle, isTv)
                }
            },
            update = { view ->
                state.playerViewInstance = view
                applyAspectRatioToPlayerView(view, aspectRatioMode, exoPlayer.videoSize)
                applySubtitleStyleToPlayerView(view, subtitleStyle, isTv)
            },
            onRelease = { view ->
                if (state.playerViewInstance == view) {
                    state.playerViewInstance = null
                }
                view.player = null
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (showAspectHud) {
            VideoPlayerAspectHud(aspectRatioMode = aspectRatioMode)
        }

        if (!seekHudMessage.isNullOrBlank()) {
            VideoPlayerSeekHud(message = seekHudMessage)
        }

        if (isResolving || (state.isBuffering && state.errorMessage == null)) {
            VideoPlayerLoadingOverlay(
                channelName = channel?.name,
                statusMessage = statusMessage,
                recoveryStatusMessage = state.recoveryStatusMessage,
                isResolving = isResolving,
            )
        }

        if (isPlaybackErrorShowing && showErrorCard) {
            VideoPlayerErrorOverlay(
                errorMessage = state.errorMessage.orEmpty(),
                isTv = isTv,
                isVodRequest = isVodRequest,
                areErrorActionsEnabled = areErrorActionsEnabled,
                hasAlternativeSources = hasAlternativeSources,
                onRetryPlayback = onRetryPlayback,
                onOpenSources = onOpenSources,
                onOpenMenu = onOpenMenu,
                onToggleOsd = onToggleOsd,
                onNextChannel = onNextChannel,
                onPreviousChannel = onPreviousChannel,
            )
        }
    }
}
