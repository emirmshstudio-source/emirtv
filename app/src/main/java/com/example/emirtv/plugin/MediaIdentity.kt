package com.example.emirtv.plugin

import com.example.emirtv.plugin.model.MediaExternalIds
import java.text.Normalizer
import kotlin.math.abs

/** Başka eklentide bulunan aynı adlı adayın, izlenen içerikle aynı yapım olup olmadığı. */
enum class MediaMatchVerdict {
    /** Ortak kimlik aynı ya da yıl tutuyor ve oyuncu/süre çelişmiyor. Otomatik geçiş yapılabilir. */
    CONFIRMED,

    /** Ortak kimlik farklı ya da yıllar tutmuyor: başka bir yapım. Kaynak gösterilmez. */
    REJECTED,

    /** Oyuncu listesi veya süre başka bir yapımı gösteriyor. Otomatik geçilmez, kaynak listede kalır. */
    CONFLICTING,

    /** Karşılaştırılacak kimlik veya yıl yok. Otomatik geçilmez, kaynak listede kalır. */
    UNVERIFIED,
}

/** Bir yapımı aynı adlı diğerlerinden ayırmaya yarayan bilgiler. [actors] normalize edilmiş adlardır. */
data class MediaFingerprint(
    val year: Int?,
    val ids: MediaExternalIds = MediaExternalIds(),
    val durationMinutes: Int? = null,
    val actors: Set<String> = emptySet(),
    val isSeries: Boolean = false,
)

/** Aynı film kaynaklar arasında bir yıl farkla yazılabiliyor (cihaz ölçümünde 1972/1973 görüldü). */
private const val MAX_RELEASE_YEAR_DIFF = 1

/** Bir site yapım yılını birkaç yıl yanlış yazsa bile (ör. 2019/2022), en az 3 ortak oyuncu + süre uyumuyla kurtarılabilecek üst sınır. */
internal const val MAX_CAST_OVERRIDE_YEAR_DIFF = 4

/** Oyuncu çelişkisi için iki listede de en az bu kadar ad olmalı; kısa/eksik listeler karar vermez. */
private const val MIN_ACTORS_FOR_CONFLICT = 3

/**
 * Cihaz ölçümünde aynı filmin listeleri (IMDb ile doğrulanan 222 çift) tamamen örtüştü. Farklı çizgi
 * filmler ise aynı seslendirme sanatçılarını paylaşabiliyor (Disney Aladdin ile 1992 kopyasında tek ortak
 * ad: Corey Burton); bu yüzden tek ortak ad yetmez, kısa listenin en az yarısı ortak olmalı.
 */
private const val MIN_SHARED_ACTOR_RATIO = 0.5

/** Adayın listesi kanal nesnesinde saklanmadığı için tamamı karşılaştırılır (sıralaması farklı olabilir). */
internal const val MAX_CANDIDATE_ACTORS = 200

/** Kurgu farkları (ör. uzatılmış sürüm) çelişki sayılmasın diye geniş tutulan süre toleransı. */
private const val MIN_DURATION_TOLERANCE_MINUTES = 20
private const val DURATION_TOLERANCE_PERCENT = 20

/**
 * Kanal nesnesinde taşınacak en fazla oyuncu adı; bellek kullanımını sınırlar. Bazı eklentiler listeyi
 * alfabetik verdiği için (AsianDizi) ilk birkaç ad başrolleri içermeyebilir; 40 ad bu payı bırakır.
 */
internal const val MAX_MATCH_ACTORS = 40

private val IMDB_ID_REGEX = Regex("^tt\\d{6,10}$")
private val TMDB_ID_REGEX = Regex("^[1-9]\\d{0,9}$")
private val SYNC_JSON_PAIR_REGEX = Regex("\"([A-Za-z]+)\"\\s*:\\s*\"?([^\",}\\s]*)\"?")
private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")
private val NON_ALNUM_NAME_REGEX = Regex("[^a-z0-9]+")
private val CAST_SEPARATOR_REGEX = Regex("[,;/|]")
private val CLOCK_DURATION_REGEX = Regex("^(\\d{1,3}):(\\d{2})(?::(\\d{2}))?$")
private val HOURS_REGEX = Regex("(\\d+)\\s*(?:sa|saat|h|hr|hrs|hour|hours)\\b", RegexOption.IGNORE_CASE)
private val MINUTES_REGEX = Regex("(\\d+)\\s*(?:dk|dak|dakika|m|min|mins|minute|minutes)\\b", RegexOption.IGNORE_CASE)

internal fun normalizeImdbId(raw: String?): String? =
    raw?.trim()?.lowercase()?.takeIf(IMDB_ID_REGEX::matches)

internal fun normalizeTmdbId(raw: String?): String? =
    raw?.trim()?.takeIf(TMDB_ID_REGEX::matches)

