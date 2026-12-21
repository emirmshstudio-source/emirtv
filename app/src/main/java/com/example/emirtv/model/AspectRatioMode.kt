package com.example.emirtv.model

import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings

@OptIn(UnstableApi::class)
enum class AspectRatioMode(
    @get:StringRes val displayNameResId: Int,
    val resizeMode: Int,
    val shortName: String,
) {
    FIT(R.string.model_aspect_fit, AspectRatioFrameLayout.RESIZE_MODE_FIT, "Fit"),
    FILL(R.string.model_aspect_fill, AspectRatioFrameLayout.RESIZE_MODE_FILL, "Fill"),
    ZOOM(R.string.model_aspect_zoom, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, "Zoom"),
    FIXED_16_9(R.string.model_aspect_16_9, AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH, "16:9"),
    FIXED_4_3(R.string.model_aspect_4_3, AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT, "4:3");

    val displayName: String
        get() = AppStrings.get(displayNameResId)

    fun next(): AspectRatioMode {
        val all = entries
        val nextIndex = (ordinal + 1) % all.size
        return all[nextIndex]
    }
}
