package com.example.emirtv.util

import java.net.URI

object NetworkLogSanitizer {

    private val SENSITIVE_QUERY_KEYS = setOf(
        "token", "auth", "password", "pass", "pwd", "user", "username",
        "key", "apikey", "api_key", "secret", "signature", "sig", "hash", "session"
    )

    private val SENSITIVE_HEADER_KEYS = setOf(
        "authorization", "proxy-authorization", "cookie", "set-cookie",
        "token", "x-auth-token", "x-user-token", "x-api-key", "api-key",
        "referer", "referrer"
    )

    private val SAFE_HEADER_VALUE_KEYS = setOf(
        "accept", "accept-encoding", "accept-language", "user-agent", "origin", "range",
        "sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform",
        "sec-fetch-site", "sec-fetch-mode", "sec-fetch-dest"
    )

    /**
     * URL içindeki token, parola ve kullanıcı adı gibi hassas parametreleri maskeler (***).
     * Ayrıca URL authority içinde yer alan kullanıcı adı ve parolayı (user:pass@host) maskeler.
     */
    fun sanitizeUrl(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return ""
        return try {
            var sanitized = rawUrl
            val uri = URI(rawUrl)
            
            // Authority içindeki user:pass bilgisini maskele
            val userInfo = uri.rawUserInfo
            if (!userInfo.isNullOrBlank()) {
                sanitized = sanitized.replace(userInfo, "***:***")
            }

            val query = uri.rawQuery
            if (query != null) {
                val sanitizedQuery = query.split("&").joinToString("&") { param ->
                    val parts = param.split("=", limit = 2)
                    val key = parts[0].trim()
                    if (parts.size == 2 && isSensitiveKey(key)) {
                        "$key=***"
                    } else {
                        param
                    }
                }
                val uriWithoutQuery = sanitized.substringBefore("?")
                val fragment = if (uri.rawFragment != null) "#${uri.rawFragment}" else ""
                sanitized = "$uriWithoutQuery?$sanitizedQuery$fragment"
            }
            sanitized
        } catch (_: Exception) {
            // Eğer URI parse edilemezse en azından şema ve host seviyesinde kesme yap
            extractSchemeAndHostFallback(rawUrl) + "?***"
        }
    }

    /**
     * URL'den yalnız şema ve sunucu adresini (scheme://host:port) çeker, path ve query'yi temizler.
     * Bu sayede Xtream /live/user/pass/ path parametreleri veya tokenlar asla sızmaz.
     */
    fun toSafeHostOnly(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return "unknown-host"
        return try {
            val uri = URI(rawUrl)
            val scheme = uri.scheme ?: "http"
            val host = uri.host
            if (host != null) {
                val portPart = if (uri.port != -1 && uri.port != 80 && uri.port != 443) ":${uri.port}" else ""
                "$scheme://$host$portPart"
            } else {
                extractSchemeAndHostFallback(rawUrl)
            }
        } catch (_: Exception) {
            extractSchemeAndHostFallback(rawUrl)
        }
    }

    /**
     * Authorization, Cookie, Token gibi hassas başlık değerlerini [REDACTED] ile maskeler.
     */
    fun sanitizeHeaders(headers: Map<String, Any?>?): Map<String, String> {
        if (headers.isNullOrEmpty()) return emptyMap()
        val sanitized = mutableMapOf<String, String>()
        for ((key, value) in headers) {
            val strValue = value?.toString() ?: ""
            val normalizedKey = key.lowercase()
            if (SENSITIVE_HEADER_KEYS.contains(normalizedKey)) {
                sanitized[key] = "[REDACTED]"
            } else if (SAFE_HEADER_VALUE_KEYS.contains(normalizedKey)) {
                sanitized[key] = strValue
            } else {
                sanitized[key] = "[PRESENT]"
            }
        }
        return sanitized
    }

    /**
     * HTTP hata durumları için Logcat'e yazdırılacak güvenli hata mesajı oluşturur.
     * Kural gereği URL path ve query kaydedilmez, yalnız şema ve hostname yazılır.
     * Response body Logcat'e yazılmaz.
     */
    fun formatHttpError(responseCode: Int, rawUrl: String?): String {
        val safeHost = toSafeHostOnly(rawUrl)
        return "HTTP Error $responseCode on Host: $safeHost"
    }

    private fun extractSchemeAndHostFallback(rawUrl: String): String {
        val scheme = if (rawUrl.contains("://")) rawUrl.substringBefore("://") else "http"
        val afterScheme = if (rawUrl.contains("://")) rawUrl.substringAfter("://") else rawUrl
        val hostPart = afterScheme.substringBefore("/").substringBefore("?").substringBefore("#")
        return if (hostPart.isNotBlank()) "$scheme://$hostPart" else "unknown-host"
    }

    private fun isSensitiveKey(key: String): Boolean {
        val lower = key.lowercase()
        return SENSITIVE_QUERY_KEYS.any { lower == it || lower.contains("pass") || lower.contains("token") || lower.contains("secret") }
    }
}
