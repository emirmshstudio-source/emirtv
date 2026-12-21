package com.example.emirtv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EpgDao {

    @Query("SELECT * FROM epg_programs WHERE channelId = :channelId AND :now >= startTime AND :now < endTime ORDER BY startTime DESC LIMIT 1")
    fun getCurrentProgram(channelId: String, now: Long): Flow<EpgProgramEntity?>

    @Query("SELECT * FROM epg_programs WHERE channelId = :channelId AND startTime >= :now ORDER BY startTime ASC LIMIT 1")
    fun getNextProgram(channelId: String, now: Long): Flow<EpgProgramEntity?>

    @Query("SELECT * FROM epg_programs WHERE channelId = :channelId ORDER BY startTime ASC")
    fun getProgramsForChannel(channelId: String): Flow<List<EpgProgramEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrograms(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE endTime < :cutoffTime")
    suspend fun deleteOldPrograms(cutoffTime: Long): Int

    @Query("DELETE FROM epg_programs WHERE channelId = :channelId")
    suspend fun clearProgramsForChannel(channelId: String): Int

    @Query("DELETE FROM epg_programs")
    suspend fun clearAllEpg(): Int
}
