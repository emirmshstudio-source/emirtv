package com.example.emirtv.model

enum class MainSection {
    LIVE_TV,
    MEDIA
}

data class VodCategory(
    val id: String,
    val name: String
)

data class Movie(
    val id: String,
    val name: String,
    val streamId: Int,
    val posterUrl: String? = null,
    val rating: String? = null,
    val year: String? = null,
    val categoryId: String? = null,
    val streamUrl: String = "",
    val containerExtension: String = "mp4",
    val userAgent: String? = null,
    val referer: String? = null,
    val isIptvAdult: Boolean = false,
)

data class Series(
    val id: String,
    val name: String,
    val seriesId: Int,
    val posterUrl: String? = null,
    val rating: String? = null,
    val year: String? = null,
    val categoryId: String? = null,
    val numSeasons: Int = 1,
    val isIptvAdult: Boolean = false,
)

data class Episode(
    val id: String,
    val seriesId: Int,
    val seasonNum: Int,
    val episodeNum: Int,
    val title: String,
    val streamId: Int,
    val streamUrl: String = "",
    val containerExtension: String = "mp4",
    val duration: String? = null,
    val userAgent: String? = null,
    val referer: String? = null,
    val isIptvAdult: Boolean = false,
    val plot: String? = null,
    val imageUrl: String? = null,
)

/** IPTV film/dizi bilgi kartı içeriği; yalnızca kart açıldığında sağlayıcıdan istenir. */
data class VodDetails(
    val plot: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val releaseDate: String? = null,
    val duration: String? = null,
    val country: String? = null,
    val backdropUrl: String? = null,
    val posterUrl: String? = null,
    val rating: String? = null,
)
