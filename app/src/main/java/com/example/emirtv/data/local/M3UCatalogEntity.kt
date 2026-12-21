package com.example.emirtv.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.emirtv.model.Channel
import com.example.emirtv.data.parser.M3UMediaClassifier

@Entity(tableName = "m3u_catalogs")
data class M3UCatalogEntity(
    @PrimaryKey val playlistId: String,
    val generation: String,
    val entryCount: Int,
)

@Entity(tableName = "m3u_entries", primaryKeys = ["generation", "position"], indices = [
    Index(value = ["generation", "category", "position"]),
    Index(value = ["generation", "channelId"]),
    Index(value = ["generation", "contentKind", "category", "position"]),
    Index(value = ["generation", "contentKind", "position"]),
    Index(value = ["generation", "mediaId"]),
    Index(value = ["generation", "seriesKey", "season", "episode"]),
])
data class M3UEntryEntity(
    val generation: String,
    val position: Int,
    val channelId: String,
    val name: String,
    val category: String,
    val logoUrl: String?,
    val streamUrl: String,
    val userAgent: String?,
    val referer: String?,
    val sourceType: String?,
    val resolverKey: String?,
    val isFavorite: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "'LIVE'") val contentKind: String = "LIVE",
    @androidx.room.ColumnInfo(defaultValue = "''") val mediaId: String = "",
    val seriesKey: String? = null,
    val seriesTitle: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "1") val season: Int = 1,
    @androidx.room.ColumnInfo(defaultValue = "1") val episode: Int = 1,
) {
    fun toChannel() = Channel(channelId, name, category, logoUrl, streamUrl, userAgent, referer,
        sourceType = sourceType, resolverKey = resolverKey,
        isIptvAdult = com.example.emirtv.parental.AdultCategory.matches(category))

    companion object {
        fun from(channel: Channel, generation: String, position: Int): M3UEntryEntity {
            val media = M3UMediaClassifier.classify(channel.name, channel.category, channel.streamUrl)
            return M3UEntryEntity(
            generation, position, channel.id, channel.name, channel.category, channel.logoUrl,
            channel.streamUrl, channel.userAgent, channel.referer, channel.sourceType, channel.resolverKey,
            contentKind = media.kind, mediaId = media.id, seriesKey = media.seriesKey,
            seriesTitle = media.seriesTitle, season = media.season, episode = media.episode)
        }
    }
}

data class M3UCategoryCount(val category: String, val entryCount: Int)

@Entity(tableName = "m3u_series", primaryKeys = ["generation", "seriesKey"], indices = [
    Index(value = ["generation", "seriesId"], unique = true),
    Index(value = ["generation", "category", "seriesId"]),
])
data class M3USeriesEntity(
    val generation: String, val seriesKey: String, val seriesId: Int,
    val name: String, val category: String, val logoUrl: String?, val numSeasons: Int = 1,
)
