package com.example.musifly.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.PlaylistTrackEntity
import com.example.musifly.streaming.ResolvedAudioTrack
import com.example.musifly.streaming.SearchResultTrack
import com.example.musifly.streaming.StreamResolverRepository
import com.example.musifly.AppExceptionMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Queue loading and skip semantics shared by the mini-player, the full Now Playing screen
 * and the Media3 session (Android Auto).
 *
 * Stream URLs are resolved lazily: queue items carry a [RESOLVE_SCHEME] URI that the playback
 * service resolves with NewPipeExtractor when each track is opened, so loading a playlist is
 * instant and Next/Previous always work even for tracks that were never pre-resolved.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object QueueManager {
    const val EXTRA_STREAM_CACHE_LOOKUP = "com.example.musifly.STREAM_CACHE_LOOKUP"
    const val EXTRA_RESOLVED_CACHE_KEY = "com.example.musifly.RESOLVED_CACHE_KEY"
    private data class LibraryQueue(
        val tracks: List<LibraryTrackEntity>,
        val index: Int,
        val quality: StreamQuality,
        val playlistId: String?,
        val playlistName: String?,
        val searchTracks: List<SearchResultTrack?>? = null
    )
    data class DirectQueueSnapshot(val tracks: List<LibraryTrackEntity>, val index: Int)
    private val mutableDirectQueue = MutableStateFlow<DirectQueueSnapshot?>(null)
    val directQueueState = mutableDirectQueue.asStateFlow()
    private val mutableSmartShuffle = MutableStateFlow(false)
    val smartShuffleEnabled = mutableSmartShuffle.asStateFlow()

    fun toggleSmartShuffle(player: ExoPlayer): Boolean {
        if (mutableSmartShuffle.value) {
            mutableSmartShuffle.value = false
            return true
        }
        if (!shuffleUpcomingOnly(player)) return false
        mutableSmartShuffle.value = true
        return true
    }
    private val playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var directJob: Job? = null
    private var handoffJob: Job? = null
    private var retryAction: (() -> Unit)? = null
    private var directQueue: LibraryQueue? = null
        set(value) {
            field = value
            mutableDirectQueue.value = value?.let { DirectQueueSnapshot(it.tracks, it.index) }
        }
    private var requestGeneration = 0L

    /** Call on the player's application thread (the main thread in Musifly). */
    fun cancelDirectPlayback() {
        cancelDirectRequestKeepingQueue()
        directQueue = null
        mutableSmartShuffle.value = false
        retryAction = null
    }

    fun retryLastPlayback(): Boolean {
        val action = retryAction ?: return false
        PlaybackDiagnostics.clear()
        action()
        return true
    }

    private fun cancelDirectRequestKeepingQueue() {
        requestGeneration++
        directJob?.cancel()
        directJob = null
        handoffJob?.cancel()
        handoffJob = null
        PlaybackDiagnostics.setPendingTrack(null)
        PlaybackDiagnostics.setBuffering(false)
    }

    fun playLibraryDirect(
        player: Player,
        tracks: List<LibraryTrackEntity>,
        index: Int,
        quality: StreamQuality,
        playlistId: String? = null,
        playlistName: String? = null,
        onError: (String) -> Unit = {}
    ) {
        if (index !in tracks.indices) return
        cancelDirectPlayback()
        val queue = LibraryQueue(tracks.toList(), index, quality, playlistId, playlistName)
        resolveAndStart(player, queue, index, null, onError)
    }

    private fun resolveAndStart(
        player: Player,
        queue: LibraryQueue,
        index: Int,
        expectedCurrentId: String?,
        onError: (String) -> Unit
    ) {
        val track = queue.tracks[index]
        retryAction = {
            StreamUrlCache.remove(StreamUrlCache.key(track.trackName, track.artistNames, queue.quality.name))
            val latest = directQueue?.takeIf { q -> q.tracks.any { it.trackId == track.trackId } } ?: queue
            val target = latest.tracks.indexOfFirst { it.trackId == track.trackId }
            if (target >= 0) resolveAndStart(player, latest, target, null, onError)
        }
        directJob?.cancel()
        val generation = ++requestGeneration
        PlaybackDiagnostics.setMiniPlayerDismissed(false)
        PlaybackDiagnostics.setPendingTrack(track)
        PlaybackDiagnostics.setBuffering(true)
        PlaybackDiagnostics.clear()
        directJob = playbackScope.launch {
            try {
                val resolved = withTimeoutOrNull(30_000L) { withContext(Dispatchers.IO) {
                    val key = StreamUrlCache.key(track.trackName, track.artistNames, queue.quality.name)
                    StreamUrlCache.get(key) ?: StreamResolverRepository().findHighestBitrate(
                        track.trackName, track.artistNames, queue.quality,
                        sourceUrl = track.sourceUrl,
                        preferNewPipe = track.sourcePlatform.equals("YOUTUBE_MUSIC", ignoreCase = true)
                    ).also { StreamUrlCache.put(key, it) }
                } } ?: throw IllegalStateException("Stream resolution timed out.")
                if (generation != requestGeneration) return@launch
                if (expectedCurrentId != null && player.currentMediaItem?.mediaId != expectedCurrentId) {
                    cancelDirectPlayback()
                    return@launch
                }
                val selected = if (queue.playlistId != null && queue.playlistName != null)
                    mediaItemInPlaylist(track, queue.playlistId, queue.playlistName) else mediaItem(track)
                val searchTrack = queue.searchTracks?.getOrNull(index)
                val tagged = if (searchTrack == null) selected else selected.buildUpon().setMediaMetadata(
                        selected.mediaMetadata.buildUpon().setExtras(Bundle(selected.mediaMetadata.extras ?: Bundle()).apply {
                            putBoolean(FROM_SEARCH, true)
                            putLong(SEARCH_DURATION, searchTrack.durationMs)
                        }).build()
                    ).build()
                val cacheKey = com.example.musifly.offline.OfflineCacheManager.streamCacheKey(
                    track.trackId, queue.quality.name, resolved.streamUrl
                )
                val extras = Bundle(tagged.mediaMetadata.extras ?: Bundle()).apply {
                    putString(EXTRA_STREAM_CACHE_LOOKUP, StreamUrlCache.key(track.trackName, track.artistNames, queue.quality.name))
                    putString(EXTRA_RESOLVED_CACHE_KEY, cacheKey)
                    putString("com.example.musifly.DIRECT_STREAM_URL", resolved.streamUrl)
                    putBoolean(NEEDS_RESOLUTION_KEY, false)
                }
                val resolvedItem = tagged.buildUpon()
                    .setUri(resolved.streamUrl)
                    .setCustomCacheKey(cacheKey)
                    // Media3 strips localConfiguration.uri across MediaController Binder IPC;
                    // RequestMetadata.mediaUri survives the trip to the playback service.
                    .setRequestMetadata(
                        MediaItem.RequestMetadata.Builder()
                            .setMediaUri(Uri.parse(resolved.streamUrl))
                            .build()
                    )
                    .setMediaMetadata(tagged.mediaMetadata.buildUpon()
                        .setExtras(extras)
                        .setArtworkUri(selected.mediaMetadata.artworkUri ?: resolved.artworkUrl?.let(Uri::parse))
                        .build())
                    .build()
                // Keep the logical queue locally. Only the playable item crosses the session boundary.
                PlaybackDiagnostics.markPendingSubmitted(track.trackId)
                player.setMediaItem(resolvedItem)
                directQueue = queue.copy(index = index)
                player.prepare()
                player.play()
                handoffJob?.cancel()
                handoffJob = playbackScope.launch {
                    delay(45_000L)
                    if (generation == requestGeneration && PlaybackDiagnostics.pendingTrack.value?.trackId == track.trackId) {
                        PlaybackDiagnostics.setPendingTrack(null)
                        PlaybackDiagnostics.setBuffering(false)
                        PlaybackDiagnostics.publishPlaybackFailure()
                        onError(PlaybackDiagnostics.PLAYBACK_FAILURE_MESSAGE)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == requestGeneration) {
                    AppExceptionMonitor.record(error, "Library playback")
                    PlaybackDiagnostics.publishPlaybackFailure()
                    PlaybackDiagnostics.setPendingTrack(null)
                    PlaybackDiagnostics.setBuffering(false)
                    onError(PlaybackDiagnostics.PLAYBACK_FAILURE_MESSAGE)
                }
            } finally {
                if (generation == requestGeneration) {
                    directJob = null
                }
            }
        }
    }

    private fun directSkip(player: Player, target: Int): Boolean {
        val queue = directQueue ?: return false
        if (target !in queue.tracks.indices) return false
        resolveAndStart(player, queue, target, player.currentMediaItem?.mediaId) { }
        return true
    }

    /** A single-item Media3 timeline ends after each song. Advance the stored queue on completion. */
    fun advanceDirectQueue(player: Player): Boolean {
        val queue = directQueue ?: return false
        if (player.currentMediaItem?.mediaId != queue.tracks.getOrNull(queue.index)?.trackId) return false
        val next = when {
            queue.index < queue.tracks.lastIndex -> queue.index + 1
            player.repeatMode == Player.REPEAT_MODE_ALL -> 0
            else -> return false
        }
        return directSkip(player, next)
    }

    private fun reorderDirect(queue: LibraryQueue, order: List<Int>) {
        if (directJob != null) cancelDirectRequestKeepingQueue()
        directQueue = queue.copy(
            tracks = order.map { queue.tracks[it] },
            searchTracks = queue.searchTracks?.let { search -> order.map { search.getOrNull(it) } },
            index = order.indexOf(queue.index)
        )
    }

    private fun insertDirect(queue: LibraryQueue, index: Int, item: MediaItem): Boolean {
        val title = item.mediaMetadata.title?.toString()?.takeIf(String::isNotBlank) ?: return false
        val extras = item.mediaMetadata.extras
        val track = LibraryTrackEntity(
            trackId = extras?.getString(PlaybackKeys.EXTRA_TRACK_ID)?.takeIf(String::isNotBlank) ?: item.mediaId,
            trackName = title,
            artistNames = item.mediaMetadata.artist?.toString().orEmpty(),
            artworkUrl = item.mediaMetadata.artworkUri?.toString().orEmpty(),
            sourceUrl = extras?.getString("com.example.musifly.SOURCE_URL").orEmpty(),
            sourcePlatform = extras?.getString("com.example.musifly.SOURCE_PLATFORM").orEmpty()
        )
        if (directJob != null) cancelDirectRequestKeepingQueue()
        val tracks = queue.tracks.toMutableList().apply { add(index, track) }
        val search = queue.searchTracks?.toMutableList()?.apply { add(index, null) }
        directQueue = queue.copy(tracks = tracks, searchTracks = search)
        return true
    }
    private const val QUEUE_PRIORITY = "com.example.musifly.QUEUE_PRIORITY"
    const val RESOLVE_SCHEME = "musifly-resolve"
    const val FROM_SEARCH = "com.example.musifly.FROM_SEARCH"
    const val SEARCH_DURATION = "com.example.musifly.SEARCH_DURATION"

    private fun priorityItem(item: MediaItem): MediaItem = item.buildUpon()
        .setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(
            Bundle(item.mediaMetadata.extras ?: Bundle()).apply { putBoolean(QUEUE_PRIORITY, true) }
        ).build()).build()

    /** The actual upcoming playback order, excluding repeat wrapping. */
    fun upcomingIndices(player: Player): List<Int> {
        if (player.currentMediaItem == null) return emptyList()
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val seen = mutableSetOf(player.currentMediaItemIndex)
        val result = mutableListOf<Int>()
        var index = player.currentMediaItemIndex
        while (true) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == -1 || !seen.add(index)) break
            result.add(index)
        }
        return result
    }

    /**
     * Change only the traversal order. The current media source, index and position stay intact.
     * Keeping the original items also preserves lazy URIs and per-item metadata.
     */
    fun shuffleUpcomingOnly(player: ExoPlayer): Boolean {
        directQueue?.let { queue ->
            val upcoming = (queue.index + 1..queue.tracks.lastIndex).toList()
            if (upcoming.size < 2) return false
            reorderDirect(queue, (0..queue.index).toList() + upcoming.shuffled())
            return true
        }
        if (directJob != null || directQueue != null) cancelDirectPlayback()
        val current = player.currentMediaItemIndex
        if (player.currentMediaItem == null || current !in 0 until player.mediaItemCount) return false
        val upcoming = upcomingIndices(player)
        if (upcoming.isEmpty()) return false
        if (!player.shuffleModeEnabled) {
            // Move only the suffix. Never remove or replace the active MediaSource.
            upcomingMovePlan(current, player.mediaItemCount).forEach { (source, destination) ->
                player.moveMediaItem(source, destination)
            }
            return true
        }
        // Existing shuffle traversal may include indices before the current window.
        val order = upcomingShuffleOrder(player.mediaItemCount, current, upcoming)
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, kotlin.random.Random.nextLong()))
        return true
    }

    /** Materialize shuffled upcoming order before edits so Media3 honors the new order.
     * Shuffle is turned off after an explicit queue edit.
     */
    fun prepareQueueEdit(player: Player) {
        if (!player.shuffleModeEnabled) return
        val upcoming = upcomingIndices(player)
        val current = player.currentMediaItemIndex
        if (current < 0) return
        val order = (0 until player.mediaItemCount).toMutableList()
        val history = order.filter { it != current && it !in upcoming }
        val target = history + current + upcoming
        player.shuffleModeEnabled = false
        target.forEachIndexed { to, original ->
            val from = order.indexOf(original)
            if (from != to) {
                player.moveMediaItem(from, to)
                order.add(to, order.removeAt(from))
            }
        }
    }

    /** Insert ahead of the remaining playlist, leaving the current item untouched. */
    fun playNext(player: Player, item: MediaItem): Boolean {
        directQueue?.let { return insertDirect(it, it.index + 1, item) }
        if (directJob != null || directQueue != null) cancelDirectPlayback()
        if (player.currentMediaItem == null) {
            player.addMediaItem(priorityItem(item))
            player.prepare()
            player.play()
            return true
        }
        prepareQueueEdit(player)
        player.addMediaItem((player.currentMediaItemIndex + 1).coerceAtMost(player.mediaItemCount), priorityItem(item))
        return true
    }

    /** Append to the explicit queue, ahead of the remaining playlist. */
    fun addToQueue(player: Player, item: MediaItem): Boolean {
        directQueue?.let { return insertDirect(it, it.tracks.size, item) }
        if (directJob != null || directQueue != null) cancelDirectPlayback()
        if (player.currentMediaItem == null) {
            player.addMediaItem(priorityItem(item))
            return true
        }
        prepareQueueEdit(player)
        var index = player.currentMediaItemIndex + 1
        while (index < player.mediaItemCount &&
            player.getMediaItemAt(index).mediaMetadata.extras?.getBoolean(QUEUE_PRIORITY) == true) index++
        player.addMediaItem(index, priorityItem(item))
        return true
    }

    fun skipToQueueIndex(player: Player, index: Int) {
        if (directJob != null) cancelDirectPlayback()
        if (index !in 0 until player.mediaItemCount) return
        PlaybackDiagnostics.setMiniPlayerDismissed(false)
        player.seekTo(index, 0L)
        player.play()
    }

    fun clearUpcoming(player: Player) {
        directQueue?.let { queue ->
            reorderDirect(queue, (0..queue.index).toList())
            return
        }
        if (directJob != null || directQueue != null) cancelDirectPlayback()
        prepareQueueEdit(player)
        val start = (player.currentMediaItemIndex + 1).coerceAtLeast(0)
        if (start < player.mediaItemCount) player.removeMediaItems(start, player.mediaItemCount)
    }

    fun moveUpcoming(player: Player, from: Int, to: Int) {
        directQueue?.let { queue ->
            val start = queue.index + 1
            val size = queue.tracks.size - start
            if (from in 0 until size && to in 0 until size && from != to) {
                val order = queue.tracks.indices.toMutableList()
                order.add(start + to, order.removeAt(start + from))
                reorderDirect(queue, order)
            }
            return
        }
        if (directJob != null || directQueue != null) cancelDirectPlayback()
        val size = upcomingIndices(player).size
        if (from !in 0 until size || to !in 0 until size || from == to) return
        prepareQueueEdit(player)
        val start = player.currentMediaItemIndex + 1
        player.moveMediaItem(start + from, start + to)
    }

    fun removeUpcoming(player: Player, position: Int) {
        directQueue?.let { queue ->
            val index = queue.index + 1 + position
            if (position >= 0 && index in queue.tracks.indices) {
                reorderDirect(queue, queue.tracks.indices.filter { it != index })
            }
            return
        }
        if (directJob != null || directQueue != null) cancelDirectPlayback()
        val index = upcomingIndices(player).getOrNull(position) ?: return
        player.removeMediaItem(index)
    }

    fun jumpUpcoming(player: Player, position: Int) {
        directQueue?.let { queue ->
            if (position >= 0) directSkip(player, queue.index + 1 + position)
            return
        }
        val index = upcomingIndices(player).getOrNull(position) ?: return
        skipToQueueIndex(player, index)
    }

    fun loadSearchQueue(
        player: Player,
        tracks: List<SearchResultTrack>,
        startIndex: Int,
        quality: StreamQuality,
        onError: (String) -> Unit = {}
    ) {
        if (startIndex !in tracks.indices) return
        cancelDirectPlayback()
        val snapshot = tracks.toList()
        val queue = LibraryQueue(snapshot.map { it.libraryTrack() }, startIndex, quality, null, null, snapshot)
        resolveAndStart(player, queue, startIndex, null, onError)
    }

    /** Shared entry point for Search and Library playback. */
    private fun startQueue(player: Player, items: List<MediaItem>, startIndex: Int) {
        if (items.isEmpty()) return
        if (directJob != null || directQueue != null) cancelDirectPlayback()
        PlaybackDiagnostics.setMiniPlayerDismissed(false)
        player.stop()
        player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
        player.prepare()
        player.play()
    }

    /** Position threshold after which Previous restarts the current track instead of skipping. */
    const val RESTART_THRESHOLD_MS = 3_000L

    fun mediaItem(track: LibraryTrackEntity): MediaItem = buildLazyMediaItem(
        mediaId = track.trackId,
        trackId = track.trackId,
        title = track.trackName,
        artist = track.artistNames,
        sourceUrl = track.sourceUrl,
        sourcePlatform = track.sourcePlatform,
        playlistId = firstJsonListValue(track.playlistIdsJson),
        playlistName = firstJsonListValue(track.playlistNamesJson),
        artworkUrl = track.artworkUrl
    )

    /** Same as [mediaItem] but tags the track with the playlist currently being viewed. */
    fun mediaItemInPlaylist(track: LibraryTrackEntity, playlistId: String, playlistName: String): MediaItem =
        buildLazyMediaItem(
            mediaId = track.trackId,
            trackId = track.trackId,
            title = track.trackName,
            artist = track.artistNames,
            sourceUrl = track.sourceUrl,
            sourcePlatform = track.sourcePlatform,
            playlistId = playlistId,
            playlistName = playlistName,
            artworkUrl = track.artworkUrl
        )

    /** Media item for a collaborative/local playlist entry, resolving lazily when no URL is stored. */
    fun mediaItem(entry: PlaylistTrackEntity, playlistId: String, playlistName: String): MediaItem {
        val extras = Bundle().apply {
            putString(PlaybackKeys.EXTRA_TRACK_ID, entry.trackId.ifBlank { entry.entryId })
            putString(PlaybackKeys.EXTRA_PLAYLIST_ID, playlistId)
            putString(PlaybackKeys.EXTRA_PLAYLIST_NAME, playlistName)
            putBoolean(NEEDS_RESOLUTION_KEY, true)
        }
        val builder = MediaItem.Builder()
            .setMediaId(entry.entryId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(entry.title)
                    .setArtist(entry.artist)
                    .setArtworkUri(entry.artworkUrl.takeIf(String::isNotBlank)?.let(Uri::parse))
                    .setSubtitle("Added by ${entry.addedByName}")
                    .setIsPlayable(true)
                    .setExtras(extras)
                    .build()
            )
        if (entry.streamUrl.isNotBlank()) {
            builder.setUri(entry.streamUrl)
        } else {
            builder.setUri(
                Uri.Builder()
                    .scheme(RESOLVE_SCHEME)
                    .authority("track")
                    .appendQueryParameter("title", entry.title)
                    .appendQueryParameter("artist", entry.artist)
                    .appendQueryParameter("trackId", entry.trackId.ifBlank { entry.entryId })
                    .build()
            )
        }
        return builder.build()
    }

    private fun buildLazyMediaItem(
        mediaId: String,
        trackId: String,
        title: String,
        artist: String,
        sourceUrl: String,
        sourcePlatform: String,
        playlistId: String,
        playlistName: String,
        artworkUrl: String = ""
    ): MediaItem {
        val lazyUri = Uri.Builder()
            .scheme(RESOLVE_SCHEME)
            .authority("track")
            .appendQueryParameter("title", title)
            .appendQueryParameter("artist", artist)
            .appendQueryParameter("sourceUrl", sourceUrl)
            .appendQueryParameter("sourcePlatform", sourcePlatform)
            .appendQueryParameter("trackId", trackId)
            .build()
        val extras = Bundle().apply {
            putString(PlaybackKeys.EXTRA_TRACK_ID, trackId)
            putString(PlaybackKeys.EXTRA_PLAYLIST_ID, playlistId)
            putString(PlaybackKeys.EXTRA_PLAYLIST_NAME, playlistName)
            putString("com.example.musifly.SOURCE_URL", sourceUrl)
            putString("com.example.musifly.SOURCE_PLATFORM", sourcePlatform)
            // Keep the resolution flag used by the playback service's error recovery path.
            putBoolean(NEEDS_RESOLUTION_KEY, true)
        }
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(lazyUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setArtworkUri(artworkUrl.takeIf(String::isNotBlank)?.let(Uri::parse))
                    .setIsPlayable(true)
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    private const val NEEDS_RESOLUTION_KEY = "com.example.musifly.NEEDS_RESOLUTION"

    private fun firstJsonListValue(json: String): String {
        if (json.isBlank()) return ""
        return runCatching {
            com.google.gson.Gson().fromJson(json, Array<String>::class.java)
                ?.firstOrNull { it.isNotBlank() }
                .orEmpty()
        }.getOrDefault("")
    }

    /** Replaces the queue with the whole visible list, starting at [startIndex]. */
    fun loadQueue(
        player: Player,
        tracks: List<LibraryTrackEntity>,
        startIndex: Int,
        playlistId: String? = null,
        playlistName: String? = null
    ) {
        if (tracks.isEmpty()) return
        val index = startIndex.coerceIn(0, tracks.lastIndex)
        PlaybackDiagnostics.setMiniPlayerDismissed(false)
        PlaybackDiagnostics.setBuffering(true)
        val items = if (playlistId == null && playlistName == null) {
            tracks.map(::mediaItem)
        } else {
            tracks.map { track ->
                mediaItemInPlaylist(
                    track = track,
                    playlistId = playlistId ?: firstJsonListValue(track.playlistIdsJson),
                    playlistName = playlistName ?: firstJsonListValue(track.playlistNamesJson)
                )
            }
        }
        try {
            startQueue(player, items, index)
        } catch (error: Exception) {
            PlaybackDiagnostics.setBuffering(false)
            throw error
        }
    }

    /** Starts a library queue with its selected track already resolved to a playable URL. */
    fun loadQueueWithResolvedStart(
        player: Player,
        tracks: List<LibraryTrackEntity>,
        startIndex: Int,
        resolved: ResolvedAudioTrack,
        playlistId: String? = null,
        playlistName: String? = null
    ) {
        if (tracks.isEmpty()) return
        if (directJob != null || directQueue != null) cancelDirectPlayback()
        val index = startIndex.coerceIn(0, tracks.lastIndex)
        val items = tracks.map { track ->
            if (playlistId != null && playlistName != null) {
                mediaItemInPlaylist(track, playlistId, playlistName)
            } else mediaItem(track)
        }.toMutableList()
        val selected = items[index]
        items[index] = selected.buildUpon()
            .setUri(resolved.streamUrl)
            .setMediaMetadata(
                selected.mediaMetadata.buildUpon()
                    .setArtworkUri(selected.mediaMetadata.artworkUri
                        ?: resolved.artworkUrl?.takeIf(String::isNotBlank)?.let(Uri::parse))
                    .build()
            )
            .build()
        PlaybackDiagnostics.setMiniPlayerDismissed(false)
        player.stop()
        player.setMediaItems(items, index, 0L)
        player.volume = 1.0f
        player.playWhenReady = true
        player.prepare()
        player.play()
    }

    /** Plays a collaborative/local playlist queue, starting at [startIndex]. */
    fun loadPlaylistQueue(
        player: Player,
        entries: List<PlaylistTrackEntity>,
        playlistId: String,
        playlistName: String,
        startIndex: Int
    ) {
        if (entries.isEmpty()) return
        if (directJob != null || directQueue != null) cancelDirectPlayback()
        val index = startIndex.coerceIn(0, entries.lastIndex)
        val items = entries.map { entry -> mediaItem(entry, playlistId, playlistName) }
        PlaybackDiagnostics.setMiniPlayerDismissed(false)
        player.stop()
        player.setMediaItems(items, index, 0L)
        player.playWhenReady = true
        player.prepare()
        player.play()
    }

    /**
     * True while audio is audible or about to be: playing, or buffering with a pending play
     * request. The Play/Pause button should show Pause in both cases.
     */
    fun isPlaybackActive(player: Player): Boolean =
        player.isPlaying ||
            (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)

    /** Advances to the next track (wrapping when Repeat All is on) and starts playback. */
    fun skipToNext(player: Player) {
        PlaybackRepeatState.reset()
        if (directJob != null && directQueue == null) cancelDirectPlayback()
        directQueue?.let { queue ->
            val next = if (queue.index < queue.tracks.lastIndex) queue.index + 1
                else if (player.repeatMode == Player.REPEAT_MODE_ALL) 0 else return
            directSkip(player, next)
            return
        }
        if (player.mediaItemCount == 0) return
        val next = player.nextMediaItemIndex
        when {
            player.hasNextMediaItem() -> player.seekToNextMediaItem()
            player.repeatMode == Player.REPEAT_MODE_ALL -> player.seekTo(0, 0L)
            else -> return
        }
        PlaybackDiagnostics.setMiniPlayerDismissed(false)
        player.playWhenReady = true
        player.play()
    }

    /**
     * Past [RESTART_THRESHOLD_MS] this restarts the current track; otherwise it moves to the
     * previous track (wrapping to the last one when Repeat All is on) and starts playback.
     */
    fun skipToPrevious(player: Player) {
        PlaybackRepeatState.reset()
        if (directJob != null && directQueue == null) cancelDirectPlayback()
        directQueue?.let { queue ->
            if (player.currentPosition > RESTART_THRESHOLD_MS) {
                cancelDirectRequestKeepingQueue()
                player.seekTo(0L)
                player.play()
            } else {
                val previous = if (queue.index > 0) queue.index - 1
                    else if (player.repeatMode == Player.REPEAT_MODE_ALL) queue.tracks.lastIndex else 0
                directSkip(player, previous)
            }
            return
        }
        if (player.mediaItemCount == 0) return
        if (player.currentPosition > RESTART_THRESHOLD_MS) {
            if (directJob != null) cancelDirectPlayback()
            PlaybackDiagnostics.setMiniPlayerDismissed(false)
            player.seekTo(0L)
            return
        }
        val previous = player.previousMediaItemIndex
        when {
            player.hasPreviousMediaItem() -> player.seekToPreviousMediaItem()
            player.repeatMode == Player.REPEAT_MODE_ALL -> player.seekTo(player.mediaItemCount - 1, 0L)
            else -> player.seekTo(0L)
        }
        PlaybackDiagnostics.setMiniPlayerDismissed(false)
        player.playWhenReady = true
        player.play()
    }

    /** Seeks backward three seconds and returns the clamped position for immediate UI feedback. */
    fun seekBackward3Seconds(player: Player): Long {
        val target = (player.currentPosition - SEEK_STEP_MS).coerceAtLeast(0L)
        player.seekTo(target)
        return target
    }

    /** Seeks forward three seconds, clamped to the known track duration. */
    fun seekForward3Seconds(player: Player): Long {
        val duration = player.duration.coerceAtLeast(0L)
        val target = (player.currentPosition + SEEK_STEP_MS).coerceAtMost(duration)
        player.seekTo(target)
        return target
    }

    private const val SEEK_STEP_MS = 3_000L
}
