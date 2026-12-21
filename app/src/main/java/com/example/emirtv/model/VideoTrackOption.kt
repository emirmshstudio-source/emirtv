package com.example.emirtv.model

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings

/**
 * Represents a video resolution / quality track option for ExoPlayer / Media3.
 */
data class VideoTrackOption(
    val id: String,
    val label: String,
    val width: Int = 0,
    val height: Int = 0,
    val bitrate: Int = 0,
    val isSelected: Boolean = false
) {
    companion object {
        const val AUTO_ID = "auto"

        fun createAuto(isSelected: Boolean = true): VideoTrackOption {
            return VideoTrackOption(
                id = AUTO_ID,
                label = AppStrings.get(R.string.model_video_auto),
                isSelected = isSelected
            )
        }
    }
}

fun effectiveVideoHeight(width: Int, height: Int): Int {
    if (height > 0) return height
    return when {
        width >= 3840 -> 2160
        width >= 2560 -> 1440
        width >= 1920 -> 1080
        width >= 1280 -> 720
        width >= 720 -> 576
        width >= 640 -> 480
        else -> 0
    }
}

fun videoResolutionLabel(width: Int, height: Int, includeAlias: Boolean = false): String {
    val effectiveHeight = effectiveVideoHeight(width, height)
    return when {
        effectiveHeight >= 2160 -> if (includeAlias) "2160p (4K)" else "2160p"
        effectiveHeight >= 1440 -> if (includeAlias) "1440p (QHD)" else "1440p"
        effectiveHeight >= 1080 -> if (includeAlias) "1080p (FHD)" else "1080p"
        effectiveHeight >= 720 -> if (includeAlias) "720p (HD)" else "720p"
        effectiveHeight > 0 -> "${effectiveHeight}p"
        else -> ""
    }
}

fun videoTrackOptionId(width: Int, height: Int, bitrate: Int): String {
    return "${width}x${effectiveVideoHeight(width, height)}_$bitrate"
}

/** Keep the source track ID for selection, but show the decoded size for the playing track. */
fun applyMeasuredVideoSize(
    options: List<VideoTrackOption>,
    playingOptionId: String?,
    measuredWidth: Int,
    measuredHeight: Int,
    frameRate: Float
): List<VideoTrackOption> {
    if (playingOptionId == null || measuredWidth <= 0 || measuredHeight <= 0) return options
    return options.map { option ->
        if (option.id == VideoTrackOption.AUTO_ID || option.id != playingOptionId) option
        else option.copy(
            width = measuredWidth,
            height = measuredHeight,
            label = videoResolutionLabel(measuredWidth, measuredHeight, includeAlias = true) +
                if (frameRate > 0) " ${Math.round(frameRate)}fps" else ""
        )
    }
}

fun markActualQualitySelection(
    options: List<VideoTrackOption>,
    isAutoMode: Boolean,
    actualWidth: Int,
    actualHeight: Int
): List<VideoTrackOption> {
    if (isAutoMode) {
        return options.map { it.copy(isSelected = it.id == VideoTrackOption.AUTO_ID) }
    }

    val effectiveActualHeight = effectiveVideoHeight(actualWidth, actualHeight)
    val actualOptionId = options.firstOrNull {
        it.id != VideoTrackOption.AUTO_ID &&
            effectiveActualHeight > 0 &&
            it.height == effectiveActualHeight
    }?.id

    return options.map { it.copy(isSelected = it.id == actualOptionId) }
}
