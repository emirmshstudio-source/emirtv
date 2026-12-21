package com.example.emirtv.plugin

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.util.Log
import com.example.emirtv.EmirTvApplication
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.model.StreamSource
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.plugin.model.MediaExternalIds
import com.lagradost.cloudstream3.TvType
import kotlin.math.abs
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

enum class TurkishMatchLevel(val priority: Int) {
    DUBBED(3),
    SUBBED(2),
    TURKISH(1),
    OTHER(0);

    val badge: String?
        get() = when (this) {
            DUBBED -> SourceSearchLanguage.TURKISH.dubBadge
            SUBBED -> SourceSearchLanguage.TURKISH.subBadge
            TURKISH -> SourceSearchLanguage.TURKISH.siteBadge
            OTHER -> null
        }

    val isTurkish: Boolean get() = this != OTHER
}

enum class TurkishSearchPhase {
    SEARCHING,
    RESOLVING,
}

data class TurkishSourceQuery(
    val title: String,
    val rawTitle: String,
    val year: Int?,
    val isSeries: Boolean,
    val season: Int?,
    val episode: Int?,
    val excludeProviderId: String?,
    val ids: MediaExternalIds = MediaExternalIds(),
    val durationMinutes: Int? = null,
    /** Normalize edilmiş oyuncu adları. */
    val actors: Set<String> = emptySet(),
) {
    val fingerprint: MediaFingerprint
        get() = MediaFingerprint(year, ids, durationMinutes, actors, isSeries)
}

data class TurkishSourceProgress(
    val phase: TurkishSearchPhase,
    val checkedProviders: Int,
    val totalProviders: Int,
    val foundTurkishCount: Int,
    val completed: Boolean = false,
    val timedOut: Boolean = false,
    val memoryLimited: Boolean = false,
    val foundDubbedCount: Int = 0,
)

internal interface TurkishSourceProvider {
    val id: String
    val name: String
    val isTurkishLanguage: Boolean
    fun supports(isSeries: Boolean): Boolean
    fun isSpecialtyOnly(isSeries: Boolean): Boolean = false
    suspend fun search(query: String): List<CloudMediaItem>
    suspend fun loadDetails(item: CloudMediaItem): CloudMediaDetails?
    suspend fun collectLinks(data: String, timeoutMs: Long): CollectedCloudLinks
}

private class AdapterTurkishSourceProvider(
    private val catalogProvider: CloudStreamCatalogProvider,
) : TurkishSourceProvider {
    @Volatile private var resolvedAdapter: CloudStreamPluginAdapter? = catalogProvider as? CloudStreamPluginAdapter

    private fun ensureAdapter(): CloudStreamPluginAdapter? {
        resolvedAdapter?.let { return it }
        val loaded = PluginManager.getProvider(catalogProvider.id) as? CloudStreamPluginAdapter
        if (loaded != null) resolvedAdapter = loaded
        return loaded
    }

    override val id: String get() = catalogProvider.id
    override val name: String get() = catalogProvider.name
    override val isTurkishLanguage: Boolean
        get() = isTurkishLanguageTag(catalogProvider.apiLang)

    override fun supports(isSeries: Boolean): Boolean {
        if (!catalogProvider.supportsMediaCatalog) return false
        val types = catalogProvider.supportedTvTypes
        if (types.isEmpty()) return true
        return if (isSeries) {
            types.any { it in SERIES_TV_TYPES }
        } else {
            types.any { it in MOVIE_TV_TYPES }
        }
    }

    override fun isSpecialtyOnly(isSeries: Boolean): Boolean =
        isSpecialtyOnlyTvTypes(catalogProvider.supportedTvTypes, isSeries)

    override suspend fun search(query: String): List<CloudMediaItem> =
        ensureAdapter()?.searchMedia(query).orEmpty()

    override suspend fun loadDetails(item: CloudMediaItem): CloudMediaDetails? =
        ensureAdapter()?.loadDetails(item)

    override suspend fun collectLinks(data: String, timeoutMs: Long): CollectedCloudLinks {
        val adapter = ensureAdapter() ?: return CollectedCloudLinks(emptyList(), emptyList())
        return collectCloudStreamSourcesAndSubtitles(adapter.mainApi, data, timeoutMs)
    }

    companion object {
        private val MOVIE_TV_TYPES = setOf(
            TvType.Movie,
            TvType.AnimeMovie,
            TvType.Documentary,
            TvType.Torrent,
            TvType.Others,
            TvType.CustomMedia,
        )
        private val SERIES_TV_TYPES = setOf(
            TvType.TvSeries,
            TvType.AsianDrama,
            TvType.Anime,
            TvType.Cartoon,
            TvType.OVA,
            TvType.Documentary,
            TvType.Torrent,
            TvType.Others,
            TvType.CustomMedia,
        )
    }
}

