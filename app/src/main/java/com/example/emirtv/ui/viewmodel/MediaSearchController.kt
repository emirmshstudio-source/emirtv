package com.example.emirtv.ui.viewmodel

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.CloudMediaCatalog
import com.example.emirtv.plugin.model.CloudMediaProviderSearchResult
import com.example.emirtv.plugin.model.CloudMediaSearchFailure
import com.example.emirtv.plugin.model.IptvMediaSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

sealed interface MediaSearchScope {
    data object SELECTED_EXTENSION : MediaSearchScope
    data object ALL_EXTENSIONS : MediaSearchScope
    data class Providers(val ids: Set<String>) : MediaSearchScope
}

data class MediaSearchUiState(
    val query: String = "",
    val scope: MediaSearchScope = MediaSearchScope.ALL_EXTENSIONS,
    val providerResults: List<CloudMediaProviderSearchResult> = emptyList(),
    val iptvResult: IptvMediaSearchResult? = null,
    val isLoading: Boolean = false,
    val hasSearched: Boolean = false,
    val message: String? = null,
) {
    val resultCount: Int get() = providerResults.sumOf { it.items.size } + (iptvResult?.totalCount ?: 0)
    val failedProviderCount: Int get() = providerResults.count {
        it.failure == CloudMediaSearchFailure.FAILED ||
            it.failure == CloudMediaSearchFailure.TIMED_OUT
    } + if (iptvResult?.failure == CloudMediaSearchFailure.FAILED || iptvResult?.failure == CloudMediaSearchFailure.TIMED_OUT) 1 else 0
    val unsupportedProviderCount: Int get() = providerResults.count {
        it.failure == CloudMediaSearchFailure.UNSUPPORTED
    }
}

