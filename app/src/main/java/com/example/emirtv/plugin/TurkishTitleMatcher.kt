package com.example.emirtv.plugin

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Channel
import com.example.emirtv.model.MediaSubtitle
import com.example.emirtv.plugin.model.CloudMediaEpisode
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind
import com.example.emirtv.plugin.model.MediaExternalIds
import kotlin.math.abs

private val SERIES_MARKER_REGEX = Regex("""(?:\s*[-–—·|:]\s*|\s+)[Ss](\d{1,2})\s*[EeBb](\d{1,4})\b""")
private val YEAR_IN_BRACKETS_REGEX = Regex("""[\[(]\s*((?:19\d{2}|20[0-3]\d))\s*[\])]""")
private val ANY_YEAR_REGEX = Regex("""\b((?:19\d{2}|20[0-3]\d))\b""")
private val TRAILING_YEAR_REGEX = Regex("""(?<=\S)\s+((?:19\d{2}|20[0-3]\d))$""")
private val BRACKET_TAG_REGEX = Regex("""[\[(][^\]\)]{1,32}[\])]""")
private val LEADING_IPTV_PREFIX_REGEX = Regex(
    """^(?:(?:tr|en|de|fr|ru|ar|uk|us|vip|4k|uhd|fhd|hd|sd|hevc|raw|vod|tr\s*dublaj|tr\s*dub|tr\s*altyaz[iıIİ](?:l[iıIİ])?|tr\s*alt|t[uüUÜ]rk[cçCÇ]e\s*dublaj|t[uüUÜ]rk[cçCÇ]e\s*altyaz[iıIİ](?:l[iıIİ])?|dublaj|altyaz[iıIİ](?:l[iıIİ])?|netflix|disney|amazon|prime|apple|hbo|blutv|exxen|gain|mubi|tod|bein)\s*[:|\-–—/]+\s*)+""",
    RegexOption.IGNORE_CASE,
)
private val LEADING_SEPARATOR_REGEX = Regex("""^\s*[-–—|:]+\s*""")
private val TRAILING_SEPARATOR_REGEX = Regex("""\s*[-–—|:]+\s*$""")
private val NOISE_SUFFIX_REGEX = Regex(
    """(?<![\p{L}\p{N}])(?:t[uüUÜ]rk[cçCÇ]e\s+dublaj|t[uüUÜ]rk[cçCÇ]e\s+altyaz[iıIİ](?:l[iıIİ])?|tr\s+dublaj|tr\s+altyaz[iıIİ](?:l[iıIİ])?|dublaj|altyaz[iıIİ](?:l[iıIİ])?|dual|full\s*hd|4k|uhd|1080p|720p|hd|[iıIİ]zle)(?![\p{L}\p{N}])""",
    RegexOption.IGNORE_CASE,
)
private val CS3_PROVIDER_REGEX = Regex("""^cs3://([^/?#]+)""", RegexOption.IGNORE_CASE)
private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")
private val DUB_KEYWORD_REGEX = Regex("""\b(?:dublaj|dub|dual|tr\s*ses|turkce\s*ses)\b""")
private val SUB_KEYWORD_REGEX = Regex("""\b(?:altyazi(?:li)?|tr\s*alt|tr\s*sub|turkce\s*alt|turkish\s*sub|subbed)\b""")
private val URL_DUB_HINT_REGEX = Regex("""(?:^|[/_\-.?=&])(?:dublaj|tr[-_]?dub|turkce[-_]?dublaj|trdub)(?:$|[/_\-.?=&])|[_-]tr/play\.m3u8""")
private val URL_SUB_HINT_REGEX = Regex("""(?:^|[/_\-.?=&])(?:altyazi(?:li)?|tr[-_]?sub|turkce[-_]?altyazi(?:li)?|trsub)(?:$|[/_\-.?=&])""")
private val TR_WORD_REGEX = Regex("""\b(?:tr|turkce|turkish)\b""")
private val ORIGINAL_AUDIO_REGEX = Regex("""\b(?:orijinal|orjinal|original)\b""")

