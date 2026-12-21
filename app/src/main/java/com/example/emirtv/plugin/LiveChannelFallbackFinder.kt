package com.example.emirtv.plugin

import android.util.Log
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.model.StreamSource
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal interface LiveFallbackProvider {
    val id: String
    val name: String
    suspend fun getChannels(): List<Channel>
    suspend fun resolvePlayableSources(channel: Channel): List<StreamSource>
    suspend fun resolveAllPlayableSources(channel: Channel, onSource: (StreamSource) -> Unit) {
        resolvePlayableSources(channel).forEach(onSource)
    }
}

private class AdapterLiveFallbackProvider(
    private val catalogProvider: CloudStreamCatalogProvider,
) : LiveFallbackProvider {
    @Volatile private var resolvedAdapter: CloudStreamPluginAdapter? = catalogProvider as? CloudStreamPluginAdapter

    private fun ensureAdapter(): CloudStreamPluginAdapter? {
        resolvedAdapter?.let { return it }
        val loaded = PluginManager.getProvider(catalogProvider.id) as? CloudStreamPluginAdapter
        if (loaded != null) resolvedAdapter = loaded
        return loaded
    }

    override val id: String get() = catalogProvider.id
    override val name: String get() = catalogProvider.name

    override suspend fun getChannels(): List<Channel> = ensureAdapter()?.getChannels().orEmpty()

    override suspend fun resolvePlayableSources(channel: Channel): List<StreamSource> {
        val adapter = ensureAdapter() ?: return emptyList()
        val resolved = adapter.resolveStream(channel)
        if (resolved.sources.isNotEmpty()) {
            return resolved.sources.filter { it.url.isNotBlank() }
        }
        val directUrl = resolved.streamUrl.trim()
        if (directUrl.isBlank()) return emptyList()
        return listOf(
            StreamSource(
                id = "live_${adapter.id}_${channel.id}",
                name = channel.name,
                url = directUrl,
                headers = resolved.headers,
                isSelected = false,
                cloudPlayback = resolved.cloudPlayback,
            )
        )
    }

    override suspend fun resolveAllPlayableSources(channel: Channel, onSource: (StreamSource) -> Unit) {
        val adapter = ensureAdapter() ?: return
        var emitted = false
        val seen = hashSetOf<String>()
        adapter.scanSources(channel) { src ->
            val u = src.url.trim()
            if (u.isNotBlank() && seen.add(u)) {
                emitted = true
                onSource(src)
            }
        }
        if (!emitted) {
            resolvePlayableSources(channel).forEach { src ->
                val u = src.url.trim()
                if (u.isNotBlank() && seen.add(u)) {
                    onSource(src)
                }
            }
        }
    }
}

data class LiveFallbackSearchProfile(
    val maxProviders: Int,
    val maxSourcesPerProvider: Int,
    val earlyStopSourceCount: Int,
    val listTimeoutMs: Long,
    val resolveTimeoutMs: Long,
    val overallTimeoutMs: Long,
    val deepScanConcurrency: Int = 1,
) {
    companion object {
        val STANDARD = LiveFallbackSearchProfile(
            maxProviders = 12,
            maxSourcesPerProvider = 2,
            earlyStopSourceCount = 3,
            listTimeoutMs = 4_000L,
            resolveTimeoutMs = 5_000L,
            overallTimeoutMs = 20_000L,
            deepScanConcurrency = 2,
        )

        val COMPACT_TV = LiveFallbackSearchProfile(
            maxProviders = 8,
            maxSourcesPerProvider = 2,
            earlyStopSourceCount = 2,
            listTimeoutMs = 4_000L,
            resolveTimeoutMs = 5_000L,
            overallTimeoutMs = 18_000L,
            deepScanConcurrency = 1,
        )

        fun forDevice(isTv: Boolean, isLowRamDevice: Boolean, totalRamBytes: Long): LiveFallbackSearchProfile {
            val lowTotalRam = totalRamBytes in 1L..TurkishSourceSearchProfile.LOW_RAM_THRESHOLD_BYTES
            return if (isTv || isLowRamDevice || lowTotalRam) COMPACT_TV else STANDARD
        }
    }
}

