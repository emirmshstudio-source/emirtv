package com.example.emirtv.plugin

import android.util.Log
import com.lagradost.cloudstream3.LiveSearchResponse
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.isEpisodeBased
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import java.security.MessageDigest

/** A shared routing decision for homepage, search and live import, not a provider-name heuristic. */
internal class CloudStreamContentClassifier(
    private val api: MainAPI,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Item(val response: SearchResponse, val type: TvType?)
    private data class CachedType(val type: TvType?, val expiresAt: Long)

    @Volatile private var containsLive = TvType.Live in api.supportedTypes
    private val permits = Semaphore(3)
    private val locks = Array(16) { Mutex() }
    // Store small digest/type pairs, never retain a provider's large JSON payload or episode lists.
    private val types = object : LinkedHashMap<String, CachedType>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedType>?) = size > 4096
    }

    fun observe(responses: List<SearchResponse>) {
        if (responses.any { it.type == TvType.Live || it is LiveSearchResponse }) containsLive = true
    }

    fun clear() = synchronized(types) { types.clear() }

    suspend fun classify(responses: List<SearchResponse>): List<Item> {
        observe(responses)
        // Batches also bound the number of waiting coroutines for large plugin catalogs.
        return responses.chunked(3).flatMap { batch ->
            coroutineScope { batch.map { response -> async { Item(response, typeOf(response)) } }.awaitAll() }
        }
    }

    private suspend fun typeOf(response: SearchResponse): TvType? {
        if (response.type == TvType.Live || response is LiveSearchResponse) return TvType.Live
        if (response.url.isBlank()) return null
        val key = digest(response.url)
        cached(key)?.let { return it.type }
        // CloudStream defines live as a single stream, not an episode-based series. Fetching
        // series details here would download season/episode lists just to rebuild a TV guide.
        if (response.type.isEpisodeBased()) return response.type
        if (!containsLive && response.type != null) return response.type
        return locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            cached(key)?.let { return@withLock it.type }
            permits.withPermit {
                try {
                    val loaded = withTimeout((api.loadTimeoutMs ?: 20_000L).coerceAtLeast(1L)) {
                        api.load(response.url)
                    }
                    if (loaded == null) {
                        Log.w("CS3ContentTypes", "İçerik türü doğrulanamadı: ${api.name}/${response.name}")
                        unavailable(key)
                    } else record(response.url, loaded)
                } catch (timeout: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    Log.w("CS3ContentTypes", "İçerik türü zamanında alınamadı: ${api.name}/${response.name}")
                    unavailable(key)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.w("CS3ContentTypes", "İçerik türü alınamadı: ${api.name}/${response.name} (${failure.javaClass.simpleName})")
                    unavailable(key)
                }
            }
        }
    }

    private fun cached(key: String): CachedType? = synchronized(types) {
        types[key]?.takeIf { now() < it.expiresAt }
    }

    private fun unavailable(key: String): TvType? {
        // The same failed request must not be issued again by catalog/search in this refresh.
        // A manual refresh clears this result; transient failures also expire after a minute.
        synchronized(types) { types[key] = CachedType(null, now() + 60_000L) }
        return null
    }

    fun record(url: String, response: LoadResponse): TvType {
        val type = if (response is LiveStreamLoadResponse) TvType.Live else response.type
        if (type == TvType.Live) containsLive = true
        synchronized(types) { types[digest(url)] = CachedType(type, now() + 15 * 60_000L) }
        return type
    }
}

internal fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") {
        val byte = it.toInt() and 255
        "0123456789abcdef"[byte ushr 4].toString() + "0123456789abcdef"[byte and 15]
    }

internal object CloudStreamChannelIdentity {
    fun create(providerId: String, name: String, url: String, category: String): String =
        "${providerId}_${name}_${url.hashCode()}_category_${digest("$category\u0000$url").take(32)}"

    fun legacyId(id: String): String = id.replace(Regex("_category_[0-9a-f]{32}$"), "")
}
