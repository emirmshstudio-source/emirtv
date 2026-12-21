package com.example.emirtv.plugin

import android.content.Context
import android.util.Log
import com.example.emirtv.EmirTvApplication
import com.lagradost.cloudstream3.TvType
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal enum class ProviderRunResult {
    /** Doğrulanmış eşleşme bulundu ve en az bir oynatılabilir kaynak üretildi. */
    SUCCESS,

    /** Eklenti hatasız yanıt verdi ama bu yapımı arşivinde bulamadı (veya yalnızca yanlış yıl döndü). */
    EMPTY,

    /** Zaman aşımı, ağ/eklenti hatası veya eşleşen içerikten hiç kaynak üretilemedi. */
    FAILURE,
}

internal data class ProviderRunOutcome(
    val result: ProviderRunResult,
    val durationMs: Long,
)

/**
 * Bir eklentinin film veya dizi tarafındaki zamanla sönümlenen performans özeti.
 * Eski kayıtların ağırlığı her yeni denemede [TurkishProviderScorecard.DECAY] ile azalır;
 * böylece bozulan siteler hızla alta iner, düzelen siteler birkaç başarıyla tekrar yükselir.
 */
internal data class ProviderMediaStats(
    val successes: Float = 0f,
    val failures: Float = 0f,
    val empties: Float = 0f,
    val avgResponseMs: Long = 0L,
    val totalSamples: Int = 0,
    val lastUpdatedMs: Long = 0L,
    val lastAttemptMs: Long = 0L,
) {
    val isNew: Boolean
        get() = totalSamples <= 0

    val isPoor: Boolean
        get() = totalSamples >= TurkishProviderScorecard.MIN_SAMPLES_FOR_POOR &&
            failures >= TurkishProviderScorecard.POOR_FAILURE_THRESHOLD &&
            successes < failures * 0.5f
}

internal data class ProviderScoreEntry(
    val movie: ProviderMediaStats = ProviderMediaStats(),
    val series: ProviderMediaStats = ProviderMediaStats(),
) {
    val lastUpdatedMs: Long
        get() = maxOf(movie.lastUpdatedMs, series.lastUpdatedMs)
}

internal interface ScorecardStorage {
    fun load(): String?
    fun save(serialized: String)
}

private class SharedPreferencesScorecardStorage : ScorecardStorage {
    private val prefs
        get() = EmirTvApplication.appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): String? = runCatching { prefs?.getString(KEY_V1, null) }.getOrNull()

    override fun save(serialized: String) {
        runCatching { prefs?.edit()?.putString(KEY_V1, serialized)?.apply() }
            .onFailure { Log.w(TAG, "Eklenti karnesi kaydedilemedi: ${it.message}") }
    }

    companion object {
        private const val TAG = "ProviderScorecard"
        private const val PREFS_NAME = "emirtv_provider_scorecard"
        private const val KEY_V1 = "v1"
    }
}

/**
 * Diğer eklentilerde film/dizi kaynak araması için kalıcı eklenti karnesi ve akıllı sıralayıcı.
 *
 * - Film ve dizi istatistiklerini ayrı tutar.
 * - Boş sonuçları (arşivde yok) gerçek hatalardan (timeout/çökme/0 link) hafif tutar.
 * - Türkçe genel eklentileri önde tutarken çalışmayanları alta düşürür, uzman türleri
 *   (yalnızca anime/çizgi film/Kore) genel film/dizi eklentilerinin arkasına alır.
 * - Yeni eklentilere 1-2 keşif yeri, kötü karneli eklentilere ise bekleme süresi dolunca
 *   periyodik yeniden deneme şansı verir.
 */
