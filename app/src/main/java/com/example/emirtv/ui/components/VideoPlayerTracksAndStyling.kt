package com.example.emirtv.ui.components

import android.content.res.Configuration
import android.util.TypedValue
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.model.AudioTrackOption
import com.example.emirtv.model.StreamDetails
import com.example.emirtv.model.SubtitleBackground
import com.example.emirtv.model.SubtitleSize
import com.example.emirtv.model.SubtitleStyleConfig
import com.example.emirtv.model.SubtitleTrackOption
import com.example.emirtv.model.VideoTrackOption
import com.example.emirtv.model.applyMeasuredVideoSize
import com.example.emirtv.model.effectiveVideoHeight
import com.example.emirtv.model.videoResolutionLabel
import com.example.emirtv.model.videoTrackOptionId
import com.example.emirtv.player.IptvConnectionDiagnostics
import com.example.emirtv.player.PlaybackRetryPolicy
import com.example.emirtv.player.StartupFrameRateMonitor
import com.example.emirtv.plugin.isForcedSubtitleLabel
import com.example.emirtv.plugin.isGenericSubtitleLabel
import com.example.emirtv.plugin.normalizeLanguageDisplayCode
import com.example.emirtv.plugin.subtitleDisplayNameForIso

@OptIn(UnstableApi::class)
internal fun Throwable.hasUnrecognizedInputFormatCause(): Boolean {
    var current: Throwable? = this
    var inspectedCauseCount = 0
    while (current != null && inspectedCauseCount < 20) {
        if (current is UnrecognizedInputFormatException) return true
        current = current.cause
        inspectedCauseCount++
    }
    return false
}

internal fun formatPlaybackErrorMessage(
    error: PlaybackException,
    isIptv: Boolean = false,
): String = when (error.errorCode) {
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
        val httpCode = PlaybackRetryPolicy.extractHttpStatusCode(error)
        val defaultMsg = if (httpCode != null) {
            AppStrings.get(R.string.player_error_http_code, httpCode)
        } else {
            AppStrings.get(R.string.player_error_http_generic)
        }
        IptvConnectionDiagnostics.diagnoseHttpFailure(httpCode, isIptv, defaultMsg)
    }
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> AppStrings.get(R.string.player_error_network)
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> AppStrings.get(R.string.player_error_format_unrecognized)
    else -> {
        val msg = error.message
        if (msg != null && msg.contains("Source error", ignoreCase = true)) {
            AppStrings.get(R.string.player_error_source_disconnected)
        } else {
            msg ?: AppStrings.get(R.string.player_error_playback_failed)
        }
    }
}

@OptIn(UnstableApi::class)
internal fun extractStreamDetails(
    exoPlayer: ExoPlayer,
    frameRateMonitor: StartupFrameRateMonitor,
    bandwidthMeter: BandwidthMeter,
): StreamDetails? {
    val vf = exoPlayer.videoFormat
    val af = exoPlayer.audioFormat
    val vs = exoPlayer.videoSize

    val width = if (vs.width > 0) vs.width else (vf?.width ?: 0)
    val height = if (vs.height > 0) vs.height else (vf?.height ?: 0)
    val fps = frameRateMonitor.frameRate
    val videoMime = vf?.sampleMimeType

    val measuredBitrate = bandwidthMeter.bitrateEstimate
    val rawBitrate = when {
        vf != null && vf.bitrate > 0 -> vf.bitrate.toLong()
        measuredBitrate > 0L -> measuredBitrate
        vf != null && vf.peakBitrate > 0 -> vf.peakBitrate.toLong()
        vf != null && vf.averageBitrate > 0 -> vf.averageBitrate.toLong()
        else -> 0L
    }

    val audioMime = af?.sampleMimeType
    val audioChannels = af?.channelCount ?: 0

    if (width > 0 || height > 0 || !videoMime.isNullOrBlank() || rawBitrate > 0L) {
        return StreamDetails(
            width = width,
            height = height,
            frameRate = fps,
            videoMimeType = videoMime,
            bitrateBps = rawBitrate,
            audioMimeType = audioMime,
            audioChannelCount = audioChannels,
        )
    }
    return null
}

