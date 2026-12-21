package com.example.emirtv.ui.screens

import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.emirtv.R
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.model.MediaResumeEntry
import com.example.emirtv.ui.components.VodPosterCard
import com.example.emirtv.ui.components.trackTvQuickNavigationFocus
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.viewmodel.MediaCatalogKeys
import com.example.emirtv.ui.viewmodel.MediaCatalogNavigationState
import com.example.emirtv.ui.viewmodel.MediaFocusKeys
import com.example.emirtv.ui.viewmodel.MediaScrollOffset
import com.example.emirtv.util.onDpadClick
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaHomeScreen(
    rows: List<MediaRow>,
    previews: List<CloudMediaDetails>,
    morePreviews: Boolean,
    onMorePreviews: () -> Unit,
    loadingRows: Set<String>,
    rowErrors: Map<String, String>,
    onLoadMore: (String) -> Unit,
    onSeeAll: (String) -> Unit,
    isTv: Boolean,
    contentFocusRequester: FocusRequester,
    selectedNavFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    continueWatching: List<MediaResumeEntry>,
    onContinueWatchingClick: (MediaResumeEntry) -> Unit,
    onRestartContinueWatching: ((MediaResumeEntry) -> Unit)? = null,
    onOpenContinueWatchingDetails: ((MediaResumeEntry) -> Unit)? = null,
    homeError: String?,
    onRetryHome: (() -> Unit)? = null,
    onResumeFocusChanged: (MediaResumeEntry, Boolean) -> Unit,
    onRemoveContinueWatching: ((MediaResumeEntry) -> Unit)? = null,
    onClearAllContinueWatching: (() -> Unit)? = null,
    navigationState: MediaCatalogNavigationState = MediaCatalogNavigationState(),
    onUpdateNavigationState: ((MediaCatalogNavigationState) -> MediaCatalogNavigationState) -> Unit = {},
    onConsumeRestoreFocus: () -> Unit = {},
    isModalDialogOpen: Boolean = false,
    isHomeLoading: Boolean = false,
) {
    val homeListState = rememberLazyListState(
        initialFirstVisibleItemIndex = navigationState.homeScroll.index,
        initialFirstVisibleItemScrollOffset = navigationState.homeScroll.offset,
    )
    val savedResumeScroll = navigationState.rowScrolls[MediaCatalogKeys.CONTINUE_WATCHING_ROW] ?: MediaScrollOffset()
    val resumeRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = savedResumeScroll.index,
        initialFirstVisibleItemScrollOffset = savedResumeScroll.offset,
    )
    val rowListStates = remember { mutableMapOf<String, LazyListState>() }
    val restoredFocusRequester = remember { FocusRequester() }
    val firstRowFocusRequester = remember(rows.firstOrNull()?.key) { FocusRequester() }
    val resumeFocusRequester = remember { FocusRequester() }
    val previewFocused = remember { mutableStateOf(false) }
    val actionOffsetInPreview = remember { mutableStateOf<Float?>(null) }
    val platformScrollSpec = LocalBringIntoViewSpec.current
    val scrollSpec = remember(platformScrollSpec) {
        MediaHomeScrollSpec(platformScrollSpec, { previewFocused.value }, { actionOffsetInPreview.value })
    }
    val allCards = if (rows.any { it.cards is IndexedMediaCards })
        rows.flatMap { if (it.cards is IndexedMediaCards) it.cards.take(3) else it.cards }.distinctBy { it.key }
        else remember(rows) { rows.flatMap { it.cards }.distinctBy { it.key } }
    val featured = remember(allCards, previews) {
        if (previews.isEmpty()) allCards.take(3) else previews.mapNotNull { detail ->
            allCards.firstOrNull { it.key == "cloud:${detail.item.id}" }?.copy(
                title = detail.item.title,
                posterUrl = detail.item.posterUrl,
                posterHeaders = detail.item.posterHeaders,
                backgroundPosterUrl = detail.backgroundPosterUrl,
                logoUrl = detail.logoUrl,
                plot = detail.plot,
                year = detail.year?.toString(),
                rating = detail.rating ?: detail.item.rating,
                tags = detail.tags,
                durationMinutes = detail.durationMinutes,
                actors = detail.actors,
            )
        }
    }
    var singleRemoveRestoreKey by remember { mutableStateOf<String?>(null) }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(singleRemoveRestoreKey, continueWatching, isModalDialogOpen, isWindowFocused) {
        val removedKey = singleRemoveRestoreKey ?: return@LaunchedEffect
        if (continueWatching.none { it.target.key == removedKey }) {
            if (isTv && continueWatching.isNotEmpty() && !isModalDialogOpen && isWindowFocused) {
                val targetRequester = if (featured.isEmpty()) contentFocusRequester else resumeFocusRequester
                if (requestFocusAfterDialogReturn(targetRequester)) {
                    singleRemoveRestoreKey = null
                }
            } else if (!isTv || continueWatching.isEmpty()) {
                singleRemoveRestoreKey = null
            }
        }
    }
    val captureHomeScroll: (String, Int?) -> Unit = { targetKey, targetIndex ->
        val capturedRows = rowListStates.mapValues { (_, state) ->
            MediaScrollOffset(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
        } + (MediaCatalogKeys.CONTINUE_WATCHING_ROW to MediaScrollOffset(
            resumeRowState.firstVisibleItemIndex,
            resumeRowState.firstVisibleItemScrollOffset,
        ))
        onUpdateNavigationState { state ->
            state.copy(
                selectedKey = MediaCatalogKeys.HOME,
                homeScroll = MediaScrollOffset(homeListState.firstVisibleItemIndex, homeListState.firstVisibleItemScrollOffset),
                rowScrolls = state.rowScrolls + capturedRows,
                lastOpenedTargetKey = targetKey,
                lastOpenedIndex = targetIndex,
                restoreFocusPending = false,
            )
        }
    }
    val featuredOffset = if (featured.isNotEmpty()) 1 else 0
    val resumeOffset = if (continueWatching.isNotEmpty()) 1 else 0
    val errorOffset = if (homeError != null) 1 else 0
    val restoreTargetKey = navigationState.lastOpenedTargetKey?.takeIf {
        navigationState.selectedKey == MediaCatalogKeys.HOME
    }
    val restoreLocation = remember(restoreTargetKey, featured, continueWatching, rows, navigationState.lastOpenedIndex) {
        when {
            restoreTargetKey == null -> null
            restoreTargetKey == MediaFocusKeys.featured() && featured.isNotEmpty() ->
                Triple(0, null as String?, -1)
            restoreTargetKey.startsWith("resume:") -> {
                val entryIdx = continueWatching.indexOfFirst { MediaFocusKeys.resume(it.target.key) == restoreTargetKey }
                if (entryIdx >= 0) Triple(featuredOffset, MediaCatalogKeys.CONTINUE_WATCHING_ROW, entryIdx) else null
            }
            restoreTargetKey.startsWith("row:") -> {
                val rowIdx = rows.indexOfFirst { restoreTargetKey.startsWith("row:${it.key}:") }
                if (rowIdx < 0) null
                else {
                    val row = rows[rowIdx]
                    val cardIdx = if (row.cards !is IndexedMediaCards) {
                        row.cards.indexOfFirst { MediaFocusKeys.homeRow(row.key, it.key) == restoreTargetKey }
                    } else {
                        val hint = navigationState.lastOpenedIndex
                        if (hint != null && hint in row.cards.indices &&
                            MediaFocusKeys.homeRow(row.key, row.cards.itemKey(hint)) == restoreTargetKey) hint else -1
                    }
                    if (cardIdx >= 0) Triple(featuredOffset + resumeOffset + errorOffset + rowIdx, row.key, cardIdx) else null
                }
            }
            else -> null
        }
    }

    RestoreCatalogCardFocusEffect(
        restoreFocusPending = navigationState.restoreFocusPending && navigationState.selectedKey == MediaCatalogKeys.HOME &&
            restoreTargetKey != null,
        targetKey = restoreTargetKey,
        shouldRestoreHere = restoreLocation != null,
        isDataLoading = isHomeLoading || loadingRows.isNotEmpty(),
        isModalDialogOpen = isModalDialogOpen,
        focusRequester = restoredFocusRequester,
        fallbackFocusRequester = if (isTv) contentFocusRequester else null,
        scrollBeforeFocus = {
            restoreLocation?.let { (verticalIdx, horizKey, horizIdx) ->
                ensureLazyListItemVisible(homeListState, verticalIdx)
                withFrameNanos { }
                if (horizIdx >= 0) {
                    val rowState = if (horizKey == MediaCatalogKeys.CONTINUE_WATCHING_ROW) resumeRowState
                    else horizKey?.let { rowListStates[it] }
                    if (rowState != null) ensureLazyListItemVisible(rowState, horizIdx)
                }
            }
        },
        onConsumed = onConsumeRestoreFocus,
    )

    CompositionLocalProvider(LocalBringIntoViewSpec provides scrollSpec) {
        LazyColumn(
            state = homeListState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("media_home")
                .padding(start = if (isTv) 24.dp else 14.dp, end = if (isTv) 16.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 26.dp else 18.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            if (featured.isNotEmpty()) item(key = "featured") {
                val featuredKey = featured.first().key
                MediaFeaturedCarousel(
                    featured, isTv, morePreviews, onMorePreviews,
                    contentFocusRequester, selectedNavFocusRequester, topBarFocusRequester,
                    if (continueWatching.isNotEmpty()) resumeFocusRequester else firstRowFocusRequester,
                    onPreviewFocused = { previewFocused.value = it },
                    onActionOffsetInPreview = { actionOffsetInPreview.value = it },
                    initialIndex = navigationState.featuredIndexByKey[featuredKey] ?: 0,
                    onIndexChanged = { key, idx ->
                        onUpdateNavigationState { state ->
                            state.copy(featuredIndexByKey = state.featuredIndexByKey + (key to idx))
                        }
                    },
                    onActionClick = { card, idx ->
                        onUpdateNavigationState { state ->
                            state.copy(featuredIndexByKey = state.featuredIndexByKey + (featuredKey to idx))
                        }
                        captureHomeScroll(MediaFocusKeys.featured(), idx)
                        card.onClick()
                    },
                    restoreFocusRequester = if (restoreTargetKey == MediaFocusKeys.featured()) restoredFocusRequester else null,
                )
            }
            if (continueWatching.isNotEmpty()) item(key = "continue_watching") {
                val resumeRestoreEntryKey = restoreTargetKey?.takeIf { it.startsWith("resume:") }?.removePrefix("resume:")
                MediaContinueWatchingRow(
                    entries = continueWatching,
                    isTv = isTv,
                    onClick = { entry ->
                        captureHomeScroll(MediaFocusKeys.resume(entry.target.key), null)
                        onContinueWatchingClick(entry)
                    },
                    onRestart = onRestartContinueWatching?.let { restart ->
                        { entry ->
                            captureHomeScroll(MediaFocusKeys.resume(entry.target.key), null)
                            restart(entry)
                        }
                    },
                    onOpenDetails = onOpenContinueWatchingDetails?.let { openDetails ->
                        { entry ->
                            captureHomeScroll(MediaFocusKeys.resume(entry.target.key), null)
                            openDetails(entry)
                        }
                    },
                    onRemove = onRemoveContinueWatching?.let { remove ->
                        { entry ->
                            if (isTv && continueWatching.any { it.target.key != entry.target.key }) {
                                singleRemoveRestoreKey = entry.target.key
                            }
                            remove(entry)
                        }
                    },
                    onClearAll = onClearAllContinueWatching,
                    firstFocusRequester = if (featured.isEmpty()) contentFocusRequester else resumeFocusRequester,
                    navFocusRequester = selectedNavFocusRequester,
                    upFocusRequester = if (featured.isEmpty()) topBarFocusRequester else contentFocusRequester,
                    downFocusRequester = firstRowFocusRequester.takeIf { rows.isNotEmpty() },
                    onFocusChanged = onResumeFocusChanged,
                    listState = resumeRowState,
                    restoreTargetEntryKey = resumeRestoreEntryKey,
                    restoredFocusRequester = restoredFocusRequester,
                )
            }
            if (homeError != null) item(key = "home_error") {
                Column(
                    modifier = Modifier.padding(start = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        stringResource(R.string.media_catalog_load_error, homeError),
                        color = Color(0xFFFFC46B),
                        fontSize = 12.sp,
                    )
                    if (rows.isEmpty() && onRetryHome != null) {
                        ActionSidebarButton(
                            isTv = isTv,
                            text = stringResource(R.string.media_retry),
                            backgroundColor = Color(0xFF123C56),
                            textColor = Color.White,
                            iconVector = Icons.Default.Refresh,
                            onClick = onRetryHome,
                            modifier = Modifier
                                .width(200.dp)
                                .focusProperties {
                                    up = if (continueWatching.isNotEmpty()) resumeFocusRequester else topBarFocusRequester
                                    left = selectedNavFocusRequester
                                }
                                .testTag("media_home_retry")
                        )
                    }
                }
            }
            if (isHomeLoading && rows.isEmpty()) item(key = "home_loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(26.dp)
                            .testTag("media_home_loading_indicator"),
                        color = EmirCyan,
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.media_loading_content),
                        color = Color(0xFFE5EEF8),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            itemsIndexed(rows, key = { _, row -> row.key }) { rowIndex, row ->
                val savedRowOffset = navigationState.rowScrolls[row.key] ?: MediaScrollOffset()
                val rowUpTarget = when {
                    continueWatching.isNotEmpty() -> resumeFocusRequester
                    featured.isNotEmpty() -> contentFocusRequester
                    else -> topBarFocusRequester
                }
                MediaHomeRow(
                    row, rowIndex, isTv, row.key in loadingRows, rowErrors[row.key],
                    onLoadMore, onSeeAll, selectedNavFocusRequester,
                    rowUpTarget,
                    if (featured.isEmpty() && continueWatching.isEmpty()) contentFocusRequester else firstRowFocusRequester,
                    initialRowScroll = savedRowOffset,
                    onRegisterListState = { state -> rowListStates[row.key] = state },
                    onUnregisterListState = { rowListStates.remove(row.key) },
                    restoreTargetKey = restoreTargetKey?.takeIf { it.startsWith("row:${row.key}:") },
                    restoredFocusRequester = restoredFocusRequester,
                    onCardOpened = { cardKey, idx -> captureHomeScroll(MediaFocusKeys.homeRow(row.key, cardKey), idx) },
                )
            }
        }
    }
}

@Composable
private fun MediaHomeRow(
    row: MediaRow,
    rowIndex: Int,
    isTv: Boolean,
    loading: Boolean,
    error: String?,
    onLoadMore: (String) -> Unit,
    onSeeAll: (String) -> Unit,
    navFocusRequester: FocusRequester,
    heroFocusRequester: FocusRequester,
    firstRowFocusRequester: FocusRequester,
    initialRowScroll: MediaScrollOffset = MediaScrollOffset(),
    onRegisterListState: (LazyListState) -> Unit = {},
    onUnregisterListState: () -> Unit = {},
    restoreTargetKey: String? = null,
    restoredFocusRequester: FocusRequester? = null,
    onCardOpened: (String, Int) -> Unit = { _, _ -> },
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialRowScroll.index,
        initialFirstVisibleItemScrollOffset = initialRowScroll.offset,
    )
    DisposableEffect(row.key, listState) {
        onRegisterListState(listState)
        onDispose { onUnregisterListState() }
    }
    val hasNext = row.cloudRow?.hasNext == true
    LaunchedEffect(row.key, row.cards.size, hasNext, error) {
        if (hasNext && error == null) {
            snapshotFlow {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                lastVisible >= (row.cards.lastIndex - 2).coerceAtLeast(0)
            }.distinctUntilChanged().collect { nearEnd ->
                if (nearEnd) onLoadMore(row.key)
            }
        }
    }
    Column {
        // Cloudstream TV tarzı sağ ok (›) ile tüm kategoriyi açma ve odak animasyonu
        var isHeaderFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .padding(bottom = 10.dp, start = 2.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isHeaderFocused) Color(0xFF1E3553) else Color(0x12FFFFFF))
                .border(
                    BorderStroke(if (isHeaderFocused) 1.5.dp else 1.dp, if (isHeaderFocused) EmirFocusBorder else Color(0x22FFFFFF)),
                    RoundedCornerShape(10.dp)
                )
                .trackTvQuickNavigationFocus()
                .focusProperties { left = navFocusRequester }
                .onFocusChanged { isHeaderFocused = it.isFocused }
                .focusable()
                .onDpadClick(onClick = {
                    onSeeAll(row.key)
                })
                .clickable {
                    onSeeAll(row.key)
                }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = localizedBuiltInCategoryLabel(row.title),
                color = if (isHeaderFocused) Color.White else Color(0xFFE2F7FF),
                fontWeight = FontWeight.Bold,
                fontSize = if (isTv) 20.sp else 16.sp
            )

            Spacer(Modifier.width(10.dp))
            // Cloudstream / Modern TV tarzı belirgin parlak ok rozeti
            Box(
                modifier = Modifier
                    .size(if (isTv) 26.dp else 22.dp)
                    .clip(CircleShape)
                    .background(if (isHeaderFocused) EmirCyan else Color(0x3300E5FF)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = stringResource(R.string.media_see_all_cd),
                    tint = if (isHeaderFocused) Color(0xFF0A1929) else Color(0xFF00E5FF),
                    modifier = Modifier.size(if (isTv) 16.dp else 14.dp)
                )
            }
        }

        if (error != null) {
            Text(
                stringResource(R.string.media_load_more_error),
                color = Color(0xFFFFC46B),
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 10.dp),
            contentPadding = PaddingValues(
                start = if (isTv) 4.dp else 0.dp,
                end = 8.dp,
                top = 6.dp,
                bottom = 10.dp
            )
        ) {
            items(row.cards.size, key = { row.cards.itemKey(it) }) { index ->
                val card = row.cards[index]
                val cardKey = row.cards.itemKey(index)
                val isRestoreTarget = restoreTargetKey != null &&
                    MediaFocusKeys.homeRow(row.key, cardKey) == restoreTargetKey
                VodPosterCard(
                    title = card.title,
                    posterUrl = card.posterUrl,
                    isTv = isTv,
                    onClick = {
                        onCardOpened(cardKey, index)
                        card.onClick()
                    },
                    subtitle = card.source,
                    rating = card.rating,
                    year = card.year,
                    badgeText = card.badgeText,
                    quality = card.quality,
                    posterHeaders = card.posterHeaders,
                    horizontalImage = row.horizontalImages,
                    modifier = Modifier
                        .trackTvQuickNavigationFocus()
                        .then(
                            if (rowIndex == 0 && index == 0)
                                Modifier.focusRequester(firstRowFocusRequester)
                            else Modifier
                        )
                        .then(
                            if (isRestoreTarget && restoredFocusRequester != null)
                                Modifier.focusRequester(restoredFocusRequester)
                            else Modifier
                        )
                        .focusProperties {
                            if (index == 0) left = navFocusRequester
                            if (rowIndex == 0) up = heroFocusRequester
                        }
                        .testTag("media_poster_${card.key.hashCode()}")
                )
            }
            if (row.cloudRow != null) {
                item(key = "more") {
                    MediaRowAction(
                        label = when {
                            loading -> stringResource(R.string.media_loading)
                            error != null -> stringResource(R.string.media_retry)
                            hasNext -> stringResource(R.string.media_load_more)
                            else -> stringResource(R.string.media_see_all)
                        },
                        isTv = isTv,
                        horizontalImage = row.horizontalImages,
                        onClick = {
                            if (hasNext) onLoadMore(row.key) else {
                                onSeeAll(row.key)
                            }
                        },
                        modifier = Modifier.testTag("media_row_more_${row.key.hashCode()}"),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MediaRowAction(
    label: String,
    isTv: Boolean,
    horizontalImage: Boolean,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val cardWidth = if (horizontalImage) {
        if (isTv) 180.dp else 140.dp
    } else {
        if (isTv) 130.dp else 100.dp
    }
    val cardHeight = if (horizontalImage) {
        if (isTv) 120.dp else 95.dp
    } else {
        if (isTv) 190.dp else 145.dp
    }

    if (isTv) {
        TvSurface(
            onClick = onClick,
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF131D2B),
                focusedContainerColor = Color(0xFF1E3857)
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            modifier = modifier
                .trackTvQuickNavigationFocus()
                .width(cardWidth)
                .height(cardHeight)
                .onDpadClick(onClick)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().padding(12.dp)
            ) {
                Text(
                    text = label,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .width(cardWidth)
                .height(cardHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF131D2B))
                .clickable(onClick = onClick)
                .padding(12.dp)
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
