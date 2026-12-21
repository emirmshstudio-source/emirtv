package com.example.emirtv.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "media_resume")
data class MediaResumeEntity(
    @PrimaryKey val contentKey: String,
    val entryJson: String,
    val updatedAt: Long,
)

@Dao
interface MediaResumeDao {
    @Query("SELECT * FROM media_resume ORDER BY updatedAt DESC, contentKey ASC")
    fun observeAll(): Flow<List<MediaResumeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: MediaResumeEntity)

    @Query("DELETE FROM media_resume WHERE contentKey = :contentKey")
    suspend fun remove(contentKey: String)

    @Query("DELETE FROM media_resume")
    suspend fun clearAll()
}
