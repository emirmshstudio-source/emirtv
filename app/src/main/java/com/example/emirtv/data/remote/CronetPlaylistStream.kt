package com.example.emirtv.data.remote

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.player.network.CronetEngineProvider
import com.example.emirtv.util.NetworkLogSanitizer
import org.chromium.net.CronetEngine
import org.chromium.net.CronetException
import org.chromium.net.UrlRequest
import org.chromium.net.UrlResponseInfo
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One outstanding read. The consumer requests the next buffer only after draining this one.
 * Cronet's shared callback executor never waits for parsing or database writes.
 */
internal class CronetPlaylistStream(
    private val engine: CronetEngine,
    url: String,
    headers: Map<String, String>,
) : InputStream() {
    private sealed interface Event {
        data class Data(val buffer: ByteBuffer) : Event
        data class Failed(val error: IOException) : Event
        data object End : Event
    }
    private val events = ArrayBlockingQueue<Event>(2)
    private val active = AtomicReference<UrlRequest?>()
    private val closed = AtomicBoolean(false)
    private var buffer: ByteBuffer? = null
    private var ended = false

    init { start(url, headers, 0) }

    private fun start(url: String, headers: Map<String, String>, redirects: Int) {
        val callback = object : UrlRequest.Callback() {
            private var currentUrl = url
            private var redirectCount = redirects
            private var replaced = false

            override fun onRedirectReceived(request: UrlRequest, info: UrlResponseInfo, newLocationUrl: String) {
                if (++redirectCount > 10) {
                    fail(IOException(AppStrings.get(R.string.importer_too_many_redirects))); return
                }
                val decision = M3UPlaylistClient.createRedirectDecision(currentUrl, newLocationUrl, headers)
                currentUrl = newLocationUrl
                if (decision.restartRequest) {
                    replaced = true
                    request.cancel()
                    start(newLocationUrl, decision.headers, redirectCount)
                } else request.followRedirect()
            }

            override fun onResponseStarted(request: UrlRequest, info: UrlResponseInfo) {
                if (info.httpStatusCode !in 200..299) {
                    fail(M3UHttpException(info.httpStatusCode, currentUrl))
                } else if (!closed.get()) request.read(ByteBuffer.allocateDirect(32 * 1024))
            }

            override fun onReadCompleted(request: UrlRequest, info: UrlResponseInfo, byteBuffer: ByteBuffer) {
                byteBuffer.flip()
                if (!closed.get() && !events.offer(Event.Data(byteBuffer))) {
                    fail(IOException(AppStrings.get(R.string.importer_read_buffer_full)))
                }
            }

            override fun onSucceeded(request: UrlRequest, info: UrlResponseInfo) {
                active.compareAndSet(request, null)
                events.offer(Event.End)
            }

            override fun onFailed(request: UrlRequest, info: UrlResponseInfo?, error: CronetException) {
                fail(IOException(AppStrings.get(R.string.importer_cronet_download_error, NetworkLogSanitizer.toSafeHostOnly(currentUrl)), error))
            }

            override fun onCanceled(request: UrlRequest, info: UrlResponseInfo?) {
                if (!replaced && !closed.get()) fail(IOException(AppStrings.get(R.string.importer_request_cancelled)))
            }
        }
        val builder = engine.newUrlRequestBuilder(url, callback, CronetEngineProvider.cronetExecutor).disableCache()
        headers.forEach { (key, value) -> builder.addHeader(key, value) }
        val request = builder.build()
        active.set(request)
        if (closed.get()) request.cancel() else request.start()
    }

    private fun fail(error: IOException) {
        // A terminal result must wake a blocked reader, including cancellation during headers.
        active.getAndSet(null)?.cancel()
        events.offer(Event.Failed(error))
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
    }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        require(offset >= 0 && length >= 0 && offset + length <= bytes.size)
        if (length == 0) return 0
        if (ended) return -1
        if (closed.get()) throw IOException(AppStrings.get(R.string.importer_stream_closed))
        var current = buffer
        if (current == null || !current.hasRemaining()) {
            if (current != null) {
                current.clear()
                active.get()?.read(current)
            }
            when (val event = events.poll(30, TimeUnit.SECONDS)
                ?: throw IOException(AppStrings.get(R.string.importer_read_timeout))) {
                is Event.Data -> { current = event.buffer; buffer = current }
                is Event.Failed -> throw event.error
                Event.End -> { ended = true; return -1 }
            }
        }
        val count = minOf(length, requireNotNull(current).remaining())
        current.get(bytes, offset, count)
        return count
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            active.getAndSet(null)?.cancel()
            events.clear()
            events.offer(Event.Failed(IOException(AppStrings.get(R.string.importer_stream_closed))))
        }
    }
}
