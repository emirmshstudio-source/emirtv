package com.example.emirtv.plugin

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.model.MediaSubtitle
import com.example.emirtv.model.StreamSource
import com.example.emirtv.plugin.model.CloudStreamPlayback
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkPlayList
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal fun cloudStreamUrl(link: ExtractorLink): String {
    if (link is ExtractorLinkPlayList) return link.playlist.firstOrNull()?.url.orEmpty()
    val lower = link.url.lowercase()
    return when {
        (link.type == ExtractorLinkType.M3U8 || link.isM3u8) && !lower.contains(".m3u8") && !lower.endsWith("#m3u8") -> "${link.url}#m3u8"
        link.type == ExtractorLinkType.DASH && !lower.contains(".mpd") && !lower.endsWith("#mpd") -> "${link.url}#mpd"
        else -> link.url
    }
}

internal fun cloudStreamSource(api: MainAPI, original: ExtractorLink,
    effective: ExtractorLink = original, selected: Boolean = false): StreamSource {
    val headers = original.headers.toMutableMap()
    if (original.referer.isNotBlank() && !headers.containsKey("Referer")) headers["Referer"] = original.referer
    // SDK Unknown is 400, not a 400-line video. Measured heights are kept separately.
    val quality = original.quality.takeIf { it > 0 && it != Qualities.Unknown.value } ?: 0
    return StreamSource(
        id = "source_${UUID.nameUUIDFromBytes(cloudStreamUrl(original).trim().toByteArray(Charsets.UTF_8))}",
        name = (original.name + if (quality > 0) " (${quality}p)" else "").trim(),
        url = cloudStreamUrl(effective), headers = headers, quality = quality, isSelected = selected,
        cloudPlayback = CloudStreamPlayback(effective,
            (if (original.source == api.name) api else APIHolder.getApiFromNameNull(original.source) ?: api)
                .getVideoInterceptor(original)),
    )
}

