package com.example.emirtv.ui.components

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.AudioTrackOption
import com.example.emirtv.model.Channel
import com.example.emirtv.model.SubtitleStyleConfig
import com.example.emirtv.model.SubtitleTrackOption
import com.example.emirtv.model.VideoTrackOption
import com.example.emirtv.player.LivePlaybackRecoveryPolicy
import com.example.emirtv.player.LiveRecoveryTrigger
import com.example.emirtv.player.PlaybackRetryPolicy
import com.example.emirtv.player.audio.DelayAudioProcessor
import com.example.emirtv.player.network.LiveTransportStartupBudget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow

@OptIn(UnstableApi::class)
@Composable
internal fun VideoPlayerListenerEffect(controller: VideoPlayerController) {
    val state = controller.state
    val inputs = controller.inputs
    val exoPlayer = controller.exoPlayer

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                controller.publishStreamDetails()
                controller.publishTrackOptions(tracks)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                controller.reportSourcePlaybackStarted()
                controller.publishStreamDetails()
                inputs.onAvailableQualityOptionsChanged?.invoke(
                    extractVideoTrackOptions(exoPlayer, exoPlayer.currentTracks)
                )
                state.playerViewInstance?.let {
                    applyAspectRatioToPlayerView(it, inputs.aspectRatioMode, videoSize)
                }
            }

            override fun onRenderedFirstFrame() {
                if (!controller.isCurrentPlayback()) return
                state.isBuffering = false
                state.hasRenderedFirstFrame = true
                state.recoveryStatusMessage = null
                if (inputs.isIptvPlayback) state.errorMessage = null
                controller.reportSourcePlaybackStarted()
                controller.publishStreamDetails()
                controller.publishTrackOptions(exoPlayer.currentTracks)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!controller.isCurrentPlayback()) return
                val bufferingNow = playbackState == Player.STATE_BUFFERING
                val wasBuffering = state.isBuffering
                state.isBuffering = bufferingNow

                if (bufferingNow && !wasBuffering) {
                    val now = System.currentTimeMillis()
                    if (!state.hasRenderedFirstFrame) {
                        state.startupStutterCount++
                    } else if (now - state.lastUserSeekTimestamp > 3_000L) {
                        val retentionWindowMs = if (PlaybackRetryPolicy.isLiveChannel(inputs.channel)) {
                            LivePlaybackRecoveryPolicy.CHRONIC_STUTTER_WINDOW_MS
                        } else {
                            10_000L
                        }
                        state.midStreamStutterTimestamps.removeAll { now - it > retentionWindowMs }
                        state.midStreamStutterTimestamps.add(now)
                    }
                }

                if (playbackState == Player.STATE_READY) {
                    val isRadio = inputs.channel?.category?.contains("Radyo", ignoreCase = true) == true
                    if (isRadio) {
                        state.hasRenderedFirstFrame = true
                    }
                    if (isRadio || state.hasRenderedFirstFrame) {
                        state.recoveryStatusMessage = null
                    }
                    state.errorMessage = null
                    state.autoRetryCount = 0
                    val pos = exoPlayer.currentPosition
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    controller.reportProgress(pos, dur, exoPlayer.isPlaying)
                } else if (playbackState == Player.STATE_ENDED) {
                    if (!controller.isCurrentPlayback()) return
                    val endedChannel = inputs.channel
                    val endedRequest = state.activePlaybackRequest
                    if (PlaybackRetryPolicy.isLiveChannel(endedChannel) && endedRequest != null) {
                        controller.executeLiveRecovery(
                            trigger = LiveRecoveryTrigger.STREAM_ENDED,
                            failedRequest = endedRequest,
                            renderedBeforeTrigger = state.hasRenderedFirstFrame,
                            canReconnectIptv = true,
                            terminalErrorMessage = AppStrings.get(R.string.player_error_stream_ended),
                        )
                        return
                    }
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    if (controller.reportProgress(dur, dur, false)) inputs.onVideoEnded?.invoke()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) controller.reportSourcePlaybackStarted()
                val pos = exoPlayer.currentPosition
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                controller.reportProgress(pos, dur, isPlaying)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                state.isPlayWhenReady = playWhenReady
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                val pos = exoPlayer.currentPosition
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                controller.reportProgress(pos, dur, exoPlayer.isPlaying)
            }

            override fun onPlayerError(error: PlaybackException) {
                controller.handlePlayerError(error)
            }
        }

        exoPlayer.addListener(listener)
        onDispose {
            state.retryJob?.cancel()
            controller.frameRateMonitor.close()
            controller.reportProgress(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L), false)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            controller.playbackCallRegistry.cancelAll()
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun VideoPlayerLifecycleEffect(controller: VideoPlayerController) {
    val state = controller.state
    val inputs = controller.inputs
    val exoPlayer = controller.exoPlayer
    @Suppress("DEPRECATION")
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    state.wasPlayingBeforePause = exoPlayer.playWhenReady
                    exoPlayer.pause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (state.wasPlayingBeforePause && !exoPlayer.isPlaying) {
                        if (inputs.playbackAllowed()) exoPlayer.play()
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(exoPlayer, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                if (exoPlayer.playbackState == Player.STATE_READY && exoPlayer.isPlaying) {
                    val pos = exoPlayer.currentPosition
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    controller.reportProgress(pos, dur, true)
                }
                delay(500)
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun VideoPlayerControlEventsEffect(
    controller: VideoPlayerController,
    delayAudioProcessor: DelayAudioProcessor,
    audioDelayMs: Long,
    subtitleStyle: SubtitleStyleConfig,
    isTv: Boolean,
    playbackSpeed: Float,
    isVodRequest: Boolean,
    seekEvent: SharedFlow<Long>?,
    playPauseEvent: SharedFlow<Unit>?,
    qualitySelectionEvent: SharedFlow<VideoTrackOption>?,
    audioSelectionEvent: SharedFlow<AudioTrackOption>?,
    subtitleSelectionEvent: SharedFlow<SubtitleTrackOption>?,
    playbackSpeedEvent: SharedFlow<Float>?,
) {
    val state = controller.state
    val inputs = controller.inputs
    val exoPlayer = controller.exoPlayer

    LaunchedEffect(audioDelayMs) {
        delayAudioProcessor.setDelayMs(audioDelayMs)
    }

    LaunchedEffect(seekEvent) {
        seekEvent?.collect { targetMs ->
            state.lastUserSeekTimestamp = System.currentTimeMillis()
            state.midStreamStutterTimestamps.clear()
            exoPlayer.seekTo(targetMs)
        }
    }

    LaunchedEffect(qualitySelectionEvent) {
        qualitySelectionEvent?.collect { option ->
            applyVideoTrackSelection(exoPlayer, option)
        }
    }

    LaunchedEffect(audioSelectionEvent) {
        audioSelectionEvent?.collect { option ->
            applyAudioTrackSelection(exoPlayer, option)
        }
    }

    LaunchedEffect(subtitleSelectionEvent) {
        subtitleSelectionEvent?.collect { option ->
            applySubtitleTrackSelection(exoPlayer, option)
        }
    }

    val orientation = LocalConfiguration.current.orientation
    LaunchedEffect(subtitleStyle, isTv, orientation, state.playerViewInstance) {
        state.playerViewInstance?.let { applySubtitleStyleToPlayerView(it, subtitleStyle, isTv) }
    }

    LaunchedEffect(playbackSpeed, isVodRequest) {
        exoPlayer.setPlaybackSpeed(if (isVodRequest) playbackSpeed.coerceIn(0.25f, 4.0f) else 1.0f)
    }

    LaunchedEffect(playbackSpeedEvent) {
        playbackSpeedEvent?.collect { speed ->
            exoPlayer.setPlaybackSpeed(if (inputs.isVodRequest) speed.coerceIn(0.25f, 4.0f) else 1.0f)
        }
    }

    LaunchedEffect(playPauseEvent) {
        playPauseEvent?.collect {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
                if (inputs.playbackAllowed()) exoPlayer.play()
            } else if (exoPlayer.playWhenReady) {
                exoPlayer.pause()
            } else {
                if (inputs.playbackAllowed()) exoPlayer.play()
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun VideoPlayerPauseAndScanEffect(
    controller: VideoPlayerController,
    playbackRequest: PlaybackSourceRequest,
    transportBudget: LiveTransportStartupBudget,
    isPausedByApp: Boolean,
    isResolving: Boolean,
    sourceScanWaitingForStop: Boolean,
    onSourceScanPlaybackStopped: () -> Unit,
) {
    val state = controller.state
    val inputs = controller.inputs
    val exoPlayer = controller.exoPlayer

    LaunchedEffect(isPausedByApp, isResolving, state.iptvReconnectPending, sourceScanWaitingForStop) {
        if (state.iptvReconnectPending && !isPausedByApp) return@LaunchedEffect
        if (isPausedByApp) {
            state.retryJob?.cancel()
            state.iptvReconnectPending = false
        }
        if (isPausedByApp || isResolving) {
            transportBudget.pause()
            if (exoPlayer.playbackState != Player.STATE_IDLE) {
                state.wasPlayingBeforePause = exoPlayer.playWhenReady
            }
            if (sourceScanWaitingForStop) {
                controller.reportProgress(
                    exoPlayer.currentPosition.coerceAtLeast(0L),
                    exoPlayer.duration.coerceAtLeast(0L),
                    exoPlayer.isPlaying,
                )
            }
            exoPlayer.pause()
            if (isPausedByApp) controller.stopPlayback()
            if (sourceScanWaitingForStop) onSourceScanPlaybackStopped()
        } else if (state.activePlaybackRequest == playbackRequest) {
            if (exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.mediaItemCount > 0) {
                exoPlayer.prepare()
            }
            if (state.wasPlayingBeforePause) {
                if (exoPlayer.isCurrentMediaItemLive) {
                    exoPlayer.seekToDefaultPosition()
                }
                if (inputs.playbackAllowed()) exoPlayer.play()
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun VideoPlayerSourceLoaderEffect(
    controller: VideoPlayerController,
    channel: Channel?,
    playbackRequest: PlaybackSourceRequest,
    loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
    transportBudget: LiveTransportStartupBudget,
    canTryIpv4: Boolean,
    isPausedByApp: Boolean,
    isResolving: Boolean,
) {
    val context = LocalContext.current
    val state = controller.state
    val inputs = controller.inputs
    val exoPlayer = controller.exoPlayer

    LaunchedEffect(
        playbackRequest,
        isResolving.takeIf { playbackRequest.url.isBlank() },
        channel?.id.takeIf { playbackRequest.url.isBlank() },
    ) {
        controller.frameRateMonitor.stop()
        val shouldPlayNewRequest = state.reconnectPlayWhenReady ?: true
        state.reconnectPlayWhenReady = null
        val savedReconnectPositionMs = state.pendingReconnectPositionMs
        state.pendingReconnectPositionMs = null
        val startPositionMs = when {
            savedReconnectPositionMs != null -> savedReconnectPositionMs
            playbackRequest.sessionId > 0L &&
                state.loadedSessionId == playbackRequest.sessionId &&
                exoPlayer.currentMediaItem?.mediaId == "stream-${state.mediaSourceGeneration}" ->
                exoPlayer.currentPosition.coerceAtLeast(0L)
            else -> playbackRequest.startPositionMs
        }
        val isNewChannel = channel?.id != null && state.lastNonNullChannelId != channel.id
        if (channel?.id != null) {
            state.lastNonNullChannelId = channel.id
        }
        val isFreshChannelOrSource = shouldClearRecoveryStatusOnLoad(
            previousChannelId = state.loadedChannelId,
            previousStreamUrl = state.loadedStreamUrl,
            previousSessionId = state.loadedSessionId,
            nextChannelId = channel?.id,
            nextStreamUrl = playbackRequest.url,
            nextSessionId = playbackRequest.sessionId,
            manualRetryGeneration = playbackRequest.manualRetryGeneration,
        )
        state.loadedChannelId = channel?.id
        state.loadedStreamUrl = playbackRequest.url
        state.retryJob?.cancel()
        state.diagnosisJob?.cancel()
        state.iptvReconnectPending = false
        state.activePlaybackRequest = null
        state.activeMediaId = null
        if (state.hlsFallbackAttemptedUrl != null && state.hlsFallbackAttemptedUrl != playbackRequest.url) {
            state.hlsFallbackAttemptedUrl = null
        }
        state.errorMessage = null
        if (isFreshChannelOrSource) {
            state.recoveryStatusMessage = null
        }
        inputs.onStreamDetailsUpdate?.invoke(null)
        state.autoRetryCount = 0
        state.wasPlayingBeforePause = shouldPlayNewRequest
        state.hasRenderedFirstFrame = false
        state.startupStutterCount = 0
        state.midStreamStutterTimestamps.clear()

        if (playbackRequest.url.isBlank()) {
            state.isBuffering = isResolving
            state.errorMessage = if (channel != null && !isResolving) {
                inputs.externalErrorMessage ?: AppStrings.get(R.string.player_error_source_unresolvable)
            } else null
            controller.stopPlayback()
            exoPlayer.clearMediaItems()
            return@LaunchedEffect
        }
        state.isBuffering = true

        try {
            state.mediaSourceGeneration++
            val mediaId = "stream-${state.mediaSourceGeneration}"
            val isLiveStream = channel?.category != "Filmler" &&
                channel?.category != "Diziler" &&
                !playbackRequest.url.endsWith(".mp4", ignoreCase = true) &&
                !playbackRequest.url.endsWith(".mkv", ignoreCase = true)

            val mediaSource = controller.buildMediaSource(
                context = context,
                playbackRequest = playbackRequest,
                mediaId = mediaId,
                isLiveStream = isLiveStream,
                loadErrorHandlingPolicy = loadErrorHandlingPolicy,
            )

            controller.stopPlayback()
            exoPlayer.clearMediaItems()
            val trackParamsBuilder = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                .setMinVideoSize(0, 0)
            if (isNewChannel || isFreshChannelOrSource) {
                val selectedSource = channel?.sources?.firstOrNull { it.isSelected }
                val isDubbedSource = selectedSource?.languageSummary?.contains("Dub", ignoreCase = true) == true
                trackParamsBuilder
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .setPreferredAudioLanguage("tur")
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setPreferredTextLanguage(if (isDubbedSource) null else "tur")
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, isDubbedSource)
            }
            exoPlayer.trackSelectionParameters = trackParamsBuilder.build()
            exoPlayer.setPlaybackSpeed(if (isLiveStream) 1.0f else inputs.playbackSpeed.coerceIn(0.25f, 4.0f))
            if (!isLiveStream && playbackRequest.sessionId > 0L) {
                exoPlayer.setMediaSource(mediaSource, startPositionMs)
            } else {
                exoPlayer.setMediaSource(mediaSource)
            }
            state.loadedSessionId = playbackRequest.sessionId
            state.activePlaybackRequest = playbackRequest
            state.activeMediaId = mediaId
            controller.frameRateMonitor.start(mediaId) {
                if (controller.isCurrentPlayback()) controller.publishStreamDetails()
            }
            if (canTryIpv4 && !isPausedByApp && !isResolving) transportBudget.start()
            if (!isPausedByApp) exoPlayer.prepare()
            if (!isPausedByApp && !isResolving && shouldPlayNewRequest) {
                if (inputs.playbackAllowed()) exoPlayer.play()
            }
        } catch (e: Exception) {
            state.errorMessage = AppStrings.get(R.string.player_error_source_prepare, e.localizedMessage.orEmpty())
            state.isBuffering = false
        }
    }
}
