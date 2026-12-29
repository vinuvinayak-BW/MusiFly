package com.example.musifly.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo

@Entity(tableName = "offline_tracks", indices = [Index(value = ["trackId"], unique = true)])
data class OfflineTrackEntity(
    @PrimaryKey val fileName: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val remoteUrl: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val playCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val lastPlayedAtMs: Long = 0
)
