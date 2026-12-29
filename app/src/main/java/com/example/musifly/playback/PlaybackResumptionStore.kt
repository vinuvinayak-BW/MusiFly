package com.example.musifly.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.google.gson.Gson
import com.example.musifly.offline.OfflineCacheManager

data class SavedPlaybackItem(
    val mediaId: String = "",
    val uri: String? = null,
    val title: String = "",
    val artist: String = ""
)

data class SavedPlaybackState(
    val items: List<SavedPlaybackItem> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0L,
    val savedAtEpochMs: Long = 0L
)

/**
 * Persists the last playable queue so Android Auto, Bluetooth, Wear OS and the system
 * media button can resume playback after the playback service was stopped.
 */
class PlaybackResumptionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun save(state: SavedPlaybackState) {
        runCatching {
            prefs.edit().putString(KEY_STATE, gson.toJson(state)).apply()
        }
    }

    fun load(): SavedPlaybackState? {
        val raw = prefs.getString(KEY_STATE, null) ?: return null
        val state = runCatching { gson.fromJson(raw, SavedPlaybackState::class.java) }.getOrNull() ?: return null
        if (state.items.isEmpty()) return null
        return state.copy(
            index = state.index.coerceIn(0, state.items.lastIndex),
            positionMs = state.positionMs.coerceAtLeast(0L)
        )
    }

    fun toMediaItems(state: SavedPlaybackState): List<MediaItem> = state.items.mapNotNull { saved ->
        val metadata = MediaMetadata.Builder()
            .setTitle(saved.title.ifBlank { "Track" })
            .setArtist(saved.artist)
            .setIsPlayable(saved.uri != null)
            .build()
        MediaItem.Builder()
            .setMediaId(saved.mediaId)
            .apply {
                if (saved.mediaId.startsWith(OfflineCacheManager.KEY_PREFIX)) setCustomCacheKey(saved.mediaId)
            }
            .setMediaMetadata(metadata)
            .apply { saved.uri?.let { setUri(it) } }
            .build()
    }

    companion object {
        private const val PREFS = "musifly_playback_resumption"
        private const val KEY_STATE = "last_queue_json"
    }
}
