package com.example.emirtv.ui.components

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.player.DynamicStreamRetryPolicy
import com.example.emirtv.player.IptvReconnectPolicy
import com.example.emirtv.player.LivePlaybackRecoveryPolicy
import com.example.emirtv.player.LiveRecoveryDecision
import com.example.emirtv.player.LiveRecoveryTrigger
import com.example.emirtv.player.MediaSourceResolver
import com.example.emirtv.player.PlaybackRetryPolicy
import com.example.emirtv.player.PluginFailureAction
import com.example.emirtv.player.StartupFrameRateMonitor
import com.example.emirtv.player.network.PlaybackCallRegistry
import com.example.emirtv.plugin.sourceScannerFor
import com.example.emirtv.util.NetworkLogSanitizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
internal class VideoPlayerController(
    val state: VideoPlayerRuntimeState,
    val inputs: VideoPlayerLatestInputs,
    val exoPlayer: ExoPlayer,
    val bandwidthMeter: DefaultBandwidthMeter,
    val frameRateMonitor: StartupFrameRateMonitor,
    val playbackCallRegistry: PlaybackCallRegistry,
    val coroutineScope: CoroutineScope,
) {
    fun stopPlayback() {
        exoPlayer.stop()
        playbackCallRegistry.cancelAll()
    }

    fun isCurrentPlayback(): Boolean {
        val active = state.activePlaybackRequest ?: return false
        return active == inputs.playbackRequest &&
            state.activeMediaId != null &&
            exoPlayer.currentMediaItem?.mediaId == state.activeMediaId
    }

    fun canAutoFallbackFor(target: Channel?): Boolean {
        if (target == null || inputs.onAutoFallbackToNextSource == null) return false
        return inputs.hasAlternativeSources ||
            target.sources.size > 1 ||
            sourceScannerFor(target) != null
    }

    fun tryAutoFallback(failedChannel: Channel?, reason: String): Boolean {
        if (!canAutoFallbackFor(failedChannel)) return false
        val switched = inputs.onAutoFallbackToNextSource?.invoke() == true
        if (switched) {
            android.util.Log.w("VideoPlayer", "$reason, alternatif kaynağa/kurtarmaya geçiliyor...")
            state.retryJob?.cancel()
            state.diagnosisJob?.cancel()
            frameRateMonitor.stop()
            state.activePlaybackRequest = null
            state.activeMediaId = null
            state.iptvReconnectPending = false
            state.hasRenderedFirstFrame = false
            state.startupStutterCount = 0
            state.midStreamStutterTimestamps.clear()
            state.isBuffering = true
            state.errorMessage = null
        }
        return switched
    }

    fun reportSourcePlaybackStarted() {
        val callback = inputs.onSourcePlaybackStarted ?: return
        if (!isCurrentPlayback() || state.latestIsPausedByApp || state.latestIsResolving ||
            !exoPlayer.isPlaying || !inputs.playbackAllowed()
        ) return
        val tracks = exoPlayer.currentTracks
        if (tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) {
            if (!state.hasRenderedFirstFrame) return
        } else if (!tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)) return
        inputs.channel?.let { rendered ->
            callback(
                rendered,
                exoPlayer.videoSize.height.takeIf { it > 0 }
                    ?: exoPlayer.videoFormat?.height?.coerceAtLeast(0) ?: 0,
            )
        }
    }

    fun reportProgress(positionMs: Long, durationMs: Long, playing: Boolean): Boolean {
        val request = state.activePlaybackRequest ?: return false
        if (request != inputs.playbackRequest || state.activeMediaId == null ||
            exoPlayer.currentMediaItem?.mediaId != state.activeMediaId
        ) return false
        inputs.onSessionProgressUpdate?.invoke(request.sessionId, positionMs, durationMs, playing)
        inputs.onProgressUpdate?.invoke(positionMs, durationMs, playing)
        return true
    }

    fun publishStreamDetails() {
        inputs.onStreamDetailsUpdate?.invoke(
            extractStreamDetails(exoPlayer, frameRateMonitor, bandwidthMeter)
        )
    }

    fun publishTrackOptions(tracks: androidx.media3.common.Tracks = exoPlayer.currentTracks) {
        inputs.onAvailableQualityOptionsChanged?.invoke(extractVideoTrackOptions(exoPlayer, tracks))
        inputs.onAvailableAudioTracksChanged?.invoke(extractAudioTrackOptions(tracks))
        inputs.onAvailableSubtitleTracksChanged?.invoke(extractSubtitleTrackOptions(tracks))
    }

    fun reconnectIptv(
        failedRequest: PlaybackSourceRequest,
        reason: String,
        delayMs: Long = LivePlaybackRecoveryPolicy.backoffDelayMs(inputs.iptvBudget.attempts + 1),
        statusMsg: String? = null,
        maxAttempts: Int = IptvReconnectPolicy.MAX_RECONNECTS,
    ): Boolean {
        if (!inputs.isIptvPlayback) return false
        if (failedRequest != inputs.playbackRequest || state.latestIsPausedByApp || state.latestIsResolving ||
            !inputs.playbackAllowed()
        ) return true
        if (state.iptvReconnectPending) return true
        val budget = inputs.iptvBudget
        if (!budget.acquire()) return false

        state.retryJob?.cancel()
        state.diagnosisJob?.cancel()
        state.iptvReconnectPending = true
        frameRateMonitor.stop()
        state.activePlaybackRequest = null
        state.activeMediaId = null
        state.hasRenderedFirstFrame = false
        state.startupStutterCount = 0
        state.midStreamStutterTimestamps.clear()
        state.errorMessage = null
        state.recoveryStatusMessage = statusMsg
        state.isBuffering = true
        stopPlayback()
        android.util.Log.i("VideoPlayer", "IPTV yeniden bağlantı ${budget.attempts}/$maxAttempts (${delayMs}ms): $reason")
        state.retryJob = coroutineScope.launch {
            if (delayMs > 0L) delay(delayMs)
            snapshotFlow { !state.latestIsPausedByApp && !state.latestIsResolving }.first { it }
            if (failedRequest == inputs.playbackRequest && budget === inputs.iptvBudget && inputs.playbackAllowed()) {
                state.reconnectPlayWhenReady = exoPlayer.playWhenReady
                state.retryTrigger++
            }
        }
        return true
    }

    fun refreshDynamicLiveStream(
        failedChannel: Channel,
        failedRequest: PlaybackSourceRequest,
        statusMsg: String,
        failureMessage: String,
    ): Boolean {
        val dynamicStreamRefresh = inputs.onDynamicStreamRefresh ?: return false
        android.util.Log.w(
            "VideoPlayer",
            "$statusMsg: ${NetworkLogSanitizer.toSafeHostOnly(failedRequest.url)}",
        )
        state.retryJob?.cancel()
        state.diagnosisJob?.cancel()
        frameRateMonitor.stop()
        state.activePlaybackRequest = null
        state.activeMediaId = null
        state.hasRenderedFirstFrame = false
        state.startupStutterCount = 0
        state.midStreamStutterTimestamps.clear()
        state.isBuffering = true
        state.errorMessage = null
        state.recoveryStatusMessage = statusMsg
        stopPlayback()
        dynamicStreamRefresh.invoke(failedChannel) { succeeded ->
            if (!succeeded &&
                state.activePlaybackRequest == null &&
                inputs.playbackRequest == failedRequest
            ) {
                state.isBuffering = false
                state.recoveryStatusMessage = null
                state.errorMessage = failureMessage
            }
        }
        return true
    }

    private fun launchErrorDiagnosis(httpStatusCode: Int?, fallbackMessage: String) {
        val diagnose = inputs.onDiagnosePlaybackError ?: return
        val failedChannelId = inputs.channel?.id
        state.diagnosisJob?.cancel()
        state.diagnosisJob = coroutineScope.launch {
            val diagnosed = runCatching { diagnose(httpStatusCode, fallbackMessage) }.getOrNull()
            if (!diagnosed.isNullOrBlank() &&
                state.errorMessage != null &&
                inputs.channel?.id == failedChannelId
            ) {
                state.errorMessage = diagnosed
            }
        }
    }

    private fun stopWithError(message: String, httpStatusCode: Int? = null) {
        state.retryJob?.cancel()
        state.diagnosisJob?.cancel()
        frameRateMonitor.stop()
        state.activePlaybackRequest = null
        state.activeMediaId = null
        state.iptvReconnectPending = false
        state.hasRenderedFirstFrame = false
        state.startupStutterCount = 0
        state.midStreamStutterTimestamps.clear()
        state.isBuffering = false
        state.recoveryStatusMessage = null
        stopPlayback()
        state.errorMessage = message
        launchErrorDiagnosis(httpStatusCode, message)
    }

    fun executeLiveRecovery(
        trigger: LiveRecoveryTrigger,
        failedRequest: PlaybackSourceRequest,
        renderedBeforeTrigger: Boolean = state.hasRenderedFirstFrame,
        canReconnectIptv: Boolean = true,
        canRefreshDynamicStream: Boolean = inputs.onDynamicStreamRefresh != null && inputs.channel != null &&
            DynamicStreamRetryPolicy.shouldRefreshOnStall(inputs.channel, failedRequest.url),
        canRetryPluginError: Boolean = false,
        canRecoverLiveWindow: Boolean = state.autoRetryCount < PlaybackRetryPolicy.MAX_LIVE_RECOVERY_COUNT,
        terminalErrorMessage: String = LivePlaybackRecoveryPolicy.defaultErrorMessage(trigger),
        httpStatusCode: Int? = null,
    ): Boolean {
        val failedChannel = inputs.channel
        val isIptv = inputs.isIptvPlayback
        val canFallback = canAutoFallbackFor(failedChannel)
        val attemptsUsed = when {
            isIptv -> inputs.iptvBudget.attempts
            trigger == LiveRecoveryTrigger.STREAM_ENDED ||
                trigger == LiveRecoveryTrigger.BEHIND_LIVE_WINDOW ||
                trigger == LiveRecoveryTrigger.PLAYER_ERROR -> state.autoRetryCount
            else -> inputs.pluginSoftBudget.attempts
        }

        val decision = LivePlaybackRecoveryPolicy.decide(
            trigger = trigger,
            isIptvLive = isIptv,
            hasRenderedFirstFrame = renderedBeforeTrigger,
            canReconnectCurrent = canReconnectIptv,
            reconnectAttemptsUsed = attemptsUsed,
            hasAlternativeSources = canFallback,
            canRefreshDynamicStream = canRefreshDynamicStream,
            canRetryPluginError = canRetryPluginError,
            canRecoverLiveWindow = canRecoverLiveWindow,
            terminalErrorMessage = terminalErrorMessage,
        )

        when (decision) {
            is LiveRecoveryDecision.ReconnectCurrent -> {
                if (isIptv) {
                    if (reconnectIptv(failedRequest, trigger.name, decision.delayMs, decision.statusMessage, decision.maxAttempts)) {
                        return true
                    }
                    if (tryAutoFallback(failedChannel, "IPTV yeniden bağlantı tükendi (${trigger.name})")) {
                        return true
                    }
                    stopWithError(terminalErrorMessage, httpStatusCode)
                    return false
                }

                if (decision.liveEdgeOnly) {
                    state.autoRetryCount++
                    state.isBuffering = true
                    state.errorMessage = null
                    state.recoveryStatusMessage = decision.statusMessage
                    state.retryJob?.cancel()
                    state.retryJob = coroutineScope.launch {
                        if (decision.delayMs > 0L) delay(decision.delayMs)
                        if (failedRequest == inputs.playbackRequest && inputs.playbackAllowed()) {
                            exoPlayer.seekToDefaultPosition()
                            exoPlayer.prepare()
                            exoPlayer.play()
                        }
                    }
                    return true
                }

                if (trigger == LiveRecoveryTrigger.PLAYER_ERROR) {
                    state.autoRetryCount++
                    state.isBuffering = true
                    state.errorMessage = null
                    state.recoveryStatusMessage = decision.statusMessage
                    state.retryJob?.cancel()
                    state.retryJob = coroutineScope.launch {
                        if (decision.delayMs > 0L) delay(decision.delayMs)
                        if (failedRequest == inputs.playbackRequest && inputs.playbackAllowed()) {
                            exoPlayer.prepare()
                            exoPlayer.play()
                        }
                    }
                    return true
                }

                // Eklenti canlı yayın ortası donması: kilitli decoder/soketi sıfırlayıp aynı kaynağa temiz bağlan.
                val softBudget = inputs.pluginSoftBudget
                if (softBudget.acquire()) {
                    state.retryJob?.cancel()
                    frameRateMonitor.stop()
                    state.activePlaybackRequest = null
                    state.activeMediaId = null
                    state.hasRenderedFirstFrame = false
                    state.startupStutterCount = 0
                    state.midStreamStutterTimestamps.clear()
                    state.isBuffering = true
                    state.errorMessage = null
                    state.recoveryStatusMessage = decision.statusMessage
                    stopPlayback()
                    android.util.Log.i("VideoPlayer", "Eklenti canlı yayın yumuşak kurtarma (${decision.delayMs}ms): ${trigger.name}")
                    state.retryJob = coroutineScope.launch {
                        if (decision.delayMs > 0L) delay(decision.delayMs)
                        snapshotFlow { !state.latestIsPausedByApp && !state.latestIsResolving }.first { it }
                        if (failedRequest == inputs.playbackRequest && softBudget === inputs.pluginSoftBudget && inputs.playbackAllowed()) {
                            state.reconnectPlayWhenReady = exoPlayer.playWhenReady
                            state.retryTrigger++
                        }
                    }
                    return true
                }

                if (canFallback && tryAutoFallback(failedChannel, "${trigger.name} (${NetworkLogSanitizer.toSafeHostOnly(failedRequest.url)})")) {
                    return true
                }
                if (canRefreshDynamicStream && failedChannel != null &&
                    refreshDynamicLiveStream(
                        failedChannel,
                        failedRequest,
                        AppStrings.get(R.string.player_status_refreshing_connection),
                        terminalErrorMessage,
                    )
                ) {
                    return true
                }
                stopWithError(terminalErrorMessage)
                return false
            }

            is LiveRecoveryDecision.FallbackNextSource -> {
                state.recoveryStatusMessage = decision.statusMessage
                if (tryAutoFallback(failedChannel, "${trigger.name} (${NetworkLogSanitizer.toSafeHostOnly(failedRequest.url)})")) {
                    return true
                }
                if (isIptv && trigger == LiveRecoveryTrigger.MID_STREAM_STUTTER && canReconnectIptv) {
                    val nextAttempt = inputs.iptvBudget.attempts + 1
                    val msg = LivePlaybackRecoveryPolicy.reconnectStatusMessage(
                        trigger = trigger,
                        attempt = nextAttempt,
                        maxAttempts = LivePlaybackRecoveryPolicy.IPTV_MAX_RECONNECTS,
                    )
                    if (reconnectIptv(failedRequest, trigger.name, LivePlaybackRecoveryPolicy.backoffDelayMs(nextAttempt), msg)) {
                        return true
                    }
                }
                if (canRefreshDynamicStream && failedChannel != null &&
                    refreshDynamicLiveStream(
                        failedChannel,
                        failedRequest,
                        AppStrings.get(R.string.player_status_refreshing_connection),
                        terminalErrorMessage,
                    )
                ) {
                    return true
                }
                stopWithError(terminalErrorMessage)
                return false
            }

            is LiveRecoveryDecision.RefreshDynamicStream -> {
                if (failedChannel != null &&
                    refreshDynamicLiveStream(failedChannel, failedRequest, decision.statusMessage, terminalErrorMessage)
                ) {
                    return true
                }
                stopWithError(terminalErrorMessage)
                return false
            }

            is LiveRecoveryDecision.Fail -> {
                stopWithError(decision.errorMessage, httpStatusCode)
                return false
            }
        }
    }

    fun handleNonIptvStall(failedRequest: PlaybackSourceRequest, reason: String) {
        val failedChannel = inputs.channel
        if (tryAutoFallback(failedChannel, "$reason (${NetworkLogSanitizer.toSafeHostOnly(failedRequest.url)})")) {
            return
        }

        val dynamicStreamRefresh = inputs.onDynamicStreamRefresh
        if (dynamicStreamRefresh != null && failedChannel != null &&
            DynamicStreamRetryPolicy.shouldRefreshOnStall(failedChannel, failedRequest.url)
        ) {
            android.util.Log.w(
                "VideoPlayer",
                "$reason, dinamik sağlayıcı bağlantısı yenileniyor: ${NetworkLogSanitizer.toSafeHostOnly(failedRequest.url)}",
            )
            state.retryJob?.cancel()
            state.activePlaybackRequest = null
            state.activeMediaId = null
            state.hasRenderedFirstFrame = false
            state.startupStutterCount = 0
            state.midStreamStutterTimestamps.clear()
            state.isBuffering = true
            state.errorMessage = null
            stopPlayback()
            dynamicStreamRefresh.invoke(failedChannel) { succeeded ->
                if (!succeeded &&
                    state.activePlaybackRequest == null &&
                    inputs.playbackRequest == failedRequest
                ) {
                    state.isBuffering = false
                    state.errorMessage = AppStrings.get(R.string.player_error_source_not_responding)
                }
            }
            return
        }

        val vodBudget = inputs.vodSoftBudget
        if (inputs.isVodRequest && state.hasRenderedFirstFrame && vodBudget.acquire()) {
            val resumePosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            android.util.Log.i(
                "VideoPlayer",
                "$reason, tek kaynaklı film/dizi kaldığı yerden (${resumePosMs}ms) yeniden bağlanıyor: ${NetworkLogSanitizer.toSafeHostOnly(failedRequest.url)}",
            )
            state.retryJob?.cancel()
            frameRateMonitor.stop()
            state.activePlaybackRequest = null
            state.activeMediaId = null
            state.hasRenderedFirstFrame = false
            state.startupStutterCount = 0
            state.midStreamStutterTimestamps.clear()
            state.pendingReconnectPositionMs = resumePosMs
            state.isBuffering = true
            state.errorMessage = null
            state.recoveryStatusMessage = AppStrings.get(R.string.player_status_reconnecting)
            stopPlayback()
            state.retryJob = coroutineScope.launch {
                delay(600L)
                snapshotFlow { !state.latestIsPausedByApp && !state.latestIsResolving }.first { it }
                if (failedRequest == inputs.playbackRequest && vodBudget === inputs.vodSoftBudget && inputs.playbackAllowed()) {
                    state.reconnectPlayWhenReady = exoPlayer.playWhenReady
                    state.retryTrigger++
                }
            }
            return
        }

        android.util.Log.w(
            "VideoPlayer",
            "$reason, yayın durduruldu: ${NetworkLogSanitizer.toSafeHostOnly(failedRequest.url)}",
        )
        state.retryJob?.cancel()
        frameRateMonitor.stop()
        state.activePlaybackRequest = null
        state.activeMediaId = null
        state.hasRenderedFirstFrame = false
        state.startupStutterCount = 0
        state.midStreamStutterTimestamps.clear()
        state.isBuffering = false
        stopPlayback()
        state.errorMessage = AppStrings.get(R.string.player_error_source_not_responding)
    }

    fun handlePlayerError(error: PlaybackException) {
        val failedRequest = state.activePlaybackRequest
        val failedMediaId = state.activeMediaId
        if (failedRequest == null ||
            failedRequest != inputs.playbackRequest ||
            failedMediaId == null ||
            exoPlayer.currentMediaItem?.mediaId != failedMediaId
        ) return

        state.isBuffering = false
        val renderedBeforeError = state.hasRenderedFirstFrame
        state.hasRenderedFirstFrame = false

        var currentCause: Throwable? = error
        while (currentCause != null) {
            if (currentCause is HttpDataSource.InvalidResponseCodeException) {
                val safeErrorMsg = NetworkLogSanitizer.formatHttpError(
                    responseCode = currentCause.responseCode,
                    rawUrl = currentCause.dataSpec.uri.toString(),
                )
                android.util.Log.e("VideoPlayer", safeErrorMsg)
                break
            }
            currentCause = currentCause.cause
        }

        if (MediaSourceResolver.shouldTryHlsFallback(
                url = failedRequest.url,
                currentKind = failedRequest.sourceKind,
                fallbackAlreadyAttempted = state.hlsFallbackAttemptedUrl == failedRequest.url,
                inputFormatUnrecognized = error.hasUnrecognizedInputFormatCause(),
            )
        ) {
            state.retryJob?.cancel()
            state.activePlaybackRequest = null
            state.activeMediaId = null
            state.hlsFallbackAttemptedUrl = failedRequest.url
            state.isBuffering = true
            state.errorMessage = null
            return
        }

        val httpStatusCode = PlaybackRetryPolicy.extractHttpStatusCode(error)
        val failedChannel = inputs.channel
        val dynamicStreamRefresh = inputs.onDynamicStreamRefresh
        val terminalCause = formatPlaybackErrorMessage(error, isIptv = inputs.isIptvPlayback)

        if (PlaybackRetryPolicy.isLiveChannel(failedChannel)) {
            val isBehindLive = PlaybackRetryPolicy.isBehindLiveWindow(error)
            val canRefresh = dynamicStreamRefresh != null && failedChannel != null &&
                DynamicStreamRetryPolicy.shouldRefresh(failedChannel, failedRequest.url, httpStatusCode, error.errorCode)
            executeLiveRecovery(
                trigger = if (isBehindLive) LiveRecoveryTrigger.BEHIND_LIVE_WINDOW else LiveRecoveryTrigger.PLAYER_ERROR,
                failedRequest = failedRequest,
                renderedBeforeTrigger = renderedBeforeError,
                canReconnectIptv = IptvReconnectPolicy.canReconnect(error),
                canRefreshDynamicStream = canRefresh,
                canRetryPluginError = PlaybackRetryPolicy.shouldRetry(error, state.autoRetryCount),
                canRecoverLiveWindow = state.autoRetryCount < PlaybackRetryPolicy.MAX_LIVE_RECOVERY_COUNT,
                terminalErrorMessage = terminalCause,
                httpStatusCode = httpStatusCode,
            )
            return
        }

        val isBehindLive = PlaybackRetryPolicy.isBehindLiveWindow(error)
        val canRecoverLive = state.autoRetryCount < PlaybackRetryPolicy.MAX_LIVE_RECOVERY_COUNT
        val canRetry = PlaybackRetryPolicy.shouldRetry(error, state.autoRetryCount)
        val canFallback = canAutoFallbackFor(failedChannel)
        var action = DynamicStreamRetryPolicy.decidePluginFailureAction(
            channel = failedChannel,
            failedUrl = failedRequest.url,
            httpStatusCode = httpStatusCode,
            playbackErrorCode = error.errorCode,
            hasRenderedFirstFrame = renderedBeforeError,
            hasAlternativeSources = canFallback,
            isBehindLiveWindow = isBehindLive,
            canRecoverLiveWindow = canRecoverLive,
            canRetryCurrentSource = canRetry,
        )

        if (action == PluginFailureAction.FALLBACK_NEXT_SOURCE) {
            if (tryAutoFallback(failedChannel, "Akış hatası (${error.errorCode})")) {
                return
            }
            action = DynamicStreamRetryPolicy.decidePluginFailureAction(
                channel = failedChannel,
                failedUrl = failedRequest.url,
                httpStatusCode = httpStatusCode,
                playbackErrorCode = error.errorCode,
                hasRenderedFirstFrame = renderedBeforeError,
                hasAlternativeSources = false,
                isBehindLiveWindow = false,
                canRecoverLiveWindow = false,
                canRetryCurrentSource = false,
            )
        }

        when (action) {
            PluginFailureAction.RECOVER_LIVE_WINDOW -> {
                state.autoRetryCount++
                state.isBuffering = true
                state.errorMessage = null
                state.retryJob?.cancel()
                state.retryJob = coroutineScope.launch {
                    exoPlayer.seekToDefaultPosition()
                    exoPlayer.prepare()
                    if (inputs.playbackAllowed()) exoPlayer.play()
                }
                return
            }
            PluginFailureAction.REFRESH_PROVIDER -> {
                if (dynamicStreamRefresh != null && failedChannel != null) {
                    android.util.Log.w(
                        "VideoPlayer",
                        "Dinamik sağlayıcı bağlantısı yenileniyor: " +
                            NetworkLogSanitizer.toSafeHostOnly(failedRequest.url),
                    )
                    state.retryJob?.cancel()
                    state.activePlaybackRequest = null
                    state.activeMediaId = null
                    state.isBuffering = true
                    state.errorMessage = null
                    dynamicStreamRefresh.invoke(failedChannel) { succeeded ->
                        if (!succeeded &&
                            state.activePlaybackRequest == null &&
                            inputs.playbackRequest == failedRequest
                        ) {
                            state.isBuffering = false
                            state.errorMessage = AppStrings.get(R.string.player_error_source_link_unavailable)
                        }
                    }
                    return
                }
            }
            PluginFailureAction.RETRY_CURRENT_SOURCE -> {
                state.autoRetryCount++
                state.isBuffering = true
                state.errorMessage = null
                state.retryJob?.cancel()
                state.retryJob = coroutineScope.launch {
                    delay(PlaybackRetryPolicy.AUTO_RETRY_DELAY_MS)
                    exoPlayer.prepare()
                    if (inputs.playbackAllowed()) exoPlayer.play()
                }
                return
            }
            PluginFailureAction.FALLBACK_NEXT_SOURCE,
            PluginFailureAction.FAIL -> Unit
        }

        state.recoveryStatusMessage = null
        state.errorMessage = terminalCause
        launchErrorDiagnosis(httpStatusCode, terminalCause)
    }

    fun buildMediaSource(
        context: Context,
        playbackRequest: PlaybackSourceRequest,
        mediaId: String,
        isLiveStream: Boolean,
        loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
    ): MediaSource = buildVideoPlayerMediaSource(
        context = context,
        bandwidthMeter = bandwidthMeter,
        playbackCallRegistry = playbackCallRegistry,
        playbackRequest = playbackRequest,
        mediaId = mediaId,
        isLiveStream = isLiveStream,
        loadErrorHandlingPolicy = loadErrorHandlingPolicy,
    )
}
