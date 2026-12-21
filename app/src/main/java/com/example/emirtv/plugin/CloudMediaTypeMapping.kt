package com.example.emirtv.plugin

import com.example.emirtv.plugin.model.CloudMediaType
import com.lagradost.cloudstream3.TvType

internal fun TvType.toMediaType(): CloudMediaType = when (this) {
    TvType.Movie -> CloudMediaType.MOVIE
    TvType.TvSeries -> CloudMediaType.SERIES
    TvType.Anime, TvType.AnimeMovie, TvType.OVA -> CloudMediaType.ANIME
    TvType.Cartoon -> CloudMediaType.CARTOON
    TvType.AsianDrama -> CloudMediaType.ASIAN_DRAMA
    TvType.Documentary -> CloudMediaType.DOCUMENTARY
    TvType.Live -> CloudMediaType.LIVE
    TvType.Torrent -> CloudMediaType.TORRENT
    else -> CloudMediaType.OTHER
}
