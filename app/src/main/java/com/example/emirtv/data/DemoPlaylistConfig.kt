package com.example.emirtv.data

import com.example.emirtv.BuildConfig

object DemoPlaylistConfig {
    const val NAME = BuildConfig.DEMO_PLAYLIST_NAME
    const val URL = BuildConfig.DEMO_PLAYLIST_URL

    val isEnabled: Boolean
        get() = URL.isNotBlank() && NAME.isNotBlank()

    internal val legacyUrls: List<String> = BuildConfig.DEMO_PLAYLIST_LEGACY_URLS
        .split('|')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}
