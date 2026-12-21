package com.example.emirtv.ui.viewmodel

import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaProviderSearchResult
import com.example.emirtv.plugin.normalizeTitleForMatch
import kotlin.math.abs

private val PLACEHOLDER_ERROR_TITLES = setOf(
    "sayfa bulunamadi",
    "404",
    "404 not found",
    "not found",
    "page not found",
    "sonuc bulunamadi",
    "icerik bulunamadi",
    "no results",
    "no results found",
    "hata",
    "error",
)

private val SEARCH_TOKEN_SEPARATOR = Regex("\\s+")

internal const val STRONG_SEARCH_MATCH_THRESHOLD = 50

/**
 * Kırık site eklentilerinin arama sonucu diye döndürdüğü "Sayfa Bulunamadı" / "404" gibi hata
 * kartlarını ayırır. Kullanıcı gerçekten bu sözcüğü aradıysa gerçek içerik gizlenmez.
 */
internal fun isPlaceholderErrorSearchTitle(title: String, query: String): Boolean {
    val normTitle = normalizeTitleForMatch(title)
    if (normTitle !in PLACEHOLDER_ERROR_TITLES) return false
    val normQuery = normalizeTitleForMatch(query)
    if (normQuery.isBlank()) return true
    return normQuery != normTitle && !normQuery.contains(normTitle)
}

/**
 * Kısa sözcüklerde yanlış eşleşme üretmeden 1-2 harflik yazım hatalarını yakalar:
 * - 4..7 harfli sözcüklerde en fazla 1 harf farkı ("illagal" <-> "illegal")
 * - 8+ harfli sözcüklerde en fazla 2 harf farkı ("openheimer" <-> "oppenheimer")
 */
internal fun isFuzzyTokenMatch(queryToken: String, titleToken: String): Boolean {
    if (queryToken == titleToken) return true
    if (queryToken.length >= 3 && titleToken.startsWith(queryToken)) return true
    val maxDist = when {
        queryToken.length >= 8 && titleToken.length >= 7 -> 2
        queryToken.length >= 4 && titleToken.length >= 4 -> 1
        else -> return false
    }
    if (abs(queryToken.length - titleToken.length) > maxDist) return false
    return boundedEditDistance(queryToken, titleToken, maxDist) <= maxDist
}

private fun boundedEditDistance(a: String, b: String, limit: Int): Int {
    val m = a.length
    val n = b.length
    if (abs(m - n) > limit) return limit + 1
    var prev = IntArray(n + 1) { it }
    var curr = IntArray(n + 1)
    for (i in 1..m) {
        curr[0] = i
        var rowMin = curr[0]
        val ca = a[i - 1]
        for (j in 1..n) {
            val cost = if (ca == b[j - 1]) 0 else 1
            val v = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
            curr[j] = v
            if (v < rowMin) rowMin = v
        }
        if (rowMin > limit) return limit + 1
        val tmp = prev
        prev = curr
        curr = tmp
    }
    return prev[n]
}

/**
 * Bir sonucun aranan sorguyla başlık yakınlığını 0..100 arasında puanlar (harf hatası toleranslı).
 */
