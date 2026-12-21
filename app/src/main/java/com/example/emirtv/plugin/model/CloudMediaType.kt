package com.example.emirtv.plugin.model

/** Content classification is independent of the movie/episode/live playback path. */
enum class CloudMediaType {
    MOVIE, SERIES, ANIME, CARTOON, ASIAN_DRAMA, DOCUMENTARY, LIVE, TORRENT, OTHER;

    companion object {
        fun fromKind(kind: CloudMediaKind): CloudMediaType = when (kind) {
            CloudMediaKind.MOVIE -> MOVIE
            CloudMediaKind.SERIES -> SERIES
            CloudMediaKind.LIVE -> LIVE
        }
    }
}
