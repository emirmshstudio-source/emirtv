package com.example.emirtv.model

enum class PlaylistType {
    M3U,
    XTREAM,
    PLUGIN
}

data class Playlist(
    val id: String,
    val name: String,
    val type: PlaylistType,
    val url: String? = null,
    val serverUrl: String? = null,
    val username: String? = null,
    val password: String? = null,
    val epgUrl: String? = null,
    val isActive: Boolean = false,
    val lastUpdated: Long = System.currentTimeMillis()
)

data class XtreamAccountInfo(
    val status: String,
    val expDate: Long? = null,
    val activeConnections: Int = 0,
    val maxConnections: Int = 1,
    val serverTime: Long? = null,
    val isAuthorized: Boolean = status.equals("Active", ignoreCase = true)
)

data class PlaylistSyncState(
    val title: String,
    val detail: String? = null
)
