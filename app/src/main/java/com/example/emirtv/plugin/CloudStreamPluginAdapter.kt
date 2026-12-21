package com.example.emirtv.plugin

import android.util.Log
import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.model.MediaSubtitle
import com.example.emirtv.model.StreamSource
import com.example.emirtv.plugin.model.CloudMediaActor
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.plugin.model.CloudMediaEpisode
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.plugin.model.CloudMediaPageRequest
import com.example.emirtv.plugin.model.CloudMediaRow
import com.example.emirtv.plugin.model.ResolvedStream
import com.example.emirtv.player.torrent.TorrentEngine
import com.example.emirtv.util.NetworkLogSanitizer
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TorrentLoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLEncoder

/**
 * CloudStream (.cs3) eklentilerini ve MainAPI sağlayıcılarını
 * EmirTV'nin StreamProvider arayüzüne köprüleyen adaptör.
 */
class CloudStreamPluginAdapter(
    val pluginInstance: BasePlugin,
    val mainApi: MainAPI,
    override val id: String,
    override val name: String,
    override val version: Int = 1,
    override val description: String? = null,
    override val iconUrl: String? = null,
    private val liveImportRules: CloudLiveImportRules = CloudLiveImportSettings,
) : CloudStreamCatalogProvider, StreamSourceScanner {

    companion object {
        private const val TAG = "CS3Adapter"
    }

    private val contentClassifier = CloudStreamContentClassifier(mainApi)

    internal fun clearContentTypes() = contentClassifier.clear()

    override val supportedTvTypes: Set<TvType>
        get() = mainApi.supportedTypes

    override val apiLang: String
        get() = mainApi.lang

    override val isPureLivePlugin: Boolean
        get() = mainApi.supportedTypes.isNotEmpty() &&
            mainApi.supportedTypes.all { it == TvType.Live }

    override val supportsLiveCatalog: Boolean
        get() = TvType.Live in mainApi.supportedTypes

    override val supportsMediaCatalog: Boolean
        get() = !isPureLivePlugin && (
            mainApi.supportedTypes.any { it != TvType.Live } ||
                (mainApi.supportedTypes.isEmpty() && hasHomePage)
        )

    private val hasHomePage: Boolean
        get() = mainApi.hasMainPage || mainApi.mainPage.isNotEmpty()

    override suspend fun getChannels(): List<Channel> = getChannels(emptyMap())

    suspend fun getChannels(overrides: Map<String, CloudLiveImportMode>): List<Channel> = withContext(Dispatchers.IO) {
        if (!hasHomePage) return@withContext emptyList()
        val channels = linkedMapOf<String, Channel>()
        val seenCategories = hashSetOf<String>()
        val categoryItems = linkedMapOf<CloudLiveCategory, MutableList<SearchResponse>>()
        val samples = linkedMapOf<CloudLiveCategory, CloudLiveCategorySample>()
        val livePage = LegacyPluginCompatibility.dedicatedLivePage(this@CloudStreamPluginAdapter)
        val requests = pageRequests().filter { livePage == null || it.data == livePage }
        for (request in requests) {
            val seenEntries = hashSetOf<String>()
            val requestCategories = linkedSetOf<CloudLiveCategory>()
            var page = 1
            while (true) {
                currentCoroutineContext().ensureActive()
                val response = fetchHomepage(page, request)
                if (response == null) {
                    check(overrides.isEmpty()) { AppStrings.get(R.string.plugin_err_page_fetch_aborted, request.name, page) }
                    break
                }
                var added = false
                for (group in response.items) {
                    val category = group.name.ifBlank { request.name }
                    val categoryKey = CloudLiveCategory(id, request.name, category)
                    seenCategories += categoryKey.key
                    requestCategories += categoryKey
                    val sample = samples.getOrPut(categoryKey) {
                        val configuredMode = overrides[categoryKey.key]
                            ?: liveImportRules.mode(categoryKey).takeIf { it != CloudLiveImportMode.AUTO }
                        val defaultMode = if (isPureLivePlugin || livePage != null) CloudLiveImportMode.ALL
                            else CloudLiveImportMode.AUTO
                        CloudLiveCategorySample(configuredMode ?: defaultMode, liveImportRules)
                    }
                    val rejected = sample.complete && !sample.shouldImport
                    if (rejected && overrides.keys.all { it in seenCategories }) continue
                    val newItems = group.list.filter { item ->
                        seenEntries.add(digest("$category\u0000${item.name}\u0000${item.url}"))
                    }
                    if (newItems.isNotEmpty()) added = true
                    if (rejected) continue // Only track page progress while locating an explicit target.
                    val validItems = newItems.filter {
                        it.name.isNotBlank() && it.url.isNotBlank() && (livePage == null || it.type == TvType.Live)
                    }
                    for (item in validItems) {
                        if (sample.complete) break
                        sample.observe(item.name)
                    }
                    if (sample.complete && !sample.shouldImport) {
                        categoryItems.remove(categoryKey)
                    } else {
                        categoryItems.getOrPut(categoryKey) { mutableListOf() }.addAll(validItems)
                    }
                }
                // Some plugins keep hasNext=true even when they repeat the same page.
                if (!response.hasNext || !added) break
                // Shared requests may contain both live and VOD groups. Keep reading only
                // while a live group needs its remaining cards, or a sample is still short.
                // An unseen explicit override must still be located/validated.
                if (requestCategories.none { samples.getValue(it).needsMorePages } &&
                    overrides.keys.all { it in seenCategories }) break
                page++
            }
        }
        check(seenCategories.containsAll(overrides.keys)) { AppStrings.get(R.string.plugin_err_category_missing_aborted) }
        // The first 20 distinct names decide; accepted categories keep every page/card.
        for ((category, collected) in categoryItems) {
            currentCoroutineContext().ensureActive()
            if (!samples.getValue(category).shouldImport) continue
            val items = collected.distinctBy { it.name to it.url }
            for (item in items) {
                val channelId = CloudStreamChannelIdentity.create(id, item.name, item.url, category.title)
                channels[channelId] = Channel(
                    id = channelId, name = item.name, category = category.title, logoUrl = item.posterUrl,
                    streamUrl = "cs3://$id?url=${URLEncoder.encode(item.url, "UTF-8")}",
                )
            }
        }
        Log.i(TAG, "${mainApi.name} sağlayıcısından toplam ${channels.size} kanal yüklendi.")
        channels.values.toList()
    }

    private val homepageMutex = Mutex()
    private val dynamicContinuationDatas = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private fun pageRequests(): List<CloudMediaPageRequest> = mainApi.mainPage
        .filter { it.data !in dynamicContinuationDatas }
        .map { CloudMediaPageRequest(it.name, it.data, it.horizontalImages) }
        .ifEmpty { listOf(CloudMediaPageRequest(mainApi.name, mainApi.mainUrl, true)) }

    private suspend fun fetchHomepage(page: Int, request: CloudMediaPageRequest): HomePageResponse? {
        suspend fun fetch() = withTimeout((mainApi.getMainPageTimeoutMs ?: 60_000L).coerceAtLeast(1L)) {
            mainApi.lastHomepageRequest = System.currentTimeMillis()
            mainApi.getMainPage(page, MainPageRequest(request.name, request.data, request.horizontalImages))
        }
        return if (mainApi.sequentialMainPage || page > 1) homepageMutex.withLock {
            val interval = if (page > 1) mainApi.sequentialMainPageScrollDelay else mainApi.sequentialMainPageDelay
            val wait = interval + mainApi.lastHomepageRequest - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            fetch()
        } else fetch()
    }

    suspend fun getCatalogRows(includeDedicatedLivePages: Boolean = true): List<CloudMediaRow> = withContext(Dispatchers.IO) {
        if (!hasHomePage) return@withContext emptyList()
        val skippedLivePage = if (includeDedicatedLivePages) null else LegacyPluginCompatibility.dedicatedLivePage(this@CloudStreamPluginAdapter)
        val requests = pageRequests().filter { skippedLivePage == null || it.data != skippedLivePage }
        if (requests.isEmpty()) return@withContext emptyList()
        val failures = java.util.concurrent.CopyOnWriteArrayList<Exception>()
        suspend fun fetch(request: CloudMediaPageRequest): List<CloudMediaRow> = try {
            getCatalogPage(1, request)
        } catch (timeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            failures += timeout
            emptyList()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failures += error
            Log.w(TAG, "Katalog grubu yüklenemedi (${mainApi.name}/${request.name}): ${error.message}")
            emptyList()
        }
        val rows = if (mainApi.sequentialMainPage) {
            requests.flatMap { fetch(it) }
        } else {
            val permits = Semaphore(3)
            coroutineScope {
                requests.map { request -> async { permits.withPermit { fetch(request) } } }
                    .awaitAll().flatten()
            }
        }
        if (rows.isEmpty() && failures.isNotEmpty()) throw failures.first()
        rows
    }

    suspend fun getCatalogPage(page: Int, request: CloudMediaPageRequest): List<CloudMediaRow> =
        withContext(Dispatchers.IO) {
            val datasBefore = if (page == 1) mainApi.mainPage.mapTo(hashSetOf()) { it.data } else emptySet()
            val response = fetchHomepage(page, request) ?: return@withContext emptyList()
            if (page == 1) {
                for (entry in mainApi.mainPage) {
                    if (entry.data !in datasBefore && entry.data != request.data) {
                        dynamicContinuationDatas.add(entry.data)
                    }
                }
            }
            val dynamicPages = if (page == 1 && dynamicContinuationDatas.isNotEmpty()) {
                mainApi.mainPage.filter { it.data in dynamicContinuationDatas }
            } else {
                emptyList()
            }
            response.items.mapNotNull { group ->
                val items = group.list.mapNotNull { toCloudMediaItem(it, it.type) }.distinctBy(CloudMediaItem::id)
                if (items.isEmpty()) {
                    null
                } else {
                    val matchedDynamic = if (page == 1 && dynamicPages.isNotEmpty() && group.name.isNotBlank()) {
                        dynamicPages.filter { it.name == group.name }.singleOrNull()
                            ?.takeIf { it.data != request.data }
                            ?.let { CloudMediaPageRequest(it.name, it.data, it.horizontalImages) }
                    } else null
                    val rowRequest = matchedDynamic ?: request
                    CloudMediaRow(
                        id = "$id:${rowRequest.data}:${group.name}",
                        title = group.name.ifBlank { request.name },
                        items = items,
                        horizontalImages = group.isHorizontalImages,
                        page = page,
                        hasNext = response.hasNext,
                        request = rowRequest,
                    )
                }
            }
        }

    suspend fun searchMedia(query: String): List<CloudMediaItem> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return@withContext emptyList()

        mainApi.search(cleanQuery, 1)?.items.orEmpty()
            .mapNotNull { toCloudMediaItem(it, it.type) }
            .distinctBy(CloudMediaItem::id)
    }

    private fun toCloudMediaItem(response: SearchResponse, type: TvType?): CloudMediaItem? {
        if (response.name.isBlank() || response.url.isBlank()) return null
        val isSeries = response is TvSeriesSearchResponse ||
                response is AnimeSearchResponse ||
                type in setOf(TvType.TvSeries, TvType.AsianDrama, TvType.Anime, TvType.Cartoon, TvType.OVA)
        val kind = if (isPureLivePlugin || liveImportRules.matches(response.name) || type == TvType.Live) CloudMediaKind.LIVE
            else if (isSeries) CloudMediaKind.SERIES
            else CloudMediaKind.MOVIE
        return CloudMediaItem(
            id, mainApi.name, response.url, response.name, response.posterUrl, kind,
            posterHeaders = response.posterHeaders.orEmpty(),
            year = when (response) {
                is MovieSearchResponse -> response.year
                is TvSeriesSearchResponse -> response.year
                is AnimeSearchResponse -> response.year
                else -> null
            },
            rating = response.score?.toStringNull(0.1, 10, 1, false),
            quality = response.quality?.name?.let { if (it == "FourK") "4K" else it },
            episodeCount = when (response) {
                is TvSeriesSearchResponse -> response.episodes
                is AnimeSearchResponse -> response.episodes?.values?.maxOrNull()
                else -> null
            },
            dubStatuses = (response as? AnimeSearchResponse)?.dubStatus.orEmpty().map { it.name }.toSet(),
            mediaType = if (kind == CloudMediaKind.LIVE) com.example.emirtv.plugin.model.CloudMediaType.LIVE
                else type?.toMediaType(),
            catalogKind = when (type) {
                TvType.Movie, TvType.AnimeMovie -> CloudMediaKind.MOVIE
                TvType.TvSeries, TvType.AsianDrama, TvType.Anime, TvType.Cartoon, TvType.OVA -> CloudMediaKind.SERIES
                TvType.Documentary -> when (response) {
                    is TvSeriesSearchResponse, is AnimeSearchResponse -> CloudMediaKind.SERIES
                    is MovieSearchResponse -> CloudMediaKind.MOVIE
                    else -> null
                }
                TvType.Live -> CloudMediaKind.LIVE
                else -> null
            },
        )
    }

    suspend fun loadDetails(item: CloudMediaItem): CloudMediaDetails? = withContext(Dispatchers.IO) {
        if (item.providerId != id && !LegacyPluginCompatibility.isFormerCatalogId(this@CloudStreamPluginAdapter, item.providerId)) {
            return@withContext null
        }
        val response = mainApi.load(item.url) ?: return@withContext null
        val type = contentClassifier.record(item.url, response)
        val episodes = when (response) {
            is TvSeriesLoadResponse -> response.episodes.map { episode ->
                CloudMediaEpisode(
                    title = episode.name.orEmpty().ifBlank { AppStrings.get(R.string.plugin_err_default_episode, episode.episode ?: 1) },
                    season = episode.season ?: 1,
                    number = episode.episode ?: 1,
                    data = episode.data,
                    posterUrl = episode.posterUrl ?: response.posterUrl,
                    description = episode.description
                )
            }
            is AnimeLoadResponse -> {
                val hasMultipleStatuses = response.episodes.size > 1
                response.episodes.flatMap { (dubStatus, epList) ->
                    epList.mapIndexed { index, episode ->
                        val epNumber = episode.episode ?: (index + 1)
                        val baseTitle = episode.name.orEmpty().ifBlank { AppStrings.get(R.string.plugin_err_default_episode, epNumber) }
                        val finalTitle = when (dubStatus) {
                            DubStatus.Dubbed -> AppStrings.get(R.string.plugin_err_title_with_dub, baseTitle)
                            DubStatus.Subbed -> if (hasMultipleStatuses) {
                                AppStrings.get(R.string.plugin_err_title_with_sub, baseTitle)
                            } else {
                                baseTitle
                            }
                            else -> baseTitle
                        }
                        CloudMediaEpisode(
                            title = finalTitle,
                            season = episode.season ?: 1,
                            number = epNumber,
                            data = episode.data,
                            posterUrl = episode.posterUrl ?: response.posterUrl,
                            description = episode.description
                        )
                    }
                }
            }
            else -> emptyList()
        }.distinctBy { Triple(it.season, it.number, it.data) }
        val recommendations = response.recommendations.orEmpty()
            .mapNotNull { toCloudMediaItem(it, it.type) }
            .distinctBy(CloudMediaItem::id)
        val castList = response.actors.orEmpty().map {
            CloudMediaActor(
                name = it.actor.name,
                imageUrl = it.actor.image,
                role = it.role?.name ?: it.role?.toString()
            )
        }
        CloudMediaDetails(
            item = item.copy(
                kind = when {
                    type == TvType.Live -> CloudMediaKind.LIVE
                    episodes.isNotEmpty() -> CloudMediaKind.SERIES
                    item.kind == CloudMediaKind.LIVE -> CloudMediaKind.LIVE
                    else -> item.kind
                },
                title = response.name, posterUrl = response.posterUrl ?: item.posterUrl,
                posterHeaders = response.posterHeaders ?: item.posterHeaders,
                year = response.year ?: item.year,
                rating = response.score?.toStringNull(0.1, 10, 1, false) ?: item.rating,
            ),
            plot = response.plot,
            year = response.year ?: item.year,
            playbackData = when (response) {
                is LiveStreamLoadResponse -> response.dataUrl
                is MovieLoadResponse -> response.dataUrl
                is TorrentLoadResponse -> response.torrent ?: response.magnet
                else -> null
            },
            episodes = episodes,
            backgroundPosterUrl = response.backgroundPosterUrl,
            logoUrl = response.logoUrl,
            tags = response.tags.orEmpty(),
            durationMinutes = response.duration,
            rating = response.score?.toStringNull(0.1, 10, 1, false),
            actors = response.actors.orEmpty().map { it.actor.name },
            cast = castList,
            recommendations = recommendations,
            externalIds = extractMediaExternalIds(response.syncData),
        )
    }

    fun playbackUrl(data: String): String = "cs3://$id?data=${URLEncoder.encode(data, "UTF-8")}"

    private fun formatStreamUrl(link: ExtractorLink): String = cloudStreamUrl(link)

    private suspend fun transformTorrentLinkIfNeeded(link: ExtractorLink): ExtractorLink {
        val isTorrent = link.type == ExtractorLinkType.TORRENT ||
                link.type == ExtractorLinkType.MAGNET ||
                TorrentEngine.isTorrentUrl(link.url)
        if (!isTorrent) return link
        return try {
            val streamUrl = TorrentEngine.transformToStreamUrl(link.url)
            newExtractorLink(
                source = link.source,
                name = link.name,
                url = streamUrl,
                type = ExtractorLinkType.VIDEO
            ) {
                this.referer = ""
                this.quality = link.quality
                this.headers = link.headers
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            Log.e(TAG, "Torrent akışına dönüştürme hatası (${link.name}): ${e.message}", e)
            link
        }
    }

    private val seedRegex = Regex("""(?:👤|\b)(\d+)\s*(?:Seed|seed)""")

    private fun extractSeedCount(name: String): Int {
        return seedRegex.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun calculateLinkScore(link: ExtractorLink): Int {
        val isTorrent = link.type == ExtractorLinkType.TORRENT ||
                link.type == ExtractorLinkType.MAGNET ||
                TorrentEngine.isTorrentUrl(link.url)

        if (!isTorrent) {
            val base = if (link.quality > 0) link.quality else 500
            // Doğrudan web akışları (HubCloud, MoviesDrive vb.) P2P eş arama beklemesi olmadan
            // anında ve kararlı başladığı için yüksek tohumlu torrentlerin dahi önünde önceliklidir.
            return base + 20_000
        }

        val seeds = extractSeedCount(link.name)
        val qualityBase = when {
            link.quality == 1080 || link.name.contains("1080p", ignoreCase = true) -> 1000
            link.quality == 720 || link.name.contains("720p", ignoreCase = true) -> 700
            link.quality >= 2160 || link.name.contains("2160p", ignoreCase = true) || link.name.contains("4K", ignoreCase = true) -> 900
            link.quality > 0 -> link.quality
            else -> 500
        }
        return qualityBase + seeds.coerceAtMost(10_000)
    }

    override suspend fun scanSources(channel: Channel, onSource: (StreamSource) -> Unit) =
        scanCloudStreamSources(mainApi, channel, onSource)

    override suspend fun resolveStream(channel: Channel): ResolvedStream = withContext(Dispatchers.IO) {
        PluginManager.ensureExtractorPackagesLoaded()
        val (rawUrl, linkData) = cloudStreamLinkData(mainApi, channel)

        val collectedLinks = java.util.concurrent.CopyOnWriteArrayList<ExtractorLink>()
        val collectedSubtitles = java.util.concurrent.CopyOnWriteArrayList<MediaSubtitle>()

        val parseSubtitle: (SubtitleFile) -> Unit = { sub ->
            parseCloudStreamSubtitle(sub)?.let(collectedSubtitles::add)
        }

        val firstPlayableLinkFound = CompletableDeferred<Unit>()
        val isLiveChannel = isLiveChannelCandidate(channel)
        val distinctPlayableHosts = java.util.Collections.synchronizedSet(hashSetOf<String>())
        val secondDistinctHostFound = CompletableDeferred<Unit>()

        try {
            Log.d(
                TAG,
                "resolveStream: host=${NetworkLogSanitizer.toSafeHostOnly(rawUrl)}, provider=${mainApi.name}, channel=${channel.name}"
            )
            val loadJob = launch {
                try {
                    mainApi.loadLinks(
                        data = linkData,
                        isCasting = false,
                        subtitleCallback = parseSubtitle,
                        callback = { link ->
                            Log.d(TAG, "loadLinks callback: ${link.name} -> ${NetworkLogSanitizer.toSafeHostOnly(link.url)}")
                            collectedLinks.add(link)
                            val formattedUrl = formatStreamUrl(link)
                            if (formattedUrl.isNotBlank()) {
                                firstPlayableLinkFound.complete(Unit)
                                if (isLiveChannel) {
                                    extractStreamEndpoint(formattedUrl)?.let { ep ->
                                        distinctPlayableHosts.add(ep)
                                        if (distinctPlayableHosts.size >= 2) {
                                            secondDistinctHostFound.complete(Unit)
                                        }
                                    }
                                }
                            }
                        }
                    )
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Throwable) {
                    Log.e(TAG, "loadLinks hatası (${channel.name}): ${e.message}", e)
                } finally {
                    firstPlayableLinkFound.complete(Unit)
                    secondDistinctHostFound.complete(Unit)
                }
            }

            // İlk oynanabilir link gelene veya loadJob bitene kadar bekle (maksimum 15 saniye)
            withTimeoutOrNull(15_000L) {
                firstPlayableLinkFound.await()
            }

            // İlk link geldikten sonra çalışan extractor'lar varsa, hemen arkasından gelebilecek
            // diğer yüksek kaliteli alternatifler ve altyazılar için akıllı toplama penceresi tanı
            if (loadJob.isActive && collectedLinks.isNotEmpty()) {
                val hasReliableDirectLink = collectedLinks.any { link ->
                    val isTorrent = link.type == ExtractorLinkType.TORRENT ||
                            link.type == ExtractorLinkType.MAGNET ||
                            TorrentEngine.isTorrentUrl(link.url)
                    !isTorrent && link.quality >= 720
                }
                val hasHealthyTorrent = collectedLinks.any { link ->
                    extractSeedCount(link.name) >= 50 && (link.quality >= 1080 || link.name.contains("1080p", ignoreCase = true))
                }

                // Halihazırda güvenilir bir web akışı veya güçlü bir torrent varsa kısa bekle (1.5s),
                // aksi halde sadece düşük tohumlu torrent geldiyse MoviesDrive gibi web extractor'ların
                // bitmesi için yeterli süre (3.5s) tanı.
                val gracePeriodMs = when {
                    hasReliableDirectLink || hasHealthyTorrent -> 1500L
                    else -> 3500L
                }
                withTimeoutOrNull(gracePeriodMs) {
                    loadJob.join()
                }
                // Canlı TV'de şimdiye kadar gelen tüm bağlantılar tek bir sunucuya çıkıyorsa
                // farklı bir yedek sunucu yakalamak için kısa bir ek pencere (en fazla 1.2s) tanı.
                if (loadJob.isActive && isLiveChannel && distinctPlayableHosts.size < 2) {
                    withTimeoutOrNull(1200L) {
                        secondDistinctHostFound.await()
                    }
                }
            }

            // Link bulunduysa kalan yavaş/yanıtsız extractor işlerini iptal et; bulunamadıysa işin tamamlanmasını bekle
            if (collectedLinks.isNotEmpty()) {
                if (loadJob.isActive) {
                    Log.d(TAG, "Yeterli link toplandı (${collectedLinks.size} adet), kalan extractor işleri sonlandırılıyor.")
                    loadJob.cancel()
                }
            } else {
                loadJob.join()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            Log.e(TAG, "resolveStream loadLinks hatası (${channel.name}): ${e.message}", e)
        }

        // Eğer eklenti doğrudan link döndürmediyse veya doğrudan torrent linki geldiyse:
        if (collectedLinks.isEmpty()) {
            val torrentTarget = when {
                TorrentEngine.isTorrentUrl(linkData) -> linkData
                TorrentEngine.isTorrentUrl(rawUrl) -> rawUrl
                else -> null
            }
            if (torrentTarget != null) {
                try {
                    Log.d(TAG, "Doğrudan torrent/magnet akışı dönüştürülüyor (${channel.name})")
                    val streamUrl = TorrentEngine.transformToStreamUrl(torrentTarget)
                    collectedLinks.add(
                        newExtractorLink(
                            source = mainApi.name,
                            name = "${mainApi.name} (Torrent)",
                            url = streamUrl,
                            type = ExtractorLinkType.VIDEO
                        )
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Throwable) {
                    Log.e(TAG, "Doğrudan torrent dönüştürme hatası (${channel.name}): ${e.message}", e)
                }
            } else if (linkData.startsWith("http")) {
                try {
                    withTimeoutOrNull(15_000L) {
                        loadExtractor(
                            url = linkData,
                            referer = rawUrl.takeIf { it != linkData },
                            subtitleCallback = parseSubtitle,
                            callback = { link ->
                                Log.d(TAG, "Fallback loadExtractor callback (linkData): ${link.name} -> ${NetworkLogSanitizer.toSafeHostOnly(link.url)}")
                                collectedLinks.add(link)
                            }
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Throwable) {
                    Log.w(TAG, "Fallback loadExtractor hatası (linkData) (${channel.name}): ${e.message}")
                }
            }
            if (collectedLinks.isEmpty() && rawUrl.startsWith("http") && rawUrl != linkData) {
                try {
                    withTimeoutOrNull(15_000L) {
                        loadExtractor(
                            url = rawUrl,
                            referer = null,
                            subtitleCallback = parseSubtitle,
                            callback = { link ->
                                Log.d(TAG, "Fallback loadExtractor callback (rawUrl): ${link.name} -> ${NetworkLogSanitizer.toSafeHostOnly(link.url)}")
                                collectedLinks.add(link)
                            }
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Throwable) {
                    Log.w(TAG, "Fallback loadExtractor hatası (rawUrl) (${channel.name}): ${e.message}")
                }
            }
        }

        val uniqueLinks = collectedLinks
            .filter { formatStreamUrl(it).isNotBlank() }
            .distinctBy { formatStreamUrl(it).trim() }
        val uniqueSubtitles = orderTurkishSubtitlesFirst(
            collectedSubtitles.filter { it.url.isNotBlank() }
        )

        // Akıllı link sıralaması: Torrentlerde yüksek tohumlu 1080p öncelikli, web akışlarında en yüksek kalite
        val sortedLinks = uniqueLinks.sortedByDescending { calculateLinkScore(it) }
        if (sortedLinks.isNotEmpty()) {
            Log.d(TAG, "Link sıralaması tamamlandı (${sortedLinks.size} adet): " +
                    sortedLinks.joinToString { "${it.name} (Puan: ${calculateLinkScore(it)})" })
        }

        // Çalışabilir ilk adayı bulana kadar sırayla dönüştür
        var bestLink: ExtractorLink? = null
        var selectedCandidate: ExtractorLink? = null
        for (candidate in sortedLinks) {
            val transformed = transformTorrentLinkIfNeeded(candidate)
            val streamUrl = formatStreamUrl(transformed)
            if (streamUrl.startsWith("http://", ignoreCase = true) || streamUrl.startsWith("https://", ignoreCase = true)) {
                bestLink = transformed
                selectedCandidate = candidate
                break
            }
        }
        if (bestLink == null && sortedLinks.isNotEmpty()) {
            selectedCandidate = sortedLinks.firstOrNull()
            bestLink = selectedCandidate?.let { transformTorrentLinkIfNeeded(it) }
        }

        val allSources = sortedLinks.map { link ->
            val selected = link === selectedCandidate
            cloudStreamSource(mainApi, link, if (selected) bestLink ?: link else link, selected)
        }

        if (bestLink != null) {
            val headers = mutableMapOf<String, String>()
            bestLink.headers.forEach { (k, v) -> headers[k] = v }
            if (!bestLink.referer.isNullOrBlank() && !headers.containsKey("Referer")) {
                headers["Referer"] = bestLink.referer
            }
            val finalStreamUrl = formatStreamUrl(bestLink)
            Log.i(
                TAG,
                "Yayın linki çözümlendi: ${channel.name} -> ${NetworkLogSanitizer.toSafeHostOnly(finalStreamUrl)}, altyazı sayısı: ${uniqueSubtitles.size}"
            )
            ResolvedStream(
                streamUrl = finalStreamUrl,
                headers = headers,
                subtitles = uniqueSubtitles,
                sources = allSources,
                cloudPlayback = allSources.firstOrNull { it.isSelected }?.cloudPlayback,
            )
        } else {
            Log.w(TAG, "Canlı yayın çözümlenemedi (${channel.name}), hata durumuna geçiliyor.")
            val path = rawUrl.substringBefore('?').lowercase()
            val isDirectMedia = listOf(".m3u8", ".mpd", ".mp4", ".ts").any(path::endsWith)
            val safeFallback = if (isDirectMedia && rawUrl.startsWith("http") &&
                !rawUrl.contains(":::")) {
                rawUrl
            } else {
                ""
            }
            ResolvedStream(
                streamUrl = safeFallback,
                headers = emptyMap(),
                subtitles = collectedSubtitles
            )
        }
    }
}
