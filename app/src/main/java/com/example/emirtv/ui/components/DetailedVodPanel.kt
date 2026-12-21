package com.example.emirtv.ui.components

import android.view.KeyEvent
import com.example.emirtv.ui.theme.EmirFocusBorder
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.emirtv.R
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.model.Channel
import com.example.emirtv.model.StreamDetails
import com.example.emirtv.util.TimeUtils
import com.example.emirtv.util.onDpadClick
import com.example.emirtv.util.requestInitialFocus

private val FocusCyan = Color(0xFF00E5FF)
private val FocusBlue = Color(0xFF0072FF)
private val MutedText = Color(0xFF9EB0C4)

/**
 * Modern bilgi ekranının film/dizi düzeni:
 * ince başlık + rozetler, zaman çubuğu, tek merkez ekseninde oynatma ve ayar tuşları.
 * Telefon dikeyde oynatma ve ayar tuşları iki ferah satıra bölünür.
 */
@Composable
internal fun DetailedVodPanel(
    channel: Channel?,
    isTv: Boolean,
    phonePortrait: Boolean = false,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    accumulatedDeltaMs: Long,
    aspectRatioMode: AspectRatioMode,
    streamDetails: StreamDetails?,
    hasSourceOptions: Boolean = false,
    hasSubtitleOptions: Boolean = false,
    isSubtitleActive: Boolean = false,
    hasMultipleAudioTracks: Boolean = false,
    episodesFocusRequester: FocusRequester,
    onOpenMenuClick: () -> Unit,
    onToggleAspectRatio: (() -> Unit)?,
    onOpenQualityClick: (() -> Unit)?,
    onOpenSourcesClick: (() -> Unit)?,
    onOpenSubtitlesClick: (() -> Unit)? = null,
    onOpenAudioClick: (() -> Unit)? = null,
    onOpenEpisodesClick: (() -> Unit)?,
    onSeekBy: ((Long) -> Unit)?,
    onSeekTo: ((Long) -> Unit)?,
    onTogglePlayPause: (() -> Unit)?,
    onPlayNextEpisode: (() -> Unit)?,
    onDismissOsd: (() -> Unit)? = null,
    onInteraction: (() -> Unit)?,
) {
    val playFocusRequester = remember { FocusRequester() }
    val seekBarFocusRequester = remember { FocusRequester() }
    // Bilgi ekranı bir sarma ile açıldıysa Sol/Sağ sarmaya devam etsin diye odak çubukta başlar.
    val startOnSeekBar = remember { isTv && accumulatedDeltaMs != 0L && durationMs > 0L }
    val upToSeekBar = if (isTv) {
        Modifier
            .focusProperties {
                if (durationMs > 0L) up = seekBarFocusRequester
                down = FocusRequester.Cancel
            }
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && onDismissOsd != null) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        onDismissOsd()
                    }
                    true
                } else {
                    false
                }
            }
    } else {
        Modifier
    }

    val primarySize = when {
        isTv -> 44.dp
        phonePortrait -> 44.dp
        else -> 38.dp
    }
    val sidePlaySize = when {
        isTv -> 36.dp
        phonePortrait -> 36.dp
        else -> 32.dp
    }
    val smallSize = when {
        isTv -> 34.dp
        phonePortrait -> 34.dp
        else -> 30.dp
    }

    val playbackControls: @Composable () -> Unit = {
        val rewindLabel = if (accumulatedDeltaMs < 0) {
            stringResource(R.string.osd_seek_rewind_delta, (-accumulatedDeltaMs / 1000L).toInt())
        } else {
            stringResource(R.string.osd_seek_rewind_10s)
        }
        val forwardLabel = if (accumulatedDeltaMs > 0) {
            stringResource(R.string.osd_seek_forward_delta, (accumulatedDeltaMs / 1000L).toInt())
        } else {
            stringResource(R.string.osd_seek_forward_10s)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (phonePortrait) 16.dp else if (isTv) 12.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VodControlButton(
                label = rewindLabel,
                painter = painterResource(R.drawable.ic_fast_rewind),
                size = sidePlaySize,
                rowHeight = primarySize,
                isTv = isTv,
                isActive = accumulatedDeltaMs < 0,
                onClick = { onInteraction?.invoke(); onSeekBy?.invoke(-10_000L) },
                onFocused = onInteraction,
                modifier = upToSeekBar
                    .then(if (isTv) Modifier.focusProperties { left = FocusRequester.Cancel } else Modifier)
                    .testTag("vod_btn_rewind"),
            )
            VodControlButton(
                label = if (isPlaying) stringResource(R.string.osd_pause) else stringResource(R.string.osd_play),
                painter = painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                size = primarySize,
                rowHeight = primarySize,
                isTv = isTv,
                isPrimary = true,
                onClick = { onInteraction?.invoke(); onTogglePlayPause?.invoke() },
                onFocused = onInteraction,
                modifier = upToSeekBar
                    .focusRequester(playFocusRequester)
                    .then(if (isTv && !startOnSeekBar) Modifier.requestInitialFocus(playFocusRequester) else Modifier)
                    .testTag("vod_btn_play_pause"),
            )
            VodControlButton(
                label = forwardLabel,
                painter = painterResource(R.drawable.ic_fast_forward),
                size = sidePlaySize,
                rowHeight = primarySize,
                isTv = isTv,
                isActive = accumulatedDeltaMs > 0,
                onClick = { onInteraction?.invoke(); onSeekBy?.invoke(10_000L) },
                onFocused = onInteraction,
                modifier = upToSeekBar.testTag("vod_btn_forward"),
            )
            if (onPlayNextEpisode != null) {
                VodControlButton(
                    label = stringResource(R.string.osd_next_episode),
                    painter = painterResource(R.drawable.ic_skip_next),
                    size = sidePlaySize,
                    rowHeight = primarySize,
                    isTv = isTv,
                    onClick = { onInteraction?.invoke(); onPlayNextEpisode() },
                    onFocused = onInteraction,
                    modifier = upToSeekBar.testTag("vod_btn_next_episode"),
                )
            }
        }
    }

    val utilityControls: @Composable (Modifier) -> Unit = { rowModifier ->
        val sourceCount = channel?.sources?.size ?: 0
        val utilityRowHeight = if (phonePortrait) smallSize else primarySize
        Row(
            modifier = rowModifier,
            horizontalArrangement = if (phonePortrait) {
                Arrangement.SpaceEvenly
            } else {
                Arrangement.spacedBy(if (isTv) 10.dp else 8.dp)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VodControlButton(
                label = stringResource(R.string.osd_menu),
                painter = rememberVectorPainter(Icons.Default.Menu),
                size = smallSize,
                rowHeight = utilityRowHeight,
                isTv = isTv,
                isSquare = true,
                alwaysShowLabel = true,
                onClick = { onInteraction?.invoke(); onOpenMenuClick() },
                onFocused = onInteraction,
                modifier = upToSeekBar.testTag("vod_btn_menu"),
            )
            if (onToggleAspectRatio != null) {
                VodControlButton(
                    label = aspectRatioMode.shortName,
                    painter = painterResource(R.drawable.ic_aspect_ratio),
                    size = smallSize,
                    rowHeight = utilityRowHeight,
                    isTv = isTv,
                    isSquare = true,
                    alwaysShowLabel = true,
                    onClick = { onInteraction?.invoke(); onToggleAspectRatio() },
                    onFocused = onInteraction,
                    modifier = upToSeekBar.testTag("vod_btn_aspect"),
                )
            }
            val showSourcesButton = onOpenSourcesClick != null && (hasSourceOptions || sourceCount > 0)
            if (showSourcesButton) {
                VodControlButton(
                    label = if (sourceCount > 0) {
                        stringResource(R.string.osd_sources_count, sourceCount)
                    } else {
                        stringResource(R.string.osd_sources)
                    },
                    painter = painterResource(R.drawable.ic_globe),
                    size = smallSize,
                    rowHeight = utilityRowHeight,
                    isTv = isTv,
                    isSquare = true,
                    alwaysShowLabel = true,
                    onClick = { onInteraction?.invoke(); onOpenSourcesClick() },
                    onFocused = onInteraction,
                    modifier = upToSeekBar.testTag("vod_btn_sources"),
                )
            }
            if (onOpenQualityClick != null) {
                VodControlButton(
                    label = streamDetails?.resolutionLabel?.takeIf { it.isNotBlank() } ?: stringResource(R.string.osd_quality),
                    painter = rememberVectorPainter(Icons.Default.Settings),
                    size = smallSize,
                    rowHeight = utilityRowHeight,
                    isTv = isTv,
                    isSquare = true,
                    alwaysShowLabel = true,
                    onClick = { onInteraction?.invoke(); onOpenQualityClick() },
                    onFocused = onInteraction,
                    modifier = upToSeekBar.testTag("vod_btn_quality"),
                )
            }
            if (hasSubtitleOptions && onOpenSubtitlesClick != null) {
                VodControlButton(
                    label = stringResource(R.string.osd_subtitles),
                    painter = painterResource(R.drawable.ic_subtitles),
                    size = smallSize,
                    rowHeight = utilityRowHeight,
                    isTv = isTv,
                    isSquare = true,
                    isActive = isSubtitleActive,
                    alwaysShowLabel = true,
                    onClick = { onInteraction?.invoke(); onOpenSubtitlesClick() },
                    onFocused = onInteraction,
                    modifier = upToSeekBar.testTag("vod_btn_subtitles"),
                )
            } else if (hasMultipleAudioTracks && onOpenAudioClick != null) {
                VodControlButton(
                    label = stringResource(R.string.osd_audio),
                    painter = painterResource(R.drawable.ic_volume_up),
                    size = smallSize,
                    rowHeight = utilityRowHeight,
                    isTv = isTv,
                    isSquare = true,
                    alwaysShowLabel = true,
                    onClick = { onInteraction?.invoke(); onOpenAudioClick() },
                    onFocused = onInteraction,
                    modifier = upToSeekBar.testTag("vod_btn_audio"),
                )
            }
            if (channel?.category == "Diziler" && onOpenEpisodesClick != null) {
                VodControlButton(
                    label = stringResource(R.string.osd_episodes),
                    painter = painterResource(R.drawable.ic_video_library),
                    size = smallSize,
                    rowHeight = utilityRowHeight,
                    isTv = isTv,
                    isSquare = true,
                    alwaysShowLabel = true,
                    onClick = { onInteraction?.invoke(); onOpenEpisodesClick() },
                    onFocused = onInteraction,
                    modifier = upToSeekBar.focusRequester(episodesFocusRequester).testTag("vod_btn_episodes"),
                )
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth().testTag("vod_panel_root")) {
        VodHeader(channel, isTv, phonePortrait, currentPositionMs, durationMs, streamDetails)
        // TV'de çubuk seçilince üstünde süre balonu çıkar; gereksiz boşluk bırakmadan güvenli alan ayrılır.
        Spacer(Modifier.height(if (isTv) 14.dp else if (phonePortrait) 6.dp else 4.dp))

        if (isTv) {
            TvSeekBar(
                positionMs = currentPositionMs,
                durationMs = durationMs,
                onSeekBy = { delta -> onInteraction?.invoke(); onSeekBy?.invoke(delta) },
                onFocused = onInteraction,
                onCenterClick = onTogglePlayPause?.let { toggle -> { onInteraction?.invoke(); toggle() } },
                modifier = Modifier
                    .focusRequester(seekBarFocusRequester)
                    .focusProperties { down = playFocusRequester }
                    .then(if (startOnSeekBar) Modifier.requestInitialFocus(seekBarFocusRequester) else Modifier),
            )
        } else {
            VodProgressBar(
                currentPositionMs = currentPositionMs,
                durationMs = durationMs,
                isTv = false,
                onSeekTo = { onInteraction?.invoke(); onSeekTo?.invoke(it) },
            )
        }

        Spacer(Modifier.height(if (isTv) 4.dp else if (phonePortrait) 4.dp else 2.dp))

        if (phonePortrait) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                playbackControls()
                utilityControls(Modifier.fillMaxWidth())
            }
        } else if (!isTv) {
            // Telefon yatayda süre zaten VodProgressBar'da; sol tarafa boş eşit ağırlık
            // vermeyerek dizi modundaki 5 sağ tuşun kırpılmasını önlüyoruz.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                playbackControls()
                utilityControls(Modifier)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (durationMs > 0L) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = TimeUtils.formatDuration(currentPositionMs.coerceIn(0L, durationMs)),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                            )
                            Text(
                                text = " / ${TimeUtils.formatDuration(durationMs)}",
                                color = MutedText,
                                fontSize = 13.5.sp,
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.osd_connecting),
                            color = MutedText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                playbackControls()

                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    utilityControls(Modifier)
                }
            }
        }
    }
}

