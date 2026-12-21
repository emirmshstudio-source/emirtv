package com.example.emirtv.ui.screens

import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import com.example.emirtv.ui.theme.EmirCyan
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.R
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.MainSection
import com.example.emirtv.ui.components.ExtensionSource
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series
import com.example.emirtv.model.VodCategory
import com.example.emirtv.plugin.filterMediaCatalogRow
import com.example.emirtv.plugin.filterMediaCatalogRows
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.plugin.model.CloudMediaRow
import com.example.emirtv.ui.components.FieldLineIcon
import com.example.emirtv.ui.components.LocalTvQuickNavigationExpanded
import com.example.emirtv.ui.components.PlaylistPickerBar
import com.example.emirtv.ui.components.trackTvQuickNavigationFocus
import com.example.emirtv.ui.viewmodel.MediaCatalogNavigationState
import com.example.emirtv.ui.viewmodel.MediaSearchScope
import com.example.emirtv.ui.viewmodel.MediaSearchUiState
import com.example.emirtv.util.onDpadClick

private const val HOME = "home"
private const val SEARCH = "search"
private const val IPTV_MOVIES = "cloud_cat:iptv_movies"
private const val IPTV_SERIES = "cloud_cat:iptv_series"
private const val MOVIE_CATEGORY = "movie_cat:"
private const val SERIES_CATEGORY = "series_cat:"
private val TV_SIDEBAR_COLLAPSED_WIDTH = 64.dp
private val TV_SIDEBAR_EXPANDED_WIDTH = 220.dp

internal data class MediaCard(
    val key: String,
    val title: String,
    val posterUrl: String?,
    val source: String,
    val kind: CloudMediaKind,
    val posterHeaders: Map<String, String> = emptyMap(),
    val year: String? = null,
    val rating: String? = null,
    val quality: String? = null,
    val badgeText: String? = null,
    val backgroundPosterUrl: String? = null,
    val logoUrl: String? = null,
    val plot: String? = null,
    val tags: List<String> = emptyList(),
    val durationMinutes: Int? = null,
    val actors: List<String> = emptyList(),
    val onClick: () -> Unit,
)

internal data class MediaRow(
    val key: String, val title: String, val cards: List<MediaCard>,
    val horizontalImages: Boolean = false, val cloudRow: CloudMediaRow? = null,
)

