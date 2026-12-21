package com.example.emirtv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelDao {

    @Query("SELECT * FROM channels")
    fun getAllChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT DISTINCT category FROM channels")
    fun getCategories(): Flow<List<String>>

    @Query("SELECT * FROM channels WHERE isFavorite = 1")
    fun getFavoriteChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT id FROM channels WHERE isFavorite = 1")
    suspend fun getFavoriteChannelIds(): List<String>

    @Query("UPDATE channels SET isFavorite = :isFavorite WHERE id = :channelId")
    suspend fun updateFavorite(channelId: String, isFavorite: Boolean): Int

    @Query("SELECT * FROM channels WHERE name LIKE :pattern ESCAPE '\\' LIMIT :limit")
    suspend fun searchChannels(pattern: String, limit: Int = 200): List<ChannelEntity>

    @Query("SELECT COUNT(*) FROM channels")
    suspend fun getChannelCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels")
    suspend fun clearAllChannels(): Int

    @Transaction
    suspend fun replaceChannels(channels: List<ChannelEntity>) {
        clearAllChannels()
        insertChannels(channels)
    }
}
