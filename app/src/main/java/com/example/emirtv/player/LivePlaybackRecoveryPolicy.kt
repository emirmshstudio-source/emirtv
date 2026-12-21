package com.example.emirtv.player

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings

enum class LiveRecoveryTrigger {
    STARTUP_TIMEOUT,
    STARTUP_STUTTER,
    BUFFERING_FREEZE,
    MID_STREAM_STUTTER,
    SILENT_FREEZE,
    VIDEO_ONLY_FREEZE,
    STREAM_ENDED,
    BEHIND_LIVE_WINDOW,
    PLAYER_ERROR,
}

sealed class LiveRecoveryDecision {
    data class ReconnectCurrent(
        val delayMs: Long,
        val attempt: Int,
        val maxAttempts: Int,
        val statusMessage: String,
        val liveEdgeOnly: Boolean = false,
    ) : LiveRecoveryDecision()

    data class FallbackNextSource(
        val statusMessage: String,
    ) : LiveRecoveryDecision()

    data class RefreshDynamicStream(
        val statusMessage: String,
    ) : LiveRecoveryDecision()

    data class Fail(
        val errorMessage: String,
    ) : LiveRecoveryDecision()
}

/**
 * Canlı TV yayınları (IPTV + eklenti canlı yayınları) için tek merkezli kurtarma karar motoru.
 *
 * Kademeli akış:
 * 1. Aynı kaynakta artan bekleme (backoff) ile temiz yeniden bağlanma:
 *    - IPTV canlı: 3 deneme (0.5 sn -> 1.0 sn -> 1.5 sn), 60 sn sağlıklı akışta sıfırlanır;
 *      ilk açılışta hiç görüntü gelmeden zaman aşımında (STARTUP_TIMEOUT) en fazla 1 tekrar (~16 sn);
 *      kronik sık takılmada (MID_STREAM_STUTTER) yedek kaynak varsa doğrudan yedeğe geçer.
 *    - Eklenti canlı: yayın daha önce sorunsuz açıldıysa anlık donmalarda 1 hızlı tazeleme,
 *      akış sonu (STATE_ENDED) durumunda 3 deneme; ilk açılış ölü kaynakta vakit kaybetmeden yedeğe geçer.
 * 2. Alternatif kaynak / diğer canlı TV eklentileri yedeği.
 * 3. Dinamik sağlayıcı bağlantısı yenileme.
 * 4. Temiz ve açıklayıcı hata durumu.
 */
object LivePlaybackRecoveryPolicy {
    const val LIVE_STARTUP_TIMEOUT_MS = 8_000L
    const val LIVE_BUFFERING_FREEZE_TIMEOUT_MS = 8_000L
    const val HEALTHY_PLAYBACK_RESET_MS = IptvReconnectPolicy.HEALTHY_PLAYBACK_RESET_MS

    const val IPTV_MAX_RECONNECTS = IptvReconnectPolicy.MAX_RECONNECTS
    const val IPTV_STARTUP_TIMEOUT_MAX_RECONNECTS = 1
    const val PLUGIN_MID_STREAM_SOFT_RECONNECTS = 1
    const val PLUGIN_ENDED_MAX_RECOVERIES = PlaybackRetryPolicy.MAX_LIVE_RECOVERY_COUNT

    const val FAST_STUTTER_WINDOW_MS = 10_000L
    const val FAST_STUTTER_THRESHOLD = 3
    const val CHRONIC_STUTTER_WINDOW_MS = 45_000L
    const val CHRONIC_STUTTER_THRESHOLD = 4

    private val BACKOFF_DELAYS_MS = longArrayOf(500L, 1_000L, 1_500L)

