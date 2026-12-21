package com.example.emirtv.player.network

/** The player transport is selected explicitly by the resolved provider result. */
enum class PlaybackTransportMode {
    AUTO,
    IPV4_OKHTTP
}

internal fun selectPlaybackTransport(preferIpv4: Boolean): PlaybackTransportMode {
    return if (preferIpv4) PlaybackTransportMode.IPV4_OKHTTP else PlaybackTransportMode.AUTO
}