private data class MediaCategory(val key: String, val title: String, val onSelect: () -> Unit)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun MediaCatalogScreen(
    isTv: Boolean,
    movies: List<Movie>,
    series: List<Series>,
    movieCategories: List<VodCategory>,
    seriesCategories: List<VodCategory>,
    cloudRows: List<CloudMediaRow>,
    continueWatching: List<com.example.emirtv.model.MediaResumeEntry>,
    onContinueWatchingClick: (com.example.emirtv.model.MediaResumeEntry) -> Unit,
    onRestartContinueWatching: ((com.example.emirtv.model.MediaResumeEntry) -> Unit)? = null,
    onOpenContinueWatchingDetails: ((com.example.emirtv.model.MediaResumeEntry) -> Unit)? = null,
    onRemoveContinueWatching: ((com.example.emirtv.model.MediaResumeEntry) -> Unit)? = null,
    onClearAllContinueWatching: (() -> Unit)? = null,
    cloudLoading: Boolean,
    openingFeedback: com.example.emirtv.ui.viewmodel.MediaOpeningFeedback? = null,
    isLoading: Boolean = false,
    previews: List<com.example.emirtv.plugin.model.CloudMediaDetails>,
    morePreviews: Boolean,
    onMorePreviews: () -> Unit,
    loadingRows: Set<String>,
    rowErrors: Map<String, String>,
    homeError: String?,
    onRetryHome: () -> Unit,
    onLoadMore: (String) -> Unit,
    searchState: MediaSearchUiState,
    activeExtensionName: String?,
    onMovieClick: (Movie) -> Unit,
    onSeriesClick: (Series) -> Unit,
    onCloudClick: (CloudMediaItem) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchScopeChange: (MediaSearchScope) -> Unit,
    onSearchSubmit: () -> Unit,
    onSearchDismiss: () -> Unit = {},
    onSearchChannelClick: (com.example.emirtv.model.Channel) -> Unit = {},
    onSelectMovieCategory: (String?) -> Unit,
    onSelectSeriesCategory: (String?) -> Unit,
    onOpenSources: (() -> Unit)?,
    contentFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    selectedNavFocusRequester: FocusRequester = remember { FocusRequester() },
    playlists: List<PlaylistEntity> = emptyList(),
    activePlaylist: PlaylistEntity? = null,
    onSelectPlaylist: ((String) -> Unit)? = null,
    onDeletePlaylist: ((String) -> Unit)? = null,
    extensions: List<ExtensionSource> = emptyList(),
    activeExtensionId: String? = null,
    onSelectExtension: ((String) -> Unit)? = null,
    mediaExcludedPlaylistIds: Set<String> = emptySet(),
    onAddSource: (() -> Unit)? = null,
    onRefreshClick: (() -> Unit)? = null,
    demoPlaylistUrl: String? = null,
    isSourcesFlowActive: Boolean = false,
    liveImportModes: Map<String, com.example.emirtv.plugin.CloudLiveImportMode> = emptyMap(),
    liveImportStatus: Map<String, com.example.emirtv.ui.viewmodel.CloudLiveImportStatus> = emptyMap(),
    onLiveImport: ((CloudMediaRow, com.example.emirtv.plugin.CloudLiveImportMode) -> Unit)? = null,
    m3uSource: com.example.emirtv.data.repository.M3UMediaSource? = null,
    hasBackgroundM3uSource: Boolean = false,
    onM3UFailure: (String) -> Unit = {},
    isModalDialogOpen: Boolean = false,
    navigationState: MediaCatalogNavigationState = MediaCatalogNavigationState(),
    onUpdateNavigationState: ((MediaCatalogNavigationState) -> MediaCatalogNavigationState) -> Unit = {},
    onConsumeRestoreFocus: () -> Unit = {},
) {
    var selectedKey by remember(activeExtensionId, activePlaylist?.id) {
        mutableStateOf(navigationState.selectedKey.ifBlank { HOME })
    }
    LaunchedEffect(navigationState.restoreFocusPending, navigationState.selectedKey, navigationState.lastOpenedTargetKey) {
        if (navigationState.restoreFocusPending) {
            if (selectedKey != navigationState.selectedKey) {
                selectedKey = navigationState.selectedKey
            }
            if (navigationState.lastOpenedTargetKey == null) {
                onConsumeRestoreFocus()
            }
        }
    }
    var focusNavAfterBack by remember(activeExtensionId, activePlaylist?.id) { mutableStateOf(false) }
    var keepFocusOnNav by remember(activeExtensionId, activePlaylist?.id) { mutableStateOf(false) }
    var moveFocusToContentPending by remember(activeExtensionId, activePlaylist?.id) { mutableStateOf(false) }
    var liveSettingsOpenRowId by remember(activeExtensionId, activePlaylist?.id) { mutableStateOf<String?>(null) }
    var pendingHideLiveRowId by remember(activeExtensionId, activePlaylist?.id) { mutableStateOf<String?>(null) }
    var isSidebarFocused by remember { mutableStateOf(false) }
    var isContentFocused by remember { mutableStateOf(false) }
    var pendingSubcategoryFocusOnExpand by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    val homeNavFocusRequester = remember { FocusRequester() }
    val collapsedRailFocusRequester = remember { FocusRequester() }
    var focusedResumeEntry by remember { mutableStateOf<com.example.emirtv.model.MediaResumeEntry?>(null) }
    var restoreNavAfterHistoryClear by remember { mutableStateOf(false) }
    var holdHistoryUntilNavFocus by remember {
        mutableStateOf<List<com.example.emirtv.model.MediaResumeEntry>>(emptyList())
    }
    val removedFocusedEntry = focusedResumeEntry?.takeIf { focused ->
        continueWatching.none { it.target.key == focused.target.key }
    }
    // Keep the focus target attached until focus has moved. Removing it first sends
    // Compose's orphaned focus to the invisible quick-navigation boundary.
    val displayedHistory = when {
        removedFocusedEntry != null -> continueWatching + removedFocusedEntry
        continueWatching.isEmpty() && holdHistoryUntilNavFocus.isNotEmpty() -> holdHistoryUntilNavFocus
        else -> continueWatching
    }
    LaunchedEffect(removedFocusedEntry?.target?.key) {
        if (removedFocusedEntry != null) {
            selectedNavFocusRequester.requestFocus()
            focusedResumeEntry = null
        }
    }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(restoreNavAfterHistoryClear, continueWatching.isEmpty(), isModalDialogOpen, isWindowFocused) {
        if (restoreNavAfterHistoryClear && continueWatching.isEmpty() && !isModalDialogOpen && isWindowFocused) {
            if (requestFocusAfterDialogReturn(selectedNavFocusRequester)) {
                holdHistoryUntilNavFocus = emptyList()
                restoreNavAfterHistoryClear = false
            }
        }
    }

    val context = LocalContext.current
    val dubbedLabel = stringResource(R.string.media_badge_dubbed)
    val subbedLabel = stringResource(R.string.media_badge_subbed)
    val moviesLabel = stringResource(R.string.category_movies)
    val seriesLabel = stringResource(R.string.category_series)
    val cardSourceName = activeExtensionName ?: "IPTV"
    val iptvMovies = rememberM3UMediaCards(m3uSource, false, null, cardSourceName,
        onMovieClick, onSeriesClick, onM3UFailure) ?: movies.map { movie ->
        MediaCard("movie:${movie.id}", movie.name, movie.posterUrl, cardSourceName, CloudMediaKind.MOVIE,
            onClick = { onMovieClick(movie) }, year = movie.year, rating = movie.rating)
    }
    val iptvSeries = rememberM3UMediaCards(m3uSource, true, null, cardSourceName,
        onMovieClick, onSeriesClick, onM3UFailure) ?: series.map { item ->
        MediaCard("series:${item.id}", item.name, item.posterUrl, cardSourceName, CloudMediaKind.SERIES,
            onClick = { onSeriesClick(item) }, year = item.year, rating = item.rating)
    }
    val catalogCloudRows = remember(cloudRows, liveImportModes, liveSettingsOpenRowId) {
        filterMediaCatalogRows(cloudRows, liveImportModes, keepRowId = liveSettingsOpenRowId)
    }
    val cloudCardsByRow = catalogCloudRows.associate { row ->
        row.id to row.items.map { item ->
            MediaCard(
                "cloud:${item.id}", item.title, item.posterUrl,
                item.providerName, item.catalogKind ?: item.kind, onClick = { onCloudClick(item) },
                posterHeaders = item.posterHeaders, year = item.year?.toString(),
                rating = item.rating, quality = item.quality,
                badgeText = listOfNotNull(
                    item.episodeCount?.let { AppStrings.plural(context, R.plurals.media_episode_count, it, it) },
                    item.dubStatuses.takeIf { it.isNotEmpty() }?.joinToString("/") {
                        if (it == "Dubbed") dubbedLabel else subbedLabel
                    },
                ).joinToString(" · ").ifBlank { null },
            )
        }
    }
    val movieRowTitle = activeExtensionName?.let { stringResource(R.string.media_source_movies_row_title, it) }
        ?: stringResource(R.string.media_iptv_movies_row_title)
    val seriesRowTitle = activeExtensionName?.let { stringResource(R.string.media_source_series_row_title, it) }
        ?: stringResource(R.string.media_iptv_series_row_title)
    val rows = buildList {
        if (iptvMovies.isNotEmpty()) add(MediaRow("iptv_movies", movieRowTitle, iptvMovies))
        if (iptvSeries.isNotEmpty()) add(MediaRow("iptv_series", seriesRowTitle, iptvSeries))
        catalogCloudRows.forEach { row ->
            val cards = cloudCardsByRow[row.id].orEmpty()
            if (cards.isNotEmpty()) add(MediaRow(row.id, row.title, cards, row.horizontalImages, row))
        }
    }

    // Kategoriler aktif kaynağa göre dinamik oluşur (sabit değildir)
    val cloudNavigation = remember(catalogCloudRows, moviesLabel, seriesLabel) {
        CloudCatalogNavigation(catalogCloudRows, moviesLabel, seriesLabel)
    }
    val cloudRowsById = remember(catalogCloudRows) { catalogCloudRows.associateBy { it.id } }
    val cloudSelection = cloudNavigation[selectedKey]
    val hasIptvMovies = catalogCloudRows.isEmpty() &&
        ((m3uSource?.count(false) ?: 0) > 0 || movieCategories.isNotEmpty() || movies.isNotEmpty())
    val hasIptvSeries = catalogCloudRows.isEmpty() &&
        ((m3uSource?.count(true) ?: 0) > 0 || seriesCategories.isNotEmpty() || series.isNotEmpty())
    val categories = remember(catalogCloudRows, movieCategories, seriesCategories, hasIptvMovies, hasIptvSeries, moviesLabel, seriesLabel) {
        buildList {
            if (catalogCloudRows.isNotEmpty()) {
                catalogCloudRows.forEach { row ->
                    add(MediaCategory("cloud_cat:${row.id}", row.title) {})
                }
            } else {
                if (hasIptvMovies) add(MediaCategory(IPTV_MOVIES, moviesLabel) { onSelectMovieCategory(null) })
                if (hasIptvSeries) add(MediaCategory(IPTV_SERIES, seriesLabel) { onSelectSeriesCategory(null) })
                movieCategories.forEach { category ->
                    add(MediaCategory("$MOVIE_CATEGORY${category.id}", category.name) {
                        onSelectMovieCategory(category.id)
                    })
                }
                seriesCategories.forEach { category ->
                    add(MediaCategory("$SERIES_CATEGORY${category.id}", category.name) {
                        onSelectSeriesCategory(category.id)
                    })
                }
            }
        }
    }
    // IPTV: Filmler/Diziler sol panelde ayrı bölüm; altında yalnızca seçili bölümün kategorileri görünür.
    val iptvSections = categories.filter { it.key == IPTV_MOVIES || it.key == IPTV_SERIES }
    val sections = if (cloudNavigation.grouped) cloudNavigation.sections.map {
        MediaCategory(it.key, it.title) {}
    } else iptvSections
    val activeCloudGroup = cloudSelection?.let { it.parentKey ?: it.key }
    val activeIptvGroup = when {
        selectedKey == IPTV_MOVIES || selectedKey.startsWith(MOVIE_CATEGORY) -> MOVIE_CATEGORY
        selectedKey == IPTV_SERIES || selectedKey.startsWith(SERIES_CATEGORY) -> SERIES_CATEGORY
        else -> null
    }
    val visibleCategories = when {
        cloudNavigation.grouped && activeCloudGroup != null -> cloudNavigation.children
            .filter { it.parentKey == activeCloudGroup }.map { MediaCategory(it.key, it.title) {} }
        cloudNavigation.grouped -> categories.filter { it.key == selectedKey }
        iptvSections.isNotEmpty() -> categories.filter { activeIptvGroup != null && it.key.startsWith(activeIptvGroup) }
        else -> categories
    }
    val selectedSidebarIndex = when (selectedKey) {
        SEARCH -> 0
        HOME -> 1
        else -> {
            val sectionIndex = sections.indexOfFirst { it.key == selectedKey }
            if (sectionIndex >= 0) 2 + sectionIndex
            else {
                val categoryIndex = visibleCategories.indexOfFirst { it.key == selectedKey }
                if (categoryIndex >= 0) 3 + sections.size + categoryIndex else -1
            }
        }
    }
    val sidebarState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (selectedSidebarIndex > 4) (selectedSidebarIndex - 2).coerceAtLeast(0) else 0,
    )
    var isSourcePickerExpanded by remember { mutableStateOf(false) }
    val isSidebarExpanded = !isTv || (!moveFocusToContentPending && (isSidebarFocused || isSourcePickerExpanded || focusNavAfterBack || keepFocusOnNav))
    val tvSidebarWidth by animateDpAsState(
        targetValue = if (isSidebarExpanded) TV_SIDEBAR_EXPANDED_WIDTH else TV_SIDEBAR_COLLAPSED_WIDTH,
        animationSpec = if (isSourcePickerExpanded) snap() else tween(durationMillis = 160),
        label = "tv_media_sidebar_width",
    )
    val selectedIsSubcategory = visibleCategories.any { it.key == selectedKey }
    val collapsedAnchorKey = when {
        !selectedIsSubcategory -> selectedKey
        activeCloudGroup != null -> activeCloudGroup
        activeIptvGroup == MOVIE_CATEGORY && sections.any { it.key == IPTV_MOVIES } -> IPTV_MOVIES
        activeIptvGroup == SERIES_CATEGORY && sections.any { it.key == IPTV_SERIES } -> IPTV_SERIES
        else -> HOME
    }
    val isSelectedNavVisible by remember(sidebarState, selectedKey, isSidebarExpanded) {
        derivedStateOf {
            val itemKey = if (selectedKey == SEARCH) "media_nav_search" else selectedKey
            sidebarState.layoutInfo.visibleItemsInfo.any { it.key == itemKey }
        }
    }
    val navLeftFocusRequester = when {
        isSelectedNavVisible -> selectedNavFocusRequester
        isTv && !isSidebarExpanded && selectedIsSubcategory -> collapsedRailFocusRequester
        else -> FocusRequester.Default
    }
    LaunchedEffect(selectedKey, selectedSidebarIndex, isContentFocused, isSidebarExpanded) {
        if (isTv && isSidebarExpanded && isContentFocused && selectedSidebarIndex >= 0 && !isSelectedNavVisible) {
            sidebarState.scrollToItem((selectedSidebarIndex - 2).coerceAtLeast(0))
        }
    }
    LaunchedEffect(isSidebarFocused, selectedIsSubcategory, selectedKey) {
        if (isTv && isSidebarFocused && selectedIsSubcategory && pendingSubcategoryFocusOnExpand) {
            pendingSubcategoryFocusOnExpand = false
            if (selectedSidebarIndex >= 0 && !isSelectedNavVisible) {
                sidebarState.scrollToItem((selectedSidebarIndex - 2).coerceAtLeast(0))
            }
            withFrameNanos { }
            runCatching { selectedNavFocusRequester.requestFocus() }
        } else if (!isSidebarFocused && selectedIsSubcategory) {
            pendingSubcategoryFocusOnExpand = true
        } else if (!selectedIsSubcategory) {
            pendingSubcategoryFocusOnExpand = false
        }
    }

    val focusManager = LocalFocusManager.current
    fun select(key: String, moveFocusToContent: Boolean = false, onSelect: () -> Unit = {}) {
        val alreadySelected = selectedKey == key
        moveFocusToContentPending = isTv && moveFocusToContent
        keepFocusOnNav = isTv && !moveFocusToContent && !alreadySelected
        selectedKey = key
        onUpdateNavigationState { it.copy(selectedKey = key, lastOpenedTargetKey = null, restoreFocusPending = false) }
        onSelect()
        if (isTv && alreadySelected && !moveFocusToContent) {
            if (!runCatching { contentFocusRequester.requestFocus(); true }.getOrDefault(false)) {
                focusManager.moveFocus(FocusDirection.Right)
            }
        }
    }

    fun selectHome() = select(HOME) {
        if (!cloudNavigation.grouped) {
            onSelectMovieCategory(null)
            onSelectSeriesCategory(null)
        }
    }

    // Aktif kaynak değiştiğinde veya bir kategori Canlı TV'ye aktarılarak gizlendiğinde Ana Sayfa'ya dön
    LaunchedEffect(categories, cloudNavigation) {
        if (selectedKey != HOME && selectedKey != SEARCH &&
            cloudNavigation[selectedKey] == null && categories.none { it.key == selectedKey }) {
            val rowId = selectedKey.takeIf { it.startsWith("cloud_group:") }
                ?.removePrefix("cloud_group:")?.substringAfter(':', "")
            val fallbackKey = if (rowId != null && rowId in cloudRowsById) "cloud_cat:$rowId" else HOME
            if (isTv) focusNavAfterBack = true
            selectedKey = fallbackKey
            onUpdateNavigationState { it.copy(selectedKey = fallbackKey, lastOpenedTargetKey = null, restoreFocusPending = false) }
        }
    }

    var homeSidebarFocusNonce by remember { mutableStateOf(0) }
    LaunchedEffect(homeSidebarFocusNonce) {
        if (isTv && homeSidebarFocusNonce > 0) {
            if (sidebarState.layoutInfo.visibleItemsInfo.none { it.key == HOME }) {
                sidebarState.scrollToItem(1)
            }
            withFrameNanos { }
            runCatching { selectedNavFocusRequester.requestFocus() }
            focusNavAfterBack = false
        }
    }

    BackHandler(enabled = selectedKey != HOME || (isTv && !isSidebarFocused)) {
        if (selectedKey == HOME) {
            focusNavAfterBack = true
            runCatching { navLeftFocusRequester.requestFocus() }
            homeSidebarFocusNonce++
            return@BackHandler
        }
        // Bir alt kategoriden geri basınca önce bağlı olduğu bölüme dön.
        val parent = when {
            selectedKey.startsWith(MOVIE_CATEGORY) && iptvSections.any { it.key == IPTV_MOVIES } -> IPTV_MOVIES
            selectedKey.startsWith(SERIES_CATEGORY) && iptvSections.any { it.key == IPTV_SERIES } -> IPTV_SERIES
            else -> cloudSelection?.parentKey
        }
        // Bölüm listesi bir an eski kategoriyle görünüp sonra tam listeyle değişiyor.
        // Odak içerikte kalırsa kart kaybolur ve odak hızlı menü sınırına düşer;
        // bu yüzden odak sol paneldeki bölüm düğmesine taşınır.
        if (isTv && (parent != null || cloudSelection != null)) {
            runCatching { navLeftFocusRequester.requestFocus() }
            focusNavAfterBack = true
        }
        when {
            parent == IPTV_MOVIES -> select(IPTV_MOVIES) { onSelectMovieCategory(null) }
            parent == IPTV_SERIES -> select(IPTV_SERIES) { onSelectSeriesCategory(null) }
            parent != null -> select(parent)
            else -> selectHome()
        }
    }

    val hasTvMediaSourcePicker = isTv && (((playlists.isNotEmpty() || extensions.isNotEmpty()) &&
        onSelectPlaylist != null) || onAddSource != null || onRefreshClick != null)

    val sidebarContent: @Composable (Modifier) -> Unit = { sidebarModifier ->
        // Sol Gezinme Paneli: TV'de varsayılan ikon şeridi (64dp), odak alınca üstüne genişler (220dp)
        Column(
            modifier = sidebarModifier
                .fillMaxHeight()
                .background(if (isTv && isSidebarExpanded) Color(0xF50E1522) else Color(0xFF0F1520))
                .onFocusChanged { isSidebarFocused = it.hasFocus }
                .testTag("media_sidebar")
                .padding(
                    horizontal = when {
                        !isTv -> 6.dp
                        isSidebarExpanded -> 10.dp
                        else -> 8.dp
                    },
                    vertical = if (isTv) 12.dp else 8.dp,
                ),
        ) {
            if (hasTvMediaSourcePicker) {
                PlaylistPickerBar(
                    isTv = true,
                    playlists = playlists,
                    activePlaylist = activePlaylist,
                    onSelectPlaylist = onSelectPlaylist ?: {},
                    currentSection = MainSection.MEDIA,
                    extensions = extensions,
                    activeExtensionId = activeExtensionId,
                    onSelectExtension = onSelectExtension,
                    mediaExcludedPlaylistIds = mediaExcludedPlaylistIds,
                    onOpenSources = onAddSource,
                    onRefreshClick = onRefreshClick,
                    capsuleFocusRequester = topBarFocusRequester,
                    downFocusRequester = searchFocusRequester,
                    rightFocusRequester = contentFocusRequester,
                    enabled = !isSourcesFlowActive,
                    fillWidth = true,
                    showLabel = isSidebarExpanded,
                    showDropdownArrow = isSidebarExpanded,
                    onMenuExpandedChange = { isSourcePickerExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.08f))
                )
            }
            LazyColumn(
                state = sidebarState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (isTv) 4.dp else 2.dp)
            ) {
            item(key = "media_nav_search") {
                MediaNavItem(
                    isTv = isTv,
                    title = stringResource(R.string.media_nav_search),
                    showLabel = isSidebarExpanded,
                    key = SEARCH,
                    selectedKey = selectedKey,
                    selectedNavFocusRequester = selectedNavFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    upFocusRequester = topBarFocusRequester,
                    focusRequester = searchFocusRequester,
                    extraFocusRequester = collapsedRailFocusRequester.takeIf { isTv && collapsedAnchorKey == SEARCH },
                    icon = "search"
                ) {
                    select(SEARCH, moveFocusToContent = true)
                }
            }
            item(key = HOME) {
                MediaNavItem(
                    isTv = isTv,
                    title = stringResource(R.string.media_nav_home),
                    showLabel = isSidebarExpanded,
                    key = HOME,
                    selectedKey = selectedKey,
                    selectedNavFocusRequester = selectedNavFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    focusRequester = homeNavFocusRequester,
                    extraFocusRequester = collapsedRailFocusRequester.takeIf { isTv && collapsedAnchorKey == HOME },
                    icon = "home"
                ) {
                    selectHome()
                }
            }

            items(sections, key = MediaCategory::key) { section ->
                val sectionIcon = when {
                    section.key == IPTV_MOVIES || cloudNavigation[section.key]?.kind == CloudMediaKind.MOVIE -> "movie"
                    section.key == IPTV_SERIES || cloudNavigation[section.key]?.kind == CloudMediaKind.SERIES -> "series"
                    else -> "live_tv"
                }
                MediaNavItem(
                    isTv = isTv,
                    title = section.title,
                    showLabel = isSidebarExpanded,
                    key = section.key,
                    selectedKey = selectedKey,
                    // Kategori seçiliyken de ait olduğu bölüm vurgulu kalır.
                    highlighted = activeIptvGroup == MOVIE_CATEGORY && section.key == IPTV_MOVIES ||
                        activeIptvGroup == SERIES_CATEGORY && section.key == IPTV_SERIES ||
                        activeCloudGroup == section.key,
                    selectedNavFocusRequester = selectedNavFocusRequester,
                    contentFocusRequester = contentFocusRequester,
                    extraFocusRequester = collapsedRailFocusRequester.takeIf { isTv && collapsedAnchorKey == section.key },
                    icon = sectionIcon,
                ) {
                    select(section.key, onSelect = section.onSelect)
                }
            }

            if (isSidebarExpanded && visibleCategories.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                    Spacer(Modifier.height(3.dp))
                }
                items(visibleCategories, key = MediaCategory::key) { category ->
                    MediaNavItem(
                        isTv = isTv,
                        title = localizedBuiltInCategoryLabel(category.title),
                        showLabel = true,
                        key = category.key,
                        selectedKey = selectedKey,
                        selectedNavFocusRequester = selectedNavFocusRequester,
                        contentFocusRequester = contentFocusRequester
                    ) {
                        select(category.key, onSelect = category.onSelect)
                    }
                }
            }
            }
        }
    }

    val filteredCards = when {
            selectedKey == SEARCH || selectedKey == HOME -> emptyList()
            cloudSelection != null -> cloudSelection.rowIds.asSequence()
                .flatMap { cloudCardsByRow[it].orEmpty().asSequence() }
                .filter { it.kind == cloudSelection.kind }.distinctBy { it.key }.toList()
            catalogCloudRows.isEmpty() && selectedKey == IPTV_MOVIES -> iptvMovies
            catalogCloudRows.isEmpty() && selectedKey == IPTV_SERIES -> iptvSeries
            m3uSource != null && selectedKey.startsWith("movie_cat:") ->
                rememberM3UMediaCards(m3uSource, false, selectedKey.removePrefix("movie_cat:"), cardSourceName,
                    onMovieClick, onSeriesClick, onM3UFailure).orEmpty()
            m3uSource != null && selectedKey.startsWith("series_cat:") ->
                rememberM3UMediaCards(m3uSource, true, selectedKey.removePrefix("series_cat:"), cardSourceName,
                    onMovieClick, onSeriesClick, onM3UFailure).orEmpty()
            selectedKey.startsWith("cloud_cat:") -> {
                val rowId = selectedKey.removePrefix("cloud_cat:")
                cloudCardsByRow[rowId].orEmpty()
            }
            selectedKey.startsWith("movie_cat:") -> {
                val catId = selectedKey.removePrefix("movie_cat:")
                val matches = movies.filter { it.categoryId == catId }
                if (matches.isNotEmpty()) {
                    matches.map { movie ->
                        MediaCard("movie:${movie.id}", movie.name, movie.posterUrl, cardSourceName, CloudMediaKind.MOVIE,
                            onClick = { onMovieClick(movie) }, year = movie.year, rating = movie.rating)
                    }
                } else emptyList()
            }
            selectedKey.startsWith("series_cat:") -> {
                val catId = selectedKey.removePrefix("series_cat:")
                val matches = series.filter { it.categoryId == catId }
                if (matches.isNotEmpty()) {
                    matches.map { s ->
                        MediaCard("series:${s.id}", s.name, s.posterUrl, cardSourceName, CloudMediaKind.SERIES,
                            onClick = { onSeriesClick(s) }, year = s.year, rating = s.rating)
                    }
                } else emptyList()
            }
            else -> emptyList()
        }

    val selectedRow = (cloudSelection?.rowIds?.singleOrNull()
        ?: selectedKey.takeIf { it.startsWith("cloud_cat:") }?.removePrefix("cloud_cat:"))?.let(cloudRowsById::get)
    val rawSelectedTitle = cloudSelection?.title ?: categories.firstOrNull { it.key == selectedKey }?.title
        ?: rows.firstOrNull { "cloud_cat:${it.key}" == selectedKey }?.title.orEmpty()
    val selectedTitle = localizedBuiltInCategoryLabel(rawSelectedTitle)
    val isHome = selectedKey == HOME

    val mainContent: @Composable (Modifier) -> Unit = { contentModifier ->
        Box(
            modifier = contentModifier
                .fillMaxHeight()
                .onFocusChanged {
                    isContentFocused = it.hasFocus
                    if (it.hasFocus) {
                        keepFocusOnNav = false
                        focusNavAfterBack = false
                    }
                },
        ) {
            if (selectedKey == SEARCH) {
                val activeIsIptvOnly = activePlaylist != null && (
                    !activePlaylist.type.equals("PLUGIN", true) ||
                        com.example.emirtv.plugin.CloudMediaCatalog.availableSearchProviders()
                            .none { it.id.equals(activePlaylist.url, true) }
                    )
                val iptvSourceName = if (activeIsIptvOnly) activePlaylist!!.name
                    else if (hasBackgroundM3uSource || m3uSource != null || movies.isNotEmpty() || series.isNotEmpty()) {
                        stringResource(R.string.media_iptv_playlist)
                    } else null
                MediaSearchContent(
                    isTv = isTv,
                    state = searchState,
                    activeExtensionName = activeExtensionName ?: iptvSourceName,
                    onQueryChange = onSearchQueryChange,
                    onScopeChange = onSearchScopeChange,
                    onSubmit = onSearchSubmit,
                    onDismissResults = onSearchDismiss,
                    onCloudClick = onCloudClick,
                    onMovieClick = onMovieClick,
                    onSeriesClick = onSeriesClick,
                    onChannelClick = onSearchChannelClick,
                    hasIptvSource = iptvSourceName != null,
                    contentFocusRequester = contentFocusRequester,
                    selectedNavFocusRequester = selectedNavFocusRequester,
                    topBarFocusRequester = topBarFocusRequester,
                    navigationState = navigationState,
                    onUpdateNavigationState = onUpdateNavigationState,
                    onConsumeRestoreFocus = onConsumeRestoreFocus,
                    isModalDialogOpen = isModalDialogOpen,
                )
            } else if (isHome && (rows.isNotEmpty() || displayedHistory.isNotEmpty())) {
                MediaHomeScreen(
                    rows = rows,
                    previews = previews,
                    morePreviews = morePreviews,
                    onMorePreviews = onMorePreviews,
                    loadingRows = loadingRows,
                    rowErrors = rowErrors,
                    onLoadMore = onLoadMore,
                    onSeeAll = { rowId ->
                        if (isTv) focusManager.clearFocus(force = true)
                        select(
                            key = cloudRowsById[rowId]?.let(cloudNavigation::destination) ?: "cloud_cat:$rowId",
                            moveFocusToContent = true,
                        )
                    },
                    isTv = isTv,
                    contentFocusRequester = contentFocusRequester,
                    selectedNavFocusRequester = selectedNavFocusRequester,
                    topBarFocusRequester = topBarFocusRequester,
                    continueWatching = displayedHistory,
                    onContinueWatchingClick = onContinueWatchingClick,
                    onRestartContinueWatching = onRestartContinueWatching,
                    onOpenContinueWatchingDetails = onOpenContinueWatchingDetails,
                    onRemoveContinueWatching = onRemoveContinueWatching?.let { remove ->
                        { entry ->
                            focusedResumeEntry = null
                            if (isTv && continueWatching.none { it.target.key != entry.target.key }) {
                                holdHistoryUntilNavFocus = continueWatching
                                restoreNavAfterHistoryClear = true
                            }
                            remove(entry)
                        }
                    },
                    onClearAllContinueWatching = onClearAllContinueWatching?.let { clearAll ->
                        {
                            focusedResumeEntry = null
                            if (isTv) {
                                holdHistoryUntilNavFocus = continueWatching
                                restoreNavAfterHistoryClear = true
                            }
                            clearAll()
                        }
                    },
                    homeError = homeError,
                    onRetryHome = onRetryHome,
                    onResumeFocusChanged = { entry, focused ->
                        if (focused) focusedResumeEntry = entry
                        else if (focusedResumeEntry?.target?.key == entry.target.key) focusedResumeEntry = null
                    },
                    navigationState = navigationState,
                    onUpdateNavigationState = onUpdateNavigationState,
                    onConsumeRestoreFocus = onConsumeRestoreFocus,
                    isModalDialogOpen = isModalDialogOpen,
                    isHomeLoading = cloudLoading || isLoading,
                )
            } else if (!isHome && filteredCards.isNotEmpty()) {
                val liveCategory = selectedRow?.let(com.example.emirtv.plugin.CloudLiveCategory::from)
                val savedLiveMode = liveCategory?.key?.let(liveImportModes::get)
                val allowLiveImport = allowsCloudLiveImport(cloudNavigation.grouped, selectedRow, savedLiveMode)
                key(selectedKey) {
                    MediaCategoryScreen(selectedKey, selectedTitle, filteredCards, selectedRow, isTv,
                        selectedRow?.id in loadingRows, rowErrors[selectedRow?.id], onLoadMore,
                        contentFocusRequester, navLeftFocusRequester, topBarFocusRequester,
                        liveImportModes[liveCategory?.key] ?: com.example.emirtv.plugin.CloudLiveImportMode.AUTO,
                        liveImportStatus[liveCategory?.key] ?: com.example.emirtv.ui.viewmodel.CloudLiveImportStatus(),
                        onLiveImport.takeIf { allowLiveImport },
                        onLiveSettingsVisibleChange = { visible ->
                            if (visible) {
                                pendingHideLiveRowId = null
                                liveSettingsOpenRowId = selectedRow?.id
                                true
                            } else {
                                val row = selectedRow
                                val willHideRow = row != null &&
                                    filterMediaCatalogRow(row, liveImportModes, keepRowId = null) == null
                                if (willHideRow) {
                                    // Odak taşınmadan kategoriyi silmek Compose'un odağını hızlı menü sınırına düşürür.
                                    pendingHideLiveRowId = row.id
                                    false
                                } else {
                                    liveSettingsOpenRowId = null
                                    true
                                }
                            }
                        },
                        navigationState = navigationState,
                        onUpdateNavigationState = onUpdateNavigationState,
                        onConsumeRestoreFocus = onConsumeRestoreFocus,
                        isModalDialogOpen = isModalDialogOpen)
                }
            } else {
                val isSectionLoading = if (isHome) {
                    cloudLoading || (isLoading && rows.isEmpty() && movies.isEmpty() && series.isEmpty())
                } else {
                    (selectedRow != null && selectedRow.id in loadingRows) || (isLoading && filteredCards.isEmpty())
                }

                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isSectionLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("media_catalog_loading_indicator"),
                            color = EmirCyan,
                            strokeWidth = 3.dp
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = if (cloudLoading) {
                                stringResource(R.string.media_loading_plugin_posters)
                            } else {
                                stringResource(R.string.media_loading_content)
                            },
                            color = Color(0xFFE5EEF8),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.media_please_wait),
                            color = Color.LightGray.copy(alpha = 0.7f),
                            fontSize = 12.5.sp
                        )
                    } else if (isHome && homeError != null) {
                        Text(
                            text = stringResource(R.string.media_catalog_load_error, homeError),
                            color = Color.LightGray,
                            fontSize = 17.sp
                        )
                        Spacer(Modifier.height(16.dp))
                        ActionSidebarButton(
                            isTv = isTv,
                            text = stringResource(R.string.media_retry),
                            backgroundColor = Color(0xFF123C56),
                            textColor = Color.White,
                            iconVector = Icons.Default.Refresh,
                            onClick = onRetryHome,
                            modifier = Modifier
                                .focusRequester(contentFocusRequester)
                                .focusProperties { up = topBarFocusRequester; left = navLeftFocusRequester }
                                .testTag("media_home_retry")
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.media_empty_section),
                            color = Color.LightGray,
                            fontSize = 17.sp
                        )
                    }

                    if (onOpenSources != null) {
                        Spacer(Modifier.height(if (isSectionLoading) 24.dp else 16.dp))
                        ActionSidebarButton(
                            isTv = isTv,
                            text = stringResource(R.string.media_add_source),
                            backgroundColor = Color(0xFF123C56),
                            textColor = Color.White,
                            iconVector = Icons.Default.Add,
                            onClick = onOpenSources,
                            modifier = Modifier
                                .width(200.dp)
                                .then(if (homeError == null) Modifier.focusRequester(contentFocusRequester) else Modifier)
                                .focusProperties {
                                    up = if (isHome && homeError != null) contentFocusRequester else topBarFocusRequester
                                    left = navLeftFocusRequester
                                }
                                .testTag("empty_media_action")
                        )
                    }
                }
            }
            val effectiveBanner = openingFeedback ?: if (!isHome && filteredCards.isNotEmpty() && isLoading) {
                com.example.emirtv.ui.viewmodel.MediaOpeningFeedback(stringResource(R.string.media_loading_content))
            } else null
            if (effectiveBanner != null) {
                MediaOpeningFeedbackBanner(
                    feedback = effectiveBanner,
                    isTv = isTv,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = if (isTv) 22.dp else 14.dp),
                )
            }
        }
    }

    if (isTv) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF070A10))) {
            mainContent(Modifier.fillMaxSize().padding(start = TV_SIDEBAR_COLLAPSED_WIDTH))
            if (isSidebarExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = tvSidebarWidth)
                        .background(Color.Black.copy(alpha = 0.42f))
                        .zIndex(1f)
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .zIndex(2f),
            ) {
                sidebarContent(Modifier.width(tvSidebarWidth))
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(
                            if (isSidebarExpanded) Color(0xFF284366) else Color.White.copy(alpha = 0.08f)
                        )
                )
            }
        }
    } else {
        Row(modifier = Modifier.fillMaxSize().background(Color(0xFF070A10))) {
            sidebarContent(Modifier.width(140.dp))
            mainContent(Modifier.weight(1f))
        }
    }

    val isQuickNavigationExpanded = LocalTvQuickNavigationExpanded.current
    val isSelectedKeyValid = selectedKey == HOME || selectedKey == SEARCH ||
        cloudNavigation[selectedKey] != null || categories.any { it.key == selectedKey }
    LaunchedEffect(pendingHideLiveRowId, isWindowFocused) {
        if (pendingHideLiveRowId != null && isWindowFocused) {
            if (isTv) {
                if (sidebarState.layoutInfo.visibleItemsInfo.none { it.key == HOME }) {
                    sidebarState.scrollToItem(1)
                }
                requestFocusAfterDialogReturn(homeNavFocusRequester)
            }
            keepFocusOnNav = isTv
            selectedKey = HOME
            onUpdateNavigationState { it.copy(selectedKey = HOME, lastOpenedTargetKey = null, restoreFocusPending = false) }
            liveSettingsOpenRowId = null
            pendingHideLiveRowId = null
        }
    }
    val latestModalDialogOpen by androidx.compose.runtime.rememberUpdatedState(isModalDialogOpen)
    val latestRestoreFocusPending by androidx.compose.runtime.rememberUpdatedState(
        navigationState.restoreFocusPending && navigationState.lastOpenedTargetKey != null
    )
    LaunchedEffect(selectedKey, rows.isNotEmpty(), movies.isNotEmpty(), series.isNotEmpty(),
        catalogCloudRows.isNotEmpty(), rows.isEmpty() && continueWatching.isNotEmpty(),
        selectedKey == HOME && homeError != null, isSelectedKeyValid, moveFocusToContentPending) {
        val suppressDefaultFocus = latestModalDialogOpen || latestRestoreFocusPending
        if (isTv && !isQuickNavigationExpanded && !suppressDefaultFocus) {
            when {
                !isSelectedKeyValid || pendingHideLiveRowId != null -> Unit
                moveFocusToContentPending -> {
                    moveFocusToContentPending = false
                    keepFocusOnNav = false
                    if (!runCatching { contentFocusRequester.requestFocus(); true }.getOrDefault(false)) {
                        withFrameNanos { }
                        runCatching { contentFocusRequester.requestFocus() }
                    }
                }
                focusNavAfterBack -> {
                    if (sidebarState.layoutInfo.visibleItemsInfo.none { it.key == selectedKey }) {
                        val sectionIndex = sections.indexOfFirst { it.key == selectedKey }
                        if (selectedKey == HOME) sidebarState.scrollToItem(1)
                        else if (sectionIndex >= 0) sidebarState.scrollToItem(sectionIndex + 2)
                    }
                    withFrameNanos { }
                    runCatching { selectedNavFocusRequester.requestFocus() }
                    focusNavAfterBack = false
                    keepFocusOnNav = false
                }
                selectedKey == SEARCH -> {
                    keepFocusOnNav = false
                    runCatching { contentFocusRequester.requestFocus() }
                }
                keepFocusOnNav -> {
                    keepFocusOnNav = false
                    runCatching { selectedNavFocusRequester.requestFocus() }
                }
                isSidebarFocused -> Unit
                else -> {
                    if (!runCatching { contentFocusRequester.requestFocus(); true }.getOrDefault(false)) {
                        withFrameNanos { }
                        runCatching { contentFocusRequester.requestFocus() }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MediaNavItem(
    isTv: Boolean,
    title: String,
    key: String,
    selectedKey: String,
    selectedNavFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    showLabel: Boolean = true,
    upFocusRequester: FocusRequester? = null,
    focusRequester: FocusRequester? = null,
    extraFocusRequester: FocusRequester? = null,
    icon: String? = null,
    emoji: String? = null,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val isFocusTarget = key == selectedKey
    val isSelected = isFocusTarget || highlighted
    val homeFallbackDescription = stringResource(R.string.media_nav_home)
    val itemDescription = if (title.isNotEmpty()) title else if (key == HOME) homeFallbackDescription else key
    if (isTv) {
        var isFocused by remember { mutableStateOf(false) }
        val renderLabel = showLabel && title.isNotEmpty()
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isSelected) Color(0xFF203B5E) else Color.Transparent,
                focusedContainerColor = Color(0xFF28517C)
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            modifier = Modifier
                .fillMaxWidth()
                .trackTvQuickNavigationFocus(isLeftEdge = true)
                .then(if (isFocusTarget) Modifier.focusRequester(selectedNavFocusRequester) else Modifier)
                .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .then(extraFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .onPreviewKeyEvent { event ->
                    if (isTv && event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                        runCatching { contentFocusRequester.requestFocus() }.getOrDefault(false)
                    } else {
                        false
                    }
                }
                .focusProperties {
                    if (upFocusRequester != null) up = upFocusRequester
                }
                .onFocusChanged { isFocused = it.isFocused }
                .border(
                    BorderStroke(
                        width = if (isFocused) 2.dp else 0.dp,
                        color = if (isFocused) EmirFocusBorder else Color.Transparent
                    ),
                    RoundedCornerShape(8.dp)
                )
                .semantics { contentDescription = itemDescription }
                .onDpadClick(onClick)
                .testTag("media_nav_$key")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (!renderLabel) 42.dp else 36.dp)
                    .padding(horizontal = if (renderLabel) 12.dp else 0.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (renderLabel) Arrangement.Start else Arrangement.Center,
            ) {
                if (emoji != null) {
                    Text(
                        text = emoji,
                        fontSize = 15.sp,
                    )
                    if (renderLabel) {
                        Spacer(Modifier.width(8.dp))
                    }
                } else if (icon != null) {
                    FieldLineIcon(
                        icon = icon,
                        tint = if (isSelected || isFocused) Color.White else Color(0xFFACBACB),
                        modifier = Modifier.size(if (renderLabel) 16.dp else 19.dp)
                    )
                    if (renderLabel) {
                        Spacer(Modifier.width(8.dp))
                    }
                }
                if (renderLabel) {
                    Text(
                        text = title,
                        color = if (isSelected || isFocused) Color.White else Color(0xFFACBACB),
                        fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (isSelected) Color(0xFF203B5E) else Color.Transparent)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .semantics { contentDescription = itemDescription }
                .testTag("media_nav_$key")
        ) {
            Row(
                modifier = Modifier.heightIn(min = 30.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (emoji != null) {
                    Text(
                        text = emoji,
                        fontSize = 14.sp,
                    )
                    if (title.isNotEmpty()) {
                        Spacer(Modifier.width(7.dp))
                    }
                } else if (icon != null) {
                    FieldLineIcon(
                        icon = icon,
                        tint = if (isSelected) Color.White else Color(0xFFACBACB),
                        modifier = Modifier.size(14.dp)
                    )
                    if (title.isNotEmpty()) {
                        Spacer(Modifier.width(7.dp))
                    }
                }
                if (title.isNotEmpty()) {
                    Text(
                        text = title,
                        color = if (isSelected) Color.White else Color(0xFFACBACB),
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun MediaOpeningFeedbackBanner(
    feedback: com.example.emirtv.ui.viewmodel.MediaOpeningFeedback,
    isTv: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val containerColor = if (feedback.isError) Color(0xF236181A) else Color(0xEE102133)
    val borderColor = if (feedback.isError) Color(0xFFE57373) else Color(0xFF2B6080)
    val textColor = if (feedback.isError) Color(0xFFFFD6D6) else Color(0xFFE5EEF8)
    Row(
        modifier = modifier
            .widthIn(max = if (isTv) 540.dp else 440.dp)
            .clip(shape)
            .background(containerColor)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(if (feedback.isError) "media_opening_error" else "media_opening_indicator"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (feedback.isError) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = Color(0xFFFF8A80),
                modifier = Modifier.size(18.dp),
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = EmirCyan,
                strokeWidth = 2.dp,
            )
        }
        Text(
            text = feedback.message,
            color = textColor,
            fontSize = if (isTv) 13.5.sp else 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