internal fun resolveDefaultLiveFallbackProfile(): LiveFallbackSearchProfile =
    if (isCompactTvOrLowRamDevice()) LiveFallbackSearchProfile.COMPACT_TV
    else LiveFallbackSearchProfile.STANDARD

data class LiveDeepScanProgress(
    val checkedProviders: Int,
    val totalProviders: Int,
    val foundCount: Int,
    val completed: Boolean = false,
    val timedOut: Boolean = false,
    val memoryLimited: Boolean = false,
    val currentProviderName: String? = null,
)

internal class LiveChannelFallbackFinder(
    private val providersSupplier: () -> List<LiveFallbackProvider> = ::defaultLiveFallbackProviders,
    private val providersVersionSupplier: () -> Int = PluginManager::getProvidersVersion,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val profileSupplier: () -> LiveFallbackSearchProfile = ::resolveDefaultLiveFallbackProfile,
    private val maxProviders: Int? = null,
    private val maxSourcesPerProvider: Int? = null,
    private val earlyStopSourceCount: Int? = null,
    private val listTimeoutMs: Long? = null,
    private val resolveTimeoutMs: Long? = null,
    private val overallTimeoutMs: Long? = null,
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val memoryPressuredCheck: () -> Boolean = ::isDeviceMemoryPressured,
) {
    companion object {
        private const val TAG = "LiveFallbackFinder"
        const val DEFAULT_CACHE_TTL_MS = 10 * 60 * 1000L
        const val DEEP_SCAN_OVERALL_TIMEOUT_MS = 45_000L
        const val DEEP_SCAN_RESOLVE_TIMEOUT_MS = 8_000L
        private const val MAX_SYNC_SIBLING_CHECK_SIZE = 500
        const val MIN_MATCH_SCORE = 95
    }

    private fun activeProfile(): LiveFallbackSearchProfile {
        val base = profileSupplier()
        return base.copy(
            maxProviders = maxProviders ?: base.maxProviders,
            maxSourcesPerProvider = maxSourcesPerProvider ?: base.maxSourcesPerProvider,
            earlyStopSourceCount = earlyStopSourceCount ?: base.earlyStopSourceCount,
            listTimeoutMs = listTimeoutMs ?: base.listTimeoutMs,
            resolveTimeoutMs = resolveTimeoutMs ?: base.resolveTimeoutMs,
            overallTimeoutMs = overallTimeoutMs ?: base.overallTimeoutMs,
        )
    }

    private data class CachedChannelList(
        val version: Int,
        val timestampMs: Long,
        val channels: List<Channel>,
    )

    private val providerChannelCache = ConcurrentHashMap<String, CachedChannelList>()

    fun hasCandidates(
        current: Channel,
        activePlaylistChannels: List<Channel>,
        hasIndexedIptvCatalog: Boolean = false,
    ): Boolean {
        if (!isLiveChannelCandidate(current)) return false
        // Önce O(1) eklenti ve büyük indeksli IPTV kontrolü yap; ana iş parçacığını tarama.
        if (eligibleProviders(current, activeProfile()).isNotEmpty()) return true
        if (hasIndexedIptvCatalog) return true
        if (activePlaylistChannels.size <= 1) return false
        if (activePlaylistChannels.size > MAX_SYNC_SIBLING_CHECK_SIZE) return true
        return hasActivePlaylistSibling(current, activePlaylistChannels)
    }

    fun hasEligibleProviders(current: Channel): Boolean {
        if (!isLiveChannelCandidate(current)) return false
        return eligibleProviders(current, activeProfile()).isNotEmpty()
    }

    private fun eligibleProviders(
        current: Channel,
        profile: LiveFallbackSearchProfile,
        scanAllProviders: Boolean = false,
    ): List<LiveFallbackProvider> {
        val excludeId = extractProviderIdFromChannel(current)
        val filtered = providersSupplier()
            .filter { provider -> excludeId == null || !provider.id.equals(excludeId, ignoreCase = true) }
        return if (scanAllProviders) filtered else filtered.take(profile.maxProviders)
    }

    suspend fun find(
        current: Channel,
        activePlaylistChannels: List<Channel>,
        onSource: (StreamSource) -> Unit,
        scanAllProviders: Boolean = false,
        onProgress: (LiveDeepScanProgress) -> Unit = {},
        extraSiblingCandidatesSupplier: (suspend (Channel) -> List<Channel>)? = null,
        deprioritizedEndpoints: Set<String> = emptySet(),
    ) {
        if (!isLiveChannelCandidate(current)) {
            onProgress(LiveDeepScanProgress(0, 0, 0, completed = true))
            return
        }

        val seenUrls = Collections.synchronizedSet(hashSetOf<String>())
        if (current.streamUrl.isNotBlank()) seenUrls.add(current.streamUrl.trim())
        current.sources.forEach { src ->
            val u = src.url.trim()
            if (u.isNotBlank()) seenUrls.add(u)
        }

        val foundCount = AtomicInteger(0)

        // Katman 1: Aktif listedeki aynı kanalın diğer kopyaları (IO iş parçacığında, ana ekranı dondurmadan)
        val siblingLimit = if (scanAllProviders) 12 else 5
        val siblings = withContext(ioDispatcher) {
            val extraCandidates = extraSiblingCandidatesSupplier?.let { supplier ->
                runCatching { supplier(current) }.getOrDefault(emptyList())
            }.orEmpty()
            val combined = if (extraCandidates.isEmpty()) {
                activePlaylistChannels
            } else if (activePlaylistChannels.isEmpty()) {
                extraCandidates
            } else {
                activePlaylistChannels + extraCandidates
            }
            findActivePlaylistSiblings(current, combined, limit = siblingLimit)
        }
        for (sibling in siblings) {
            currentCoroutineContext().ensureActive()
            val rawUrl = sibling.streamUrl.trim()
            if (rawUrl.isBlank() || rawUrl.startsWith("cs3://", ignoreCase = true)) continue
            if (!seenUrls.add(rawUrl)) continue
            foundCount.incrementAndGet()
            onSource(
                StreamSource(
                    id = "live_sib_${sibling.id}",
                    name = AppStrings.get(R.string.plugin_err_backup_source_named, sibling.name),
                    url = rawUrl,
                    headers = sibling.headers,
                    isSelected = false,
                    cloudPlayback = sibling.cloudPlayback,
                )
            )
        }

        // Katman 2: Diğer yüklü Canlı TV eklentileri (önbellekli, bellek korumalı; Derin Tara'da tüm kaynaklar)
        val profile = activeProfile()
        val providers = eligibleProviders(current, profile, scanAllProviders = scanAllProviders)
        if (providers.isEmpty()) {
            onProgress(LiveDeepScanProgress(0, 0, foundCount.get(), completed = true))
            return
        }

        val maxPerProvider = if (scanAllProviders) Int.MAX_VALUE else profile.maxSourcesPerProvider
        val maxMatchedChannels = if (scanAllProviders) 4 else 2
        val effectiveResolveTimeoutMs = if (scanAllProviders) {
            maxOf(profile.resolveTimeoutMs, DEEP_SCAN_RESOLVE_TIMEOUT_MS)
        } else {
            profile.resolveTimeoutMs
        }
        val effectiveOverallTimeoutMs = if (scanAllProviders) {
            maxOf(profile.overallTimeoutMs, DEEP_SCAN_OVERALL_TIMEOUT_MS)
        } else {
            profile.overallTimeoutMs
        }
        val checkedProviders = AtomicInteger(0)
        val memoryLimited = AtomicBoolean(false)
        val freshPluginEndpointCount = AtomicInteger(0)
        val seenFreshEndpoints = Collections.synchronizedSet(hashSetOf<String>())
        val normalizedDeprioritized = deprioritizedEndpoints
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .toSet()

        onProgress(LiveDeepScanProgress(0, providers.size, foundCount.get()))

        suspend fun scanProvider(provider: LiveFallbackProvider) {
            currentCoroutineContext().ensureActive()
            if (!scanAllProviders && freshPluginEndpointCount.get() >= profile.earlyStopSourceCount) return
            if (memoryLimited.get() || memoryPressuredCheck()) {
                memoryLimited.set(true)
                return
            }

            onProgress(
                LiveDeepScanProgress(
                    checkedProviders = checkedProviders.get(),
                    totalProviders = providers.size,
                    foundCount = foundCount.get(),
                    currentProviderName = provider.name,
                )
            )

            try {
                val channels = loadProviderChannelsCached(provider, profile.listTimeoutMs)
                if (channels.isNotEmpty()) {
                    val matched = channels
                        .asSequence()
                        .filter { it.isIptvAdult == current.isIptvAdult }
                        .map { ch -> ch to scoreLiveChannelMatch(current.name, ch.name) }
                        .filter { (_, score) -> score >= MIN_MATCH_SCORE }
                        .sortedByDescending { (_, score) -> score }
                        .map { (ch, _) -> ch }
                        .take(maxMatchedChannels)
                        .toList()

                    var emittedForProvider = 0
                    for (matchChannel in matched) {
                        currentCoroutineContext().ensureActive()
                        if (emittedForProvider >= maxPerProvider) break
                        if (!scanAllProviders && freshPluginEndpointCount.get() >= profile.earlyStopSourceCount) break
                        if (memoryLimited.get() || memoryPressuredCheck()) {
                            memoryLimited.set(true)
                            break
                        }

                        fun emitSource(src: StreamSource) {
                            if (emittedForProvider >= maxPerProvider) return
                            if (!scanAllProviders && freshPluginEndpointCount.get() >= profile.earlyStopSourceCount) return
                            val cleanUrl = src.url.trim()
                            if (cleanUrl.isBlank() || !seenUrls.add(cleanUrl)) return
                            val endpoint = extractStreamEndpoint(cleanUrl)
                            val label = formatLiveFallbackSourceName(provider.name, src.name, src.quality)
                            onSource(
                                src.copy(
                                    id = "live_${provider.id}_${src.id}",
                                    name = label,
                                    isSelected = false,
                                )
                            )
                            emittedForProvider++
                            val isDeprioritized = endpoint != null && endpoint in normalizedDeprioritized
                            if (!isDeprioritized) {
                                val diversityKey = endpoint ?: cleanUrl
                                if (seenFreshEndpoints.add(diversityKey)) {
                                    freshPluginEndpointCount.incrementAndGet()
                                }
                            }
                            foundCount.incrementAndGet()
                        }

                        try {
                            withContext(ioDispatcher) {
                                withTimeoutOrNull(effectiveResolveTimeoutMs) {
                                    if (scanAllProviders) {
                                        provider.resolveAllPlayableSources(matchChannel, ::emitSource)
                                    } else {
                                        val ordered = orderLiveFallbackSourcesForDiversity(
                                            sources = provider.resolvePlayableSources(matchChannel),
                                            seenFreshEndpoints = seenFreshEndpoints,
                                            deprioritizedEndpoints = normalizedDeprioritized,
                                        )
                                        ordered.forEach(::emitSource)
                                    }
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            runCatching { Log.w(TAG, "${provider.name} canlı yedek çözümleme hatası: ${error.message}") }
                        }
                    }
                }
            } finally {
                val doneCount = checkedProviders.incrementAndGet()
                onProgress(LiveDeepScanProgress(doneCount, providers.size, foundCount.get()))
            }
        }

        val completed = withTimeoutOrNull(effectiveOverallTimeoutMs) {
            val concurrency = if (scanAllProviders) profile.deepScanConcurrency.coerceAtLeast(1) else 1
            if (concurrency <= 1) {
                for (provider in providers) {
                    currentCoroutineContext().ensureActive()
                    if (!scanAllProviders && freshPluginEndpointCount.get() >= profile.earlyStopSourceCount) break
                    if (memoryLimited.get()) break
                    scanProvider(provider)
                    if (memoryLimited.get()) break
                }
            } else {
                val semaphore = Semaphore(concurrency)
                coroutineScope {
                    for (provider in providers) {
                        launch {
                            semaphore.withPermit {
                                if (!memoryLimited.get()) {
                                    scanProvider(provider)
                                }
                            }
                        }
                    }
                }
            }
            true
        }

        onProgress(
            LiveDeepScanProgress(
                checkedProviders = checkedProviders.get(),
                totalProviders = providers.size,
                foundCount = foundCount.get(),
                completed = true,
                timedOut = completed == null,
                memoryLimited = memoryLimited.get(),
            )
        )
    }

    private suspend fun loadProviderChannelsCached(
        provider: LiveFallbackProvider,
        listTimeoutMs: Long,
    ): List<Channel> {
        val now = clockMs()
        val version = providersVersionSupplier()
        val cached = providerChannelCache[provider.id]
        if (cached != null && cached.version == version && (now - cached.timestampMs) < cacheTtlMs) {
            return cached.channels
        }
        val loaded = try {
            withContext(ioDispatcher) {
                withTimeoutOrNull(listTimeoutMs) {
                    provider.getChannels()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            runCatching { Log.w(TAG, "${provider.name} canlı kanal listesi alınamadı: ${error.message}") }
            null
        } ?: return emptyList()

        if (loaded.isNotEmpty()) {
            providerChannelCache[provider.id] = CachedChannelList(version, now, loaded)
        }
        return loaded
    }

    fun clearCache() {
        providerChannelCache.clear()
    }
}

internal fun extractStreamEndpoint(url: String): String? = runCatching {
    val uri = java.net.URI(url.trim())
    val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    val port = uri.port
    if (port > 0 && port != 80 && port != 443) "$host:$port" else host
}.getOrNull()

internal fun orderLiveFallbackSourcesForDiversity(
    sources: List<StreamSource>,
    seenFreshEndpoints: Set<String>,
    deprioritizedEndpoints: Set<String>,
): List<StreamSource> {
    if (sources.size <= 1) return sources
    val unseenDistinct = mutableListOf<StreamSource>()
    val sameFreshHost = mutableListOf<StreamSource>()
    val deprioritized = mutableListOf<StreamSource>()
    val batchFreshHosts = hashSetOf<String>()
    val deprioritizedHosts = hashSetOf<String>()

    for (src in sources) {
        val cleanUrl = src.url.trim()
        if (cleanUrl.isBlank()) continue
        val ep = extractStreamEndpoint(cleanUrl)
        when {
            ep != null && ep in deprioritizedEndpoints -> {
                // Hata vermiş aynı sunucudan en fazla 1 yedek adayı en sona bırak
                if (deprioritizedHosts.add(ep)) {
                    deprioritized += src
                }
            }
            ep == null || (ep !in seenFreshEndpoints && batchFreshHosts.add(ep)) -> {
                unseenDistinct += src
            }
            else -> {
                sameFreshHost += src
            }
        }
    }
    return unseenDistinct + sameFreshHost + deprioritized
}

internal fun defaultLiveFallbackProviders(): List<LiveFallbackProvider> =
    PluginManager.getRegisteredProviders()
        .filterIsInstance<CloudStreamCatalogProvider>()
        .filter { it.supportsLiveCatalog }
        .map(::AdapterLiveFallbackProvider)

private val LIVE_PREFIX_REGEX = Regex(
    """^(?:\[\s*[a-z]{2,4}\s*]|\(\s*[a-z]{2,4}\s*\)|\|\s*[a-z]{2,4}\s*\||(?:tr|tur|turkiye|turkey|uk|us|usa|de|fr|nl|be|es|it|ru|az|ar|en|int|eu|vip)(?:\s*[:|\-–—•★✦>*»/]+\s*|\s+(?=[a-z0-9]))|(?:ulusal|spor|haber)\s*[:|\-–—•★✦>*»/]+|[a-z]{2,4}\s*[:|])\s*""",
    RegexOption.IGNORE_CASE,
)
private val LIVE_BACKUP_TAG_REGEX = Regex(
    """[\[(]?\s*(?:yedek|backup|alt(?:ernatif)?|server|sunucu|kaynak|link|mirror)\s*\d*\s*[\])]?""",
    RegexOption.IGNORE_CASE,
)
private val LIVE_QUALITY_TAG_REGEX = Regex(
    """\b(?:4k|8k|uhd|ultra\s*hd|fhd|full\s*hd|hd|sd|hq|lq|hevc|hdr|10bit|h\.?265|h\.?264|x\.?265|x\.?264|raw|hfr|25fps|30fps|50fps|60fps|2160p|1080p|720p|576p|480p|360p|orijinal|original|vip|canli|live)\b""",
    RegexOption.IGNORE_CASE,
)
private val LIVE_SPORT_ALIAS_REGEX = Regex("""sports?\b""", RegexOption.IGNORE_CASE)
private val LIVE_CS3_PROVIDER_REGEX = Regex("""^cs3://([^/?#]+)""", RegexOption.IGNORE_CASE)
private val LIVE_NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")
private val LETTER_DIGIT_BOUNDARY = Regex("""([a-z])(\d)""")
private val DIGIT_LETTER_BOUNDARY = Regex("""(\d)([a-z])""")

internal fun isLiveChannelCandidate(channel: Channel): Boolean {
    val cat = channel.category.trim()
    val url = channel.streamUrl.trim()
    val isVod = cat.equals("Filmler", ignoreCase = true) ||
        cat.equals("Diziler", ignoreCase = true) ||
        url.endsWith(".mp4", ignoreCase = true) ||
        url.endsWith(".mkv", ignoreCase = true)
    return !isVod && channel.name.trim().length >= 2
}

internal fun extractProviderIdFromChannel(channel: Channel): String? {
    val ref = (channel.resolverUrl ?: channel.streamUrl).trim()
    return LIVE_CS3_PROVIDER_REGEX.find(ref)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
}

internal fun normalizeLiveChannelName(raw: String): String {
    var text = foldTurkishAscii(raw).trim()
    // Strip up to 2 leading country/group prefixes (e.g. "TR: | ...")
    repeat(2) {
        val next = LIVE_PREFIX_REGEX.replaceFirst(text, "").trim()
        if (next == text) return@repeat
        text = next
    }
    text = LIVE_BACKUP_TAG_REGEX.replace(text, " ")
    text = LIVE_QUALITY_TAG_REGEX.replace(text, " ")
    text = LIVE_NON_ALNUM_REGEX.replace(text, " ").trim()
    text = LETTER_DIGIT_BOUNDARY.replace(text, "$1 $2")
    text = DIGIT_LETTER_BOUNDARY.replace(text, "$1 $2")
    text = LIVE_SPORT_ALIAS_REGEX.replace(text, "spor")
    return text.replace(Regex("""\s+"""), " ").trim()
}

private fun stripTrailingTvToken(normalized: String): String {
    if (!normalized.endsWith(" tv")) return normalized
    val stem = normalized.removeSuffix(" tv").trim()
    return if (stem.length >= 2 && stem.any { it in 'a'..'z' }) stem else normalized
}

internal fun extractLiveChannelNumbers(normalized: String): List<String> =
    normalized.split(' ').filter { token -> token.isNotEmpty() && token.all(Char::isDigit) }

internal fun scoreLiveChannelMatch(targetName: String, candidateName: String): Int {
    val q = normalizeLiveChannelName(targetName)
    if (q.length < 2) return 0
    return scoreLiveChannelMatchPrecomputed(q, extractLiveChannelNumbers(q), q.replace(" ", ""), candidateName)
}

private fun scoreLiveChannelMatchPrecomputed(
    targetNormalized: String,
    targetNumbers: List<String>,
    targetCompact: String,
    candidateName: String,
): Int {
    val t = normalizeLiveChannelName(candidateName)
    if (t.length < 2) return 0

    // Hard channel-number lock: TRT 1 != TRT 2, beIN Sports 1 != beIN Sports 2, TV8 != TV 8.5
    if (targetNumbers != extractLiveChannelNumbers(t)) return 0

    if (targetNormalized == t) return 100

    val tCompact = t.replace(" ", "")
    if (targetCompact == tCompact) return 98

    // Safe trailing "TV" alias: NOW <-> NOW TV, STAR <-> STAR TV, HABERTÜRK <-> HABERTÜRK TV, A2 <-> A2 TV
    val targetNoTv = stripTrailingTvToken(targetNormalized)
    val candidateNoTv = stripTrailingTvToken(t)
    if (targetNoTv == candidateNoTv || targetNoTv.replace(" ", "") == candidateNoTv.replace(" ", "")) {
        return 96
    }

    return 0
}

internal fun hasActivePlaylistSibling(
    current: Channel,
    activePlaylistChannels: List<Channel>,
): Boolean {
    if (activePlaylistChannels.size <= 1) return false
    val q = normalizeLiveChannelName(current.name)
    if (q.length < 2) return false
    val qNums = extractLiveChannelNumbers(q)
    val qCompact = q.replace(" ", "")
    val currentUrl = current.streamUrl.trim()
    for (candidate in activePlaylistChannels) {
        if (candidate.id == current.id || candidate.isIptvAdult != current.isIptvAdult) continue
        val url = candidate.streamUrl.trim()
        if (url.isBlank() || url == currentUrl || url.startsWith("cs3://", ignoreCase = true)) continue
        if (scoreLiveChannelMatchPrecomputed(q, qNums, qCompact, candidate.name) >= LiveChannelFallbackFinder.MIN_MATCH_SCORE) {
            return true
        }
    }
    return false
}

internal fun findActivePlaylistSiblings(
    current: Channel,
    activePlaylistChannels: List<Channel>,
    limit: Int = 3,
): List<Channel> {
    if (activePlaylistChannels.isEmpty()) return emptyList()
    val q = normalizeLiveChannelName(current.name)
    if (q.length < 2) return emptyList()
    val qNums = extractLiveChannelNumbers(q)
    val qCompact = q.replace(" ", "")
    val currentUrl = current.streamUrl.trim()
    return activePlaylistChannels
        .asSequence()
        .filter { candidate ->
            candidate.id != current.id &&
                candidate.isIptvAdult == current.isIptvAdult &&
                candidate.streamUrl.isNotBlank() &&
                candidate.streamUrl.trim() != currentUrl &&
                !candidate.streamUrl.trim().startsWith("cs3://", ignoreCase = true)
        }
        .map { candidate -> candidate to scoreLiveChannelMatchPrecomputed(q, qNums, qCompact, candidate.name) }
        .filter { (_, score) -> score >= LiveChannelFallbackFinder.MIN_MATCH_SCORE }
        .sortedByDescending { (_, score) -> score }
        .map { (candidate, _) -> candidate }
        .distinctBy { it.streamUrl.trim() }
        .take(limit)
        .toList()
}

internal fun liveSiblingSqlLikePatterns(normalizedName: String): List<String> {
    val effectiveName = stripTrailingTvToken(normalizedName)
    val tokens = effectiveName.split(' ').filter { it.isNotBlank() }
    if (tokens.isEmpty()) return emptyList()
    val exact = "%" + tokens.joinToString("%") + "%"
    val turkishWild = "%" + tokens.joinToString("%") { token ->
        buildString(token.length) {
            for (ch in token) {
                when (ch) {
                    'c', 'g', 'i', 'o', 's', 'u' -> append('_')
                    else -> append(ch)
                }
            }
        }
    } + "%"
    return if (turkishWild == exact || tokens.sumOf { it.length } < 4) listOf(exact) else listOf(exact, turkishWild)
}

internal fun buildIptvPlaylistSources(
    current: Channel,
    siblings: List<Channel>,
): List<StreamSource> {
    val activeUrl = current.streamUrl.trim()
    val originalUrl = (current.resolverUrl?.takeIf { it.isNotBlank() && !it.startsWith("cs3://", ignoreCase = true) }
        ?: activeUrl.takeIf { it.isNotBlank() && !it.startsWith("cs3://", ignoreCase = true) })
        ?.trim()
        .orEmpty()
    val merged = mutableListOf<StreamSource>()
    val seenUrls = hashSetOf<String>()

    // Mevcut kaynakları (ör. otomatik yedek veya Derin Tara sonuçları) koru
    for (existing in current.sources) {
        val url = existing.url.trim()
        if (url.isBlank() || !seenUrls.add(url)) continue
        merged += existing.copy(isSelected = activeUrl.isNotBlank() && url == activeUrl)
    }

    // Asıl IPTV bağlantısı listede henüz yoksa en başa ekle
    if (originalUrl.isNotBlank() && seenUrls.add(originalUrl)) {
        merged.add(
            0,
            StreamSource(
                id = "iptv_current_${current.id}",
                name = current.name,
                url = originalUrl,
                headers = current.headers,
                isSelected = activeUrl.isNotBlank() && originalUrl == activeUrl,
                cloudPlayback = current.cloudPlayback,
            )
        )
    }

    // Aktif IPTV listesindeki aynı kanalın diğer sürümleri (FHD, HD, SD, HEVC, Yedek vb.)
    for (sibling in siblings) {
        val rawUrl = sibling.streamUrl.trim()
        if (rawUrl.isBlank() || rawUrl.startsWith("cs3://", ignoreCase = true)) continue
        if (!seenUrls.add(rawUrl)) continue
        merged += StreamSource(
            id = "live_sib_${sibling.id}",
            name = AppStrings.get(R.string.plugin_err_backup_source_named, sibling.name),
            url = rawUrl,
            headers = sibling.headers,
            isSelected = activeUrl.isNotBlank() && rawUrl == activeUrl,
            cloudPlayback = sibling.cloudPlayback,
        )
    }

    return merged
}

internal fun formatLiveFallbackSourceName(
    providerName: String,
    rawSourceName: String,
    quality: Int,
): String {
    val cleanProvider = providerName.trim()
    val cleanRaw = rawSourceName.trim()
    val rawWithQuality = if (quality > 0 && !cleanRaw.contains("${quality}p", ignoreCase = true)) {
        "$cleanRaw (${quality}p)"
    } else {
        cleanRaw
    }
    val parts = buildList {
        add(AppStrings.get(R.string.plugin_err_backup_label))
        if (cleanProvider.isNotBlank() && !rawWithQuality.startsWith(cleanProvider, ignoreCase = true)) {
            add(cleanProvider)
        }
        if (rawWithQuality.isNotBlank()) add(rawWithQuality)
    }
    return parts.joinToString(" · ")
}
