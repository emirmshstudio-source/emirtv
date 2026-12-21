package com.example.emirtv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface M3UCatalogDao {
    @Query("SELECT c.* FROM m3u_catalogs c WHERE c.playlistId IN (SELECT id FROM playlists WHERE isActive=1 AND type='M3U') OR (c.playlistId='__m3u_cache__' AND NOT EXISTS(SELECT 1 FROM playlists WHERE isActive=1)) LIMIT 1")
    fun activeCatalog(): Flow<M3UCatalogEntity?>

    @Query("SELECT * FROM m3u_catalogs WHERE playlistId=:playlistId LIMIT 1")
    suspend fun catalog(playlistId: String): M3UCatalogEntity?

    @Query("SELECT c.playlistId FROM m3u_catalogs c WHERE NOT EXISTS (SELECT 1 FROM m3u_entries e WHERE e.generation = c.generation AND e.contentKind != 'LIVE') AND NOT EXISTS (SELECT 1 FROM m3u_series s WHERE s.generation = c.generation)")
    fun m3uPlaylistIdsWithoutMedia(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<M3UEntryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun publish(catalog: M3UCatalogEntity)

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND category NOT IN (:blockedCategories) ORDER BY position LIMIT :limit OFFSET :offset")
    suspend fun page(generation: String, offset: Int, limit: Int, blockedCategories: List<String> = emptyList()): List<M3UEntryEntity>

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND category=:category AND category NOT IN (:blockedCategories) ORDER BY position LIMIT :limit OFFSET :offset")
    suspend fun categoryPage(generation: String, category: String, offset: Int, limit: Int, blockedCategories: List<String> = emptyList()): List<M3UEntryEntity>

    @Query("SELECT category, COUNT(*) AS entryCount FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND category NOT IN (:blockedCategories) GROUP BY category ORDER BY MIN(position)")
    suspend fun categories(generation: String, blockedCategories: List<String> = emptyList()): List<M3UCategoryCount>

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND channelId=:id AND category NOT IN (:blockedCategories) ORDER BY position LIMIT 1")
    suspend fun channel(generation: String, id: String, blockedCategories: List<String> = emptyList()): M3UEntryEntity?

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND channelId=:id AND streamUrl=:url AND category NOT IN (:blockedCategories) ORDER BY position LIMIT 1")
    suspend fun channelByUrl(generation: String, id: String, url: String, blockedCategories: List<String> = emptyList()): M3UEntryEntity?

    @Query("SELECT COUNT(*) FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND position<:position AND category NOT IN (:blockedCategories)")
    suspend fun position(generation: String, position: Int, blockedCategories: List<String> = emptyList()): Int

    @Query("SELECT COUNT(*) FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND category=:category AND position<:position AND category NOT IN (:blockedCategories)")
    suspend fun positionInCategory(generation: String, position: Int, category: String, blockedCategories: List<String> = emptyList()): Int

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND category=:category AND position>:position AND category NOT IN (:blockedCategories) ORDER BY position LIMIT 1")
    suspend fun next(generation: String, category: String, position: Int, blockedCategories: List<String> = emptyList()): M3UEntryEntity?

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND category=:category AND position<:position AND category NOT IN (:blockedCategories) ORDER BY position DESC LIMIT 1")
    suspend fun previous(generation: String, category: String, position: Int, blockedCategories: List<String> = emptyList()): M3UEntryEntity?

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND category=:category AND category NOT IN (:blockedCategories) ORDER BY position DESC LIMIT 1")
    suspend fun last(generation: String, category: String, blockedCategories: List<String> = emptyList()): M3UEntryEntity?

    @Query("UPDATE m3u_entries SET isFavorite=:favorite WHERE generation=:generation AND channelId=:id")
    suspend fun favorite(generation: String, id: String, favorite: Boolean)

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND isFavorite=1 AND category NOT IN (:blockedCategories) ORDER BY position")
    fun favorites(generation: String, blockedCategories: List<String> = emptyList()): Flow<List<M3UEntryEntity>>

    @Query("UPDATE m3u_entries SET isFavorite=1 WHERE generation=:newGeneration AND channelId IN (SELECT channelId FROM m3u_entries WHERE generation=:oldGeneration AND isFavorite=1)")
    suspend fun copyFavorites(oldGeneration: String, newGeneration: String)

    @Query("UPDATE m3u_entries SET isFavorite=1 WHERE generation=:generation AND channelId IN (SELECT id FROM channels WHERE isFavorite=1)")
    suspend fun copyLegacyFavorites(generation: String)

    @Query("DELETE FROM m3u_entries WHERE generation=:generation")
    suspend fun deleteEntries(generation: String)

    @Query("DELETE FROM m3u_entries WHERE generation NOT IN (SELECT generation FROM m3u_catalogs)")
    suspend fun deleteUnpublishedEntries()

    @Query("DELETE FROM m3u_series WHERE generation=:generation")
    suspend fun deleteSeries(generation: String)

    @Query("DELETE FROM m3u_series WHERE generation NOT IN (SELECT generation FROM m3u_catalogs)")
    suspend fun deleteUnpublishedSeries()

    @Transaction
    suspend fun deleteGeneration(generation: String) { deleteSeries(generation); deleteEntries(generation) }

    @Transaction
    suspend fun deleteUnpublished() { deleteUnpublishedSeries(); deleteUnpublishedEntries() }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSeries(series: List<M3USeriesEntity>)

    @Query("UPDATE m3u_series SET numSeasons=(SELECT COUNT(DISTINCT season) FROM m3u_entries e WHERE e.generation=m3u_series.generation AND e.seriesKey=m3u_series.seriesKey) WHERE generation=:generation")
    suspend fun updateSeasonCounts(generation: String)

    @Query("SELECT category, COUNT(*) AS entryCount FROM m3u_entries WHERE generation=:generation AND contentKind='MOVIE' AND category NOT IN (:blockedCategories) GROUP BY category ORDER BY MIN(position)")
    suspend fun movieCategories(generation: String, blockedCategories: List<String> = emptyList()): List<M3UCategoryCount>

    @Query("SELECT category, COUNT(*) AS entryCount FROM m3u_series WHERE generation=:generation AND category NOT IN (:blockedCategories) GROUP BY category ORDER BY MIN(seriesId)")
    suspend fun seriesCategories(generation: String, blockedCategories: List<String> = emptyList()): List<M3UCategoryCount>

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='MOVIE' AND (:category IS NULL OR category=:category) AND category NOT IN (:blockedCategories) ORDER BY position LIMIT :limit OFFSET :offset")
    suspend fun movies(generation: String, category: String?, offset: Int, limit: Int, blockedCategories: List<String> = emptyList()): List<M3UEntryEntity>

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='MOVIE' AND mediaId=:id AND category NOT IN (:blockedCategories) LIMIT 1")
    suspend fun movie(generation: String, id: String, blockedCategories: List<String> = emptyList()): M3UEntryEntity?

    @Query("SELECT * FROM m3u_series WHERE generation=:generation AND (:category IS NULL OR category=:category) AND category NOT IN (:blockedCategories) ORDER BY seriesId LIMIT :limit OFFSET :offset")
    suspend fun series(generation: String, category: String?, offset: Int, limit: Int, blockedCategories: List<String> = emptyList()): List<M3USeriesEntity>

    @Query("SELECT e.* FROM m3u_entries e JOIN m3u_series s ON e.generation=s.generation AND e.seriesKey=s.seriesKey WHERE s.generation=:generation AND ((:seriesKey IS NULL AND s.seriesId=:seriesId) OR s.seriesKey=:seriesKey) AND s.category NOT IN (:blockedCategories) ORDER BY e.season, e.episode, e.position")
    suspend fun episodes(generation: String, seriesId: Int, seriesKey: String? = null, blockedCategories: List<String> = emptyList()): List<M3UEntryEntity>

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='MOVIE' AND name LIKE :pattern ESCAPE '\\' AND category NOT IN (:blockedCategories) ORDER BY position LIMIT :limit")
    suspend fun searchMovies(generation: String, pattern: String, limit: Int = 200, blockedCategories: List<String> = emptyList()): List<M3UEntryEntity>

    @Query("SELECT * FROM m3u_series WHERE generation=:generation AND name LIKE :pattern ESCAPE '\\' AND category NOT IN (:blockedCategories) ORDER BY seriesId LIMIT :limit")
    suspend fun searchSeries(generation: String, pattern: String, limit: Int = 200, blockedCategories: List<String> = emptyList()): List<M3USeriesEntity>

    @Query("SELECT * FROM m3u_entries WHERE generation=:generation AND contentKind='LIVE' AND name LIKE :pattern ESCAPE '\\' AND category NOT IN (:blockedCategories) ORDER BY position LIMIT :limit")
    suspend fun searchChannels(generation: String, pattern: String, limit: Int = 200, blockedCategories: List<String> = emptyList()): List<M3UEntryEntity>

    @Query("SELECT DISTINCT category FROM m3u_entries WHERE generation=:generation")
    suspend fun allCategories(generation: String): List<String>

    @Query("DELETE FROM m3u_catalogs WHERE playlistId=:playlistId")
    suspend fun deleteCatalog(playlistId: String)
}
