package com.example.musifly.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlist_playback_settings")
data class PlaylistPlaybackSettings(
    @PrimaryKey val playlistId: String,
    val crossfadeSeconds: Int? = null,
    val equalizerPreset: String? = null
)

@Dao
interface PlaylistPlaybackSettingsDao {
    @Query("SELECT * FROM playlist_playback_settings WHERE playlistId = :playlistId")
    fun observe(playlistId: String): Flow<PlaylistPlaybackSettings?>

    @Upsert
    suspend fun upsert(settings: PlaylistPlaybackSettings)
}
