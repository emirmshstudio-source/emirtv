package com.example.emirtv.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.emirtv.model.Playlist
import com.example.emirtv.model.PlaylistType

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val type: String, // "M3U" veya "XTREAM"
    val url: String? = null,
    val serverUrl: String? = null,
    val username: String? = null,
    val password: String? = null,
    val epgUrl: String? = null,
    val isActive: Boolean = false,
    val lastUpdated: Long = System.currentTimeMillis()
)

fun PlaylistEntity.toPlaylist(): Playlist {
    val playlistType = try {
        PlaylistType.valueOf(type.uppercase())
    } catch (_: Exception) {
        PlaylistType.M3U
    }

    return Playlist(
        id = id,
        name = name,
        type = playlistType,
        url = url,
        serverUrl = serverUrl,
        username = username,
        password = password,
        epgUrl = epgUrl,
        isActive = isActive,
        lastUpdated = lastUpdated
    )
}

fun Playlist.toEntity(): PlaylistEntity {
    return PlaylistEntity(
        id = id,
        name = name,
        type = type.name,
        url = url,
        serverUrl = serverUrl,
        username = username,
        password = password,
        epgUrl = epgUrl,
        isActive = isActive,
        lastUpdated = lastUpdated
    )
}
