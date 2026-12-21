package com.example.emirtv.data.parser

import java.security.MessageDigest
import java.util.Locale

/** Only explicit path/category information identifies VOD; ambiguous entries remain live. */
internal object M3UMediaClassifier {
    const val LIVE = "LIVE"
    const val MOVIE = "MOVIE"
    const val SERIES = "SERIES"
    data class Media(
        val kind: String, val id: String, val seriesKey: String? = null,
        val seriesTitle: String? = null, val season: Int = 1, val episode: Int = 1,
    )
    private val episodePattern = Regex("\\bS\\s*(\\d{1,4})\\s*E\\s*(\\d{1,5})\\b", RegexOption.IGNORE_CASE)
    private val seriesCategories = setOf("series", "dizi", "diziler")
    private val movieCategories = setOf("movies", "movie", "filmler", "film", "vod")
    private val files = setOf("mp4", "mkv", "avi", "m4v", "webm", "mov", "mpg", "mpeg")
    private val digest = ThreadLocal.withInitial { MessageDigest.getInstance("SHA-256") }

    fun classify(name: String, category: String, url: String): Media {
        val path = url.substringBefore('?').substringBefore('#').substringAfter("://", "").substringAfter('/', "")
        val root = path.substringBefore('/').lowercase(Locale.ROOT)
        val episode = episodePattern.find(name)
        val categoryName = category.trim().lowercase(Locale.ROOT)
        val kind = when {
            root == "live" -> LIVE
            root == "movie" -> MOVIE
            root == "series" -> SERIES
            categoryName in seriesCategories -> SERIES
            categoryName in movieCategories -> MOVIE
            path.substringAfterLast('.', "").lowercase(Locale.ROOT) in files -> if (episode != null) SERIES else MOVIE
            else -> LIVE
        }
        val id = if (kind == LIVE) "" else buildString(64) {
            for (byte in digest.get().digest(url.toByteArray(Charsets.UTF_8))) {
                val value = byte.toInt() and 255
                append("0123456789abcdef"[value ushr 4]); append("0123456789abcdef"[value and 15])
            }
        }
        if (kind != SERIES) return Media(kind, id)
        // Without episode metadata, preserve a standalone item instead of merging unrelated streams.
        val title = episode?.let { name.substring(0, it.range.first).trim().trimEnd('|', '-', ':').trim() }
            ?.takeIf { it.isNotEmpty() } ?: name
        val key = if (episode == null) "single:$id"
            else "${category.length}:$category:${title.lowercase(Locale.ROOT)}"
        return Media(kind, id, key, title,
            episode?.groupValues?.get(1)?.toIntOrNull() ?: 1,
            episode?.groupValues?.get(2)?.toIntOrNull() ?: 1)
    }
}
