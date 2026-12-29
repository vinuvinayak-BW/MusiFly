package com.example.musifly.devices

import org.json.JSONObject

data class WearPlaybackState(
    val connected: Boolean = false,
    val trackId: String = "",
    val title: String = "Musifly",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val privateSession: Boolean = false
)

data class WearCommand(
    val action: String,
    val positionMs: Long? = null
)

object WearProtocol {
    const val PATH_STATE = "/musifly/state"
    const val PATH_REQUEST_STATE = "/musifly/request_state"
    const val PATH_COMMAND = "/musifly/command"

    const val ACTION_PLAY_PAUSE = "play_pause"
    const val ACTION_PLAY = "play"
    const val ACTION_PAUSE = "pause"
    const val ACTION_NEXT = "next"
    const val ACTION_PREVIOUS = "previous"
    const val ACTION_TOGGLE_SHUFFLE = "toggle_shuffle"
    const val ACTION_TOGGLE_PRIVATE = "toggle_private"
    const val ACTION_SEEK_FORWARD = "seek_forward"
    const val ACTION_SEEK_BACKWARD = "seek_backward"
    const val ACTION_SEEK_TO = "seek_to"

    fun encodeState(state: WearPlaybackState): String = JSONObject().apply {
        put("connected", state.connected)
        put("trackId", state.trackId)
        put("title", state.title)
        put("artist", state.artist)
        put("isPlaying", state.isPlaying)
        put("positionMs", state.positionMs)
        put("durationMs", state.durationMs)
        put("shuffle", state.shuffle)
        put("privateSession", state.privateSession)
        put("sentAtEpochMs", System.currentTimeMillis())
    }.toString()

    fun parseCommand(payload: String): WearCommand? {
        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return null
        val action = json.optString("action").takeIf { it.isNotBlank() } ?: return null
        val position = if (json.has("positionMs")) json.optLong("positionMs") else null
        return WearCommand(action, position)
    }
}