/** Kaynak arama hedef dili (bugün varsayılan TR; ileride EN/DE gibi diller tek yerden açılır). */
enum class SourceSearchLanguage(
    val code: String,
    val shortLabel: String,
    val siteBadge: String,
    val languageAliases: Set<String>,
) {
    TURKISH(
        code = "tr",
        shortLabel = "TR",
        siteBadge = "TR",
        languageAliases = setOf("tr", "tur", "turkish", "turkce"),
    ),
    ENGLISH(
        code = "en",
        shortLabel = "EN",
        siteBadge = "EN",
        languageAliases = setOf("en", "eng", "english", "ingilizce"),
    ),
    GERMAN(
        code = "de",
        shortLabel = "DE",
        siteBadge = "DE",
        languageAliases = setOf("de", "deu", "ger", "german", "deutsch", "almanca"),
    );

    val dubBadge: String get() = AppStrings.get(R.string.plugin_err_lang_dub_badge, shortLabel)
    val subBadge: String get() = AppStrings.get(R.string.plugin_err_lang_sub_badge, shortLabel)

    fun matchesTag(raw: String): Boolean {
        val clean = foldTurkishAscii(raw).trim()
        if (clean.isBlank()) return false
        return languageAliases.any { alias ->
            clean == alias ||
                clean.startsWith("$alias-") ||
                clean.startsWith("${alias}_") ||
                clean.startsWith("$alias ") ||
                (alias.length >= 5 && clean.contains(alias))
        }
    }

    companion object {
        fun fromCode(code: String?): SourceSearchLanguage =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: TURKISH
    }
}

private val LANGUAGE_CODE_MAP = mapOf(
    "tr" to "TR", "tur" to "TR", "turkish" to "TR", "turkce" to "TR",
    "en" to "EN", "eng" to "EN", "english" to "EN", "ingilizce" to "EN",
    "de" to "DE", "deu" to "DE", "ger" to "DE", "german" to "DE", "deutsch" to "DE", "almanca" to "DE",
    "fr" to "FR", "fra" to "FR", "fre" to "FR", "french" to "FR", "fransizca" to "FR",
    "es" to "ES", "spa" to "ES", "spanish" to "ES", "ispanyolca" to "ES",
    "it" to "IT", "ita" to "IT", "italian" to "IT", "italyanca" to "IT",
    "ru" to "RU", "rus" to "RU", "russian" to "RU", "rusca" to "RU",
    "ar" to "AR", "ara" to "AR", "arabic" to "AR", "arapca" to "AR",
    "ja" to "JA", "jpn" to "JA", "japanese" to "JA", "japonca" to "JA",
    "ko" to "KO", "kor" to "KO", "korean" to "KO", "korece" to "KO",
    "zh" to "ZH", "chi" to "ZH", "zho" to "ZH", "chinese" to "ZH", "cince" to "ZH",
    "pt" to "PT", "por" to "PT", "portuguese" to "PT", "portekizce" to "PT",
    "hi" to "HI", "hin" to "HI", "hindi" to "HI", "hintce" to "HI",
)

internal fun normalizeLanguageDisplayCode(raw: String?): String? {
    val clean = foldTurkishAscii(raw.orEmpty()).trim()
    if (clean.isBlank()) return null
    LANGUAGE_CODE_MAP[clean]?.let { return it }
    val primary = clean.substringBefore('-').substringBefore('_').substringBefore(' ').trim()
    LANGUAGE_CODE_MAP[primary]?.let { return it }
    for ((alias, code) in LANGUAGE_CODE_MAP) {
        if (alias.length >= 5 && clean.contains(alias)) return code
    }
    return primary.takeIf { it.length == 2 && it.all { ch -> ch in 'a'..'z' } }?.uppercase()
}

internal fun orderTargetLanguageFirst(
    codes: List<String>,
    targetLanguage: SourceSearchLanguage = SourceSearchLanguage.TURKISH,
): List<String> {
    val unique = codes.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
    val (target, rest) = unique.partition { it == targetLanguage.shortLabel }
    return target + rest
}

private val IGNORABLE_ARTICLE_TOKENS = setOf("the", "a", "an", "of", "and", "ve")
private val SEQUEL_PREFIX_TOKENS = setOf("part", "chapter", "bolum", "kisim", "vol", "volume")
private val ROMAN_OR_WORD_NUMBERS = mapOf(
    "ii" to "2",
    "iii" to "3",
    "iv" to "4",
    "v" to "5",
    "vi" to "6",
    "vii" to "7",
    "viii" to "8",
    "ix" to "9",
    "x" to "10",
    "two" to "2",
    "three" to "3",
    "four" to "4",
    "five" to "5",
    "six" to "6",
    "iki" to "2",
    "uc" to "3",
    "dort" to "4",
)
private val ROMAN_STANDALONE_NUMBERS = mapOf(
    "ii" to "2",
    "iii" to "3",
    "iv" to "4",
    "v" to "5",
    "vi" to "6",
    "vii" to "7",
    "viii" to "8",
    "ix" to "9",
    "x" to "10",
)

