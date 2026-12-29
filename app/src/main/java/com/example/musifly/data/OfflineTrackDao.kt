package com.example.musifly.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflineTrackDao {
    @Query("SELECT * FROM offline_tracks ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<OfflineTrackEntity>>

    @Query("SELECT * FROM offline_tracks ORDER BY title COLLATE NOCASE")
    suspend fun getAll(): List<OfflineTrackEntity>

    @Query("SELECT * FROM offline_tracks WHERE trackId = :trackId LIMIT 1")
    suspend fun get(trackId: String): OfflineTrackEntity?

    @Upsert
    suspend fun upsert(track: OfflineTrackEntity)

    @Query("UPDATE offline_tracks SET playCount = playCount + 1, lastPlayedAtMs = :now WHERE trackId = :id OR fileName = :id")
    suspend fun recordPlay(id: String, now: Long)

    @Query("DELETE FROM offline_tracks WHERE fileName = :fileName")
    suspend fun delete(fileName: String)

    @Query("DELETE FROM offline_tracks")
    suspend fun deleteAll()
}
