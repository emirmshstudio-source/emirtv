package com.example.emirtv.model

import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind
import com.fasterxml.jackson.annotation.JsonIgnore

/** Content identity, not a resolved/expiring Cloudstream playback URL. */
data class MediaResumeTarget(
    val sourceId: String,
    val sourceName: String,
    val cloudItem: CloudMediaItem? = null,
    val movie: Movie? = null,
    val series: Series? = null,
    val episode: Episode? = null,
    val season: Int? = episode?.seasonNum,
    val episodeNumber: Int? = episode?.episodeNum,
    val episodeTitle: String? = episode?.title?.takeIf { it.isNotBlank() },
) {
    init {
        require(listOfNotNull(cloudItem, movie, series).size == 1)
        require(series == null || episode != null)
    }
    @get:JsonIgnore val key: String get() = cloudItem?.let { "cloud:${it.id}" }
        ?: series?.let { "iptv:$sourceId:series:${if (it.id.startsWith("m3u:")) it.id else it.seriesId}" }
        ?: "iptv:$sourceId:movie:${checkNotNull(movie).id}"
    @get:JsonIgnore val title: String get() = cloudItem?.title ?: series?.name ?: checkNotNull(movie).name
    @get:JsonIgnore val posterUrl: String? get() = cloudItem?.posterUrl ?: series?.posterUrl ?: movie?.posterUrl
    @get:JsonIgnore val posterHeaders: Map<String, String> get() = cloudItem?.posterHeaders.orEmpty()
    @get:JsonIgnore val kind: CloudMediaKind get() = cloudItem?.kind
        ?: if (series != null) CloudMediaKind.SERIES else CloudMediaKind.MOVIE
    @get:JsonIgnore val episodeLabel: String? get() = episodeNumber?.let { "S${season ?: 1} · B$it" }

    fun withoutPlaybackUrls() = copy(
        movie = movie?.copy(streamUrl = ""), episode = episode?.copy(streamUrl = ""))
}

data class MediaResumeEntry(
    val target: MediaResumeTarget,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
) {
    init { require(positionMs >= 0L && durationMs >= 0L) }
    @get:JsonIgnore val progress: Float get() = if (durationMs > 0L)
        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}
