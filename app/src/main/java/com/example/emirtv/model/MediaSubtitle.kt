package com.example.emirtv.model

/**
 * Cloudstream eklentilerinden veya VOD kaynaklarından gelen harici altyazı tanımı.
 */
data class MediaSubtitle(
    val url: String,
    val language: String = "tr",
    val label: String = "Türkçe",
    val mimeType: String = "text/vtt",
    val isDefault: Boolean = false,
)