/**
 * CloudStream `syncData` kimlikleri iki biçimde taşıyabilir: düz anahtarlar ("imdb" -> "tt…")
 * veya tek bir anahtar altında JSON metni ({"Imdb":"tt…","Tmdb":"…"}). İkisini de okur;
 * geçersiz ve "null" değerleri yok sayar.
 */
internal fun extractMediaExternalIds(syncData: Map<String, String>?): MediaExternalIds {
    if (syncData.isNullOrEmpty()) return MediaExternalIds()
    var imdb: String? = null
    var tmdb: String? = null
    fun offer(key: String, value: String?) {
        when (key.trim().lowercase()) {
            "imdb" -> if (imdb == null) imdb = normalizeImdbId(value)
            "tmdb" -> if (tmdb == null) tmdb = normalizeTmdbId(value)
        }
    }
    for ((key, value) in syncData) {
        val trimmed = value.trim()
        if (trimmed.startsWith("{")) {
            SYNC_JSON_PAIR_REGEX.findAll(trimmed).forEach { match -> offer(match.groupValues[1], match.groupValues[2]) }
        } else {
            offer(key, trimmed)
        }
    }
    return MediaExternalIds(imdb = imdb, tmdb = tmdb)
}

/** "İsmail Hacıoğlu", "Ismail Hacioglu" ve "Stellan Skarsgård"/"Skarsgard" aynı anahtara iner. */
internal fun normalizePersonName(raw: String): String? {
    val folded = foldTurkishAscii(raw.trim())
    val withoutMarks = COMBINING_MARKS_REGEX.replace(Normalizer.normalize(folded, Normalizer.Form.NFD), "")
    return NON_ALNUM_NAME_REGEX.replace(withoutMarks, " ").trim().takeIf { it.length >= 3 }
}

internal fun normalizePersonNames(names: Iterable<String>, limit: Int = MAX_MATCH_ACTORS): Set<String> =
    names.asSequence().mapNotNull(::normalizePersonName).distinct().take(limit).toSet()

/** IPTV bilgi kartındaki "Ad1, Ad2, Ad3" biçimli oyuncu metnini ada böler. */
internal fun splitCastNames(cast: String?): List<String> =
    cast.orEmpty().split(CAST_SEPARATOR_REGEX).map(String::trim).filter(String::isNotEmpty).take(MAX_MATCH_ACTORS)

/** "1 sa 58 dk", "58 dk", "2 sa", "01:58:12", "118 min" veya "118" biçimlerini dakikaya çevirir. */
internal fun parseDurationMinutes(text: String?): Int? {
    val clean = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    clean.toIntOrNull()?.let { return it.takeIf { minutes -> minutes > 0 } }
    // Xtream "duration" alanı saat:dakika:saniye veya iki parçalı (saat:dakika / dakika:saniye) olabilir.
    CLOCK_DURATION_REGEX.matchEntire(clean)?.let { match ->
        val first = match.groupValues[1].toIntOrNull() ?: return null
        val second = match.groupValues[2].toIntOrNull() ?: return null
        val thirdText = match.groupValues[3]
        if (second >= 60) return null
        val minutes = if (thirdText.isNotEmpty()) {
            val third = thirdText.toIntOrNull() ?: return null
            if (third >= 60) return null
            first * 60 + second
        } else if (first >= 10) {
            // İki parçalı "45:00" / "118:30" gibi değerler dakika:saniye biçimindedir.
            first
        } else {
            first * 60 + second
        }
        return minutes.takeIf { it > 0 }
    }
    val hours = HOURS_REGEX.find(clean)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val minutes = MINUTES_REGEX.find(clean)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    return (hours * 60 + minutes).takeIf { it > 0 }
}

private fun actorsConflict(origin: Set<String>, candidate: Set<String>): Boolean {
    if (origin.size < MIN_ACTORS_FOR_CONFLICT || candidate.size < MIN_ACTORS_FOR_CONFLICT) return false
    val shared = origin.count(candidate::contains)
    return shared < MIN_SHARED_ACTOR_RATIO * minOf(origin.size, candidate.size)
}

private fun durationsConflict(origin: Int?, candidate: Int?): Boolean {
    if (origin == null || candidate == null || origin <= 0 || candidate <= 0) return false
    val tolerance = maxOf(MIN_DURATION_TOLERANCE_MINUTES, maxOf(origin, candidate) * DURATION_TOLERANCE_PERCENT / 100)
    return abs(origin - candidate) > tolerance
}

private fun sharesMostActors(origin: Set<String>, candidate: Set<String>): Boolean {
    if (origin.size < MIN_ACTORS_FOR_CONFLICT || candidate.size < MIN_ACTORS_FOR_CONFLICT) return false
    return origin.count(candidate::contains) >= MIN_SHARED_ACTOR_RATIO * minOf(origin.size, candidate.size)
}