@Composable
private fun VodHeader(
    channel: Channel?,
    isTv: Boolean,
    phonePortrait: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    streamDetails: StreamDetails?,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        val posterWidth = when {
            isTv -> 32.dp
            phonePortrait -> 28.dp
            else -> 26.dp
        }
        val posterHeight = when {
            isTv -> 46.dp
            phonePortrait -> 40.dp
            else -> 38.dp
        }
        Box(
            modifier = Modifier
                .size(width = posterWidth, height = posterHeight)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF161A24))
                .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (!channel?.logoUrl.isNullOrEmpty()) {
                AsyncImage(
                    model = channel?.logoUrl,
                    contentDescription = channel?.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_video_library),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(if (isTv) 18.dp else 15.dp),
                )
            }
        }

        Spacer(Modifier.width(if (isTv) 12.dp else 8.dp))

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = channel?.name ?: stringResource(R.string.osd_playing_video),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = when {
                    isTv -> 17.sp
                    phonePortrait -> 14.5.sp
                    else -> 13.5.sp
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val kind = when (channel?.category) {
                "Filmler" -> stringResource(R.string.osd_kind_movie)
                "Diziler" -> stringResource(R.string.osd_kind_series)
                null -> stringResource(R.string.osd_kind_video)
                else -> channel.category
            }
            val remaining = when {
                durationMs > currentPositionMs -> {
                    val mins = ((durationMs - currentPositionMs) / 60_000L).coerceAtLeast(1L)
                    val formatted = if (mins >= 60L) {
                        stringResource(R.string.osd_remaining_hours_minutes, mins / 60, mins % 60)
                    } else {
                        stringResource(R.string.osd_remaining_minutes, mins)
                    }
                    "  ·  " + stringResource(R.string.osd_time_left, formatted)
                }
                durationMs <= 0L -> "  ·  " + stringResource(R.string.osd_loading)
                else -> ""
            }
            Text(
                text = kind + remaining,
                color = MutedText,
                fontSize = if (isTv) 12.sp else 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val badges = buildList {
            streamDetails?.resolutionLabel?.takeIf { it.isNotBlank() }?.let { add(it) }
            if (!phonePortrait) {
                streamDetails?.fpsLabel?.takeIf { it.isNotBlank() }?.let { add(it.replace("fps", " FPS")) }
            }
            val audio = when {
                streamDetails == null -> null
                streamDetails.audioChannelCount >= 8 -> "7.1"
                streamDetails.audioChannelCount >= 6 -> "5.1"
                streamDetails.audioChannelCount in 1..2 -> "STEREO"
                else -> null
            }
            audio?.let { add(it) }
        }
        if (badges.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(if (isTv) 6.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                badges.forEach { VodBadge(it, isTv) }
            }
        }
    }
}

