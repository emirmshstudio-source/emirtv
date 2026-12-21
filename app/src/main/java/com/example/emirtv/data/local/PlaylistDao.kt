package com.example.emirtv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Query("SELECT * FROM playlists ORDER BY name ASC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE isActive = 1 LIMIT 1")
    fun getActivePlaylist(): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    suspend fun getPlaylistById(id: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity)

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: String): Int

    @Query("UPDATE playlists SET isActive = 0")
    suspend fun clearActiveFlags()

    @Query("UPDATE playlists SET isActive = 1 WHERE id = :id")
    suspend fun setPlaylistActiveFlag(id: String)

    @Query("UPDATE playlists SET lastUpdated = :timestamp WHERE id = :id")
    suspend fun updateLastUpdated(id: String, timestamp: Long)

    @Transaction
    suspend fun setActivePlaylist(id: String) {
        clearActiveFlags()
        setPlaylistActiveFlag(id)
    }

    @Query("SELECT COUNT(*) FROM playlists")
    suspend fun getPlaylistCount(): Int
}
