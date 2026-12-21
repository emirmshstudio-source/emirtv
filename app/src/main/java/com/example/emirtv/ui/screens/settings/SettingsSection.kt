package com.example.emirtv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.emirtv.BuildConfig
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings

enum class SettingsSection(
    @get:StringRes val titleResId: Int,
    val icon: String,
    @get:StringRes val subtitleResId: Int,
    val iconResId: Int? = null,
    val iconVector: ImageVector? = null
) {
    IPTV(
        titleResId = R.string.settings_section_iptv_title,
        icon = "",
        subtitleResId = R.string.settings_section_iptv_subtitle,
        iconResId = R.drawable.ic_live_tv
    ),
    PLUGINS(
        titleResId = R.string.settings_section_plugins_title,
        icon = "",
        subtitleResId = R.string.settings_section_plugins_subtitle,
        iconResId = R.drawable.ic_video_library
    ),
    PLAYER(
        titleResId = R.string.settings_section_player_title,
        icon = "",
        subtitleResId = R.string.settings_section_player_subtitle,
        iconResId = R.drawable.ic_aspect_ratio
    ),
    APPLICATION(
        titleResId = R.string.settings_section_app_title,
        icon = "",
        subtitleResId = R.string.settings_section_app_subtitle,
        iconVector = Icons.Default.Info
    );

    val title: String
        get() = AppStrings.get(titleResId)

    val subtitle: String
        get() = if (this == APPLICATION) {
            AppStrings.get(subtitleResId, BuildConfig.APP_DISPLAY_NAME)
        } else {
            AppStrings.get(subtitleResId)
        }
}
