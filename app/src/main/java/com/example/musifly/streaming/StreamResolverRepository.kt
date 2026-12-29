package com.example.musifly.streaming

import android.util.Base64
import com.example.musifly.AppExceptionMonitor
import com.example.musifly.playback.StreamQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import java.nio.charset.StandardCharsets

/** Cascades across independent public catalogs while keeping network work off the player/UI thread. */
class StreamResolverRepository(
    private val newPipe: NewPipeTrackRepository = NewPipeTrackRepository(),
    private val statusUpdatesEnabled: Boolean = true
) {
    suspend fun findHighestBitrate(
        title: String,
        artist: String,
        quality: StreamQuality = StreamQuality.HIGH,
        excludedSources: Set<String> = emptySet(),
        sourceUrl: String = "",
        preferNewPipe: Boolean = false
    ): ResolvedAudioTrack = withContext(Dispatchers.IO) {
        require(title.isNotBlank()) { "Enter a track title." }
        val failures = mutableListOf<String>()
        val query = cleanSearchQuery(title, artist)
        val youtubeUrl = sourceUrl.contains("youtube.com", ignoreCase = true) ||
            sourceUrl.contains("youtu.be", ignoreCase = true)

        if (youtubeUrl && "NewPipe" !in excludedSources) {
            publishStatus(
                failures,
                if (preferNewPipe) "Opening imported YouTube video directly..."
                else "Opening YouTube video directly..."
            )
            val direct = resolveTier("NewPipe", DIRECT_NEWPIPE_TIMEOUT_MS) {
                newPipe.findByUrl(sourceUrl, title, artist, quality)
            }
            direct.result?.getOrThrowOrRecord("NewPipe direct video", failures)?.let {
                publishStatus(failures, "Buffering stream from YouTube...")
                return@withContext ensureArtwork(it, title, artist)
            }
            if (direct.result == null) addFailure(failures, "NewPipe direct video: timeout after 4 seconds", null)
        }

        // A direct YouTube URL is only the preferred first attempt. If NewPipe cannot
        // extract it, keep the catalog fallback enabled so imported YT Music rows can
        // still resolve through JioSaavn before trying text-based NewPipe search.
        val skipSaavn = "JioSaavn" in excludedSources
        if (!skipSaavn) {
            val outcome = resolveTier("JioSaavn", JIOSAAVN_TIMEOUT_MS) {
                findJioSaavn(query, title, artist, quality)
            }
            val resolved = outcome.result?.getOrThrowOrRecord("JioSaavn", failures)
            if (resolved != null) {
                publishStatus(failures, "Buffering stream from ${resolved.sourceProvider}...")
                return@withContext ensureArtwork(resolved, title, artist)
            }
            if (outcome.result == null) failures += "JioSaavn: timeout after 6 seconds"
            else if (outcome.result.isSuccess) failures += "JioSaavn: no playable match"
        }

        if ("NewPipe" !in excludedSources && (!youtubeUrl || !skipSaavn)) {
            val outcome = resolveTier("NewPipe", NEWPIPE_TIMEOUT_MS) {
                newPipe.findHighestBitrate(title, artist, quality)
            }
            val resolved = outcome.result?.getOrThrowOrRecord("NewPipe", failures)
            if (resolved != null) {
                publishStatus(failures, "Buffering stream from ${resolved.sourceProvider}...")
                return@withContext ensureArtwork(resolved, title, artist)
            }
            if (outcome.result == null) failures += "NewPipe: timeout after 4 seconds"
            else if (outcome.result.isSuccess) failures += "NewPipe: no playable match"
        }

        val error = IllegalStateException(
            "Track unavailable on free sources. ${failures.joinToString(" | ").ifBlank { "No playable audio stream was found." }}"
        )
        AppExceptionMonitor.record(error, "StreamResolverRepository all tiers failed")
        publishStatus(failures, "All stream sources failed: ${failures.joinToString(" | ").ifBlank { "No audio stream found" }}", isFailure = true)
        throw error
    }

    /** Also used for previously cached streams, which may predate artwork support. */
    suspend fun ensureArtwork(track: ResolvedAudioTrack, title: String, artist: String): ResolvedAudioTrack {
        highResolutionArtwork(track.artworkUrl)?.let { return track.copy(artworkUrl = it) }
        val query = listOf(title.trim(), artist.trim()).filter(String::isNotBlank).joinToString(" ")
        if (query.isBlank()) return track
        val key = query.lowercase(java.util.Locale.ROOT)
        val cached = synchronized(artworkCache) { artworkCache[key] }
        if (cached != null && System.currentTimeMillis() - cached.first < ARTWORK_CACHE_TTL_MS) {
            return track.copy(artworkUrl = cached.second)
        }
        val artwork = try {
            withTimeoutOrNull(2_500) {
                withContext(Dispatchers.IO) {
                    val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
                        .addQueryParameter("term", query)
                        .addQueryParameter("media", "music")
                        .addQueryParameter("entity", "song")
                        .addQueryParameter("limit", "1").build()
                    val row = getJson(url.toString()).optJSONArray("results")?.optJSONObject(0)
                        ?: return@withContext null
                    val expectedTitle = cleanTrackTitle(title, artist)
                    val matchedTitle = row.optString("trackName")
                    val matchedArtist = row.optString("artistName")
                    if (!artworkMatch(expectedTitle, matchedTitle) ||
                        (artist.isNotBlank() && !artworkMatch(artist, matchedArtist))) null
                    else highResolutionArtwork(row.optString("artworkUrl100"))
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "Artwork lookup")
            null
        }
        synchronized(artworkCache) { artworkCache[key] = System.currentTimeMillis() to artwork }
        return track.copy(artworkUrl = artwork)
    }

    private fun artworkMatch(expected: String, actual: String): Boolean {
        fun normalize(value: String) = value.lowercase(java.util.Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        val a = normalize(expected)
        val b = normalize(actual)
        return a.isNotBlank() && b.isNotBlank() && (a == b || b.startsWith("$a ") || a.startsWith("$b "))
    }

    private data class TierOutcome(
        val source: String,
        val result: Result<ResolvedAudioTrack?>?
    )

    private suspend fun resolveTier(
        source: String,
        timeoutMs: Long,
        block: suspend () -> ResolvedAudioTrack?
    ): TierOutcome = TierOutcome(source, withTimeoutOrNull(timeoutMs) { captureSource(block) })

    private fun addFailure(failures: MutableList<String>, failure: String, next: String?) {
        failures += failure
        AppExceptionMonitor.record(IllegalStateException(failure), "streamResolver")
        publishStatus(failures, next)
    }

    private fun publishStatus(failures: List<String>, current: String?, isFailure: Boolean = false) {
        val message = (failures + listOfNotNull(current)).joinToString(" · ").ifBlank { current.orEmpty() }
        updateStatus(message, isFailure)
    }

    private fun updateStatus(message: String, isFailure: Boolean = false) {
        if (!statusUpdatesEnabled) return
        android.util.Log.d(TAG, message)
        if (isFailure) AppExceptionMonitor.record(IllegalStateException(message), "streamResolver")
    }

    private suspend fun findJioSaavn(
        query: String,
        requestedTitle: String,
        requestedArtist: String,
        quality: StreamQuality
    ): ResolvedAudioTrack? {
        val errors = mutableListOf<String>()
        val cleanTitle = cleanTrackTitle(requestedTitle, requestedArtist)
        val queries = listOf(query, cleanTitle).distinct().filter(String::isNotBlank)

        for ((index, searchQuery) in queries.withIndex()) {
            android.util.Log.d(
                TAG,
                if (index == 0) "Trying JioSaavn official search..." else "Retrying JioSaavn with title only..."
            )
            try {
                resolveFromJioSaavn(searchQuery, requestedTitle, requestedArtist)?.let { return it }
                errors += "official API: empty results for '$searchQuery'"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val detail = if (error.message.orEmpty().contains("decrypt", ignoreCase = true)) {
                    "decrypt failed: ${reason(error)}"
                } else reason(error)
                AppExceptionMonitor.record(error, "streamResolver JioSaavn official API")
                errors += "official API: $detail"
            }
        }

        for (searchQuery in queries) {
            android.util.Log.d(TAG, "JioSaavn: ${errors.lastOrNull().orEmpty()} · Trying Saavn mirror...")
            try {
                resolveFromSaavnDev(searchQuery, requestedTitle, requestedArtist, quality)?.let { return it }
                errors += "Saavn mirror: empty results for '$searchQuery'"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "streamResolver Saavn mirror")
                errors += "Saavn mirror: ${reason(error)}"
            }
        }
        throw IllegalStateException(errors.joinToString(" | ").ifBlank { "empty results" })
    }

    private suspend fun resolveFromJioSaavn(
        query: String,
        requestedTitle: String,
        requestedArtist: String
    ): ResolvedAudioTrack? {
        val searchUrl = "https://www.jiosaavn.com/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("__call", "search.getResults")
            .addQueryParameter("_format", "json")
            .addQueryParameter("_marker", "0")
            .addQueryParameter("cc", "in")
            .addQueryParameter("includeMetaTags", "1")
            .addQueryParameter("q", query)
            .build()
        val root = getJson(searchUrl.toString(), referer = "https://www.jiosaavn.com/", userAgent = JIOSAAVN_USER_AGENT)
        val results = root.optJSONArray("results") ?: JSONArray()
        if (results.length() == 0) throw IllegalStateException("HTTP 200 / empty results")
        val songs = (0 until results.length()).mapNotNull { results.optJSONObject(it) }
            .sortedByDescending {
                relevance(it.optString("title").ifBlank { it.optString("song") }, it.optString("singers"), requestedTitle, requestedArtist)
            }
        for (song in songs) {
            val moreInfo = song.optJSONObject("more_info")
            val encrypted = moreInfo?.optString("encrypted_media_url")
                ?.takeIf(String::isNotBlank)
                ?: song.optString("encrypted_media_url").takeIf(String::isNotBlank)
                ?: continue
            val decryptedUrl = decryptJioSaavnUrl(encrypted)
                .trim { it <= ' ' }
                .let { url -> if (url.startsWith("http://", ignoreCase = true)) "https://${url.substringAfter("://")}" else url }
            if (!decryptedUrl.startsWith("https://", ignoreCase = true)) {
                throw IllegalStateException("decrypt failed: decrypted audio URL is not HTTPS")
            }
            return ResolvedAudioTrack(
                title = song.optString("title").ifBlank { song.optString("song") }.ifBlank { requestedTitle },
                artist = song.optString("singers").ifBlank { requestedArtist },
                sourcePageUrl = song.optString("perma_url").ifBlank { "https://www.jiosaavn.com" },
                streamUrl = decryptedUrl,
                bitrateBitsPerSecond = when {
                    decryptedUrl.contains("_320.mp4", ignoreCase = true) -> 320_000
                    decryptedUrl.contains("_160.mp4", ignoreCase = true) -> 160_000
                    decryptedUrl.contains("_96.mp4", ignoreCase = true) -> 96_000
                    else -> 0
                },
                sourceProvider = "JioSaavn",
                artworkUrl = saavnArtwork(song)
            )
        }
        throw IllegalStateException("empty results / encrypted_media_url missing")
    }

    private suspend fun resolveFromSaavnDev(
        query: String,
        requestedTitle: String,
        requestedArtist: String,
        quality: StreamQuality
    ): ResolvedAudioTrack? {
        var lastError: Exception? = null
        for (baseUrl in JIOSAAVN_ENDPOINTS) {
            try {
                val searchUrl = "$baseUrl/api/search/songs".toHttpUrl().newBuilder()
                    .addQueryParameter("query", query).addQueryParameter("limit", "8").build()
                val root = getJson(searchUrl.toString())
                val data = root.optJSONObject("data") ?: root
                val results = data.optJSONArray("results") ?: data.optJSONArray("songs")
                    ?: root.optJSONArray("results") ?: JSONArray()
                val capKbps = (quality.maxAudioBitrate / 1000).coerceAtLeast(1)
                val candidates = (0 until results.length()).mapNotNull { results.optJSONObject(it) }
                    .filter { relevance(it.optString("name"), artistName(it), requestedTitle, requestedArtist) >= 4 }
                    .sortedByDescending { relevance(it.optString("name"), artistName(it), requestedTitle, requestedArtist) }
                for (song in candidates) {
                    val urls = song.optJSONArray("downloadUrl") ?: song.optJSONArray("download_url") ?: continue
                    val available = (0 until urls.length()).mapNotNull { index ->
                        val item = urls.optJSONObject(index) ?: return@mapNotNull null
                        val url = item.optString("url").takeIf { it.startsWith("https://") } ?: return@mapNotNull null
                        val kbps = Regex("\\d+").find(item.optString("quality"))?.value?.toIntOrNull() ?: 0
                        url to kbps
                    }
                    val selected = available.filter { it.second <= capKbps }.maxByOrNull { it.second }
                        ?: available.maxByOrNull { it.second } ?: continue
                    return ResolvedAudioTrack(
                        title = song.optString("name").ifBlank { requestedTitle },
                        artist = artistName(song).ifBlank { requestedArtist },
                        sourcePageUrl = song.optString("url").ifBlank { "https://www.jiosaavn.com" },
                        streamUrl = selected.first,
                        bitrateBitsPerSecond = selected.second * 1000,
                        sourceProvider = "JioSaavn",
                        artworkUrl = saavnArtwork(song)
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
            }
        }
        if (lastError != null) throw lastError
        return null
    }

    private fun decryptJioSaavnUrl(encryptedUrl: String): String {
        val bytes = Base64.decode(encryptedUrl, Base64.DEFAULT)
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        val key = SecretKeySpec("38346591".toByteArray(StandardCharsets.UTF_8), "DES")
        cipher.init(Cipher.DECRYPT_MODE, key)
        return String(cipher.doFinal(bytes), StandardCharsets.UTF_8).trim { it <= ' ' }
    }

    private suspend fun getJson(
        url: String,
        referer: String? = null,
        userAgent: String = ExtractorDownloader.USER_AGENT
    ): JSONObject {
        val body = getBody(url, referer, userAgent)
        if (!body.trimStart().startsWith("{")) {
            throw IllegalStateException("Non-JSON object response from ${url.toHttpUrl().host}")
        }
        return JSONObject(body)
    }

    private suspend fun getBody(
        url: String,
        referer: String? = null,
        userAgent: String = ExtractorDownloader.USER_AGENT
    ): String {
        val request = Request.Builder().url(url)
            .tag(ActiveStreamCallTag::class.java, ActiveStreamCallTag())
            .header("Accept", "application/json")
            .header("User-Agent", userAgent)
            .apply { referer?.let { header("Referer", it) } }
            .build()
        return suspendCancellableCoroutine { continuation ->
            val call = streamClient.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, error: java.io.IOException) {
                    if (continuation.isActive) continuation.resumeWith(Result.failure(error))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (!it.isSuccessful) throw IllegalStateException("HTTP ${it.code} from stream catalog")
                            it.body?.string()?.takeIf(String::isNotBlank)
                                ?: throw IllegalStateException("Empty response from stream catalog")
                        }
                    }
                    if (continuation.isActive) continuation.resumeWith(result)
                }
            })
        }
    }

    private suspend fun <T> captureSource(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private fun <T> Result<T>.getOrThrowOrRecord(source: String, failures: MutableList<String>): T? = when {
        isSuccess -> getOrNull()
        else -> {
            val error = exceptionOrNull() ?: IllegalStateException("Unknown resolver failure")
            failures += "$source: ${reason(error)}"
            AppExceptionMonitor.record(error, "streamResolver $source")
            null
        }
    }

    private fun artistName(song: JSONObject): String {
        val primary = song.optJSONObject("artists")?.optJSONArray("primary") ?: return song.optString("artist")
        return (0 until primary.length()).mapNotNull { primary.optJSONObject(it)?.optString("name") }
            .filter(String::isNotBlank).joinToString(", ")
    }

    private fun relevance(resultTitle: String, resultArtist: String, title: String, artist: String): Int {
        val normalized = "$resultTitle $resultArtist".lowercase()
        val titleWords = title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter(String::isNotBlank)
        val artistWords = artist.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter(String::isNotBlank)
        return titleWords.count(normalized::contains) * 4 + artistWords.count(normalized::contains) * 3
    }

    private fun reason(error: Throwable): String = error.message?.takeIf(String::isNotBlank)
        ?: error.javaClass.simpleName.ifBlank { "request failed" }

    companion object {
        private const val ARTWORK_CACHE_TTL_MS = 10 * 60 * 1_000L
        private val artworkCache = object : LinkedHashMap<String, Pair<Long, String?>>(64, .75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, String?>>?): Boolean = size > 128
        }
        private const val TAG = "MusiflyStreamResolver"
        private const val JIOSAAVN_TIMEOUT_MS = 6_000L
        private const val NEWPIPE_TIMEOUT_MS = 4_000L
        private const val DIRECT_NEWPIPE_TIMEOUT_MS = 4_000L
        fun logStatus(message: String) {
            android.util.Log.d(TAG, message)
        }

        fun cancelActiveStreamCalls() {
            val dispatcher = streamClient.dispatcher
            (dispatcher.queuedCalls() + dispatcher.runningCalls())
                .filter { it.request().tag(ActiveStreamCallTag::class.java)?.name == "ACTIVE_STREAM" }
                .forEach { it.cancel() }
        }

        private val JIOSAAVN_ENDPOINTS = listOf(
            "https://saavn.sumit.co"
        )
        private const val JIOSAAVN_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val streamDispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }
        internal val streamClient = OkHttpClient.Builder()
            .dispatcher(streamDispatcher)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}

