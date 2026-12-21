package com.example.emirtv.ui.components

import androidx.compose.runtime.*
import com.example.emirtv.R
import com.example.emirtv.data.repository.M3UChannelSource
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.model.ChannelCategoryIndex
import com.example.emirtv.model.EMPTY_CHANNEL_CATEGORY_INDEX
import com.example.emirtv.model.IndexedChannelList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Adapts database pages to the existing cards. No catalogue-sized object/key/map is built. */
@Composable
fun rememberM3UChannelIndex(
    source: M3UChannelSource?,
    category: String?,
    currentChannel: Channel?,
    onFailure: (String) -> Unit = {},
): ChannelCategoryIndex? {
    if (source == null) return null
    val scope = rememberCoroutineScope()
    val reportFailure by rememberUpdatedState(onFailure)
    val channels = remember(source.generation, source.visibilityKey, category) {
        M3UPagedChannels(source, category, scope) { reportFailure(it) }
    }
    DisposableEffect(channels) { onDispose { channels.close() } }
    val currentId = currentChannel?.id
    LaunchedEffect(channels, currentId, currentChannel?.streamUrl) {
        channels.anchorId = currentId
        channels.anchorPosition = if (currentId == null) -1 else withContext(Dispatchers.IO) {
            source.position(currentId, category, currentChannel?.resolverUrl ?: currentChannel?.streamUrl)
        }
        channels.prefetch(maxOf(0, channels.anchorPosition))
    }
    val anchor = channels.positionOf(currentId)
    return remember(channels, currentId, anchor) {
        if (channels.isEmpty()) EMPTY_CHANNEL_CATEGORY_INDEX else ChannelCategoryIndex(
            channels = channels,
            uiKeys = object : AbstractList<String>() {
                override val size get() = channels.size
                override fun get(index: Int) = channels.itemKey(index)
            },
            positionByUiKey = object : AbstractMap<String, Int>() {
                override val entries = emptySet<Map.Entry<String, Int>>()
                override fun get(key: String): Int? = key.substringAfterLast(':').toIntOrNull()
                    ?.takeIf { it in channels.indices && channels.itemKey(it) == key }
            },
            firstPositionByChannelId = if (currentId != null && anchor >= 0) mapOf(currentId to anchor) else emptyMap(),
            duplicateIdOccurrences = 0,
        )
    }
}

internal class M3UPagedChannels(
    private val source: M3UChannelSource,
    private val category: String?,
    private val scope: CoroutineScope,
    private val onFailure: (String) -> Unit,
) : AbstractList<Channel>(), IndexedChannelList {
    companion object { const val PAGE_SIZE = 100; const val MAX_PAGES = 6 }
    private val pages = mutableStateMapOf<Int, List<Channel>>()
    private val recent = LinkedHashSet<Int>()
    private val jobs = mutableMapOf<Int, Job>()
    private var closed = false
    var anchorId: String? = null
    var anchorPosition by mutableIntStateOf(-1)
    override val size: Int = source.count(category)
    private val prefix = "m3u:${source.visibilityKey}:${source.catalog.playlistId.length}:${source.catalog.playlistId}:${category?.length}:${category.orEmpty()}:"

    override fun get(index: Int): Channel {
        require(index in indices)
        prefetch(index)
        return pages[index / PAGE_SIZE]?.getOrNull(index % PAGE_SIZE)
            ?: Channel("${prefix}pending:$index", AppStrings.get(R.string.player_loading), category.orEmpty(), streamUrl = "")
    }

    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)
    override fun itemKey(index: Int) = "$prefix$index"
    override fun positionOf(id: String?): Int {
        if (id == null) return -1
        if (id == anchorId) return anchorPosition
        for ((page, entries) in pages) {
            val index = entries.indexOfFirst { it.id == id }
            if (index >= 0) return page * PAGE_SIZE + index
        }
        return -1
    }

    fun prefetch(index: Int) {
        if (closed || size == 0) return
        val page = index / PAGE_SIZE
        request(page)
        if (index % PAGE_SIZE >= PAGE_SIZE / 2) request(page + 1)
        if (index % PAGE_SIZE < PAGE_SIZE / 4) request(page - 1)
    }

    private fun request(page: Int) {
        if (page < 0 || page * PAGE_SIZE >= size || closed) return
        if (page in pages) { recent.remove(page); recent.add(page); return }
        if (page in jobs) return
        // A distant jump abandons obsolete requests; fast scrolling cannot queue a catalogue.
        jobs.keys.filter { kotlin.math.abs(it - page) >= MAX_PAGES }.forEach { jobs.remove(it)?.cancel() }
        if (jobs.size >= MAX_PAGES) return
        jobs[page] = scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { source.page(category, page * PAGE_SIZE, PAGE_SIZE) }
                if (!closed) {
                    pages[page] = loaded
                    recent.remove(page); recent.add(page)
                    while (recent.size > MAX_PAGES) pages.remove(recent.first().also { recent.remove(it) })
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { onFailure(error.message ?: AppStrings.get(R.string.player_channel_list_read_error)) }
            finally {
                if (jobs[page] === kotlinx.coroutines.currentCoroutineContext()[Job]) jobs.remove(page)
            }
        }
    }

    override fun select(index: Int, onSelected: (Channel) -> Unit) {
        val cached = pages[index / PAGE_SIZE]?.getOrNull(index % PAGE_SIZE)
        if (cached != null) onSelected(cached) else scope.launch {
            try {
                val channel = withContext(Dispatchers.IO) { source.page(category, index, 1).firstOrNull() }
                if (!closed && channel != null) onSelected(channel)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { onFailure(error.message ?: AppStrings.get(R.string.player_channel_read_error)) }
        }
    }

    fun close() {
        closed = true
        jobs.values.toList().forEach { it.cancel() }
        jobs.clear()
        pages.clear()
    }
}
