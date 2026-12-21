package com.example.emirtv.player.network

/** One live-source startup window, shared by both transports and source recreation. */
internal class LiveTransportStartupBudget(private val clock: () -> Long) {
    companion object {
        const val AUTO_WINDOW_MS = 3_000L
        const val TOTAL_WINDOW_MS = 6_000L
    }

    private var startedAt: Long? = null
    private var elapsedBeforePause = 0L
    private var ipv4Attempted = false

    fun start() { if (startedAt == null) startedAt = clock() }

    fun pause() {
        elapsedBeforePause = elapsedMs()
        startedAt = null
    }

    private fun elapsedMs(): Long = elapsedBeforePause +
        (startedAt?.let { (clock() - it).coerceAtLeast(0L) } ?: 0L)

    fun remainingMs(): Long = (TOTAL_WINDOW_MS - elapsedMs()).coerceAtLeast(0L)

    fun tryIpv4(): Boolean {
        if (startedAt == null || ipv4Attempted || elapsedMs() < AUTO_WINDOW_MS || remainingMs() == 0L) return false
        ipv4Attempted = true
        return true
    }

    fun nextCheckMs(): Long {
        val nextBoundary = if (ipv4Attempted) TOTAL_WINDOW_MS else AUTO_WINDOW_MS
        return (nextBoundary - elapsedMs()).coerceIn(1L, 250L)
    }
}

internal fun isVodPlaybackRequest(category: String?, url: String): Boolean =
    category == "Filmler" || category == "Diziler" ||
        url.endsWith(".mp4", true) || url.endsWith(".mkv", true) ||
        com.example.emirtv.player.torrent.TorrentEngine.isTorrentUrl(url) ||
        url.contains(":42525") || (url.startsWith("http://127.0.0.1") && url.contains("/stream/"))

internal fun canFallbackLiveTransport(
    url: String,
    isVod: Boolean,
    isIptv: Boolean,
    initialMode: PlaybackTransportMode,
    hasInterceptor: Boolean,
): Boolean = !isVod && !isIptv && initialMode == PlaybackTransportMode.AUTO && !hasInterceptor &&
    (url.startsWith("http://", true) || url.startsWith("https://", true))
