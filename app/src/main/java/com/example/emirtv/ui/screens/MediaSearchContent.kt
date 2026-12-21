package com.example.emirtv.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.first
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.R
import com.example.emirtv.data.local.MediaSearchHistoryStore
import com.example.emirtv.data.local.MediaSearchPreferencesStore
import com.example.emirtv.model.Channel
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series
import com.example.emirtv.plugin.CloudMediaCatalog
import com.example.emirtv.plugin.PluginManager
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaSearchProvider
import com.example.emirtv.ui.components.VodPosterCard
import com.example.emirtv.ui.components.trackTvQuickNavigationFocus
import com.example.emirtv.ui.viewmodel.MediaCatalogKeys
import com.example.emirtv.ui.viewmodel.MediaCatalogNavigationState
import com.example.emirtv.ui.viewmodel.MediaFocusKeys
import com.example.emirtv.ui.viewmodel.MediaScrollOffset
import com.example.emirtv.ui.viewmodel.MediaSearchScope
import com.example.emirtv.ui.viewmodel.MediaSearchUiState

private sealed interface SearchCardTarget {
    data class Cloud(val item: CloudMediaItem) : SearchCardTarget
    data class IptvMovie(val movie: Movie) : SearchCardTarget
    data class IptvSeries(val series: Series) : SearchCardTarget
    data class IptvChannel(val channel: Channel) : SearchCardTarget
}

private data class SearchResultCard(
    val tag: String,
    val title: String,
    val posterUrl: String?,
    val subtitle: String?,
    val filterBucket: MediaSearchFilter,
    val horizontalImage: Boolean = false,
    val posterHeaders: Map<String, String> = emptyMap(),
    val year: String? = null,
    val rating: String? = null,
    val quality: String? = null,
    val target: SearchCardTarget,
)

