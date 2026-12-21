package com.example.emirtv.player.network

import com.example.emirtv.BuildConfig
import java.net.URI
import java.util.TreeMap

object RequestHeaderPolicy {

    val DEFAULT_PLAYER_USER_AGENT: String = "EmirTV/${BuildConfig.VERSION_NAME} (Linux; Android TV)"

    private val CHROME_VERSION_REGEX = Regex("(?:Chrome|Chromium)/(\\d+)", RegexOption.IGNORE_CASE)

    private val SENSITIVE_REDIRECT_HEADERS = setOf(
        "authorization", "proxy-authorization", "cookie", "set-cookie", "token",
        "x-auth-token", "x-user-token", "x-api-key", "api-key"
    )

    /**
     * Verilen özel başlıklar ve User-Agent ile tutarlı, tekilleştirilmiş request başlıkları üretir.
     *
     * Kurallar:
     * 1. M3U / Kanal kaynağından gelen açık başlıklar varsayılan başlıkları ezer.
     * 2. Başlık anahtarları büyük/küçük harf duyarsız tekilleştirilir.
     * 3. Chrome User-Agent ise: Sürüm UA'dan çıkarılır ve uyumlu Client Hint (Sec-CH-UA) başlıkları üretilir.
     * 4. Chrome olmayan User-Agent ise: Kesinlikle Chrome Client Hint (Sec-CH-UA-*) başlıkları üretilmez.
     */
    fun buildHeaders(
        customHeaders: Map<String, String> = emptyMap(),
        userAgent: String? = null
    ): Map<String, String> {
        // Büyük/küçük harf duyarsız tekilleştirme için TreeMap(CASE_INSENSITIVE_ORDER)
        val normalizedCustom = TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER)
        normalizedCustom.putAll(customHeaders)

        val effectiveUa = normalizedCustom["User-Agent"]?.takeIf { it.isNotBlank() }
            ?: userAgent?.takeIf { it.isNotBlank() }
            ?: ""

        val result = TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER)

        // Temel varsayılanlar
        result["Accept"] = "*/*"
        result["Accept-Language"] = "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7"

        if (effectiveUa.isNotBlank()) {
            result["User-Agent"] = effectiveUa
        }

        val chromeMajorVersion = extractChromeMajorVersion(effectiveUa)
        if (isChromeUserAgent(effectiveUa) && chromeMajorVersion != null) {
            val isAndroid = effectiveUa.contains("Android", ignoreCase = true)
            val isWindows = effectiveUa.contains("Windows", ignoreCase = true)
            val isMac = effectiveUa.contains("Macintosh", ignoreCase = true) || effectiveUa.contains("Mac OS", ignoreCase = true)

            result["Sec-CH-UA"] = "\"Not A(Brand\";v=\"8\", \"Chromium\";v=\"$chromeMajorVersion\", \"Google Chrome\";v=\"$chromeMajorVersion\""
            result["Sec-CH-UA-Mobile"] = if (isAndroid) "?1" else "?0"
            result["Sec-CH-UA-Platform"] = when {
                isWindows -> "\"Windows\""
                isMac -> "\"macOS\""
                else -> "\"Android\""
            }
        }

        // M3U / Kanal tarafından sağlanan özel başlıklar varsayılanları ezer.
        // Geçersiz bir adı/değeri dönüştürmek yerine başlığın tamamını reddetmek gerekir.
        for ((key, value) in normalizedCustom) {
            val cleanKey = key.trim()
            val cleanValue = value.trim()
            val invalidKey = cleanKey.isBlank() || cleanKey.any { it <= ' ' || it == ':' || it.code >= 127 }
            val invalidValue = cleanValue.isBlank() || cleanValue.any {
                it == '\r' || it == '\n' || it.code == 127 || (it.code < 32 && it != '\t')
            }
            if (!invalidKey && !invalidValue) result[cleanKey] = cleanValue
        }

        return result
    }

    /**
     * User-Agent'ın Chrome / Chromium tabanlı bir tarayıcı profili olup olmadığını doğrular.
     * EmirTV, VLC, ExoPlayer, Safari gibi oynatıcılar için false döner.
     */
    fun isChromeUserAgent(userAgent: String): Boolean {
        if (userAgent.isBlank()) return false
        val lower = userAgent.lowercase()
        // Belirgin oynatıcılar
        if (lower.contains("emirtv") || lower.contains("vlc") || lower.contains("exoplayer")) {
            return false
        }
        // Safari (Chrome içermeyen)
        if (lower.contains("safari") && !lower.contains("chrome") && !lower.contains("chromium")) {
            return false
        }
        return lower.contains("chrome") || lower.contains("chromium")
    }

    /**
     * User-Agent dizesinden ana Chrome sürümünü (örneğin "132") çıkarır.
     */
    fun extractChromeMajorVersion(userAgent: String): String? {
        val match = CHROME_VERSION_REGEX.find(userAgent)
        return match?.groupValues?.get(1)
    }

    /**
     * Yönlendirme (redirect) sırasında hassas başlıkların (Authorization, Cookie vb.)
     * yeni hedef URL'ye taşınmasının güvenli olup olmadığını belirler. Yalnız aynı origin
     * (şema + host + etkin port) hassas başlıkları koruyabilir.
     */
    fun shouldStripSensitiveHeadersOnRedirect(originalUrl: String, redirectUrl: String): Boolean {
        return try {
            val origin = URI(originalUrl)
            val target = URI(redirectUrl)
            val originScheme = origin.scheme?.lowercase() ?: return true
            val targetScheme = target.scheme?.lowercase() ?: return true
            val originHost = origin.host?.lowercase() ?: return true
            val targetHost = target.host?.lowercase() ?: return true

            originScheme != targetScheme ||
                originHost != targetHost ||
                effectivePort(origin) != effectivePort(target)
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Yönlendirmede hedef hosta göre başlık kümesini filtreler.
     */
    fun filterHeadersForRedirect(
        headers: Map<String, String>,
        originalUrl: String,
        redirectUrl: String
    ): Map<String, String> {
        if (!shouldStripSensitiveHeadersOnRedirect(originalUrl, redirectUrl)) {
            return headers
        }
        return headers.filterKeys { key ->
            !SENSITIVE_REDIRECT_HEADERS.contains(key.lowercase())
        }
    }

    private fun effectivePort(uri: URI): Int {
        if (uri.port != -1) return uri.port
        return when (uri.scheme?.lowercase()) {
            "http" -> 80
            "https" -> 443
            else -> -1
        }
    }
}
