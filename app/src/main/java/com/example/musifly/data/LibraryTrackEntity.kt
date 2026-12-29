package com.example.musifly.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "library_tracks")
data class LibraryTrackEntity(
    @PrimaryKey val trackId: String,
    val trackName: String,
    val artistNames: String,
    val releaseYear: Int? = null,
    val bpm: Double? = null,
    val lastPlayedEpochMs: Long = 0L,
    val isLiked: Boolean = false,
    val playlistIdsJson: String = "[]",
    val playlistNamesJson: String = "[]",
    val importedAtEpochMs: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "LOCAL") val sourcePlatform: String = "LOCAL",
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
    @ColumnInfo(defaultValue = "''") val sourceUrl: String = "",
    @ColumnInfo(defaultValue = "''") val cachedStreamUrl: String = "",
    @ColumnInfo(defaultValue = "0") val cachedStreamExpiryMs: Long = 0L,
    @ColumnInfo(defaultValue = "''") val cachedStreamProvider: String = "",
    @ColumnInfo(defaultValue = "''") val cachedStreamSourcePageUrl: String = "",
    @ColumnInfo(defaultValue = "0") val cachedStreamBitrate: Int = 0,
    @ColumnInfo(defaultValue = "''") val cachedStreamQuality: String = "",
    @ColumnInfo(defaultValue = "''") val artworkUrl: String = ""
)
