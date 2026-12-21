package com.example.emirtv.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import com.example.emirtv.R
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.emirtv.plugin.model.CloudMediaRow
import com.example.emirtv.plugin.CloudLiveImportMode
import com.example.emirtv.ui.viewmodel.CloudLiveImportStatus
import com.example.emirtv.ui.viewmodel.MediaCatalogNavigationState
import com.example.emirtv.ui.viewmodel.MediaFocusKeys
import com.example.emirtv.ui.viewmodel.MediaScrollOffset
import com.example.emirtv.ui.components.VodPosterCard
import com.example.emirtv.ui.components.trackTvQuickNavigationFocus
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun MediaCategoryScreen(
    categoryKey: String,
    title: String,
    cards: List<MediaCard>,
    cloudRow: CloudMediaRow?,
    isTv: Boolean,
    loading: Boolean,
    error: String?,
    onLoadMore: (String) -> Unit,
    contentFocusRequester: FocusRequester,
    navFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    liveImportMode: CloudLiveImportMode = CloudLiveImportMode.AUTO,
    liveImportStatus: CloudLiveImportStatus = CloudLiveImportStatus(),
    onLiveImport: ((CloudMediaRow, CloudLiveImportMode) -> Unit)? = null,
    onLiveSettingsVisibleChange: (Boolean) -> Boolean = { true },
    navigationState: MediaCatalogNavigationState = MediaCatalogNavigationState(),
    onUpdateNavigationState: ((MediaCatalogNavigationState) -> MediaCatalogNavigationState) -> Unit = {},
    onConsumeRestoreFocus: () -> Unit = {},
    isModalDialogOpen: Boolean = false,
) {
    val savedScroll = remember(categoryKey) { navigationState.gridScrolls[categoryKey] ?: MediaScrollOffset() }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = savedScroll.index,
        initialFirstVisibleItemScrollOffset = savedScroll.offset,
    )
    val scope = rememberCoroutineScope()
    val loadMore by rememberUpdatedState(onLoadMore)
    val hasNext = cloudRow?.hasNext == true
    val horizontalImages = cloudRow?.horizontalImages == true
    var paginationFocused by remember { mutableStateOf(false) }
    var previousCardCount by remember(categoryKey) { mutableStateOf(cards.size) }
    var pendingNewPageFocusIndex by remember(categoryKey) { mutableStateOf(-1) }
    val newPageFocusRequester = remember(categoryKey) { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val restoredFocusRequester = remember(categoryKey) { FocusRequester() }
    var showSettings by remember { mutableStateOf(false) }
    var restoreSettingsFocus by remember { mutableStateOf(false) }
    val hasLiveSettings = cloudRow?.request != null && onLiveImport != null
    val restoreTargetKey = navigationState.lastOpenedTargetKey?.takeIf {
        it.startsWith("grid:$categoryKey:") && navigationState.selectedKey == categoryKey
    }
    val restoreCardIndex = remember(restoreTargetKey, cards, navigationState.lastOpenedIndex) {
        if (restoreTargetKey == null) -1
        else {
            val idxHint = navigationState.lastOpenedIndex
            when {
                idxHint != null && idxHint in cards.indices &&
                    MediaFocusKeys.categoryGrid(categoryKey, cards.itemKey(idxHint)) == restoreTargetKey -> idxHint
                cards !is IndexedMediaCards -> cards.indexOfFirst {
                    MediaFocusKeys.categoryGrid(categoryKey, it.key) == restoreTargetKey
                }
                else -> -1
            }
        }
    }

    RestoreCatalogCardFocusEffect(
        restoreFocusPending = navigationState.restoreFocusPending && navigationState.selectedKey == categoryKey &&
            restoreTargetKey != null,
        targetKey = restoreTargetKey,
        shouldRestoreHere = restoreCardIndex >= 0,
        isDataLoading = loading,
        isModalDialogOpen = isModalDialogOpen,
        focusRequester = restoredFocusRequester,
        fallbackFocusRequester = if (isTv) contentFocusRequester else null,
        scrollBeforeFocus = { ensureLazyGridItemVisible(gridState, restoreCardIndex) },
        onConsumed = onConsumeRestoreFocus,
    )

    DisposableEffect(Unit) {
        onDispose { onLiveSettingsVisibleChange(false) }
    }

    LaunchedEffect(showSettings) {
        if (!showSettings && restoreSettingsFocus) {
            runCatching { settingsFocus.requestFocus() }
            restoreSettingsFocus = false
        }
    }
    if (showSettings && cloudRow != null && onLiveImport != null) {
        CloudLiveImportDialog(title, isTv, liveImportMode, liveImportStatus,
            onSave = { onLiveImport(cloudRow, it) },
            onDismiss = {
                showSettings = false
                restoreSettingsFocus = onLiveSettingsVisibleChange(false)
            })
    }

    LaunchedEffect(cards.size, paginationFocused, hasNext) {
        val prev = previousCardCount
        previousCardCount = cards.size
        if (paginationFocused && cards.size > prev) {
            if (hasNext) {
                // Yeni sayfa geldi ve devamı hâlâ var: yeni sona ışınlanıp sonsuz yükleme
                // döngüsüne girmek yerine odağı yeni gelen ilk içeriğe taşı.
                pendingNewPageFocusIndex = prev
                gridState.scrollToItem(prev)
            } else {
                // Son sayfa yüklendi: "Başa dön" düğmesi odakta ve görünür kalsın.
                gridState.scrollToItem(cards.size)
            }
        }
    }

    LaunchedEffect(pendingNewPageFocusIndex, cards.size) {
        val target = pendingNewPageFocusIndex
        if (target in cards.indices) {
            snapshotFlow {
                gridState.layoutInfo.visibleItemsInfo.any { it.index == target }
            }.first { it }
            withFrameNanos { }
            runCatching { newPageFocusRequester.requestFocus() }
            pendingNewPageFocusIndex = -1
        } else if (target >= 0) {
            pendingNewPageFocusIndex = -1
        }
    }

    LaunchedEffect(categoryKey, cards.size, cloudRow?.page, hasNext, loading, error, paginationFocused) {
        if (hasNext && !loading && error == null && !paginationFocused) {
            snapshotFlow {
                val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                lastVisible >= (cards.lastIndex - 2).coerceAtLeast(0)
            }.distinctUntilChanged().collect { nearEnd ->
                if (nearEnd) loadMore(checkNotNull(cloudRow).id)
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            if (hasLiveSettings) ActionSidebarButton(isTv = isTv, text = stringResource(R.string.media_live_import_button), backgroundColor = Color(0xFF15253A), textColor = Color.White,
                iconResId = R.drawable.ic_live_tv, onClick = {
                    showSettings = true
                    onLiveSettingsVisibleChange(true)
                },
                modifier = Modifier.width(200.dp).focusRequester(settingsFocus)
                    .focusProperties { down = contentFocusRequester; up = topBarFocusRequester; left = navFocusRequester }
                    .testTag("cloud_live_settings"))
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val cardWidth = if (horizontalImages) { if (isTv) 230.dp else 190.dp }
                else { if (isTv) 140.dp else 120.dp }
            val spacing = 14.dp
            val minCellWidth = cardWidth + if (isTv) 18.dp else 12.dp
            val columns = ((maxWidth - 12.dp + spacing) / (minCellWidth + spacing))
                .toInt().coerceAtLeast(1)
            LazyVerticalGrid(columns = GridCells.Fixed(columns), state = gridState,
                modifier = Modifier.fillMaxSize().testTag("media_category_grid"),
                contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing)) {
                items(cards.size, key = { cards.itemKey(it) }) { index ->
                    val card = cards[index]
                    val cardKey = cards.itemKey(index)
                    val isRestoreTarget = index == restoreCardIndex
                    // The grid owns the cell width, not the poster aspect ratio or focus outline.
                    Box(Modifier.fillMaxWidth()) {
                        VodPosterCard(card.title, card.posterUrl, isTv,
                            onClick = {
                                onUpdateNavigationState { state ->
                                    state.copy(
                                        selectedKey = categoryKey,
                                        gridScrolls = state.gridScrolls + (categoryKey to MediaScrollOffset(
                                            gridState.firstVisibleItemIndex,
                                            gridState.firstVisibleItemScrollOffset,
                                        )),
                                        lastOpenedTargetKey = MediaFocusKeys.categoryGrid(categoryKey, cardKey),
                                        lastOpenedIndex = index,
                                        restoreFocusPending = false,
                                    )
                                }
                                card.onClick()
                            },
                            subtitle = card.source, rating = card.rating, year = card.year,
                            quality = card.quality, badgeText = card.badgeText,
                            posterHeaders = card.posterHeaders, horizontalImage = horizontalImages,
                            modifier = Modifier.trackTvQuickNavigationFocus()
                                .then(if (index == 0) Modifier.focusRequester(contentFocusRequester) else Modifier)
                                .then(if (isRestoreTarget) Modifier.focusRequester(restoredFocusRequester) else Modifier)
                                .then(if (index == pendingNewPageFocusIndex) Modifier.focusRequester(newPageFocusRequester) else Modifier)
                                .focusProperties {
                                    if (index % columns == 0) left = navFocusRequester
                                    if (index < columns) up = if (hasLiveSettings) settingsFocus else topBarFocusRequester
                                }.testTag("media_filtered_${card.key.hashCode()}"))
                    }
                }
                if (cloudRow != null) {
                    // Keep the same focus target through loading, retry and the final page.
                    item(key = "pagination", span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                            if (error != null) {
                                Text(stringResource(R.string.media_load_more_error_detail, error), color = Color(0xFFFFC46B),
                                    fontSize = 13.sp, maxLines = 2,
                                    modifier = Modifier.padding(bottom = 10.dp))
                            }
                            ActionSidebarButton(isTv = isTv,
                                text = when {
                                    loading -> stringResource(R.string.media_loading)
                                    error != null -> stringResource(R.string.media_retry)
                                    hasNext -> stringResource(R.string.media_load_more)
                                    else -> stringResource(R.string.media_back_to_top)
                                },
                                iconVector = when {
                                    error != null -> Icons.Default.Refresh
                                    hasNext -> Icons.Default.KeyboardArrowDown
                                    !loading -> Icons.Default.KeyboardArrowUp
                                    else -> null
                                },
                                backgroundColor = Color(0xFF15253A), textColor = Color.White,
                                onClick = {
                                    if (!loading) {
                                        if (hasNext) loadMore(cloudRow.id)
                                        else scope.launch {
                                            gridState.scrollToItem(0)
                                            snapshotFlow {
                                                gridState.layoutInfo.visibleItemsInfo.any { it.index == 0 }
                                            }.first { it }
                                            withFrameNanos { }
                                            runCatching { contentFocusRequester.requestFocus() }
                                        }
                                    }
                                },
                                modifier = Modifier.width(200.dp)
                                    .onFocusChanged { paginationFocused = it.isFocused }
                                    .focusProperties { left = navFocusRequester }
                                    .testTag("media_category_more_${cloudRow.id.hashCode()}"))
                        }
                    }
                }
            }
        }
    }
}
