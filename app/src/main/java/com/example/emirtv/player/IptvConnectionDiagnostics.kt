package com.example.emirtv.player

import com.example.emirtv.R
import com.example.emirtv.data.local.PlaylistEntity
import com.example.emirtv.data.remote.XtreamCodesClient
import com.example.emirtv.data.remote.XtreamM3uAddress
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.XtreamAccountInfo
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class IptvStatusSeverity {
    OK,
    WARNING,
    ERROR,
}

data class IptvAccountDiagnosis(
    val isBlocking: Boolean,
    val playbackMessage: String?,
    val badgeText: String,
    val severity: IptvStatusSeverity,
)

data class XtreamCredentials(
    val serverUrl: String,
    val username: String,
    val password: String,
)

/**
 * IPTV hesap durumunu (bağlantı limiti, bitiş tarihi, yetki) ve oynatma/yükleme hatalarını
 * son kullanıcının anlayacağı net Türkçe mesajlara çevirir.
 */
object IptvConnectionDiagnostics {
    private const val DIAGNOSIS_TIMEOUT_MS = 4_000L

    fun extractXtreamCredentials(playlist: PlaylistEntity?): XtreamCredentials? {
        if (playlist == null) return null
        if (playlist.type.equals("XTREAM", ignoreCase = true)) {
            val server = playlist.serverUrl?.trim().orEmpty()
            val user = playlist.username?.trim().orEmpty()
            val pass = playlist.password?.trim().orEmpty()
            if (server.isNotEmpty() && user.isNotEmpty() && pass.isNotEmpty()) {
                return XtreamCredentials(server, user, pass)
            }
        }
        if (playlist.type.equals("M3U", ignoreCase = true)) {
            val parsed = XtreamM3uAddress.parse(playlist.url) ?: return null
            return XtreamCredentials(parsed.serverUrl, parsed.username, parsed.password)
        }
        return null
    }

    fun diagnoseAccount(
        info: XtreamAccountInfo,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): IptvAccountDiagnosis {
        val status = info.status.trim()
        val isExpiredByDate = info.expDate != null && info.expDate > 0L && info.expDate < nowEpochSeconds
        if (status.equals("Expired", ignoreCase = true) || isExpiredByDate) {
            return IptvAccountDiagnosis(
                isBlocking = true,
                playbackMessage = AppStrings.get(R.string.diag_expired_msg),
                badgeText = AppStrings.get(R.string.diag_expired_badge),
                severity = IptvStatusSeverity.ERROR,
            )
        }
        if (status.equals("Disabled", ignoreCase = true) ||
            status.equals("Banned", ignoreCase = true) ||
            status.equals("Inactive", ignoreCase = true) ||
            !info.isAuthorized
        ) {
            return IptvAccountDiagnosis(
                isBlocking = true,
                playbackMessage = AppStrings.get(R.string.diag_disabled_msg),
                badgeText = AppStrings.get(R.string.diag_disabled_badge),
                severity = IptvStatusSeverity.ERROR,
            )
        }
        if (info.maxConnections > 0 && info.activeConnections >= info.maxConnections) {
            val count = "${info.activeConnections}/${info.maxConnections}"
            return IptvAccountDiagnosis(
                isBlocking = true,
                playbackMessage = AppStrings.get(R.string.diag_limit_full_count_msg, count),
                badgeText = AppStrings.get(R.string.diag_limit_full_count_badge, count),
                severity = IptvStatusSeverity.WARNING,
            )
        }
        if (info.maxConnections > 0) {
            return IptvAccountDiagnosis(
                isBlocking = false,
                playbackMessage = null,
                badgeText = AppStrings.get(R.string.diag_active_count_badge, info.activeConnections, info.maxConnections),
                severity = IptvStatusSeverity.OK,
            )
        }
        return IptvAccountDiagnosis(
            isBlocking = false,
            playbackMessage = null,
            badgeText = AppStrings.get(R.string.diag_active_badge),
            severity = IptvStatusSeverity.OK,
        )
    }

