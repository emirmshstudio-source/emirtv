package com.example.emirtv.plugin

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaProviderSearchResult
import com.example.emirtv.plugin.model.CloudMediaRow
import com.example.emirtv.plugin.model.CloudMediaSearchFailure
import com.example.emirtv.plugin.model.CloudMediaSearchProvider
import com.lagradost.cloudstream3.TvType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import android.util.Log

object CloudMediaCatalog {
    private const val TAG = "CloudMediaCatalog"
    private const val REQUEST_TIMEOUT_MS = 20_000L
    private const val ALL_SEARCH_PROVIDER_TIMEOUT_MS = 8_000L
    private const val ALL_SEARCH_OVERALL_TIMEOUT_MS = 18_000L
    private const val ALL_SEARCH_CONCURRENCY = 4
    private const val MIN_REQUEST_TIMEOUT_MS = 5_000L
    private val mediaTypes = setOf(
        TvType.Movie,
        TvType.AnimeMovie,
        TvType.TvSeries,
        TvType.AsianDrama,
        TvType.Anime,
        TvType.Cartoon,
        TvType.Documentary,
        TvType.Torrent,
        TvType.Others,
        TvType.CustomMedia,
        TvType.NSFW,
        TvType.OVA,
        TvType.Live,
    )
    private data class CachedRows(val revision: Int, val timestamp: Long, val rows: List<CloudMediaRow>)
    private val rowCache = java.util.concurrent.ConcurrentHashMap<String, CachedRows>()
    private const val CACHE_TTL_MS = 15 * 60 * 1000L // 15 dakika

    suspend fun getRows(providerId: String? = null, forceRefresh: Boolean = false): List<CloudMediaRow> {
        val revision = providerId?.let(PluginManager::getProviderRevision) ?: PluginManager.getProvidersVersion()
        val cacheKey = providerId?.lowercase() ?: "all"
        if (!forceRefresh) {
            val cached = rowCache[cacheKey]
            if (cached != null && cached.revision == revision &&
                (System.currentTimeMillis() - cached.timestamp) < CACHE_TTL_MS && cached.rows.isNotEmpty()) {
                return cached.rows
            }
        }
        val failures = java.util.concurrent.CopyOnWriteArrayList<Exception>()
        val result = supervisorScope {
            val permits = Semaphore(3)
            PluginManager.getRegisteredProviders()
                .filterIsInstance<CloudStreamCatalogProvider>()
                .filter { providerId == null || it.id.equals(providerId, ignoreCase = true) }
                .map { catalogProvider ->
                    async(Dispatchers.IO) {
                        permits.withPermit {
                            run {
                                try {
                                    val provider = (catalogProvider as? CloudStreamPluginAdapter)
                                        ?: (PluginManager.getProvider(catalogProvider.id) as? CloudStreamPluginAdapter)
                                        ?: return@run emptyList()
                                    if (forceRefresh) provider.clearContentTypes()
                                    provider.getCatalogRows(includeDedicatedLivePages = false)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    failures += e
                                    Log.w(TAG, "${catalogProvider.name} satırları alınamadı: ${e.message}")
                                    emptyList()
                                }
                            }
                        }
                    }
                }
                .awaitAll()
                .flatten()
        }
        if (result.isEmpty() && failures.isNotEmpty()) throw failures.first()
        if (result.isNotEmpty()) {
            rowCache[cacheKey] = CachedRows(revision, System.currentTimeMillis(), result)
        }
        return result
    }

    suspend fun getNextRows(row: CloudMediaRow): List<CloudMediaRow> {
        val request = row.request ?: return emptyList()
        val providerId = row.items.firstOrNull()?.providerId ?: return emptyList()
        val provider = PluginManager.getProvider(providerId) as? CloudStreamPluginAdapter
            ?: error(AppStrings.get(R.string.plugin_err_not_found_id, providerId))
        return provider.getCatalogPage(row.page + 1, request)
    }

    fun clearCache(providerId: String? = null) {
        if (providerId != null) {
            rowCache.remove(providerId.lowercase())
            rowCache.remove("all")
        } else {
            rowCache.clear()
        }
    }

    fun clearCache(providerIds: Collection<String>) {
        if (providerIds.isEmpty()) return
        providerIds.forEach { rowCache.remove(it.trim().lowercase()) }
        rowCache.remove("all")
    }

    fun availableSearchProviders(): List<CloudMediaSearchProvider> = searchProviders().map { provider ->
        CloudMediaSearchProvider(provider.id, provider.name, provider.supportedTvTypes.map { it.toMediaType() }.toSet())
    }.sortedBy { it.name.lowercase() }

    private fun searchProviders() = PluginManager.getRegisteredProviders()
        .filterIsInstance<CloudStreamCatalogProvider>()
        .filter { provider -> provider.supportedTvTypes.any(mediaTypes::contains) }

