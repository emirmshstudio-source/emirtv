package com.example.emirtv.player

import java.net.URI

internal enum class MediaSourceKind {
    AUTO,
    HLS,
    DASH
}

internal object MediaSourceResolver {

    fun initialKind(url: String): MediaSourceKind {
        val lower = url.lowercase()
        if (lower.endsWith("#m3u8") || lower.endsWith("#hls") || lower.contains(".m3u8")) {
            return MediaSourceKind.HLS
        }
        if (lower.endsWith("#mpd") || lower.endsWith("#dash") || lower.contains(".mpd")) {
            return MediaSourceKind.DASH
        }

        val path = parseHttpPath(url) ?: return MediaSourceKind.AUTO
        val cleanPath = path.trimEnd('/')
        return when {
            cleanPath.endsWith(".m3u8", ignoreCase = true) -> MediaSourceKind.HLS
            cleanPath.endsWith(".mpd", ignoreCase = true) -> MediaSourceKind.DASH
            else -> MediaSourceKind.AUTO
        }
    }

    fun shouldTryHlsFallback(
        url: String,
        currentKind: MediaSourceKind,
        fallbackAlreadyAttempted: Boolean,
        inputFormatUnrecognized: Boolean
    ): Boolean {
        return currentKind == MediaSourceKind.AUTO &&
            !fallbackAlreadyAttempted &&
            inputFormatUnrecognized &&
            hasExtensionlessHttpPath(url)
    }

    private fun hasExtensionlessHttpPath(url: String): Boolean {
        val path = parseHttpPath(url)?.trimEnd('/') ?: return false
        val lastSegment = path.substringAfterLast('/')
        return lastSegment.isNotEmpty() && '.' !in lastSegment
    }

    private fun parseHttpPath(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        return uri.path?.takeIf { it.isNotEmpty() }
    }
}
