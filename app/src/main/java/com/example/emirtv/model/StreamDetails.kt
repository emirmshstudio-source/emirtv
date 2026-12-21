package com.example.emirtv.model

import java.util.Locale

/**
 * Canlı yayın ve VOD teknik akış ayrıntıları (Stream Details).
 * Oynatıcı motorundan (ExoPlayer/Media3) alınan çözünürlük, video/ses kodekleri,
 * açılışta kare zaman damgalarından ölçülen FPS ve akış bitrate değerlerini tutar.
 */
data class StreamDetails(
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: Float = 0f,
    val videoMimeType: String? = null,
    val bitrateBps: Long = 0L,
    val audioMimeType: String? = null,
    val audioChannelCount: Int = 0
) {
    /**
     * Standart çözünürlük etiketi (örn: 1080p, 720p, 4K, 576p)
     */
    val resolutionLabel: String
        get() = videoResolutionLabel(width, height)

    /**
     * Yuvarlanmış tam kare hızı (örn: 50fps, 60fps, 25fps)
     */
    val fpsLabel: String
        get() {
            val rounded = Math.round(frameRate)
            return if (rounded > 0) "${rounded}fps" else ""
        }

    /**
     * Çözünürlük ve kare hızının birleşik rozeti (örn: "1080p 50fps" veya sadece "1080p")
     */
    val videoQualityBadge: String
        get() = buildString {
            if (resolutionLabel.isNotBlank()) append(resolutionLabel)
            if (fpsLabel.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(fpsLabel)
            }
        }

    /**
     * Okunabilir Video Kod Çözücü Adı (örn: H.264, HEVC, VP9, AV1)
     */
    val videoCodecLabel: String
        get() = when {
            videoMimeType.isNullOrBlank() -> ""
            videoMimeType.contains("avc", ignoreCase = true) || videoMimeType.contains("h264", ignoreCase = true) -> "H.264"
            videoMimeType.contains("hevc", ignoreCase = true) || videoMimeType.contains("h265", ignoreCase = true) -> "HEVC"
            videoMimeType.contains("vp9", ignoreCase = true) -> "VP9"
            videoMimeType.contains("av01", ignoreCase = true) || videoMimeType.contains("av1", ignoreCase = true) -> "AV1"
            videoMimeType.contains("mp4v", ignoreCase = true) || videoMimeType.contains("mpeg4", ignoreCase = true) -> "MPEG-4"
            else -> videoMimeType.substringAfterLast("/").uppercase(Locale.US)
        }

    /**
     * Anlık Akış İndirme Hızı / Bitrate Etiketi (örn: 5.4 Mbps veya 850 kbps)
     */
    val bitrateLabel: String
        get() = when {
            bitrateBps >= 1_000_000L -> {
                val mbps = bitrateBps / 1_000_000.0
                String.format(Locale.US, "%.1f Mbps", mbps)
            }
            bitrateBps >= 1_000L -> {
                val kbps = bitrateBps / 1_000L
                "$kbps kbps"
            }
            else -> ""
        }

    /**
     * Okunabilir Ses Formatı ve Kanalı (örn: "AAC Stereo", "AC3 5.1", "E-AC3")
     */
    val audioLabel: String
        get() {
            val codec = when {
                audioMimeType.isNullOrBlank() -> ""
                audioMimeType.contains("mp4a", ignoreCase = true) || audioMimeType.contains("aac", ignoreCase = true) -> "AAC"
                audioMimeType.contains("eac3", ignoreCase = true) -> "E-AC3"
                audioMimeType.contains("ac3", ignoreCase = true) -> "AC3"
                audioMimeType.contains("mpeg", ignoreCase = true) -> "MP3"
                audioMimeType.contains("opus", ignoreCase = true) -> "OPUS"
                audioMimeType.contains("flac", ignoreCase = true) -> "FLAC"
                else -> audioMimeType.substringAfterLast("/").uppercase(Locale.US)
            }

            val channels = when (audioChannelCount) {
                1 -> "Mono"
                2 -> "Stereo"
                6 -> "5.1"
                8 -> "7.1"
                else -> ""
            }

            return buildString {
                if (codec.isNotBlank()) append(codec)
                if (channels.isNotBlank()) {
                    if (isNotEmpty()) append(" ")
                    append(channels)
                }
            }
        }

    /**
     * Gösterilecek herhangi bir geçerli teknik detay var mı kontrolü
     */
    val hasDetails: Boolean
        get() = resolutionLabel.isNotBlank() || videoCodecLabel.isNotBlank() || bitrateLabel.isNotBlank()
}