    fun diagnoseAuthFailure(error: Throwable): IptvAccountDiagnosis {
        val msg = error.message.orEmpty()
        if (msg.contains("HTTP 429", ignoreCase = true) || msg.contains("HTTP 509", ignoreCase = true)) {
            return IptvAccountDiagnosis(
                isBlocking = true,
                playbackMessage = AppStrings.get(R.string.diag_limit_full_msg),
                badgeText = AppStrings.get(R.string.diag_limit_full_badge),
                severity = IptvStatusSeverity.WARNING,
            )
        }
        if (msg.contains("HTTP 401", ignoreCase = true) ||
            msg.contains("HTTP 403", ignoreCase = true) ||
            msg.contains("Kimlik doğrulama", ignoreCase = true) ||
            msg.contains("Authentication", ignoreCase = true) ||
            msg.contains("Invalid", ignoreCase = true) ||
            msg.contains("Unauthorized", ignoreCase = true)
        ) {
            return IptvAccountDiagnosis(
                isBlocking = true,
                playbackMessage = AppStrings.get(R.string.diag_auth_invalid_msg),
                badgeText = AppStrings.get(R.string.diag_auth_invalid_badge),
                severity = IptvStatusSeverity.ERROR,
            )
        }
        if (error is IOException ||
            msg.contains("timeout", ignoreCase = true) ||
            msg.contains("timed out", ignoreCase = true) ||
            msg.contains("Unable to resolve host", ignoreCase = true) ||
            msg.contains("Failed to connect", ignoreCase = true)
        ) {
            return IptvAccountDiagnosis(
                isBlocking = true,
                playbackMessage = AppStrings.get(R.string.diag_server_unreachable_msg),
                badgeText = AppStrings.get(R.string.diag_server_unreachable_badge),
                severity = IptvStatusSeverity.ERROR,
            )
        }
        return IptvAccountDiagnosis(
            isBlocking = false,
            playbackMessage = null,
            badgeText = AppStrings.get(R.string.diag_connect_failed_badge),
            severity = IptvStatusSeverity.ERROR,
        )
    }

    fun diagnoseHttpFailure(
        httpStatusCode: Int?,
        isIptv: Boolean,
        fallbackMessage: String,
    ): String {
        if (httpStatusCode == 429 || httpStatusCode == 509) {
            return AppStrings.get(R.string.diag_limit_full_msg)
        }
        if (!isIptv || httpStatusCode == null) return fallbackMessage
        return when (httpStatusCode) {
            401, 403 -> AppStrings.get(R.string.diag_http_forbidden_msg)
            404, 410 -> AppStrings.get(R.string.diag_http_not_found_msg)
            in 500..599 -> AppStrings.get(R.string.diag_http_server_error_msg, httpStatusCode)
            else -> fallbackMessage
        }
    }

    fun formatExpiryText(expDate: Long?): String? = when (expDate) {
        null -> null
        0L -> AppStrings.get(R.string.diag_expiry_unlimited)
        else -> if (expDate > 0L) {
            val formatted = SimpleDateFormat("dd.MM.yyyy", AppStrings.currentLocale()).format(Date(expDate * 1000L))
            AppStrings.get(R.string.diag_expiry_date, formatted)
        } else null
    }

    suspend fun diagnosePlaybackFailure(
        playlist: PlaylistEntity?,
        httpStatusCode: Int?,
        isIptv: Boolean,
        fallbackMessage: String,
        authenticate: suspend (String, String, String, Long?) -> Result<XtreamAccountInfo> =
            { server, user, pass, timeout -> XtreamCodesClient.authenticate(server, user, pass, timeout) },
    ): String {
        val creds = extractXtreamCredentials(playlist)
        if (creds != null) {
            val result = authenticate(creds.serverUrl, creds.username, creds.password, DIAGNOSIS_TIMEOUT_MS)
            result.onSuccess { info ->
                val accountDiagnosis = diagnoseAccount(info)
                if (accountDiagnosis.isBlocking && !accountDiagnosis.playbackMessage.isNullOrBlank()) {
                    return accountDiagnosis.playbackMessage
                }
            }.onFailure { err ->
                val authDiagnosis = diagnoseAuthFailure(err)
                if (authDiagnosis.isBlocking && !authDiagnosis.playbackMessage.isNullOrBlank()) {
                    return authDiagnosis.playbackMessage
                }
            }
        }
        return diagnoseHttpFailure(httpStatusCode, isIptv, fallbackMessage)
    }

    suspend fun diagnoseXtreamEmptyOrLoadFailure(
        serverUrl: String,
        username: String,
        password: String,
        authenticate: suspend (String, String, String, Long?) -> Result<XtreamAccountInfo> =
            { server, user, pass, timeout -> XtreamCodesClient.authenticate(server, user, pass, timeout) },
    ): String? {
        val result = authenticate(serverUrl, username, password, DIAGNOSIS_TIMEOUT_MS)
        result.onSuccess { info ->
            val diagnosis = diagnoseAccount(info)
            if (diagnosis.isBlocking) return diagnosis.playbackMessage
        }.onFailure { err ->
            val diagnosis = diagnoseAuthFailure(err)
            if (diagnosis.isBlocking) return diagnosis.playbackMessage
        }
        return null
    }
}