data class TurkishSourceSearchProfile(
    val maxSearchProviders: Int,
    val maxDeepProviders: Int,
    val maxSearchConcurrency: Int,
    val maxResolveConcurrency: Int,
    val searchTimeoutMs: Long,
    val resolveTimeoutMs: Long,
    val overallTimeoutMs: Long,
    val maxSourcesPerProvider: Int,
    val earlyStopTurkishCount: Int? = null,
    val phase1EarlyStopMatches: Int? = null,
) {
    companion object {
        const val LOW_RAM_THRESHOLD_BYTES = 2L * 1024L * 1024L * 1024L
        const val MIN_AVAILABLE_RAM_BYTES = 150L * 1024L * 1024L

        val STANDARD = TurkishSourceSearchProfile(
            maxSearchProviders = 15,
            maxDeepProviders = 8,
            maxSearchConcurrency = 2,
            maxResolveConcurrency = 1,
            searchTimeoutMs = 4_000L,
            resolveTimeoutMs = 5_000L,
            overallTimeoutMs = 25_000L,
            maxSourcesPerProvider = 4,
            earlyStopTurkishCount = 5,
            phase1EarlyStopMatches = 8,
        )

        val COMPACT_TV = TurkishSourceSearchProfile(
            maxSearchProviders = 10,
            maxDeepProviders = 6,
            maxSearchConcurrency = 2,
            maxResolveConcurrency = 1,
            searchTimeoutMs = 4_000L,
            resolveTimeoutMs = 5_000L,
            overallTimeoutMs = 20_000L,
            maxSourcesPerProvider = 4,
            earlyStopTurkishCount = 4,
            phase1EarlyStopMatches = 6,
        )

        fun forDevice(isTv: Boolean, isLowRamDevice: Boolean, totalRamBytes: Long): TurkishSourceSearchProfile {
            val lowTotalRam = totalRamBytes in 1L..LOW_RAM_THRESHOLD_BYTES
            return if (isTv || isLowRamDevice || lowTotalRam) COMPACT_TV else STANDARD
        }
    }
}