private data class SearchDisplayRow(
    val sourceId: String,
    val sourceName: String,
    val cards: List<SearchResultCard>,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MediaSearchContent(
    isTv: Boolean,
    state: MediaSearchUiState,
    activeExtensionName: String?,
    onQueryChange: (String) -> Unit,
    onScopeChange: (MediaSearchScope) -> Unit,
    onSubmit: () -> Unit,
    onDismissResults: () -> Unit = {},
    onCloudClick: (CloudMediaItem) -> Unit,
    contentFocusRequester: FocusRequester,
    selectedNavFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    onOpenSources: (() -> Unit)? = null,
    historyStore: MediaSearchHistoryStore? = null,
    providerOptions: List<CloudMediaSearchProvider>? = null,
    preferencesStore: MediaSearchPreferencesStore? = null,
    hasIptvSource: Boolean = false,
    onMovieClick: (Movie) -> Unit = {},
    onSeriesClick: (Series) -> Unit = {},
    onChannelClick: (Channel) -> Unit = {},
    navigationState: MediaCatalogNavigationState = MediaCatalogNavigationState(),
    onUpdateNavigationState: ((MediaCatalogNavigationState) -> MediaCatalogNavigationState) -> Unit = {},
    onConsumeRestoreFocus: () -> Unit = {},
    isModalDialogOpen: Boolean = false,
) {
    val context = LocalContext.current
    val store = remember(context, historyStore) {
        historyStore ?: MediaSearchHistoryStore(
            context.getSharedPreferences(MediaSearchHistoryStore.PREFERENCES_NAME, Context.MODE_PRIVATE),
        )
    }
    var history by remember(store) { mutableStateOf(store.read()) }
    // Eski tercihte belirli eklenti kaydı kaldıysa kullanılmayan referans temizlenir.
    val selectionStore = remember(context, preferencesStore) { preferencesStore }
    val providerVersion = PluginManager.getProvidersVersion()
    val providers = providerOptions ?: remember(providerVersion) { CloudMediaCatalog.availableSearchProviders() }
    val totalSearchableSources = providers.size + if (hasIptvSource) 1 else 0
    val currentSourceName = activeExtensionName?.takeIf { it.isNotBlank() }
    val canChooseScope = currentSourceName != null && totalSearchableSources > 1

    val initialFilter = MediaSearchFilter.entries.firstOrNull { it.name == navigationState.searchFilterName } ?: MediaSearchFilter.ALL
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    var submittedQuery by rememberSaveable {
        mutableStateOf(navigationState.searchSubmittedQuery ?: state.query.takeIf { state.hasSearched })
    }
    var resultsDismissed by rememberSaveable { mutableStateOf(false) }
    var showScopePicker by remember { mutableStateOf(false) }
    var pendingQuery by rememberSaveable { mutableStateOf("") }
    var restoreFocusOnClose by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val submitFocusRequester = remember { FocusRequester() }
    val widenFocusRequester = remember { FocusRequester() }
    val filterRequesters = remember { List(MediaSearchFilter.entries.size) { FocusRequester() } }
    val firstContentRequester = remember { FocusRequester() }
    val clearHistoryFocusRequester = remember { FocusRequester() }
    val restoredFocusRequester = remember { FocusRequester() }
    val searchColumnState = rememberLazyListState(
        initialFirstVisibleItemIndex = navigationState.searchScroll.index,
        initialFirstVisibleItemScrollOffset = navigationState.searchScroll.offset,
    )
    val rowListStates = remember { mutableMapOf<String, LazyListState>() }

    LaunchedEffect(state.hasSearched, state.isLoading, state.query) {
        if (!state.hasSearched) {
            resultsDismissed = false
        } else if (!resultsDismissed && state.query.trim().length >= 2) {
            val clean = state.query.trim()
            submittedQuery = clean
            onUpdateNavigationState { it.copy(searchSubmittedQuery = clean) }
        }
    }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(showScopePicker, isWindowFocused) {
        if (!showScopePicker && restoreFocusOnClose) {
            runCatching { submitFocusRequester.requestFocus() }
            if (isWindowFocused) {
                withFrameNanos { }
                runCatching { submitFocusRequester.requestFocus() }
                restoreFocusOnClose = false
            }
        }
    }

    val trimmedQuery = state.query.trim()
    val showingSearch = state.hasSearched && !resultsDismissed && trimmedQuery.length >= 2 && trimmedQuery == submittedQuery
    val matchingHistory = remember(history, trimmedQuery) {
        if (trimmedQuery.isBlank()) history
        else {
            val prefixMatches = history.filter { it.startsWith(trimmedQuery, ignoreCase = true) }
            val substringMatches = history.filter {
                !it.startsWith(trimmedQuery, ignoreCase = true) && it.contains(trimmedQuery, ignoreCase = true)
            }
            prefixMatches + substringMatches
        }
    }

    val movieSubtitleLabel = stringResource(R.string.media_kind_movie)
    val seriesSubtitleLabel = stringResource(R.string.media_kind_series)
    val liveTvSubtitleLabel = stringResource(R.string.home_live_tv)
    val allSourceRows = remember(
        showingSearch,
        state.providerResults,
        state.iptvResult,
        movieSubtitleLabel,
        seriesSubtitleLabel,
        liveTvSubtitleLabel,
    ) {
        if (!showingSearch) emptyList() else buildList {
            state.providerResults.forEach { provider ->
                if (provider.items.isNotEmpty()) {
                    add(
                        SearchDisplayRow(
                            sourceId = "cloud:${provider.providerId}",
                            sourceName = provider.providerName,
                            cards = provider.items.map { item ->
                                val bucket = MediaSearchFilter.entries.firstOrNull { it.type == item.contentType }
                                    ?: MediaSearchFilter.OTHER
                                val isLive = (item.catalogKind ?: item.kind) == com.example.emirtv.plugin.model.CloudMediaKind.LIVE ||
                                    bucket == MediaSearchFilter.LIVE
                                SearchResultCard(
                                    tag = "media_search_result_" + ("search:" + item.id).hashCode(),
                                    title = item.title,
                                    posterUrl = item.posterUrl,
                                    subtitle = item.providerName,
                                    filterBucket = bucket,
                                    horizontalImage = isLive,
                                    posterHeaders = item.posterHeaders,
                                    year = item.year?.toString(),
                                    rating = item.rating,
                                    quality = item.quality,
                                    target = SearchCardTarget.Cloud(item),
                                )
                            }.distinctBy(SearchResultCard::tag),
                        )
                    )
                }
            }
            state.iptvResult?.let { iptv ->
                val cards = buildList {
                    iptv.movies.forEach { m ->
                        add(
                            SearchResultCard(
                                tag = "media_search_result_" + ("movie:" + m.id).hashCode(),
                                title = m.name,
                                posterUrl = m.posterUrl,
                                subtitle = movieSubtitleLabel,
                                filterBucket = MediaSearchFilter.MOVIES,
                                year = m.year,
                                rating = m.rating,
                                target = SearchCardTarget.IptvMovie(m),
                            )
                        )
                    }
                    iptv.series.forEach { s ->
                        add(
                            SearchResultCard(
                                tag = "media_search_result_" + ("series:" + s.id).hashCode(),
                                title = s.name,
                                posterUrl = s.posterUrl,
                                subtitle = seriesSubtitleLabel,
                                filterBucket = MediaSearchFilter.SERIES,
                                year = s.year,
                                rating = s.rating,
                                target = SearchCardTarget.IptvSeries(s),
                            )
                        )
                    }
                    iptv.channels.forEach { ch ->
                        add(
                            SearchResultCard(
                                tag = "media_search_result_" + ("channel:" + ch.id).hashCode(),
                                title = ch.name,
                                posterUrl = ch.logoUrl,
                                subtitle = ch.category.ifBlank { liveTvSubtitleLabel },
                                filterBucket = MediaSearchFilter.LIVE,
                                horizontalImage = true,
                                target = SearchCardTarget.IptvChannel(ch),
                            )
                        )
                    }
                }
                if (cards.isNotEmpty()) {
                    add(SearchDisplayRow("iptv:${iptv.sourceId}", iptv.sourceName, cards.distinctBy(SearchResultCard::tag)))
                }
            }
        }
    }

    val allCards = remember(allSourceRows) { allSourceRows.flatMap { it.cards } }
    val countsByFilter = remember(allCards) {
        MediaSearchFilter.entries.associateWith { f ->
            if (f == MediaSearchFilter.ALL) allCards.size else allCards.count { it.filterBucket == f }
        }
    }
    val visibleFilters = if (!showingSearch || allCards.isEmpty()) emptyList() else MediaSearchFilter.entries.filter {
        (countsByFilter[it] ?: 0) > 0
    }
    val effectiveFilter = filter.takeIf { it in visibleFilters } ?: MediaSearchFilter.ALL
    val resultRows = remember(showingSearch, allSourceRows, effectiveFilter) {
        if (!showingSearch) emptyList() else allSourceRows.mapNotNull { row ->
            val filtered = if (effectiveFilter == MediaSearchFilter.ALL) row.cards
            else row.cards.filter { it.filterBucket == effectiveFilter }
            if (filtered.isEmpty()) null else row.copy(cards = filtered)
        }
    }
    val visibleCount = resultRows.sumOf { it.cards.size }
    val showWidenAction = showingSearch && state.scope == MediaSearchScope.SELECTED_EXTENSION && totalSearchableSources > 1 && !state.isLoading
    val showRetryAction = showingSearch && !state.isLoading && resultRows.isEmpty() && state.resultCount == 0 && state.failedProviderCount > 0
    val hasClearHistoryButton = !showingSearch && matchingHistory.isNotEmpty() && state.query.isBlank()
    val hasFocusableContent = resultRows.isNotEmpty() ||
        (!showingSearch && matchingHistory.isNotEmpty()) ||
        (showingSearch && resultRows.isEmpty() && (showWidenAction || showRetryAction))
    val downFromToolbar = when {
        visibleFilters.isNotEmpty() -> filterRequesters[effectiveFilter.ordinal]
        hasFocusableContent -> firstContentRequester
        else -> null
    }
    val submitDownFromToolbar = if (hasClearHistoryButton) clearHistoryFocusRequester else downFromToolbar

    fun executeSearch(query: String, targetScope: MediaSearchScope) {
        val clean = query.trim()
        if (showScopePicker) restoreFocusOnClose = true
        showScopePicker = false
        resultsDismissed = false
        filter = MediaSearchFilter.ALL
        if (state.scope != targetScope) onScopeChange(targetScope)
        if (clean != state.query) onQueryChange(clean)
        if (clean.length >= 2) {
            submittedQuery = clean
            history = store.record(clean)
        }
        onUpdateNavigationState {
            it.copy(
                searchSubmittedQuery = clean.takeIf { c -> c.length >= 2 },
                searchFilterName = MediaSearchFilter.ALL.name,
                searchScroll = MediaScrollOffset(),
                searchRowScrolls = emptyMap(),
            )
        }
        keyboard?.hide()
        onSubmit()
    }

    fun triggerSearch(query: String = state.query) {
        val clean = query.trim()
        if (clean.length < 2) return
        if (canChooseScope) {
            if (query != state.query) onQueryChange(query)
            pendingQuery = clean
            keyboard?.hide()
            showScopePicker = true
        } else {
            val singleScope = if (currentSourceName != null) MediaSearchScope.SELECTED_EXTENSION else MediaSearchScope.ALL_EXTENSIONS
            executeSearch(clean, singleScope)
        }
    }

    fun widenSearchToAllSources() {
        if (isTv) runCatching { submitFocusRequester.requestFocus() }
        executeSearch(state.query, MediaSearchScope.ALL_EXTENSIONS)
    }

    BackHandler(enabled = showingSearch && !showScopePicker) {
        resultsDismissed = true
        submittedQuery = null
        filter = MediaSearchFilter.ALL
        onDismissResults()
        onUpdateNavigationState { it.copy(searchSubmittedQuery = null, searchFilterName = MediaSearchFilter.ALL.name) }
        runCatching { contentFocusRequester.requestFocus() }
    }

    val restoreTargetKey = navigationState.lastOpenedTargetKey?.takeIf {
        navigationState.selectedKey == MediaCatalogKeys.SEARCH && it.startsWith("search:")
    }
    val restoreLocation = remember(restoreTargetKey, resultRows) {
        if (restoreTargetKey == null) null
        else {
            var found: Triple<Int, String, Int>? = null
            for (rIdx in resultRows.indices) {
                val r = resultRows[rIdx]
                val cIdx = r.cards.indexOfFirst { MediaFocusKeys.searchResult(r.sourceId, it.tag) == restoreTargetKey }
                if (cIdx >= 0) {
                    found = Triple(rIdx, r.sourceId, cIdx)
                    break
                }
            }
            found
        }
    }

    RestoreCatalogCardFocusEffect(
        restoreFocusPending = navigationState.restoreFocusPending && navigationState.selectedKey == MediaCatalogKeys.SEARCH &&
            restoreTargetKey != null,
        targetKey = restoreTargetKey,
        shouldRestoreHere = restoreLocation != null,
        isDataLoading = state.isLoading,
        isModalDialogOpen = isModalDialogOpen,
        focusRequester = restoredFocusRequester,
        fallbackFocusRequester = if (isTv) firstContentRequester else null,
        scrollBeforeFocus = {
            restoreLocation?.let { (rIdx, srcId, cIdx) ->
                ensureLazyListItemVisible(searchColumnState, rIdx)
                withFrameNanos { }
                rowListStates[srcId]?.let { ensureLazyListItemVisible(it, cIdx) }
            }
        },
        onConsumed = onConsumeRestoreFocus,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTv) 26.dp else 12.dp, vertical = if (isTv) 18.dp else 10.dp)
            .testTag("media_search_panel"),
    ) {
        MediaSearchToolbar(
            isTv = isTv,
            query = state.query,
            loading = state.isLoading && showingSearch,
            onQueryChange = { next ->
                if (next != state.query) {
                    resultsDismissed = true
                    submittedQuery = null
                    filter = MediaSearchFilter.ALL
                    onUpdateNavigationState { it.copy(searchSubmittedQuery = null, searchFilterName = MediaSearchFilter.ALL.name) }
                }
                onQueryChange(next)
            },
            onSubmit = { triggerSearch() },
            inputFocus = contentFocusRequester,
            submitFocus = submitFocusRequester,
            downFocus = downFromToolbar,
            submitDownFocus = submitDownFromToolbar,
            topFocus = topBarFocusRequester,
            navFocus = selectedNavFocusRequester,
        )

        if (visibleFilters.isNotEmpty()) {
            Spacer(Modifier.height(if (isTv) 12.dp else 10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    visibleFilters.forEachIndexed { index, item ->
                        val itemCount = countsByFilter[item] ?: 0
                        val chipLabel = stringResource(
                            R.string.search_filter_count_format,
                            stringResource(item.labelResId),
                            itemCount,
                        )
                        MediaSearchAction(
                            isTv = isTv,
                            label = chipLabel,
                            onClick = {
                                filter = item
                                onUpdateNavigationState { it.copy(searchFilterName = item.name) }
                            },
                            selected = effectiveFilter == item,
                            compact = true,
                            modifier = Modifier
                                .focusRequester(filterRequesters[item.ordinal])
                                .focusProperties {
                                    up = contentFocusRequester
                                    left = if (index == 0) selectedNavFocusRequester else filterRequesters[visibleFilters[index - 1].ordinal]
                                    if (index < visibleFilters.lastIndex) right = filterRequesters[visibleFilters[index + 1].ordinal]
                                    else if (showWidenAction) right = widenFocusRequester
                                    if (hasFocusableContent) down = firstContentRequester
                                }.testTag("media_search_filter_" + item.name),
                        )
                    }
                }
                if (showWidenAction && (isTv)) {
                    MediaSearchAction(
                        isTv = isTv,
                        label = stringResource(R.string.search_widen_all_sources),
                        onClick = { widenSearchToAllSources() },
                        lineIcon = "globe",
                        compact = true,
                        modifier = Modifier
                            .focusRequester(widenFocusRequester)
                            .focusProperties {
                                up = contentFocusRequester
                                left = filterRequesters[visibleFilters.last().ordinal]
                                if (hasFocusableContent) down = firstContentRequester
                            }.testTag("media_search_widen_search"),
                    )
                }
            }
        }

        if (showingSearch || matchingHistory.isNotEmpty() || state.query.isNotBlank()) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    top = if (isTv) 12.dp else 10.dp,
                    bottom = if (isTv) 14.dp else 10.dp,
                ),
                color = Color(0xFF162130),
            )
        } else {
            Spacer(Modifier.height(if (isTv) 12.dp else 8.dp))
        }

        if (!showingSearch) {
            MediaSearchHistoryContent(
                isTv = isTv,
                entries = matchingHistory,
                isFiltering = state.query.isNotBlank(),
                onSearch = { query ->
                    runCatching { submitFocusRequester.requestFocus() }
                    triggerSearch(query)
                },
                onRemove = { query ->
                    if (isTv) runCatching { contentFocusRequester.requestFocus() }
                    history = store.remove(query)
                },
                onClear = {
                    if (isTv) runCatching { contentFocusRequester.requestFocus() }
                    history = store.clear()
                },
                firstFocusRequester = firstContentRequester,
                upFocusRequester = contentFocusRequester,
                navFocusRequester = selectedNavFocusRequester,
                clearFocusRequester = clearHistoryFocusRequester,
                clearUpFocusRequester = submitFocusRequester,
                modifier = Modifier.weight(1f),
            )
        } else {
            val failedProvidersText = if (state.failedProviderCount > 0) {
                pluralStringResource(
                    R.plurals.search_providers_failed,
                    state.failedProviderCount,
                    state.failedProviderCount,
                )
            } else null
            val unsupportedProvidersText = if (state.unsupportedProviderCount > 0) {
                pluralStringResource(
                    R.plurals.search_providers_unsupported,
                    state.unsupportedProviderCount,
                    state.unsupportedProviderCount,
                )
            } else null
            val failures = listOfNotNull(failedProvidersText, unsupportedProvidersText).joinToString(" · ")
            val scopeTag = if (state.scope == MediaSearchScope.SELECTED_EXTENSION && currentSourceName != null) {
                currentSourceName
            } else {
                pluralStringResource(R.plurals.search_source_count, resultRows.size, resultRows.size)
            }
            val status = if (state.isLoading) {
                pluralStringResource(R.plurals.search_results_loading, visibleCount, visibleCount)
            } else {
                pluralStringResource(R.plurals.search_results_summary, visibleCount, visibleCount, scopeTag)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    status,
                    color = Color(0xFFB8C9DC),
                    fontSize = 12.5.sp,
                    modifier = Modifier.weight(1f).testTag("media_search_status"),
                )
                if (showWidenAction && !isTv && visibleFilters.isNotEmpty()) {
                    MediaSearchAction(
                        isTv = false,
                        label = stringResource(R.string.search_filter_all),
                        onClick = { widenSearchToAllSources() },
                        lineIcon = "globe",
                        compact = true,
                        modifier = Modifier.testTag("media_search_widen_search"),
                    )
                }
            }
            if (failures.isNotBlank()) {
                Text(failures, color = Color(0xFF9CAFC5), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
            if (resultRows.isNotEmpty()) {
                val topVisibleRowIndex by remember(resultRows.size) {
                    derivedStateOf {
                        searchColumnState.firstVisibleItemIndex.coerceIn(0, (resultRows.lastIndex).coerceAtLeast(0))
                    }
                }
                LazyColumn(
                    state = searchColumnState,
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp).testTag("media_search_results"),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    itemsIndexed(resultRows, key = { _, row -> row.sourceId }) { rowIndex, row ->
                        val savedRowScroll = remember(row.sourceId) { navigationState.searchRowScrolls[row.sourceId] ?: MediaScrollOffset() }
                        val rowListState = rememberLazyListState(
                            initialFirstVisibleItemIndex = savedRowScroll.index,
                            initialFirstVisibleItemScrollOffset = savedRowScroll.offset,
                        )
                        val isFirstRow = rowIndex == 0
                        val isTopVisibleRow = rowIndex == topVisibleRowIndex
                        val firstVisibleCardIndex by remember(row.cards.size) {
                            derivedStateOf {
                                rowListState.firstVisibleItemIndex.coerceIn(0, (row.cards.lastIndex).coerceAtLeast(0))
                            }
                        }
                        DisposableEffect(row.sourceId, rowListState) {
                            rowListStates[row.sourceId] = rowListState
                            onDispose { rowListStates.remove(row.sourceId) }
                        }
                        Column {
                            Text(
                                "${row.sourceName} · ${row.cards.size}",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (isTv) 16.sp else 14.sp,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            LazyRow(state = rowListState, horizontalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 10.dp)) {
                                itemsIndexed(row.cards, key = { _, card -> card.tag }) { cardIndex, card ->
                                    val firstInRow = cardIndex == 0
                                    val isEntryFocusTarget = isTopVisibleRow && cardIndex == firstVisibleCardIndex
                                    val targetKey = MediaFocusKeys.searchResult(row.sourceId, card.tag)
                                    val isRestoreTarget = targetKey == restoreTargetKey
                                    VodPosterCard(
                                        title = card.title,
                                        posterUrl = card.posterUrl,
                                        isTv = isTv,
                                        onClick = {
                                            when (val target = card.target) {
                                                is SearchCardTarget.Cloud,
                                                is SearchCardTarget.IptvMovie,
                                                is SearchCardTarget.IptvSeries -> {
                                                    val capturedRows = rowListStates.mapValues { (_, st) ->
                                                        MediaScrollOffset(st.firstVisibleItemIndex, st.firstVisibleItemScrollOffset)
                                                    }
                                                    onUpdateNavigationState { state ->
                                                        state.copy(
                                                            selectedKey = MediaCatalogKeys.SEARCH,
                                                            searchSubmittedQuery = submittedQuery,
                                                            searchFilterName = effectiveFilter.name,
                                                            searchScroll = MediaScrollOffset(
                                                                searchColumnState.firstVisibleItemIndex,
                                                                searchColumnState.firstVisibleItemScrollOffset,
                                                            ),
                                                            searchRowScrolls = state.searchRowScrolls + capturedRows,
                                                            lastOpenedTargetKey = targetKey,
                                                            restoreFocusPending = false,
                                                        )
                                                    }
                                                }
                                                is SearchCardTarget.IptvChannel -> Unit
                                            }
                                            when (val target = card.target) {
                                                is SearchCardTarget.Cloud -> onCloudClick(target.item)
                                                is SearchCardTarget.IptvMovie -> onMovieClick(target.movie)
                                                is SearchCardTarget.IptvSeries -> onSeriesClick(target.series)
                                                is SearchCardTarget.IptvChannel -> onChannelClick(target.channel)
                                            }
                                        },
                                        subtitle = card.subtitle?.let { localizedBuiltInCategoryLabel(it) },
                                        horizontalImage = card.horizontalImage,
                                        fitImage = card.horizontalImage && card.filterBucket == MediaSearchFilter.LIVE,
                                        posterHeaders = card.posterHeaders,
                                        year = card.year,
                                        rating = card.rating,
                                        quality = card.quality,
                                        modifier = Modifier
                                            .trackTvQuickNavigationFocus()
                                            .then(if (isEntryFocusTarget) Modifier.focusRequester(firstContentRequester) else Modifier)
                                            .then(if (isRestoreTarget) Modifier.focusRequester(restoredFocusRequester) else Modifier)
                                            .focusProperties {
                                                if (firstInRow) left = selectedNavFocusRequester
                                                if (isFirstRow) {
                                                    up = if (visibleFilters.isNotEmpty()) filterRequesters[effectiveFilter.ordinal]
                                                    else contentFocusRequester
                                                }
                                            }.testTag(card.tag),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val hasFailures = state.failedProviderCount > 0 || state.unsupportedProviderCount > 0
                val message = when {
                    state.isLoading -> stringResource(R.string.search_loading_sources)
                    state.resultCount > 0 -> stringResource(R.string.search_empty_filter_title)
                    hasFailures && !state.message.isNullOrBlank() -> state.message
                    state.scope == MediaSearchScope.SELECTED_EXTENSION && currentSourceName != null ->
                        stringResource(R.string.search_empty_source_title, currentSourceName)
                    else -> state.message ?: stringResource(R.string.search_empty_title)
                }
                val description = when {
                    state.isLoading -> stringResource(R.string.search_loading_description)
                    state.resultCount > 0 -> stringResource(R.string.search_empty_filter_description)
                    showRetryAction && showWidenAction -> stringResource(R.string.search_empty_retry_or_widen_description)
                    showRetryAction -> stringResource(R.string.search_empty_retry_description)
                    showWidenAction -> stringResource(R.string.search_empty_widen_description)
                    else -> stringResource(R.string.search_empty_description)
                }
                val retryFocusRequester = remember { FocusRequester() }
                SearchEmptyState(
                    title = message,
                    description = description,
                    isTv = isTv,
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 10.dp),
                    action = if (showWidenAction || showRetryAction) {
                        {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (showWidenAction) {
                                    MediaSearchAction(
                                        isTv = isTv,
                                        label = stringResource(R.string.search_widen_all_sources),
                                        onClick = { widenSearchToAllSources() },
                                        lineIcon = "globe",
                                        primary = true,
                                        modifier = Modifier
                                            .focusRequester(firstContentRequester)
                                            .focusProperties {
                                                up = contentFocusRequester
                                                left = selectedNavFocusRequester
                                                if (showRetryAction) right = retryFocusRequester
                                            }
                                            .testTag("media_search_widen_search"),
                                    )
                                }
                                if (showRetryAction) {
                                    MediaSearchAction(
                                        isTv = isTv,
                                        label = stringResource(R.string.media_retry),
                                        onClick = { executeSearch(state.query, state.scope) },
                                        icon = Icons.Default.Refresh,
                                        primary = !showWidenAction,
                                        modifier = Modifier
                                            .focusRequester(if (showWidenAction) retryFocusRequester else firstContentRequester)
                                            .focusProperties {
                                                up = contentFocusRequester
                                                left = if (showWidenAction) firstContentRequester else selectedNavFocusRequester
                                            }
                                            .testTag("media_search_retry"),
                                    )
                                }
                            }
                        }
                    } else null,
                )
            }
        }
    }

    if (showScopePicker && currentSourceName != null) {
        val allSubtitle = if (providers.isNotEmpty() && hasIptvSource) {
            stringResource(R.string.search_scope_all_plugins_and_iptv)
        } else if (providers.size > 1) {
            stringResource(R.string.search_scope_all_plugins_count, providers.size)
        } else {
            stringResource(R.string.search_scope_all_sources_subtitle)
        }
        MediaSearchScopeDialog(
            isTv = isTv,
            currentSourceName = currentSourceName,
            allSourcesSubtitle = allSubtitle,
            onSelectCurrent = { executeSearch(pendingQuery, MediaSearchScope.SELECTED_EXTENSION) },
            onSelectAll = { executeSearch(pendingQuery, MediaSearchScope.ALL_EXTENSIONS) },
            onDismiss = {
                restoreFocusOnClose = true
                showScopePicker = false
            },
        )
    }
    selectionStore?.let {}
    onOpenSources?.let {}
}
