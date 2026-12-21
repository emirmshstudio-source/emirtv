package com.example.emirtv.util

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class ParsedXtreamCredentials(
    val serverUrl: String,
    val username: String,
    val password: String,
    val suggestedName: String,
)

sealed class ParsedIptvClipboard {
    data class Xtream(val credentials: ParsedXtreamCredentials) : ParsedIptvClipboard()
    data class M3u(val url: String, val suggestedName: String) : ParsedIptvClipboard()
}

/**
 * M3U ve Xtream IPTV girişlerini basitleştiren akıllı ayrıştırıcı:
 * - Boş bırakılan liste adı için sunucu alan adından okunaklı ad üretir.
 * - `get.php?username=...&password=...` linklerinden Xtream bilgilerini ayıklar.
 * - WhatsApp/Telegram'dan çok satırlı yapıştırılan Xtream mesajlarını otomatik çözer.
 */
object IptvInputParser {
    private val ignoredHostPrefixes = setOf("www", "m", "tv", "iptv", "line", "panel", "cdn", "live", "stream", "app", "api", "my")
    private val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val urlInTextRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val userLabelRegex = Regex(
        """(?iu)(?:^|\n)\s*(?:kullan[ıiİ]c[ıiİ](?:\s*ad[ıiİ])?|user(?:name)?|login|k\.?\s*ad[ıiİ])\s*[:=\-]\s*([^\s\r\n]+)"""
    )
    private val passLabelRegex = Regex(
        """(?iu)(?:^|\n)\s*(?:[ŞşSs]ifre|pass(?:word)?|parola|pwd)\s*[:=\-]\s*([^\s\r\n]+)"""
    )
    private val serverLabelRegex = Regex(
        """(?iu)(?:^|\n)\s*(?:sunucu(?:\s*adresi)?|server(?:\s*url)?|host|url|portal|dns)\s*[:=\-]\s*([^\s\r\n]+)"""
    )

    fun isValidHttpUrl(url: String): Boolean {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return false
        }
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return false
        return host == "localhost" || host.contains('.') || host.contains(':')
    }

    fun suggestPlaylistName(
        urlOrServer: String,
        fallback: String = AppStrings.get(R.string.qr_default_playlist_name),
    ): String {
        val normalized = normalizeIptvUrl(urlOrServer)
        if (normalized.isBlank()) return fallback
        val host = runCatching { URI(normalized).host }.getOrNull()?.trim()?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() } ?: return fallback
        if (host == "localhost" || ipv4Regex.matches(host) || host.contains(':')) {
            return fallback
        }
        val parts = host.split('.').filter { it.isNotBlank() }
        val meaningful = when {
            parts.size >= 3 && parts.first() in ignoredHostPrefixes -> parts[1]
            parts.size >= 2 -> parts.firstOrNull { it !in ignoredHostPrefixes } ?: parts.first()
            else -> parts.firstOrNull()
        }?.trim().orEmpty()
        if (meaningful.length < 2) return fallback
        return meaningful.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(AppStrings.currentLocale()) else ch.toString()
        }
    }

    /**
     * `http://host:8080/get.php?username=foo&password=bar&type=m3u_plus` gibi bir M3U linkinden
     * Xtream Codes sunucu, kullanıcı adı ve şifre bilgilerini ayıklar.
     */
    fun parseXtreamFromUrl(rawUrl: String): ParsedXtreamCredentials? {
        val normalized = normalizeIptvUrl(rawUrl)
        if (!normalized.startsWith("http://", ignoreCase = true) &&
            !normalized.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        val rawQuery = uri.rawQuery?.takeIf { it.isNotBlank() } ?: return null
        val params = parseQueryParams(rawQuery)
        val user = params["username"]?.takeIf { it.isNotBlank() } ?: return null
        val pass = params["password"]?.takeIf { it.isNotBlank() } ?: return null

        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: "http"
        val portSuffix = if (uri.port > 0) ":${uri.port}" else ""
        val serverUrl = "$scheme://$host$portSuffix"
        return ParsedXtreamCredentials(
            serverUrl = serverUrl,
            username = user,
            password = pass,
            suggestedName = suggestPlaylistName(serverUrl, fallback = "Xtream IPTV"),
        )
    }

    /**
     * Panodan yapıştırılan tek satırlık URL veya çok satırlı Xtream hesap metnini ayrıştırır.
     */
    fun parseClipboardInput(rawText: String): ParsedIptvClipboard? {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return null

        // 1) Önce metin içinde get.php / player_api.php tarzı tam Xtream linki var mı bak
        val firstUrl = urlInTextRegex.find(trimmed)?.value?.trimEnd('.', ',', ';', ')')
        if (firstUrl != null) {
            parseXtreamFromUrl(firstUrl)?.let { return ParsedIptvClipboard.Xtream(it) }
        }

        // 2) Çok satırlı WhatsApp/Telegram Xtream mesajı (Sunucu + Kullanıcı + Şifre)
        val labeledUser = userLabelRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        val labeledPass = passLabelRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        val labeledServer = serverLabelRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: firstUrl
        if (!labeledUser.isNullOrBlank() && !labeledPass.isNullOrBlank() && !labeledServer.isNullOrBlank()) {
            val cleanServer = normalizeIptvUrl(labeledServer).trimEnd('/')
            if (cleanServer.startsWith("http://", ignoreCase = true) ||
                cleanServer.startsWith("https://", ignoreCase = true)
            ) {
                return ParsedIptvClipboard.Xtream(
                    ParsedXtreamCredentials(
                        serverUrl = cleanServer,
                        username = labeledUser,
                        password = labeledPass,
                        suggestedName = suggestPlaylistName(cleanServer, fallback = "Xtream IPTV"),
                    )
                )
            }
        }

        // 3) Doğrudan M3U / HTTP bağlantısı
        val candidateUrl = firstUrl ?: trimmed
        val normalized = normalizeIptvUrl(candidateUrl)
        if (isValidHttpUrl(normalized)) {
            return ParsedIptvClipboard.M3u(
                url = normalized,
                suggestedName = suggestPlaylistName(
                    normalized,
                    fallback = AppStrings.get(R.string.qr_default_playlist_name),
                ),
            )
        }
        return null
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val key = decodePart(pair.substring(0, eqIdx)).lowercase(Locale.ROOT)
            val value = decodePart(pair.substring(eqIdx + 1))
            if (key.isNotBlank()) map[key] = value
        }
        return map
    }

    private fun decodePart(raw: String): String =
        runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8.name()) }.getOrDefault(raw)
}
