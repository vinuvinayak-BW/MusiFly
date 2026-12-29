package com.example.musifly.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ListeningHistoryDao {
    @Query("SELECT * FROM listening_history ORDER BY timestampMs DESC, id DESC")
    fun observeAll(): Flow<List<ListeningHistoryEntity>>

    @Query("SELECT * FROM listening_history ORDER BY timestampMs DESC, id DESC")
    suspend fun getAll(): List<ListeningHistoryEntity>

    @Insert
    suspend fun insert(entry: ListeningHistoryEntity): Long

    @Query("UPDATE listening_history SET listenedMs = :listenedMs WHERE id = :id")
    suspend fun updateListenedMs(id: Long, listenedMs: Long)

    @Query("DELETE FROM listening_history")
    suspend fun deleteAll()
}