fun extractYearFromText(text: String?): Int? {
    if (text.isNullOrBlank()) return null
    return ANY_YEAR_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
}

fun parseTurkishSourceQuery(channel: Channel): TurkishSourceQuery? {
    val category = channel.category.trim()
    val url = channel.streamUrl.trim()
    val isVod = category.equals("Filmler", ignoreCase = true) ||
        category.equals("Diziler", ignoreCase = true) ||
        url.endsWith(".mp4", ignoreCase = true) ||
        url.endsWith(".mkv", ignoreCase = true)
    if (!isVod) return null

    val rawName = channel.name.trim()
    if (rawName.length < 2) return null

    val reference = (channel.resolverUrl ?: channel.streamUrl).trim()
    val excludeProviderId = CS3_PROVIDER_REGEX.find(reference)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

    val seriesMatch = SERIES_MARKER_REGEX.find(rawName)
    val season = seriesMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
    val episode = seriesMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
    val isSeries = category.equals("Diziler", ignoreCase = true) || (season != null && episode != null)

    val beforeEpisode = if (seriesMatch != null) {
        rawName.substring(0, seriesMatch.range.first).trim()
    } else {
        rawName
    }

    val strippedForYear = stripTitleNoiseKeepingYear(beforeEpisode)
    val year = channel.mediaYear
        ?: YEAR_IN_BRACKETS_REGEX.find(beforeEpisode)?.groupValues?.getOrNull(1)?.toIntOrNull()
        ?: TRAILING_YEAR_REGEX.find(strippedForYear)?.groupValues?.getOrNull(1)?.toIntOrNull()

    val cleanTitle = cleanTitleForSearch(beforeEpisode)
    if (cleanTitle.length < 2) return null

    return TurkishSourceQuery(
        title = cleanTitle,
        rawTitle = rawName,
        year = year,
        isSeries = isSeries,
        season = season,
        episode = episode,
        excludeProviderId = excludeProviderId,
        ids = MediaExternalIds(
            imdb = normalizeImdbId(channel.mediaImdbId),
            tmdb = normalizeTmdbId(channel.mediaTmdbId),
        ),
        durationMinutes = channel.mediaDurationMinutes?.takeIf { it > 0 },
        actors = normalizePersonNames(channel.mediaActors),
    )
}

private fun stripTitleNoiseKeepingYear(raw: String): String {
    return raw
        .trim()
        .replace(LEADING_IPTV_PREFIX_REGEX, "")
        .replace(YEAR_IN_BRACKETS_REGEX, " ")
        .replace(BRACKET_TAG_REGEX, " ")
        .replace(NOISE_SUFFIX_REGEX, " ")
        .replace(LEADING_SEPARATOR_REGEX, "")
        .replace(TRAILING_SEPARATOR_REGEX, "")
        .replace(Regex("""\s+"""), " ")
        .trim()
}

internal fun cleanTitleForSearch(raw: String): String {
    return stripTitleNoiseKeepingYear(raw)
        .replace(TRAILING_YEAR_REGEX, "")
        .replace(LEADING_SEPARATOR_REGEX, "")
        .replace(TRAILING_SEPARATOR_REGEX, "")
        .replace(Regex("""\s+"""), " ")
        .trim()
}

internal fun foldTurkishAscii(text: String): String {
    val sb = StringBuilder(text.length)
    for (ch in text) {
        when (ch) {
            'ç', 'Ç' -> sb.append('c')
            'ğ', 'Ğ' -> sb.append('g')
            'ı', 'I', 'İ', 'î', 'Î' -> sb.append('i')
            'ö', 'Ö' -> sb.append('o')
            'ş', 'Ş' -> sb.append('s')
            'ü', 'Ü', 'û', 'Û' -> sb.append('u')
            'â', 'Â' -> sb.append('a')
            else -> sb.append(ch.lowercaseChar())
        }
    }
    return sb.toString()
}

