package com.example.emirtv.data.repository

import com.example.emirtv.data.local.M3UCatalogDao
import com.example.emirtv.data.local.M3UCatalogEntity
import com.example.emirtv.data.local.M3UEntryEntity
import com.example.emirtv.data.local.M3USeriesEntity
import com.example.emirtv.model.*

internal fun sqlLikeSearchPattern(query: String): String {
    val clean = buildString(query.trim().length) {
        query.trim().forEach { ch ->
            when {
                ch == '\\' || ch == '%' || ch == '_' -> {
                    append('\\')
                    append(ch)
                }
                ch.code > 127 && ch.isLetter() -> append('_')
                else -> append(ch)
            }
        }
    }
    return "%$clean%"
}

/** SQL pages feed existing film/series cards; the catalogue is never collected into one list. */
class M3UMediaSource internal constructor(
    private val dao: M3UCatalogDao,
    val catalog: M3UCatalogEntity,
    val movieCounts: Map<String, Int>,
    val seriesCounts: Map<String, Int>,
    private val visibility: M3UVisibility = M3UVisibility(com.example.emirtv.parental.IptvAdultAccess(), emptyList()),
) {
    val visibilityKey get() = visibility.key
    fun count(series: Boolean, category: String? = null): Int {
        val counts = if (series) seriesCounts else movieCounts
        return if (category == null) counts.values.sum() else counts[category] ?: 0
    }
    suspend fun movies(category: String? = null, offset: Int = 0, limit: Int = 100): List<Movie> {
        require(offset >= 0 && limit in 1..200)
        visibility.checkCurrent()
        val rows = dao.movies(catalog.generation, category, offset, limit, visibility.blocked)
        visibility.checkCurrent()
        return rows.map { it.toMovie() }
    }
    suspend fun movie(id: String): Movie? {
        visibility.checkCurrent()
        val row = dao.movie(catalog.generation, id.removePrefix("m3u:"), visibility.blocked)
        visibility.checkCurrent()
        return row?.toMovie()
    }
    suspend fun series(category: String? = null, offset: Int = 0, limit: Int = 100): List<Series> {
        require(offset >= 0 && limit in 1..200)
        visibility.checkCurrent()
        val rows = dao.series(catalog.generation, category, offset, limit, visibility.blocked)
        visibility.checkCurrent()
        return rows.map { it.toSeries() }
    }
    suspend fun searchMovies(query: String, limit: Int = 50): List<Movie> {
        val clean = query.trim()
        if (clean.length < 2) return emptyList()
        visibility.checkCurrent()
        val rows = dao.searchMovies(catalog.generation, sqlLikeSearchPattern(clean), (limit * 4).coerceIn(1, 200), visibility.blocked)
        visibility.checkCurrent()
        return rows.asSequence().filter { it.name.contains(clean, ignoreCase = true) }.take(limit).map { it.toMovie() }.toList()
    }
    suspend fun searchSeries(query: String, limit: Int = 50): List<Series> {
        val clean = query.trim()
        if (clean.length < 2) return emptyList()
        visibility.checkCurrent()
        val rows = dao.searchSeries(catalog.generation, sqlLikeSearchPattern(clean), (limit * 4).coerceIn(1, 200), visibility.blocked)
        visibility.checkCurrent()
        return rows.asSequence().filter { it.name.contains(clean, ignoreCase = true) }.take(limit).map { it.toSeries() }.toList()
    }
    suspend fun searchChannels(query: String, limit: Int = 50): List<Channel> {
        val clean = query.trim()
        if (clean.length < 2) return emptyList()
        visibility.checkCurrent()
        val rows = dao.searchChannels(catalog.generation, sqlLikeSearchPattern(clean), (limit * 4).coerceIn(1, 200), visibility.blocked)
        visibility.checkCurrent()
        return rows.asSequence().filter { it.name.contains(clean, ignoreCase = true) }.take(limit).map { it.toChannel() }.toList()
    }
    suspend fun episodes(seriesId: Int, seriesKey: String? = null): List<Episode> {
        visibility.checkCurrent()
        val rows = dao.episodes(catalog.generation, seriesId, seriesKey?.removePrefix("m3u:"), visibility.blocked)
        visibility.checkCurrent()
        return rows.map {
            Episode("m3u:${it.mediaId}", seriesId, it.season, it.episode, it.name,
                it.position + 1, it.streamUrl, extension(it.streamUrl), userAgent = it.userAgent, referer = it.referer,
                isIptvAdult = com.example.emirtv.parental.AdultCategory.matches(it.category))
        }
    }
    private fun M3USeriesEntity.toSeries() = Series(
        "m3u:$seriesKey", name, seriesId, logoUrl,
        categoryId = category, numSeasons = numSeasons,
        isIptvAdult = com.example.emirtv.parental.AdultCategory.matches(category),
    )
    private fun M3UEntryEntity.toMovie() = Movie("m3u:$mediaId", name, position + 1, logoUrl,
        categoryId = category, streamUrl = streamUrl, containerExtension = extension(streamUrl),
        userAgent = userAgent, referer = referer,
        isIptvAdult = com.example.emirtv.parental.AdultCategory.matches(category))
    private fun extension(url: String) = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "mp4")
}
