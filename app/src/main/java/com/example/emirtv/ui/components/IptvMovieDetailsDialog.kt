package com.example.emirtv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.emirtv.model.MediaResumeEntry
import com.example.emirtv.model.Movie
import com.example.emirtv.model.VodDetails
import com.example.emirtv.plugin.model.CloudMediaDetails
import com.example.emirtv.plugin.model.CloudMediaItem
import com.example.emirtv.plugin.model.CloudMediaKind

internal fun parseIptvYear(primary: String?, releaseDate: String?): Int? {
    val yearRegex = Regex("\\b(19\\d{2}|20\\d{2})\\b")
    primary?.let { yearRegex.find(it)?.value?.toIntOrNull() }?.let { return it }
    return releaseDate?.let { yearRegex.find(it)?.value?.toIntOrNull() }
}

internal fun parseIptvRating(primary: String?, fallback: String?): String? {
    fun clean(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val numeric = trimmed.replace(',', '.').toDoubleOrNull()
        if (numeric != null && numeric <= 0.0) return null
        return trimmed
    }
    return clean(primary) ?: clean(fallback)
}

internal fun parseIptvDurationMinutes(raw: String?): Int? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val parts = trimmed.split(':').map { it.trim().toIntOrNull() }
    if (parts.size == 3 && parts.all { it != null }) {
        val hours = parts[0]!!
        val mins = parts[1]!!
        val secs = parts[2]!!
        if (hours >= 0 && mins in 0..59 && secs in 0..59) {
            val total = hours * 60 + mins + if (secs >= 30) 1 else 0
            return total.takeIf { it > 0 }
        }
    }
    if (parts.size == 2 && parts.all { it != null }) {
        val mins = parts[0]!!
        val secs = parts[1]!!
        if (mins >= 0 && secs in 0..59) {
            val total = mins + if (secs >= 30) 1 else 0
            return total.takeIf { it > 0 }
        }
    }
    val lower = trimmed.lowercase()
    val hourMatch = Regex("(\\d+)\\s*(?:saat|sa|hr|hrs|h)\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val minMatch = Regex("(\\d+)\\s*(?:dakika|dk|min|mins|m)\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (hourMatch != null || minMatch != null) {
        val total = (hourMatch ?: 0) * 60 + (minMatch ?: 0)
        return total.takeIf { it > 0 }
    }
    return Regex("(\\d+)").find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
}

internal fun parseIptvTags(genre: String?): List<String> =
    genre.orEmpty()
        .split(',', '/', '|')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

internal fun parseIptvActors(cast: String?): List<String> =
    cast.orEmpty()
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

internal fun iptvMovieToCloudMediaDetails(
    movie: Movie,
    details: VodDetails?,
): CloudMediaDetails {
    val year = parseIptvYear(movie.year, details?.releaseDate)
    val rating = parseIptvRating(movie.rating, details?.rating)
    val posterUrl = details?.posterUrl?.takeIf { it.isNotBlank() } ?: movie.posterUrl
    return CloudMediaDetails(
        item = CloudMediaItem(
            providerId = "iptv",
            providerName = "IPTV",
            url = movie.id,
            title = movie.name,
            posterUrl = posterUrl,
            kind = CloudMediaKind.MOVIE,
            year = year,
            rating = rating,
        ),
        plot = details?.plot?.trim()?.takeIf { it.isNotEmpty() },
        year = year,
        playbackData = movie.streamUrl,
        episodes = emptyList(),
        backgroundPosterUrl = details?.backdropUrl?.takeIf { it.isNotBlank() } ?: posterUrl,
        tags = parseIptvTags(details?.genre),
        durationMinutes = parseIptvDurationMinutes(details?.duration),
        rating = rating,
        actors = parseIptvActors(details?.cast),
    )
}

/** IPTV film detay ekranı; eklentilerle aynı tam ekran sinematik detay tasarımını kullanır. */
@Composable
fun IptvMovieDetailsDialog(
    movie: Movie,
    details: VodDetails?,
    isLoading: Boolean,
    isTv: Boolean = true,
    resumeEntry: MediaResumeEntry? = null,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
) {
    val mapped = remember(movie, details) { iptvMovieToCloudMediaDetails(movie, details) }
    CloudMediaDetailsDialog(
        details = mapped,
        isTv = isTv,
        onDismiss = onDismiss,
        onPlay = { onPlay() },
        isLoadingDetails = isLoading,
        resumeEntry = resumeEntry,
        rootTestTag = "iptv_movie_details",
    )
}
