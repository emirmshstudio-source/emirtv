package com.example.emirtv.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.model.Channel
import com.example.emirtv.model.Episode
import com.example.emirtv.model.EpgProgram
import com.example.emirtv.model.InfoBarStyle
import com.example.emirtv.model.StreamDetails

/**
 * Ana OSD Bilgi Çubuğu Yöneticisi (Dispatcher)
 * Kullanıcının tercih ettiği stile (Sade veya Detaylı) göre ilgili bileşeni ekrana çizer.
 */
@Composable
fun ChannelInfoBar(
    channel: Channel?,
    channelNumber: Int,
    isVisible: Boolean,
    isTv: Boolean,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onOpenMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    isVod: Boolean = false,
    isPlaying: Boolean = true,
    currentPositionMs: Long = 0L,
    durationMs: Long = 0L,
    accumulatedDeltaMs: Long = 0L,
    currentProgram: EpgProgram? = null,
    nextProgram: EpgProgram? = null,
    aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    streamDetails: StreamDetails? = null,
    infoBarStyle: InfoBarStyle = InfoBarStyle.COMPACT,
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
    onOpenMoviesClick: (() -> Unit)? = null,
    onOpenSeriesCatalogClick: (() -> Unit)? = null,
    onOpenEpisodesClick: (() -> Unit)? = null,
    nextEpisode: Episode? = null,
    onPlayNextEpisode: (() -> Unit)? = null,
    onSeekBy: ((Long) -> Unit)? = null,
    onSeekTo: ((Long) -> Unit)? = null,
    onTogglePlayPause: (() -> Unit)? = null,
    onDismissOsd: (() -> Unit)? = null,
    onInteraction: (() -> Unit)? = null,
    episodesDialogVisible: Boolean = false,
) {
    AnimatedVisibility(
        visible = isVisible && channel != null,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier.fillMaxWidth()
    ) {
        when (infoBarStyle) {
            InfoBarStyle.COMPACT -> {
                CompactInfoBar(
                    channel = channel,
                    channelNumber = channelNumber,
                    isTv = isTv,
                    isVisible = isVisible,
                    isVod = isVod,
                    isPlaying = isPlaying,
                    currentPositionMs = currentPositionMs,
                    durationMs = durationMs,
                    accumulatedDeltaMs = accumulatedDeltaMs,
                    currentProgram = currentProgram,
                    nextProgram = nextProgram,
                    aspectRatioMode = aspectRatioMode,
                    streamDetails = streamDetails,
                    onToggleAspectRatio = onToggleAspectRatio,
                    onOpenQualityClick = onOpenQualityClick,
                    onOpenSourcesClick = onOpenSourcesClick,
                    hasSourceOptions = hasSourceOptions,
                    hasSubtitleOptions = hasSubtitleOptions,
                    isSubtitleActive = isSubtitleActive,
                    hasMultipleAudioTracks = hasMultipleAudioTracks,
                    onOpenSubtitlesClick = onOpenSubtitlesClick,
                    onOpenAudioClick = onOpenAudioClick,
                    onOpenMoviesClick = onOpenMoviesClick,
                    onOpenSeriesCatalogClick = onOpenSeriesCatalogClick,
                    onOpenEpisodesClick = onOpenEpisodesClick,
                    nextEpisode = nextEpisode,
                    onPlayNextEpisode = onPlayNextEpisode,
                    onSeekBy = onSeekBy,
                    onSeekTo = onSeekTo,
                    onTogglePlayPause = onTogglePlayPause,
                    onDismissOsd = onDismissOsd,
                    onPreviousClick = onPreviousClick,
                    onNextClick = onNextClick,
                    onOpenMenuClick = onOpenMenuClick,
                    onInteraction = onInteraction,
                    episodesDialogVisible = episodesDialogVisible,
                )
            }
            InfoBarStyle.MODERN -> {
                DetailedQuickMenu(
                    channel = channel,
                    channelNumber = channelNumber,
                    isTv = isTv,
                    isVisible = isVisible,
                    isVod = isVod,
                    isPlaying = isPlaying,
                    currentPositionMs = currentPositionMs,
                    durationMs = durationMs,
                    accumulatedDeltaMs = accumulatedDeltaMs,
                    currentProgram = currentProgram,
                    nextProgram = nextProgram,
                    aspectRatioMode = aspectRatioMode,
                    streamDetails = streamDetails,
                    channels = channels,
                    onSelectChannel = onSelectChannel,
                    onToggleAspectRatio = onToggleAspectRatio,
                    onOpenQualityClick = onOpenQualityClick,
                    onOpenSourcesClick = onOpenSourcesClick,
                    hasSourceOptions = hasSourceOptions,
                    hasSubtitleOptions = hasSubtitleOptions,
                    isSubtitleActive = isSubtitleActive,
                    hasMultipleAudioTracks = hasMultipleAudioTracks,
                    onOpenSubtitlesClick = onOpenSubtitlesClick,
                    onOpenAudioClick = onOpenAudioClick,
                    onOpenMediaClick = onOpenMoviesClick ?: onOpenSeriesCatalogClick,
                    onOpenEpisodesClick = onOpenEpisodesClick,
                    onSeekBy = onSeekBy,
                    onSeekTo = onSeekTo,
                    onTogglePlayPause = onTogglePlayPause,
                    onPreviousClick = onPreviousClick,
                    onNextClick = onNextClick,
                    onOpenMenuClick = onOpenMenuClick,
                    onDismissOsd = onDismissOsd,
                    onInteraction = onInteraction,
                    episodesDialogVisible = episodesDialogVisible,
                    onPlayNextEpisode = if (nextEpisode != null) onPlayNextEpisode else null,
                )
            }
        }
    }
}
