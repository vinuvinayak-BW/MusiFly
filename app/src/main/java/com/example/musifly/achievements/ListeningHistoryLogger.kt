package com.example.musifly.achievements

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.example.musifly.data.ListeningHistoryDao
import com.example.musifly.data.ListeningHistoryEntity
import com.example.musifly.playback.PlaybackKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Silently logs played tracks into `listening_history` from the playback service.
 *
 * A history row is inserted when a track starts playing (so First Spin and Night Owl unlock
 * immediately) and its `listenedMs` is updated whenever playback pauses, the track changes
 * or the service shuts down. All database writes happen sequentially on an IO coroutine.
 */
@OptIn(UnstableApi::class)
class ListeningHistoryLogger(private val dao: ListeningHistoryDao) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val events = Channel<Event>(Channel.UNLIMITED)

    private sealed interface Event {
        data class Start(val session: Session, val timestampMs: Long) : Event
        data class Update(val session: Session, val listenedMs: Long) : Event
    }

    private data class Snapshot(
        val trackId: String,
        val title: String,
        val artist: String,
        val albumArtUrl: String,
        val playlistId: String,
        val playlistName: String
    ) {
        val key: String get() = "$trackId|$title|${playlistId}"
    }

    private class Session(val snapshot: Snapshot, val startedAtMs: Long) {
        var dbId: Long? = null
        var accumulatedMs: Long = 0L
        var resumeAtMs: Long = 0L
        var playing: Boolean = false
    }

    private var session: Session? = null

    init {
        scope.launch {
            for (event in events) {
                runCatching {
                    when (event) {
                        is Event.Start -> {
                            val id = dao.insert(
                                event.session.snapshot.toEntity(
                                    listenedMs = 0L,
                                    timestampMs = event.timestampMs
                                )
                            )
                            event.session.dbId = id
                        }

                        is Event.Update -> {
                            val id = event.session.dbId
                            if (id == null) {
                                event.session.dbId = dao.insert(
                                    event.session.snapshot.toEntity(
                                        listenedMs = event.listenedMs,
                                        timestampMs = event.session.startedAtMs
                                    )
                                )
                            } else {
                                dao.updateListenedMs(id, event.listenedMs)
                            }
                        }
                    }
                }.onFailure { error ->
                    // Logging must never interrupt playback; surface only in the diagnostics log.
                    runCatching { com.example.musifly.AppExceptionMonitor.record(error, "listeningHistoryLogger") }
                }
            }
        }
    }

    fun onTrackChanged(item: MediaItem?, isPlaying: Boolean) {
        val now = System.currentTimeMillis()
        session?.let { previous ->
            finish(previous, now)
            session = null
        }
        if (isPlaying) onPlayingStarted(item)
    }

    fun onPlayingStarted(item: MediaItem?) {
        val now = System.currentTimeMillis()
        val snapshot = snapshot(item) ?: return
        val active = session
        if (active == null || active.snapshot.key != snapshot.key) {
            if (active != null) {
                finish(active, now)
                session = null
            }
            val fresh = Session(snapshot, now)
            fresh.playing = true
            fresh.resumeAtMs = now
            session = fresh
            events.trySend(Event.Start(fresh, now))
            return
        }
        if (!active.playing) {
            active.playing = true
            active.resumeAtMs = now
        }
    }

    fun onPlayingPaused() {
        val active = session ?: return
        if (!active.playing) return
        val now = System.currentTimeMillis()
        active.accumulatedMs += (now - active.resumeAtMs).coerceAtLeast(0L)
        active.playing = false
        events.trySend(Event.Update(active, active.accumulatedMs))
    }

    /** Flushes the current session; call before the playback service is destroyed. */
    fun flush() {
        val active = session ?: return
        finish(active, System.currentTimeMillis())
        session = null
    }

    private fun finish(active: Session, now: Long) {
        if (active.playing) {
            active.accumulatedMs += (now - active.resumeAtMs).coerceAtLeast(0L)
            active.playing = false
        }
        events.trySend(Event.Update(active, active.accumulatedMs.coerceAtLeast(0L)))
    }

    private fun snapshot(item: MediaItem?): Snapshot? {
        if (item == null) return null
        val metadata = item.mediaMetadata
        val title = metadata.title?.toString().orEmpty().trim()
        if (title.isBlank()) return null
        val extras = metadata.extras
        val trackId = extras?.getString(PlaybackKeys.EXTRA_TRACK_ID)?.takeIf { it.isNotBlank() }
            ?: item.mediaId.takeIf { it.isNotBlank() }
            ?: title
        return Snapshot(
            trackId = trackId,
            title = title,
            artist = metadata.artist?.toString().orEmpty().trim(),
            albumArtUrl = metadata.artworkUri?.toString().orEmpty(),
            playlistId = extras?.getString(PlaybackKeys.EXTRA_PLAYLIST_ID).orEmpty(),
            playlistName = extras?.getString(PlaybackKeys.EXTRA_PLAYLIST_NAME).orEmpty()
        )
    }

    private fun Snapshot.toEntity(listenedMs: Long, timestampMs: Long) = ListeningHistoryEntity(
        trackId = trackId,
        trackTitle = title,
        artistName = artist,
        albumArtUrl = albumArtUrl,
        playlistId = playlistId,
        playlistName = playlistName,
        listenedMs = listenedMs,
        timestampMs = timestampMs
    )
}
