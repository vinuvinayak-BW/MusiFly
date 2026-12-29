package com.example.musifly.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SmartPlaylistDao {
    @Query("SELECT * FROM smart_playlists ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<SmartPlaylistEntity>>

    @Query("SELECT * FROM smart_playlists WHERE visibility = 'PUBLIC' ORDER BY name COLLATE NOCASE")
    fun observePublic(): Flow<List<SmartPlaylistEntity>>

    @Query("SELECT * FROM smart_playlists WHERE id = :id")
    suspend fun get(id: String): SmartPlaylistEntity?

    @Query("SELECT * FROM smart_playlists ORDER BY name COLLATE NOCASE")
    suspend fun getAll(): List<SmartPlaylistEntity>

    @Upsert
    suspend fun upsert(playlist: SmartPlaylistEntity)

    @Query("UPDATE smart_playlists SET visibility = :visibility, updatedAtEpochMs = :updatedAt WHERE id = :id")
    suspend fun setVisibility(id: String, visibility: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM smart_playlists WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM smart_playlists WHERE id = :ruleId")
    suspend fun deleteRuleById(ruleId: String)
}