@OptIn(UnstableApi::class)
internal fun extractVideoTrackOptions(
    exoPlayer: ExoPlayer,
    tracks: Tracks,
): List<VideoTrackOption> {
    val options = mutableListOf<VideoTrackOption>()
    val selectedTracks = mutableListOf<Pair<String?, String>>()
    options.add(VideoTrackOption.createAuto())

    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_VIDEO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val h = format.height
            val w = format.width
            val effectiveH = effectiveVideoHeight(w, h)
            if (effectiveH <= 0 && w <= 0) continue

            val label = videoResolutionLabel(w, effectiveH, includeAlias = true)
            val id = videoTrackOptionId(w, effectiveH, format.bitrate)
            if (group.isTrackSelected(i)) selectedTracks.add(format.id to id)
            val fpsText = if (format.frameRate > 0) " ${Math.round(format.frameRate)}fps" else ""
            options.add(
                VideoTrackOption(
                    id = id,
                    label = "$label$fpsText",
                    width = w,
                    height = effectiveH,
                    bitrate = format.bitrate,
                    isSelected = group.isTrackSelected(i),
                )
            )
        }
    }

    if (options.size == 1) {
        val vs = exoPlayer.videoSize
        val vf = exoPlayer.videoFormat
        val currentH = if (vs.height > 0) vs.height else (vf?.height ?: 0)
        val currentW = if (vs.width > 0) vs.width else (vf?.width ?: 0)
        if (currentH > 0 || currentW > 0) {
            val label = videoResolutionLabel(currentW, currentH, includeAlias = true)
            val fpsText = if (vf != null && vf.frameRate > 0) " ${Math.round(vf.frameRate)}fps" else ""
            options.add(
                VideoTrackOption(
                    id = videoTrackOptionId(currentW, currentH, vf?.bitrate ?: 0),
                    label = "$label$fpsText",
                    width = currentW,
                    height = currentH,
                    bitrate = vf?.bitrate ?: 0,
                    isSelected = true,
                )
            )
        }
    }

    val currentFormat = exoPlayer.videoFormat
    val currentSize = exoPlayer.videoSize
    val playingOptionId = if (currentFormat == null) null else {
        selectedTracks.singleOrNull { it.first != null && it.first == currentFormat.id }?.second
            ?: selectedTracks.singleOrNull()?.second
    }
    val uniqueOptions = options.sortedBy { it.id != playingOptionId }
        .distinctBy { if (it.id == VideoTrackOption.AUTO_ID) it.id else "${it.width}x${it.height}" }
    return applyMeasuredVideoSize(
        options = uniqueOptions,
        playingOptionId = playingOptionId,
        measuredWidth = currentSize.width.takeIf { it > 0 } ?: currentFormat?.width ?: 0,
        measuredHeight = currentSize.height.takeIf { it > 0 } ?: currentFormat?.height ?: 0,
        frameRate = currentFormat?.frameRate ?: 0f,
    ).sortedWith(compareBy({ it.id != VideoTrackOption.AUTO_ID }, { -it.height }, { it.id != playingOptionId }))
}

private fun languageDisplayLabel(lang: String): String? = when (lang) {
    "tr", "tur", "turkish" -> AppStrings.get(R.string.player_lang_tr)
    "en", "eng", "english" -> AppStrings.get(R.string.player_lang_en)
    "de", "deu", "german" -> AppStrings.get(R.string.player_lang_de)
    "fr", "fra", "french" -> AppStrings.get(R.string.player_lang_fr)
    "es", "spa", "spanish" -> AppStrings.get(R.string.player_lang_es)
    "ja", "jpn", "japanese" -> AppStrings.get(R.string.player_lang_ja)
    "ko", "kor", "korean" -> AppStrings.get(R.string.player_lang_ko)
    "ru", "rus", "russian" -> AppStrings.get(R.string.player_lang_ru)
    "ar", "ara", "arabic" -> AppStrings.get(R.string.player_lang_ar)
    else -> null
}