/** Farklı adlı bir adayın doğrulanabilmesi için kaynak içerikte kimlik ya da yıl + yeterli oyuncu olmalı. */
internal fun canVerifyAlternateTitle(origin: MediaFingerprint): Boolean =
    origin.ids.imdb != null ||
        origin.ids.tmdb != null ||
        (origin.year != null && origin.actors.size >= MIN_ACTORS_FOR_CONFLICT)

internal fun canVerifyWrongSiteYear(origin: MediaFingerprint): Boolean =
    origin.ids.imdb != null ||
        origin.ids.tmdb != null ||
        origin.actors.size >= MIN_ACTORS_FOR_CONFLICT

/**
 * Adı farklı yazılan aday için (ör. "Aladdin" / "Alaaddin", "Dune" / "Dune: Çöl Gezegeni") yıl tek başına
 * yetmez: aynı yıl çekilmiş başka bir film olabilir ("Planet Dune", 2021). Ortak kimlik ya da tutan yıl ile
 * oyuncuların çoğunun ortak olması gerekir; kanıt yetmezse aday hiç gösterilmez.
 */
internal fun verifyAlternateTitleMatch(origin: MediaFingerprint, candidate: MediaFingerprint): MediaMatchVerdict {
    val originImdb = origin.ids.imdb
    val candidateImdb = candidate.ids.imdb
    if (originImdb != null && candidateImdb != null) {
        return if (originImdb == candidateImdb) MediaMatchVerdict.CONFIRMED else MediaMatchVerdict.REJECTED
    }
    val originTmdb = origin.ids.tmdb
    val candidateTmdb = candidate.ids.tmdb
    if (originTmdb != null && candidateTmdb != null) {
        return if (originTmdb == candidateTmdb) MediaMatchVerdict.CONFIRMED else MediaMatchVerdict.REJECTED
    }
    val originYear = origin.year ?: return MediaMatchVerdict.REJECTED
    val candidateYear = candidate.year ?: return MediaMatchVerdict.REJECTED
    if (abs(originYear - candidateYear) > MAX_RELEASE_YEAR_DIFF) return MediaMatchVerdict.REJECTED
    val durationConflict = !origin.isSeries && !candidate.isSeries &&
        durationsConflict(origin.durationMinutes, candidate.durationMinutes)
    return if (!durationConflict && sharesMostActors(origin.actors, candidate.actors)) {
        MediaMatchVerdict.CONFIRMED
    } else {
        MediaMatchVerdict.REJECTED
    }
}

/**
 * Başlık puanı aynı adlı farklı yapımları ayıramaz: yeniden çekimler (Aslan Kral 1994/2019) ve
 * aynı yıl çekilmiş farklı filmler (1992'de üç ayrı Aladdin) cihaz ölçümünde görüldü.
 * Sıra: ortak kimlik kesin karar verir; yoksa yıl farkı eler; yıl tutsa bile oyuncu listesi veya
 * süre başka yapımı gösteriyorsa otomatik geçiş engellenir.
 */
internal fun verifyMediaMatch(origin: MediaFingerprint, candidate: MediaFingerprint): MediaMatchVerdict {
    val originImdb = origin.ids.imdb
    val candidateImdb = candidate.ids.imdb
    if (originImdb != null && candidateImdb != null) {
        return if (originImdb == candidateImdb) MediaMatchVerdict.CONFIRMED else MediaMatchVerdict.REJECTED
    }
    val originTmdb = origin.ids.tmdb
    val candidateTmdb = candidate.ids.tmdb
    if (originTmdb != null && candidateTmdb != null) {
        return if (originTmdb == candidateTmdb) MediaMatchVerdict.CONFIRMED else MediaMatchVerdict.REJECTED
    }
    val originYear = origin.year
    val candidateYear = candidate.year
    val yearsKnown = originYear != null && candidateYear != null
    val durationConflict = !origin.isSeries && !candidate.isSeries &&
        durationsConflict(origin.durationMinutes, candidate.durationMinutes)
    if (yearsKnown && abs(originYear!! - candidateYear!!) > MAX_RELEASE_YEAR_DIFF) {
        val yearDiff = abs(originYear - candidateYear)
        return if (yearDiff <= MAX_CAST_OVERRIDE_YEAR_DIFF &&
            !durationConflict &&
            sharesMostActors(origin.actors, candidate.actors)
        ) {
            MediaMatchVerdict.CONFIRMED
        } else {
            MediaMatchVerdict.REJECTED
        }
    }
    // Dizilerde süre bölüm uzunluğudur ve kaynaklar arasında tutarlı değildir; yalnızca oyuncular kullanılır.
    if (actorsConflict(origin.actors, candidate.actors) || durationConflict) return MediaMatchVerdict.CONFLICTING
    return if (yearsKnown) MediaMatchVerdict.CONFIRMED else MediaMatchVerdict.UNVERIFIED
}
