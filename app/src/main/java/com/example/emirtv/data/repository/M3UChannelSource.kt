package com.example.emirtv.data.repository

import com.example.emirtv.data.local.M3UCatalogDao
import com.example.emirtv.data.local.M3UCatalogEntity
import com.example.emirtv.model.Channel

/** Immutable catalogue identity. Queries return only the requested range. */
class M3UChannelSource internal constructor(
    private val dao: M3UCatalogDao,
    val catalog: M3UCatalogEntity,
    val categoryCounts: Map<String, Int>,
    val media: M3UMediaSource? = null,
    private val visibility: M3UVisibility = M3UVisibility(com.example.emirtv.parental.IptvAdultAccess(), emptyList()),
) {
    val visibilityKey get() = visibility.key
    val generation: String get() = catalog.generation
    val count: Int get() = categoryCounts.values.sum()
    fun count(category: String?): Int = if (category == null) count else categoryCounts[category] ?: 0

    suspend fun page(category: String?, offset: Int, limit: Int): List<Channel> {
        require(offset >= 0 && limit in 1..200)
        visibility.checkCurrent()
        val entries = if (category == null) dao.page(generation, offset, limit, visibility.blocked)
            else dao.categoryPage(generation, category, offset, limit, visibility.blocked)
        visibility.checkCurrent()
        return entries.map { it.toChannel() }
    }

    suspend fun channel(id: String): Channel? {
        visibility.checkCurrent()
        val entry = dao.channel(generation, id, visibility.blocked)
        visibility.checkCurrent()
        return entry?.toChannel()
    }

    suspend fun position(id: String, category: String?, url: String? = null): Int {
        visibility.checkCurrent()
        val entry = (url?.let { dao.channelByUrl(generation, id, it, visibility.blocked) }
            ?: dao.channel(generation, id, visibility.blocked)) ?: return -1
        if (category != null && entry.category != category) return -1
        val position = if (category == null) dao.position(generation, entry.position, visibility.blocked)
            else dao.positionInCategory(generation, entry.position, category, visibility.blocked)
        visibility.checkCurrent()
        return position
    }

    suspend fun searchLiveChannels(patterns: List<String>, limit: Int = 200): List<Channel> {
        if (patterns.isEmpty()) return emptyList()
        visibility.checkCurrent()
        val boundedLimit = limit.coerceIn(1, 200)
        val results = linkedMapOf<String, Channel>()
        for (pattern in patterns) {
            if (pattern.isBlank()) continue
            val rows = dao.searchChannels(generation, pattern, boundedLimit, visibility.blocked)
            for (row in rows) {
                results.putIfAbsent("${row.channelId}|${row.streamUrl}", row.toChannel())
                if (results.size >= boundedLimit) break
            }
            if (results.size >= boundedLimit) break
        }
        visibility.checkCurrent()
        return results.values.toList()
    }

    suspend fun adjacent(current: Channel, forward: Boolean): Channel? {
        visibility.checkCurrent()
        val entry = dao.channelByUrl(generation, current.id, current.resolverUrl ?: current.streamUrl, visibility.blocked)
            ?: dao.channel(generation, current.id, visibility.blocked)
        val position = entry?.position ?: if (forward) -1 else Int.MAX_VALUE
        val result = if (forward) dao.next(generation, current.category, position, visibility.blocked)
            ?: dao.categoryPage(generation, current.category, 0, 1, visibility.blocked).firstOrNull()
        else dao.previous(generation, current.category, position, visibility.blocked)
            ?: dao.last(generation, current.category, visibility.blocked)
        visibility.checkCurrent()
        return result?.toChannel()
    }
}
