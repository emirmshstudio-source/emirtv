package com.example.emirtv.ui.components

import androidx.compose.runtime.Composable
import com.example.emirtv.model.VideoTrackOption

/**
 * TV kumandası (D-Pad) ve dokunmatik telefon ekranlarıyla tam uyumlu
 * Video Kalitesi / Çözünürlük Seçim Penceresi.
 * Geriye dönük uyumluluk için PlayerSettingsDialog'a delege eder.
 */
@Composable
fun VideoQualityDialog(
    options: List<VideoTrackOption>,
    isTv: Boolean,
    onDismiss: () -> Unit,
    onSelectOption: (VideoTrackOption) -> Unit,
    currentResolutionLabel: String? = null
) {
    PlayerSettingsDialog(
        qualityOptions = options,
        audioOptions = emptyList(),
        subtitleOptions = emptyList(),
        currentSpeed = 1.0f,
        sources = emptyList(),
        isTv = isTv,
        onDismiss = onDismiss,
        onSelectQuality = onSelectOption,
        onSelectAudio = {},
        onSelectSubtitle = {},
        onSelectSpeed = {},
        onSelectSource = {},
        currentResolutionLabel = currentResolutionLabel
    )
}
