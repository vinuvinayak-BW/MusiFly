package com.example.musifly.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo

/** Per-playlist visibility. Private is the safe default. */
enum class PlaylistVisibility(val label: String, val description: String) {
    PUBLIC("Public", "Anyone can discover and play this playlist"),
    UNLISTED("Unlisted", "Only people with the link can access this playlist"),
    PRIVATE("Private", "Only you and invited collaborators can access this playlist");

    companion object {
        fun from(value: String?): PlaylistVisibility =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: PRIVATE
    }
}

enum class CollaboratorRole(val label: String) {
    OWNER("Owner"),
    EDITOR("Editor"),
    VIEWER("Viewer");

    companion object {
        fun from(value: String?): CollaboratorRole =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: VIEWER
    }
}

enum class CollaboratorStatus {
    ACTIVE,
    PENDING,
    DECLINED;

    companion object {
        fun from(value: String?): CollaboratorStatus =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: PENDING
    }
}

/** A collaborative playlist that can be co-edited by owners/editors. */
@Entity(tableName = "user_playlists")
data class UserPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val ownerId: String,
    val ownerName: String,
    val visibility: String = PlaylistVisibility.PRIVATE.name,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val version: Long = 1L
) {
    val visibilityValue: PlaylistVisibility get() = PlaylistVisibility.from(visibility)
}

@Entity(
    tableName = "playlist_collaborators",
    primaryKeys = ["playlistId", "userId"],
    indices = [Index(value = ["userId"])]
)
data class PlaylistCollaboratorEntity(
    val playlistId: String,
    val userId: String,
    val displayName: String,
    val role: String = CollaboratorRole.EDITOR.name,
    val status: String = CollaboratorStatus.ACTIVE.name,
    val invitedBy: String? = null,
    val joinedAtEpochMs: Long = System.currentTimeMillis()
) {
    val roleValue: CollaboratorRole get() = CollaboratorRole.from(role)
    val statusValue: CollaboratorStatus get() = CollaboratorStatus.from(status)
}

@Entity(
    tableName = "playlist_tracks",
    indices = [Index(value = ["playlistId"]), Index(value = ["trackId"])]
)
data class PlaylistTrackEntity(
    @PrimaryKey val entryId: String,
    val playlistId: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val streamUrl: String = "",
    val position: Int = 0,
    val addedByUserId: String,
    val addedByName: String,
    val addedAtEpochMs: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''") val artworkUrl: String = ""
)

/** Social / activity log shown in the activity feed (already filtered by privacy settings when written). */
@Entity(
    tableName = "social_activity",
    indices = [Index(value = ["createdAtEpochMs"]), Index(value = ["actorId"])]
)
data class SocialActivityEntity(
    @PrimaryKey val id: String,
    val actorId: String,
    val actorName: String,
    val type: String,
    val summary: String,
    val playlistId: String? = null,
    val jamId: String? = null,
    val trackId: String? = null,
    val audience: String = ActivityAudience.ONLY_ME.name,
    val shared: Boolean = false,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

enum class ActivityType(val label: String) {
    NOW_PLAYING("Now playing"),
    TRACK_ADDED("Track added"),
    PLAYLIST_CREATED("Playlist created"),
    PLAYLIST_EDITED("Playlist edited"),
    VISIBILITY_CHANGED("Visibility changed"),
    JAM_STARTED("Jam started"),
    JAM_JOINED("Jam joined"),
    JAM_ENDED("Jam ended")
}

enum class ActivityAudience(val label: String) {
    ONLY_ME("Only me"),
    FRIENDS("Friends"),
    PUBLIC("Public")
}

@Entity(
    tableName = "jam_sessions",
    indices = [Index(value = ["joinCode"]), Index(value = ["hostId"])]
)
data class JamSessionEntity(
    @PrimaryKey val id: String,
    val joinCode: String,
    val title: String,
    val hostId: String,
    val hostName: String,
    val playlistId: String? = null,
    val visibility: String = PlaylistVisibility.UNLISTED.name,
    val isActive: Boolean = true,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val endedAtEpochMs: Long? = null
)

@Entity(tableName = "jam_participants", primaryKeys = ["jamId", "userId"])
data class JamParticipantEntity(
    val jamId: String,
    val userId: String,
    val displayName: String,
    val role: String = "GUEST",
    val isConnected: Boolean = true,
    val joinedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "jam_queue_items",
    indices = [Index(value = ["jamId"])]
)
data class JamQueueItemEntity(
    @PrimaryKey val entryId: String,
    val jamId: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val streamUrl: String = "",
    val position: Int = 0,
    val addedByUserId: String,
    val addedByName: String,
    val addedAtEpochMs: Long = System.currentTimeMillis()
)
