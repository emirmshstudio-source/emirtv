package com.example.emirtv.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.emirtv.R
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface as TvSurface
import coil.compose.AsyncImage
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.model.Channel
import com.example.emirtv.model.Episode
import com.example.emirtv.model.EpgProgram
import com.example.emirtv.model.StreamDetails
import com.example.emirtv.ui.theme.EmirCardSurfaceFocused
import com.example.emirtv.ui.theme.EmirCyan
import com.example.emirtv.ui.theme.EmirFocusBlue
import com.example.emirtv.ui.theme.EmirFocusBorder
import com.example.emirtv.ui.theme.EmirSurfaceDark
import com.example.emirtv.ui.theme.EmirTextSecondary
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import com.example.emirtv.util.requestInitialFocus
import com.example.emirtv.util.onDpadClick
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Sade ve Kompakt Kanal Bilgi Çubuğu.
 * - Ekranın en altına sıfır oturur, şık ve sinematik koyu zeminlidir.
 * - Canlı TV'de kanal logolu ve sade, VOD'da postersiz ve ferah başlık düzenine sahiptir.
 * - 2. satırda VOD için Play/Pause butonu ve ferah bir ilerleme çubuğu sunar.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CompactInfoBar(
    channel: Channel?,
    channelNumber: Int,
    isTv: Boolean,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onOpenMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
    isVod: Boolean = false,
    isPlaying: Boolean = true,
    currentPositionMs: Long = 0L,
    durationMs: Long = 0L,
    accumulatedDeltaMs: Long = 0L,
    currentProgram: EpgProgram? = null,
    nextProgram: EpgProgram? = null,
    aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    streamDetails: StreamDetails? = null,
    onToggleAspectRatio: (() -> Unit)? = null,
    onOpenQualityClick: (() -> Unit)? = null,
    onOpenSourcesClick: (() -> Unit)? = null,
    hasSourceOptions: Boolean = (channel?.sources?.isNotEmpty() == true),
    hasSubtitleOptions: Boolean = false,
    isSubtitleActive: Boolean = false,
    hasMultipleAudioTracks: Boolean = false,
    onOpenSubtitlesClick: (() -> Unit)? = null,
    onOpenAudioClick: (() -> Unit)? = null,
    onOpenMoviesClick: (() -> Unit)? = null,
    onOpenSeriesCatalogClick: (() -> Unit)? = null,
    onOpenEpisodesClick: (() -> Unit)? = null,
    nextEpisode: Episode? = null,
    onPlayNextEpisode: (() -> Unit)? = null,
    onSeekTo: ((Long) -> Unit)? = null,
    onSeekBy: ((Long) -> Unit)? = null,
    onTogglePlayPause: (() -> Unit)? = null,
    onDismissOsd: (() -> Unit)? = null,
    onInteraction: (() -> Unit)? = null,
    episodesDialogVisible: Boolean = false,
) {
    val firstButtonFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val seekBarFocusRequester = remember { FocusRequester() }
    val firstVodTopControlFocusRequester = remember { FocusRequester() }
    val startVodOnSeekBar = remember { isTv && isVod && accumulatedDeltaMs != 0L && durationMs > 0L }
    val episodesFocusRequester = rememberEpisodesReturnFocus(episodesDialogVisible,
        isVisible && isTv && channel?.category == "Diziler" && onOpenEpisodesClick != null)

    LaunchedEffect(isVisible, isTv) {
        if (isVisible && isTv) {
            // Güvensiz loop kaldırıldı. Focus atama "requestInitialFocus" ile yapılacak.
        }
    }

    val configuration = LocalConfiguration.current
    val phonePortrait = !isTv && configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
    val isCompactClockVisible = !isVod && (isTv || configuration.screenWidthDp >= 600)
    val currentTimeText = rememberCompactClockText(enabled = isVisible && isCompactClockVisible)

    val barShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
    val barBackground = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0A101A).copy(alpha = 0.84f),
            Color(0xFF060A11).copy(alpha = 0.96f),
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(barShape)
            .background(barBackground)
            .border(BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f)), barShape)
            .testTag("compact_info_bar_root")
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                onInteraction?.invoke()
            }
            .padding(
                horizontal = if (isTv) 24.dp else if (phonePortrait) 12.dp else 16.dp,
                vertical = if (isTv) 12.dp else 10.dp
            )
    ) {
        val isMovie = channel?.category == "Filmler"
        val isSeries = channel?.category == "Diziler"
        val vodTopDownTarget = if (durationMs > 0L) seekBarFocusRequester else playPauseFocusRequester
        val vodTopButtonModifier = if (isTv && isVod) {
            Modifier.focusProperties { down = vodTopDownTarget }
        } else {
            Modifier
        }

        val controls: @Composable () -> Unit = {
            var firstVodTopAssigned = false
            fun nextVodTopModifier(base: Modifier = Modifier, isLast: Boolean = false): Modifier {
                val target = if (isTv && isVod && !firstVodTopAssigned) {
                    firstVodTopAssigned = true
                    Modifier
                        .focusRequester(firstVodTopControlFocusRequester)
                        .focusProperties { left = FocusRequester.Cancel }
                } else {
                    Modifier
                }
                val endLock = if (isTv && isVod && isLast) {
                    Modifier.focusProperties { right = FocusRequester.Cancel }
                } else {
                    Modifier
                }
                return base.then(target).then(endLock).then(vodTopButtonModifier)
            }
            // Sağ: Butonlar (Kaynak, Oran, Kalite, Bölümler ve Menü/Liste)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp),
                modifier = Modifier
                    .testTag("compact_vod_controls_row")
                    .then(if (isTv) Modifier.focusGroup() else if (phonePortrait) Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()) else Modifier)
            ) {
                if (isTv && !isVod) {
                    TvLiveOsdControls(
                        menuFocusRequester = firstButtonFocusRequester,
                        aspectRatioMode = aspectRatioMode,
                        channel = channel,
                        streamDetails = streamDetails,
                        hasSourceOptions = hasSourceOptions,
                        onOpenMenuClick = onOpenMenuClick,
                        onOpenMediaClick = onOpenMoviesClick ?: onOpenSeriesCatalogClick,
                        onToggleAspectRatio = onToggleAspectRatio,
                        onOpenQualityClick = onOpenQualityClick,
                        onOpenSourcesClick = onOpenSourcesClick,
                        onDismissOsd = onDismissOsd,
                        onInteraction = onInteraction,
                    )
                } else {
                    // Kaynak / Sunucu Butonu (Kaynak veya Derin Tara/TR Bul varsa hem VOD hem Mobilde görünür)
                    val sourceCount = channel?.sources?.size ?: 0
                    val showSourcesButton = onOpenSourcesClick != null && (hasSourceOptions || sourceCount > 0)
                    if (showSourcesButton) {
                        val sourcesText = if (sourceCount > 0) {
                            stringResource(R.string.osd_sources_count, sourceCount)
                        } else {
                            stringResource(R.string.osd_sources)
                        }
                        if (isTv) {
                            CompactTvOsdButton(
                                text = sourcesText,
                                iconResId = R.drawable.ic_globe,
                                modifier = nextVodTopModifier(),
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenSourcesClick()
                                },
                                onFocused = onInteraction,
                            )
                        } else {
                            CompactMobileOsdButton(
                                text = sourcesText,
                                iconResId = R.drawable.ic_globe,
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenSourcesClick()
                                },
                            )
                        }
                    }

                    // En-Boy Oranı Butonu
                    if (onToggleAspectRatio != null) {
                        if (isTv) {
                            CompactTvOsdButton(
                                text = aspectRatioMode.shortName,
                                iconResId = R.drawable.ic_aspect_ratio,
                                modifier = nextVodTopModifier(),
                                onClick = {
                                    onInteraction?.invoke()
                                    onToggleAspectRatio()
                                },
                                onFocused = onInteraction,
                            )
                        } else {
                            CompactMobileOsdButton(
                                text = aspectRatioMode.shortName,
                                iconResId = R.drawable.ic_aspect_ratio,
                                onClick = {
                                    onInteraction?.invoke()
                                    onToggleAspectRatio()
                                },
                            )
                        }
                    }

                    // Video Kalitesi Butonu (VOD / Mobil)
                    if (onOpenQualityClick != null) {
                        val qualityLabel = streamDetails?.resolutionLabel?.takeIf { it.isNotBlank() } ?: stringResource(R.string.osd_quality)
                        if (isTv) {
                            CompactTvOsdButton(
                                text = qualityLabel,
                                iconVector = Icons.Default.Settings,
                                modifier = nextVodTopModifier(),
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenQualityClick()
                                },
                                onFocused = onInteraction,
                            )
                        } else {
                            CompactMobileOsdButton(
                                text = qualityLabel,
                                iconVector = Icons.Default.Settings,
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenQualityClick()
                                },
                            )
                        }
                    }

                    // Altyazı / Ses Dili Kısayolu (Yalnızca VOD ve seçenek varsa)
                    if (isVod && hasSubtitleOptions && onOpenSubtitlesClick != null) {
                        val subtitlesLabel = stringResource(R.string.osd_subtitles)
                        if (isTv) {
                            CompactTvOsdButton(
                                text = subtitlesLabel,
                                iconResId = R.drawable.ic_subtitles,
                                modifier = nextVodTopModifier(Modifier.testTag("vod_btn_subtitles")),
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenSubtitlesClick()
                                },
                                onFocused = onInteraction,
                            )
                        } else {
                            CompactMobileOsdButton(
                                text = subtitlesLabel,
                                iconResId = R.drawable.ic_subtitles,
                                modifier = Modifier.testTag("vod_btn_subtitles"),
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenSubtitlesClick()
                                },
                            )
                        }
                    } else if (isVod && hasMultipleAudioTracks && onOpenAudioClick != null) {
                        val audioLabel = stringResource(R.string.osd_audio)
                        if (isTv) {
                            CompactTvOsdButton(
                                text = audioLabel,
                                iconResId = R.drawable.ic_volume_up,
                                modifier = nextVodTopModifier(Modifier.testTag("vod_btn_audio")),
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenAudioClick()
                                },
                                onFocused = onInteraction,
                            )
                        } else {
                            CompactMobileOsdButton(
                                text = audioLabel,
                                iconResId = R.drawable.ic_volume_up,
                                modifier = Modifier.testTag("vod_btn_audio"),
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenAudioClick()
                                },
                            )
                        }
                    }

                    // Bölümler Butonu (Sadece Dizi Oynatılırken)
                    if (isSeries && onOpenEpisodesClick != null) {
                        val episodesLabel = stringResource(R.string.osd_episodes)
                        if (isTv) {
                            CompactTvOsdButton(
                                text = episodesLabel,
                                iconResId = R.drawable.ic_video_library,
                                focusRequester = episodesFocusRequester,
                                modifier = nextVodTopModifier(),
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenEpisodesClick()
                                },
                                onFocused = onInteraction,
                            )
                        } else {
                            CompactMobileOsdButton(
                                text = episodesLabel,
                                iconResId = R.drawable.ic_video_library,
                                onClick = {
                                    onInteraction?.invoke()
                                    onOpenEpisodesClick()
                                },
                            )
                        }
                    }

                    // Menü / Liste Butonu
                    if (isTv) {
                        CompactTvOsdButton(
                            text = stringResource(R.string.osd_menu),
                            iconVector = Icons.Default.Menu,
                            focusRequester = firstButtonFocusRequester,
                            requestInitialFocus = !isVod,
                            modifier = nextVodTopModifier(isLast = true),
                            onClick = {
                                onInteraction?.invoke()
                                onOpenMenuClick()
                            },
                            onFocused = onInteraction,
                        )
                    } else {
                        CompactMobileOsdButton(
                            text = stringResource(R.string.osd_list),
                            iconVector = Icons.Default.Menu,
                            onClick = {
                                onInteraction?.invoke()
                                onOpenMenuClick()
                            },
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            // Yalnızca Canlı TV'de Kanal Logosu Göster (VOD'da dikey afiş kutuyu bozduğu için gösterilmez)
            if (!isVod && !channel?.logoUrl.isNullOrEmpty()) {
                Box(
                    modifier = Modifier
                        .size(
                            width = if (isTv) 54.dp else 44.dp,
                            height = if (isTv) 38.dp else 32.dp
                        )
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF151E2B))
                        .border(BorderStroke(0.8.dp, Color(0xFF2D3E55)), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = channel.logoUrl,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp)
                    )
                }
                Spacer(modifier = Modifier.width(if (isTv) 12.dp else 10.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp)
            ) {
                // 1. SATIR: Tür/No Rozeti + Başlık + Kalite <-------> Kontroller (Oran, Bölümler, Liste)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Sol: Tür Rozeti + İçerik Başlığı + Çözünürlük
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        // Tek ve Net Rozet: [DİZİ], [FİLM] veya Canlı TV Kanal No
                        if (isSeries) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFFFF9800), Color(0xFFFF6D00))
                                        )
                                    )
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.osd_badge_series),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (isTv) 12.sp else 10.5.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        } else if (isMovie) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF0072FF), Color(0xFF00C6FF))
                                        )
                                    )
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.osd_badge_movie),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (isTv) 12.sp else 10.5.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            val numberText = if (channelNumber > 0) channelNumber.toString() else stringResource(R.string.osd_live_badge)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (channelNumber > 0) EmirFocusBlue else Color(0xFFE53935))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = numberText,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (isTv) 13.sp else 11.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        // Kanal / İçerik Adı
                        Text(
                            text = channel?.name ?: stringResource(R.string.osd_unknown_content),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isTv) 16.sp else 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        // Kalite Rozeti (FHD / HD)
                        val qualityBadge = streamDetails?.videoQualityBadge?.ifBlank { null }
                            ?: streamDetails?.resolutionLabel?.ifBlank { null }
                        if (qualityBadge != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            CompactStreamBadge(
                                text = qualityBadge,
                                textColor = EmirCyan,
                                backgroundColor = Color(0xFF00E5FF).copy(alpha = 0.14f),
                                borderColor = Color(0xFF00E5FF).copy(alpha = 0.28f),
                                fontSizeSp = if (isTv) 11f else 9.5f,
                            )
                        }

                        // 5.1 Ses Rozeti
                        if (streamDetails != null && streamDetails.audioChannelCount >= 6) {
                            Spacer(modifier = Modifier.width(6.dp))
                            CompactStreamBadge(
                                text = if (streamDetails.audioChannelCount == 6) "5.1" else "7.1",
                                textColor = Color.White.copy(alpha = 0.9f),
                                backgroundColor = Color.White.copy(alpha = 0.12f),
                                fontSizeSp = if (isTv) 11f else 9.5f,
                            )
                        }
                    }

                    if (isVod && !phonePortrait) {
                        Spacer(modifier = Modifier.width(10.dp))
                        controls()
                    }
                }

                // 2. SATIR: Program Akışı (Canlı TV) veya Play/Pause + İlerleme Çubuğu (VOD)
                if (isVod) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isTv) Modifier.focusGroup() else Modifier)
                    ) {
                        // Play / Pause Butonu (TV VOD'da varsayılan ilk odak noktası)
                        if (isTv) {
                            var isPlayFocused by remember { mutableStateOf(false) }
                            TvSurface(
                                onClick = {
                                    onInteraction?.invoke()
                                    onTogglePlayPause?.invoke()
                                },
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = Color.White.copy(alpha = 0.15f),
                                    focusedContainerColor = Color(0xFF0072FF)
                                ),
                                shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                                modifier = Modifier
                                    .focusRequester(playPauseFocusRequester)
                                    .then(
                                        if (!startVodOnSeekBar) Modifier.requestInitialFocus(playPauseFocusRequester)
                                        else Modifier
                                    )
                                    .focusProperties {
                                        up = firstVodTopControlFocusRequester
                                        down = FocusRequester.Cancel
                                        left = FocusRequester.Cancel
                                        right = if (durationMs > 0L) seekBarFocusRequester else firstVodTopControlFocusRequester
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
                                    .onFocusChanged {
                                        isPlayFocused = it.isFocused
                                        if (it.isFocused) onInteraction?.invoke()
                                    }
                                    .onDpadClick {
                                        onTogglePlayPause?.invoke()
                                        onInteraction?.invoke()
                                    }
                                    .border(
                                        BorderStroke(
                                            width = if (isPlayFocused) 2.dp else 1.dp,
                                            color = if (isPlayFocused) EmirFocusBorder else Color.White.copy(alpha = 0.25f)
                                        ),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .testTag("compact_vod_play_pause")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (isPlaying) stringResource(R.string.osd_pause) else stringResource(R.string.osd_play),
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF00E5FF).copy(alpha = 0.18f))
                                    .clickable {
                                        onInteraction?.invoke()
                                        onTogglePlayPause?.invoke()
                                    }
                                    .testTag("compact_vod_play_pause"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                                    contentDescription = if (isPlaying) stringResource(R.string.osd_pause) else stringResource(R.string.osd_play),
                                    tint = EmirCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        // Tam Kayan İlerleme Çubuğu (Slider)
                        VodProgressBar(
                            currentPositionMs = currentPositionMs,
                            durationMs = durationMs,
                            isTv = isTv,
                            onSeekTo = {
                                onInteraction?.invoke()
                                onSeekTo?.invoke(it)
                            },
                            onSeekBy = onSeekBy?.let { seek -> { delta: Long -> onInteraction?.invoke(); seek(delta) } },
                            onSeekFocused = onInteraction,
                            onTogglePlayPause = onTogglePlayPause?.let { toggle -> { onInteraction?.invoke(); toggle() } },
                            showTvTimeBubble = false,
                            seekBarModifier = if (isTv) {
                                Modifier
                                    .focusRequester(seekBarFocusRequester)
                                    .then(
                                        if (startVodOnSeekBar) Modifier.requestInitialFocus(seekBarFocusRequester)
                                        else Modifier
                                    )
                                    .focusProperties {
                                        up = firstVodTopControlFocusRequester
                                        down = playPauseFocusRequester
                                    }
                            } else Modifier,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (phonePortrait) {
                        controls()
                    }
                } else {
                    if (currentProgram != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = currentProgram.title,
                                color = EmirCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isTv) 14.sp else 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )

                            Spacer(modifier = Modifier.width(10.dp))

                            Text(
                                text = currentProgram.timeRangeFormatted,
                                color = EmirTextSecondary,
                                fontSize = if (isTv) 12.sp else 10.5.sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                modifier = Modifier
                                    .width(if (isTv) 90.dp else 55.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.2f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(fraction = currentProgram.progress())
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(EmirCyan, EmirFocusBlue)
                                            )
                                        )
                                )
                            }

                            if (nextProgram != null) {
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.osd_next_program, nextProgram.title),
                                    color = Color(0xFF90A4AE),
                                    fontSize = if (isTv) 12.sp else 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        // EPG Yokken: Yalnızca sade kategori etiketi
                        CompactStreamBadge(
                            text = channel?.category ?: stringResource(R.string.osd_category_general),
                            textColor = Color(0xFFDCE6F2),
                            backgroundColor = Color.White.copy(alpha = 0.11f),
                            fontSizeSp = if (isTv) 11.5f else 10.5f,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            if (!isVod) {
                Spacer(modifier = Modifier.width(10.dp))
                if (isCompactClockVisible && currentTimeText.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = currentTimeText,
                        color = Color(0xFFB8C8DA),
                        fontSize = if (isTv) 13.5.sp else 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("compact_info_clock"),
                    )
                    if (isTv) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(22.dp)
                                .background(Color.White.copy(alpha = 0.14f))
                        )
                    }
                }
                Spacer(modifier = Modifier.width(if (isTv) 12.dp else 10.dp))
                controls()
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvLiveOsdControls(
    menuFocusRequester: FocusRequester,
    aspectRatioMode: AspectRatioMode,
    channel: Channel? = null,
    streamDetails: StreamDetails? = null,
    hasSourceOptions: Boolean = (channel?.sources?.isNotEmpty() == true),
    onOpenMenuClick: () -> Unit,
    onOpenMediaClick: (() -> Unit)?,
    onToggleAspectRatio: (() -> Unit)?,
    onOpenQualityClick: (() -> Unit)? = null,
    onOpenSourcesClick: (() -> Unit)? = null,
    onDismissOsd: (() -> Unit)?,
    onInteraction: (() -> Unit)?,
) {
    var areCatalogShortcutsVisible by remember { mutableStateOf(false) }
    val mediaFocusRequester = remember { FocusRequester() }
    val aspectFocusRequester = remember { FocusRequester() }
    val qualityFocusRequester = remember { FocusRequester() }
    val sourcesFocusRequester = remember { FocusRequester() }

    val sourceCount = channel?.sources?.size ?: 0
    val showSourcesButton = onOpenSourcesClick != null && (hasSourceOptions || sourceCount > 0)
    val showQualityButton = onOpenQualityClick != null
    val showAspectButton = onToggleAspectRatio != null
    val showMediaButton = onOpenMediaClick != null

    // Menü'den Sol basılınca ilk odak, Menü'nün hemen yanındaki en sık kullanılan düğmeye geçer:
    // Menü <- Kaynak <- Kalite <- Fit <- Medya
    val initialExpandedShortcut = when {
        showSourcesButton -> "sources"
        showQualityButton -> "quality"
        showAspectButton -> "aspect"
        showMediaButton -> "media"
        else -> null
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(
            visible = areCatalogShortcutsVisible,
            enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showMediaButton) {
                    CompactTvOsdButton(
                        text = stringResource(R.string.osd_media),
                        iconResId = R.drawable.ic_video_library,
                        focusRequester = mediaFocusRequester,
                        requestInitialFocus = initialExpandedShortcut == "media",
                        onClick = {
                            onInteraction?.invoke()
                            onOpenMediaClick?.invoke()
                        },
                        onFocused = onInteraction,
                    )
                }
                if (showAspectButton) {
                    CompactTvOsdButton(
                        text = aspectRatioMode.shortName,
                        iconResId = R.drawable.ic_aspect_ratio,
                        focusRequester = aspectFocusRequester,
                        requestInitialFocus = initialExpandedShortcut == "aspect",
                        onClick = {
                            onInteraction?.invoke()
                            onToggleAspectRatio?.invoke()
                        },
                        onFocused = onInteraction,
                    )
                }
                if (showQualityButton) {
                    CompactTvOsdButton(
                        text = streamDetails?.resolutionLabel?.takeIf { it.isNotBlank() } ?: stringResource(R.string.osd_quality),
                        iconVector = Icons.Default.Settings,
                        focusRequester = qualityFocusRequester,
                        requestInitialFocus = initialExpandedShortcut == "quality",
                        onClick = {
                            onInteraction?.invoke()
                            onOpenQualityClick?.invoke()
                        },
                        onFocused = onInteraction,
                    )
                }
                if (showSourcesButton) {
                    CompactTvOsdButton(
                        text = if (sourceCount > 0) {
                            stringResource(R.string.osd_sources_count, sourceCount)
                        } else {
                            stringResource(R.string.osd_sources)
                        },
                        iconResId = R.drawable.ic_globe,
                        focusRequester = sourcesFocusRequester,
                        requestInitialFocus = initialExpandedShortcut == "sources",
                        onClick = {
                            onInteraction?.invoke()
                            onOpenSourcesClick?.invoke()
                        },
                        onFocused = onInteraction,
                    )
                }
            }
        }

        val hasExpandableShortcuts = initialExpandedShortcut != null

        CompactTvOsdButton(
            text = stringResource(R.string.osd_menu),
            leadingIconVector = if (!areCatalogShortcutsVisible && hasExpandableShortcuts) {
                Icons.AutoMirrored.Filled.KeyboardArrowLeft
            } else null,
            iconVector = Icons.Default.Menu,
            focusRequester = menuFocusRequester,
            requestInitialFocus = true,
            onClick = {
                onInteraction?.invoke()
                onOpenMenuClick()
            },
            onFocused = onInteraction,
            modifier = Modifier.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!areCatalogShortcutsVisible && hasExpandableShortcuts) {
                            areCatalogShortcutsVisible = true
                            onInteraction?.invoke()
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (onDismissOsd != null) {
                            onDismissOsd()
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            },
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactTvOsdButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIconVector: ImageVector? = null,
    iconResId: Int? = null,
    iconVector: ImageVector? = null,
    focusRequester: FocusRequester? = null,
    requestInitialFocus: Boolean = false,
    onFocused: (() -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusModifier = if (focusRequester != null) {
        Modifier
            .focusRequester(focusRequester)
            .then(
                if (requestInitialFocus) {
                    Modifier.requestInitialFocus(focusRequester)
                } else {
                    Modifier
                }
            )
    } else {
        Modifier
    }

    TvSurface(
        onClick = onClick,
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0xFF141C28),
            focusedContainerColor = Color(0xFF1E3F68),
        ),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        modifier = modifier
            .then(focusModifier)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .onDpadClick(onClick)
            .border(
                BorderStroke(
                    width = if (isFocused) 2.dp else 1.dp,
                    color = if (isFocused) EmirFocusBorder else Color.White.copy(alpha = 0.08f),
                ),
                RoundedCornerShape(8.dp),
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
        ) {
            if (leadingIconVector != null) {
                Icon(
                    imageVector = leadingIconVector,
                    contentDescription = null,
                    tint = EmirCyan,
                    modifier = Modifier
                        .size(14.dp)
                        .testTag("compact_menu_shortcut_cue"),
                )
            }
            if (iconResId != null) {
                Icon(
                    painter = painterResource(id = iconResId),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            } else if (iconVector != null) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
            if (text.isNotBlank()) {
                Text(
                    text = text,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun CompactStreamBadge(
    text: String,
    textColor: Color,
    backgroundColor: Color,
    borderColor: Color = Color.Transparent,
    fontSizeSp: Float = 9.5f,
    fontWeight: FontWeight = FontWeight.Bold,
) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(backgroundColor)
            .border(BorderStroke(0.8.dp, borderColor), shape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = fontSizeSp.sp,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun CompactMobileOsdButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconResId: Int? = null,
    iconVector: ImageVector? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isFocused) EmirFocusBlue else Color(0xFF171C26))
            .border(
                BorderStroke(if (isFocused) 2.dp else 0.5.dp,
                    if (isFocused) EmirFocusBorder else Color.White.copy(alpha = 0.08f)),
                RoundedCornerShape(8.dp),
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (iconResId != null) {
                Icon(
                    painter = painterResource(id = iconResId),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            } else if (iconVector != null) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
            if (text.isNotBlank()) {
                Text(
                    text = text,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
internal fun rememberCompactClockText(enabled: Boolean): String {
    val context = LocalContext.current
    val formatTime = { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()) }
    var timeText by remember { mutableStateOf(formatTime()) }

    DisposableEffect(context, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        timeText = formatTime()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                timeText = formatTime()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return timeText
}
