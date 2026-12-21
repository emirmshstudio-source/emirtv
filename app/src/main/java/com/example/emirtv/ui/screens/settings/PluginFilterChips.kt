package com.example.emirtv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.CloudStreamCatalogProvider
import com.example.emirtv.plugin.StreamProvider
import com.example.emirtv.plugin.VodStreamProvider
import com.example.emirtv.plugin.model.SitePlugin
import com.lagradost.cloudstream3.TvType

enum class PluginTypeFilter(
    @get:StringRes val titleResId: Int,
    val icon: String = "",
    val iconResId: Int? = null,
    val iconVector: ImageVector? = null
) {
    ALL(R.string.settings_filter_all, iconResId = R.drawable.ic_catalog_grid),
    MOVIES(R.string.settings_plugin_filter_movies, iconResId = R.drawable.ic_video_library),
    SERIES(R.string.settings_plugin_filter_series, iconResId = R.drawable.ic_live_tv),
    ANIME(R.string.settings_plugin_filter_anime),
    ASIAN_DRAMA(R.string.settings_plugin_filter_asian_drama),
    CARTOON(R.string.settings_plugin_filter_cartoon),
    DOCUMENTARY(R.string.settings_plugin_filter_documentary),
    LIVE(R.string.settings_plugin_filter_live, iconResId = R.drawable.ic_live_tv),
    ADULT(R.string.settings_plugin_filter_adult);

    val title: String get() = AppStrings.get(titleResId)
}

fun StreamProvider.matchesFilter(filter: PluginTypeFilter): Boolean {
    if (filter == PluginTypeFilter.ALL) return true

    val adapter = this as? CloudStreamCatalogProvider
    if (adapter != null) {
        val types = adapter.supportedTvTypes
        return when (filter) {
            PluginTypeFilter.ALL -> true
            PluginTypeFilter.ADULT -> TvType.NSFW in types
            PluginTypeFilter.MOVIES -> types.any {
                it == TvType.Movie || it == TvType.AnimeMovie
            }
            PluginTypeFilter.SERIES -> types.any {
                it == TvType.TvSeries || it == TvType.AsianDrama
            }
            PluginTypeFilter.ANIME -> types.any {
                it == TvType.Anime || it == TvType.AnimeMovie || it == TvType.OVA
            }
            PluginTypeFilter.ASIAN_DRAMA -> types.any {
                it == TvType.AsianDrama
            }
            PluginTypeFilter.CARTOON -> types.any {
                it == TvType.Cartoon
            }
            PluginTypeFilter.DOCUMENTARY -> types.any {
                it == TvType.Documentary
            }
            PluginTypeFilter.LIVE -> types.any {
                it == TvType.Live
            }
        }
    }

    if (this is VodStreamProvider) {
        return when (filter) {
            PluginTypeFilter.ALL -> true
            PluginTypeFilter.ADULT -> false
            PluginTypeFilter.MOVIES -> true
            PluginTypeFilter.SERIES -> true
            PluginTypeFilter.ANIME -> false
            PluginTypeFilter.ASIAN_DRAMA -> false
            PluginTypeFilter.CARTOON -> false
            PluginTypeFilter.DOCUMENTARY -> false
            PluginTypeFilter.LIVE -> false
        }
    }

    return when (filter) {
        PluginTypeFilter.ALL -> true
        PluginTypeFilter.LIVE -> true
        else -> false
    }
}

