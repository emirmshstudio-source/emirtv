package com.example.emirtv.plugin

import android.util.Log
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.plugin.model.ResolvedStream
import java.util.LinkedHashMap

/**
 * Converts a stable provider reference into the short-lived HTTP URL consumed
 * by the player. Direct M3U channels pass through without any extra request.
 *
 * Includes an in-memory LRU TTL cache to ensure ultra-fast (0 ms) zapping when
 * switching between dynamic channels, with automatic cache eviction on stream retry.
 */
class PlaybackChannelResolver(
    private val requiresResolver: (Channel) -> Boolean = { PluginManager.requiresResolution(it) },
    private val streamResolver: suspend (Channel) -> ResolvedStream = { PluginManager.resolveStream(it) },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
    private val maxCacheSize: Int = DEFAULT_MAX_CACHE_SIZE,
    private val providerRevision: (String) -> Int = { PluginManager.getProviderRevision(it) },
) {
    companion object {
        private const val TAG = "StreamCache"
        const val DEFAULT_CACHE_TTL_MS: Long = 20 * 60 * 1000L // 20 dakika
        const val DEFAULT_MAX_CACHE_SIZE: Int = 50
    }

    private data class CacheEntry(
        val resolved: ResolvedStream,
        val timestampMs: Long,
        val providerId: String? = null,
    )

    private val lock = Any()

    private val cache = object : LinkedHashMap<String, CacheEntry>(maxCacheSize, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
            return size > maxCacheSize
        }
    }

    fun requiresResolution(channel: Channel): Boolean = requiresResolver(channel)

    fun isCached(channel: Channel): Boolean {
        if (!requiresResolution(channel) || channel.resolverRetryCount > 0) return false
        val key = cacheKey(channel)
        synchronized(lock) {
            val entry = cache[key] ?: return false
            if (clockMs() - entry.timestampMs > cacheTtlMs) {
                cache.remove(key)
                return false
            }
            return true
        }
    }

    fun invalidate(channel: Channel) {
        val key = cacheKey(channel)
        synchronized(lock) {
            if (cache.remove(key) != null) {
                Log.d(TAG, "🗑️ [CACHE EVICT] '${channel.name}' önbellekten temizlendi.")
            }
        }
    }

    fun invalidateProviders(providerIds: Collection<String>) {
        val targets = providerIds.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        if (targets.isEmpty()) return
        synchronized(lock) {
            val iterator = cache.entries.iterator()
            var removed = 0
            while (iterator.hasNext()) {
                val entry = iterator.next().value
                if (entry.providerId != null && entry.providerId in targets) {
                    iterator.remove()
                    removed++
                }
            }
            if (removed > 0) {
                Log.d(TAG, "🗑️ [CACHE EVICT] Sağlayıcı önbelleği temizlendi ($removed kayıt).")
            }
        }
    }

    fun clearCache() {
        synchronized(lock) {
            val count = cache.size
            cache.clear()
            Log.d(TAG, "🧹 [CACHE CLEAR] Tüm önbellek temizlendi ($count kayıt).")
        }
    }

    fun getCacheSize(): Int = synchronized(lock) { cache.size }

    /**
     * Promotes a confirmed working source in the cache so re-opening the same
     * channel/media within the cache window starts directly on the working source.
     * Preserves the existing entry timestamp to avoid extending token TTLs.
     */
    fun rememberWorkingSource(channel: Channel) {
        if (channel.resolverUrl.isNullOrBlank()) return
        val workingUrl = channel.streamUrl.trim()
        if (!workingUrl.startsWith("http://", ignoreCase = true) &&
            !workingUrl.startsWith("https://", ignoreCase = true)
        ) {
            return
        }
        val key = cacheKey(channel)
        synchronized(lock) {
            val existing = cache[key]?.takeIf { clockMs() - it.timestampMs <= cacheTtlMs }
            val sourcePool = when {
                channel.sources.isNotEmpty() -> channel.sources
                existing != null -> existing.resolved.sources
                else -> emptyList()
            }
            val workingSource = sourcePool.firstOrNull { it.url == workingUrl }
                ?: sourcePool.firstOrNull { it.isSelected }
            val updatedSources = if (sourcePool.isEmpty() || workingSource == null) {
                sourcePool
            } else {
                val promoted = workingSource.copy(url = workingUrl, isSelected = true)
                listOf(promoted) + sourcePool
                    .filterNot { it.id == workingSource.id }
                    .map { it.copy(isSelected = false) }
            }

            if (existing != null &&
                existing.resolved.streamUrl == workingUrl &&
                existing.resolved.cloudPlayback == channel.cloudPlayback &&
                existing.resolved.sources == updatedSources
            ) {
                return
            }

            val headers = LinkedHashMap<String, String>()
            headers.putAll(channel.extraHeaders)
            channel.userAgent?.takeIf { it.isNotBlank() }?.let { headers["User-Agent"] = it }
            channel.referer?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }

            val urlChanged = existing != null && existing.resolved.streamUrl != workingUrl
            val rememberedSubtitles = if (urlChanged) {
                channel.subtitles
            } else {
                channel.subtitles.takeIf { it.isNotEmpty() } ?: existing?.resolved?.subtitles.orEmpty()
            }
            val updatedResolved = ResolvedStream(
                streamUrl = workingUrl,
                headers = headers,
                preferIpv4 = existing?.resolved?.preferIpv4 ?: channel.preferIpv4,
                subtitles = rememberedSubtitles,
                sources = updatedSources,
                cloudPlayback = channel.cloudPlayback ?: workingSource?.cloudPlayback ?: existing?.resolved?.cloudPlayback,
            )
            cache[key] = CacheEntry(
                resolved = updatedResolved,
                timestampMs = existing?.timestampMs ?: clockMs(),
                providerId = existing?.providerId ?: extractProviderId(channel.resolverUrl ?: channel.streamUrl),
            )
        }
    }

    /**
     * Direct (IPTV/M3U) kanallarda daha önce çalışan yedek/eklenti kaynağı bulunduysa
     * kanal tekrar açıldığında doğrudan o çalışan kaynağı geri yükler.
     */
    fun applyRememberedWorkingSource(channel: Channel): Channel {
        if (channel.resolverRetryCount > 0) return channel
        val key = cacheKey(channel)
        val cached = synchronized(lock) {
            val entry = cache[key]
            if (entry != null) {
                if (clockMs() - entry.timestampMs <= cacheTtlMs) {
                    entry.resolved
                } else {
                    cache.remove(key)
                    null
                }
            } else null
        } ?: return channel
        Log.d(TAG, "⚡ [FALLBACK CACHE HIT] '${channel.name}' çalışan yedek kaynaktan başlatılıyor.")
        return applyResolvedStream(channel, cached)
    }

    suspend fun resolve(
        channel: Channel,
        forceRefresh: Boolean = channel.resolverRetryCount > 0
    ): Channel {
        if (!requiresResolution(channel)) return channel

        val key = cacheKey(channel)
        if (!forceRefresh) {
            val cached = synchronized(lock) {
                val entry = cache[key]
                if (entry != null) {
                    if (clockMs() - entry.timestampMs <= cacheTtlMs) {
                        entry.resolved
                    } else {
                        cache.remove(key)
                        null
                    }
                } else null
            }
            if (cached != null) {
                Log.d(TAG, "⚡ [CACHE HIT] '${channel.name}' anında önbellekten verildi (0 ms zaplama).")
                return applyResolvedStream(channel, cached)
            }
        } else {
            synchronized(lock) {
                cache.remove(key)
            }
        }

        Log.d(TAG, "🌐 [CACHE MISS] '${channel.name}' sağlayıcıdan taze çözümleniyor (forceRefresh=$forceRefresh)...")
        val resolved = streamResolver(channel)
        require(resolved.streamUrl.startsWith("http://") || resolved.streamUrl.startsWith("https://")) {
            AppStrings.get(R.string.plugin_err_invalid_http_stream)
        }

        val providerId = extractProviderId(channel.resolverUrl ?: channel.streamUrl)
        val cacheSizeNow = synchronized(lock) {
            cache[key] = CacheEntry(resolved, clockMs(), providerId)
            cache.size
        }
        Log.d(TAG, "💾 [CACHE STORE] '${channel.name}' önbelleğe alındı. Toplam önbellekteki kanal sayısı: $cacheSizeNow")

        return applyResolvedStream(channel, resolved)
    }

    private fun cacheKey(channel: Channel): String {
        val target = channel.resolverUrl?.takeIf { it.isNotBlank() } ?: channel.streamUrl
        val providerId = extractProviderId(target)
        return if (providerId != null) {
            "p:$providerId:${providerRevision(providerId)}#${channel.id}#$target"
        } else {
            "direct#${channel.id}#$target"
        }
    }

    private fun extractProviderId(url: String?): String? {
        val trimmed = url?.trim().orEmpty()
        return when {
            trimmed.startsWith("cs3://", ignoreCase = true) ->
                trimmed.substringAfter("://").substringBefore('?').trim().lowercase().takeIf { it.isNotEmpty() }
            trimmed.startsWith("plugin://", ignoreCase = true) ->
                trimmed.substringAfter("://").substringBefore('/').trim().lowercase().takeIf { it.isNotEmpty() }
            else -> null
        }
    }

    private fun applyResolvedStream(channel: Channel, resolved: ResolvedStream): Channel {
        val userAgent = resolved.headers.valueFor("User-Agent") ?: channel.userAgent
        val referer = resolved.headers.valueFor("Referer")
            ?: resolved.headers.valueFor("Referrer")
            ?: channel.referer
        val extraHeaders = channel.extraHeaders.toMutableMap()
        resolved.headers.forEach { (name, value) ->
            if (name.equals("User-Agent", ignoreCase = true) ||
                name.equals("Referer", ignoreCase = true) ||
                name.equals("Referrer", ignoreCase = true)
            ) {
                return@forEach
            }
            extraHeaders[name] = value
        }

        return channel.copy(
            streamUrl = resolved.streamUrl,
            userAgent = userAgent,
            referer = referer,
            extraHeaders = extraHeaders,
            resolverUrl = channel.resolverUrl ?: channel.streamUrl,
            preferIpv4 = resolved.preferIpv4,
            subtitles = if (resolved.subtitles.isNotEmpty()) resolved.subtitles else channel.subtitles,
            sources = if (resolved.sources.isNotEmpty()) resolved.sources else channel.sources,
            cloudPlayback = resolved.cloudPlayback,
        )
    }

    private fun Map<String, String>.valueFor(name: String): String? {
        return entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
    }
}
