package com.example.musifly.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "offline_cached_tracks")
data class OfflineCachedTrackEntity(
    @PrimaryKey val cacheKey: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val sourceUri: String,
    val contentLength: Long,
    val durationMs: Long,
    val playCount: Int = 0,
    val lastPlayedAtMs: Long = 0
)

@Dao
interface OfflineCacheDao {
    @Query("SELECT * FROM offline_cached_tracks ORDER BY lastPlayedAtMs DESC")
    fun observeAll(): Flow<List<OfflineCachedTrackEntity>>

    @Query("SELECT * FROM offline_cached_tracks ORDER BY lastPlayedAtMs DESC")
    suspend fun getAll(): List<OfflineCachedTrackEntity>

    @Query("SELECT * FROM offline_cached_tracks WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): OfflineCachedTrackEntity?

    @Upsert
    suspend fun upsert(track: OfflineCachedTrackEntity)

    @Query("UPDATE offline_cached_tracks SET playCount = playCount + 1, lastPlayedAtMs = :now WHERE cacheKey = :key")
    suspend fun recordPlay(key: String, now: Long)

    @Query("DELETE FROM offline_cached_tracks")
    suspend fun clear()
}
