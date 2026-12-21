package com.example.emirtv.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.emirtv.model.AspectRatioMode
import com.example.emirtv.model.InfoBarStyle
import com.example.emirtv.model.SubtitleBackground
import com.example.emirtv.model.SubtitleColor
import com.example.emirtv.model.SubtitleSize

interface UserPreferences {
    var lastChannelId: String?
    var aspectRatioMode: AspectRatioMode
    var infoBarStyle: InfoBarStyle
    var lastMediaExtensionId: String?
    var subtitleSize: SubtitleSize
    var subtitleColor: SubtitleColor
    var subtitleBackground: SubtitleBackground
    var subtitleDelayMs: Long
    var audioDelayMs: Long
    var backgroundSourceScanEnabled: Boolean
    var phonePortraitAllowed: Boolean
}

class AppPreferences(context: Context) : UserPreferences {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "emirtv_preferences"
        private const val KEY_LAST_CHANNEL_ID = "pref_last_channel_id"
        private const val KEY_ASPECT_RATIO = "pref_aspect_ratio"
        private const val KEY_INFO_BAR_STYLE = "pref_info_bar_style"
        private const val KEY_LAST_MEDIA_EXTENSION_ID = "pref_last_media_extension_id"
        private const val KEY_SUBTITLE_SIZE = "pref_subtitle_size"
        private const val KEY_SUBTITLE_COLOR = "pref_subtitle_color"
        private const val KEY_SUBTITLE_BACKGROUND = "pref_subtitle_background"
        private const val KEY_SUBTITLE_DELAY_MS = "pref_subtitle_delay_ms"
        private const val KEY_AUDIO_DELAY_MS = "pref_audio_delay_ms"
        private const val KEY_BACKGROUND_SOURCE_SCAN = "pref_background_source_scan"
        private const val KEY_PHONE_PORTRAIT_ALLOWED = "pref_phone_portrait_allowed"
    }

    override var lastChannelId: String?
        get() = prefs.getString(KEY_LAST_CHANNEL_ID, null)
        set(value) {
            prefs.edit { putString(KEY_LAST_CHANNEL_ID, value) }
        }

    override var aspectRatioMode: AspectRatioMode
        get() {
            val name = prefs.getString(KEY_ASPECT_RATIO, AspectRatioMode.FIT.name)
            return try {
                AspectRatioMode.valueOf(name ?: AspectRatioMode.FIT.name)
            } catch (e: Exception) {
                AspectRatioMode.FIT
            }
        }
        set(value) {
            prefs.edit { putString(KEY_ASPECT_RATIO, value.name) }
        }

    override var infoBarStyle: InfoBarStyle
        get() {
            val name = prefs.getString(KEY_INFO_BAR_STYLE, InfoBarStyle.COMPACT.name)
            return InfoBarStyle.fromString(name)
        }
        set(value) {
            prefs.edit { putString(KEY_INFO_BAR_STYLE, value.name) }
        }

    override var lastMediaExtensionId: String?
        get() = prefs.getString(KEY_LAST_MEDIA_EXTENSION_ID, null)
        set(value) {
            prefs.edit { putString(KEY_LAST_MEDIA_EXTENSION_ID, value) }
        }

    override var subtitleSize: SubtitleSize
        get() {
            val name = prefs.getString(KEY_SUBTITLE_SIZE, SubtitleSize.MEDIUM.name)
            return try {
                SubtitleSize.valueOf(name ?: SubtitleSize.MEDIUM.name)
            } catch (_: Exception) {
                SubtitleSize.MEDIUM
            }
        }
        set(value) {
            prefs.edit { putString(KEY_SUBTITLE_SIZE, value.name) }
        }

    override var subtitleColor: SubtitleColor
        get() {
            val name = prefs.getString(KEY_SUBTITLE_COLOR, SubtitleColor.WHITE.name)
            return try {
                SubtitleColor.valueOf(name ?: SubtitleColor.WHITE.name)
            } catch (_: Exception) {
                SubtitleColor.WHITE
            }
        }
        set(value) {
            prefs.edit { putString(KEY_SUBTITLE_COLOR, value.name) }
        }

    override var subtitleBackground: SubtitleBackground
        get() {
            val name = prefs.getString(KEY_SUBTITLE_BACKGROUND, SubtitleBackground.SHADOW.name)
            return try {
                SubtitleBackground.valueOf(name ?: SubtitleBackground.SHADOW.name)
            } catch (_: Exception) {
                SubtitleBackground.SHADOW
            }
        }
        set(value) {
            prefs.edit { putString(KEY_SUBTITLE_BACKGROUND, value.name) }
        }

    override var subtitleDelayMs: Long
        get() = prefs.getLong(KEY_SUBTITLE_DELAY_MS, 0L)
        set(value) {
            prefs.edit { putLong(KEY_SUBTITLE_DELAY_MS, value) }
        }

    override var audioDelayMs: Long
        get() = prefs.getLong(KEY_AUDIO_DELAY_MS, 0L)
        set(value) {
            prefs.edit { putLong(KEY_AUDIO_DELAY_MS, value) }
        }

    override var backgroundSourceScanEnabled: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND_SOURCE_SCAN, false)
        set(value) {
            prefs.edit { putBoolean(KEY_BACKGROUND_SOURCE_SCAN, value) }
        }

    override var phonePortraitAllowed: Boolean
        get() = prefs.getBoolean(KEY_PHONE_PORTRAIT_ALLOWED, false)
        set(value) {
            prefs.edit { putBoolean(KEY_PHONE_PORTRAIT_ALLOWED, value) }
        }
}
