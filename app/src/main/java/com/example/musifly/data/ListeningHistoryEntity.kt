package com.example.musifly.data

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One completed/played listening session, logged silently by the playback service.
 * Powers listening achievements and the monthly / yearly recaps on the Profile screen.
 */
@Keep
@Entity(
    tableName = "listening_history",
    indices = [Index(value = ["timestampMs"]), Index(value = ["trackId"])]
)
data class ListeningHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: String,
    val trackTitle: String,
    val artistName: String,
    val albumArtUrl: String = "",
    val playlistId: String = "",
    val playlistName: String = "",
    val listenedMs: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis()
)