@Composable
private fun VodBadge(text: String, isTv: Boolean) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.9f),
        fontSize = if (isTv) 11.sp else 9.5.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(if (isTv) 5.dp else 4.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = if (isTv) 7.dp else 5.dp, vertical = if (isTv) 2.dp else 1.5.dp),
    )
}

/**
 * Yuvarlak (oynatma) veya köşeli (ayar) tuş.
 * İkon kutuları aynı dikey merkez ekseninde hizalanır; yardımcı tuşların etiketi
 * TV ve telefonda her zaman okunaklı kalır, odakta parlak turkuaza döner.
 */
@Composable
private fun VodControlButton(
    label: String,
    painter: Painter,
    size: Dp,
    rowHeight: Dp,
    isTv: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    isSquare: Boolean = false,
    isActive: Boolean = false,
    alwaysShowLabel: Boolean = false,
    onFocused: (() -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = if (isSquare) RoundedCornerShape(9.dp) else CircleShape
    val background = when {
        isPrimary -> Color.White
        isFocused -> FocusBlue
        isActive -> FocusBlue.copy(alpha = 0.55f)
        isSquare -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val iconTint = when {
        isPrimary -> Color(0xFF0D1520)
        isActive && !isFocused -> FocusCyan
        else -> Color.White
    }
    val showLabel = alwaysShowLabel || isFocused || isActive
    val labelColor = if (isFocused || isActive) FocusCyan else MutedText

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .then(if (!isTv) Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp) else Modifier)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .onDpadClick(onClick)
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.height(rowHeight),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(background)
                    .then(
                        if (isFocused) Modifier.border(if (isSquare) 2.dp else 2.5.dp, EmirFocusBorder, shape)
                        else Modifier
                    ),
            ) {
                Icon(
                    painter = painter,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(size * 0.52f),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = labelColor,
            fontWeight = if (isFocused || isActive) FontWeight.Bold else FontWeight.Medium,
            fontSize = if (isTv) 10.5.sp else 9.5.sp,
            lineHeight = if (isTv) 13.sp else 11.5.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .then(if (alwaysShowLabel) Modifier else Modifier.wrapContentWidth(unbounded = true))
                .alpha(if (showLabel) 1f else 0f),
        )
    }
}

/** Bilgi ekranı açıkken "Sonraki Bölüm" kartının alttan boşluğu. */
fun vodOsdClearance(isTv: Boolean, isVod: Boolean, style: com.example.emirtv.model.InfoBarStyle): Dp = when {
    isTv && isVod && style == com.example.emirtv.model.InfoBarStyle.MODERN -> 156.dp
    isTv -> 110.dp
    else -> 100.dp
}
