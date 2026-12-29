package com.example.musifly.data

import androidx.room.Entity

@Entity(
    tableName = "saved_spotify_tracks",
    primaryKeys = ["playlistId", "trackId"]
)
data class SavedTrackEntity(
    val playlistId: String,
    val playlistName: String,
    val trackId: String,
    val trackName: String,
    val artistNames: String,
    val expiresAtEpochMs: Long
)
