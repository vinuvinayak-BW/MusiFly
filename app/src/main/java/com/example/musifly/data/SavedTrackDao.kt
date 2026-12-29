package com.example.musifly.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class SavedTrackDao {
    @Query("SELECT * FROM saved_spotify_tracks WHERE expiresAtEpochMs > :now ORDER BY playlistName, trackName")
    abstract fun observeUnexpired(now: Long): Flow<List<SavedTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(tracks: List<SavedTrackEntity>)

    @Query("DELETE FROM saved_spotify_tracks")
    abstract suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM saved_spotify_tracks")
    abstract suspend fun count(): Int

    @Transaction
    open suspend fun replaceAll(tracks: List<SavedTrackEntity>) {
        deleteAll()
        if (tracks.isNotEmpty()) insertAll(tracks)
    }

    @Query("DELETE FROM saved_spotify_tracks WHERE expiresAtEpochMs <= :now")
    abstract suspend fun deleteExpired(now: Long)
}
