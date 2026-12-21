package com.example.emirtv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Episode
import com.example.emirtv.model.MediaResumeEntry
import com.example.emirtv.model.Series
import com.example.emirtv.model.VodDetails
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.plugin.model.CloudMediaEpisode
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind

internal fun iptvSeriesToCloudMediaDetails(
    series: Series,
    episodes: List<Episode>,
    details: VodDetails?,
): CloudMediaDetails {
    val year = parseIptvYear(series.year, details?.releaseDate)
    val rating = parseIptvRating(series.rating, details?.rating)
    val posterUrl = details?.posterUrl?.takeIf { it.isNotBlank() } ?: series.posterUrl
    val mappedEpisodes = episodes.map { ep ->
        CloudMediaEpisode(
            title = ep.title.trim().ifEmpty { AppStrings.get(R.string.details_episode_numbered, ep.episodeNum) },
            season = ep.seasonNum,
            number = ep.episodeNum,
            data = ep.id,
            posterUrl = ep.imageUrl?.takeIf { it.isNotBlank() },
            description = ep.plot?.trim()?.takeIf { it.isNotEmpty() },
        )
    }
    return CloudMediaDetails(
        item = CloudMediaItem(
            providerId = "iptv",
            providerName = "IPTV",
            url = series.id,
            title = series.name,
            posterUrl = posterUrl,
            kind = CloudMediaKind.SERIES,
            year = year,
            rating = rating,
            episodeCount = mappedEpisodes.size.takeIf { it > 0 },
        ),
        plot = details?.plot?.trim()?.takeIf { it.isNotEmpty() },
        year = year,
        playbackData = null,
        episodes = mappedEpisodes,
        backgroundPosterUrl = details?.backdropUrl?.takeIf { it.isNotBlank() } ?: posterUrl,
        tags = parseIptvTags(details?.genre),
        durationMinutes = parseIptvDurationMinutes(details?.duration),
        rating = rating,
        actors = parseIptvActors(details?.cast),
    )
}

/**
 * IPTV Dizi Sezon & Bölüm detay ekranı.
 * Eklentilerdeki modern tam ekran sinematik detay tasarımıyla ortak bileşeni kullanır.
 */
@Composable
fun SeriesEpisodesDialog(
    series: Series,
    episodes: List<Episode>,
    isLoading: Boolean,
    isTv: Boolean = true,
    onDismiss: () -> Unit,
    currentPlayingEpisodeId: String? = null,
    details: VodDetails? = null,
    resumeEntry: MediaResumeEntry? = null,
    onSelectEpisode: (Episode) -> Unit,
) {
    val locale = AppStrings.currentLocale(LocalContext.current)
    val mapped = remember(series, episodes, details, locale) {
        iptvSeriesToCloudMediaDetails(series, episodes, details)
    }
    val episodesById = remember(episodes) { episodes.associateBy { it.id } }
    val playingEpisode = remember(episodes, currentPlayingEpisodeId) {
        currentPlayingEpisodeId?.let { id -> episodes.firstOrNull { it.id == id } }
    }

    CloudMediaDetailsDialog(
        details = mapped,
        isTv = isTv,
        onDismiss = onDismiss,
        onPlay = { cloudEp ->
            cloudEp?.data?.let(episodesById::get)?.let(onSelectEpisode)
        },
        initialSeason = playingEpisode?.seasonNum,
        initialEpisodeNumber = playingEpisode?.episodeNum,
        isLoadingEpisodes = isLoading,
        currentPlayingEpisodeData = currentPlayingEpisodeId,
        resumeEntry = resumeEntry,
        rootTestTag = "iptv_series_details",
    )
}