internal fun normalizeTitleForMatch(text: String): String =
    NON_ALNUM_REGEX.replace(foldTurkishAscii(cleanTitleForSearch(text)), " ").trim()

/**
 * Normalizes sequel/installment markers (e.g. "2", "II", "Part Two" -> "2") so
 * "Avatar" never matches "Avatar 2" and "Dune" never matches "Dune: Part Two",
 * while "Dune: Part Two" still matches "Dune Part 2".
 */
internal fun extractInstallmentNumbers(normalizedTitle: String): Set<String> {
    val tokens = normalizedTitle.split(' ').filter { it.isNotBlank() }
    if (tokens.isEmpty()) return emptySet()
    val result = linkedSetOf<String>()
    for (i in tokens.indices) {
        val tok = tokens[i]
        val prev = tokens.getOrNull(i - 1)
        val numeric = tok.toIntOrNull()
        when {
            numeric != null && numeric in 2..20 -> result += numeric.toString()
            tok in ROMAN_STANDALONE_NUMBERS -> result += ROMAN_STANDALONE_NUMBERS.getValue(tok)
            prev in SEQUEL_PREFIX_TOKENS && tok in ROMAN_OR_WORD_NUMBERS ->
                result += ROMAN_OR_WORD_NUMBERS.getValue(tok)
        }
    }
    return result
}

private fun canonicalMatchTokens(normalizedTitle: String): List<String> {
    val raw = normalizedTitle.split(' ').filter { it.isNotBlank() }
    val out = mutableListOf<String>()
    for (i in raw.indices) {
        val tok = raw[i]
        val prev = raw.getOrNull(i - 1)
        val mapped = when {
            tok in ROMAN_STANDALONE_NUMBERS -> ROMAN_STANDALONE_NUMBERS.getValue(tok)
            prev in SEQUEL_PREFIX_TOKENS && tok in ROMAN_OR_WORD_NUMBERS ->
                ROMAN_OR_WORD_NUMBERS.getValue(tok)
            else -> tok
        }
        out += mapped
    }
    val filtered = out.filter { it !in IGNORABLE_ARTICLE_TOKENS }
    return filtered.ifEmpty { out }
}

internal fun scoreTitleMatch(query: TurkishSourceQuery, item: CloudMediaItem): Int {
    if (item.kind == CloudMediaKind.LIVE || item.catalogKind == CloudMediaKind.LIVE) return 0
    if (query.isSeries && (item.catalogKind == CloudMediaKind.MOVIE || item.kind == CloudMediaKind.MOVIE)) return 0
    if (!query.isSeries && (item.catalogKind == CloudMediaKind.SERIES || item.kind == CloudMediaKind.SERIES)) return 0

    // Hard-reject clear year mismatches (e.g. 1984 vs 2021 remake); allow 2..4 year typos ONLY when cast/ID can verify in Phase 2
    val yearDelta = if (query.year != null && item.year != null) {
        val diff = abs(query.year - item.year)
        when {
            diff == 0 -> 10
            diff == 1 -> 5
            diff == 2 -> -25
            diff <= MAX_CAST_OVERRIDE_YEAR_DIFF && canVerifyWrongSiteYear(query.fingerprint) -> -20
            else -> return 0
        }
    } else 0

    val q = normalizeTitleForMatch(query.title)
    val t = normalizeTitleForMatch(item.title)
    if (q.isBlank() || t.isBlank()) return 0

    // Sequel lock: installment numbers (2, 3, II, Part Two, etc.) must match exactly
    if (extractInstallmentNumbers(q) != extractInstallmentNumbers(t)) {
        // Tek istisna: numarası yazılmamış ama alt başlığı aynı devam filmi ("İllegal Hayatlar: Meclis").
        return if (isSameInstallmentWithoutNumber(query.title, item.title)) {
            (SUBTITLED_INSTALLMENT_SCORE + yearDelta).coerceAtLeast(0)
        } else {
            0
        }
    }

    val qTokens = canonicalMatchTokens(q)
    val tTokens = canonicalMatchTokens(t)
    if (qTokens.isEmpty() || tTokens.isEmpty()) return 0

    val baseScore = when {
        q == t -> 100
        qTokens == tTokens -> 96
        // Single-word titles (e.g. "Dark", "Lost", "Avatar") must never match multi-word different titles ("Dark Matter")
        qTokens.size == 1 || tTokens.size == 1 -> 0
        else -> {
            val qSet = qTokens.toSet()
            val tSet = tTokens.toSet()
            val overlap = qSet.intersect(tSet).size
            val recall = overlap.toDouble() / qSet.size
            val precision = overlap.toDouble() / tSet.size
            if (recall >= 0.85 && precision >= 0.75) {
                (70 + 25 * precision).toInt()
            } else {
                0
            }
        }
    }
    if (baseScore == 0) return 0

    return (baseScore + yearDelta).coerceAtLeast(0)
}

