package com.example.emirtv.ui.components

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.example.emirtv.player.IptvReconnectBudget
import com.example.emirtv.player.IptvReconnectPolicy
import com.example.emirtv.player.LivePlaybackRecoveryPolicy
import com.example.emirtv.player.LiveRecoveryTrigger
import com.example.emirtv.player.PlaybackStallDetector
import com.example.emirtv.player.PlaybackStallKind
import com.example.emirtv.player.network.LiveTransportStartupBudget
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(UnstableApi::class)
@Composable
internal fun VideoPlayerWatchdogs(
    controller: VideoPlayerController,
    playbackRequest: PlaybackSourceRequest,
    isVodRequest: Boolean,
    isIptvPlayback: Boolean,
    isResolving: Boolean,
    isPausedByApp: Boolean,
    canTryIpv4: Boolean,
    transportBudget: LiveTransportStartupBudget,
    iptvReconnectBudget: IptvReconnectBudget,
    pluginSoftReconnectBudget: IptvReconnectBudget,
    vodSoftReconnectBudget: IptvReconnectBudget,
    onEnableIpv4Fallback: () -> Unit,
) {
    VideoPlayerStartupWatchdogEffect(
        controller = controller,
        playbackRequest = playbackRequest,
        isVodRequest = isVodRequest,
        isIptvPlayback = isIptvPlayback,
        isResolving = isResolving,
        isPausedByApp = isPausedByApp,
        canTryIpv4 = canTryIpv4,
        transportBudget = transportBudget,
        onEnableIpv4Fallback = onEnableIpv4Fallback,
    )
    VideoPlayerMidStreamWatchdogEffect(
        controller = controller,
        playbackRequest = playbackRequest,
        isVodRequest = isVodRequest,
        isIptvPlayback = isIptvPlayback,
        isResolving = isResolving,
        isPausedByApp = isPausedByApp,
    )
    VideoPlayerSilentFreezeWatchdogEffect(
        controller = controller,
        playbackRequest = playbackRequest,
        isVodRequest = isVodRequest,
        isIptvPlayback = isIptvPlayback,
        isResolving = isResolving,
        isPausedByApp = isPausedByApp,
    )
    VideoPlayerHealthyBudgetResetEffect(
        controller = controller,
        isVodRequest = isVodRequest,
        isResolving = isResolving,
        isPausedByApp = isPausedByApp,
        iptvReconnectBudget = iptvReconnectBudget,
        pluginSoftReconnectBudget = pluginSoftReconnectBudget,
        vodSoftReconnectBudget = vodSoftReconnectBudget,
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerStartupWatchdogEffect(
    controller: VideoPlayerController,
    playbackRequest: PlaybackSourceRequest,
    isVodRequest: Boolean,
    isIptvPlayback: Boolean,
    isResolving: Boolean,
    isPausedByApp: Boolean,
    canTryIpv4: Boolean,
    transportBudget: LiveTransportStartupBudget,
    onEnableIpv4Fallback: () -> Unit,
) {
    val state = controller.state
    val startupTimeoutMs = if (isVodRequest) 12_000L else LivePlaybackRecoveryPolicy.LIVE_STARTUP_TIMEOUT_MS
    val maxStartupStutters = if (isVodRequest) 4 else 3

    LaunchedEffect(
        state.mediaSourceGeneration,
        playbackRequest,
        isResolving,
        isPausedByApp,
        state.startupStutterCount,
        isIptvPlayback,
        state.iptvReconnectPending,
        transportBudget,
    ) {
        if (!isResolving && !isPausedByApp && !state.iptvReconnectPending && playbackRequest.url.isNotBlank()) {
            if (canTryIpv4) transportBudget.start()
            if (state.startupStutterCount >= maxStartupStutters && !state.hasRenderedFirstFrame && state.errorMessage == null) {
                if (!isVodRequest) {
                    controller.executeLiveRecovery(
                        trigger = LiveRecoveryTrigger.STARTUP_STUTTER,
                        failedRequest = playbackRequest,
                        renderedBeforeTrigger = false,
                    )
                } else {
                    controller.handleNonIptvStall(playbackRequest, "İlk açılışta sık kekeleme ($maxStartupStutters takılma)")
                }
                return@LaunchedEffect
            }

            var elapsedMs = 0L
            while (!state.hasRenderedFirstFrame &&
                (if (canTryIpv4) transportBudget.remainingMs() > 0L else elapsedMs < startupTimeoutMs) &&
                state.errorMessage == null && state.startupStutterCount < maxStartupStutters
            ) {
                if (canTryIpv4 && transportBudget.tryIpv4()) {
                    if (!controller.isCurrentPlayback() || !controller.inputs.playbackAllowed()) return@LaunchedEffect
                    state.retryJob?.cancel()
                    state.activePlaybackRequest = null
                    state.activeMediaId = null
                    controller.stopPlayback()
                    onEnableIpv4Fallback()
                    state.isBuffering = true
                    android.util.Log.i("VideoPlayer", "Canlı yayın IPv4/OkHttp ile deneniyor; kalan açılış süresi: ${transportBudget.remainingMs()} ms")
                    return@LaunchedEffect
                }
                delay(if (canTryIpv4) transportBudget.nextCheckMs() else 250L)
                elapsedMs += 250L
            }

            if (!state.hasRenderedFirstFrame && state.errorMessage == null && !isResolving && !isPausedByApp) {
                if (!isVodRequest) {
                    controller.executeLiveRecovery(
                        trigger = LiveRecoveryTrigger.STARTUP_TIMEOUT,
                        failedRequest = playbackRequest,
                        renderedBeforeTrigger = false,
                    )
                } else {
                    controller.handleNonIptvStall(playbackRequest, "Akış zaman aşımı (${startupTimeoutMs / 1000}s ilk kare gelmedi)")
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerMidStreamWatchdogEffect(
    controller: VideoPlayerController,
    playbackRequest: PlaybackSourceRequest,
    isVodRequest: Boolean,
    isIptvPlayback: Boolean,
    isResolving: Boolean,
    isPausedByApp: Boolean,
) {
    val state = controller.state
    val midStreamStutterThreshold = if (isVodRequest) 4 else 3
    val midStreamFreezeTimeoutMs = if (isVodRequest) 12_000L else LivePlaybackRecoveryPolicy.LIVE_BUFFERING_FREEZE_TIMEOUT_MS

    LaunchedEffect(
        state.isBuffering,
        state.hasRenderedFirstFrame,
        isResolving,
        isPausedByApp,
        state.errorMessage,
        playbackRequest.url,
        state.midStreamStutterTimestamps.size,
        isIptvPlayback,
        state.iptvReconnectPending,
        state.isPlayWhenReady,
    ) {
        if (state.hasRenderedFirstFrame && !isResolving && !isPausedByApp && !state.iptvReconnectPending &&
            state.errorMessage == null && playbackRequest.url.isNotBlank() && state.isPlayWhenReady
        ) {
            if (isIptvPlayback && !state.isBuffering) return@LaunchedEffect
            val now = System.currentTimeMillis()
            val retentionWindowMs = if (!isVodRequest) {
                LivePlaybackRecoveryPolicy.CHRONIC_STUTTER_WINDOW_MS
            } else {
                10_000L
            }
            state.midStreamStutterTimestamps.removeAll { now - it > retentionWindowMs }

            val shouldRecoverStutter = if (!isVodRequest) {
                LivePlaybackRecoveryPolicy.shouldTriggerMidStreamStutter(
                    timestamps = state.midStreamStutterTimestamps,
                    nowMs = now,
                    isIptvLive = isIptvPlayback,
                )
            } else {
                IptvReconnectPolicy.shouldInterruptOnBriefMidStreamStutter(isIptvPlayback) &&
                    state.midStreamStutterTimestamps.size >= midStreamStutterThreshold
            }
            if (shouldRecoverStutter) {
                state.midStreamStutterTimestamps.clear()
                if (!isVodRequest) {
                    controller.executeLiveRecovery(
                        trigger = LiveRecoveryTrigger.MID_STREAM_STUTTER,
                        failedRequest = playbackRequest,
                        renderedBeforeTrigger = true,
                    )
                } else {
                    controller.handleNonIptvStall(
                        playbackRequest,
                        "Yayın ortası sık kekeleme (10s içinde $midStreamStutterThreshold takılma)",
                    )
                }
                return@LaunchedEffect
            }

            if (state.isBuffering) {
                delay(midStreamFreezeTimeoutMs)
                if (state.hasRenderedFirstFrame && state.isBuffering && !isResolving && !isPausedByApp && state.errorMessage == null) {
                    if (!isVodRequest) {
                        controller.executeLiveRecovery(
                            trigger = LiveRecoveryTrigger.BUFFERING_FREEZE,
                            failedRequest = playbackRequest,
                            renderedBeforeTrigger = true,
                        )
                    } else {
                        controller.handleNonIptvStall(
                            playbackRequest,
                            "Yayın ortası akış zaman aşımı (${midStreamFreezeTimeoutMs / 1000}s donma)",
                        )
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerSilentFreezeWatchdogEffect(
    controller: VideoPlayerController,
    playbackRequest: PlaybackSourceRequest,
    isVodRequest: Boolean,
    isIptvPlayback: Boolean,
    isResolving: Boolean,
    isPausedByApp: Boolean,
) {
    val state = controller.state
    val exoPlayer = controller.exoPlayer
    val silentFreezeTimeoutMs = if (isVodRequest) {
        PlaybackStallDetector.VOD_SILENT_FREEZE_MS
    } else {
        PlaybackStallDetector.LIVE_SILENT_FREEZE_MS
    }

    LaunchedEffect(
        state.hasRenderedFirstFrame,
        state.isBuffering,
        isResolving,
        isPausedByApp,
        state.errorMessage,
        playbackRequest,
        isIptvPlayback,
        state.iptvReconnectPending,
        silentFreezeTimeoutMs,
    ) {
        if (state.hasRenderedFirstFrame && !state.isBuffering && !isResolving && !isPausedByApp &&
            !state.iptvReconnectPending && state.errorMessage == null && playbackRequest.url.isNotBlank()
        ) {
            val detector = PlaybackStallDetector(thresholdMs = silentFreezeTimeoutMs)
            while (isActive) {
                delay(PlaybackStallDetector.CHECK_INTERVAL_MS)
                val recentlySeeked = System.currentTimeMillis() - state.lastUserSeekTimestamp <= PlaybackStallDetector.SEEK_GRACE_MS
                if (!controller.isCurrentPlayback() || !exoPlayer.isPlaying || !exoPlayer.playWhenReady ||
                    exoPlayer.playbackState != Player.STATE_READY || recentlySeeked
                ) {
                    detector.reset()
                    continue
                }
                val videoFrames = exoPlayer.videoDecoderCounters?.let {
                    it.ensureUpdated()
                    it.renderedOutputBufferCount
                }
                val audioFrames = exoPlayer.audioDecoderCounters?.let {
                    it.ensureUpdated()
                    it.renderedOutputBufferCount
                }
                val hasVideoTrack = exoPlayer.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
                val stallKind = detector.detect(
                    nowMs = SystemClock.elapsedRealtime(),
                    positionMs = exoPlayer.currentPosition,
                    renderedVideoFrames = videoFrames,
                    renderedAudioFrames = audioFrames,
                    hasVideoTrack = hasVideoTrack,
                )
                if (stallKind != PlaybackStallKind.NONE) {
                    if (!isVodRequest) {
                        val trigger = if (stallKind == PlaybackStallKind.VIDEO_ONLY_FREEZE) {
                            LiveRecoveryTrigger.VIDEO_ONLY_FREEZE
                        } else {
                            LiveRecoveryTrigger.SILENT_FREEZE
                        }
                        controller.executeLiveRecovery(
                            trigger = trigger,
                            failedRequest = playbackRequest,
                            renderedBeforeTrigger = true,
                        )
                    } else {
                        val reason = if (stallKind == PlaybackStallKind.VIDEO_ONLY_FREEZE) {
                            "Yayın ortası görüntü donması (${silentFreezeTimeoutMs / 1000}s video karesi ilerlemedi)"
                        } else {
                            "Yayın ortası sessiz donma (${silentFreezeTimeoutMs / 1000}s kare/süre ilerlemedi)"
                        }
                        controller.handleNonIptvStall(playbackRequest, reason)
                    }
                    break
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerHealthyBudgetResetEffect(
    controller: VideoPlayerController,
    isVodRequest: Boolean,
    isResolving: Boolean,
    isPausedByApp: Boolean,
    iptvReconnectBudget: IptvReconnectBudget,
    pluginSoftReconnectBudget: IptvReconnectBudget,
    vodSoftReconnectBudget: IptvReconnectBudget,
) {
    val state = controller.state
    val exoPlayer = controller.exoPlayer

    LaunchedEffect(
        isVodRequest,
        iptvReconnectBudget,
        pluginSoftReconnectBudget,
        vodSoftReconnectBudget,
        state.hasRenderedFirstFrame,
        state.isBuffering,
        isPausedByApp,
        isResolving,
        state.iptvReconnectPending,
        state.errorMessage,
    ) {
        val hasUsedAttempts = iptvReconnectBudget.attempts > 0 ||
            pluginSoftReconnectBudget.attempts > 0 ||
            vodSoftReconnectBudget.attempts > 0
        if (state.hasRenderedFirstFrame && !state.isBuffering && !isPausedByApp &&
            !isResolving && !state.iptvReconnectPending && state.errorMessage == null && hasUsedAttempts
        ) {
            delay(LivePlaybackRecoveryPolicy.HEALTHY_PLAYBACK_RESET_MS)
            if (controller.isCurrentPlayback() && state.hasRenderedFirstFrame && !state.isBuffering && !isPausedByApp &&
                !isResolving && !state.iptvReconnectPending && state.errorMessage == null && exoPlayer.isPlaying
            ) {
                iptvReconnectBudget.resetAfterHealthyPlayback()
                pluginSoftReconnectBudget.resetAfterHealthyPlayback()
                vodSoftReconnectBudget.resetAfterHealthyPlayback()
                android.util.Log.i("VideoPlayer", "Yayın kesintisiz aktı, yeniden bağlantı hakları sıfırlandı.")
            }
        }
    }
}