    /**
     * İki katmanlı canlı takılma algılaması:
     * - Hızlı takılma (eklenti canlı): son 10 sn içinde 3+ donma.
     * - Kronik takılma (IPTV + eklenti canlı): son 45 sn içinde 4+ donma
     *   (her 5 sn'de bir veya 10 sn'de bir tekrarlanan izlenemez donmaları yakalar;
     *   tek tük Wi-Fi dalgalanmalarında yanlış kesinti yapmaz).
     */
    fun shouldTriggerMidStreamStutter(
        timestamps: List<Long>,
        nowMs: Long,
        isIptvLive: Boolean,
    ): Boolean {
        val chronicCount = timestamps.count { nowMs - it in 0L..CHRONIC_STUTTER_WINDOW_MS }
        if (chronicCount >= CHRONIC_STUTTER_THRESHOLD) {
            return true
        }
        if (IptvReconnectPolicy.shouldInterruptOnBriefMidStreamStutter(isIptvLive)) {
            val fastCount = timestamps.count { nowMs - it in 0L..FAST_STUTTER_WINDOW_MS }
            if (fastCount >= FAST_STUTTER_THRESHOLD) {
                return true
            }
        }
        return false
    }

    fun backoffDelayMs(attempt: Int): Long {
        if (attempt <= 1) return BACKOFF_DELAYS_MS[0]
        return BACKOFF_DELAYS_MS[(attempt - 1).coerceAtMost(BACKOFF_DELAYS_MS.lastIndex)]
    }

    fun decide(
        trigger: LiveRecoveryTrigger,
        isIptvLive: Boolean,
        hasRenderedFirstFrame: Boolean,
        canReconnectCurrent: Boolean,
        reconnectAttemptsUsed: Int,
        hasAlternativeSources: Boolean,
        canRefreshDynamicStream: Boolean,
        canRetryPluginError: Boolean = false,
        canRecoverLiveWindow: Boolean = false,
        terminalErrorMessage: String = defaultErrorMessage(trigger),
    ): LiveRecoveryDecision {
        if (isIptvLive) {
            return decideIptv(
                trigger = trigger,
                canReconnectCurrent = canReconnectCurrent,
                reconnectAttemptsUsed = reconnectAttemptsUsed,
                hasAlternativeSources = hasAlternativeSources,
                terminalErrorMessage = terminalErrorMessage,
            )
        }
        return decidePluginLive(
            trigger = trigger,
            hasRenderedFirstFrame = hasRenderedFirstFrame,
            reconnectAttemptsUsed = reconnectAttemptsUsed,
            hasAlternativeSources = hasAlternativeSources,
            canRefreshDynamicStream = canRefreshDynamicStream,
            canRetryPluginError = canRetryPluginError,
            canRecoverLiveWindow = canRecoverLiveWindow,
            terminalErrorMessage = terminalErrorMessage,
        )
    }

    private fun decideIptv(
        trigger: LiveRecoveryTrigger,
        canReconnectCurrent: Boolean,
        reconnectAttemptsUsed: Int,
        hasAlternativeSources: Boolean,
        terminalErrorMessage: String,
    ): LiveRecoveryDecision {
        // Kronik sık takılmada (45 sn'de 4+ donma) yedek kaynak varsa aynı bozuk adreste oyalanmadan yedeğe geç.
        if (trigger == LiveRecoveryTrigger.MID_STREAM_STUTTER && hasAlternativeSources) {
            return LiveRecoveryDecision.FallbackNextSource(AppStrings.get(R.string.recovery_stutter_fallback))
        }
        val maxAttempts = if (trigger == LiveRecoveryTrigger.STARTUP_TIMEOUT) {
            IPTV_STARTUP_TIMEOUT_MAX_RECONNECTS
        } else {
            IPTV_MAX_RECONNECTS
        }
        if (canReconnectCurrent && reconnectAttemptsUsed < maxAttempts) {
            val attempt = reconnectAttemptsUsed + 1
            return LiveRecoveryDecision.ReconnectCurrent(
                delayMs = if (trigger == LiveRecoveryTrigger.BEHIND_LIVE_WINDOW && attempt == 1) 0L else backoffDelayMs(attempt),
                attempt = attempt,
                maxAttempts = maxAttempts,
                statusMessage = reconnectStatusMessage(trigger, attempt, maxAttempts),
                liveEdgeOnly = false,
            )
        }
        if (hasAlternativeSources) {
            return LiveRecoveryDecision.FallbackNextSource(AppStrings.get(R.string.recovery_searching_backup))
        }
        return LiveRecoveryDecision.Fail(terminalErrorMessage)
    }

