package com.example.emirtv.plugin.model

import com.example.emirtv.model.Channel
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series

data class CloudMediaSearchProvider(
    val id: String,
    val name: String,
    val types: Set<CloudMediaType>,
)

enum class CloudMediaSearchFailure {
    UNSUPPORTED,
    TIMED_OUT,
    FAILED,
}

data class CloudMediaProviderSearchResult(
    val providerId: String,
    val providerName: String,
    val items: List<CloudMediaItem> = emptyList(),
    val failure: CloudMediaSearchFailure? = null,
)

data class IptvMediaSearchResult(
    val sourceId: String,
    val sourceName: String,
    val movies: List<Movie> = emptyList(),
    val series: List<Series> = emptyList(),
    val channels: List<Channel> = emptyList(),
    val failure: CloudMediaSearchFailure? = null,
) {
    val totalCount: Int get() = movies.size + series.size + channels.size
}
