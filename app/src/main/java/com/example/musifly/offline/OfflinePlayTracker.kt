package com.example.musifly.offline

import android.os.SystemClock
import androidx.media3.common.Player
import com.example.musifly.data.OfflineCacheDao
import com.example.musifly.data.OfflineTrackDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Counts real playing time, excluding pauses and buffering. */
class OfflinePlayTracker(
    private val dao: OfflineCacheDao,
    private val downloads: OfflineTrackDao,
    private val scope: CoroutineScope
) {
    private var key: String? = null
    private var lastTick = 0L
    private var playedMs = 0L
    private var counted = false
    private var nearEnd = false

    fun tick(player: Player) {
        val item = player.currentMediaItem
        val current = item?.let {
            if (it.mediaId.startsWith(OfflineCacheManager.KEY_PREFIX)) it.mediaId
            else "download:" + (it.mediaMetadata.extras?.getString("com.example.musifly.TRACK_ID")
                ?.takeIf(String::isNotBlank) ?: it.mediaId.removePrefix("offline:"))
        }
        if (current != key) {
            finish()
            key = current
        }
        val now = SystemClock.elapsedRealtime()
        if (current != null && player.isPlaying) {
            if (lastTick != 0L) playedMs += (now - lastTick).coerceIn(0L, 500L)
            lastTick = now
            val duration = player.duration
            nearEnd = duration > 0 && player.currentPosition >= duration - 500L
            if (playedMs >= 5_000L) count()
        } else {
            lastTick = 0L
        }
    }

    fun finish() {
        if (nearEnd && playedMs > 0) count()
        key = null
        lastTick = 0L
        playedMs = 0L
        counted = false
        nearEnd = false
    }

    private fun count() {
        val id = key ?: return
        if (counted) return
        counted = true
        scope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (id.startsWith("download:")) downloads.recordPlay(id.removePrefix("download:"), now)
            else dao.recordPlay(id, now)
        }
    }
}