/** Alt başlık ayracı: "Ad 2: Alt Başlık" veya "Ad 2 - Alt Başlık". */
private val SUBTITLE_SEPARATOR_REGEX = Regex("""\s*:\s*|\s+[-–—]\s+""")
private val WHITESPACE_REGEX = Regex("""\s+""")

/** Numarası yazılmamış devam filmi eşleşmesinin puanı; otomatik geçiş eşiğinin (90) biraz üstü. */
private const val SUBTITLED_INSTALLMENT_SCORE = 92

private fun isInstallmentToken(token: String): Boolean {
    val folded = foldTurkishAscii(token)
    return folded.toIntOrNull()?.let { it in 2..20 } == true || folded in ROMAN_STANDALONE_NUMBERS
}

/** "İllegal Hayatlar 2: Meclis" -> ("İllegal Hayatlar 2", "Meclis"); alt başlık yoksa null. */
private fun splitMainAndSubtitle(raw: String): Pair<String, String>? {
    val clean = cleanTitleForSearch(raw)
    val separator = SUBTITLE_SEPARATOR_REGEX.find(clean) ?: return null
    val main = clean.substring(0, separator.range.first).trim()
    val subtitle = clean.substring(separator.range.last + 1).trim()
    if (normalizeTitleForMatch(main).isBlank() || normalizeTitleForMatch(subtitle).isBlank()) return null
    return main to subtitle
}

private fun normalizedWithoutInstallment(text: String): String =
    normalizeTitleForMatch(text).split(' ').filter { it.isNotBlank() && !isInstallmentToken(it) }.joinToString(" ")

/**
 * Bazı eklentiler devam filminin numarasını yazmıyor: "İllegal Hayatlar 2: Meclis" başka eklentide
 * "İllegal Hayatlar: Meclis" (cihaz ölçümünde 9 eklentide böyle). Aynı alt başlık filmi ilk filmden
 * ayırdığı için numara farkı yalnızca bu durumda göz ardı edilir. "Avatar" / "Avatar 2" veya
 * "İllegal Hayatlar" / "İllegal Hayatlar 2: Meclis" gibi alt başlığı olmayan adlar eşleşmez.
 */
internal fun isSameInstallmentWithoutNumber(a: String, b: String): Boolean {
    val (mainA, subtitleA) = splitMainAndSubtitle(a) ?: return false
    val (mainB, subtitleB) = splitMainAndSubtitle(b) ?: return false
    val normalizedSubtitle = normalizeTitleForMatch(subtitleA)
    if (normalizedSubtitle != normalizeTitleForMatch(subtitleB)) return false
    if (extractInstallmentNumbers(normalizedSubtitle).isNotEmpty()) return false
    val numbersA = extractInstallmentNumbers(normalizeTitleForMatch(mainA))
    val numbersB = extractInstallmentNumbers(normalizeTitleForMatch(mainB))
    // Yalnızca bir tarafta numara olmalı: "2: Meclis" ile "3: Meclis" farklı filmdir.
    if (numbersA == numbersB || (numbersA.isNotEmpty() && numbersB.isNotEmpty())) return false
    val baseA = normalizedWithoutInstallment(mainA)
    return baseA.isNotBlank() && baseA == normalizedWithoutInstallment(mainB)
}

/**
 * Numaralı ve alt başlıklı addan, eklenti aramasına verilecek kök ad: "İllegal Hayatlar 2: Meclis" ->
 * "İllegal Hayatlar". Bazı eklentiler (Filmizyon, FilmIzleyim) tam adla veya "Ad Alt Başlık" ile sonuç
 * vermiyor, yalnızca kök adla buluyor. Numara veya alt başlık yoksa null.
 */
