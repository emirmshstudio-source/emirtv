package com.example.emirtv.data.remote

import android.content.Context
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.player.network.CronetEngineProvider
import com.example.emirtv.player.network.RequestHeaderPolicy
import com.example.emirtv.util.NetworkLogSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

object M3UPlaylistClient {

    private const val CONNECT_TIMEOUT_SECONDS = 15L
    private const val READ_TIMEOUT_SECONDS = 30L

    internal data class RedirectDecision(
        val restartRequest: Boolean,
        val headers: Map<String, String>
    )

    internal fun createRedirectDecision(
        currentUrl: String,
        redirectUrl: String,
        headers: Map<String, String>
    ): RedirectDecision {
        if (!RequestHeaderPolicy.shouldStripSensitiveHeadersOnRedirect(currentUrl, redirectUrl)) {
            return RedirectDecision(restartRequest = false, headers = headers)
        }
        val filteredHeaders = RequestHeaderPolicy.filterHeadersForRedirect(
            headers = headers,
            originalUrl = currentUrl,
            redirectUrl = redirectUrl
        )
        return RedirectDecision(
            restartRequest = filteredHeaders != headers,
            headers = filteredHeaders
        )
    }

    val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /** Compatibility helper for small callers; catalogue imports consume the reader directly. */
    suspend fun downloadPlaylist(
        url: String,
        context: Context? = null,
        customHeaders: Map<String, String> = emptyMap(),
        userAgent: String = RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT
    ): Result<String> = readPlaylist(url, context, customHeaders, userAgent) { it.readText() }

    suspend fun <T> readPlaylist(
        url: String,
        context: Context? = null,
        customHeaders: Map<String, String> = emptyMap(),
        userAgent: String = RequestHeaderPolicy.DEFAULT_PLAYER_USER_AGENT,
        consume: suspend (java.io.Reader) -> T,
    ): Result<T> = withContext(Dispatchers.IO) {
        try {
            kotlinx.coroutines.coroutineScope {
                val headers = RequestHeaderPolicy.buildHeaders(customHeaders, userAgent)
                val targetHost = try { URI(url).host } catch (_: Exception) { null }
                val engine = if (context != null) CronetEngineProvider.getOrCreate(context, targetHost)
                    else CronetEngineProvider.getEngine()
                if (engine != null) {
                    val stream = CronetPlaylistStream(engine, url, headers)
                    val cancellation = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                        try { kotlinx.coroutines.awaitCancellation() } finally { stream.close() }
                    }
                    try { Result.success(stream.reader(Charsets.UTF_8).use { consume(it) }) }
                    finally { cancellation.cancel(); stream.close() }
                } else {
                    val request = Request.Builder().url(url).apply {
                        headers.forEach { (key, value) -> header(key, value) }
                    }.build()
                    val call = okHttpClient.newCall(request)
                    val cancellation = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                        try { kotlinx.coroutines.awaitCancellation() } finally { call.cancel() }
                    }
                    try {
                        call.execute().use { response ->
                            if (!response.isSuccessful) throw M3UHttpException(response.code, url)
                            val body = response.body ?: throw IOException(AppStrings.get(R.string.importer_m3u_empty_response))
                            Result.success(body.charStream().use { consume(it) })
                        }
                    } finally { cancellation.cancel(); call.cancel() }
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(if (error is M3UHttpException) error else
                IOException(AppStrings.get(R.string.importer_m3u_read_failed, NetworkLogSanitizer.toSafeHostOnly(url)), error))
        }
    }
}

internal class M3UHttpException(status: Int, url: String) :
    IOException(NetworkLogSanitizer.formatHttpError(status, url))
