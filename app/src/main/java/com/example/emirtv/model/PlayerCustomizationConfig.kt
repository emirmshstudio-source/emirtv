package com.example.emirtv.model

import androidx.annotation.StringRes
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings

enum class SubtitleSize(@get:StringRes val labelResId: Int, val sp: Float) {
    SMALL(R.string.model_subtitle_size_small, 16f),
    MEDIUM(R.string.model_subtitle_size_medium, 22f),
    LARGE(R.string.model_subtitle_size_large, 28f),
    EXTRA_LARGE(R.string.model_subtitle_size_extra_large, 34f);

    val label: String
        get() = AppStrings.get(labelResId)
}

enum class SubtitleColor(@get:StringRes val labelResId: Int, val colorHex: Long) {
    WHITE(R.string.model_subtitle_color_white, 0xFFFFFFFF),
    YELLOW(R.string.model_subtitle_color_yellow, 0xFFFFEB3B),
    CYAN(R.string.model_subtitle_color_cyan, 0xFF00E5FF),
    GREEN(R.string.model_subtitle_color_green, 0xFF69F0AE);

    val label: String
        get() = AppStrings.get(labelResId)
}

enum class SubtitleBackground(@get:StringRes val labelResId: Int) {
    SHADOW(R.string.model_subtitle_bg_shadow),
    BLACK_BOX(R.string.model_subtitle_bg_box),
    TRANSPARENT(R.string.model_subtitle_bg_transparent);

    val label: String
        get() = AppStrings.get(labelResId)
}

data class SubtitleStyleConfig(
    val size: SubtitleSize = SubtitleSize.MEDIUM,
    val color: SubtitleColor = SubtitleColor.WHITE,
    val background: SubtitleBackground = SubtitleBackground.SHADOW,
    val delayMs: Long = 0L
)