internal fun scoreSearchItemRelevance(query: String, title: String): Int {
    val normQuery = normalizeTitleForMatch(query)
    val normTitle = normalizeTitleForMatch(title)
    if (normQuery.isEmpty() || normTitle.isEmpty()) return 0
    if (normTitle == normQuery) return 100
    if (normTitle.startsWith("$normQuery ") || normTitle.startsWith(normQuery)) return 90
    if (normTitle.contains(normQuery)) return 80

    val rawQueryTokens = normQuery.split(SEARCH_TOKEN_SEPARATOR).filter { it.isNotEmpty() }
    val queryTokens = rawQueryTokens.filter { it.length >= 2 }.ifEmpty { rawQueryTokens }
    val titleTokens = normTitle.split(SEARCH_TOKEN_SEPARATOR).filter { it.isNotEmpty() }
    if (queryTokens.isEmpty() || titleTokens.isEmpty()) return 0

    var exactMatched = 0
    var fuzzyMatched = 0
    for (qTok in queryTokens) {
        val hasExact = titleTokens.any { tTok -> tTok == qTok || (qTok.length >= 3 && tTok.startsWith(qTok)) }
        if (hasExact) {
            exactMatched++
        } else if (titleTokens.any { tTok -> isFuzzyTokenMatch(qTok, tTok) }) {
            fuzzyMatched++
        }
    }
    val totalMatched = exactMatched + fuzzyMatched
    if (totalMatched == 0) return 0
    if (totalMatched == queryTokens.size) {
        return if (fuzzyMatched == 0) 70 else 65
    }
    return ((totalMatched * 50) / queryTokens.size).coerceAtLeast(10)
}

internal fun bestSearchRowScore(query: String, result: CloudMediaProviderSearchResult): Int =
    result.items.maxOfOrNull { scoreSearchItemRelevance(query, it.title) } ?: -1

internal fun sanitizeSearchProviderResult(
    query: String,
    result: CloudMediaProviderSearchResult,
): CloudMediaProviderSearchResult {
    if (result.items.isEmpty()) return result
    val cleaned = result.items.filterNot { isPlaceholderErrorSearchTitle(it.title, query) }
    if (cleaned.isEmpty()) return result.copy(items = emptyList())

    val matching = mutableListOf<CloudMediaItem>()
    val unrelated = mutableListOf<CloudMediaItem>()
    for (item in cleaned) {
        if (scoreSearchItemRelevance(query, item.title) > 0) matching += item else unrelated += item
    }
    // Eklenti kendi içinde alakalı sonuç döndürdüyse, aynı satırdaki ilgisiz çöp kartları gizle.
    val filtered = if (matching.isNotEmpty()) matching else cleaned
    return if (filtered.size == result.items.size && filtered == result.items) result else result.copy(items = filtered)
}

/**
 * Arama sürerken yalnızca güçlü eşleşen satırları geliş sırasıyla (ekranı zıplatmadan) gösterir.
 * Arama bitince zayıf satırlar alta eklenir; başka kaynaklarda alakalı sonuç varsa 0 puanlı
 * alakasız satırlar gizlenir (hiç alakalı sonuç yoksa boş ekran kalmaması için yine gösterilir).
 */
internal fun arrangeSearchProviderResults(
    query: String,
    resultsInArrivalOrder: List<CloudMediaProviderSearchResult>,
    isLoading: Boolean,
    hasRelevantIptvResults: Boolean = false,
): List<CloudMediaProviderSearchResult> {
    if (resultsInArrivalOrder.isEmpty()) return emptyList()

    val strong = mutableListOf<CloudMediaProviderSearchResult>()
    val weak = mutableListOf<CloudMediaProviderSearchResult>()
    val unrelated = mutableListOf<CloudMediaProviderSearchResult>()
    val emptyOrFailed = mutableListOf<CloudMediaProviderSearchResult>()

    for (res in resultsInArrivalOrder) {
        if (res.items.isEmpty()) {
            emptyOrFailed += res
        } else {
            val best = bestSearchRowScore(query, res)
            when {
                best >= STRONG_SEARCH_MATCH_THRESHOLD -> strong += res
                best > 0 -> weak += res
                else -> unrelated += res
            }
        }
    }

    if (isLoading) {
        // Arama devam ederken güçlü satırlar sabit sırada akar; zayıf/alakasız satırlar üst sırayı bozmaz.
        return strong + emptyOrFailed
    }

    val hasAnyRelevant = strong.isNotEmpty() || weak.isNotEmpty() || hasRelevantIptvResults
    return buildList(resultsInArrivalOrder.size) {
        addAll(strong)
        addAll(weak)
        if (!hasAnyRelevant) addAll(unrelated)
        addAll(emptyOrFailed)
    }
}
