package com.example.musifly.offline

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.ContentDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.example.musifly.data.OfflineCachedTrackEntity
import com.example.musifly.data.MusiflyDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

private val Context.offlineCacheStore by preferencesDataStore(name = "offline_cache")

class OfflineCachePreferences(context: Context) {
    private val store = context.applicationContext.offlineCacheStore
    val limitBytes = store.data.catch { error ->
        if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
    }.map { it[LIMIT]?.takeIf { value -> value in LIMITS } ?: DEFAULT }

    suspend fun setLimit(bytes: Long) {
        require(bytes in LIMITS)
        store.edit { it[LIMIT] = bytes }
    }

    companion object {
        const val MB = 1024L * 1024
        const val DEFAULT = 1024L * MB
        val LIMITS = listOf(500L * MB, DEFAULT, 2048L * MB)
        private val LIMIT = longPreferencesKey("limit_bytes")
    }
}

/**
 * Shared Media3 cache for streamed audio and user-selected content URIs.
 * Local document keys include the document identity and size to avoid collisions.
 */
@UnstableApi
class OfflineCacheManager private constructor(context: Context) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val evictor = AdjustableEvictor()
    private val provider = StandaloneDatabaseProvider(app)
    val cache = SimpleCache(File(app.filesDir, "offline_audio_cache"), evictor, provider).also { opened ->
        try {
            opened.checkInitialization()
        } catch (error: Exception) {
            opened.release()
            provider.close()
            throw error
        }
    }

    init {
        scope.launch {
            OfflineCachePreferences(app).limitBytes.collect { limit ->
                evictor.limit = limit
                evictor.trim(cache)
            }
        }
    }

    fun isComplete(track: OfflineCachedTrackEntity): Boolean {
        val length = track.contentLength.takeIf { it > 0 }
            ?: ContentMetadata.getContentLength(cache.getContentMetadata(track.cacheKey))
        return length > 0 && cache.isCached(track.cacheKey, 0, length)
    }

    fun clear() {
        cache.keys.toList().forEach(cache::removeResource)
    }

    fun mediaItem(track: OfflineCachedTrackEntity): MediaItem = MediaItem.Builder()
        .setMediaId(track.cacheKey)
        .setUri(track.sourceUri)
        .setCustomCacheKey(track.cacheKey)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
            .setArtworkUri(track.artworkUrl?.let(Uri::parse)).build())
        .build()

    /** Cache HTTP audio while retaining the original HTTP source on cache errors. */
    fun cacheDataSourceFactory(http: DefaultHttpDataSource.Factory): DataSource.Factory =
        CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Index a progressive stream. Inventory exposes it only after all bytes are cached. */
    suspend fun indexStream(item: MediaItem, durationMs: Long) = withContext(Dispatchers.IO) {
        val config = item.localConfiguration ?: return@withContext
        val key = config.customCacheKey?.takeIf { it.startsWith(STREAM_PREFIX) } ?: return@withContext
        val uri = config.uri
        if (uri.scheme != "https" && uri.scheme != "http") return@withContext
        if (androidx.media3.common.util.Util.inferContentType(uri) != androidx.media3.common.C.CONTENT_TYPE_OTHER) return@withContext
        val title = item.mediaMetadata.title?.toString()?.takeIf(String::isNotBlank) ?: return@withContext
        val dao = MusiflyDatabase.get(app).offlineCacheDao()
        val old = dao.get(key)
        dao.upsert(OfflineCachedTrackEntity(
            cacheKey = key, title = title, artist = item.mediaMetadata.artist?.toString().orEmpty(),
            artworkUrl = item.mediaMetadata.artworkUri?.toString(),
            sourceUri = Uri.Builder().scheme(CACHE_SCHEME).authority("audio").appendPath(key).build().toString(),
            contentLength = -1L, durationMs = durationMs.coerceAtLeast(0L),
            playCount = old?.playCount ?: 0, lastPlayedAtMs = old?.lastPlayedAtMs ?: 0L
        ))
    }

    suspend fun addDocument(uri: Uri): OfflineCachedTrackEntity = withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val info = app.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) null else {
                val name = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val size = cursor.getColumnIndex(OpenableColumns.SIZE)
                (if (name >= 0) cursor.getString(name) else null) to
                    (if (size >= 0 && !cursor.isNull(size)) cursor.getLong(size) else -1L)
            }
        }
        var title = info?.first?.substringBeforeLast('.') ?: "Local audio"
        var artist = "Unknown artist"
        var duration = 0L
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(app, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf(String::isNotBlank) ?: title
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf(String::isNotBlank) ?: artist
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: RuntimeException) {
            // Some document providers do not expose embedded metadata.
        } finally {
            retriever.release()
        }
        val length = info?.second ?: -1L
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${uri}|$length".toByteArray()).joinToString("") { "%02x".format(it) }
        val key = KEY_PREFIX + digest
        val dao = MusiflyDatabase.get(app).offlineCacheDao()
        val old = dao.get(key)
        val track = OfflineCachedTrackEntity(key, title, artist, null, uri.toString(), length, duration,
            old?.playCount ?: 0, old?.lastPlayedAtMs ?: 0)
        dao.upsert(track)
        track
    }

    /** Route only explicitly indexed local content through the cache. */
    fun localDataSource(): DataSource.Factory {
        val factory = CacheDataSource.Factory()
            .setCache(getSimpleCache(app))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .setCacheKeyFactory { spec -> spec.key ?: spec.uri.toString() }
            .setUpstreamDataSourceFactory(DataSource.Factory { ContentDataSource(app) })
        return DataSource.Factory { factory.createDataSource() }
    }

    companion object {
        const val KEY_PREFIX = "local-audio:"
        const val STREAM_PREFIX = "stream:"
        const val CACHE_SCHEME = "musifly-cache"
        fun streamCacheKey(trackId: String, quality: String, url: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
                .take(12).joinToString("") { "%02x".format(it) }
            return "$STREAM_PREFIX$trackId:$quality:$digest"
        }
        @Volatile private var instance: OfflineCacheManager? = null
        @Volatile private var initializationFailure: Exception? = null
        fun get(context: Context): OfflineCacheManager = instance ?: synchronized(this) {
            instance ?: run {
                initializationFailure?.let { throw IllegalStateException("Offline cache unavailable", it) }
                try {
                    OfflineCacheManager(context).also { instance = it }
                } catch (error: Exception) {
                    initializationFailure = error
                    com.example.musifly.AppExceptionMonitor.record(error, "Offline cache initialization")
                    throw error
                }
            }
        }
        fun getOrNull(context: Context): OfflineCacheManager? = try {
            get(context)
        } catch (_: Exception) {
            null
        }
        fun getSimpleCache(context: Context): SimpleCache = get(context).cache
    }
}

/** Keep Media3's LRU bookkeeping, with a runtime-adjustable lower ceiling. */
@UnstableApi
private class AdjustableEvictor : CacheEvictor {
    private val lru = LeastRecentlyUsedCacheEvictor(2048L * OfflineCachePreferences.MB)
    @Volatile var limit = 2048L * OfflineCachePreferences.MB
    override fun requiresCacheSpanTouches() = lru.requiresCacheSpanTouches()
    override fun onCacheInitialized() = lru.onCacheInitialized()
    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        lru.onStartFile(cache, key, position, length)
    }
    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        lru.onSpanAdded(cache, span)
        trim(cache)
    }
    override fun onSpanRemoved(cache: Cache, span: CacheSpan) = lru.onSpanRemoved(cache, span)
    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) =
        lru.onSpanTouched(cache, oldSpan, newSpan)

    fun trim(cache: Cache) {
        while (cache.cacheSpace > limit) {
            val oldest = cache.keys.asSequence().flatMap { cache.getCachedSpans(it).asSequence() }
                .minByOrNull { it.lastTouchTimestamp } ?: return
            cache.removeSpan(oldest)
        }
    }
}
