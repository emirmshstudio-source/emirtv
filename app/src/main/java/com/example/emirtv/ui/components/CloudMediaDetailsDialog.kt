package com.example.emirtv.ui.components

import android.content.res.Configuration
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.emirtv.R
import com.example.emirtv.model.MediaResumeEntry
import com.example.emirtv.plugin.model.CloudMediaActor
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.plugin.model.CloudMediaEpisode
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.ui.screens.MediaOpeningFeedbackBanner
import com.example.emirtv.ui.viewmodel.MediaOpeningFeedback
import com.example.emirtv.util.TimeUtils
import com.example.emirtv.util.requestInitialFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Prevents TV initial focus on episode 1 from yanking the series header off-screen. */
@OptIn(ExperimentalFoundationApi::class)
private val DetailsBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val trailingEdge = offset + size
        return when {
            offset < 0f -> offset
            trailingEdge > containerSize -> trailingEdge - containerSize
            else -> 0f
        }
    }
}

/**
 * Sinematik Dizi ve Film ayrıntı penceresi:
 * - TV, telefon dikey ve telefon yatay için uyarlanabilir düzen.
 * - Sol üstte ayrılmış Geri düğmesi; başlık/afiş ile çakışmaz.
 * - Dizi açılışında odak Bölüm 1'de başlarken üst başlık ve afiş görünür kalır.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CloudMediaDetailsDialog(
    details: CloudMediaDetails,
    isTv: Boolean = true,
    onDismiss: () -> Unit,
    onPlay: (CloudMediaEpisode?) -> Unit,
    onMediaClick: ((CloudMediaItem) -> Unit)? = null,
    initialSeason: Int? = null,
    initialEpisodeNumber: Int? = null,
    isLoadingEpisodes: Boolean = false,
    isLoadingDetails: Boolean = false,
    currentPlayingEpisodeData: String? = null,
    resumeEntry: MediaResumeEntry? = null,
    openingFeedback: MediaOpeningFeedback? = null,
    rootTestTag: String? = null,
) {
    val isSeries = details.item.kind == CloudMediaKind.SERIES || details.episodes.isNotEmpty()
    val resumeEpisode = remember(isSeries, details.episodes, resumeEntry) {
        if (!isSeries) return@remember null
        val epNum = resumeEntry?.target?.episodeNumber ?: return@remember null
        val epSeason = resumeEntry.target.season ?: 1
        details.episodes.firstOrNull { it.season == epSeason && it.number == epNum }
    }
    val showSeriesResumeAction = isSeries && resumeEpisode != null && currentPlayingEpisodeData == null
    val seriesResumeLabel = if (resumeEpisode != null) {
        val posMs = resumeEntry?.positionMs ?: 0L
        if (posMs > 0L) {
            stringResource(
                R.string.details_resume_episode_at,
                resumeEpisode.season,
                resumeEpisode.number,
                TimeUtils.formatDuration(posMs),
            )
        } else {
            stringResource(R.string.details_start_episode, resumeEpisode.season, resumeEpisode.number)
        }
    } else null
    val seasons = remember(details.episodes) {
        details.episodes.map { it.season }.distinct().sorted().ifEmpty { listOf(1) }
    }
    val effectiveInitialSeason = initialSeason ?: resumeEpisode?.season
    val effectiveInitialEpisodeNumber = initialEpisodeNumber ?: resumeEpisode?.number
    val resolvedInitialSeason = effectiveInitialSeason?.takeIf { it in seasons } ?: seasons.firstOrNull() ?: 1
    var selectedSeason by remember(details.item.id, resolvedInitialSeason) { mutableIntStateOf(resolvedInitialSeason) }
    val currentSeasonEpisodes = remember(details.episodes, selectedSeason) {
        details.episodes.filter { it.season == selectedSeason }.sortedBy { it.number }
    }
    val initialEpisodeIndex = remember(
        currentSeasonEpisodes,
        selectedSeason,
        effectiveInitialSeason,
        effectiveInitialEpisodeNumber,
    ) {
        if (effectiveInitialEpisodeNumber != null && (effectiveInitialSeason == null || effectiveInitialSeason == selectedSeason)) {
            currentSeasonEpisodes.indexOfFirst { it.number == effectiveInitialEpisodeNumber }.coerceAtLeast(0)
        } else 0
    }
    val castMembers = remember(details) {
        if (details.cast.isNotEmpty()) details.cast else details.actors.map { CloudMediaActor(name = it) }
    }

    val playActionFocusRequester = remember(details.item.id) { FocusRequester() }
    val seriesResumeFocusRequester = remember(details.item.id) { FocusRequester() }
    val firstEpisodeFocusRequester = remember(details.item.id) { FocusRequester() }
    val selectedSeasonFocusRequester = remember(details.item.id) { FocusRequester() }
    val closeFocusRequester = remember(details.item.id) { FocusRequester() }
    val castFirstFocusRequester = remember(details.item.id) { FocusRequester() }
    val recFirstFocusRequester = remember(details.item.id) { FocusRequester() }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    fun focusTopTarget(
        targetRequester: FocusRequester,
        fallbackRequester: FocusRequester? = null,
    ) {
        if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
            if (runCatching { targetRequester.requestFocus(); true }.getOrDefault(false)) return
        }
        coroutineScope.launch {
            listState.scrollToItem(0)
            withFrameNanos { }
            val focused = runCatching { targetRequester.requestFocus(); true }.getOrDefault(false)
            if (!focused && fallbackRequester != null) {
                runCatching { fallbackRequester.requestFocus() }
            }
        }
    }

    fun focusFirstEpisode() {
        if (runCatching { firstEpisodeFocusRequester.requestFocus(); true }.getOrDefault(false)) return
        val firstEpisodeItemIndex = if (seasons.size > 1) 3 else 2
        coroutineScope.launch {
            listState.scrollToItem(firstEpisodeItemIndex)
            withFrameNanos { }
            runCatching { firstEpisodeFocusRequester.requestFocus() }
        }
    }

    fun focusDownSection(targetItemIndex: Int, targetRequester: FocusRequester) {
        if (runCatching { targetRequester.requestFocus(); true }.getOrDefault(false)) return
        coroutineScope.launch {
            val safeIndex = targetItemIndex.coerceAtLeast(0)
            listState.scrollToItem(safeIndex)
            withFrameNanos { }
            runCatching { targetRequester.requestFocus() }
        }
    }

    BackHandler(onBack = onDismiss)

    LaunchedEffect(
        details.item.id,
        effectiveInitialSeason,
        effectiveInitialEpisodeNumber,
        showSeriesResumeAction,
        currentSeasonEpisodes.isNotEmpty(),
    ) {
        if (isSeries && !showSeriesResumeAction && initialEpisodeIndex >= 2) {
            listState.scrollToItem(initialEpisodeIndex)
        } else {
            listState.scrollToItem(0)
        }
        if (isTv) {
            delay(80)
            val initialRequester = if (showSeriesResumeAction) seriesResumeFocusRequester else playActionFocusRequester
            val focused = runCatching { initialRequester.requestFocus(); true }.getOrDefault(false)
            if (!focused && isSeries && currentSeasonEpisodes.isEmpty()) {
                runCatching { closeFocusRequester.requestFocus() }
            }
        }
    }

    val backdropRequest = rememberMediaImageRequest(
        details.backgroundPosterUrl ?: details.item.posterUrl,
        details.item.posterHeaders,
        1280,
        720,
    )
    val posterRequest = rememberMediaImageRequest(
        details.item.posterUrl,
        details.item.posterHeaders,
        320,
        480,
    )

    val playLabel = when {
        details.item.kind == CloudMediaKind.LIVE -> stringResource(R.string.details_start_stream)
        !isSeries && resumeEntry != null && resumeEntry.positionMs > 0L ->
            stringResource(R.string.details_resume_at, TimeUtils.formatDuration(resumeEntry.positionMs))
        else -> stringResource(R.string.details_play_movie)
    }
    val movieDownTarget = when {
        castMembers.isNotEmpty() -> castFirstFocusRequester
        details.recommendations.isNotEmpty() -> recFirstFocusRequester
        else -> null
    }
    val onMoveDownFromMoviePlay: (() -> Unit)? = if (isTv && !isSeries && movieDownTarget != null) {
        { focusDownSection(targetItemIndex = 1, targetRequester = movieDownTarget) }
    } else null
    val onMoveDownFromCast: (() -> Unit)? = if (isTv && details.recommendations.isNotEmpty()) {
        {
            val recIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(1)
            focusDownSection(targetItemIndex = recIndex, targetRequester = recFirstFocusRequester)
        }
    } else null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (rootTestTag != null) Modifier.testTag(rootTestTag) else Modifier),
        ) {
            CloudDetailsBackdrop(backdropRequest = backdropRequest, isTv = isTv)

            val horizontalPad = when {
                isTv -> 48.dp
                isLandscape -> 20.dp
                else -> 18.dp
            }
            Column(modifier = Modifier.fillMaxSize()) {
                // Sol üst Geri düğmesi için ayrı üst çubuk (metinlerle çakışmayı engeller)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = horizontalPad,
                            end = horizontalPad,
                            top = if (isTv) 20.dp else 12.dp,
                            bottom = if (isTv) 10.dp else 8.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val backDownTarget = when {
                        showSeriesResumeAction -> seriesResumeFocusRequester
                        isSeries && seasons.size > 1 -> selectedSeasonFocusRequester
                        isSeries -> firstEpisodeFocusRequester
                        else -> playActionFocusRequester
                    }
                    CloudDetailsBackButton(
                        isTv = isTv,
                        focusRequester = closeFocusRequester,
                        downFocusRequester = backDownTarget,
                        onMoveDown = if (isTv) ({ focusTopTarget(backDownTarget, playActionFocusRequester) }) else null,
                        onDismiss = onDismiss,
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        isTv -> CompositionLocalProvider(LocalBringIntoViewSpec provides DetailsBringIntoViewSpec) {
                            TvDetailsContent(
                                details = details,
                                isSeries = isSeries,
                                seasons = seasons,
                                selectedSeason = selectedSeason,
                                onSelectSeason = { selectedSeason = it },
                                currentSeasonEpisodes = currentSeasonEpisodes,
                                initialEpisodeIndex = initialEpisodeIndex,
                                isLoadingEpisodes = isLoadingEpisodes,
                                isLoadingDetails = isLoadingDetails,
                                currentPlayingEpisodeData = currentPlayingEpisodeData,
                                castMembers = castMembers,
                                posterRequest = posterRequest,
                                playLabel = playLabel,
                                seriesResumeEpisode = if (showSeriesResumeAction) resumeEpisode else null,
                                seriesResumeLabel = if (showSeriesResumeAction) seriesResumeLabel else null,
                                seriesResumeFocusRequester = seriesResumeFocusRequester,
                                listState = listState,
                                playActionFocusRequester = playActionFocusRequester,
                                firstEpisodeFocusRequester = firstEpisodeFocusRequester,
                                selectedSeasonFocusRequester = selectedSeasonFocusRequester,
                                closeFocusRequester = closeFocusRequester,
                                castFirstFocusRequester = castFirstFocusRequester,
                                recFirstFocusRequester = recFirstFocusRequester,
                                movieDownTarget = movieDownTarget,
                                onMoveDownFromMoviePlay = onMoveDownFromMoviePlay,
                                onMoveDownFromCast = onMoveDownFromCast,
                                onMoveUpFromFirstEpisode = {
                                    when {
                                        seasons.size > 1 -> focusTopTarget(selectedSeasonFocusRequester, closeFocusRequester)
                                        showSeriesResumeAction -> focusTopTarget(seriesResumeFocusRequester, closeFocusRequester)
                                        else -> focusTopTarget(closeFocusRequester)
                                    }
                                },
                                onMoveUpFromSeasons = {
                                    if (showSeriesResumeAction) {
                                        focusTopTarget(seriesResumeFocusRequester, closeFocusRequester)
                                    } else {
                                        focusTopTarget(closeFocusRequester)
                                    }
                                },
                                onMoveDownFromSeasons = { focusFirstEpisode() },
                                onMoveUpToMoviePlay = { focusTopTarget(playActionFocusRequester, closeFocusRequester) },
                                onPlay = onPlay,
                                onMediaClick = onMediaClick,
                            )
                        }

                        isLandscape -> PhoneLandscapeDetailsContent(
                            details = details,
                            isSeries = isSeries,
                            seasons = seasons,
                            selectedSeason = selectedSeason,
                            onSelectSeason = { selectedSeason = it },
                            currentSeasonEpisodes = currentSeasonEpisodes,
                            initialEpisodeIndex = initialEpisodeIndex,
                            isLoadingEpisodes = isLoadingEpisodes,
                            isLoadingDetails = isLoadingDetails,
                            currentPlayingEpisodeData = currentPlayingEpisodeData,
                            castMembers = castMembers,
                            posterRequest = posterRequest,
                            playLabel = playLabel,
                            seriesResumeEpisode = if (showSeriesResumeAction) resumeEpisode else null,
                            seriesResumeLabel = if (showSeriesResumeAction) seriesResumeLabel else null,
                            seriesResumeFocusRequester = seriesResumeFocusRequester,
                            listState = listState,
                            playActionFocusRequester = playActionFocusRequester,
                            selectedSeasonFocusRequester = selectedSeasonFocusRequester,
                            closeFocusRequester = closeFocusRequester,
                            onPlay = onPlay,
                            onMediaClick = onMediaClick,
                        )

                        else -> PhonePortraitDetailsContent(
                            details = details,
                            isSeries = isSeries,
                            seasons = seasons,
                            selectedSeason = selectedSeason,
                            onSelectSeason = { selectedSeason = it },
                            currentSeasonEpisodes = currentSeasonEpisodes,
                            initialEpisodeIndex = initialEpisodeIndex,
                            isLoadingEpisodes = isLoadingEpisodes,
                            isLoadingDetails = isLoadingDetails,
                            currentPlayingEpisodeData = currentPlayingEpisodeData,
                            castMembers = castMembers,
                            posterRequest = posterRequest,
                            playLabel = playLabel,
                            seriesResumeEpisode = if (showSeriesResumeAction) resumeEpisode else null,
                            seriesResumeLabel = if (showSeriesResumeAction) seriesResumeLabel else null,
                            seriesResumeFocusRequester = seriesResumeFocusRequester,
                            listState = listState,
                            playActionFocusRequester = playActionFocusRequester,
                            selectedSeasonFocusRequester = selectedSeasonFocusRequester,
                            closeFocusRequester = closeFocusRequester,
                            onPlay = onPlay,
                            onMediaClick = onMediaClick,
                        )
                    }
                }
            }

            openingFeedback?.let { feedback ->
                MediaOpeningFeedbackBanner(
                    feedback = feedback,
                    isTv = isTv,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (isTv) 18.dp else 12.dp),
                )
            }
        }
    }
}

@Composable
private fun TvDetailsContent(
    details: CloudMediaDetails,
    isSeries: Boolean,
    seasons: List<Int>,
    selectedSeason: Int,
    onSelectSeason: (Int) -> Unit,
    currentSeasonEpisodes: List<CloudMediaEpisode>,
    initialEpisodeIndex: Int,
    isLoadingEpisodes: Boolean = false,
    isLoadingDetails: Boolean = false,
    currentPlayingEpisodeData: String? = null,
    castMembers: List<CloudMediaActor>,
    posterRequest: coil.request.ImageRequest,
    playLabel: String,
    seriesResumeEpisode: CloudMediaEpisode? = null,
    seriesResumeLabel: String? = null,
    seriesResumeFocusRequester: FocusRequester = remember { FocusRequester() },
    listState: androidx.compose.foundation.lazy.LazyListState,
    playActionFocusRequester: FocusRequester,
    firstEpisodeFocusRequester: FocusRequester,
    selectedSeasonFocusRequester: FocusRequester,
    closeFocusRequester: FocusRequester,
    castFirstFocusRequester: FocusRequester,
    recFirstFocusRequester: FocusRequester,
    movieDownTarget: FocusRequester?,
    onMoveDownFromMoviePlay: (() -> Unit)? = null,
    onMoveDownFromCast: (() -> Unit)? = null,
    onMoveUpFromFirstEpisode: () -> Unit,
    onMoveUpFromSeasons: () -> Unit,
    onMoveDownFromSeasons: () -> Unit,
    onMoveUpToMoviePlay: () -> Unit,
    onPlay: (CloudMediaEpisode?) -> Unit,
    onMediaClick: ((CloudMediaItem) -> Unit)?,
) {
    val sparseMovie = !isSeries && castMembers.isEmpty() && details.recommendations.isEmpty()
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp),
        contentPadding = PaddingValues(
            top = if (sparseMovie) 28.dp else 4.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header_section") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = if (isSeries) Alignment.Top else Alignment.CenterVertically,
            ) {
                CloudDetailsPoster(
                    posterRequest = posterRequest,
                    title = details.item.title,
                    width = if (isSeries) 106.dp else 184.dp,
                    height = if (isSeries) 159.dp else 276.dp,
                )
                Spacer(Modifier.width(if (isSeries) 20.dp else 28.dp))
                Column(modifier = Modifier.weight(1f)) {
                    CloudDetailsTitleAndMeta(
                        details = details,
                        seasonCount = seasons.size,
                        isSeries = isSeries,
                        titleFontSize = if (isSeries) 24 else 30,
                        titleMaxLines = 2,
                    )
                    if (!details.plot.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = details.plot,
                            color = Color(0xFFBACADB),
                            fontSize = if (isSeries) 13.sp else 14.sp,
                            lineHeight = if (isSeries) 18.sp else 20.sp,
                            maxLines = if (isSeries) 2 else 5,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (isLoadingDetails) {
                        Spacer(Modifier.height(10.dp))
                        DetailsLoadingInlineIndicator()
                    }
                    if (isSeries && seriesResumeEpisode != null && seriesResumeLabel != null) {
                        Spacer(Modifier.height(14.dp))
                        CloudPlayActionButton(
                            label = seriesResumeLabel,
                            isTv = true,
                            focusRequester = seriesResumeFocusRequester,
                            upFocusRequester = closeFocusRequester,
                            downFocusRequester = if (seasons.size > 1) selectedSeasonFocusRequester else firstEpisodeFocusRequester,
                            testTag = "series_resume_action",
                            onClick = { onPlay(seriesResumeEpisode) },
                        )
                    } else if (!isSeries) {
                        Spacer(Modifier.height(18.dp))
                        CloudPlayActionButton(
                            label = playLabel,
                            isTv = true,
                            focusRequester = playActionFocusRequester,
                            upFocusRequester = closeFocusRequester,
                            downFocusRequester = movieDownTarget,
                            onMoveDown = onMoveDownFromMoviePlay,
                            onClick = { onPlay(null) },
                        )
                    }
                }
            }
        }

        if (isSeries) {
            detailsSeasonAndEpisodeItems(
                seasons = seasons,
                selectedSeason = selectedSeason,
                onSelectSeason = onSelectSeason,
                currentSeasonEpisodes = currentSeasonEpisodes,
                initialEpisodeIndex = initialEpisodeIndex,
                requestInitialEpisodeFocus = seriesResumeEpisode == null,
                isLoadingEpisodes = isLoadingEpisodes,
                currentPlayingEpisodeData = currentPlayingEpisodeData,
                isTv = true,
                selectedSeasonFocusRequester = selectedSeasonFocusRequester,
                firstEpisodeFocusRequester = firstEpisodeFocusRequester,
                playActionFocusRequester = playActionFocusRequester,
                closeFocusRequester = closeFocusRequester,
                onMoveUpFromFirstEpisode = onMoveUpFromFirstEpisode,
                onMoveUpFromSeasons = onMoveUpFromSeasons,
                onMoveDownFromSeasons = onMoveDownFromSeasons,
                onPlay = onPlay,
            )
        }

        detailsCastAndRecommendationItems(
            castMembers = castMembers,
            castImageHeaders = details.item.posterHeaders,
            recommendations = details.recommendations,
            isTv = true,
            castFirstFocusRequester = castFirstFocusRequester,
            upFromCastFocusRequester = if (!isSeries) playActionFocusRequester else null,
            onMoveUpFromCast = if (!isSeries) onMoveUpToMoviePlay else null,
            onMoveDownFromCast = onMoveDownFromCast,
            upFromRecommendationsFocusRequester = when {
                castMembers.isNotEmpty() -> castFirstFocusRequester
                !isSeries -> playActionFocusRequester
                else -> null
            },
            onMoveUpFromRecommendations = if (!isSeries && castMembers.isEmpty()) onMoveUpToMoviePlay else null,
            recFirstFocusRequester = recFirstFocusRequester,
            onMediaClick = onMediaClick,
        )
    }
}

@Composable
private fun PhonePortraitDetailsContent(
    details: CloudMediaDetails,
    isSeries: Boolean,
    seasons: List<Int>,
    selectedSeason: Int,
    onSelectSeason: (Int) -> Unit,
    currentSeasonEpisodes: List<CloudMediaEpisode>,
    initialEpisodeIndex: Int,
    isLoadingEpisodes: Boolean = false,
    isLoadingDetails: Boolean = false,
    currentPlayingEpisodeData: String? = null,
    castMembers: List<CloudMediaActor>,
    posterRequest: coil.request.ImageRequest,
    playLabel: String,
    seriesResumeEpisode: CloudMediaEpisode? = null,
    seriesResumeLabel: String? = null,
    seriesResumeFocusRequester: FocusRequester = remember { FocusRequester() },
    listState: androidx.compose.foundation.lazy.LazyListState,
    playActionFocusRequester: FocusRequester,
    selectedSeasonFocusRequester: FocusRequester,
    closeFocusRequester: FocusRequester,
    onPlay: (CloudMediaEpisode?) -> Unit,
    onMediaClick: ((CloudMediaItem) -> Unit)?,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header_section") {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                CloudDetailsPoster(
                    posterRequest = posterRequest,
                    title = details.item.title,
                    width = 106.dp,
                    height = 159.dp,
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    CloudDetailsTitleAndMeta(
                        details = details,
                        seasonCount = seasons.size,
                        isSeries = isSeries,
                        titleFontSize = 20,
                        titleMaxLines = 3,
                    )
                }
            }
        }

        if (!details.plot.isNullOrBlank()) {
            item(key = "plot_section") {
                Text(
                    text = details.plot,
                    color = Color(0xFFC7D5E5),
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    maxLines = if (isSeries) 5 else 12,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (isLoadingDetails) {
            item(key = "plot_loading") {
                DetailsLoadingInlineIndicator()
            }
        }

        if (isSeries && seriesResumeEpisode != null && seriesResumeLabel != null) {
            item(key = "series_resume_action") {
                CloudPlayActionButton(
                    label = seriesResumeLabel,
                    isTv = false,
                    focusRequester = seriesResumeFocusRequester,
                    upFocusRequester = closeFocusRequester,
                    fillWidth = true,
                    testTag = "series_resume_action",
                    onClick = { onPlay(seriesResumeEpisode) },
                )
            }
        }

        if (!isSeries) {
            item(key = "film_play_action") {
                CloudPlayActionButton(
                    label = playLabel,
                    isTv = false,
                    focusRequester = playActionFocusRequester,
                    upFocusRequester = closeFocusRequester,
                    fillWidth = true,
                    onClick = { onPlay(null) },
                )
            }
        } else {
            detailsSeasonAndEpisodeItems(
                seasons = seasons,
                selectedSeason = selectedSeason,
                onSelectSeason = onSelectSeason,
                currentSeasonEpisodes = currentSeasonEpisodes,
                initialEpisodeIndex = initialEpisodeIndex,
                requestInitialEpisodeFocus = seriesResumeEpisode == null,
                isLoadingEpisodes = isLoadingEpisodes,
                currentPlayingEpisodeData = currentPlayingEpisodeData,
                isTv = false,
                selectedSeasonFocusRequester = selectedSeasonFocusRequester,
                playActionFocusRequester = playActionFocusRequester,
                closeFocusRequester = closeFocusRequester,
                onPlay = onPlay,
            )
        }

        detailsCastAndRecommendationItems(
            castMembers = castMembers,
            castImageHeaders = details.item.posterHeaders,
            recommendations = details.recommendations,
            isTv = false,
            upFromRecommendationsFocusRequester = null,
            recFirstFocusRequester = null,
            onMediaClick = onMediaClick,
        )
    }
}

@Composable
private fun PhoneLandscapeDetailsContent(
    details: CloudMediaDetails,
    isSeries: Boolean,
    seasons: List<Int>,
    selectedSeason: Int,
    onSelectSeason: (Int) -> Unit,
    currentSeasonEpisodes: List<CloudMediaEpisode>,
    initialEpisodeIndex: Int,
    isLoadingEpisodes: Boolean = false,
    isLoadingDetails: Boolean = false,
    currentPlayingEpisodeData: String? = null,
    castMembers: List<CloudMediaActor>,
    posterRequest: coil.request.ImageRequest,
    playLabel: String,
    seriesResumeEpisode: CloudMediaEpisode? = null,
    seriesResumeLabel: String? = null,
    seriesResumeFocusRequester: FocusRequester = remember { FocusRequester() },
    listState: androidx.compose.foundation.lazy.LazyListState,
    playActionFocusRequester: FocusRequester,
    selectedSeasonFocusRequester: FocusRequester,
    closeFocusRequester: FocusRequester,
    onPlay: (CloudMediaEpisode?) -> Unit,
    onMediaClick: ((CloudMediaItem) -> Unit)?,
) {
    val hasAnyActorPhotos = remember(castMembers) { castMembers.any { !it.imageUrl.isNullOrBlank() } }
    val hasRightPane = isSeries || hasAnyActorPhotos || details.recommendations.isNotEmpty()
    if (!hasRightPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CloudDetailsPoster(
                posterRequest = posterRequest,
                title = details.item.title,
                width = 132.dp,
                height = 198.dp,
            )
            Spacer(Modifier.width(22.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                CloudDetailsTitleAndMeta(
                    details = details,
                    seasonCount = seasons.size,
                    isSeries = false,
                    titleFontSize = 22,
                    titleMaxLines = 2,
                )
                if (!details.plot.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = details.plot,
                        color = Color(0xFFC7D5E5),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (isLoadingDetails) {
                    Spacer(Modifier.height(10.dp))
                    DetailsLoadingInlineIndicator()
                }
                Spacer(Modifier.height(14.dp))
                CloudPlayActionButton(
                    label = playLabel,
                    isTv = false,
                    focusRequester = playActionFocusRequester,
                    upFocusRequester = closeFocusRequester,
                    fillWidth = false,
                    compact = true,
                    onClick = { onPlay(null) },
                )
                if (castMembers.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    CloudCastTextLine(
                        castMembers = castMembers,
                        isTv = false,
                    )
                }
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                CloudDetailsPoster(
                    posterRequest = posterRequest,
                    title = details.item.title,
                    width = 84.dp,
                    height = 126.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    CloudDetailsTitleAndMeta(
                        details = details,
                        seasonCount = seasons.size,
                        isSeries = isSeries,
                        titleFontSize = 17,
                        titleMaxLines = 3,
                        showTags = true,
                    )
                }
            }
            if (!details.plot.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = details.plot,
                    color = Color(0xFFBACADB),
                    fontSize = 12.5.sp,
                    lineHeight = 17.5.sp,
                    maxLines = if (isSeries) 5 else 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSeries && seriesResumeEpisode != null && seriesResumeLabel != null) {
                Spacer(Modifier.height(12.dp))
                CloudPlayActionButton(
                    label = seriesResumeLabel,
                    isTv = false,
                    focusRequester = seriesResumeFocusRequester,
                    upFocusRequester = closeFocusRequester,
                    fillWidth = true,
                    compact = true,
                    testTag = "series_resume_action",
                    onClick = { onPlay(seriesResumeEpisode) },
                )
            } else if (!isSeries) {
                Spacer(Modifier.height(12.dp))
                CloudPlayActionButton(
                    label = playLabel,
                    isTv = false,
                    focusRequester = playActionFocusRequester,
                    upFocusRequester = closeFocusRequester,
                    fillWidth = true,
                    compact = true,
                    onClick = { onPlay(null) },
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isSeries) {
                detailsSeasonAndEpisodeItems(
                    seasons = seasons,
                    selectedSeason = selectedSeason,
                    onSelectSeason = onSelectSeason,
                    currentSeasonEpisodes = currentSeasonEpisodes,
                    initialEpisodeIndex = initialEpisodeIndex,
                    isLoadingEpisodes = isLoadingEpisodes,
                    currentPlayingEpisodeData = currentPlayingEpisodeData,
                    isTv = false,
                    selectedSeasonFocusRequester = selectedSeasonFocusRequester,
                    playActionFocusRequester = playActionFocusRequester,
                    closeFocusRequester = closeFocusRequester,
                    onPlay = onPlay,
                )
            }
            detailsCastAndRecommendationItems(
                castMembers = castMembers,
                castImageHeaders = details.item.posterHeaders,
                recommendations = details.recommendations,
                isTv = false,
                upFromRecommendationsFocusRequester = null,
                recFirstFocusRequester = null,
                onMediaClick = onMediaClick,
            )
        }
    }
}

private fun LazyListScope.detailsSeasonAndEpisodeItems(
    seasons: List<Int>,
    selectedSeason: Int,
    onSelectSeason: (Int) -> Unit,
    currentSeasonEpisodes: List<CloudMediaEpisode>,
    initialEpisodeIndex: Int = 0,
    requestInitialEpisodeFocus: Boolean = true,
    isLoadingEpisodes: Boolean = false,
    currentPlayingEpisodeData: String? = null,
    isTv: Boolean,
    selectedSeasonFocusRequester: FocusRequester,
    firstEpisodeFocusRequester: FocusRequester? = null,
    playActionFocusRequester: FocusRequester,
    closeFocusRequester: FocusRequester,
    onMoveUpFromFirstEpisode: (() -> Unit)? = null,
    onMoveUpFromSeasons: (() -> Unit)? = null,
    onMoveDownFromSeasons: (() -> Unit)? = null,
    onPlay: (CloudMediaEpisode?) -> Unit,
) {
    if (seasons.size > 1) {
        item(key = "season_tabs") {
            Column {
                Text(
                    text = stringResource(R.string.details_section_seasons),
                    color = Color(0xFF7E97B1),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                val seasonListState = rememberLazyListState()
                LaunchedEffect(selectedSeason, seasons) {
                    val selectedIdx = seasons.indexOf(selectedSeason)
                    if (selectedIdx >= 0) {
                        seasonListState.scrollToItem(selectedIdx)
                    }
                }
                LazyRow(
                    state = seasonListState,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(seasons) { seasonIndex, seasonNum ->
                        val isSelected = seasonNum == selectedSeason
                        CloudSeasonTab(
                            seasonNum = seasonNum,
                            isSelected = isSelected,
                            isTv = isTv,
                            modifier = Modifier
                                .then(if (isSelected) Modifier.focusRequester(selectedSeasonFocusRequester) else Modifier)
                                .focusProperties {
                                    up = closeFocusRequester
                                    down = firstEpisodeFocusRequester ?: playActionFocusRequester
                                    if (seasonIndex == 0) left = FocusRequester.Cancel
                                    if (seasonIndex == seasons.lastIndex) right = FocusRequester.Cancel
                                }
                                .then(
                                    if (isTv) {
                                        Modifier.onPreviewKeyEvent { event ->
                                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            when (event.nativeKeyEvent.keyCode) {
                                                KeyEvent.KEYCODE_DPAD_UP -> {
                                                    onMoveUpFromSeasons?.let { it(); true } ?: false
                                                }
                                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    onMoveDownFromSeasons?.let { it(); true } ?: false
                                                }
                                                else -> false
                                            }
                                        }
                                    } else Modifier
                                ),
                            onClick = { onSelectSeason(seasonNum) },
                        )
                    }
                }
            }
        }
    }

    item(key = "episodes_header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.details_season_episodes_title, selectedSeason),
                color = Color.White,
                fontSize = if (isTv) 17.sp else 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = pluralStringResource(R.plurals.details_episode_count, currentSeasonEpisodes.size, currentSeasonEpisodes.size),
                color = Color(0xFF7E97B1),
                fontSize = 12.sp,
            )
        }
    }

    if (isLoadingEpisodes && currentSeasonEpisodes.isEmpty()) {
        item(key = "episodes_loading") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 28.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF00E5FF),
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.details_loading_episodes),
                    color = Color(0xFFBACADB),
                    fontSize = 14.sp,
                )
            }
        }
    } else if (currentSeasonEpisodes.isEmpty()) {
        item(key = "episodes_empty") {
            Text(
                text = stringResource(R.string.details_no_episodes_in_season),
                color = Color(0xFF869FB8),
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 18.dp),
            )
        }
    }

    itemsIndexed(
        currentSeasonEpisodes,
        key = { index, ep -> "$index:${ep.season}:${ep.number}:${ep.data.hashCode()}" },
    ) { index, episode ->
        val isInitialTarget = index == initialEpisodeIndex.coerceIn(0, (currentSeasonEpisodes.size - 1).coerceAtLeast(0))
        CloudEpisodeRowCard(
            episode = episode,
            isTv = isTv,
            isPlaying = currentPlayingEpisodeData != null && episode.data == currentPlayingEpisodeData,
            modifier = Modifier
                .then(
                    if (index == 0 && firstEpisodeFocusRequester != null) {
                        Modifier.focusRequester(firstEpisodeFocusRequester)
                    } else Modifier
                )
                .then(
                    if (isInitialTarget) {
                        Modifier
                            .focusRequester(playActionFocusRequester)
                            .then(
                                if (isTv && requestInitialEpisodeFocus) Modifier.requestInitialFocus(playActionFocusRequester)
                                else Modifier
                            )
                    } else Modifier
                )
                .focusProperties {
                    left = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                    if (index == 0) {
                        up = if (seasons.size > 1) selectedSeasonFocusRequester else closeFocusRequester
                    }
                }
                .then(
                    if (isTv && index == 0 && onMoveUpFromFirstEpisode != null) {
                        Modifier.onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                            ) {
                                onMoveUpFromFirstEpisode()
                                true
                            } else {
                                false
                            }
                        }
                    } else Modifier
                )
                .testTag("cloud_media_episode_${episode.season}_${episode.number}"),
            onClick = { onPlay(episode) },
        )
    }
}

private fun LazyListScope.detailsCastAndRecommendationItems(
    castMembers: List<CloudMediaActor>,
    castImageHeaders: Map<String, String> = emptyMap(),
    recommendations: List<CloudMediaItem>,
    isTv: Boolean,
    castFirstFocusRequester: FocusRequester? = null,
    upFromCastFocusRequester: FocusRequester? = null,
    onMoveUpFromCast: (() -> Unit)? = null,
    onMoveDownFromCast: (() -> Unit)? = null,
    upFromRecommendationsFocusRequester: FocusRequester?,
    onMoveUpFromRecommendations: (() -> Unit)? = null,
    recFirstFocusRequester: FocusRequester?,
    onMediaClick: ((CloudMediaItem) -> Unit)?,
) {
    if (castMembers.isNotEmpty()) {
        val hasAnyActorPhotos = castMembers.any { !it.imageUrl.isNullOrBlank() }
        item(key = "cast_section") {
            if (isTv || hasAnyActorPhotos) {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    Text(
                        text = stringResource(R.string.details_section_cast),
                        color = Color(0xFF7E97B1),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        itemsIndexed(castMembers) { index, actor ->
                            CloudActorCard(
                                actor = actor,
                                isTv = isTv,
                                imageHeaders = castImageHeaders,
                                modifier = if (isTv) {
                                    Modifier
                                        .then(
                                            if (index == 0 && castFirstFocusRequester != null) {
                                                Modifier.focusRequester(castFirstFocusRequester)
                                            } else Modifier
                                        )
                                        .focusProperties {
                                            if (upFromCastFocusRequester != null) {
                                                up = upFromCastFocusRequester
                                            }
                                            down = if (recommendations.isNotEmpty() && recFirstFocusRequester != null) {
                                                recFirstFocusRequester
                                            } else {
                                                FocusRequester.Cancel
                                            }
                                            if (index == 0) left = FocusRequester.Cancel
                                            if (index == castMembers.lastIndex) right = FocusRequester.Cancel
                                        }
                                        .onPreviewKeyEvent { event ->
                                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            when (event.nativeKeyEvent.keyCode) {
                                                KeyEvent.KEYCODE_DPAD_UP -> {
                                                    onMoveUpFromCast?.let { it(); true } ?: false
                                                }
                                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                    onMoveDownFromCast?.let { it(); true } ?: false
                                                }
                                                else -> false
                                            }
                                        }
                                } else Modifier,
                            )
                        }
                    }
                }
            } else {
                CloudCastTextLine(
                    castMembers = castMembers,
                    isTv = isTv,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }

    if (recommendations.isNotEmpty()) {
        item(key = "recommendations_section") {
            Column(modifier = Modifier.padding(top = 6.dp)) {
                Text(
                    text = stringResource(R.string.details_section_similar),
                    color = Color(0xFF7E97B1),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(recommendations, key = { _, item -> item.id }) { index, recItem ->
                        CloudRecommendationCard(
                            item = recItem,
                            isTv = isTv,
                            modifier = Modifier
                                .then(
                                    if (index == 0 && recFirstFocusRequester != null) {
                                        Modifier.focusRequester(recFirstFocusRequester)
                                    } else Modifier
                                )
                                .focusProperties {
                                    if (upFromRecommendationsFocusRequester != null) {
                                        up = upFromRecommendationsFocusRequester
                                    }
                                    down = FocusRequester.Cancel
                                    if (index == 0) left = FocusRequester.Cancel
                                    if (index == recommendations.lastIndex) right = FocusRequester.Cancel
                                }
                                .then(
                                    if (isTv && onMoveUpFromRecommendations != null) {
                                        Modifier.onPreviewKeyEvent { event ->
                                            if (event.type == KeyEventType.KeyDown &&
                                                event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                            ) {
                                                onMoveUpFromRecommendations()
                                                true
                                            } else false
                                        }
                                    } else Modifier
                                ),
                            onClick = { onMediaClick?.invoke(recItem) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailsLoadingInlineIndicator() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag("details_loading_indicator"),
    ) {
        CircularProgressIndicator(
            color = Color(0xFF00E5FF),
            strokeWidth = 2.dp,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = stringResource(R.string.details_loading_details),
            color = Color(0xFF8FA7C0),
            fontSize = 12.5.sp,
        )
    }
}