@OptIn(UnstableApi::class)
internal fun extractAudioTrackOptions(tracks: Tracks): List<AudioTrackOption> {
    val options = mutableListOf<AudioTrackOption>()
    val hasAudio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO }
    if (!hasAudio) return emptyList()

    var anySelected = false
    val trackList = mutableListOf<AudioTrackOption>()

    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val lang = format.language?.lowercase() ?: ""
            val baseLabel = languageDisplayLabel(lang) ?: when {
                lang.isEmpty() -> format.label?.ifBlank { null } ?: AppStrings.get(R.string.player_audio_track_numbered, trackList.size + 1)
                else -> lang.uppercase()
            }
            val channelText = when (format.channelCount) {
                6 -> " (5.1)"
                8 -> " (7.1)"
                2 -> " (Stereo)"
                1 -> " (Mono)"
                else -> ""
            }
            val isSelected = group.isTrackSelected(i)
            if (isSelected) anySelected = true
            val id = "audio_${group.mediaTrackGroup.id}_${i}_${format.id ?: i}"
            trackList.add(
                AudioTrackOption(
                    id = id,
                    label = "$baseLabel$channelText",
                    language = lang,
                    channelCount = format.channelCount,
                    isSelected = isSelected,
                )
            )
        }
    }
    options.add(AudioTrackOption.auto(isSelected = !anySelected || trackList.none { it.isSelected }))
    options.addAll(trackList)
    return options.distinctBy { it.id }
}

internal fun formatSubtitleTrackMetadata(
    rawLabel: String?,
    rawLanguage: String?,
    unknownIndex: Int = 1,
): Pair<String, String?> {
    val cleanLabel = rawLabel?.trim().orEmpty()
    val cleanRawLang = rawLanguage?.trim().orEmpty()
    val isForced = isForcedSubtitleLabel(cleanLabel) || isForcedSubtitleLabel(cleanRawLang)
    val isoFromLang = if (isGenericSubtitleLabel(cleanRawLang)) null
        else normalizeLanguageDisplayCode(cleanRawLang)?.lowercase()
    val isoFromLabel = if (isGenericSubtitleLabel(cleanLabel)) null
        else normalizeLanguageDisplayCode(cleanLabel)?.lowercase()
    val iso = isoFromLang ?: isoFromLabel
    val baseIsoName = iso?.let { subtitleDisplayNameForIso(it) ?: languageDisplayLabel(it) ?: it.uppercase() }
    val displayLabel = when {
        baseIsoName != null && isForced -> AppStrings.get(R.string.player_subtitle_forced_lang, baseIsoName)
        baseIsoName != null && (cleanLabel.isBlank() || isGenericSubtitleLabel(cleanLabel) || isoFromLabel == iso) ->
            baseIsoName
        cleanLabel.isNotBlank() && isForced && iso == null -> AppStrings.get(R.string.player_subtitle_forced)
        cleanLabel.isNotBlank() && !isGenericSubtitleLabel(cleanLabel) -> cleanLabel
        baseIsoName != null -> baseIsoName
        isForced -> AppStrings.get(R.string.player_subtitle_forced)
        else -> if (unknownIndex <= 1) {
            AppStrings.get(R.string.player_subtitle_other)
        } else {
            AppStrings.get(R.string.player_subtitle_other_numbered, unknownIndex)
        }
    }
    return displayLabel to iso
}

internal fun disambiguateSubtitleTrackLabels(
    tracks: List<SubtitleTrackOption>,
): List<SubtitleTrackOption> {
    val counts = tracks.groupingBy { it.label }.eachCount()
    val seen = mutableMapOf<String, Int>()
    return tracks.map { opt ->
        if ((counts[opt.label] ?: 0) > 1) {
            val idx = (seen[opt.label] ?: 0) + 1
            seen[opt.label] = idx
            opt.copy(label = "${opt.label} $idx")
        } else {
            opt
        }
    }
}

@OptIn(UnstableApi::class)
internal fun extractSubtitleTrackOptions(tracks: Tracks): List<SubtitleTrackOption> {
    val options = mutableListOf<SubtitleTrackOption>()
    var anySelected = false
    val trackList = mutableListOf<SubtitleTrackOption>()
    var unknownCounter = 0

    val otherSubtitlePrefix = AppStrings.get(R.string.player_subtitle_other)
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_TEXT) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val preview = formatSubtitleTrackMetadata(format.label, format.language, unknownIndex = 1)
            val (label, normalizedIso) = if (preview.second == null && preview.first.startsWith(otherSubtitlePrefix)) {
                unknownCounter++
                formatSubtitleTrackMetadata(format.label, format.language, unknownIndex = unknownCounter)
            } else {
                preview
            }
            val isSelected = group.isTrackSelected(i)
            if (isSelected) anySelected = true
            val id = "sub_${group.mediaTrackGroup.id}_${i}_${format.id ?: i}"
            trackList.add(
                SubtitleTrackOption(
                    id = id,
                    label = label,
                    language = normalizedIso,
                    isSelected = isSelected,
                )
            )
        }
    }
    val orderedTracks = disambiguateSubtitleTrackLabels(
        trackList
            .distinctBy { it.id }
            .sortedWith(
                compareBy<SubtitleTrackOption> {
                    val forced = isForcedSubtitleLabel(it.label)
                    when {
                        it.language == "tr" && !forced -> 0
                        it.language == "tr" -> 1
                        !it.language.isNullOrBlank() && !forced -> 2
                        !it.language.isNullOrBlank() -> 3
                        else -> 4
                    }
                }
            )
    )
    options.add(SubtitleTrackOption.off(isSelected = !anySelected))
    options.addAll(orderedTracks)
    return options
}