fun SitePlugin.matchesFilter(filter: PluginTypeFilter): Boolean {
    if (filter == PluginTypeFilter.ALL) return true
    if (tvTypes.isEmpty()) {
        return filter == PluginTypeFilter.MOVIES || filter == PluginTypeFilter.SERIES
    }

    return when (filter) {
        PluginTypeFilter.ALL -> true
        PluginTypeFilter.ADULT -> tvTypes.any { it.equals("NSFW", ignoreCase = true) }
        PluginTypeFilter.MOVIES -> tvTypes.any {
            it.equals("Movie", ignoreCase = true) ||
            it.equals("AnimeMovie", ignoreCase = true)
        }
        PluginTypeFilter.SERIES -> tvTypes.any {
            it.equals("TvSeries", ignoreCase = true) ||
            it.equals("AsianDrama", ignoreCase = true)
        }
        PluginTypeFilter.ANIME -> tvTypes.any {
            it.equals("Anime", ignoreCase = true) ||
            it.equals("AnimeMovie", ignoreCase = true) ||
            it.equals("OVA", ignoreCase = true)
        }
        PluginTypeFilter.ASIAN_DRAMA -> tvTypes.any {
            it.equals("AsianDrama", ignoreCase = true) ||
            it.equals("Asian Drama", ignoreCase = true)
        }
        PluginTypeFilter.CARTOON -> tvTypes.any {
            it.equals("Cartoon", ignoreCase = true)
        }
        PluginTypeFilter.DOCUMENTARY -> tvTypes.any {
            it.equals("Documentary", ignoreCase = true)
        }
        PluginTypeFilter.LIVE -> tvTypes.any {
            it.equals("Live", ignoreCase = true)
        }
    }
}

fun StreamProvider.getTypeBadges(): List<String> {
    val adapter = this as? CloudStreamCatalogProvider
    if (adapter != null) {
        val badges = mutableListOf<String>()
        val types = adapter.supportedTvTypes
        if (types.any { it == TvType.Movie || it == TvType.AnimeMovie }) badges.add(AppStrings.get(R.string.settings_plugin_badge_movie))
        if (types.any { it == TvType.TvSeries }) badges.add(AppStrings.get(R.string.settings_plugin_badge_series))
        if (types.any { it == TvType.AsianDrama }) badges.add(AppStrings.get(R.string.settings_plugin_badge_asian_drama))
        if (types.any { it == TvType.Anime || it == TvType.OVA }) badges.add(AppStrings.get(R.string.settings_plugin_badge_anime))
        if (types.any { it == TvType.Cartoon }) badges.add(AppStrings.get(R.string.settings_plugin_badge_cartoon))
        if (types.any { it == TvType.Documentary }) badges.add(AppStrings.get(R.string.settings_plugin_badge_documentary))
        if (types.any { it == TvType.Live }) badges.add(AppStrings.get(R.string.settings_plugin_badge_live))
        if (TvType.NSFW in types) badges.add(AppStrings.get(R.string.settings_plugin_badge_adult))
        return badges
    }
    if (this is VodStreamProvider) {
        return listOf(
            AppStrings.get(R.string.settings_plugin_badge_movie),
            AppStrings.get(R.string.settings_plugin_badge_series),
        )
    }
    return listOf(AppStrings.get(R.string.settings_plugin_badge_live))
}

fun SitePlugin.getTypeBadges(): List<String> {
    if (tvTypes.isEmpty()) return listOf(AppStrings.get(R.string.settings_plugin_badge_movie_series))
    val badges = mutableListOf<String>()
    if (tvTypes.any { it.equals("Movie", ignoreCase = true) || it.equals("AnimeMovie", ignoreCase = true) }) badges.add(AppStrings.get(R.string.settings_plugin_badge_movie))
    if (tvTypes.any { it.equals("TvSeries", ignoreCase = true) }) badges.add(AppStrings.get(R.string.settings_plugin_badge_series))
    if (tvTypes.any { it.equals("AsianDrama", ignoreCase = true) || it.equals("Asian Drama", ignoreCase = true) }) badges.add(AppStrings.get(R.string.settings_plugin_badge_asian_drama))
    if (tvTypes.any { it.equals("Anime", ignoreCase = true) || it.equals("OVA", ignoreCase = true) }) badges.add(AppStrings.get(R.string.settings_plugin_badge_anime))
    if (tvTypes.any { it.equals("Cartoon", ignoreCase = true) }) badges.add(AppStrings.get(R.string.settings_plugin_badge_cartoon))
    if (tvTypes.any { it.equals("Documentary", ignoreCase = true) }) badges.add(AppStrings.get(R.string.settings_plugin_badge_documentary))
    if (tvTypes.any { it.equals("Live", ignoreCase = true) }) badges.add(AppStrings.get(R.string.settings_plugin_badge_live))
    if (tvTypes.any { it.equals("NSFW", ignoreCase = true) }) badges.add(AppStrings.get(R.string.settings_plugin_badge_adult))
    return if (badges.isEmpty()) listOf(AppStrings.get(R.string.settings_plugin_badge_other)) else badges
}
