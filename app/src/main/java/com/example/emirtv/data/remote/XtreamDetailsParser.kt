package com.example.emirtv.data.remote

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.VodDetails
import org.json.JSONArray
import org.json.JSONObject

/** Xtream `get_vod_info` / `get_series_info` yanıtlarındaki bilgi kartı alanlarını okur. */
internal object XtreamDetailsParser {

    fun vodDetails(jsonString: String): VodDetails? = try {
        JSONObject(jsonString).optJSONObject("info")?.let(::details)
    } catch (_: Exception) { null }

    fun seriesDetails(root: JSONObject): VodDetails? = root.optJSONObject("info")?.let(::details)

    fun episodePlot(info: JSONObject?): String? = info?.text("plot") ?: info?.text("description")

    fun episodeImage(info: JSONObject?): String? = info?.text("movie_image") ?: info?.firstText("backdrop_path")

    fun duration(info: JSONObject?): String? {
        info ?: return null
        val seconds = info.optLong("duration_secs", 0L)
        if (seconds > 0L) return formatMinutes(seconds / 60)
        val minutes = info.optString("episode_run_time").toLongOrNull() ?: 0L
        if (minutes > 0L) return formatMinutes(minutes)
        return info.text("duration")
    }

    private fun details(info: JSONObject): VodDetails? {
        val details = VodDetails(
            plot = info.text("plot") ?: info.text("description"),
            genre = info.text("genre"),
            cast = info.text("cast") ?: info.text("actors"),
            director = info.text("director"),
            releaseDate = info.text("releasedate") ?: info.text("releaseDate"),
            duration = duration(info),
            country = info.text("country"),
            backdropUrl = info.firstText("backdrop_path"),
            posterUrl = info.text("cover_big") ?: info.text("movie_image") ?: info.text("cover"),
            rating = info.text("rating")?.takeIf { it != "0" },
        )
        return details.takeIf { it != VodDetails() }
    }

    private fun formatMinutes(total: Long): String? {
        if (total <= 0L) return null
        val hours = total / 60
        val minutes = total % 60
        return when {
            hours == 0L -> AppStrings.get(R.string.time_duration_minutes, minutes)
            minutes == 0L -> AppStrings.get(R.string.time_duration_hours, hours)
            else -> AppStrings.get(R.string.time_duration_hours_minutes, hours, minutes)
        }
    }

    private fun JSONObject.text(key: String): String? =
        optString(key).trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

    /** Bazı paneller görsel alanlarını dizi olarak gönderir; ilk dolu değeri kullanır. */
    private fun JSONObject.firstText(key: String): String? = when (val value = opt(key)) {
        is JSONArray -> (0 until value.length()).asSequence().map { value.optString(it).trim() }
            .firstOrNull { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        else -> text(key)
    }
}
