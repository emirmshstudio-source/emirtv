package com.example.emirtv.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.emirtv.R
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.model.Channel
import com.example.emirtv.model.EpgProgram
import com.example.emirtv.model.StreamDetails
import com.example.emirtv.ui.theme.EmirCardSurface
import com.example.emirtv.ui.theme.EmirCardSurfaceFocused
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.theme.EmirFocusBlue
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.ui.theme.EmirTextSecondary
import com.example.emirtv.util.onDpadClick
import com.example.emirtv.util.requestInitialFocus

/**
 * 2. SEÇENEK: Detaylı hızlı menü ve kanal gezinme şeridi.
 * TV, telefon dikey ve telefon yatay düzenlerini uygulama geneliyle uyumlu sunar.
 */
@Composable
fun DetailedQuickMenu(
    channel: Channel?,
    channelNumber: Int,
    isTv: Boolean,
    onPreviousClick: () -> Unit,
    onOpenMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
    isVod: Boolean = false,
    isPlaying: Boolean = true,
    currentPositionMs: Long = 0L,
    durationMs: Long = 0L,
    accumulatedDeltaMs: Long = 0L,
    currentProgram: EpgProgram? = null,
    aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    streamDetails: StreamDetails? = null,
    channels: List<Channel> = emptyList(),
    onSelectChannel: ((Channel) -> Unit)? = null,
    onToggleAspectRatio: (() -> Unit)? = null,
    onOpenQualityClick: (() -> Unit)? = null,
    onOpenSourcesClick: (() -> Unit)? = null,
    hasSourceOptions: Boolean = (channel?.sources?.isNotEmpty() == true),
    hasSubtitleOptions: Boolean = false,
    isSubtitleActive: Boolean = false,
    hasMultipleAudioTracks: Boolean = false,
    onOpenSubtitlesClick: (() -> Unit)? = null,
    onOpenAudioClick: (() -> Unit)? = null,
    onOpenMediaClick: (() -> Unit)? = null,
    onOpenEpisodesClick: (() -> Unit)? = null,
    onSeekBy: ((Long) -> Unit)? = null,
    onSeekTo: ((Long) -> Unit)? = null,
    onTogglePlayPause: (() -> Unit)? = null,
    onNextClick: (() -> Unit)? = null,
    onInteraction: (() -> Unit)? = null,
    episodesDialogVisible: Boolean = false,
    onPlayNextEpisode: (() -> Unit)? = null,
    nextProgram: EpgProgram? = null,
    onDismissOsd: (() -> Unit)? = null,
) {
    val configuration = LocalConfiguration.current
    val phoneLandscape = !isTv && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val phonePortrait = !isTv && !phoneLandscape
    val isClockVisible = !isVod && (isTv || configuration.screenWidthDp >= 600)
    val currentTimeText = rememberCompactClockText(enabled = isVisible && isClockVisible)

    val currentIsVisible by rememberUpdatedState(isVisible)
    val currentOnInteraction by rememberUpdatedState(onInteraction)
    val notifyInteraction: () -> Unit = remember {
        { if (currentIsVisible) currentOnInteraction?.invoke() }
    }

    var focusGeneration by remember { mutableIntStateOf(0) }
    var wasVisible by remember { mutableStateOf(isVisible) }
    if (isVisible && !wasVisible) {
        focusGeneration++
    }
    wasVisible = isVisible

    val firstItemFocusRequester = remember(focusGeneration) { FocusRequester() }
    val currentChannelFocusRequester = remember(channel?.id, focusGeneration) { FocusRequester() }
    val quickMenuState = rememberLazyListState()
    val indexedChannels = channels as? com.example.emirtv.model.IndexedChannelList
    val currentChannelIndex = if (indexedChannels != null) indexedChannels.positionOf(channel?.id)
        else remember(channels, channel?.id) { channels.indexOfFirst { it.id == channel?.id } }
    var lastChannelFocusRequester by remember(channels, focusGeneration) { mutableStateOf<FocusRequester?>(null) }
    var isToolsExpanded by remember(focusGeneration) { mutableStateOf(false) }
    val isChannelStripVisible = !isVod
    val episodesFocusRequester = rememberEpisodesReturnFocus(
        episodesDialogVisible,
        isVisible && isTv && channel?.category == "Diziler" && onOpenEpisodesClick != null,
    )

    LaunchedEffect(isVisible, isVod, isChannelStripVisible, channel?.id, channels, currentChannelIndex) {
        if (isVisible && isChannelStripVisible && currentChannelIndex >= 0) {
            snapshotFlow { quickMenuState.layoutInfo.viewportEndOffset > 0 }.first { it }
            val layout = quickMenuState.layoutInfo
            val alreadyFullyVisible = layout.visibleItemsInfo.any { item ->
                item.index == currentChannelIndex &&
                    item.offset >= 0 &&
                    item.offset + item.size <= layout.viewportEndOffset
            }
            if (!alreadyFullyVisible) {
                quickMenuState.scrollToItem((currentChannelIndex - 1).coerceAtLeast(0))
            }
        }
    }

    LaunchedEffect(isTv, isVisible, isToolsExpanded) {
        if (isTv && isVisible && isToolsExpanded) {
            withFrameNanos { }
            runCatching { firstItemFocusRequester.requestFocus() }
        }
    }

    val safeInsetsModifier = if (!isTv) {
        Modifier
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    } else {
        Modifier
    }

    val horizontalPadding = when {
        isTv -> 28.dp
        phonePortrait -> 14.dp
        else -> 16.dp
    }
    val topPadding = when {
        isTv && isVod -> 12.dp
        isTv -> 16.dp
        phonePortrait -> 10.dp
        else -> 8.dp
    }
    val bottomPadding = when {
        isTv && isVod -> 8.dp
        isTv -> 10.dp
        phonePortrait -> 8.dp
        else -> 6.dp
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Transparent,
                        Color(0xE8080C14),
                        Color(0xFC06080E),
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(safeInsetsModifier)
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = topPadding,
                    bottom = bottomPadding,
                )
        ) {
            if (isVod) {
                DetailedVodPanel(
                    channel = channel,
                    isTv = isTv,
                    phonePortrait = phonePortrait,
                    isPlaying = isPlaying,
                    currentPositionMs = currentPositionMs,
                    durationMs = durationMs,
                    accumulatedDeltaMs = accumulatedDeltaMs,
                    aspectRatioMode = aspectRatioMode,
                    streamDetails = streamDetails,
                    hasSourceOptions = hasSourceOptions,
                    hasSubtitleOptions = hasSubtitleOptions,
                    isSubtitleActive = isSubtitleActive,
                    hasMultipleAudioTracks = hasMultipleAudioTracks,
                    episodesFocusRequester = episodesFocusRequester,
                    onOpenMenuClick = onOpenMenuClick,
                    onToggleAspectRatio = onToggleAspectRatio,
                    onOpenQualityClick = onOpenQualityClick,
                    onOpenSourcesClick = onOpenSourcesClick,
                    onOpenSubtitlesClick = onOpenSubtitlesClick,
                    onOpenAudioClick = onOpenAudioClick,
                    onOpenEpisodesClick = onOpenEpisodesClick,
                    onSeekBy = onSeekBy,
                    onSeekTo = onSeekTo,
                    onTogglePlayPause = onTogglePlayPause,
                    onPlayNextEpisode = onPlayNextEpisode,
                    onDismissOsd = onDismissOsd,
                    onInteraction = onInteraction,
                )
                return@Column
            }

            val showBottomTools = isToolsExpanded || currentChannelIndex < 0
            val liveControls = @Composable { portraitRow: Boolean ->
                DetailedLiveControls(
                    isTv = isTv,
                    phonePortrait = portraitRow,
                    placedBelowChannels = true,
                    aspectRatioMode = aspectRatioMode,
                    sourceCount = channel?.sources?.size ?: 0,
                    hasSourceOptions = hasSourceOptions,
                    qualityLabel = streamDetails?.resolutionLabel?.takeIf { it.isNotBlank() } ?: stringResource(R.string.osd_quality),
                    firstFocusRequester = firstItemFocusRequester,
                    requestInitialFocus = isTv && isVisible && currentChannelIndex < 0,
                    onOpenMenu = onOpenMenuClick,
                    onChannelsRequested = {
                        if (currentChannelIndex >= 0) {
                            isToolsExpanded = false
                            val restored = lastChannelFocusRequester?.let { req ->
                                runCatching { req.requestFocus() }.isSuccess
                            } ?: false
                            if (!restored) {
                                runCatching { currentChannelFocusRequester.requestFocus() }
                            }
                        } else {
                            onDismissOsd?.invoke()
                        }
                    },
                    onInteraction = notifyInteraction,
                    onToggleAspectRatio = onToggleAspectRatio,
                    onOpenSources = onOpenSourcesClick,
                    onOpenQuality = onOpenQualityClick,
                    onOpenMedia = onOpenMediaClick,
                )
            }

            // 1. BÖLÜM: Logo, Kanal/Program Başlığı, Rozetler, Saat (TV ve telefonda ortak ferah üst satır)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                HeaderChannelLogo(
                    channel = channel,
                    isTv = isTv,
                    phonePortrait = phonePortrait,
                )

                Spacer(modifier = Modifier.width(if (isTv) 14.dp else 10.dp))

                HeaderInfoColumn(
                    channel = channel,
                    channelNumber = channelNumber,
                    currentProgram = currentProgram,
                    nextProgram = nextProgram,
                    streamDetails = streamDetails,
                    isTv = isTv,
                    phonePortrait = phonePortrait,
                    modifier = Modifier.weight(1f),
                )

                if (isClockVisible && currentTimeText.isNotEmpty()) {
                    Spacer(Modifier.width(if (isTv) 12.dp else 8.dp))
                    Text(
                        text = currentTimeText,
                        color = Color(0xFFB8C8DA),
                        fontSize = if (isTv) 14.sp else 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("detailed_info_clock"),
                    )
                }
            }

            // 2. BÖLÜM: Yayın Akışı İlerleme Çubuğu (EPG yoksa ince ayırıcı)
            DetailedLiveProgressOrDivider(
                currentProgram = currentProgram,
                isTv = isTv,
                phonePortrait = phonePortrait,
            )

            // 3. BÖLÜM: Yatay Kanal Kartları Şeridi
            AnimatedVisibility(
                visible = isChannelStripVisible,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                LazyRow(
                    state = quickMenuState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .onPreviewKeyEvent { event ->
                            when (event.nativeKeyEvent.keyCode) {
                                android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                    if (event.type == KeyEventType.KeyDown) {
                                        notifyInteraction()
                                    }
                                    true
                                }
                                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    if (event.type == KeyEventType.KeyDown) {
                                        notifyInteraction()
                                        isToolsExpanded = true
                                    }
                                    true
                                }
                                else -> false
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(if (isTv) 10.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (channels.isNotEmpty()) {
                        itemsIndexed(
                            channels,
                            key = { index, ch -> indexedChannels?.itemKey(index) ?: "${ch.id}_$index" },
                        ) { index, ch ->
                            val isCurrent = ch.id == channel?.id &&
                                (indexedChannels == null ||
                                    ch.streamUrl == channel.streamUrl ||
                                    ch.streamUrl == channel.resolverUrl)
                            val cardFocusRequester = if (index == currentChannelIndex) currentChannelFocusRequester
                            else remember(indexedChannels?.itemKey(index) ?: ch.id, index) { FocusRequester() }
                            val cardProgress = if (isCurrent) currentProgram?.progress() else null

                            DetailedChannelCard(
                                channel = ch,
                                isCurrent = isCurrent,
                                isTv = isTv,
                                phonePortrait = phonePortrait,
                                progress = cardProgress,
                                modifier = Modifier
                                    .testTag("detailed_channel_${ch.id}_$index")
                                    .focusRequester(cardFocusRequester)
                                    .focusProperties {
                                        if (index == 0) left = FocusRequester.Cancel
                                        if (index == channels.lastIndex) right = FocusRequester.Cancel
                                    }
                                    .then(
                                        if (isTv && isVisible && !isToolsExpanded && index == currentChannelIndex) {
                                            Modifier.requestInitialFocus(cardFocusRequester)
                                        } else Modifier
                                    ),
                                onClick = {
                                    if (isCurrent && onDismissOsd != null) {
                                        onDismissOsd()
                                    } else {
                                        notifyInteraction()
                                        if (indexedChannels != null) indexedChannels.select(index) { onSelectChannel?.invoke(it) }
                                        else onSelectChannel?.invoke(ch)
                                    }
                                },
                                onFocused = {
                                    lastChannelFocusRequester = cardFocusRequester
                                    notifyInteraction()
                                },
                            )
                        }
                    }
                }
            }

            // 4. BÖLÜM: Ortak Alt Araç Çubuğu (TV'de Aşağı ile, telefonda Araçlar satırına dokunarak açılır)
            AnimatedVisibility(
                visible = showBottomTools,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(if (isTv) 10.dp else 8.dp))
                    liveControls(phonePortrait)
                }
            }
            if (!isTv || !showBottomTools) {
                val toolsToggleModifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (isTv) 4.dp else 2.dp)
                    .then(
                        if (!isTv) {
                            Modifier
                                .heightIn(min = 28.dp)
                                .clickable {
                                    notifyInteraction()
                                    isToolsExpanded = !isToolsExpanded
                                }
                        } else Modifier
                    )
                    .testTag("detailed_tools_hint")
                Row(
                    modifier = toolsToggleModifier,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val toolsLabel = stringResource(R.string.osd_tools)
                    Icon(
                        imageVector = if (!isTv && showBottomTools) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (!isTv && showBottomTools) stringResource(R.string.osd_hide_tools) else toolsLabel,
                        tint = Color.White.copy(alpha = 0.68f),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = toolsLabel,
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderChannelLogo(
    channel: Channel?,
    isTv: Boolean,
    phonePortrait: Boolean,
) {
    val width: Dp
    val height: Dp
    when {
        isTv -> {
            width = 110.dp
            height = 64.dp
        }
        phonePortrait -> {
            width = 56.dp
            height = 38.dp
        }
        else -> {
            width = 64.dp
            height = 40.dp
        }
    }
    val corner = if (isTv) 12.dp else 8.dp
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(corner))
            .background(Color(0xFF161A24))
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center,
    ) {
        val logoUrl = channel?.logoUrl
        if (!logoUrl.isNullOrEmpty()) {
            CachedChannelLogo(
                logoUrl = logoUrl,
                channelName = channel.name,
                decodeDp = width,
                fallbackFontSizeSp = if (isTv) 16f else 12f,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isTv) 6.dp else 4.dp),
            )
        } else {
            Icon(
                painter = painterResource(id = R.drawable.ic_live_tv),
                contentDescription = null,
                modifier = Modifier.size(if (isTv) 24.dp else 18.dp),
                tint = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeaderInfoColumn(
    channel: Channel?,
    channelNumber: Int,
    currentProgram: EpgProgram?,
    nextProgram: EpgProgram?,
    streamDetails: StreamDetails?,
    isTv: Boolean,
    phonePortrait: Boolean,
    modifier: Modifier = Modifier,
) {
    val metaFontSize = when {
        isTv -> 13.sp
        phonePortrait -> 11.5.sp
        else -> 11.sp
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (isTv) 4.dp else 3.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (channelNumber > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(EmirFocusBlue)
                        .padding(horizontal = if (isTv) 7.dp else 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = channelNumber.toString(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isTv) 12.sp else 10.5.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Text(
                text = currentProgram?.title ?: (channel?.name ?: stringResource(R.string.osd_live_broadcast)),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = when {
                    isTv -> 18.5.sp
                    phonePortrait -> 15.sp
                    else -> 14.5.sp
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .testTag("detailed_header_title")
                    .weight(1f, fill = false),
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (currentProgram != null) {
                if (!channel?.name.isNullOrBlank() && currentProgram.title != channel?.name) {
                    Text(
                        text = channel!!.name,
                        color = EmirCyan,
                        fontSize = metaFontSize,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                Text(
                    text = currentProgram.timeRangeFormatted,
                    color = EmirTextSecondary,
                    fontSize = metaFontSize,
                    maxLines = 1,
                )
                if (currentProgram.endTime > System.currentTimeMillis()) {
                    val remainingMins = ((currentProgram.endTime - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
                    Text(
                        text = stringResource(R.string.osd_minutes_remaining_bullet, remainingMins),
                        color = EmirTextSecondary,
                        fontSize = metaFontSize,
                        maxLines = 1,
                    )
                }
                if (nextProgram != null) {
                    Text(
                        text = stringResource(R.string.osd_next_program, nextProgram.title),
                        color = Color(0xFF90A4AE),
                        fontSize = metaFontSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = channel?.category ?: stringResource(R.string.osd_category_general),
                    color = EmirTextSecondary,
                    fontSize = metaFontSize,
                    maxLines = 1,
                )
            }

            val qualityBadge = streamDetails?.videoQualityBadge?.ifBlank { null }
                ?: streamDetails?.resolutionLabel?.ifBlank { null }
            if (qualityBadge != null) {
                DetailedInfoBadge(text = qualityBadge, isTv = isTv, isAccent = true)
            }

            val audioLabel = when {
                streamDetails == null || streamDetails.audioChannelCount <= 0 -> null
                streamDetails.audioChannelCount >= 8 -> "7.1"
                streamDetails.audioChannelCount >= 6 -> "5.1"
                streamDetails.audioChannelCount == 2 -> "STEREO"
                streamDetails.audioChannelCount == 1 -> "MONO"
                else -> "${streamDetails.audioChannelCount}ch"
            }
            if (audioLabel != null) {
                DetailedInfoBadge(text = audioLabel, isTv = isTv, isAccent = false)
            }
        }
    }
}

@Composable
private fun DetailedLiveProgressOrDivider(
    currentProgram: EpgProgram?,
    isTv: Boolean,
    phonePortrait: Boolean,
) {
    if (currentProgram == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = if (isTv) 8.dp else if (phonePortrait) 7.dp else 5.dp)
                .height(0.5.dp)
                .background(Color.White.copy(alpha = 0.08f))
        )
        return
    }

    BoxWithConstraints(
        modifier = Modifier
            .testTag("detailed_epg_progress")
            .fillMaxWidth()
            .padding(vertical = if (isTv) 9.dp else 5.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val fraction = currentProgram.progress()
        val totalWidth = maxWidth

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(Color.White.copy(alpha = 0.22f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction = fraction)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF2979FF), EmirCyan)
                        )
                    )
            )
        }

        if (fraction > 0f) {
            val dotSize = if (isTv) 9.dp else 7.dp
            val dotOffset = (totalWidth * fraction - (dotSize / 2)).coerceIn(0.dp, (totalWidth - dotSize).coerceAtLeast(0.dp))
            Box(
                modifier = Modifier
                    .offset(x = dotOffset)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, EmirCyan, CircleShape)
            )
        }
    }
}

/**
 * Yatay kanal kartı (Sol aktif çizgisi, logo, kanal adı ve varsa gerçek yayın ilerlemesi)
 */
@Composable
private fun DetailedChannelCard(
    channel: Channel,
    isCurrent: Boolean,
    isTv: Boolean,
    phonePortrait: Boolean,
    progress: Float?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val width = when {
        isTv -> 104.dp
        phonePortrait -> 86.dp
        else -> 82.dp
    }
    val height = when {
        isTv -> 74.dp
        phonePortrait -> 64.dp
        else -> 54.dp
    }
    val corner = if (isTv) 10.dp else 8.dp
    val backgroundColor = when {
        isFocused -> EmirCardSurfaceFocused
        isCurrent -> EmirCardSurface
        else -> Color(0xFF10141D)
    }
    val borderColor = when {
        isFocused -> EmirFocusBorder
        isCurrent -> EmirCyan.copy(alpha = 0.6f)
        else -> Color.White.copy(alpha = 0.10f)
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(corner))
            .background(backgroundColor)
            .border(BorderStroke(if (isFocused) 2.dp else 1.dp, borderColor), RoundedCornerShape(corner))
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .focusable()
            .onDpadClick {
                onFocused?.invoke()
                onClick()
            }
            .clickable {
                onFocused?.invoke()
                onClick()
            }
    ) {
        if (isCurrent) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 3.dp)
                    .width(3.dp)
                    .height(height * 0.45f)
                    .clip(RoundedCornerShape(2.dp))
                    .background(EmirCyan)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (!channel.logoUrl.isNullOrEmpty()) {
                CachedChannelLogo(
                    logoUrl = channel.logoUrl,
                    channelName = channel.name,
                    decodeDp = width * 0.65f,
                    fallbackFontSizeSp = if (isTv) 13f else 11f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(2.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = channel.name.take(3).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isTv) 13.sp else 11.sp,
                    )
                }
            }

            Text(
                text = channel.name,
                color = if (isCurrent || isFocused) Color.White else Color.White.copy(alpha = 0.88f),
                fontSize = when {
                    isTv -> 10.5.sp
                    phonePortrait -> 10.sp
                    else -> 9.5.sp
                },
                fontWeight = if (isCurrent || isFocused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )

            if (progress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.coerceIn(0.04f, 1f))
                            .background(EmirCyan)
                    )
                }
            }
        }
    }
}

