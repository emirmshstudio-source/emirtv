package com.example.emirtv.plugin.model

enum class CloudMediaKind {
    MOVIE,
    SERIES,
    LIVE
}

data class CloudMediaItem(
    val providerId: String,
    val providerName: String,
    val url: String,
    val title: String,
    val posterUrl: String?,
    val kind: CloudMediaKind,
    val posterHeaders: Map<String, String> = emptyMap(),
    val year: Int? = null,
    val rating: String? = null,
    val quality: String? = null,
    val episodeCount: Int? = null,
    val dubStatuses: Set<String> = emptySet(),
    val mediaType: CloudMediaType? = null,
    val catalogKind: CloudMediaKind? = null,
) {
    val id: String get() = "$providerId:$url"
    val contentType: CloudMediaType get() = mediaType ?: CloudMediaType.fromKind(kind)
}

data class CloudMediaPageRequest(
    val name: String,
    val data: String,
    val horizontalImages: Boolean,
)

data class CloudMediaRow(
    val id: String,
    val title: String,
    val items: List<CloudMediaItem>,
    val horizontalImages: Boolean = false,
    val page: Int = 1,
    val hasNext: Boolean = false,
    val request: CloudMediaPageRequest? = null,
)

data class CloudMediaEpisode(
    val title: String,
    val season: Int,
    val number: Int,
    val data: String,
    val posterUrl: String? = null,
    val description: String? = null,
)

data class CloudMediaActor(
    val name: String,
    val imageUrl: String? = null,
    val role: String? = null,
)

/** Eklentiden bağımsız içerik kimlikleri; aynı adlı farklı yapımları ayırt etmek için kullanılır. */
data class MediaExternalIds(
    val imdb: String? = null,
    val tmdb: String? = null,
)

data class CloudMediaDetails(
    val item: CloudMediaItem,
    val plot: String?,
    val year: Int?,
    val playbackData: String?,
    val episodes: List<CloudMediaEpisode>,
    val backgroundPosterUrl: String? = null,
    val logoUrl: String? = null,
    val tags: List<String> = emptyList(),
    val durationMinutes: Int? = null,
    val rating: String? = null,
    val actors: List<String> = emptyList(),
    val cast: List<CloudMediaActor> = emptyList(),
    val recommendations: List<CloudMediaItem> = emptyList(),
    val externalIds: MediaExternalIds = MediaExternalIds(),
)
