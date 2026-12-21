package com.example.emirtv.player

import androidx.media3.common.PlaybackException
import com.example.emirtv.model.Channel

/** A fresh connection to the selected IPTV address, separate from extension mirrors. */
object IptvReconnectPolicy {
    const val MAX_RECONNECTS = 3
    const val RECONNECT_DELAY_MS = PlaybackRetryPolicy.AUTO_RETRY_DELAY_MS
    const val HEALTHY_PLAYBACK_RESET_MS = 60_000L

    /** True when an IPTV channel has switched onto a backup source provided by a live extension. */
    fun isPluginFallbackSource(channel: Channel?): Boolean {
        if (channel == null) return false
        val activeUrl = channel.streamUrl.trim()
        val selected = channel.sources.firstOrNull { src ->
            src.isSelected || (activeUrl.isNotBlank() && src.url.trim() == activeUrl)
        } ?: return false
        if (selected.cloudPlayback != null) return true
        val id = selected.id
        return id.startsWith("live_") && !id.startsWith("live_sib_")
    }

    fun isIptvLive(
        playlistType: String?,
        hasM3uCatalog: Boolean,
        isVod: Boolean,
        currentChannel: Channel? = null,
    ): Boolean {
        if (isVod || isPluginFallbackSource(currentChannel)) return false
        return playlistType.equals("M3U", true) || playlistType.equals("XTREAM", true) ||
            (playlistType == null && hasM3uCatalog)
    }

    /** Single-source IPTV streams should not tear down playback on brief rebuffering bursts. */
    fun shouldInterruptOnBriefMidStreamStutter(isIptvLive: Boolean): Boolean = !isIptvLive

    fun canReconnect(error: PlaybackException): Boolean {
        val status = PlaybackRetryPolicy.extractHttpStatusCode(error)
        if (status != null) return status in 400..599
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> true
            else -> false
        }
    }
}

/** Survives source recreation and short READY glitches; resets after sustained healthy playback. */
class IptvReconnectBudget(
    private val maxAttempts: Int = IptvReconnectPolicy.MAX_RECONNECTS,
) {
    var attempts = 0
        private set

    fun acquire(): Boolean {
        if (attempts >= maxAttempts) return false
        attempts++
        return true
    }

    fun resetAfterHealthyPlayback() {
        attempts = 0
    }
}