@OptIn(UnstableApi::class)
internal fun applyVideoTrackSelection(exoPlayer: ExoPlayer, option: VideoTrackOption) {
    if (option.id == VideoTrackOption.AUTO_ID) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
            .setMinVideoSize(0, 0)
            .build()
        return
    }
    val targetTrack = exoPlayer.currentTracks.groups.firstNotNullOfOrNull { group ->
        if (group.type != C.TRACK_TYPE_VIDEO) return@firstNotNullOfOrNull null
        (0 until group.length).firstOrNull { trackIndex ->
            if (!group.isTrackSupported(trackIndex)) return@firstOrNull false
            val format = group.getTrackFormat(trackIndex)
            videoTrackOptionId(format.width, format.height, format.bitrate) == option.id
        }?.let { trackIndex -> group to trackIndex }
    }
    if (targetTrack != null) {
        val (group, trackIndex) = targetTrack
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
            .setMinVideoSize(0, 0)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
    }
}

@OptIn(UnstableApi::class)
internal fun applyAudioTrackSelection(exoPlayer: ExoPlayer, option: AudioTrackOption) {
    if (option.id == AudioTrackOption.AUTO_ID) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setPreferredAudioLanguage("tur")
            .build()
        return
    }
    val targetTrack = exoPlayer.currentTracks.groups.firstNotNullOfOrNull { group ->
        if (group.type != C.TRACK_TYPE_AUDIO) return@firstNotNullOfOrNull null
        (0 until group.length).firstOrNull { trackIndex ->
            if (!group.isTrackSupported(trackIndex)) return@firstOrNull false
            val format = group.getTrackFormat(trackIndex)
            val id = "audio_${group.mediaTrackGroup.id}_${trackIndex}_${format.id ?: trackIndex}"
            id == option.id
        }?.let { trackIndex -> group to trackIndex }
    }
    if (targetTrack != null) {
        val (group, trackIndex) = targetTrack
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
    }
}

@OptIn(UnstableApi::class)
internal fun applySubtitleTrackSelection(exoPlayer: ExoPlayer, option: SubtitleTrackOption) {
    if (option.id == SubtitleTrackOption.OFF_ID) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        return
    }
    val targetTrack = exoPlayer.currentTracks.groups.firstNotNullOfOrNull { group ->
        if (group.type != C.TRACK_TYPE_TEXT) return@firstNotNullOfOrNull null
        (0 until group.length).firstOrNull { trackIndex ->
            if (!group.isTrackSupported(trackIndex)) return@firstOrNull false
            val format = group.getTrackFormat(trackIndex)
            val id = "sub_${group.mediaTrackGroup.id}_${trackIndex}_${format.id ?: trackIndex}"
            id == option.id
        }?.let { trackIndex -> group to trackIndex }
    }
    if (targetTrack != null) {
        val (group, trackIndex) = targetTrack
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
    }
}

@OptIn(UnstableApi::class)
internal fun applyAspectRatioToPlayerView(
    view: PlayerView,
    mode: AspectRatioMode,
    videoSize: VideoSize?,
) {
    val contentFrame = view.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)

    view.scaleX = 1.0f
    view.scaleY = 1.0f

    when (mode) {
        AspectRatioMode.FIXED_16_9 -> {
            view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            contentFrame?.setAspectRatio(16f / 9f)
        }
        AspectRatioMode.FIXED_4_3 -> {
            view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            contentFrame?.setAspectRatio(4f / 3f)
        }
        AspectRatioMode.FILL -> {
            view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
        }
        AspectRatioMode.ZOOM, AspectRatioMode.FIT -> {
            view.resizeMode = mode.resizeMode
            val nativeRatio = if (videoSize != null && videoSize.width > 0 && videoSize.height > 0) {
                (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height
            } else {
                16f / 9f
            }
            contentFrame?.setAspectRatio(nativeRatio)
        }
    }
}