internal fun installmentBaseSearchTitle(raw: String): String? {
    val (main, _) = splitMainAndSubtitle(raw) ?: return null
    if (extractInstallmentNumbers(normalizeTitleForMatch(main)).isEmpty()) return null
    val base = main.split(WHITESPACE_REGEX).filterNot(::isInstallmentToken).joinToString(" ").trim()
    return base.takeIf { normalizeTitleForMatch(it).length >= 2 }
}

internal fun findMatchingEpisodes(
    episodes: List<CloudMediaEpisode>,
    season: Int,
    episode: Int,
): List<CloudMediaEpisode> {
    return episodes
        .filter { it.season == season && it.number == episode && it.data.isNotBlank() }
        .sortedByDescending { ep ->
            val folded = foldTurkishAscii(ep.title)
            when {
                DUB_KEYWORD_REGEX.containsMatchIn(folded) -> 2
                SUB_KEYWORD_REGEX.containsMatchIn(folded) -> 1
                else -> 0
            }
        }
}

internal fun isTurkishLanguageTag(raw: String): Boolean {
    val clean = foldTurkishAscii(raw).trim()
    if (clean.isBlank()) return false
    return clean == "tr" ||
        clean == "tur" ||
        clean == "turkish" ||
        clean == "turkce" ||
        clean.startsWith("tr-") ||
        clean.startsWith("tr_") ||
        clean.startsWith("tr ") ||
        clean.startsWith("turkish ") ||
        clean.startsWith("turkce ")
}

internal fun isLanguageSubtitle(
    subtitle: MediaSubtitle,
    targetLanguage: SourceSearchLanguage = SourceSearchLanguage.TURKISH,
): Boolean = targetLanguage.matchesTag(subtitle.language) || targetLanguage.matchesTag(subtitle.label)

internal fun isTurkishSubtitle(subtitle: MediaSubtitle): Boolean =
    isLanguageSubtitle(subtitle, SourceSearchLanguage.TURKISH)

internal fun orderSubtitlesForLanguage(
    subtitles: List<MediaSubtitle>,
    targetLanguage: SourceSearchLanguage = SourceSearchLanguage.TURKISH,
    defaultTargetSubtitle: Boolean = true,
): List<MediaSubtitle> {
    if (subtitles.isEmpty()) return emptyList()
    val (matching, other) = subtitles.distinctBy { it.url.trim() }.partition { isLanguageSubtitle(it, targetLanguage) }
    val (forcedMatching, fullMatching) = matching.partition { isForcedSubtitleLabel(it.label) }
    return fullMatching.map { it.copy(isDefault = defaultTargetSubtitle) } +
        forcedMatching.map { it.copy(isDefault = false) } +
        other.map { it.copy(isDefault = false) }
}

internal fun orderTurkishSubtitlesFirst(subtitles: List<MediaSubtitle>): List<MediaSubtitle> =
    orderSubtitlesForLanguage(subtitles, SourceSearchLanguage.TURKISH, defaultTargetSubtitle = true)

internal fun isOriginalOnlyLabel(sourceName: String, linkSource: String = ""): Boolean =
    ORIGINAL_AUDIO_REGEX.containsMatchIn(foldTurkishAscii("$linkSource $sourceName"))

internal fun isExplicitSubtitleLabel(sourceName: String, linkSource: String = "", episodeTitle: String = ""): Boolean =
    SUB_KEYWORD_REGEX.containsMatchIn(foldTurkishAscii("$linkSource $sourceName $episodeTitle"))

internal fun hasPureDublajHint(
    title: String = "",
    tags: List<String> = emptyList(),
    dubStatuses: Set<String> = emptySet(),
): Boolean {
    val hasDubStatus = dubStatuses.any { it.equals("Dubbed", ignoreCase = true) }
    val hasSubStatus = dubStatuses.any { it.equals("Subbed", ignoreCase = true) }
    if (hasDubStatus && !hasSubStatus) return true
    val folded = foldTurkishAscii((listOf(title) + tags).joinToString(" "))
    if (folded.isBlank()) return false
    return DUB_KEYWORD_REGEX.containsMatchIn(folded) &&
        !SUB_KEYWORD_REGEX.containsMatchIn(folded) &&
        !ORIGINAL_AUDIO_REGEX.containsMatchIn(folded)
}

