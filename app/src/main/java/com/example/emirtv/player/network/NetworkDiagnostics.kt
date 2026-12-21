package com.example.emirtv.player.network

import android.util.Log
import com.example.emirtv.util.NetworkLogSanitizer
import org.chromium.net.RequestFinishedInfo
import java.util.concurrent.Executor

object NetworkDiagnostics {

    private const val TAG = "NetworkDiagnostics"

    data class RequestMetricSummary(
        val host: String,
        val protocol: String,
        val statusCode: Int,
        val ttfbMs: Long?,
        val durationMs: Long?,
        val wasCached: Boolean,
        val transportStatus: String
    ) {
        fun toLogString(): String {
            val ttfbStr = ttfbMs?.let { "${it}ms" } ?: "-"
            val durStr = durationMs?.let { "${it}ms" } ?: "-"
            val cacheStr = if (wasCached) " [CACHED]" else ""
            return "Host: $host, Protocol: $protocol, HTTP: $statusCode, Transport: $transportStatus, TTFB: $ttfbStr, Duration: $durStr$cacheStr"
        }
    }

    fun extractMetricSummary(requestInfo: RequestFinishedInfo): RequestMetricSummary {
        val safeHost = NetworkLogSanitizer.toSafeHostOnly(requestInfo.url)
        val responseInfo = requestInfo.responseInfo
        val protocol = responseInfo?.negotiatedProtocol?.takeIf { it.isNotBlank() } ?: "unknown"
        val statusCode = responseInfo?.httpStatusCode ?: -1
        val wasCached = responseInfo?.wasCached() ?: false
        val metrics = requestInfo.metrics
        val ttfb = metrics?.ttfbMs
        val totalDuration = metrics?.totalTimeMs
        val transportStatus = when (requestInfo.finishedReason) {
            RequestFinishedInfo.SUCCEEDED -> "SUCCEEDED"
            RequestFinishedInfo.FAILED -> "FAILED"
            RequestFinishedInfo.CANCELED -> "CANCELED"
            else -> "UNKNOWN"
        }

        return RequestMetricSummary(
            host = safeHost,
            protocol = protocol,
            statusCode = statusCode,
            ttfbMs = ttfb,
            durationMs = totalDuration,
            wasCached = wasCached,
            transportStatus = transportStatus
        )
    }

    fun createListener(
        executor: Executor,
        onLogged: ((RequestMetricSummary) -> Unit)? = null
    ): RequestFinishedInfo.Listener {
        return object : RequestFinishedInfo.Listener(executor) {
            override fun onRequestFinished(requestInfo: RequestFinishedInfo) {
                try {
                    val summary = extractMetricSummary(requestInfo)
                    Log.d(TAG, summary.toLogString())
                    onLogged?.invoke(summary)
                } catch (_: Exception) {}
            }
        }
    }
}