internal fun effectiveSubtitleTextSizeSp(size: SubtitleSize, isTv: Boolean): Float = when (size) {
    SubtitleSize.SMALL -> if (isTv) 20f else 16f
    SubtitleSize.MEDIUM -> if (isTv) 27f else 21f
    SubtitleSize.LARGE -> if (isTv) 34f else 26f
    SubtitleSize.EXTRA_LARGE -> if (isTv) 41f else 32f
}

/** Yatay telefonda ekran yüksekliğine göre orantılı altyazı boyutu (DPI farkından etkilenmez). */
internal fun effectivePhoneLandscapeSubtitleFraction(size: SubtitleSize): Float = when (size) {
    SubtitleSize.SMALL -> 0.042f
    SubtitleSize.MEDIUM -> 0.052f
    SubtitleSize.LARGE -> 0.064f
    SubtitleSize.EXTRA_LARGE -> 0.078f
}

internal fun effectiveSubtitleBottomPaddingDp(isTv: Boolean): Float =
    if (isTv) 28f else 18f

internal fun effectiveSubtitleBottomPaddingFraction(isTv: Boolean): Float =
    if (isTv) 0.05f else 0.05f

private val SubtitleMediumTypeface: android.graphics.Typeface by lazy {
    android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
}

@OptIn(UnstableApi::class)
internal fun applySubtitleStyleToPlayerView(
    view: PlayerView,
    subtitleStyle: SubtitleStyleConfig,
    isTv: Boolean,
) {
    val subtitleView = view.subtitleView ?: return
    val isPhoneLandscape = !isTv &&
        subtitleView.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (isPhoneLandscape) {
        subtitleView.setFractionalTextSize(effectivePhoneLandscapeSubtitleFraction(subtitleStyle.size))
    } else {
        subtitleView.setFixedTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            effectiveSubtitleTextSizeSp(subtitleStyle.size, isTv),
        )
    }
    subtitleView.setApplyEmbeddedFontSizes(false)

    val fgColor = subtitleStyle.color.colorHex.toInt()
    val bgColor = when (subtitleStyle.background) {
        SubtitleBackground.SHADOW -> android.graphics.Color.TRANSPARENT
        SubtitleBackground.BLACK_BOX -> android.graphics.Color.argb(176, 0, 0, 0)
        SubtitleBackground.TRANSPARENT -> android.graphics.Color.TRANSPARENT
    }
    val edgeType = when (subtitleStyle.background) {
        SubtitleBackground.SHADOW -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
        SubtitleBackground.BLACK_BOX -> CaptionStyleCompat.EDGE_TYPE_NONE
        SubtitleBackground.TRANSPARENT -> CaptionStyleCompat.EDGE_TYPE_NONE
    }
    val edgeColor = if (subtitleStyle.background == SubtitleBackground.SHADOW) {
        android.graphics.Color.BLACK
    } else {
        android.graphics.Color.TRANSPARENT
    }

    val captionStyle = CaptionStyleCompat(
        fgColor,
        bgColor,
        android.graphics.Color.TRANSPARENT,
        edgeType,
        edgeColor,
        SubtitleMediumTypeface,
    )
    subtitleView.setStyle(captionStyle)
    subtitleView.setApplyEmbeddedStyles(false)
    val bottomPaddingPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        effectiveSubtitleBottomPaddingDp(isTv),
        subtitleView.resources.displayMetrics,
    ).toInt()
    subtitleView.setPadding(0, 0, 0, bottomPaddingPx)
    subtitleView.setBottomPaddingFraction(effectiveSubtitleBottomPaddingFraction(isTv))
}

internal fun shouldClearRecoveryStatusOnLoad(
    previousChannelId: String?,
    previousStreamUrl: String?,
    previousSessionId: Long,
    nextChannelId: String?,
    nextStreamUrl: String,
    nextSessionId: Long,
    manualRetryGeneration: Int,
): Boolean {
    if (manualRetryGeneration <= 0) return true
    if (previousChannelId != nextChannelId) return true
    if (previousStreamUrl != nextStreamUrl) return true
    if (previousSessionId != nextSessionId) return true
    return false
}
