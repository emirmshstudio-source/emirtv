package com.example.emirtv.data.repository

import com.example.emirtv.data.local.PlaylistDao
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.data.remote.XtreamCodesClient
import com.example.emirtv.model.*
import com.example.emirtv.parental.AdultCategory
import com.example.emirtv.parental.IptvAdultAccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps Xtream category IDs associated with their names, independently of visible categories. */
internal class IptvAdultCatalog(private val playlists: PlaylistDao?, private val access: IptvAdultAccess) {
    private data class Source(val id: String, val server: String?, val username: String?, val password: String?)
    private val categories = mutableMapOf<Pair<Source, Boolean>, List<VodCategory>>()
    private val seriesCategories = mutableMapOf<Pair<Source, Int>, String?>()
    private val mutex = Mutex()
    private fun key(source: PlaylistEntity) = Source(source.id, source.serverUrl, source.username, source.password)

    suspend fun categories(source: PlaylistEntity, series: Boolean): List<VodCategory> = mutex.withLock {
        val cacheKey = key(source) to series
        categories[cacheKey]?.let { return@withLock it }
        val fetched = if (series) XtreamCodesClient.getSeriesCategories(source.serverUrl!!, source.username!!, source.password!!)
        else XtreamCodesClient.getVodCategories(source.serverUrl!!, source.username!!, source.password!!)
        if (fetched.isNotEmpty()) {
            categories[cacheKey] = fetched
        }
        fetched
    }
    suspend fun restricted(source: PlaylistEntity, category: String?, series: Boolean): Boolean {
        val name = categories(source, series).firstOrNull { it.id == category }?.name
        return name == null || AdultCategory.matches(name)
    }
    fun registerSeries(source: PlaylistEntity, rows: List<Series>) {
        synchronized(seriesCategories) { rows.forEach { seriesCategories[key(source) to it.seriesId] = it.categoryId } }
    }
    suspend fun restrictedSeries(source: PlaylistEntity, id: Int): Boolean {
        val entry = key(source) to id
        if (!synchronized(seriesCategories) { seriesCategories.containsKey(entry) }) {
            registerSeries(source, XtreamCodesClient.getSeries(source.serverUrl!!, source.username!!, source.password!!))
        }
        return restricted(source, synchronized(seriesCategories) { seriesCategories[entry] }, true)
    }
    suspend fun allows(target: MediaResumeTarget): Boolean {
        if (target.cloudItem != null || access.unlocked) return true
        val source = playlists?.getPlaylistById(target.sourceId)
        if (source?.type.equals("PLUGIN", true)) return true
        if (target.movie?.isIptvAdult == true || target.series?.isIptvAdult == true || target.episode?.isIptvAdult == true) return false
        // The existing database-free path also supports local/custom normal media.
        if (source == null) return playlists == null && !AdultCategory.matches(target.movie?.categoryId ?: target.series?.categoryId)
        if (source.type.equals("M3U", true)) {
            return !AdultCategory.matches(target.movie?.categoryId ?: target.series?.categoryId)
        }
        if (source.type.equals("XTREAM", true)) {
            if (source.serverUrl == null || source.username == null || source.password == null) return false
            return !restricted(source, target.movie?.categoryId ?: target.series?.categoryId, target.series != null) || access.unlocked
        }
        return true
    }
    suspend fun invalidate() = mutex.withLock { categories.clear(); synchronized(seriesCategories) { seriesCategories.clear() } }
}
