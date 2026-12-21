package com.example.emirtv.data.remote

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.model.Movie
import com.example.emirtv.model.Series
import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonToken
import java.io.Reader

/** Reads one item at a time instead of retaining the response string and a complete JSON tree. */
internal object XtreamMediaJsonReader {
    private val factory = JsonFactory()
    private val fields = setOf("stream_id", "series_id", "name", "stream_icon", "cover", "rating",
        "year", "releaseDate", "category_id", "container_extension", "num_seasons")

    fun movies(reader: Reader, username: String, streamUrl: (Int, String) -> String,
        checkCancelled: () -> Unit = {}): List<Movie> = buildList {
        read(reader, checkCancelled) { row ->
            val id = row["stream_id"].asInt()
            if (id <= 0) return@read
            val extension = row["container_extension"] ?: "mp4"
            add(Movie(id = "vod_${username}_$id", name = row["name"]?.trim() ?: AppStrings.get(R.string.importer_xtream_default_movie, id), streamId = id,
                posterUrl = row["stream_icon"].nonEmpty(), rating = row["rating"].nonEmpty(),
                year = row["year"].nonEmpty(), categoryId = row["category_id"].orEmpty(),
                streamUrl = streamUrl(id, extension), containerExtension = extension))
        }
    }

    fun series(reader: Reader, checkCancelled: () -> Unit = {}): List<Series> = buildList {
        read(reader, checkCancelled) { row ->
            val id = row["series_id"].asInt()
            if (id <= 0) return@read
            add(Series(id = "series_$id", name = row["name"]?.trim() ?: AppStrings.get(R.string.importer_xtream_default_series, id), seriesId = id,
                posterUrl = row["cover"].nonEmpty(), rating = row["rating"].nonEmpty(),
                year = row["year"].orEmpty().ifBlank { row["releaseDate"].orEmpty() }.take(4).ifBlank { null },
                categoryId = row["category_id"].orEmpty(), numSeasons = row["num_seasons"].asInt(1)))
        }
    }

    private fun read(reader: Reader, checkCancelled: () -> Unit, consume: (Map<String, String?>) -> Unit) {
        factory.createParser(reader).use { parser ->
            require(parser.nextToken() == JsonToken.START_ARRAY) { AppStrings.get(R.string.importer_xtream_invalid_catalog) }
            var count = 0
            while (true) {
                if (count++ % 128 == 0) checkCancelled()
                val token = parser.nextToken() ?: error(AppStrings.get(R.string.importer_xtream_incomplete_catalog))
                if (token == JsonToken.END_ARRAY) break
                if (token != JsonToken.START_OBJECT) { parser.skipChildren(); continue }
                val row = HashMap<String, String?>(fields.size)
                while (parser.nextToken() != JsonToken.END_OBJECT) {
                    val name = parser.currentName ?: error(AppStrings.get(R.string.importer_xtream_invalid_field))
                    val value = parser.nextToken() ?: error(AppStrings.get(R.string.importer_xtream_incomplete_field))
                    if (name in fields && value.isScalarValue) {
                        row[name] = if (value == JsonToken.VALUE_NULL) null else parser.valueAsString
                    } else parser.skipChildren()
                }
                consume(row)
            }
            checkCancelled()
        }
    }

    private fun String?.nonEmpty() = this?.takeUnless { it.isBlank() || it == "null" }
    private fun String?.asInt(default: Int = 0) = this?.toIntOrNull() ?: this?.toDoubleOrNull()?.toInt() ?: default
}