internal class TurkishSourceFinder(
    private val providersSupplier: () -> List<TurkishSourceProvider> = ::defaultTurkishSourceProviders,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val profileSupplier: () -> TurkishSourceSearchProfile = ::resolveDefaultTurkishSearchProfile,
    private val maxSearchProviders: Int? = null,
    private val maxDeepProviders: Int? = null,
    private val maxConcurrency: Int? = null,
    private val maxResolveConcurrency: Int? = null,
    private val searchTimeoutMs: Long? = null,
    private val resolveTimeoutMs: Long? = null,
    private val overallTimeoutMs: Long? = null,
    private val maxSourcesPerProvider: Int? = null,
    private val earlyStopTurkishCount: Int? = null,
    private val phase1EarlyStopMatches: Int? = null,
    private val heapPressuredCheck: () -> Boolean = ::isDeviceMemoryPressured,
    private val manifestInspector: suspend (StreamSource) -> String? = ::fetchHlsManifestSnippet,
    /** Filmin diğer dildeki adı için; null ise yalnızca izlenen adla aranır. */
    private val alternateTitleResolver: AlternateTitleResolver? = WikidataTitleResolver.shared,
    /** Adı farklı yazılmış sonuçlardan eklenti başına denenecek en fazla aday; 0 ise kapalı. */
    private val maxAlternateTitleCandidates: Int = DEFAULT_MAX_ALTERNATE_TITLE_CANDIDATES,
    private val scorecard: TurkishProviderScorecard? = defaultTurkishProviderScorecard(),
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    companion object {
        private const val TAG = "TurkishSourceFinder"
        const val DEFAULT_MAX_ALTERNATE_TITLE_CANDIDATES = 2
        private const val ALTERNATE_TITLE_LOOKUP_TIMEOUT_MS = 4_000L
        private const val MAX_PROVIDER_VERIFY_BUDGET_MS = 8_000L
        const val MIN_MATCH_SCORE = 75
        const val AUTO_RECOVERY_MIN_MATCH_SCORE = 90
        private const val MAX_EPISODE_VARIANTS = 2
        private const val MAX_MANIFEST_PROBES_PER_PROVIDER = 3
        private const val MANIFEST_PROBE_TIMEOUT_MS = 1_500L

        /**
         * Aynı adlı adaylardan tutmayan elendiğinde aynı eklentide denenecek en fazla aday. Cihaz ölçümünde
         * doğru filmin bulunduğu 1.774 senaryonun 64'ünde doğru film 4. veya 5. sıradaydı (ör. beş ayrı Joker).
         */
        private const val MAX_TITLE_CANDIDATES_PER_PROVIDER = 5
    }

    private fun activeProfile(): TurkishSourceSearchProfile {
        val base = profileSupplier()
        return base.copy(
            maxSearchProviders = maxSearchProviders ?: base.maxSearchProviders,
            maxDeepProviders = maxDeepProviders ?: base.maxDeepProviders,
            maxSearchConcurrency = maxConcurrency ?: base.maxSearchConcurrency,
            maxResolveConcurrency = maxResolveConcurrency ?: base.maxResolveConcurrency,
            searchTimeoutMs = searchTimeoutMs ?: base.searchTimeoutMs,
            resolveTimeoutMs = resolveTimeoutMs ?: base.resolveTimeoutMs,
            overallTimeoutMs = overallTimeoutMs ?: base.overallTimeoutMs,
            maxSourcesPerProvider = maxSourcesPerProvider ?: base.maxSourcesPerProvider,
            earlyStopTurkishCount = earlyStopTurkishCount ?: base.earlyStopTurkishCount,
            phase1EarlyStopMatches = phase1EarlyStopMatches ?: base.phase1EarlyStopMatches,
        )
    }

    fun hasEligibleProviders(channel: Channel?): Boolean {
        val query = channel?.let(::parseTurkishSourceQuery) ?: return false
        return eligibleProviders(query, activeProfile()).isNotEmpty()
    }

    private fun eligibleProviders(
        query: TurkishSourceQuery,
        profile: TurkishSourceSearchProfile,
    ): List<TurkishSourceProvider> {
        val supported = providersSupplier().filter { provider ->
            provider.supports(query.isSeries) &&
                (query.excludeProviderId == null || !provider.id.equals(query.excludeProviderId, ignoreCase = true))
        }
        return scorecard?.selectProviders(supported, query.isSeries, profile.maxSearchProviders)
            ?: supported
                .sortedWith(
                    compareBy<TurkishSourceProvider> { it.isSpecialtyOnly(query.isSeries) }
                        .thenByDescending { it.isTurkishLanguage }
                )
                .take(profile.maxSearchProviders)
    }

    /**
     * @param requireVerifiedMatch true ise yalnızca yılı veya kimliği doğrulanmış eşleşmeler [onSource]'a gider.
     * Doğrulanamayanlar [onUnverifiedSource] verilmişse oraya gider (otomatik geçiş için kullanılmamalı), verilmemişse atlanır.
     */
    suspend fun find(
        channel: Channel,
        onSource: (StreamSource, TurkishMatchLevel) -> Unit,
        onProgress: (TurkishSourceProgress) -> Unit = {},
        includeNonTurkishFallback: Boolean = false,
        skipTrailers: Boolean = false,
        minMatchScore: Int = MIN_MATCH_SCORE,
        requireVerifiedMatch: Boolean = false,
        onUnverifiedSource: ((StreamSource, TurkishMatchLevel) -> Unit)? = null,
        existingUrls: Set<String> = emptySet(),
        preferDubbedSearch: Boolean = false,
        targetLanguage: SourceSearchLanguage = SourceSearchLanguage.TURKISH,
    ) {
        val query = parseTurkishSourceQuery(channel) ?: run {
            onProgress(TurkishSourceProgress(TurkishSearchPhase.SEARCHING, 0, 0, 0, completed = true))
            return
        }
        val profile = activeProfile()
        val providers = eligibleProviders(query, profile)
        if (providers.isEmpty()) {
            onProgress(TurkishSourceProgress(TurkishSearchPhase.SEARCHING, 0, 0, 0, completed = true))
            return
        }

        val foundCount = AtomicInteger(0)
        val foundDubbedCount = AtomicInteger(0)
        val dubbedProviders = ConcurrentHashMap.newKeySet<String>()
        val knownExistingUrls = existingUrls.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.toHashSet()
        val searchChecked = AtomicInteger(0)
        val resolveChecked = AtomicInteger(0)
        var resolveTotal = 0
        var memoryLimited = false

        onProgress(
            TurkishSourceProgress(
                phase = TurkishSearchPhase.SEARCHING,
                checkedProviders = 0,
                totalProviders = providers.size,
                foundTurkishCount = 0,
                foundDubbedCount = 0,
            )
        )

        // Filmin diğer dildeki adları yalnızca bir eklentide ad tutmadığında ve bir kez sorulur.
        val alternateTitleLock = Mutex()
        var alternateTitleCache: List<String>? = null
        suspend fun alternateTitles(): List<String> {
            val imdbId = query.ids.imdb ?: return emptyList()
            val resolver = alternateTitleResolver ?: return emptyList()
            return alternateTitleLock.withLock {
                alternateTitleCache ?: run {
                    val resolved = try {
                        withTimeoutOrNull(ALTERNATE_TITLE_LOOKUP_TIMEOUT_MS) { resolver.titlesFor(imdbId) }.orEmpty()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        runCatching { Log.w(TAG, "Diğer dildeki ad alınamadı: ${error.message}") }
                        emptyList()
                    }
                    val ownTitle = normalizeTitleForMatch(query.title)
                    resolved.asSequence()
                        .map(::cleanTitleForSearch)
                        .filter { it.length >= 2 && normalizeTitleForMatch(it) != ownTitle }
                        .distinctBy(::normalizeTitleForMatch)
                        .toList()
                        .also { alternateTitleCache = it }
                }
            }
        }

        val runOutcomes = ConcurrentHashMap<String, ProviderRunOutcome>()
        val strongPhase1Matches = AtomicInteger(0)
        val phase1EarlyStopLimit = profile.phase1EarlyStopMatches

        val completed = withTimeoutOrNull(profile.overallTimeoutMs) {
            // Faz 1: Diğer eklentilerde hızlı başlık eşleşmesi ara (sınırlı paralellik + kısa timeout)
            val searchPermits = Semaphore(profile.maxSearchConcurrency.coerceAtLeast(1))
            val matches = supervisorScope {
                providers.map { provider ->
                    async(ioDispatcher) {
                        searchPermits.withPermit {
                            currentCoroutineContext().ensureActive()
                            if (phase1EarlyStopLimit != null && strongPhase1Matches.get() >= phase1EarlyStopLimit) {
                                return@withPermit null
                            }
                            if (heapPressuredCheck()) {
                                memoryLimited = true
                                return@withPermit null
                            }
                            val searchStartMs = clockMs()
                            val knownTitles = mutableListOf(query.title)
                            val foundItems = mutableListOf<CloudMediaItem>()
                            var titleCandidates: List<Pair<CloudMediaItem, Int>> = emptyList()
                            var anySearchFailed = false
                            var anySearchSucceeded = false
                            try {
                                val first = searchSafely(provider, query.title, profile.searchTimeoutMs)
                                anySearchFailed = first.failed
                                anySearchSucceeded = !first.failed
                                foundItems += first.items
                                titleCandidates = rankTitleCandidates(query, knownTitles, foundItems, minMatchScore)
                                // Devam filmi numarasını yazmayan eklentiler tam adla bulamayabiliyor; kök adla bir kez daha ara.
                                // Sonuçlar yine izlenen tam adla puanlanır, ilk film ("İllegal Hayatlar") eşleşmez.
                                if (titleCandidates.isEmpty()) {
                                    installmentBaseSearchTitle(query.title)?.let { baseTitle ->
                                        val baseAttempt = searchSafely(provider, baseTitle, profile.searchTimeoutMs)
                                        anySearchFailed = anySearchFailed || baseAttempt.failed
                                        anySearchSucceeded = anySearchSucceeded || !baseAttempt.failed
                                        foundItems += baseAttempt.items
                                        titleCandidates = rankTitleCandidates(query, knownTitles, foundItems, minMatchScore)
                                    }
                                }
                                // Ad bu eklentide hiç tutmadıysa ve filmin IMDb numarası biliniyorsa diğer dildeki adıyla bir kez daha ara.
                                if (titleCandidates.isEmpty()) {
                                    val alternates = alternateTitles()
                                    val otherTitle = if (provider.isTurkishLanguage) {
                                        alternates.firstOrNull()
                                    } else {
                                        alternates.getOrNull(1) ?: alternates.firstOrNull()
                                    }
                                    if (otherTitle != null) {
                                        knownTitles += otherTitle
                                        val altAttempt = searchSafely(provider, otherTitle, profile.searchTimeoutMs)
                                        anySearchFailed = anySearchFailed || altAttempt.failed
                                        anySearchSucceeded = anySearchSucceeded || !altAttempt.failed
                                        foundItems += altAttempt.items
                                        titleCandidates = rankTitleCandidates(query, knownTitles, foundItems, minMatchScore)
                                    }
                                }
                            } finally {
                                val done = searchChecked.incrementAndGet()
                                onProgress(
                                    TurkishSourceProgress(
                                        phase = TurkishSearchPhase.SEARCHING,
                                        checkedProviders = done,
                                        totalProviders = providers.size,
                                        foundTurkishCount = foundCount.get(),
                                    )
                                )
                            }
                            val searchElapsedMs = (clockMs() - searchStartMs).coerceAtLeast(1L)
                            if (titleCandidates.isNotEmpty()) {
                                strongPhase1Matches.incrementAndGet()
                            }
                            // Eklentinin aramada getirdiği, adı farklı yazılmış sonuçlar ("Alaaddin", "Dune: Çöl Gezegeni")
                            val titleIds = titleCandidates.mapTo(hashSetOf()) { it.first.id }
                            val alternateCandidates = foundItems.asSequence()
                                .distinctBy { it.id }
                                .filter { it.id !in titleIds && isPlausibleAlternateTitle(query, it) }
                                .take(maxAlternateTitleCandidates.coerceAtLeast(0))
                                .toList()
                            if (titleCandidates.isEmpty() && alternateCandidates.isEmpty()) {
                                val outcome = if (anySearchFailed && !anySearchSucceeded) {
                                    ProviderRunResult.FAILURE
                                } else {
                                    ProviderRunResult.EMPTY
                                }
                                runOutcomes[provider.id] = ProviderRunOutcome(outcome, searchElapsedMs)
                                null
                            } else {
                                MatchedProvider(
                                    provider = provider,
                                    candidates = titleCandidates.map { it.first },
                                    alternateCandidates = alternateCandidates,
                                    score = titleCandidates.firstOrNull()?.second ?: 0,
                                    searchElapsedMs = searchElapsedMs,
                                    hasDubHint = titleCandidates.any { (item, _) ->
                                        hasPureDublajHint(item.title, emptyList(), item.dubStatuses)
                                    },
                                )
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }

            currentCoroutineContext().ensureActive()

            // Adı tutan, dublaj sinyali taşıyan ve genel türdeki eklentiler önce; yalnızca farklı adlı sonucu olanlar kalan yerlere girer.
            val topMatches = matches
                .sortedWith(
                    compareByDescending<MatchedProvider> { it.candidates.isNotEmpty() }
                        .thenByDescending { preferDubbedSearch && it.hasDubHint }
                        .thenBy { it.provider.isSpecialtyOnly(query.isSeries) }
                        .thenByDescending { it.provider.isTurkishLanguage }
                        .thenByDescending { it.score }
                )
                .take(profile.maxDeepProviders)

            resolveTotal = topMatches.size
            if (topMatches.isEmpty()) return@withTimeoutOrNull true

            onProgress(
                TurkishSourceProgress(
                    phase = TurkishSearchPhase.RESOLVING,
                    checkedProviders = 0,
                    totalProviders = topMatches.size,
                    foundTurkishCount = 0,
                    foundDubbedCount = 0,
                )
            )

            // Faz 2: En iyi eşleşen eklentilerde düşük bellekli sıralı (varsayılan 1) derin bağlantı + altyazı denetimi
            val resolvePermits = Semaphore(profile.maxResolveConcurrency.coerceAtLeast(1))
            val earlyStopLimit = profile.earlyStopTurkishCount
            val minDubbedProvidersForEarlyStop = if (topMatches.size >= 2) 2 else 1
            fun shouldStopEarly(): Boolean {
                if (earlyStopLimit == null) return false
                return if (preferDubbedSearch) {
                    foundDubbedCount.get() >= earlyStopLimit &&
                        dubbedProviders.size >= minDubbedProvidersForEarlyStop
                } else {
                    foundCount.get() >= earlyStopLimit
                }
            }
            supervisorScope {
                topMatches.map { match ->
                    launch(ioDispatcher) {
                        resolvePermits.withPermit {
                            currentCoroutineContext().ensureActive()
                            if (shouldStopEarly()) {
                                return@withPermit
                            }
                            if (heapPressuredCheck()) {
                                memoryLimited = true
                                return@withPermit
                            }
                            val resolveStartMs = clockMs()
                            try {
                                val lookup = selectVerifiedDetails(query, match, profile.resolveTimeoutMs)
                                val selected = lookup.selected
                                if (selected == null) {
                                    val elapsed = match.searchElapsedMs + (clockMs() - resolveStartMs).coerceAtLeast(0L)
                                    val result = if (lookup.timedOut) ProviderRunResult.FAILURE else ProviderRunResult.EMPTY
                                    runOutcomes[match.provider.id] = ProviderRunOutcome(result, elapsed)
                                    return@withPermit
                                }
                                val details = selected.details
                                val isConflictingMatch = selected.verdict == MediaMatchVerdict.CONFLICTING
                                val deliverAsVerified = !requireVerifiedMatch ||
                                    selected.verdict == MediaMatchVerdict.CONFIRMED
                                val sink = if (deliverAsVerified) {
                                    onSource
                                } else {
                                    onUnverifiedSource ?: run {
                                        val elapsed = match.searchElapsedMs + (clockMs() - resolveStartMs).coerceAtLeast(0L)
                                        runOutcomes[match.provider.id] = ProviderRunOutcome(ProviderRunResult.EMPTY, elapsed)
                                        return@withPermit
                                    }
                                }

                                val targets = resolveTargets(query, details)
                                if (targets.isEmpty()) {
                                    val elapsed = match.searchElapsedMs + (clockMs() - resolveStartMs).coerceAtLeast(0L)
                                    runOutcomes[match.provider.id] = ProviderRunOutcome(ProviderRunResult.EMPTY, elapsed)
                                    return@withPermit
                                }

                                val pageDubOnlyHint = hasPureDublajHint(
                                    title = details.item.title,
                                    tags = details.tags,
                                    dubStatuses = details.item.dubStatuses,
                                )
                                val perTargetTimeout = (profile.resolveTimeoutMs / targets.size).coerceAtLeast(2_500L)
                                val emittedUrls = hashSetOf<String>()
                                val emittedLabels = hashSetOf<String>()
                                val emittedHostVariants = hashSetOf<String>()
                                var emittedForProvider = 0
                                var emittedNewForProvider = 0
                                var manifestProbesUsed = 0

                                for ((data, episodeTitle) in targets) {
                                    currentCoroutineContext().ensureActive()
                                    if (emittedForProvider >= profile.maxSourcesPerProvider) break
                                    if (shouldStopEarly()) break
                                    val collected = match.provider.collectLinks(data, perTargetTimeout)
                                    val orderedSubs = orderSubtitlesForLanguage(
                                        collected.subtitles,
                                        targetLanguage = targetLanguage,
                                        defaultTargetSubtitle = true,
                                    )
                                    val classified = collected.sources
                                        .mapNotNull { raw ->
                                            val linkSource = raw.cloudPlayback?.link?.source.orEmpty()
                                            val isTrailer = isLikelyTrailerSource(raw, linkSource)
                                            if (skipTrailers && isTrailer) return@mapNotNull null
                                            var level = classifyTurkishSource(
                                                sourceName = raw.name,
                                                subtitles = orderedSubs,
                                                providerIsTurkish = match.provider.isTurkishLanguage,
                                                episodeTitle = episodeTitle,
                                                linkSource = linkSource,
                                                streamUrl = raw.url,
                                                pageDubOnlyHint = pageDubOnlyHint,
                                                targetLanguage = targetLanguage,
                                            )
                                            var detectedAudioLanguages: List<String> = emptyList()
                                            val explicitSubtitle = isExplicitSubtitleLabel(raw.name, linkSource, episodeTitle)
                                            if (!isTrailer &&
                                                !explicitSubtitle &&
                                                level.priority < TurkishMatchLevel.DUBBED.priority &&
                                                manifestProbesUsed < MAX_MANIFEST_PROBES_PER_PROVIDER &&
                                                isHlsManifestUrl(raw.url)
                                            ) {
                                                manifestProbesUsed++
                                                val snippet = withTimeoutOrNull(MANIFEST_PROBE_TIMEOUT_MS) {
                                                    manifestInspector(raw)
                                                }
                                                val probed = snippet?.let { inspectHlsManifestLanguages(it, targetLanguage) }
                                                if (probed != null) {
                                                    detectedAudioLanguages = probed.audioLanguages
                                                    val detected = probed.targetLevel
                                                    if (detected != null && detected.priority > level.priority) {
                                                        level = detected
                                                    }
                                                }
                                            }
                                            val audioLanguages = if (detectedAudioLanguages.isNotEmpty()) {
                                                detectedAudioLanguages
                                            } else if (level == TurkishMatchLevel.DUBBED) {
                                                listOf(targetLanguage.shortLabel)
                                            } else {
                                                emptyList()
                                            }
                                            ClassifiedCandidate(raw, level, linkSource, isTrailer, audioLanguages)
                                        }
                                        .filter { it.level.isTurkish || includeNonTurkishFallback }
                                        .sortedWith(
                                            compareBy<ClassifiedCandidate> { it.isTrailer }
                                                .thenByDescending { it.level.priority }
                                                .thenBy { isOriginalOnlyLabel(it.source.name, it.linkSource) }
                                                .thenByDescending { it.source.quality }
                                        )

                                    for (entry in classified) {
                                        if (emittedForProvider >= profile.maxSourcesPerProvider) break
                                        if (shouldStopEarly()) break
                                        val cleanUrl = entry.source.url.trim()
                                        if (cleanUrl.isBlank() || !emittedUrls.add(cleanUrl)) continue
                                        if (cleanUrl in knownExistingUrls) continue
                                        val variantKey = sourceVariantBucketKey(
                                            rawSourceName = entry.source.name,
                                            linkSource = entry.linkSource,
                                            streamUrl = cleanUrl,
                                        )
                                        if (variantKey.isNotBlank() && !emittedHostVariants.add("${entry.level.name}|$variantKey")) {
                                            continue
                                        }
                                        val formattedName = formatTurkishSourceName(
                                            providerName = match.provider.name,
                                            rawSourceName = entry.source.name,
                                            level = entry.level,
                                            quality = entry.source.quality,
                                            linkSource = entry.linkSource,
                                            isTrailer = entry.isTrailer,
                                            matchedYear = details.year,
                                            targetLanguage = targetLanguage,
                                        )
                                        if (!emittedLabels.add(formattedName.lowercase(Locale.ROOT))) continue
                                        val sourceSubtitles = if (entry.level == TurkishMatchLevel.DUBBED) {
                                            orderedSubs.map { it.copy(isDefault = false) }
                                        } else {
                                            orderedSubs
                                        }
                                        val tagged = entry.source.copy(
                                            id = "tr_${match.provider.id}_${entry.source.id}",
                                            name = formattedName,
                                            isSelected = false,
                                            subtitles = sourceSubtitles,
                                            allowAutoFallback = !isConflictingMatch && entry.source.allowAutoFallback,
                                            targetLanguage = targetLanguage.code,
                                            languageSummary = buildSourceLanguageSummary(
                                                level = entry.level,
                                                audioLanguages = entry.audioLanguages,
                                                targetLanguage = targetLanguage,
                                            ),
                                            audioLanguages = entry.audioLanguages,
                                            matchWarning = if (isConflictingMatch) AppStrings.get(R.string.plugin_err_source_may_differ) else null,
                                        )
                                        emittedForProvider++
                                        emittedNewForProvider++
                                        // Doğrulanamayan veya çelişkili kaynaklar erken durdurmayı tetiklememeli; aramaya devam edilir.
                                        if (deliverAsVerified && !isConflictingMatch && entry.level.isTurkish) {
                                            foundCount.incrementAndGet()
                                            if (entry.level == TurkishMatchLevel.DUBBED) {
                                                foundDubbedCount.incrementAndGet()
                                                dubbedProviders.add(match.provider.id)
                                            }
                                        }
                                        sink(tagged, entry.level)
                                    }
                                }
                                val totalElapsed = match.searchElapsedMs + (clockMs() - resolveStartMs).coerceAtLeast(0L)
                                val outcome = when {
                                    emittedNewForProvider > 0 && deliverAsVerified && !isConflictingMatch ->
                                        ProviderRunResult.SUCCESS
                                    emittedForProvider > 0 || emittedUrls.isNotEmpty() -> ProviderRunResult.EMPTY
                                    else -> ProviderRunResult.FAILURE
                                }
                                runOutcomes[match.provider.id] = ProviderRunOutcome(outcome, totalElapsed)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Throwable) {
                                val totalElapsed = match.searchElapsedMs + (clockMs() - resolveStartMs).coerceAtLeast(0L)
                                runOutcomes[match.provider.id] = ProviderRunOutcome(ProviderRunResult.FAILURE, totalElapsed)
                                runCatching { Log.w(TAG, "${match.provider.name} TR kaynak çözümleme hatası: ${error.message}") }
                            } finally {
                                val done = resolveChecked.incrementAndGet()
                                onProgress(
                                    TurkishSourceProgress(
                                        phase = TurkishSearchPhase.RESOLVING,
                                        checkedProviders = done,
                                        totalProviders = topMatches.size,
                                        foundTurkishCount = foundCount.get(),
                                        foundDubbedCount = foundDubbedCount.get(),
                                    )
                                )
                            }
                        }
                    }
                }.forEach { it.join() }
            }
            true
        }

        if (runOutcomes.isNotEmpty()) {
            scorecard?.recordBatch(query.isSeries, runOutcomes)
        }

        val finalChecked = if (resolveTotal > 0) resolveChecked.get() else searchChecked.get()
        val finalTotal = if (resolveTotal > 0) resolveTotal else providers.size
        onProgress(
            TurkishSourceProgress(
                phase = if (resolveTotal > 0) TurkishSearchPhase.RESOLVING else TurkishSearchPhase.SEARCHING,
                checkedProviders = finalChecked,
                totalProviders = finalTotal,
                foundTurkishCount = foundCount.get(),
                completed = true,
                timedOut = completed == null,
                memoryLimited = memoryLimited,
                foundDubbedCount = foundDubbedCount.get(),
            )
        )
    }

    private fun resolveTargets(
        query: TurkishSourceQuery,
        details: CloudMediaDetails,
    ): List<Pair<String, String>> {
        if (!query.isSeries) {
            val data = details.playbackData?.takeIf { it.isNotBlank() } ?: return emptyList()
            return listOf(data to "")
        }
        val targetSeason = query.season ?: return emptyList()
        val targetEpisode = query.episode ?: return emptyList()
        val matching = findMatchingEpisodes(details.episodes, targetSeason, targetEpisode)
        return matching.take(MAX_EPISODE_VARIANTS).map { it.data to it.title }
    }

    /**
     * Başlık puanı aynı adlı farklı yapımları ayıramaz (ör. Aslan Kral 1994/2019, 1992'deki üç Aladdin).
     * Her aday detayıyla [verifyMediaMatch] üzerinden izlenen içerikle karşılaştırılır:
     * - REJECTED: aday elenir, sıradaki aynı adlı aday denenir.
     * - CONFLICTING: ilk böyle aday yedekte tutulur, daha iyi eşleşme aranır; bulunmazsa doğrulanmamış olarak döner.
     * - UNVERIFIED: eklenti karşılaştırma bilgisi vermiyor; başka aday yüklemek sonucu değiştirmez.
     * Detay yüklenemezse eski davranış korunur: bu eklentide aramaya son verilir.
     */
    private suspend fun selectVerifiedDetails(
        query: TurkishSourceQuery,
        match: MatchedProvider,
        timeoutMs: Long,
    ): DetailLookup {
        var conflictingFallback: SelectedDetails? = null
        var timedOut = false
        val totalBudgetMs = (timeoutMs * 2).coerceAtMost(maxOf(timeoutMs, MAX_PROVIDER_VERIFY_BUDGET_MS))
        val result = withTimeoutOrNull(totalBudgetMs) {
            for (item in match.candidates) {
                currentCoroutineContext().ensureActive()
                val details = withTimeoutOrNull(timeoutMs) { match.provider.loadDetails(item) }
                if (details == null) {
                    timedOut = true
                    return@withTimeoutOrNull conflictingFallback
                }
                when (val verdict = verifyMediaMatch(query.fingerprint, candidateFingerprint(details, item, query.isSeries))) {
                    MediaMatchVerdict.CONFIRMED, MediaMatchVerdict.UNVERIFIED -> return@withTimeoutOrNull SelectedDetails(details, verdict)
                    MediaMatchVerdict.CONFLICTING -> if (conflictingFallback == null) {
                        conflictingFallback = SelectedDetails(details, verdict)
                    }
                    MediaMatchVerdict.REJECTED -> Unit
                }
            }
            // Adı farklı yazılmış sonuçlar yalnızca güçlü kanıtla (kimlik ya da yıl + ortak oyuncular) kabul edilir.
            for (item in match.alternateCandidates) {
                currentCoroutineContext().ensureActive()
                val details = withTimeoutOrNull(timeoutMs) { match.provider.loadDetails(item) }
                if (details == null) {
                    timedOut = true
                    return@withTimeoutOrNull conflictingFallback
                }
                val verdict = verifyAlternateTitleMatch(query.fingerprint, candidateFingerprint(details, item, query.isSeries))
                if (verdict == MediaMatchVerdict.CONFIRMED) return@withTimeoutOrNull SelectedDetails(details, verdict)
            }
            conflictingFallback
        }
        val selected = result ?: conflictingFallback
        if (result == null && selected == null) timedOut = true
        return DetailLookup(selected = selected, timedOut = timedOut)
    }

    private fun candidateFingerprint(details: CloudMediaDetails, item: CloudMediaItem, isSeries: Boolean) =
        MediaFingerprint(
            year = details.year ?: item.year,
            ids = details.externalIds,
            durationMinutes = details.durationMinutes,
            actors = normalizePersonNames(details.actors, limit = MAX_CANDIDATE_ACTORS),
            isSeries = isSeries,
        )

    private suspend fun searchSafely(provider: TurkishSourceProvider, title: String, timeoutMs: Long): SearchAttempt =
        try {
            val result = withTimeoutOrNull(timeoutMs) { provider.search(title) }
            if (result == null) SearchAttempt(emptyList(), failed = true)
            else SearchAttempt(result, failed = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            runCatching { Log.w(TAG, "${provider.name} TR arama hatası: ${error.message}") }
            SearchAttempt(emptyList(), failed = true)
        }

    /** Eklentinin bilinen adlardan biriyle eşleşen sonuçları; kararlı sıralama eklentinin kendi sırasını korur. */
    private fun rankTitleCandidates(
        query: TurkishSourceQuery,
        titles: List<String>,
        items: List<CloudMediaItem>,
        minMatchScore: Int,
    ): List<Pair<CloudMediaItem, Int>> =
        items.asSequence()
            .distinctBy { it.id }
            .map { item -> item to titles.maxOf { title -> scoreTitleMatch(query.copy(title = title), item) } }
            .filter { (_, score) -> score >= minMatchScore }
            .sortedByDescending { (_, score) -> score }
            .take(MAX_TITLE_CANDIDATES_PER_PROVIDER)
            .toList()

    /** Adı farklı ama aynı yapım olabilecek sonuç: tür, arama yılı ve devam filmi numarası uymalı. */
    private fun isPlausibleAlternateTitle(query: TurkishSourceQuery, item: CloudMediaItem): Boolean {
        if (item.kind == CloudMediaKind.LIVE || item.catalogKind == CloudMediaKind.LIVE) return false
        if (query.isSeries && (item.catalogKind == CloudMediaKind.MOVIE || item.kind == CloudMediaKind.MOVIE)) return false
        if (!query.isSeries && (item.catalogKind == CloudMediaKind.SERIES || item.kind == CloudMediaKind.SERIES)) return false
        // Kimlik ya da yıl + yeterli oyuncu listesi yoksa güçlü doğrulama yapılamaz; detay yüklemeye değmez.
        if (!canVerifyAlternateTitle(query.fingerprint)) return false
        val itemYear = item.year
        if (query.year != null && itemYear != null && abs(query.year - itemYear) > 1) return false
        val itemTitle = normalizeTitleForMatch(item.title)
        if (itemTitle.isBlank()) return false
        return extractInstallmentNumbers(normalizeTitleForMatch(query.title)) == extractInstallmentNumbers(itemTitle)
    }

    private data class MatchedProvider(
        val provider: TurkishSourceProvider,
        val candidates: List<CloudMediaItem>,
        val alternateCandidates: List<CloudMediaItem>,
        val score: Int,
        val searchElapsedMs: Long = 0L,
        val hasDubHint: Boolean = false,
    )

    private data class SearchAttempt(
        val items: List<CloudMediaItem>,
        val failed: Boolean,
    )

    private data class DetailLookup(
        val selected: SelectedDetails?,
        val timedOut: Boolean,
    )

    private data class SelectedDetails(
        val details: CloudMediaDetails,
        val verdict: MediaMatchVerdict,
    )

    private data class ClassifiedCandidate(
        val source: StreamSource,
        val level: TurkishMatchLevel,
        val linkSource: String,
        val isTrailer: Boolean,
        val audioLanguages: List<String> = emptyList(),
    )
}

internal fun isCompactTvOrLowRamDevice(
    context: Context? = EmirTvApplication.appContext,
): Boolean {
    if (context == null) return false
    return runCatching {
        val am = context.getSystemService(ActivityManager::class.java)
        val uiMode = context.getSystemService(UiModeManager::class.java)
        val isLowRam = am?.isLowRamDevice == true
        val memInfo = ActivityManager.MemoryInfo()
        if (am != null) am.getMemoryInfo(memInfo)
        val isTv = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val lowTotalRam = memInfo.totalMem in 1L..TurkishSourceSearchProfile.LOW_RAM_THRESHOLD_BYTES
        isTv || isLowRam || lowTotalRam
    }.getOrDefault(false)
}

internal fun resolveDefaultTurkishSearchProfile(
    context: Context? = EmirTvApplication.appContext,
): TurkishSourceSearchProfile =
    if (isCompactTvOrLowRamDevice(context)) TurkishSourceSearchProfile.COMPACT_TV
    else TurkishSourceSearchProfile.STANDARD

internal fun isDeviceMemoryPressured(
    context: Context? = EmirTvApplication.appContext,
): Boolean {
    val runtime = Runtime.getRuntime()
    val maxBytes = runtime.maxMemory()
    if (maxBytes > 0L) {
        val usedBytes = runtime.totalMemory() - runtime.freeMemory()
        if (usedBytes.toDouble() / maxBytes.toDouble() >= 0.80) return true
    }
    if (context != null) {
        val systemPressured = runCatching {
            val am = context.getSystemService(ActivityManager::class.java) ?: return@runCatching false
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            memInfo.lowMemory || (memInfo.availMem in 1L until TurkishSourceSearchProfile.MIN_AVAILABLE_RAM_BYTES)
        }.getOrDefault(false)
        if (systemPressured) return true
    }
    return false
}

internal fun defaultTurkishSourceProviders(): List<TurkishSourceProvider> =
    PluginManager.getRegisteredProviders()
        .filterIsInstance<CloudStreamCatalogProvider>()
        .filter { it.supportsMediaCatalog }
        .map(::AdapterTurkishSourceProvider)