@Composable
private fun CachedChannelLogo(
    logoUrl: String,
    channelName: String,
    decodeDp: Dp,
    fallbackFontSizeSp: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val decodeSizePx = with(LocalDensity.current) { decodeDp.roundToPx().coerceAtLeast(32) }
    val request = remember(logoUrl, decodeSizePx) {
        channelLogoRequest(context, logoUrl, decodeSizePx)
    }
    var loaded by remember(logoUrl) { mutableStateOf(false) }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (!loaded) {
            Text(
                text = channelName.take(3).uppercase(),
                color = Color.White.copy(alpha = 0.85f),
                fontWeight = FontWeight.Bold,
                fontSize = fallbackFontSizeSp.sp,
                maxLines = 1,
            )
        }
        AsyncImage(
            model = request,
            imageLoader = ChannelLogoImageLoader.get(context),
            contentDescription = channelName,
            contentScale = ContentScale.Fit,
            onLoading = { loaded = false },
            onSuccess = { loaded = true },
            onError = { loaded = false },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Uygulama geneliyle uyumlu medya/kalite rozeti.
 */
@Composable
private fun DetailedInfoBadge(
    text: String,
    isTv: Boolean,
    isAccent: Boolean,
) {
    val shape = RoundedCornerShape(4.dp)
    val bgColor = if (isAccent) EmirCyan.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.10f)
    val borderColor = if (isAccent) EmirCyan.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.22f)
    val textColor = if (isAccent) EmirCyan else Color.White.copy(alpha = 0.88f)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bgColor)
            .border(0.7.dp, borderColor, shape)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = if (isTv) 11.sp else 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}