    private fun decidePluginLive(
        trigger: LiveRecoveryTrigger,
        hasRenderedFirstFrame: Boolean,
        reconnectAttemptsUsed: Int,
        hasAlternativeSources: Boolean,
        canRefreshDynamicStream: Boolean,
        canRetryPluginError: Boolean,
        canRecoverLiveWindow: Boolean,
        terminalErrorMessage: String,
    ): LiveRecoveryDecision {
        if (trigger == LiveRecoveryTrigger.BEHIND_LIVE_WINDOW && canRecoverLiveWindow) {
            val attempt = reconnectAttemptsUsed + 1
            return LiveRecoveryDecision.ReconnectCurrent(
                delayMs = 0L,
                attempt = attempt,
                maxAttempts = PLUGIN_ENDED_MAX_RECOVERIES,
                statusMessage = AppStrings.get(R.string.recovery_catching_live_edge),
                liveEdgeOnly = true,
            )
        }

        if (trigger == LiveRecoveryTrigger.STREAM_ENDED) {
            if (reconnectAttemptsUsed < PLUGIN_ENDED_MAX_RECOVERIES) {
                val attempt = reconnectAttemptsUsed + 1
                return LiveRecoveryDecision.ReconnectCurrent(
                    delayMs = backoffDelayMs(attempt),
                    attempt = attempt,
                    maxAttempts = PLUGIN_ENDED_MAX_RECOVERIES,
                    statusMessage = reconnectStatusMessage(trigger, attempt, PLUGIN_ENDED_MAX_RECOVERIES),
                    liveEdgeOnly = true,
                )
            }
            return fallbackOrRefreshOrFail(
                hasAlternativeSources,
                canRefreshDynamicStream,
                AppStrings.get(R.string.recovery_stream_ended),
            )
        }

        // Çalışmakta olan eklenti canlı yayınında anlık donma: çalışan kaynağı hemen çöpe atmadan
        // önce 1 kez hızlı tazeleme (yeniden bağlantı) dene; toparlanmazsa yedeğe geç.
        val isMidStreamFreeze = hasRenderedFirstFrame && (
            trigger == LiveRecoveryTrigger.BUFFERING_FREEZE ||
                trigger == LiveRecoveryTrigger.SILENT_FREEZE ||
                trigger == LiveRecoveryTrigger.VIDEO_ONLY_FREEZE
            )
        if (isMidStreamFreeze && reconnectAttemptsUsed < PLUGIN_MID_STREAM_SOFT_RECONNECTS) {
            val attempt = reconnectAttemptsUsed + 1
            return LiveRecoveryDecision.ReconnectCurrent(
                delayMs = backoffDelayMs(attempt),
                attempt = attempt,
                maxAttempts = PLUGIN_MID_STREAM_SOFT_RECONNECTS,
                statusMessage = reconnectStatusMessage(trigger, attempt, PLUGIN_MID_STREAM_SOFT_RECONNECTS),
                liveEdgeOnly = false,
            )
        }

        if (trigger == LiveRecoveryTrigger.PLAYER_ERROR) {
            if (hasAlternativeSources) {
                return if (!hasRenderedFirstFrame || !canRetryPluginError) {
                    LiveRecoveryDecision.FallbackNextSource(AppStrings.get(R.string.recovery_switching_backup))
                } else {
                    val attempt = reconnectAttemptsUsed + 1
                    LiveRecoveryDecision.ReconnectCurrent(
                        delayMs = backoffDelayMs(attempt),
                        attempt = attempt,
                        maxAttempts = PlaybackRetryPolicy.MAX_AUTO_RETRY_COUNT,
                        statusMessage = reconnectStatusMessage(trigger, attempt, PlaybackRetryPolicy.MAX_AUTO_RETRY_COUNT),
                        liveEdgeOnly = false,
                    )
                }
            }
            if (canRefreshDynamicStream) {
                return LiveRecoveryDecision.RefreshDynamicStream(AppStrings.get(R.string.recovery_refreshing_connection))
            }
            if (canRetryPluginError) {
                val attempt = reconnectAttemptsUsed + 1
                return LiveRecoveryDecision.ReconnectCurrent(
                    delayMs = backoffDelayMs(attempt),
                    attempt = attempt,
                    maxAttempts = PlaybackRetryPolicy.MAX_AUTO_RETRY_COUNT,
                    statusMessage = reconnectStatusMessage(trigger, attempt, PlaybackRetryPolicy.MAX_AUTO_RETRY_COUNT),
                    liveEdgeOnly = false,
                )
            }
            return LiveRecoveryDecision.Fail(terminalErrorMessage)
        }

        // İlk açılış zaman aşımı veya kronik sık kekeleme: ölü/takılan aynada vakit kaybetme
        return fallbackOrRefreshOrFail(hasAlternativeSources, canRefreshDynamicStream, terminalErrorMessage)
    }

