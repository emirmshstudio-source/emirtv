package com.example.emirtv.player

import com.example.emirtv.R
import com.example.emirtv.data.repository.ChannelRepository
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.*
import com.example.emirtv.plugin.CloudMediaCatalog
import com.example.emirtv.plugin.LegacyPluginCompatibility
import com.example.emirtv.plugin.model.*

data class MediaResumePlayback(
    val channel: Channel,
    val target: MediaResumeTarget,
    val nextTarget: MediaResumeTarget? = null,
    val episodes: List<Episode> = emptyList(),
)

fun cloudResumeTarget(item: CloudMediaItem, episode: CloudMediaEpisode? = null): MediaResumeTarget {
    val resumeItem = LegacyPluginCompatibility.resumeItem(item)
    return MediaResumeTarget(
        sourceId = resumeItem.providerId,
        sourceName = resumeItem.providerName,
        cloudItem = resumeItem,
        season = episode?.season,
        episodeNumber = episode?.number,
        episodeTitle = episode?.title?.trim()?.takeIf { it.isNotEmpty() },
    )
}

fun nextCloudResumeTarget(details: CloudMediaDetails, episode: CloudMediaEpisode?): MediaResumeTarget? {
    if (episode == null) return null
    val episodes = details.episodes.sortedWith(compareBy({ it.season }, { it.number }))
    val index = episodes.indexOfFirst { it.season == episode.season && it.number == episode.number }
    return episodes.getOrNull(index.takeIf { it >= 0 }?.plus(1) ?: return null)
        ?.let { cloudResumeTarget(details.item, it) }
}

/** Resolve against the original source without changing the user's active playlist. */
class MediaResumeResolver(
    private val repository: ChannelRepository,
    private val loadCloudDetails: suspend (CloudMediaItem) -> CloudMediaDetails? = CloudMediaCatalog::loadDetails,
    private val cloudPlaybackUrl: (CloudMediaItem, String) -> String? = CloudMediaCatalog::playbackUrl,
    private val loadMovies: suspend (String, String?) -> List<Movie> = { source, category ->
        repository.getMovies(category, playlistId = source)
    },
    private val loadEpisodes: suspend (String, Int) -> List<Episode> = { source, series ->
        repository.getSeriesEpisodes(series, playlistId = source)
    },
) {
    suspend fun resolve(entry: MediaResumeEntry): MediaResumePlayback {
        val target = entry.target
        target.cloudItem?.let { item ->
            val details = loadCloudDetails(item) ?: error(AppStrings.get(R.string.resume_err_source_or_load_failed))
            val episode = target.episodeNumber?.let { number ->
                details.episodes.firstOrNull { it.number == number && it.season == target.season }
                    ?: error(AppStrings.get(R.string.resume_err_episode_not_found))
            }
            val data = episode?.data ?: details.playbackData ?: error(AppStrings.get(R.string.resume_err_playback_data_missing))
            val url = cloudPlaybackUrl(details.item, data) ?: error(AppStrings.get(R.string.resume_err_provider_not_installed))
            val freshTarget = cloudResumeTarget(details.item, episode)
            val title = episode?.let { "${details.item.title} - S${it.season}E${it.number}: ${it.title}" }
                ?: details.item.title
            return MediaResumePlayback(Channel(
                id = episode?.let { "${details.item.id}:${it.season}:${it.number}" } ?: details.item.id,
                name = title, category = if (details.item.kind == CloudMediaKind.SERIES) "Diziler" else "Filmler",
                logoUrl = details.item.posterUrl, streamUrl = url,
                mediaYear = details.year ?: details.item.year,
                mediaImdbId = details.externalIds.imdb,
                mediaTmdbId = details.externalIds.tmdb,
                mediaDurationMinutes = details.durationMinutes,
                mediaActors = details.actors.take(com.example.emirtv.plugin.MAX_MATCH_ACTORS)), freshTarget,
                nextCloudResumeTarget(details, episode))
        }
        target.movie?.let { stored ->
            val movie = (if (stored.id.startsWith("m3u:")) repository.getM3UMovie(stored.id, target.sourceId)
                else loadMovies(target.sourceId, stored.categoryId).firstOrNull { it.id == stored.id })
                ?: error(AppStrings.get(R.string.resume_err_movie_not_in_iptv))
            return MediaResumePlayback(Channel(movie.id, movie.name, "Filmler", movie.posterUrl,
                movie.streamUrl, userAgent = movie.userAgent, referer = movie.referer, isIptvAdult = movie.isIptvAdult,
                mediaYear = com.example.emirtv.plugin.extractYearFromText(movie.year)), target.copy(movie = movie))
        }
        val series = checkNotNull(target.series)
        val episodes = if (series.id.startsWith("m3u:"))
            repository.getSeriesEpisodes(series.seriesId, target.sourceId, series.id)
            else loadEpisodes(target.sourceId, series.seriesId)
        val index = episodes.indexOfFirst { it.seasonNum == target.season && it.episodeNum == target.episodeNumber }
        val episode = episodes.getOrNull(index) ?: error(AppStrings.get(R.string.resume_err_episode_not_in_iptv))
        val fresh = target.copy(episode = episode)
        return MediaResumePlayback(Channel(episode.id,
            "${series.name} - S${episode.seasonNum}E${episode.episodeNum}: ${episode.title}",
            "Diziler", series.posterUrl, episode.streamUrl, userAgent = episode.userAgent, referer = episode.referer, isIptvAdult = episode.isIptvAdult,
            mediaYear = com.example.emirtv.plugin.extractYearFromText(series.year)),
            fresh, episodes.getOrNull(index + 1)?.let { fresh.copy(episode = it,
                season = it.seasonNum, episodeNumber = it.episodeNum, episodeTitle = it.title.takeIf { title -> title.isNotBlank() }) }, episodes)
    }
}
