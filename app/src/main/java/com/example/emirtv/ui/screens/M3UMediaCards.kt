package com.example.emirtv.ui.screens

import androidx.compose.runtime.*
import com.example.emirtv.R
import com.example.emirtv.data.repository.M3UMediaSource
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series
import com.example.emirtv.plugin.model.CloudMediaKind
import kotlinx.coroutines.*

internal interface IndexedMediaCards : List<MediaCard> {
    fun itemKey(index: Int): String
}
internal fun List<MediaCard>.itemKey(index: Int): String =
    if (this is IndexedMediaCards) itemKey(index) else get(index).key

@Composable
internal fun rememberM3UMediaCards(
    source: M3UMediaSource?, series: Boolean, category: String?, sourceName: String,
    onMovie: (Movie) -> Unit, onSeries: (Series) -> Unit, onFailure: (String) -> Unit,
): List<MediaCard>? {
    if (source == null) return null
    val scope = rememberCoroutineScope()
    val movie by rememberUpdatedState(onMovie)
    val showSeries by rememberUpdatedState(onSeries)
    val failure by rememberUpdatedState(onFailure)
    val cards = remember(source.catalog.generation, source.visibilityKey, series, category, sourceName) {
        M3UMediaCards(source, series, category, sourceName, scope, { movie(it) }, { showSeries(it) }, { failure(it) })
    }
    DisposableEffect(cards) { onDispose { cards.close() } }
    return cards
}

/** Stable positional keys allow lazy grids to ask for keys without loading the entire catalogue. */
internal class M3UMediaCards(
    private val source: M3UMediaSource, private val series: Boolean, private val category: String?,
    private val sourceName: String, private val scope: CoroutineScope,
    private val onMovie: (Movie) -> Unit, private val onSeries: (Series) -> Unit,
    private val onFailure: (String) -> Unit,
) : AbstractList<MediaCard>(), IndexedMediaCards {
    companion object { const val PAGE_SIZE = 100; const val MAX_PAGES = 6 }
    override val size = source.count(series, category)
    private val pages = mutableStateMapOf<Int, List<MediaCard>>()
    private val recent = LinkedHashSet<Int>()
    private val jobs = mutableMapOf<Int, Job>()
    private var closed = false
    private val prefix = "m3u:${source.visibilityKey}:${source.catalog.generation}:$series:${category?.length}:${category.orEmpty()}:"
    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)
    override fun itemKey(index: Int) = "$prefix$index"
    override fun get(index: Int): MediaCard {
        require(index in indices)
        request(index / PAGE_SIZE)
        if (index % PAGE_SIZE >= PAGE_SIZE / 2) request(index / PAGE_SIZE + 1)
        return pages[index / PAGE_SIZE]?.getOrNull(index % PAGE_SIZE)
            ?: MediaCard(itemKey(index), AppStrings.get(R.string.media_loading), null, sourceName,
                if (series) CloudMediaKind.SERIES else CloudMediaKind.MOVIE, onClick = { select(index) })
    }
    private suspend fun read(offset: Int, limit: Int): List<MediaCard> = withContext(Dispatchers.IO) {
        if (series) source.series(category, offset, limit).mapIndexed { index, item ->
            MediaCard(itemKey(offset + index), item.name, item.posterUrl, sourceName, CloudMediaKind.SERIES,
                badgeText = AppStrings.plural(R.plurals.media_season_count, item.numSeasons, item.numSeasons),
                onClick = { if (!closed) onSeries(item) })
        } else source.movies(category, offset, limit).mapIndexed { index, item ->
            MediaCard(itemKey(offset + index), item.name, item.posterUrl, sourceName, CloudMediaKind.MOVIE,
                onClick = { if (!closed) onMovie(item) })
        }
    }
    private fun request(page: Int) {
        if (closed || page < 0 || page * PAGE_SIZE >= size) return
        if (page in pages) { recent.remove(page); recent.add(page); return }
        if (page in jobs) return
        jobs.keys.filter { kotlin.math.abs(it - page) >= MAX_PAGES }.forEach { jobs.remove(it)?.cancel() }
        if (jobs.size >= MAX_PAGES) return
        jobs[page] = scope.launch {
            try {
                val loaded = read(page * PAGE_SIZE, PAGE_SIZE)
                if (!closed) {
                    pages[page] = loaded; recent.remove(page); recent.add(page)
                    while (recent.size > MAX_PAGES) pages.remove(recent.first().also { recent.remove(it) })
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { onFailure(error.message ?: AppStrings.get(R.string.media_error_load_list)) }
            finally { if (jobs[page] === currentCoroutineContext()[Job]) jobs.remove(page) }
        }
    }
    private fun select(index: Int) {
        pages[index / PAGE_SIZE]?.getOrNull(index % PAGE_SIZE)?.let { it.onClick(); return }
        scope.launch {
            try { if (!closed) read(index, 1).firstOrNull()?.let { if (!closed) it.onClick() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { onFailure(error.message ?: AppStrings.get(R.string.media_error_load_item)) }
        }
    }
    fun close() { closed = true; jobs.values.toList().forEach { it.cancel() }; jobs.clear(); pages.clear() }
}