internal fun classifyTurkishSource(
    sourceName: String,
    subtitles: List<MediaSubtitle>,
    providerIsTurkish: Boolean = false,
    episodeTitle: String = "",
    linkSource: String = "",
    streamUrl: String = "",
    pageDubOnlyHint: Boolean = false,
    targetLanguage: SourceSearchLanguage = SourceSearchLanguage.TURKISH,
): TurkishMatchLevel {
    val folded = foldTurkishAscii("$linkSource $sourceName $episodeTitle")
    val foldedUrl = foldTurkishAscii(streamUrl.substringBefore('#'))
    val hasTargetSub = subtitles.any { isLanguageSubtitle(it, targetLanguage) }
    val isExplicitSub = SUB_KEYWORD_REGEX.containsMatchIn(folded) || URL_SUB_HINT_REGEX.containsMatchIn(foldedUrl)
    val isExplicitOriginal = ORIGINAL_AUDIO_REGEX.containsMatchIn(folded)

    if (targetLanguage == SourceSearchLanguage.TURKISH) {
        if (DUB_KEYWORD_REGEX.containsMatchIn(folded) || URL_DUB_HINT_REGEX.containsMatchIn(foldedUrl)) {
            return TurkishMatchLevel.DUBBED
        }
        if (pageDubOnlyHint && !isExplicitSub && !isExplicitOriginal && !hasTargetSub) {
            return TurkishMatchLevel.DUBBED
        }
        if (hasTargetSub || isExplicitSub) {
            return TurkishMatchLevel.SUBBED
        }
        if (isExplicitOriginal) {
            return TurkishMatchLevel.OTHER
        }
        if (providerIsTurkish || TR_WORD_REGEX.containsMatchIn(folded)) {
            return TurkishMatchLevel.TURKISH
        }
        return TurkishMatchLevel.OTHER
    }

    val mentionsTarget = targetLanguage.languageAliases.any { alias ->
        Regex("""\b${Regex.escape(alias)}\b""").containsMatchIn(folded)
    }
    if (mentionsTarget && DUB_KEYWORD_REGEX.containsMatchIn(folded)) return TurkishMatchLevel.DUBBED
    if (hasTargetSub) return TurkishMatchLevel.SUBBED
    if (mentionsTarget) return TurkishMatchLevel.TURKISH
    return TurkishMatchLevel.OTHER
}

internal fun buildSourceLanguageSummary(
    level: TurkishMatchLevel,
    audioLanguages: List<String> = emptyList(),
    targetLanguage: SourceSearchLanguage = SourceSearchLanguage.TURKISH,
): String = when (level) {
    TurkishMatchLevel.DUBBED -> {
        val extras = audioLanguages.filterNot { it.equals(targetLanguage.shortLabel, ignoreCase = true) }
        if (extras.isNotEmpty()) {
            AppStrings.get(
                R.string.plugin_err_lang_dub_audio,
                targetLanguage.dubBadge,
                (listOf(targetLanguage.shortLabel) + extras).joinToString(", "),
            )
        } else {
            targetLanguage.dubBadge
        }
    }
    TurkishMatchLevel.SUBBED -> targetLanguage.subBadge
    TurkishMatchLevel.TURKISH -> AppStrings.get(R.string.plugin_err_lang_site_unknown, targetLanguage.siteBadge)
    TurkishMatchLevel.OTHER -> {
        if (audioLanguages.isNotEmpty()) {
            AppStrings.get(R.string.plugin_err_lang_audio, audioLanguages.joinToString(", "))
        } else {
            AppStrings.get(R.string.plugin_err_backup_source)
        }
    }
}

private val QUALITY_VARIANT_NOISE_REGEX = Regex(
    """\b(?:full\s*hd|full|uhd|4k|fhd|hd|sd|low|lowest|mobile|medium|high|auto|master\s*hls|hls|mp4|mkv|\d{3,4}p|tr\s*dublaj|turkce\s*dublaj|tr\s*altyazi(?:li)?|turkce\s*altyazi(?:li)?|dublaj|altyazi(?:li)?|tr)\b"""
)
private val LABEL_SEGMENT_SPLIT_REGEX = Regex("""\s*[·|]\s*""")

/**
 * Aynı sunucunun farklı çözünürlük kopyalarını (ör. "Ok.Ru full (1080p)", "Ok.Ru hd (720p)",
 * "Ok.Ru sd (480p)", "Ok.Ru low (360p)") tek anahtara indirir; farklı sunucular ("Vidmoly" / "Filemoon")
 * veya numaralı aynalar ("Vidmoly 1" / "Vidmoly 2") ayrı kalır.
 */
