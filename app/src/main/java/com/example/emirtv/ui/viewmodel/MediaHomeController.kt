package com.example.emirtv.ui.viewmodel

import android.util.Log
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.CloudLiveImportMode
import com.example.emirtv.plugin.CloudLiveImportSettings
import com.example.emirtv.plugin.CloudMediaCatalog
import com.example.emirtv.plugin.filterMediaCatalogRows
import com.example.emirtv.plugin.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/** Owns homepage requests; source changes cancel pages and previews together. */
internal class MediaHomeController(
    private val scope: CoroutineScope,
    private val loadRows: suspend (String?, Boolean) -> List<CloudMediaRow> = CloudMediaCatalog::getRows,
    private val loadPage: suspend (CloudMediaRow) -> List<CloudMediaRow> = CloudMediaCatalog::getNextRows,
    private val loadDetails: suspend (CloudMediaItem) -> CloudMediaDetails? = CloudMediaCatalog::loadDetails,
    private val previewRandom: Random = Random.Default,
    private val liveImportModes: () -> Map<String, CloudLiveImportMode> = { CloudLiveImportSettings.modes.value },
) {
    private val _rows = MutableStateFlow<List<CloudMediaRow>>(emptyList())
    val rows = _rows.asStateFlow()
    private val _previews = MutableStateFlow<List<CloudMediaDetails>>(emptyList())
    val previews = _previews.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _loadingRows = MutableStateFlow<Set<String>>(emptySet())
    val loadingRows = _loadingRows.asStateFlow()
    private val _rowErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val rowErrors = _rowErrors.asStateFlow()
    private val _morePreviews = MutableStateFlow(false)
    val morePreviews = _morePreviews.asStateFlow()
    private var generation = 0L
    private var homeJob: Job? = null
    private var previewJob: Job? = null
    private data class PageKey(val providerId: String?, val request: CloudMediaPageRequest)
    private val pageJobs = mutableMapOf<PageKey, Job>()
    private var candidates = emptyList<CloudMediaItem>()
    private val previewedIds = mutableSetOf<String>()

    fun load(providerId: String?, forceRefresh: Boolean = false) {
        clear()
        if (providerId == null) return
        val version = generation
        _loading.value = true
        homeJob = scope.launch {
            try {
                val loaded = filterMediaCatalogRows(loadRows(providerId, forceRefresh), liveImportModes())
                if (version != generation) return@launch
                _rows.value = loaded
                // Match Cloudstream's group shuffle, deduplication and final title shuffle.
                candidates = loaded.shuffled(previewRandom).filter { it.items.isNotEmpty() }
                    .flatMap { it.items }.distinctBy { it.id }.shuffled(previewRandom)
                _morePreviews.value = candidates.isNotEmpty()
                loadPreviews(3)
            } catch (timeout: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (version == generation) _error.value = AppStrings.get(R.string.vm_home_timeout)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (version == generation) _error.value = failure.localizedMessage ?: AppStrings.get(R.string.vm_home_catalog_failed)
            } finally {
                if (version == generation) _loading.value = false
            }
        }
    }

    fun loadMorePreviews() = loadPreviews(1)

    private fun loadPreviews(count: Int) {
        if (previewJob?.isActive == true) return
        val version = generation
        val batch = candidates.filterNot { it.id in previewedIds }.take(count)
        if (batch.isEmpty()) return
        previewJob = scope.launch {
            val loaded = coroutineScope {
                batch.map { item ->
                    async {
                        try {
                            // Homepage needs metadata only; episode lists belong to the details screen.
                            loadDetails(item)?.copy(episodes = emptyList(), playbackData = null)
                                ?: CloudMediaDetails(item, null, item.year, null, emptyList())
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (unsupported: NotImplementedError) {
                            Log.w("MediaHome", "Kaynak önizleme ayrıntılarını desteklemiyor.")
                            CloudMediaDetails(item, null, item.year, null, emptyList())
                        } catch (failure: Exception) {
                            Log.w("MediaHome", "Önizleme yüklenemedi: ${failure::class.java.simpleName}")
                            CloudMediaDetails(item, null, item.year, null, emptyList())
                        }
                    }
                }.awaitAll()
            }
            if (version == generation) {
                _previews.value += loaded
                previewedIds += batch.map { it.id }
                _morePreviews.value = candidates.any { it.id !in previewedIds }
            }
        }
    }

    fun loadMore(rowId: String) {
        val row = _rows.value.firstOrNull { it.id == rowId } ?: return
        val request = row.request ?: return
        if (!row.hasNext) return
        val requestId = PageKey(row.items.firstOrNull()?.providerId, request)
        if (pageJobs[requestId]?.isActive == true) return
        val version = generation
        val relatedIds = _rows.value.filter {
            it.request == request && it.items.firstOrNull()?.providerId == row.items.firstOrNull()?.providerId
        }.map { it.id }.toSet()
        _loadingRows.value += relatedIds
        _rowErrors.value -= relatedIds
        pageJobs[requestId] = scope.launch {
            try {
                val incoming = filterMediaCatalogRows(loadPage(row), liveImportModes())
                if (version != generation) return@launch
                val byId = incoming.associateBy { it.id }
                val existingIds = _rows.value.map { it.id }.toSet()
                _rows.value = _rows.value.map { current ->
                    val addition = byId[current.id]
                    when {
                        addition != null -> {
                            val merged = (current.items + addition.items).distinctBy { it.id }
                            addition.copy(
                                items = merged,
                                hasNext = addition.hasNext && merged.size > current.items.size,
                            )
                        }
                        current.id in relatedIds -> current.copy(page = row.page + 1, hasNext = false)
                        else -> current
                    }
                } + incoming.filter { it.id !in existingIds }
                // Do not reshuffle the established queue when a category gains another page.
                val candidateIds = candidates.mapTo(mutableSetOf()) { it.id }
                candidates += _rows.value.flatMap { it.items }
                    .filter { candidateIds.add(it.id) }.shuffled(previewRandom)
                _morePreviews.value = candidates.any { it.id !in previewedIds }
            } catch (timeout: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (version == generation) _rowErrors.value += relatedIds.associateWith {
                    AppStrings.get(R.string.vm_home_timeout)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (version == generation) _rowErrors.value += relatedIds.associateWith {
                    failure.localizedMessage ?: AppStrings.get(R.string.vm_home_next_page_failed)
                }
            } finally {
                if (version == generation) _loadingRows.value -= relatedIds
            }
        }
    }

    fun clear() {
        generation++
        homeJob?.cancel()
        previewJob?.cancel()
        pageJobs.values.forEach { it.cancel() }
        pageJobs.clear()
        _rows.value = emptyList()
        _previews.value = emptyList()
        _error.value = null
        _loading.value = false
        _loadingRows.value = emptySet()
        _rowErrors.value = emptyMap()
        _morePreviews.value = false
        candidates = emptyList()
        previewedIds.clear()
    }
}