    fun search(query: String, providerId: String? = null, providerIds: Set<String>? = null): Flow<CloudMediaProviderSearchResult> = channelFlow {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return@channelFlow

        val isAllSearch = providerId == null && providerIds == null
        val filtered = searchProviders()
            .filter { providerId == null || it.id.equals(providerId, ignoreCase = true) }
            .filter { providerIds == null || it.id in providerIds }
            .filter { !isAllSearch || !isLiveOnlySearchProvider(it) }
        val providers = if (isAllSearch) orderAllSearchProviders(filtered) else filtered
        val permits = Semaphore(if (isAllSearch) ALL_SEARCH_CONCURRENCY else 3)
        val maxTimeoutMs = if (isAllSearch) ALL_SEARCH_PROVIDER_TIMEOUT_MS else REQUEST_TIMEOUT_MS

        val runAll: suspend () -> Unit = {
            supervisorScope {
                providers.map { provider ->
                    launch(Dispatchers.IO) {
                        val result = permits.withPermit { searchProvider(provider, cleanQuery, maxTimeoutMs) }
                        send(result)
                    }
                }.joinAll()
            }
        }
        if (isAllSearch) {
            withTimeoutOrNull(ALL_SEARCH_OVERALL_TIMEOUT_MS) { runAll() }
        } else {
            runAll()
        }
    }

    private fun isLiveOnlySearchProvider(provider: CloudStreamCatalogProvider): Boolean {
        val types = provider.supportedTvTypes
        return types.isNotEmpty() && types.all { it == TvType.Live }
    }

    private fun orderAllSearchProviders(providers: List<CloudStreamCatalogProvider>): List<CloudStreamCatalogProvider> {
        if (providers.size <= 1) return providers
        val scorecard = if (com.example.emirtv.EmirTvApplication.appContext != null) {
            TurkishProviderScorecard.shared
        } else {
            null
        }
        return providers.withIndex()
            .sortedWith(
                compareBy<IndexedValue<CloudStreamCatalogProvider>> { (_, p) ->
                    val types = p.supportedTvTypes
                    isSpecialtyOnlyTvTypes(types, isSeries = false) && isSpecialtyOnlyTvTypes(types, isSeries = true)
                }
                    .thenBy { (_, p) ->
                        if (scorecard == null) false
                        else {
                            val movie = scorecard.statsFor(p.id, isSeries = false)
                            val series = scorecard.statsFor(p.id, isSeries = true)
                            movie.isPoor && (series.isPoor || series.isNew)
                        }
                    }
                    .thenByDescending { (_, p) -> isTurkishLanguageTag(p.apiLang) }
                    .thenByDescending { (_, p) ->
                        if (scorecard == null) 0f
                        else maxOf(
                            scorecard.scoreFor(scorecard.statsFor(p.id, isSeries = false)),
                            scorecard.scoreFor(scorecard.statsFor(p.id, isSeries = true)),
                        )
                    }
                    .thenBy { it.index }
            )
            .map { it.value }
    }

    private suspend fun searchProvider(
        catalogProvider: CloudStreamCatalogProvider,
        query: String,
        maxTimeoutMs: Long = REQUEST_TIMEOUT_MS,
    ): CloudMediaProviderSearchResult {
        val provider = (catalogProvider as? CloudStreamPluginAdapter)
            ?: (PluginManager.getProvider(catalogProvider.id) as? CloudStreamPluginAdapter)
            ?: return CloudMediaProviderSearchResult(
                catalogProvider.id,
                catalogProvider.name,
                failure = CloudMediaSearchFailure.FAILED,
            )
        val requestedTimeout = provider.mainApi.searchTimeoutMs ?: maxTimeoutMs
        val timeout = requestedTimeout.coerceIn(MIN_REQUEST_TIMEOUT_MS, maxTimeoutMs)
        return try {
            val items = withTimeout(timeout) {
                provider.searchMedia(query)
            }
            CloudMediaProviderSearchResult(provider.id, provider.name, items)
        } catch (timeoutError: TimeoutCancellationException) {
            Log.w(TAG, "${provider.name} araması zaman aşımına uğradı")
            CloudMediaProviderSearchResult(
                provider.id,
                provider.name,
                failure = CloudMediaSearchFailure.TIMED_OUT,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (unsupported: NotImplementedError) {
            Log.w(TAG, "${provider.name} arama desteklemiyor")
            CloudMediaProviderSearchResult(
                provider.id,
                provider.name,
                failure = CloudMediaSearchFailure.UNSUPPORTED,
            )
        } catch (error: Exception) {
            Log.w(TAG, "${provider.name} araması başarısız: ${error::class.java.simpleName}")
            CloudMediaProviderSearchResult(
                provider.id,
                provider.name,
                failure = CloudMediaSearchFailure.FAILED,
            )
        } catch (error: LinkageError) {
            Log.w(TAG, "${provider.name} araması uyumsuz: ${error::class.java.simpleName}")
            CloudMediaProviderSearchResult(
                provider.id,
                provider.name,
                failure = CloudMediaSearchFailure.FAILED,
            )
        }
    }

    suspend fun loadDetails(item: CloudMediaItem): CloudMediaDetails? {
        val provider = PluginManager.getProvider(item.providerId) as? CloudStreamPluginAdapter
            ?: return null
        return withTimeoutOrNull(REQUEST_TIMEOUT_MS) { provider.loadDetails(item) }
    }

    fun playbackUrl(item: CloudMediaItem, data: String): String? {
        val provider = PluginManager.getProvider(item.providerId) as? CloudStreamPluginAdapter
            ?: return null
        return provider.playbackUrl(data)
    }
}