internal fun sourceVariantBucketKey(
    rawSourceName: String,
    linkSource: String = "",
    streamUrl: String = "",
): String {
    val primary = rawSourceName.trim().ifBlank { linkSource.trim() }
    val folded = foldTurkishAscii(primary)
    val cleaned = NON_ALNUM_REGEX.replace(QUALITY_VARIANT_NOISE_REGEX.replace(folded, " "), " ").trim()
    if (cleaned.isNotBlank()) return cleaned
    val fallbackSource = NON_ALNUM_REGEX.replace(
        QUALITY_VARIANT_NOISE_REGEX.replace(foldTurkishAscii(linkSource), " "),
        " ",
    ).trim()
    if (fallbackSource.isNotBlank()) return fallbackSource
    return runCatching {
        java.net.URI(streamUrl.trim().substringBefore('#')).host?.lowercase().orEmpty()
    }.getOrDefault("")
}

internal fun formatTurkishSourceName(
    providerName: String,
    rawSourceName: String,
    level: TurkishMatchLevel,
    quality: Int,
    linkSource: String = "",
    isTrailer: Boolean = false,
    /** Eşleşen yapımın yılı; aynı adlı farklı filmler listede ayırt edilebilsin diye gösterilir. */
    matchedYear: Int? = null,
    targetLanguage: SourceSearchLanguage = SourceSearchLanguage.TURKISH,
): String {
    val cleanRaw = rawSourceName.trim()
    val cleanProvider = providerName.trim()
    val cleanLinkSource = linkSource.trim()
    val rawWithQuality = if (quality > 0 && !cleanRaw.contains("${quality}p", ignoreCase = true)) {
        "$cleanRaw (${quality}p)"
    } else {
        cleanRaw
    }
    val badge = when (level) {
        TurkishMatchLevel.DUBBED -> targetLanguage.dubBadge
        TurkishMatchLevel.SUBBED -> targetLanguage.subBadge
        TurkishMatchLevel.TURKISH -> targetLanguage.siteBadge
        TurkishMatchLevel.OTHER -> null
    }
    val redundantBadges = buildSet {
        badge?.let { add(foldTurkishAscii(it)) }
        val langShort = foldTurkishAscii(targetLanguage.shortLabel)
        when (level) {
            TurkishMatchLevel.DUBBED -> {
                add("$langShort dublaj")
                add("$langShort dub")
            }
            TurkishMatchLevel.SUBBED -> {
                add("$langShort altyazi")
                add("$langShort sub")
            }
            TurkishMatchLevel.TURKISH -> {
                add("$langShort site")
            }
            TurkishMatchLevel.OTHER -> Unit
        }
    }
    val dedupedLinkSource = cleanLinkSource
        .split(LABEL_SEGMENT_SPLIT_REGEX)
        .map(String::trim)
        .filter { seg ->
            seg.isNotBlank() &&
                foldTurkishAscii(seg) !in redundantBadges &&
                !seg.equals(cleanProvider, ignoreCase = true) &&
                !rawWithQuality.contains(seg, ignoreCase = true)
        }
        .joinToString(" · ")
    val parts = buildList {
        badge?.let(::add)
        if (cleanProvider.isNotBlank() &&
            !dedupedLinkSource.startsWith(cleanProvider, ignoreCase = true) &&
            !rawWithQuality.startsWith(cleanProvider, ignoreCase = true)
        ) {
            add(cleanProvider)
        }
        matchedYear?.takeIf { it in 1888..2100 }?.let { add(it.toString()) }
        if (dedupedLinkSource.isNotBlank()) {
            add(dedupedLinkSource)
        }
        if (rawWithQuality.isNotBlank()) add(rawWithQuality)
    }
    val base = parts.joinToString(" · ").ifBlank {
        cleanProvider.ifBlank { AppStrings.get(R.string.plugin_err_lang_source_fallback, targetLanguage.shortLabel) }
    }
    return if (isTrailer && !base.contains("fragman", ignoreCase = true) && !base.contains("trailer", ignoreCase = true)) {
        AppStrings.get(R.string.plugin_err_possible_trailer, base)
    } else {
        base
    }
}
