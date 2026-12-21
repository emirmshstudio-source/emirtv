package com.lagradost.cloudstream3.network

import android.annotation.SuppressLint
import android.content.Context
import android.os.Looper
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.lagradost.api.getContext
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

/** Android bridge adapted from CloudStream v4.8.0 WebViewResolver.android.kt (GPL-3.0).
 * Constructor/default-argument and suspend method signatures match the bundled SDK.
 * WebViews exist only during resolution and are destroyed on completion or cancellation.
 */
class WebViewResolver(
    val interceptUrl: Regex,
    val additionalUrls: List<Regex> = emptyList(),
    val userAgent: String? = USER_AGENT,
    val useOkhttp: Boolean = true,
    val script: String? = null,
    val scriptCallback: ((String) -> Unit)? = null,
    val timeout: Long = DEFAULT_TIMEOUT,
) : Interceptor {
    companion object {
        val DEFAULT_TIMEOUT = 60_000L
        @Volatile var webViewUserAgent: String? = null

        @JvmName("getWebViewUserAgent1")
        fun getWebViewUserAgent(): String? {
            webViewUserAgent?.let { return it }
            val context = getContext() as? Context ?: return null
            fun read(): String = WebSettings.getDefaultUserAgent(context).also { webViewUserAgent = it }
            return if (Looper.myLooper() == Looper.getMainLooper()) read()
                else runBlocking { withContext(Dispatchers.Main) { read() } }
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response = runBlocking {
        chain.proceed(resolveUsingWebView(chain.request()).first ?: chain.request())
    }

    suspend fun resolveUsingWebView(
        url: String, referer: String? = null, method: String = "GET",
        requestCallBack: (Request) -> Boolean = { false },
    ): Pair<Request?, List<Request>> = resolveUsingWebView(url, referer, emptyMap(), method, requestCallBack)

    suspend fun resolveUsingWebView(
        url: String, referer: String? = null, headers: Map<String, String> = emptyMap(),
        method: String = "GET", requestCallBack: (Request) -> Boolean = { false },
    ): Pair<Request?, List<Request>> {
        val request = Request.Builder().url(url).apply {
            headers.forEach { (key, value) -> header(key, value) }
            referer?.let { header("Referer", it) }
            method(method, if (method == "GET" || method == "HEAD") null else ByteArray(0).toRequestBody())
        }.build()
        return resolveUsingWebView(request, requestCallBack)
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun resolveUsingWebView(
        request: Request, requestCallBack: (Request) -> Boolean = { false },
    ): Pair<Request?, List<Request>> {
        val context = getContext() as? Context ?: error("CloudStream Android context başlatılmamış")
        val finished = CompletableDeferred<Unit>()
        val primary = AtomicReference<Request?>()
        val extra = CopyOnWriteArrayList<Request>()
        var webView: WebView? = null
        try {
            withContext(Dispatchers.Main) {
                val view = WebView(context.applicationContext)
                webView = view
                view.settings.javaScriptEnabled = true
                view.settings.domStorageEnabled = true
                webViewUserAgent = view.settings.userAgentString
                userAgent?.let { view.settings.userAgentString = it }
                fun evaluateScript() {
                    script?.let { js -> view.evaluateJavascript(js) {
                        try { scriptCallback?.invoke(it) }
                        catch (error: Exception) { finished.completeExceptionally(error) }
                    } }
                }
                view.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) { evaluateScript() }

                    override fun shouldInterceptRequest(view: WebView, resource: WebResourceRequest): WebResourceResponse? {
                        if (finished.isCompleted) return WebResourceResponse("text/plain", "utf-8", null)
                        val url = resource.url.toString()
                        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
                        val captured = Request.Builder().url(url).apply {
                            resource.requestHeaders.forEach { (name, value) -> header(name, value) }
                            CookieManager.getInstance().getCookie(url)?.let { header("Cookie", it) }
                            method(resource.method, if (resource.method in setOf("GET", "HEAD")) null else ByteArray(0).toRequestBody())
                        }.build()
                        view.post { if (!finished.isCompleted) evaluateScript() }
                        try {
                            if (interceptUrl.containsMatchIn(url)) {
                                primary.set(captured)
                                requestCallBack(captured)
                                finished.complete(Unit)
                                return WebResourceResponse("text/plain", "utf-8", null)
                            }
                            if (additionalUrls.any { it.containsMatchIn(url) }) {
                                extra += captured
                                if (requestCallBack(captured)) finished.complete(Unit)
                            }
                        } catch (error: Exception) {
                            finished.completeExceptionally(error)
                            return null
                        }
                        val path = resource.url.path.orEmpty().lowercase()
                        if (listOf(".png", ".jpg", ".jpeg", ".webp", ".gif", ".woff", ".woff2", ".ttf")
                                .any(path::endsWith)) return WebResourceResponse("application/octet-stream", null, null)
                        if (!useOkhttp || url.contains("recaptcha") || url.contains("/cdn-cgi/") || resource.method != "GET") return null
                        return try {
                            val response = app.baseClient.newCall(captured).execute()
                            val body = response.body ?: run { response.close(); return null }
                            val type = body.contentType()
                            WebResourceResponse(type?.let { "${it.type}/${it.subtype}" } ?: "application/octet-stream",
                                type?.charset()?.name(), body.byteStream())
                        } catch (error: Exception) {
                            Log.w("WebViewResolver", "HTTP köprüsü başarısız; WebView isteği kullanılıyor", error)
                            null
                        }
                    }
                }
                view.loadUrl(request.url.toString(), request.headers.toMap())
            }
            withTimeoutOrNull(timeout) { finished.await() }
            return primary.get() to extra.toList()
        } finally {
            withContext(NonCancellable + Dispatchers.Main) {
                webView?.apply { stopLoading(); destroy() }
                webView = null
            }
        }
    }
}
