package com.example.emirtv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.example.emirtv.model.Channel
import java.io.IOException

object PlaybackRetryPolicy {

    const val MAX_AUTO_RETRY_COUNT = 3
    const val AUTO_RETRY_DELAY_MS = 2000L
    const val MAX_LIVE_RECOVERY_COUNT = 3

    /** Film/Dizi veya doğrudan .mp4/.mkv akışı olmayan kanalları canlı yayın sayar. */
    fun isLiveChannel(channel: Channel?): Boolean {
        val ch = channel ?: return false
        val cat = ch.category
        val url = ch.streamUrl
        val isVod = cat == "Filmler" || cat == "Diziler" ||
            url.endsWith(".mp4", ignoreCase = true) ||
            url.endsWith(".mkv", ignoreCase = true)
        return !isVod
    }

    /**
     * Oynatıcının canlı akış penceresinin gerisinde kalıp kalmadığını belirler.
     * (ERROR_CODE_BEHIND_LIVE_WINDOW veya BehindLiveWindowException)
     */
    fun isBehindLiveWindow(error: PlaybackException): Boolean {
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            return true
        }
        var current: Throwable? = error
        while (current != null) {
            if (current.javaClass.simpleName == "BehindLiveWindowException") {
                return true
            }
            current = current.cause
        }
        return false
    }

    /**
     * Hata türüne ve HTTP durum koduna göre otomatik tekrar deneme (auto-retry)
     * yapılıp yapılmayacağına karar verir.
     *
     * Kurallar (EMIRTV_UYARLAMA_PLANI):
     * 1. 401, 403, 404 ve 410 gibi kalıcı istemci/yetki/bulunamadı hataları kesinlikle tekrar denenmez.
     *    Kullanıcıya/geliştiriciye anında hata durumu bildirilir.
     * 2. Yalnızca geçici I/O hataları, bağlantı kopmaları, zaman aşımları veya 5xx sunucu hataları
     *    MAX_AUTO_RETRY_COUNT (3) sınırına kadar tekrar denenir.
     */
    fun shouldRetry(error: PlaybackException, currentRetryCount: Int): Boolean {
        if (currentRetryCount >= MAX_AUTO_RETRY_COUNT) {
            return false
        }

        val httpStatusCode = extractHttpStatusCode(error)
        if (httpStatusCode != null) {
            return isTransientHttpStatus(httpStatusCode)
        }

        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> hasIOExceptionCause(error)
            else -> false
        }
    }

    /**
     * Media3 yükleyicisinin Player.Listener'a ulaşmadan önce yaptığı iç tekrarları da aynı
     * HTTP kurallarıyla sınırlar. Kalıcı HTTP cevapları ilk yanıtta terminal kabul edilir.
     */
    @OptIn(UnstableApi::class)
    fun createLoadErrorHandlingPolicy(
        isPlaybackActive: () -> Boolean = { true }
    ): LoadErrorHandlingPolicy {
        return object : DefaultLoadErrorHandlingPolicy() {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                val defaultDelayMs = super.getRetryDelayMsFor(loadErrorInfo)
                return applyHttpRetryOverride(
                    error = loadErrorInfo.exception,
                    defaultDelayMs = defaultDelayMs,
                    dataType = loadErrorInfo.mediaLoadData.dataType,
                    errorCount = loadErrorInfo.errorCount,
                    isPlaybackActive = isPlaybackActive(),
                )
            }

            override fun getMinimumLoadableRetryCount(dataType: Int): Int {
                return if (dataType == C.DATA_TYPE_MEDIA && isPlaybackActive()) 3 else 1
            }
        }
    }

    @OptIn(UnstableApi::class)
    internal fun applyHttpRetryOverride(
        error: Throwable?,
        defaultDelayMs: Long,
        dataType: Int = C.DATA_TYPE_UNKNOWN,
        errorCount: Int = 1,
        isPlaybackActive: Boolean = true,
    ): Long {
        val responseCode = extractHttpStatusCode(error)
            ?: return if (isPlaybackActive) defaultDelayMs else C.TIME_UNSET
        // Yetki/engel/kaldırılmış yanıtlar (401/403/410) içeride sessiz tekrar yapmaz
        if (responseCode == 401 || responseCode == 403 || responseCode == 410) {
            return C.TIME_UNSET
        }
        // Ana playlist (.m3u8 manifest) kalıcı hata verirse hemen sonlandır
        if (dataType == C.DATA_TYPE_MANIFEST) {
            return if (isTransientHttpStatus(responseCode) && isPlaybackActive) defaultDelayMs else C.TIME_UNSET
        }
        // Canlı video parçaları (segments) yalnızca yayın oynarken tekil 404/5xx hatalarında sessizce toparlar;
        // yayın henüz başlamadıysa dışarıdaki hızlı yeniden bağlanma katmanı tek merkezden yönetir.
        if (dataType == C.DATA_TYPE_MEDIA) {
            if (!isPlaybackActive) return C.TIME_UNSET
            return if (errorCount <= 3) {
                if (defaultDelayMs > 0L) defaultDelayMs else 1000L
            } else {
                C.TIME_UNSET
            }
        }
        return if (isTransientHttpStatus(responseCode)) defaultDelayMs else C.TIME_UNSET
    }

    /**
     * PlaybackException veya onun kök neden zinciri (cause chain) içinden
     * HTTP durum kodunu (örn. 403, 404, 500) çıkarır.
     */
    fun extractHttpStatusCode(error: Throwable?): Int? {
        var current: Throwable? = error
        while (current != null) {
            if (current is HttpDataSource.InvalidResponseCodeException) {
                return current.responseCode
            }
            current = current.cause
        }
        return null
    }

    private fun isTransientHttpStatus(responseCode: Int): Boolean {
        return responseCode == 408 || responseCode == 429 || responseCode in 500..599
    }

    private fun hasIOExceptionCause(error: Throwable?): Boolean {
        var current = error
        while (current != null) {
            if (current is IOException) return true
            current = current.cause
        }
        return false
    }
}
