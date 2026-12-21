package com.example.emirtv.ui.screens

import com.example.emirtv.ui.theme.EmirFocusBorder
import android.content.res.Configuration
import android.view.KeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.example.emirtv.util.onDpadClick
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.example.emirtv.R
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
// Removed tv grid imports
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.model.*
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.ui.components.AdaptiveChannelCard
import com.example.emirtv.ui.components.ChannelLogoPreloader
import com.example.emirtv.ui.components.PlaylistPickerBar
import com.example.emirtv.ui.components.ExtensionSource
import com.example.emirtv.ui.components.isMediaSourceExcluded
import com.example.emirtv.ui.components.TvQuickNavigationHost
import com.example.emirtv.ui.components.VodPosterCard
import com.example.emirtv.ui.components.trackTvQuickNavigationFocus
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaRow
import com.example.emirtv.ui.viewmodel.MediaSearchScope
import com.example.emirtv.ui.viewmodel.MediaSearchUiState

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    isTv: Boolean,
    currentSection: MainSection = MainSection.LIVE_TV,
    onSectionChange: (MainSection) -> Unit = {},
    // Canlı TV verileri
    categories: List<String> = emptyList(),
    allChannels: List<Channel> = emptyList(),
    channelGuideIndex: ChannelGuideIndex? = null,
    m3uSource: com.example.emirtv.data.repository.M3UChannelSource? = null,
    onChannelLoadFailure: (String) -> Unit = {},
    m3uMediaSource: com.example.emirtv.data.repository.M3UMediaSource? = m3uSource?.media,
    currentChannel: Channel? = null,
    onChannelClick: (Channel) -> Unit = {},
    // Film (VOD) verileri
    movieCategories: List<VodCategory> = emptyList(),
    movies: List<Movie> = emptyList(),
    selectedMovieCategory: String? = null,
    onSelectMovieCategory: (String?) -> Unit = {},
    onMovieClick: (Movie) -> Unit = {},
    // Dizi (Series) verileri
    seriesCategories: List<VodCategory> = emptyList(),
    seriesList: List<Series> = emptyList(),
    selectedSeriesCategory: String? = null,
    onSelectSeriesCategory: (String?) -> Unit = {},
    onSeriesClick: (Series) -> Unit = {},
    cloudMediaRows: List<CloudMediaRow> = emptyList(),
    continueWatching: List<com.example.emirtv.model.MediaResumeEntry> = emptyList(),
    onContinueWatchingClick: (com.example.emirtv.model.MediaResumeEntry) -> Unit = {},
    onRestartContinueWatching: ((com.example.emirtv.model.MediaResumeEntry) -> Unit)? = null,
    onOpenContinueWatchingDetails: ((com.example.emirtv.model.MediaResumeEntry) -> Unit)? = null,
    onRemoveContinueWatching: ((com.example.emirtv.model.MediaResumeEntry) -> Unit)? = null,
    onClearAllContinueWatching: (() -> Unit)? = null,
    cloudMediaLoading: Boolean = false,
    mediaOpeningFeedback: com.example.emirtv.ui.viewmodel.MediaOpeningFeedback? = null,
    isLoading: Boolean = false,
    cloudMediaPreviews: List<com.example.emirtv.plugin.model.CloudMediaDetails> = emptyList(),
    cloudMediaMorePreviews: Boolean = false,
    cloudMediaLoadingRows: Set<String> = emptySet(),
    cloudMediaRowErrors: Map<String, String> = emptyMap(),
    cloudMediaHomeError: String? = null,
    onMoreCloudPreviews: () -> Unit = {},
    onLoadMoreCloudMedia: (String) -> Unit = {},
    onCloudMediaClick: (CloudMediaItem) -> Unit = {},
    mediaSearchState: MediaSearchUiState = MediaSearchUiState(),
    activeMediaExtensionName: String? = null,
    onMediaSearchQueryChange: (String) -> Unit = {},
    onMediaSearchScopeChange: (MediaSearchScope) -> Unit = {},
    onMediaSearchSubmit: () -> Unit = {},
    onMediaSearchDismiss: () -> Unit = {},
    onMediaSearchChannelClick: (Channel) -> Unit = onChannelClick,
    // Genel işlemler
    onRefreshClick: (() -> Unit)? = null,
    onPlaylistsClick: (() -> Unit)? = null,
    isSourcesFlowActive: Boolean = false,
    isModalDialogOpen: Boolean = false,
    playlists: List<PlaylistEntity> = emptyList(),
    activePlaylist: PlaylistEntity? = null,
    onSelectPlaylist: ((String) -> Unit)? = null,
    onDeletePlaylist: ((String) -> Unit)? = null,
    extensions: List<ExtensionSource> = emptyList(),
    activeExtensionId: String? = null,
    onSelectExtension: ((String) -> Unit)? = null,
    mediaExcludedPlaylistIds: Set<String> = emptySet(),
    demoPlaylistUrl: String? = null,
    statusMessage: String? = null,
    infoBarStyle: InfoBarStyle = InfoBarStyle.COMPACT,
    onToggleInfoBarStyle: (() -> Unit)? = null,
    onDismissMenu: (() -> Unit)? = null,
    cloudLiveImportModes: Map<String, com.example.emirtv.plugin.CloudLiveImportMode> = emptyMap(),
    cloudLiveImportStatus: Map<String, com.example.emirtv.ui.viewmodel.CloudLiveImportStatus> = emptyMap(),
    onCloudLiveImport: ((CloudMediaRow, com.example.emirtv.plugin.CloudLiveImportMode) -> Unit)? = null,
    mediaNavigationState: com.example.emirtv.ui.viewmodel.MediaCatalogNavigationState = com.example.emirtv.ui.viewmodel.MediaCatalogNavigationState(),
    onUpdateMediaNavigationState: ((com.example.emirtv.ui.viewmodel.MediaCatalogNavigationState) -> com.example.emirtv.ui.viewmodel.MediaCatalogNavigationState) -> Unit = {},
    onConsumeMediaRestoreFocus: () -> Unit = {},
) {
    val liveSourceKey = activePlaylist?.let { it.id to it.url }
        ?: activeExtensionId?.let { it to it }
        ?: m3uSource?.catalog?.playlistId?.let { it to null }
    val initialCategoryIndex = remember(categories, currentChannel) {
        val cat = currentChannel?.category
        val idx = if (!cat.isNullOrBlank()) categories.indexOf(cat) else 0
        if (idx >= 0) idx else 0
    }
    var selectedLiveCategoryName by remember(liveSourceKey) {
        mutableStateOf(categories.getOrNull(initialCategoryIndex))
    }
    val selectedLiveCategoryIndex = categories.indexOf(selectedLiveCategoryName)
        .takeIf { it >= 0 }
        ?: initialCategoryIndex.coerceIn(0, (categories.size - 1).coerceAtLeast(0))

    LaunchedEffect(categories, selectedLiveCategoryIndex) {
        val resolvedCategory = categories.getOrNull(selectedLiveCategoryIndex)
        if (selectedLiveCategoryName != resolvedCategory) {
            selectedLiveCategoryName = resolvedCategory
        }
    }

    val categoryFocusRequester = remember { FocusRequester() }
    val selectedTabFocusRequester = remember { FocusRequester() }
    val seriesTabFocusRequester = remember { FocusRequester() }
    val sectionContentFocusRequester = remember { FocusRequester() }
    val mediaNavFocusRequester = remember { FocusRequester() }
    val playlistFocusRequester = remember { FocusRequester() }
    val refreshFocusRequester = remember { FocusRequester() }
    val osdStyleFocusRequester = remember { FocusRequester() }
    val playlistPickerFocusRequester = remember { FocusRequester() }
    val hasPlaylistPicker = ((playlists.isNotEmpty() || extensions.isNotEmpty()) &&
        onSelectPlaylist != null) || onPlaylistsClick != null || onRefreshClick != null
    val hasTopBarFocusTarget = hasPlaylistPicker
    val tvTopBarFocusRequester = if (hasPlaylistPicker) {
        playlistPickerFocusRequester
    } else {
        FocusRequester.Cancel
    }
    val categoryListState = rememberLazyListState()
    val channelListState = rememberLazyListState()
    val channelFocusMemory = remember(liveSourceKey) { mutableMapOf<String, String>() }
    val visibleChannelFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var pendingChannelFocusCategoryIndex by remember(liveSourceKey) { mutableIntStateOf(-1) }
    // Dikey telefonda üst bar dardır; durum yazısı ve kayar şerit buna göre davranır.
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val resolvedChannelGuideIndex = remember(channelGuideIndex, allChannels) {
        channelGuideIndex ?: buildChannelGuideIndex(allChannels)
    }
    val categoryCounts = m3uSource?.categoryCounts ?: resolvedChannelGuideIndex.categoryCounts
    val currentCategory = categories.getOrNull(selectedLiveCategoryIndex).orEmpty()
    val pagedCategoryIndex = com.example.emirtv.ui.components.rememberM3UChannelIndex(
        m3uSource, currentCategory.takeUnless { it.isBlank() }, currentChannel, onChannelLoadFailure)
    val currentCategoryIndex = pagedCategoryIndex ?: if (currentCategory.isBlank()) {
        resolvedChannelGuideIndex.allChannels
    } else {
        resolvedChannelGuideIndex.byCategory[currentCategory] ?: EMPTY_CHANNEL_CATEGORY_INDEX
    }
    val channelsToDisplay = currentCategoryIndex.channels
    val activeChannelIndex = remember(currentCategoryIndex, currentChannel) {
        currentChannel?.id?.let(currentCategoryIndex.firstPositionByChannelId::get) ?: 0
    }
    var m3uInitialFocusPending by remember(m3uSource?.generation) {
        mutableStateOf(m3uSource != null && currentChannel != null)
    }
    var sourceEntryFocusPending by remember(liveSourceKey) { mutableStateOf(liveSourceKey != null) }
    fun selectChannelAt(index: Int) {
        val paged = channelsToDisplay as? IndexedChannelList
        if (paged != null) paged.select(index, onChannelClick) else onChannelClick(channelsToDisplay[index])
    }
    fun rememberedChannelIndex(): Int {
        val rememberedUiKey = channelFocusMemory[currentCategory] ?: return activeChannelIndex
        return currentCategoryIndex.positionByUiKey[rememberedUiKey] ?: activeChannelIndex
    }

    val liveGuideScope = rememberCoroutineScope()
    fun focusSelectedCategorySafely() {
        val focusedNow = runCatching { categoryFocusRequester.requestFocus() }.isSuccess
        if (focusedNow || categories.isEmpty()) return
        liveGuideScope.launch {
            val targetIndex = selectedLiveCategoryIndex.coerceIn(categories.indices)
            ensureLazyListItemVisible(
                state = categoryListState,
                index = targetIndex,
                anchorOffset = 1
            )
            withFrameNanos { }
            runCatching { categoryFocusRequester.requestFocus() }
        }
    }

    suspend fun focusChannelAt(index: Int) {
        if (channelsToDisplay.isEmpty()) return
        val targetIndex = index.coerceIn(channelsToDisplay.indices)
        val layout = channelListState.layoutInfo
        val alreadyFullyVisible = layout.viewportEndOffset > 0 && layout.visibleItemsInfo.any { item ->
            item.index == targetIndex && item.offset >= 0 && item.offset + item.size <= layout.viewportEndOffset
        }
        if (!alreadyFullyVisible) {
            val scrollTarget = if (targetIndex <= 4) 0 else maxOf(0, targetIndex - 1)
            channelListState.scrollToItem(scrollTarget)
        }
        snapshotFlow {
            channelListState.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }
        }.first { it }
        withFrameNanos { }
        visibleChannelFocusRequesters[currentCategoryIndex.uiKeys[targetIndex]]?.requestFocus()
    }

    // Restore once on entry. Later anchor updates from channel selection must
    // not reposition the list underneath the user.
    var categoryScrollPending by remember(liveSourceKey, currentCategory, m3uSource?.generation) { mutableStateOf(true) }
    val scrollAnchorReady = m3uSource == null || currentChannel == null ||
        (currentCategory.isNotBlank() && currentChannel.category != currentCategory) ||
        currentChannel.id in currentCategoryIndex.firstPositionByChannelId
    LaunchedEffect(liveSourceKey, currentCategory, m3uSource?.generation, scrollAnchorReady, channelsToDisplay.isNotEmpty()) {
        if (categoryScrollPending && scrollAnchorReady && channelsToDisplay.isNotEmpty()) {
            val targetIndex = rememberedChannelIndex().coerceIn(channelsToDisplay.indices)
            val scrollTarget = if (targetIndex <= 4) 0 else maxOf(0, targetIndex - 1)
            channelListState.scrollToItem(scrollTarget)
            categoryScrollPending = false
        }
    }

    // Canlı TV listesine dönüldüğünde seçili kategoriyi görünür konuma kaydır.
    var categoryListScrollPending by remember(liveSourceKey, currentSection) {
        mutableStateOf(currentSection == MainSection.LIVE_TV)
    }
    LaunchedEffect(
        liveSourceKey,
        currentSection,
        categories,
        isLoading,
        selectedLiveCategoryIndex,
        categoryListScrollPending,
    ) {
        if (!categoryListScrollPending || currentSection != MainSection.LIVE_TV || categories.isEmpty() || isLoading) {
            return@LaunchedEffect
        }
        snapshotFlow {
            val layout = categoryListState.layoutInfo
            layout.totalItemsCount > 0 && layout.visibleItemsInfo.isNotEmpty() && layout.viewportEndOffset > 0
        }.first { it }
        withFrameNanos { }
        ensureLazyListItemVisible(
            state = categoryListState,
            index = selectedLiveCategoryIndex.coerceIn(categories.indices),
            anchorOffset = 1
        )
        categoryListScrollPending = false
    }

    LaunchedEffect(liveSourceKey, isTv, isLoading, currentSection, currentCategory, currentChannel?.id,
        currentChannel?.category, categories, currentCategoryIndex.firstPositionByChannelId) {
        if (sourceEntryFocusPending && isTv && currentSection == MainSection.LIVE_TV && !isLoading) {
            // Playback and the Room-backed guide can reach the UI in separate frames.
            // Do not finish entry against the previous source's category or rows.
            val targetChannel = currentChannel ?: return@LaunchedEffect
            val targetCategory = targetChannel.category.takeIf { it in categories } ?: return@LaunchedEffect
            if (currentCategory != targetCategory) {
                selectedLiveCategoryName = targetCategory
                categoryListScrollPending = true
                return@LaunchedEffect
            }
            if (targetChannel.id !in currentCategoryIndex.firstPositionByChannelId) return@LaunchedEffect
            focusChannelAt(activeChannelIndex)
            sourceEntryFocusPending = false
            m3uInitialFocusPending = false
        }
    }

    LaunchedEffect(pagedCategoryIndex?.firstPositionByChannelId, m3uSource?.generation, currentSection,
        currentCategory, currentChannel?.id, isLoading, sourceEntryFocusPending) {
        if (!sourceEntryFocusPending && !isLoading && m3uInitialFocusPending && isTv && currentSection == MainSection.LIVE_TV &&
            currentChannel?.id in currentCategoryIndex.firstPositionByChannelId) {
            focusChannelAt(rememberedChannelIndex())
            m3uInitialFocusPending = false
        }
    }

    LaunchedEffect(pendingChannelFocusCategoryIndex, selectedLiveCategoryIndex) {
        if (pendingChannelFocusCategoryIndex == selectedLiveCategoryIndex) {
            focusChannelAt(rememberedChannelIndex())
            pendingChannelFocusCategoryIndex = -1
        }
    }

    val suppressDefaultMediaFocus = currentSection == MainSection.MEDIA &&
        (isModalDialogOpen || (mediaNavigationState.restoreFocusPending && mediaNavigationState.lastOpenedTargetKey != null))
    LaunchedEffect(currentSection, isTv) {
        if (isTv) {
            if (currentSection == MainSection.LIVE_TV && channelsToDisplay.isNotEmpty()) {
                if (m3uInitialFocusPending || sourceEntryFocusPending) return@LaunchedEffect
                focusChannelAt(rememberedChannelIndex())
            } else if (!isModalDialogOpen && !suppressDefaultMediaFocus) {
                withFrameNanos { }
                runCatching { sectionContentFocusRequester.requestFocus() }
            }
        }
    }

    TvQuickNavigationHost(
        isTv = isTv,
        currentSection = currentSection,
        onSectionSelected = onSectionChange,
        onSourcesSelected = { onPlaylistsClick?.invoke() },
        isSourcesFlowActive = isSourcesFlowActive,
        isModalDialogOpen = isModalDialogOpen,
        suppressBoundaryFocus = suppressDefaultMediaFocus,
        onInfoBarStyleSelected = onToggleInfoBarStyle,
        infoBarStyle = infoBarStyle,
        fallbackFocusRequester = when (currentSection) {
            MainSection.LIVE_TV -> if (categories.isNotEmpty()) categoryFocusRequester else tvTopBarFocusRequester.takeIf { hasTopBarFocusTarget }
            MainSection.MEDIA -> mediaNavFocusRequester
        },
        activePlaylistName = activePlaylist?.name,
        activeMediaExtensionName = extensions.firstOrNull { it.id == activeExtensionId }?.name
            ?: activePlaylist?.takeUnless { isMediaSourceExcluded(it, mediaExcludedPlaylistIds) }?.name,
    ) {
    if (isTv && currentSection == MainSection.LIVE_TV) {
        // =========================================================================
        // SOL ÇEKMECE REHBERİ + SAĞ KESİNTİSİZ ŞEFFAF CANLI YAYIN
        // =========================================================================
        Row(modifier = Modifier.fillMaxSize()) {
            // 1. SOL ÇEKMECE (Kategoriler + Kanallar; kaynak seçici sol sütunun tepesinde)
            Column(
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight()
            ) {
                val hasLivePlaylistPicker = ((playlists.isNotEmpty() || extensions.isNotEmpty()) &&
                    onSelectPlaylist != null) || onPlaylistsClick != null || onRefreshClick != null

                // Çekmece İçeriği: Sol Kategori + Sağ Kanal Listesi
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color(0xFF080D14).copy(alpha = 0.74f))
                ) {
                    // SOL: KAYNAK SEÇİCİ + KATEGORİLER
                    Column(
                        modifier = Modifier
                            .weight(0.70f)
                            .fillMaxHeight()
                            .background(Color(0xFF070B12).copy(alpha = 0.94f))
                            .padding(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        if (hasLivePlaylistPicker) {
                            PlaylistPickerBar(
                                isTv = true,
                                playlists = playlists,
                                activePlaylist = activePlaylist,
                                onSelectPlaylist = onSelectPlaylist ?: {},
                                currentSection = currentSection,
                                extensions = extensions,
                                activeExtensionId = activeExtensionId,
                                onSelectExtension = onSelectExtension,
                                onOpenSources = onPlaylistsClick,
                                onRefreshClick = onRefreshClick,
                                capsuleFocusRequester = playlistPickerFocusRequester,
                                downFocusRequester = categoryFocusRequester.takeIf { categories.isNotEmpty() },
                                enabled = !isSourcesFlowActive,
                                fillWidth = true,
                                showDropdownArrow = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                                    .height(1.dp)
                                    .background(Color.White.copy(alpha = 0.10f))
                            )
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            if (isTv) {
                                LazyColumn(
                                    state = categoryListState,
                                    modifier = Modifier.testTag("live_category_list"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(categories.size, key = { categories[it] }) { index ->
                                        val category = categories[index]
                                        val isSelected = index == selectedLiveCategoryIndex
                                        var isCatFocused by remember { mutableStateOf(false) }

                                        val containerBg = when {
                                            isCatFocused -> Color(0xFF1E3F68)
                                            isSelected -> Color(0xFF16253B)
                                            else -> Color.Transparent
                                        }

                                        val borderStroke = when {
                                            isCatFocused -> BorderStroke(2.dp, EmirFocusBorder)
                                            else -> BorderStroke(0.dp, Color.Transparent)
                                        }

                                        TvSurface(
                                            onClick = { selectedLiveCategoryName = category },
                                            colors = ClickableSurfaceDefaults.colors(
                                                containerColor = containerBg,
                                                focusedContainerColor = containerBg
                                            ),
                                            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
                                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("live_category_$index")
                                                .trackTvQuickNavigationFocus(isLeftEdge = true)
                                                .then(if (isSelected) Modifier.focusRequester(categoryFocusRequester) else Modifier)
                                                .focusProperties {
                                                    right = FocusRequester.Cancel
                                                    if (index == 0) up = tvTopBarFocusRequester
                                                    if (index == categories.lastIndex) down = FocusRequester.Cancel
                                                }
                                                .onFocusChanged {
                                                    isCatFocused = it.isFocused
                                                }
                                                .onKeyEvent { event ->
                                                    if (event.type == KeyEventType.KeyDown &&
                                                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                                                    ) {
                                                        selectedLiveCategoryName = category
                                                        pendingChannelFocusCategoryIndex = index
                                                        true
                                                    } else {
                                                        false
                                                    }
                                                }
                                                .border(borderStroke, RoundedCornerShape(8.dp))
                                        ) {
                                            Box(
                                                modifier = Modifier.fillMaxWidth(),
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                // Sol Kenar Dikey Şeridi (Sadece seçili kategoride görünür)
                                                if (isSelected) {
                                                    Box(
                                                        modifier = Modifier
                                                            .padding(start = 4.dp)
                                                            .width(3.5.dp)
                                                            .height(20.dp)
                                                            .clip(RoundedCornerShape(2.dp))
                                                            .background(Color(0xFF00E5FF))
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                                                    contentAlignment = Alignment.CenterStart
                                                ) {
                                                    Text(
                                                        text = localizedBuiltInCategoryLabel(category),
                                                        color = if (isCatFocused || isSelected) Color.White else Color.LightGray.copy(alpha = 0.8f),
                                                        fontWeight = if (isCatFocused || isSelected) FontWeight.Bold else FontWeight.Normal,
                                                        fontSize = 14.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    state = categoryListState,
                                    modifier = Modifier.testTag("live_category_list"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    itemsIndexed(categories, key = { _, category -> category }) { index, category ->
                                        val isSelected = index == selectedLiveCategoryIndex

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("live_category_$index")
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isSelected) Color(0xFF16253B) else Color.Transparent)
                                                .clickable { selectedLiveCategoryName = category }
                                        ) {
                                            if (isSelected) {
                                                Box(
                                                    modifier = Modifier
                                                        .padding(start = 4.dp)
                                                        .align(Alignment.CenterStart)
                                                        .width(3.5.dp)
                                                        .height(20.dp)
                                                        .clip(RoundedCornerShape(2.dp))
                                                        .background(Color(0xFF00E5FF))
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                Text(
                                                    text = localizedBuiltInCategoryLabel(category),
                                                    color = Color.White,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 13.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // İnce dikey ayırıcı (Kategoriler ile Kanal Listesi arasında)
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(Color.White.copy(alpha = 0.10f))
                    )

                    // SAĞ: CANLI KANAL LİSTESİ
                    Column(
                        modifier = Modifier
                            .weight(1.55f)
                            .fillMaxHeight()
                            .background(Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = 10.dp)
                    ) {

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (currentCategory.isBlank()) {
                                    stringResource(R.string.category_all_channels)
                                } else {
                                    localizedBuiltInCategoryLabel(currentCategory)
                                },
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = pluralStringResource(
                                    R.plurals.home_channel_count,
                                    channelsToDisplay.size,
                                    channelsToDisplay.size,
                                ),
                                color = Color.LightGray.copy(alpha = 0.8f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                                .height(1.dp)
                                .background(Color.White.copy(alpha = 0.10f))
                        )

                        Box(modifier = Modifier.weight(1f)) {
                            if (isTv) {
                                ChannelLogoPreloader(
                                    channels = channelsToDisplay,
                                    listState = channelListState,
                                )
                                LazyColumn(
                                    modifier = Modifier.testTag("live_channel_list"),
                                    state = channelListState,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(count = channelsToDisplay.size, key = { currentCategoryIndex.uiKeys[it] }) { index ->
                                        val channel = channelsToDisplay[index]
                                        val isPlaying = currentChannel?.id == channel.id && (m3uSource == null || currentChannel.streamUrl == channel.streamUrl)
                                        val channelNumber = index + 1
                                        val channelFocusKey = currentCategoryIndex.uiKeys[index]
                                        val rowFocusRequester = remember(channelFocusKey) { FocusRequester() }

                                        DisposableEffect(channelFocusKey, rowFocusRequester) {
                                            visibleChannelFocusRequesters[channelFocusKey] = rowFocusRequester
                                            onDispose {
                                                if (visibleChannelFocusRequesters[channelFocusKey] === rowFocusRequester) {
                                                    visibleChannelFocusRequesters.remove(channelFocusKey)
                                                }
                                            }
                                        }

                                        val cardModifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("live_channel_${channel.id}")
                                            .trackTvQuickNavigationFocus()
                                            .onFocusChanged {
                                                if (it.isFocused) {
                                                    channelFocusMemory[currentCategory] = channelFocusKey
                                                }
                                            }
                                            .onKeyEvent { event ->
                                                if (event.type == KeyEventType.KeyDown) {
                                                    when (event.nativeKeyEvent.keyCode) {
                                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                            focusSelectedCategorySafely()
                                                            true
                                                        }
                                                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                            onDismissMenu?.invoke()
                                                            true
                                                        }
                                                        else -> false
                                                    }
                                                } else {
                                                    false
                                                }
                                            }
                                            .focusProperties {
                                                left = categoryFocusRequester
                                                right = FocusRequester.Cancel
                                                if (index == 0) up = tvTopBarFocusRequester
                                                if (index == channelsToDisplay.lastIndex) down = FocusRequester.Cancel
                                            }
                                            .focusRequester(rowFocusRequester)

                                        AdaptiveChannelCard(
                                            channel = channel,
                                            channelNumber = if (channelNumber > 0) channelNumber else index + 1,
                                            isTv = true,
                                            isPlaying = isPlaying,
                                            onClick = { selectChannelAt(index) },
                                            modifier = cardModifier
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(count = channelsToDisplay.size, key = { currentCategoryIndex.uiKeys[it] }) { index ->
                                        val channel = channelsToDisplay[index]
                                        val isPlaying = currentChannel?.id == channel.id && (m3uSource == null || currentChannel.streamUrl == channel.streamUrl)
                                        val channelNumber = index + 1

                                        AdaptiveChannelCard(
                                            channel = channel,
                                            channelNumber = if (channelNumber > 0) channelNumber else index + 1,
                                            isTv = false,
                                            isPlaying = isPlaying,
                                            onClick = { selectChannelAt(index) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Dikey Ayırıcı Çizgi (Sol çekmece ile sağdaki canlı yayın arasında)
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.12f))
            )

            // 2. SAĞ İZLEME ALANI (TAMAMEN ŞEFFAF CANLI YAYIN PENCERESİ)
            Box(
                modifier = Modifier
                    .weight(1.20f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !isTv
                    ) { onDismissMenu?.invoke() }
                    .focusProperties { canFocus = false }
            )
        }
    } else {
        // =========================================================================
        // STANDART GÖRÜNÜM: TELEFON VEYA FİLM/DİZİ TAM EKRAN KATALOĞU
        // =========================================================================
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF090D14))
        ) {
            if (!isTv) {
                HomeScreenTopBar(
                    isTv = false,
                    isLandscape = isLandscape,
                    currentSection = currentSection,
                    onSectionChange = onSectionChange,
                    channelsToDisplay = channelsToDisplay,
                    movieCategories = movieCategories,
                    movies = movies,
                    seriesCategories = seriesCategories,
                    seriesList = seriesList,
                    onRefreshClick = onRefreshClick,
                    onPlaylistsClick = onPlaylistsClick,
                    onToggleInfoBarStyle = onToggleInfoBarStyle,
                    infoBarStyle = infoBarStyle,
                    statusMessage = statusMessage,
                    selectedTabFocusRequester = selectedTabFocusRequester,
                    seriesTabFocusRequester = seriesTabFocusRequester,
                    channelFocusRequester = playlistPickerFocusRequester,
                    sectionContentFocusRequester = playlistPickerFocusRequester,
                    refreshFocusRequester = refreshFocusRequester,
                    playlistFocusRequester = playlistFocusRequester,
                    osdStyleFocusRequester = osdStyleFocusRequester,
                    playlists = playlists,
                    activePlaylist = activePlaylist,
                    onSelectPlaylist = onSelectPlaylist,
                    onDeletePlaylist = onDeletePlaylist,
                    extensions = extensions,
                    activeExtensionId = activeExtensionId,
                    onSelectExtension = onSelectExtension,
                    mediaExcludedPlaylistIds = mediaExcludedPlaylistIds,
                    demoPlaylistUrl = demoPlaylistUrl,
                    playlistPickerEnabled = !isSourcesFlowActive,
                    modifier = Modifier.background(Color(0xFF0F141C).copy(alpha = 0.95f)),
                )

            }

            // İçerik Gövdesi
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (currentSection) {
                    MainSection.LIVE_TV -> {
                        // SOL: KATEGORİLER
                        Column(
                            modifier = Modifier
                                .weight(1.2f)
                                .fillMaxHeight()
                                .background(Color(0xFF0B1017).copy(alpha = 0.94f))
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.home_categories_header),
                                color = EmirCyan,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(bottom = 10.dp, start = 6.dp, end = 6.dp)
                            )

                            Box(modifier = Modifier.weight(1f)) {
                                LazyColumn(
                                    state = categoryListState,
                                    modifier = Modifier.testTag("live_category_list"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    itemsIndexed(categories, key = { _, category -> category }) { index, category ->
                                        val isSelected = index == selectedLiveCategoryIndex

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("live_category_$index")
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isSelected) Color(0xFF16253B) else Color.Transparent)
                                                .border(
                                                    BorderStroke(
                                                        width = if (isSelected) 1.5.dp else 0.dp,
                                                        color = if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.8f) else Color.Transparent
                                                    ),
                                                    RoundedCornerShape(8.dp)
                                                )
                                                .clickable { selectedLiveCategoryName = category }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            Text(
                                                text = localizedBuiltInCategoryLabel(category),
                                                color = Color.White,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                fontSize = 13.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // SAĞ: CANLI KANAL LİSTESİ
                        Column(
                            modifier = Modifier
                                .weight(2.8f)
                                .fillMaxHeight()
                                .background(Color(0xFF0F1520).copy(alpha = 0.90f))
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp, start = 4.dp, end = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (currentCategory.isBlank()) {
                                        stringResource(R.string.category_all_channels)
                                    } else {
                                        localizedBuiltInCategoryLabel(currentCategory)
                                    },
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.home_channel_count,
                                        channelsToDisplay.size,
                                        channelsToDisplay.size,
                                    ),
                                    color = Color.LightGray.copy(alpha = 0.8f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                LazyColumn(
                                    state = channelListState,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(count = channelsToDisplay.size, key = { currentCategoryIndex.uiKeys[it] }) { index ->
                                        val channel = channelsToDisplay[index]
                                        val isPlaying = currentChannel?.id == channel.id && (m3uSource == null || currentChannel.streamUrl == channel.streamUrl)
                                        val channelNumber = index + 1

                                        AdaptiveChannelCard(
                                            channel = channel,
                                            channelNumber = if (channelNumber > 0) channelNumber else index + 1,
                                            isTv = false,
                                            isPlaying = isPlaying,
                                            onClick = { selectChannelAt(index) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }

                // ==================== B) FİLMLER (VOD) GÖRÜNÜMÜ ====================
                MainSection.MEDIA -> {
                    MediaCatalogScreen(
                        m3uSource = m3uMediaSource,
                        onM3UFailure = onChannelLoadFailure,
                        isTv = isTv,
                        movies = movies,
                        series = seriesList,
                        movieCategories = movieCategories,
                        seriesCategories = seriesCategories,
                        cloudRows = cloudMediaRows,
                        liveImportModes = cloudLiveImportModes,
                        liveImportStatus = cloudLiveImportStatus,
                        onLiveImport = onCloudLiveImport,
                        continueWatching = continueWatching,
                        onContinueWatchingClick = onContinueWatchingClick,
                        onRestartContinueWatching = onRestartContinueWatching,
                        onOpenContinueWatchingDetails = onOpenContinueWatchingDetails,
                        onRemoveContinueWatching = onRemoveContinueWatching,
                        onClearAllContinueWatching = onClearAllContinueWatching,
                        cloudLoading = cloudMediaLoading,
                        openingFeedback = mediaOpeningFeedback,
                        isLoading = isLoading,
                        previews = cloudMediaPreviews,
                        morePreviews = cloudMediaMorePreviews,
                        onMorePreviews = onMoreCloudPreviews,
                        loadingRows = cloudMediaLoadingRows,
                        rowErrors = cloudMediaRowErrors,
                        homeError = cloudMediaHomeError,
                        onRetryHome = { onRefreshClick?.invoke() },
                        onLoadMore = onLoadMoreCloudMedia,
                        searchState = mediaSearchState,
                        activeExtensionName = activeMediaExtensionName,
                        onMovieClick = onMovieClick,
                        onSeriesClick = onSeriesClick,
                        onCloudClick = onCloudMediaClick,
                        onSearchQueryChange = onMediaSearchQueryChange,
                        onSearchScopeChange = onMediaSearchScopeChange,
                        onSearchSubmit = onMediaSearchSubmit,
                        onSearchDismiss = onMediaSearchDismiss,
                        onSearchChannelClick = onMediaSearchChannelClick,
                        hasBackgroundM3uSource = m3uSource != null,
                        onSelectMovieCategory = onSelectMovieCategory,
                        onSelectSeriesCategory = onSelectSeriesCategory,
                        onOpenSources = onPlaylistsClick,
                        contentFocusRequester = sectionContentFocusRequester,
                        topBarFocusRequester = tvTopBarFocusRequester,
                        selectedNavFocusRequester = mediaNavFocusRequester,
                        playlists = playlists,
                        activePlaylist = activePlaylist,
                        onSelectPlaylist = onSelectPlaylist,
                        onDeletePlaylist = onDeletePlaylist,
                        extensions = extensions,
                        activeExtensionId = activeExtensionId,
                        onSelectExtension = onSelectExtension,
                        mediaExcludedPlaylistIds = mediaExcludedPlaylistIds,
                        onAddSource = onPlaylistsClick,
                        onRefreshClick = onRefreshClick,
                        demoPlaylistUrl = demoPlaylistUrl,
                        isSourcesFlowActive = isSourcesFlowActive,
                        isModalDialogOpen = isModalDialogOpen,
                        navigationState = mediaNavigationState,
                        onUpdateNavigationState = onUpdateMediaNavigationState,
                        onConsumeRestoreFocus = onConsumeMediaRestoreFocus,
                    )
                }
            }
        }
    }
}
}
}
