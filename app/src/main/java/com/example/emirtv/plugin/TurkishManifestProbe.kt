package com.example.emirtv.plugin

import com.example.emirtv.EmirTvApplication
import com.example.emirtv.model.StreamSource
import com.example.emirtv.player.network.DohDnsProvider
import com.example.emirtv.player.network.SmartIpv4Dns
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private const val MAX_MANIFEST_SNIPPET_BYTES = 32 * 1024
private const val DEFAULT_MANIFEST_TIMEOUT_MS = 1_500L

private val TRAILER_TEXT_REGEX = Regex("""\b(?:youtube|youtu\.be|fragman|trailer|teaser)\b""")
private val HLS_MEDIA_LINE_REGEX = Regex("""^#EXT-X-MEDIA:(.+)$""", RegexOption.IGNORE_CASE)
private val HLS_ATTR_REGEX = Regex("""([A-Z0-9-]+)=("([^"]*)"|[^,]*)""")

internal data class HlsManifestLanguages(
    val audioLanguages: List<String> = emptyList(),
    val subtitleLanguages: List<String> = emptyList(),
    val targetLevel: TurkishMatchLevel? = null,
)

private val manifestProbeClient: OkHttpClient by lazy {
    val builder = OkHttpClient.Builder()
        .connectTimeout(DEFAULT_MANIFEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(DEFAULT_MANIFEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(3_000L, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
    if (EmirTvApplication.appContext != null) {
        builder.dns(SmartIpv4Dns(DohDnsProvider.dohDns))
    }
    builder.build()
}

internal fun isLikelyTrailerSource(source: StreamSource, linkSource: String = ""): Boolean {
    val cleanUrl = source.url.trim().lowercase()
    if (cleanUrl.contains("youtube.com") ||
        cleanUrl.contains("youtu.be") ||
        cleanUrl.contains("googlevideo.com")
    ) {
        return true
    }
    val combined = foldTurkishAscii("$linkSource ${source.name}")
    return TRAILER_TEXT_REGEX.containsMatchIn(combined)
}

internal fun isHlsManifestUrl(url: String): Boolean {
    val clean = url.trim().lowercase()
    if (!clean.startsWith("http://") && !clean.startsWith("https://")) return false
    val path = clean.substringBefore('#').substringBefore('?')
    return clean.endsWith("#m3u8") || path.endsWith(".m3u8") || path.contains(".m3u8")
}

internal fun inspectHlsManifestLanguages(
    manifestText: String,
    targetLanguage: SourceSearchLanguage = SourceSearchLanguage.TURKISH,
): HlsManifestLanguages {
    if (!manifestText.contains("#EXTM3U", ignoreCase = true)) return HlsManifestLanguages()
    val audioLangs = linkedSetOf<String>()
    val subLangs = linkedSetOf<String>()
    var hasTargetAudio = false
    var hasTargetSubtitle = false

    for (rawLine in manifestText.lineSequence()) {
        val line = rawLine.trim()
        val match = HLS_MEDIA_LINE_REGEX.matchEntire(line) ?: continue
        val attrs = mutableMapOf<String, String>()
        for (attr in HLS_ATTR_REGEX.findAll(match.groupValues[1])) {
            val key = attr.groupValues[1].uppercase()
            val value = attr.groupValues[3].ifEmpty { attr.groupValues[2].trim('"') }
            attrs[key] = value
        }
        val type = attrs["TYPE"]?.uppercase() ?: continue
        val lang = attrs["LANGUAGE"].orEmpty()
        val name = attrs["NAME"].orEmpty()
        val displayCode = normalizeLanguageDisplayCode(lang) ?: normalizeLanguageDisplayCode(name)
        val matchesTarget = targetLanguage.matchesTag(lang) ||
            targetLanguage.matchesTag(name) ||
            displayCode.equals(targetLanguage.shortLabel, ignoreCase = true)

        when (type) {
            "AUDIO" -> {
                if (displayCode != null) audioLangs += displayCode
                if (matchesTarget) hasTargetAudio = true
            }
            "SUBTITLES" -> {
                if (displayCode != null) subLangs += displayCode
                if (matchesTarget) hasTargetSubtitle = true
            }
        }
    }

    val level = when {
        hasTargetAudio -> TurkishMatchLevel.DUBBED
        hasTargetSubtitle -> TurkishMatchLevel.SUBBED
        else -> null
    }
    val orderedAudio = orderTargetLanguageFirst(audioLangs.toList(), targetLanguage)
    val orderedSubs = orderTargetLanguageFirst(subLangs.toList(), targetLanguage)
    return HlsManifestLanguages(
        audioLanguages = orderedAudio,
        subtitleLanguages = orderedSubs,
        targetLevel = level,
    )
}

internal fun detectTurkishLevelFromHlsManifest(
    manifestText: String,
    targetLanguage: SourceSearchLanguage = SourceSearchLanguage.TURKISH,
): TurkishMatchLevel? = inspectHlsManifestLanguages(manifestText, targetLanguage).targetLevel

internal suspend fun fetchHlsManifestSnippet(
    source: StreamSource,
    timeoutMs: Long = DEFAULT_MANIFEST_TIMEOUT_MS,
    maxBytes: Int = MAX_MANIFEST_SNIPPET_BYTES,
): String? {
    val cleanUrl = source.url.trim().substringBefore('#')
    if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
        !cleanUrl.startsWith("https://", ignoreCase = true)
    ) {
        return null
    }
    val clampedTimeoutMs = timeoutMs.coerceIn(500L, 3_000L)
    val client = if (clampedTimeoutMs == DEFAULT_MANIFEST_TIMEOUT_MS) {
        manifestProbeClient
    } else {
        manifestProbeClient.newBuilder()
            .connectTimeout(clampedTimeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(clampedTimeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(clampedTimeoutMs + 1_000L, TimeUnit.MILLISECONDS)
            .build()
    }
    val requestBuilder = Request.Builder().url(cleanUrl).get()
    source.headers.forEach { (k, v) ->
        if (k.isNotBlank() && v.isNotBlank()) {
            requestBuilder.header(k, v)
        }
    }
    if (source.headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
        requestBuilder.header("User-Agent", "Mozilla/5.0")
    }
    return try {
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(requestBuilder.build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resume(null)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use { res ->
                            if (!res.isSuccessful) return@use null
                            val body = res.body ?: return@use null
                            val output = ByteArrayOutputStream()
                            body.byteStream().use { input ->
                                val buffer = ByteArray(4096)
                                var total = 0
                                while (total < maxBytes && continuation.isActive) {
                                    val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    total += read
                                }
                            }
                            val text = output.toString(Charsets.UTF_8.name())
                            text.takeIf { it.contains("#EXTM3U", ignoreCase = true) }
                        }
                    }.getOrNull()
                    if (continuation.isActive) continuation.resume(result)
                }
            })
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }
}