internal suspend fun cloudStreamLinkData(api: MainAPI, channel: Channel): Pair<String, String> {
    val reference = channel.resolverUrl ?: channel.streamUrl
    val encodedData = reference.substringAfter("?data=", "")
    val encodedUrl = reference.substringAfter("?url=", "")
    val raw = when {
        encodedData.isNotBlank() -> URLDecoder.decode(encodedData, "UTF-8")
        encodedUrl.isNotBlank() -> URLDecoder.decode(encodedUrl, "UTF-8")
        else -> reference
    }
    val data = if (encodedData.isNotBlank()) raw else try {
        when (val loaded = api.load(raw)) {
            is MovieLoadResponse -> loaded.dataUrl
            is LiveStreamLoadResponse -> loaded.dataUrl
            is AnimeLoadResponse -> loaded.episodes.values.flatten().firstOrNull()?.data ?: raw
            is TvSeriesLoadResponse -> loaded.episodes.firstOrNull()?.data ?: raw
            is TorrentLoadResponse -> loaded.torrent ?: loaded.magnet ?: raw
            else -> raw
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        android.util.Log.w("CS3Adapter", "İçerik ayrıntısı yüklenemedi (${api.name}): ${error.message}")
        raw
    }
    return raw to data
}

internal suspend fun scanCloudStreamSources(api: MainAPI, channel: Channel,
    onSource: (StreamSource) -> Unit) {
    try {
        withContext(Dispatchers.IO) {
            PluginManager.ensureExtractorPackagesLoaded()
            val (_, data) = cloudStreamLinkData(api, channel)
            // Await the provider itself; the quick-start grace window does not apply here.
            // Cancellation propagates to its child extractors. Torrents are not started by scanning.
            api.loadLinks(data, false, {}, { link ->
                if (cloudStreamUrl(link).isNotBlank()) onSource(cloudStreamSource(api, link))
            })
        }
    } catch (error: LinkageError) {
        // Optional SDK extractors may reference classes absent from the Android host.
        // Convert compatibility errors after their child scope exits, so scan recovery can run.
        android.util.Log.e("CS3Adapter", "${api.name} kaynak taraması uyumsuz: ${error.javaClass.simpleName}", error)
        throw IllegalStateException(AppStrings.get(R.string.plugin_err_incompatible_scanner, api.name), error)
    }
}

internal data class CollectedCloudLinks(
    val sources: List<StreamSource>,
    val subtitles: List<MediaSubtitle>,
)

private val GENERIC_SUBTITLE_LABELS = setOf(
    "altyazi", "subtitle", "subtitles", "sub", "subs", "caption", "captions",
    "track", "default", "und", "unknown", "none", "cc",
)
private val FORCED_SUBTITLE_REGEX = Regex("""\b(?:forced|zorunlu)\b""")

internal fun isGenericSubtitleLabel(raw: String?): Boolean {
    val folded = foldTurkishAscii(raw.orEmpty()).trim()
    if (folded.isBlank()) return true
    if (folded in GENERIC_SUBTITLE_LABELS) return true
    return Regex("""^(?:altyazi|subtitle|track|sub)\s*\d*$""").matches(folded)
}

internal fun isForcedSubtitleLabel(raw: String?): Boolean {
    val folded = foldTurkishAscii(raw.orEmpty()).trim()
    return folded.isNotBlank() && FORCED_SUBTITLE_REGEX.containsMatchIn(folded)
}

internal fun subtitleDisplayNameForIso(isoLower: String): String? = when (isoLower) {
    "tr" -> AppStrings.get(R.string.plugin_err_lang_tr)
    "en" -> AppStrings.get(R.string.plugin_err_lang_en)
    "de" -> AppStrings.get(R.string.plugin_err_lang_de)
    "fr" -> AppStrings.get(R.string.plugin_err_lang_fr)
    "es" -> AppStrings.get(R.string.plugin_err_lang_es)
    "it" -> AppStrings.get(R.string.plugin_err_lang_it)
    "ru" -> AppStrings.get(R.string.plugin_err_lang_ru)
    "ar" -> AppStrings.get(R.string.plugin_err_lang_ar)
    "ja" -> AppStrings.get(R.string.plugin_err_lang_ja)
    "ko" -> AppStrings.get(R.string.plugin_err_lang_ko)
    "pt" -> AppStrings.get(R.string.plugin_err_lang_pt)
    "zh" -> AppStrings.get(R.string.plugin_err_lang_zh)
    "hi" -> AppStrings.get(R.string.plugin_err_lang_hi)
    else -> null
}

internal fun parseCloudStreamSubtitle(sub: SubtitleFile): MediaSubtitle? {
    val rawSubUrl = sub.url.trim()
    if (rawSubUrl.isBlank()) return null
    val fixedSubUrl = if (rawSubUrl.startsWith("//")) "https:$rawSubUrl" else rawSubUrl
    val rawLang = sub.lang.trim()
    val isForced = isForcedSubtitleLabel(rawLang)
    val normalizedIso = if (rawLang.isBlank() || isGenericSubtitleLabel(rawLang)) {
        null
    } else {
        normalizeLanguageDisplayCode(rawLang)?.lowercase()
    }
    val lang = normalizedIso.orEmpty()
    val baseName = normalizedIso?.let { subtitleDisplayNameForIso(it) ?: it.uppercase() }
    val label = when {
        baseName != null && isForced -> AppStrings.get(R.string.plugin_err_subtitle_forced_lang, baseName)
        baseName != null -> baseName
        isForced -> AppStrings.get(R.string.plugin_err_subtitle_forced)
        rawLang.isBlank() || isGenericSubtitleLabel(rawLang) -> AppStrings.get(R.string.plugin_err_subtitle_other)
        else -> rawLang
    }
    val cleanUrl = fixedSubUrl.substringBefore('?').lowercase()
    val mime = when {
        cleanUrl.endsWith(".vtt") || cleanUrl.contains(".vtt") || cleanUrl.contains("/vtt") -> "text/vtt"
        cleanUrl.endsWith(".srt") || cleanUrl.contains(".srt") || cleanUrl.contains("/srt") -> "application/x-subrip"
        cleanUrl.endsWith(".xml") || cleanUrl.endsWith(".ttml") -> "application/ttml+xml"
        cleanUrl.endsWith(".ass") || cleanUrl.endsWith(".ssa") -> "text/x-ssa"
        else -> "application/x-subrip"
    }
    return MediaSubtitle(
        url = fixedSubUrl,
        language = lang,
        label = label,
        mimeType = mime,
        isDefault = normalizedIso == "tr" && !isForced,
    )
}

internal suspend fun collectCloudStreamSourcesAndSubtitles(
    api: MainAPI,
    data: String,
    timeoutMs: Long,
): CollectedCloudLinks = withContext(Dispatchers.IO) {
    PluginManager.ensureExtractorPackagesLoaded()
    val sources = CopyOnWriteArrayList<StreamSource>()
    val subtitles = CopyOnWriteArrayList<MediaSubtitle>()
    try {
        withTimeoutOrNull(timeoutMs) {
            api.loadLinks(
                data = data,
                isCasting = false,
                subtitleCallback = { sub -> parseCloudStreamSubtitle(sub)?.let(subtitles::add) },
                callback = { link ->
                    if (cloudStreamUrl(link).isNotBlank()) {
                        sources.add(cloudStreamSource(api, link))
                    }
                },
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: LinkageError) {
        android.util.Log.w("CS3Adapter", "${api.name} TR taraması uyumsuz: ${error.javaClass.simpleName}")
    } catch (error: Throwable) {
        android.util.Log.w("CS3Adapter", "${api.name} TR link çözümleme hatası: ${error.message}")
    }
    CollectedCloudLinks(
        sources = sources.distinctBy { it.url.trim() },
        subtitles = subtitles.distinctBy { it.url.trim() },
    )
}
