package com.example.musifly.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "smart_playlists")
data class SmartPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val rulesJson: String,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val visibility: String = PlaylistVisibility.PRIVATE.name
) {
    val visibilityValue: PlaylistVisibility get() = PlaylistVisibility.from(visibility)
}