    private fun fallbackOrRefreshOrFail(
        hasAlternativeSources: Boolean,
        canRefreshDynamicStream: Boolean,
        terminalErrorMessage: String,
    ): LiveRecoveryDecision {
        if (hasAlternativeSources) {
            return LiveRecoveryDecision.FallbackNextSource(AppStrings.get(R.string.recovery_switching_backup))
        }
        if (canRefreshDynamicStream) {
            return LiveRecoveryDecision.RefreshDynamicStream(AppStrings.get(R.string.recovery_refreshing_connection))
        }
        return LiveRecoveryDecision.Fail(terminalErrorMessage)
    }

    fun reconnectStatusMessage(trigger: LiveRecoveryTrigger, attempt: Int, maxAttempts: Int): String {
        val withProgress = maxAttempts > 1
        return when (trigger) {
            LiveRecoveryTrigger.VIDEO_ONLY_FREEZE -> if (withProgress) {
                AppStrings.get(R.string.recovery_video_freeze_progress, attempt, maxAttempts)
            } else {
                AppStrings.get(R.string.recovery_video_freeze)
            }
            LiveRecoveryTrigger.SILENT_FREEZE,
            LiveRecoveryTrigger.BUFFERING_FREEZE -> if (withProgress) {
                AppStrings.get(R.string.recovery_stream_freeze_progress, attempt, maxAttempts)
            } else {
                AppStrings.get(R.string.recovery_stream_freeze)
            }
            LiveRecoveryTrigger.STREAM_ENDED -> if (withProgress) {
                AppStrings.get(R.string.recovery_disconnected_progress, attempt, maxAttempts)
            } else {
                AppStrings.get(R.string.recovery_disconnected)
            }
            LiveRecoveryTrigger.BEHIND_LIVE_WINDOW -> if (withProgress) {
                AppStrings.get(R.string.recovery_catching_live_edge_progress, attempt, maxAttempts)
            } else {
                AppStrings.get(R.string.recovery_catching_live_edge)
            }
            LiveRecoveryTrigger.STARTUP_TIMEOUT,
            LiveRecoveryTrigger.STARTUP_STUTTER -> if (withProgress) {
                AppStrings.get(R.string.recovery_startup_retry_progress, attempt, maxAttempts)
            } else {
                AppStrings.get(R.string.recovery_startup_retry)
            }
            LiveRecoveryTrigger.MID_STREAM_STUTTER -> if (withProgress) {
                AppStrings.get(R.string.recovery_stutter_reconnect_progress, attempt, maxAttempts)
            } else {
                AppStrings.get(R.string.recovery_stutter_reconnect)
            }
            LiveRecoveryTrigger.PLAYER_ERROR -> if (withProgress) {
                AppStrings.get(R.string.recovery_reconnecting_progress, attempt, maxAttempts)
            } else {
                AppStrings.get(R.string.recovery_reconnecting)
            }
        }
    }

    fun defaultErrorMessage(trigger: LiveRecoveryTrigger): String = when (trigger) {
        LiveRecoveryTrigger.STREAM_ENDED -> AppStrings.get(R.string.recovery_stream_ended)
        LiveRecoveryTrigger.VIDEO_ONLY_FREEZE -> AppStrings.get(R.string.recovery_video_locked)
        else -> AppStrings.get(R.string.recovery_source_unresponsive)
    }
}
