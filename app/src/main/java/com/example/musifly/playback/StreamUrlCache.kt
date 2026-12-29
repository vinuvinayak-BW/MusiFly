package com.example.musifly.playback

import android.util.LruCache
import com.example.musifly.streaming.ResolvedAudioTrack
import java.util.Locale

private data class CachedStream(val track: ResolvedAudioTrack, val resolvedAtMs: Long)

/**
 * In-memory LRU of resolved stream URLs shared by the queue resolver, the next-track
 * pre-resolver and playback-error retries. Entries expire after [TTL_MS] (4 hours), so
 * re-selecting or skipping back to a recent song starts with zero network latency.
 */
object StreamUrlCache {
    const val TTL_MS = 4 * 60 * 60 * 1_000L
    private const val MAX_ENTRIES = 80

    private val cache = LruCache<String, CachedStream>(MAX_ENTRIES)

    fun key(title: String, artist: String, quality: String): String =
        "${title.trim().lowercase(Locale.ROOT)}|${artist.trim().lowercase(Locale.ROOT)}|$quality"

    @Synchronized
    fun get(key: String): ResolvedAudioTrack? {
        val cached = cache.get(key) ?: return null
        if (System.currentTimeMillis() - cached.resolvedAtMs > TTL_MS) {
            cache.remove(key)
            return null
        }
        return cached.track
    }

    @Synchronized
    fun put(key: String, track: ResolvedAudioTrack) {
        cache.put(key, CachedStream(track, System.currentTimeMillis()))
    }

    @Synchronized
    fun remove(key: String): ResolvedAudioTrack? = cache.remove(key)?.track

    @Synchronized
    fun clear() {
        cache.evictAll()
    }
}
