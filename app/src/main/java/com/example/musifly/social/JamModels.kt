package com.example.musifly.social

import com.example.musifly.data.JamParticipantEntity
import com.example.musifly.data.JamQueueItemEntity
import com.example.musifly.data.JamSessionEntity

enum class JamRole { HOST, GUEST }

enum class JamConnectionState { DISCONNECTED, CONNECTING, HOSTING, CONNECTED, RECONNECTING, ERROR }

data class JamPlaybackState(
    val currentEntryId: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
    val hostId: String? = null
) {
    /** Expected playback position right now when following a host. */
    fun expectedPositionMs(now: Long = System.currentTimeMillis()): Long {
        if (!isPlaying) return positionMs
        return positionMs + (now - updatedAtEpochMs).coerceAtLeast(0L)
    }
}

data class JamSnapshot(
    val session: JamSessionEntity,
    val participants: List<JamParticipantEntity>,
    val queue: List<JamQueueItemEntity>,
    val playback: JamPlaybackState = JamPlaybackState(),
    val revision: Long = 1L
)

data class JamUiState(
    val role: JamRole? = null,
    val snapshot: JamSnapshot? = null,
    val connection: JamConnectionState = JamConnectionState.DISCONNECTED,
    val message: String = ""
)

data class DiscoveredJam(
    val serviceName: String,
    val host: String,
    val port: Int,
    val joinCode: String,
    val hostName: String,
    val title: String
)

data class JamTrackSeed(
    val trackId: String,
    val title: String,
    val artist: String,
    val streamUrl: String
)

/** Wire protocol message exchanged between the jam host and guests. */
data class JamWireMessage(
    val type: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val jamId: String? = null,
    val joinCode: String? = null,
    val payload: String? = null,
    val sentAtEpochMs: Long = System.currentTimeMillis()
) {
    companion object {
        const val TYPE_JOIN_REQUEST = "JOIN_REQUEST"
        const val TYPE_SNAPSHOT = "SNAPSHOT"
        const val TYPE_COMMAND = "COMMAND"
        const val TYPE_LEAVE = "LEAVE"
        const val TYPE_SESSION_ENDED = "SESSION_ENDED"
    }
}

data class JamCommand(
    val action: String = "",
    val entryId: String? = null,
    val trackId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val streamUrl: String? = null,
    val toIndex: Int? = null,
    val positionMs: Long? = null
) {
    companion object {
        const val ACTION_ADD_TRACK = "ADD_TRACK"
        const val ACTION_REMOVE_TRACK = "REMOVE_TRACK"
        const val ACTION_MOVE_TRACK = "MOVE_TRACK"
        const val ACTION_PLAY_PAUSE = "PLAY_PAUSE"
        const val ACTION_SEEK = "SEEK"
        const val ACTION_LEAVE = "LEAVE"
    }
}