internal class TurkishProviderScorecard(
    private val storage: ScorecardStorage? = null,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val poorRetryCooldownMs: Long = DEFAULT_POOR_RETRY_COOLDOWN_MS,
    private val maxEntries: Int = MAX_STORED_PROVIDERS,
) {
    private val lock = Any()
    private val entries = LinkedHashMap<String, ProviderScoreEntry>()
    private var loaded = false

    fun statsFor(providerId: String, isSeries: Boolean): ProviderMediaStats = synchronized(lock) {
        ensureLoadedLocked()
        val entry = entries[normalizeKey(providerId)] ?: return ProviderMediaStats()
        if (isSeries) entry.series else entry.movie
    }

    fun scoreFor(stats: ProviderMediaStats): Float {
        val positive = stats.successes.coerceAtLeast(0f)
        val negative = stats.failures.coerceAtLeast(0f) + stats.empties.coerceAtLeast(0f) * EMPTY_PENALTY_WEIGHT
        val reliability = (positive + PRIOR_SUCCESS) / (positive + negative + PRIOR_TOTAL)
        val speedBonus = if (stats.avgResponseMs <= 0L) {
            UNKNOWN_SPEED_BONUS
        } else {
            val clamped = stats.avgResponseMs.coerceIn(0L, SPEED_WINDOW_MS)
            ((SPEED_WINDOW_MS - clamped).toFloat() / SPEED_WINDOW_MS.toFloat()) * MAX_SPEED_BONUS
        }
        return reliability + speedBonus
    }

    /**
     * Aday eklentileri tür uyumu, Türkçe önceliği, karne puanı ve keşif/yeniden deneme kotalarıyla seçip sıralar.
     * Dönen liste en fazla [maxCount] eklenti içerir; en yüksek güvenilirlikli eklentiler baştadır.
     */
    fun selectProviders(
        candidates: List<TurkishSourceProvider>,
        isSeries: Boolean,
        maxCount: Int,
    ): List<TurkishSourceProvider> {
        if (maxCount <= 0 || candidates.isEmpty()) return emptyList()
        val now = clockMs()
        val ranked = synchronized(lock) {
            ensureLoadedLocked()
            candidates.mapIndexed { index, provider ->
                val stats = entries[normalizeKey(provider.id)]?.let { if (isSeries) it.series else it.movie }
                    ?: ProviderMediaStats()
                RankedCandidate(
                    provider = provider,
                    stats = stats,
                    score = scoreFor(stats),
                    isSpecialty = provider.isSpecialtyOnly(isSeries),
                    originalIndex = index,
                )
            }
        }

        val sortedAll = ranked.sortedWith(CANDIDATE_COMPARATOR)
        if (sortedAll.size <= maxCount) {
            return sortedAll.map { it.provider }
        }

        val newQuota = when {
            maxCount >= 10 -> 2
            maxCount >= 4 -> 1
            else -> 0
        }
        val poorRetryQuota = if (maxCount >= 6) 1 else 0

        val reservedIds = hashSetOf<String>()
        val reservedNew = if (newQuota > 0) {
            sortedAll.asSequence()
                .filter { !it.isSpecialty && it.stats.isNew }
                .take(newQuota)
                .onEach { reservedIds.add(it.provider.id) }
                .toList()
        } else {
            emptyList()
        }

        val reservedPoor = if (poorRetryQuota > 0) {
            sortedAll.asSequence()
                .filter {
                    !it.isSpecialty &&
                        it.stats.isPoor &&
                        it.provider.id !in reservedIds &&
                        (now - it.stats.lastAttemptMs) >= poorRetryCooldownMs
                }
                .sortedWith(
                    compareBy<RankedCandidate> { it.stats.lastAttemptMs }
                        .thenByDescending { it.provider.isTurkishLanguage }
                        .thenByDescending { it.score }
                )
                .take(poorRetryQuota)
                .onEach { reservedIds.add(it.provider.id) }
                .toList()
        } else {
            emptyList()
        }

        val primaryQuota = (maxCount - reservedNew.size - reservedPoor.size).coerceAtLeast(0)
        val primary = sortedAll.asSequence()
            .filter { it.provider.id !in reservedIds }
            .take(primaryQuota)
            .toList()

        return (primary + reservedNew + reservedPoor)
            .sortedWith(CANDIDATE_COMPARATOR)
            .map { it.provider }
    }

    /**
     * Bir arama turunda fiilen çalıştırılan eklentilerin sonuçlarını tek seferde kaydeder ve diske yazar.
     */
    fun recordBatch(isSeries: Boolean, outcomes: Map<String, ProviderRunOutcome>) {
        if (outcomes.isEmpty()) return
        val now = clockMs()
        val serialized = synchronized(lock) {
            ensureLoadedLocked()
            for ((providerId, outcome) in outcomes) {
                val key = normalizeKey(providerId)
                if (key.isEmpty()) continue
                val current = entries[key] ?: ProviderScoreEntry()
                val oldStats = if (isSeries) current.series else current.movie
                val updated = updateStats(oldStats, outcome, now)
                entries[key] = if (isSeries) current.copy(series = updated) else current.copy(movie = updated)
            }
            pruneLocked()
            if (storage != null) serializeLocked() else null
        }
        if (serialized != null) {
            storage?.save(serialized)
        }
    }

    internal fun entryCount(): Int = synchronized(lock) {
        ensureLoadedLocked()
        entries.size
    }

    private fun updateStats(
        old: ProviderMediaStats,
        outcome: ProviderRunOutcome,
        now: Long,
    ): ProviderMediaStats {
        val clampedDuration = outcome.durationMs.coerceIn(1L, MAX_RECORDED_DURATION_MS)
        val nextAvg = if (old.avgResponseMs <= 0L) {
            clampedDuration
        } else {
            (old.avgResponseMs * 3L + clampedDuration) / 4L
        }
        return ProviderMediaStats(
            successes = old.successes * DECAY + if (outcome.result == ProviderRunResult.SUCCESS) 1f else 0f,
            failures = old.failures * DECAY + if (outcome.result == ProviderRunResult.FAILURE) 1f else 0f,
            empties = old.empties * DECAY + if (outcome.result == ProviderRunResult.EMPTY) 1f else 0f,
            avgResponseMs = nextAvg,
            totalSamples = (old.totalSamples + 1).coerceAtMost(MAX_TOTAL_SAMPLES),
            lastUpdatedMs = now,
            lastAttemptMs = now,
        )
    }

    private fun pruneLocked() {
        if (entries.size <= maxEntries) return
        val toRemove = entries.entries
            .sortedBy { it.value.lastUpdatedMs }
            .take(entries.size - maxEntries)
            .map { it.key }
        toRemove.forEach(entries::remove)
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        val raw = storage?.load()?.takeIf { it.isNotBlank() } ?: return
        parseSerialized(raw, entries)
        pruneLocked()
    }

    private fun serializeLocked(): String {
        val root = JSONObject()
        for ((key, entry) in entries) {
            val item = JSONObject()
            if (entry.movie.totalSamples > 0) item.put("m", encodeStats(entry.movie))
            if (entry.series.totalSamples > 0) item.put("s", encodeStats(entry.series))
            if (item.length() > 0) root.put(key, item)
        }
        return root.toString()
    }

    private data class RankedCandidate(
        val provider: TurkishSourceProvider,
        val stats: ProviderMediaStats,
        val score: Float,
        val isSpecialty: Boolean,
        val originalIndex: Int,
    ) {
        /**
         * 0: Çalışan/kanıtlanmış Türkçe genel eklenti
         * 1: Yeni (henüz denenmemiş) Türkçe genel eklenti
         * 2: Çalışan/kanıtlanmış yabancı genel eklenti
         * 3: Yeni yabancı genel eklenti
         * 4: Kötü karneli genel eklenti
         * 5: Yalnızca uzman tür (anime/çizgi film/Kore) eklentisi
         */
        val tier: Int
            get() = when {
                isSpecialty -> 5
                stats.isPoor -> 4
                provider.isTurkishLanguage && !stats.isNew -> 0
                provider.isTurkishLanguage -> 1
                !stats.isNew -> 2
                else -> 3
            }
    }

    companion object {
        internal const val DECAY = 0.75f
        internal const val EMPTY_PENALTY_WEIGHT = 0.15f
        internal const val MIN_SAMPLES_FOR_POOR = 3
        internal const val POOR_FAILURE_THRESHOLD = 1.5f
        internal const val MAX_STORED_PROVIDERS = 250
        internal const val DEFAULT_POOR_RETRY_COOLDOWN_MS = 6L * 60L * 60L * 1000L

        private const val PRIOR_SUCCESS = 0.5f
        private const val PRIOR_TOTAL = 1.0f
        private const val SPEED_WINDOW_MS = 4_000L
        private const val MAX_SPEED_BONUS = 0.15f
        private const val UNKNOWN_SPEED_BONUS = 0.05f
        private const val MAX_RECORDED_DURATION_MS = 30_000L
        private const val MAX_TOTAL_SAMPLES = 10_000

        private val CANDIDATE_COMPARATOR = compareBy<RankedCandidate> { it.tier }
            .thenByDescending { if (it.tier == 5) it.provider.isTurkishLanguage else false }
            .thenBy { if (it.tier == 5) it.stats.isPoor else false }
            .thenByDescending { if (it.tier == 4) it.provider.isTurkishLanguage else false }
            .thenByDescending { it.score }
            .thenBy { it.originalIndex }

        val shared: TurkishProviderScorecard by lazy {
            TurkishProviderScorecard(storage = SharedPreferencesScorecardStorage())
        }

        private fun normalizeKey(providerId: String): String =
            providerId.trim().lowercase(Locale.ROOT)

        private fun encodeStats(stats: ProviderMediaStats): JSONArray = JSONArray().apply {
            put(round3(stats.successes))
            put(round3(stats.failures))
            put(round3(stats.empties))
            put(stats.avgResponseMs)
            put(stats.totalSamples)
            put(stats.lastUpdatedMs)
            put(stats.lastAttemptMs)
        }

        private fun decodeStats(array: JSONArray?): ProviderMediaStats {
            if (array == null || array.length() < 5) return ProviderMediaStats()
            return ProviderMediaStats(
                successes = array.optDouble(0, 0.0).toFloat().coerceAtLeast(0f),
                failures = array.optDouble(1, 0.0).toFloat().coerceAtLeast(0f),
                empties = array.optDouble(2, 0.0).toFloat().coerceAtLeast(0f),
                avgResponseMs = array.optLong(3, 0L).coerceAtLeast(0L),
                totalSamples = array.optInt(4, 0).coerceAtLeast(0),
                lastUpdatedMs = array.optLong(5, 0L).coerceAtLeast(0L),
                lastAttemptMs = array.optLong(6, array.optLong(5, 0L)).coerceAtLeast(0L),
            )
        }

        private fun parseSerialized(raw: String, target: MutableMap<String, ProviderScoreEntry>) {
            runCatching {
                val root = JSONObject(raw)
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = normalizeKey(keys.next())
                    if (key.isEmpty()) continue
                    val obj = root.optJSONObject(key) ?: continue
                    val movie = decodeStats(obj.optJSONArray("m"))
                    val series = decodeStats(obj.optJSONArray("s"))
                    if (movie.totalSamples > 0 || series.totalSamples > 0) {
                        target[key] = ProviderScoreEntry(movie = movie, series = series)
                    }
                }
            }
        }

        private fun round3(value: Float): Double = kotlin.math.round(value.toDouble() * 1000.0) / 1000.0
    }
}

internal fun defaultTurkishProviderScorecard(): TurkishProviderScorecard =
    if (EmirTvApplication.appContext != null) {
        TurkishProviderScorecard.shared
    } else {
        TurkishProviderScorecard(storage = null)
    }

private val GENERAL_MOVIE_TV_TYPES = setOf(
    TvType.Movie,
    TvType.Documentary,
    TvType.Torrent,
    TvType.Others,
    TvType.CustomMedia,
)

private val GENERAL_SERIES_TV_TYPES = setOf(
    TvType.TvSeries,
    TvType.Documentary,
    TvType.Torrent,
    TvType.Others,
    TvType.CustomMedia,
)

/**
 * Yalnızca anime, çizgi film, OVA veya Kore/Asya dizisi türü bildiren eklentiler genel film/dizi
 * aramasında uzman kabul edilir; tamamen dışlanmaz ama genel eklentilerin arkasına alınır.
 */
internal fun isSpecialtyOnlyTvTypes(types: Set<TvType>, isSeries: Boolean): Boolean {
    if (types.isEmpty()) return false
    val generalTypes = if (isSeries) GENERAL_SERIES_TV_TYPES else GENERAL_MOVIE_TV_TYPES
    return types.none { it in generalTypes }
}