internal class MediaSearchController(
    private val coroutineScope: CoroutineScope,
    private val selectedProviderId: () -> String?,
    private val searchSource: (query: String, providerId: String?) -> Flow<CloudMediaProviderSearchResult> =
        { query, providerId -> CloudMediaCatalog.search(query, providerId) },
    private val searchSelectedSources: (String, Set<String>) -> Flow<CloudMediaProviderSearchResult> =
        { query, ids -> CloudMediaCatalog.search(query, providerIds = ids) },
    private val searchIptvSource: (suspend (query: String) -> IptvMediaSearchResult?)? = null,
    private val hasActiveIptvSource: () -> Boolean = { false },
    private val iptvSearchTimeoutMs: Long = 18_000L,
) {
    private val _state = MutableStateFlow(MediaSearchUiState())
    val state: StateFlow<MediaSearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var searchGeneration = 0L

    fun updateQuery(query: String) {
        if (_state.value.query == query) return
        cancelActiveSearch()
        _state.value = clearResultsState(query = query)
    }

    fun dismissResults() {
        cancelActiveSearch()
        _state.value = clearResultsState()
    }

    fun updateScope(scope: MediaSearchScope) {
        if (_state.value.scope == scope) return
        cancelActiveSearch()
        _state.value = clearResultsState(
            scope = if (scope is MediaSearchScope.Providers) scope.copy(ids = scope.ids.toSet()) else scope,
        )
    }

    fun onSelectedProviderChanged() {
        if (_state.value.scope != MediaSearchScope.SELECTED_EXTENSION) return
        cancelActiveSearch()
        _state.value = clearResultsState()
    }

    private fun clearResultsState(
        query: String = _state.value.query,
        scope: MediaSearchScope = _state.value.scope,
    ) = _state.value.copy(
        query = query,
        scope = scope,
        providerResults = emptyList(),
        iptvResult = null,
        isLoading = false,
        hasSearched = false,
        message = null,
    )

    fun submit() {
        val cleanQuery = _state.value.query.trim()
        if (cleanQuery.length < 2) {
            cancelActiveSearch()
            _state.value = _state.value.copy(
                providerResults = emptyList(),
                iptvResult = null,
                isLoading = false,
                hasSearched = true,
                message = AppStrings.get(R.string.vm_search_min_chars),
            )
            return
        }

        val currentScope = _state.value.scope
        val providerId = if (currentScope == MediaSearchScope.SELECTED_EXTENSION) {
            selectedProviderId()
        } else {
            null
        }
        val providerIds = (currentScope as? MediaSearchScope.Providers)?.ids
        if (providerIds != null && providerIds.isEmpty()) {
            cancelActiveSearch()
            _state.value = _state.value.copy(providerResults = emptyList(), iptvResult = null, isLoading = false,
                hasSearched = true, message = AppStrings.get(R.string.vm_search_select_source))
            return
        }
        val searchActiveIptvOnly = currentScope == MediaSearchScope.SELECTED_EXTENSION && providerId == null
        if (searchActiveIptvOnly && (!hasActiveIptvSource() || searchIptvSource == null)) {
            cancelActiveSearch()
            _state.value = _state.value.copy(
                providerResults = emptyList(),
                iptvResult = null,
                isLoading = false,
                hasSearched = true,
                message = AppStrings.get(R.string.vm_search_select_extension),
            )
            return
        }

        cancelActiveSearch()
        val generation = searchGeneration
        val resultsByProvider = linkedMapOf<String, CloudMediaProviderSearchResult>()
        _state.value = _state.value.copy(
            query = cleanQuery,
            providerResults = emptyList(),
            iptvResult = null,
            isLoading = true,
            hasSearched = true,
            message = null,
        )

        searchJob = coroutineScope.launch {
            try {
                var latestIptv: IptvMediaSearchResult? = null
                if (searchActiveIptvOnly) {
                    latestIptv = runIptvSearchSafely(cleanQuery)
                } else {
                    coroutineScope {
                        if (currentScope == MediaSearchScope.ALL_EXTENSIONS && searchIptvSource != null) {
                            launch {
                                val iptv = runIptvSearchSafely(cleanQuery)
                                if (generation == searchGeneration) {
                                    latestIptv = iptv
                                    _state.value = _state.value.copy(
                                        iptvResult = iptv,
                                        message = null,
                                    )
                                }
                            }
                        }
                        val source = if (providerIds != null) searchSelectedSources(cleanQuery, providerIds)
                        else searchSource(cleanQuery, providerId)
                        source.collect { result ->
                            if (generation != searchGeneration) return@collect
                            resultsByProvider[result.providerId] = sanitizeSearchProviderResult(cleanQuery, result)
                            _state.value = _state.value.copy(
                                providerResults = arrangeSearchProviderResults(
                                    query = cleanQuery,
                                    resultsInArrivalOrder = resultsByProvider.values.toList(),
                                    isLoading = true,
                                    hasRelevantIptvResults = (latestIptv?.totalCount ?: 0) > 0,
                                ),
                                message = null,
                            )
                        }
                    }
                }
                if (generation != searchGeneration) return@launch
                val completedResults = arrangeSearchProviderResults(
                    query = cleanQuery,
                    resultsInArrivalOrder = resultsByProvider.values.toList(),
                    isLoading = false,
                    hasRelevantIptvResults = (latestIptv?.totalCount ?: 0) > 0,
                )
                _state.value = _state.value.copy(
                    providerResults = completedResults,
                    iptvResult = latestIptv,
                    isLoading = false,
                    message = completionMessage(completedResults, latestIptv),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation == searchGeneration) {
                    _state.value = _state.value.copy(
                        providerResults = arrangeSearchProviderResults(
                            query = cleanQuery,
                            resultsInArrivalOrder = resultsByProvider.values.toList(),
                            isLoading = false,
                        ),
                        isLoading = false,
                        message = AppStrings.get(R.string.vm_search_failed),
                    )
                }
            }
        }
    }

    private suspend fun runIptvSearchSafely(cleanQuery: String): IptvMediaSearchResult? {
        val search = searchIptvSource ?: return null
        return try {
            withTimeout(iptvSearchTimeoutMs) {
                search.invoke(cleanQuery)
            }
        } catch (cancelled: CancellationException) {
            if (cancelled is TimeoutCancellationException) {
                IptvMediaSearchResult(
                    sourceId = "iptv",
                    sourceName = AppStrings.get(R.string.importer_iptv_playlist_label),
                    failure = CloudMediaSearchFailure.TIMED_OUT,
                )
            } else {
                throw cancelled
            }
        } catch (_: Exception) {
            IptvMediaSearchResult(
                sourceId = "iptv",
                sourceName = AppStrings.get(R.string.importer_iptv_playlist_label),
                failure = CloudMediaSearchFailure.FAILED,
            )
        }
    }

    private fun cancelActiveSearch() {
        searchGeneration++
        searchJob?.cancel()
        searchJob = null
    }

    private fun completionMessage(results: List<CloudMediaProviderSearchResult>, iptv: IptvMediaSearchResult?): String? {
        if (results.sumOf { it.items.size } + (iptv?.totalCount ?: 0) > 0) return null
        if (iptv != null && results.isEmpty()) {
            return if (iptv.failure != null) AppStrings.get(R.string.vm_search_no_results_unresponsive)
            else AppStrings.get(R.string.vm_search_no_results)
        }
        if (results.isEmpty() && iptv == null) return AppStrings.get(R.string.vm_search_no_extensions)
        if (results.all { it.failure == CloudMediaSearchFailure.UNSUPPORTED } && iptv == null) {
            return AppStrings.get(R.string.vm_search_unsupported)
        }
        if (results.any { it.failure != null } || iptv?.failure != null) {
            return AppStrings.get(R.string.vm_search_no_results_partial_error)
        }
        return AppStrings.get(R.string.vm_search_no_results)
    }
}
