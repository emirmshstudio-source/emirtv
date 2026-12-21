package com.example.emirtv.model

import androidx.annotation.StringRes
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings

/**
 * Kanal Bilgi Çubuğu Görünüm Stilleri:
 * - SADE (COMPACT): Sade, alt kısmı kaplayan kompakt çubuk
 * - DETAYLI (MODERN): Kartlı, hızlı zaplama ve zengin önizleme şeridi
 */
enum class InfoBarStyle(@get:StringRes val displayNameResId: Int) {
    COMPACT(R.string.model_infobar_compact),
    MODERN(R.string.model_infobar_detailed);

    val displayName: String
        get() = AppStrings.get(displayNameResId)

    val shortName: String
        get() = displayName

    companion object {
        fun fromString(value: String?): InfoBarStyle {
            return when (value) {
                "MODERN", "TIVIMATE_CARDS", "Detaylı", "Detayli", "Detailed" -> MODERN
                "COMPACT", "KLASIK", "CLASSIC", "Sade", "Compact" -> COMPACT
                else -> COMPACT
            }
        }
    }
}
