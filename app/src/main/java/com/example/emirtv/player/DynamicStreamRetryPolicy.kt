package com.example.emirtv.player

import androidx.media3.common.PlaybackException
import com.example.emirtv.model.Channel

enum class PluginFailureAction {
    RECOVER_LIVE_WINDOW,
    FALLBACK_NEXT_SOURCE,
    REFRESH_PROVIDER,
    RETRY_CURRENT_SOURCE,
    FAIL,
}

/** Decides whether an expired provider URL may be resolved one more time. */
object DynamicStreamRetryPolicy {
    fun shouldRefresh(
        channel: Channel?,
        failedUrl: String,
        httpStatusCode: Int?,
        playbackErrorCode: Int
    ): Boolean {
        val currentChannel = channel ?: return false
        if (currentChannel.resolverUrl.isNullOrBlank()) return false
        if (currentChannel.streamUrl != failedUrl || currentChannel.resolverRetryCount >= 1) return false

        return httpStatusCode == 403 ||
            httpStatusCode == 404 ||
            playbackErrorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            playbackErrorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
    }

    /** Decides whether a stalled or repeatedly buffering resolved provider stream may refresh once. */
    fun shouldRefreshOnStall(channel: Channel?, stalledUrl: String): Boolean {
        val currentChannel = channel ?: return false
        if (currentChannel.resolverUrl.isNullOrBlank()) return false
        return currentChannel.streamUrl == stalledUrl && currentChannel.resolverRetryCount < 1
    }

    /**
     * Chooses recovery order for plugin playback errors:
     * - Keep live-window recovery on the current source when possible.
     * - If alternative sources exist and the current one failed before rendering
     *   (or cannot be retried), switch to the next source immediately instead of
     *   re-resolving the whole plugin or waiting through retries.
     * - Refresh the provider once only when no alternative source remains.
     */
    fun decidePluginFailureAction(
        channel: Channel?,
        failedUrl: String,
        httpStatusCode: Int?,
        playbackErrorCode: Int,
        hasRenderedFirstFrame: Boolean,
        hasAlternativeSources: Boolean,
        isBehindLiveWindow: Boolean,
        canRecoverLiveWindow: Boolean,
        canRetryCurrentSource: Boolean,
    ): PluginFailureAction {
        if (isBehindLiveWindow && canRecoverLiveWindow) {
            return PluginFailureAction.RECOVER_LIVE_WINDOW
        }
        if (hasAlternativeSources) {
            return if (!hasRenderedFirstFrame || !canRetryCurrentSource) {
                PluginFailureAction.FALLBACK_NEXT_SOURCE
            } else {
                PluginFailureAction.RETRY_CURRENT_SOURCE
            }
        }
        if (shouldRefresh(channel, failedUrl, httpStatusCode, playbackErrorCode)) {
            return PluginFailureAction.REFRESH_PROVIDER
        }
        if (canRetryCurrentSource) {
            return PluginFailureAction.RETRY_CURRENT_SOURCE
        }
        return PluginFailureAction.FAIL
    }
}