/** Removes video metadata and duplicate artist prefixes before catalog searches. */
internal fun cleanSearchQuery(title: String, artist: String): String {
    val cleanArtist = cleanSearchText(artist)
    val cleanTitle = cleanTrackTitle(title, artist)
    val coreTitle = cleanTitle.split(Regex("\\s+")).take(3).joinToString(" ")
    return listOf(coreTitle, cleanArtist)
        .filter(String::isNotBlank)
        .distinctBy { it.lowercase() }
        .joinToString(" ")
}

private fun cleanTrackTitle(title: String, artist: String): String {
    var cleaned = title
        .substringBefore('(')
        .substringBefore('[')
        .replace(Regex("(?i)\\b(?:feat\\.?|ft\\.?)\\s+.*$"), " ")
    val cleanArtist = cleanSearchText(artist)
    val separatorIndex = listOf(cleaned.indexOf('-'), cleaned.indexOf('–'), cleaned.indexOf('|'))
        .filter { it >= 0 }.minOrNull()
    if (separatorIndex != null) {
        val firstPart = cleaned.substring(0, separatorIndex)
        val remainder = cleaned.substring(separatorIndex + 1)
        cleaned = if (cleanArtist.isNotBlank() && cleanSearchText(firstPart).equals(cleanArtist, ignoreCase = true)) {
            remainder
        } else firstPart
    }
    return cleanSearchText(cleaned)
}

private fun cleanSearchText(value: String): String = value
    .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
    .replace(Regex("\\s+"), " ")
    .trim()
