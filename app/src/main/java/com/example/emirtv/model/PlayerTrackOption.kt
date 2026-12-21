package com.example.emirtv.model

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings

/**
 * Alternatif ayna / sunucu kaynağı (Mirrors / Sources).
 * Cloudstream eklentilerinden veya çoklu kaynaklı yayınlardan gelir.
 */
data class StreamSource(
    val id: String,
    val name: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val quality: Int = 0,
    val isSelected: Boolean = false,
    val cloudPlayback: com.example.emirtv.plugin.model.CloudStreamPlayback? = null,
    val subtitles: List<MediaSubtitle> = emptyList(),
    /** false ise kaynak yalnızca listede kullanıcı seçimi için tutulur; otomatik yedek geçişte açılmaz. */
    val allowAutoFallback: Boolean = true,
    /** Kaynağın hedef dil kodu (ör. "tr"; ileride çoklu dil araması için). */
    val targetLanguage: String? = null,
    /** Satır altında gösterilecek dil/dublaj/altyazı özeti (ör. "TR Dublaj", "TR Altyazı"). */
    val languageSummary: String? = null,
    /** Akış içinde bilinen ses dilleri (ör. ["TR", "EN"]). */
    val audioLanguages: List<String> = emptyList(),
    /** Eşleşme güveni zayıfsa kullanıcıya gösterilecek kısa uyarı. */
    val matchWarning: String? = null,
)

/**
 * Ses dili / parçası seçeneği (Audio Track).
 */
data class AudioTrackOption(
    val id: String,
    val label: String,
    val language: String? = null,
    val channelCount: Int = 2,
    val isSelected: Boolean = false
) {
    companion object {
        const val AUTO_ID = "audio_auto"

        fun auto(isSelected: Boolean = true): AudioTrackOption {
            return AudioTrackOption(
                id = AUTO_ID,
                label = AppStrings.get(R.string.model_audio_auto),
                language = null,
                channelCount = 2,
                isSelected = isSelected
            )
        }
    }
}

/**
 * Altyazı parçası seçeneği (Subtitle Track).
 */
data class SubtitleTrackOption(
    val id: String,
    val label: String,
    val language: String? = null,
    val isSelected: Boolean = false
) {
    companion object {
        const val OFF_ID = "sub_off"

        fun off(isSelected: Boolean = false): SubtitleTrackOption {
            return SubtitleTrackOption(
                id = OFF_ID,
                label = AppStrings.get(R.string.model_subtitle_off),
                language = null,
                isSelected = isSelected
            )
        }
    }
}

/**
 * Oynatma hızı seçeneği (Playback Speed).
 */
data class PlaybackSpeedOption(
    val speed: Float,
    val label: String
) {
    companion object {
        val ALL = listOf(
            PlaybackSpeedOption(0.5f, "0.5x"),
            PlaybackSpeedOption(0.75f, "0.75x"),
            PlaybackSpeedOption(1.0f, "1.0x (Normal)"),
            PlaybackSpeedOption(1.25f, "1.25x"),
            PlaybackSpeedOption(1.5f, "1.5x"),
            PlaybackSpeedOption(2.0f, "2.0x")
        )
    }
}
