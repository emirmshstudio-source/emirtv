package com.example.emirtv.ui.viewmodel

import androidx.compose.runtime.Immutable
import com.example.emirtv.model.Episode
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series
import com.example.emirtv.model.VodDetails
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.plugin.model.CloudMediaEpisode

/** Identifies catalog sections/cards cleanly so focus and scroll position survive player transitions. */
internal object MediaCatalogKeys {
    const val HOME = "home"
    const val SEARCH = "search"
    const val IPTV_MOVIES = "cloud_cat:iptv_movies"
    const val IPTV_SERIES = "cloud_cat:iptv_series"
    const val CONTINUE_WATCHING_ROW = "__continue_watching__"
}

internal object MediaFocusKeys {
    fun featured() = "featured"
    fun resume(entryKey: String) = "resume:$entryKey"
    fun homeRow(rowKey: String, cardKey: String) = "row:$rowKey:$cardKey"
    fun categoryGrid(categoryKey: String, cardKey: String) = "grid:$categoryKey:$cardKey"
    fun searchResult(sourceId: String, cardTag: String) = "search:$sourceId:$cardTag"
}

@Immutable
data class MediaScrollOffset(
    val index: Int = 0,
    val offset: Int = 0,
)

@Immutable
data class MediaCatalogNavigationState(
    val selectedKey: String = MediaCatalogKeys.HOME,
    val homeScroll: MediaScrollOffset = MediaScrollOffset(),
    val rowScrolls: Map<String, MediaScrollOffset> = emptyMap(),
    val gridScrolls: Map<String, MediaScrollOffset> = emptyMap(),
    val featuredIndexByKey: Map<String, Int> = emptyMap(),
    val searchSubmittedQuery: String? = null,
    val searchFilterName: String = "ALL",
    val searchScroll: MediaScrollOffset = MediaScrollOffset(),
    val searchRowScrolls: Map<String, MediaScrollOffset> = emptyMap(),
    val lastOpenedTargetKey: String? = null,
    val lastOpenedIndex: Int? = null,
    val restoreFocusPending: Boolean = false,
)

@Immutable
data class CloudDetailsFocusTarget(
    val season: Int? = null,
    val episodeNumber: Int? = null,
)

sealed interface VodPlaybackReturnTarget {
    data class CloudDetails(
        val details: CloudMediaDetails,
        val episode: CloudMediaEpisode? = null,
    ) : VodPlaybackReturnTarget

    data class IptvMovieDetails(
        val movie: Movie,
        val details: VodDetails? = null,
    ) : VodPlaybackReturnTarget

    data class IptvSeriesDetails(
        val series: Series,
        val details: VodDetails? = null,
        val episodes: List<Episode> = emptyList(),
        val episode: Episode? = null,
    ) : VodPlaybackReturnTarget

    data class DirectResume(
        val entryKey: String,
    ) : VodPlaybackReturnTarget
}
