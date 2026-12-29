package com.example.musifly.lyrics

import android.text.Html
import androidx.annotation.Keep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import com.example.musifly.streaming.NewPipeTrackRepository
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface LrcLibApi {
    @Headers("User-Agent: MusiflyAndroid/1.0 (private music player)")
    @GET("api/get")
    suspend fun getLyrics(
        @Query("track_name") trackName: String,
        @Query("artist_name") artistName: String,
        @Query("duration") durationSeconds: Int? = null
    ): Response<LyricsResponse>

    @Headers("User-Agent: MusiflyAndroid/1.0 (private music player)")
    @GET("api/search")
    suspend fun search(@Query("q") query: String): Response<List<LyricsResponse>>
}

@Keep
data class LyricsResponse(
    val trackName: String? = null,
    val artistName: String? = null,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
    val instrumental: Boolean = false
)

data class TimedLyricLine(val timeMs: Long, val text: String)

sealed interface LyricsState {
    data class Available(val lyrics: LyricsResponse) : LyricsState
    data object Instrumental : LyricsState
    data object Unavailable : LyricsState
}

class LyricsRepository(
    private val api: LrcLibApi = Retrofit.Builder()
        .baseUrl("https://lrclib.net/")
        .addConverterFactory(GsonConverterFactory.create())
        .build().create(LrcLibApi::class.java),
    private val newPipeTrackRepository: NewPipeTrackRepository = NewPipeTrackRepository()
) {
    suspend fun findState(
        track: String,
        artist: String,
        durationMs: Long,
        sourceUrl: String = "",
        isYouTubeMusic: Boolean = false
    ): LyricsState {
        val response = find(track, artist, durationMs, sourceUrl, isYouTubeMusic)
        return when {
            response.instrumental -> LyricsState.Instrumental
            !response.syncedLyrics.isNullOrBlank() || !response.plainLyrics.isNullOrBlank() -> LyricsState.Available(response)
            else -> LyricsState.Unavailable
        }
    }

    suspend fun find(
        track: String,
        artist: String,
        durationMs: Long,
        sourceUrl: String = "",
        isYouTubeMusic: Boolean = false
    ): LyricsResponse = withContext(Dispatchers.IO) {
        val primaryArtist = cleanArtistName(artist)
        val cleanTitle = cleanTrackName(track, primaryArtist)
        require(cleanTitle.isNotBlank()) { "A track title is required to find lyrics." }

        var lastError: Exception? = null
        val durationSeconds = durationMs.takeIf { it > 0 }?.div(1_000L)?.toInt()
        try {
            val exact = api.getLyrics(cleanTitle, primaryArtist, durationSeconds)
            exact.body()?.takeIf(::hasLyrics)?.let { return@withContext it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            lastError = error
        }

        val searches = listOf(cleanTitle, "$cleanTitle $primaryArtist".trim()).distinct()
        for (query in searches) {
            try {
                val response = api.search(query)
                if (!response.isSuccessful) continue
                val candidates = response.body().orEmpty()
                candidates.firstOrNull { it.instrumental }?.let { return@withContext it }
                candidates.firstOrNull { !it.syncedLyrics.isNullOrBlank() }?.let { return@withContext it }
                candidates.firstOrNull { !it.plainLyrics.isNullOrBlank() }?.let { return@withContext it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
            }
        }

        try {
            findOnJioSaavn(cleanTitle, primaryArtist)?.let { return@withContext it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            lastError = error
        }

        if (isYouTubeMusic && sourceUrl.isNotBlank()) {
            try {
                newPipeTrackRepository.findCaptions(sourceUrl)
                    ?.takeIf(String::isNotBlank)
                    ?.let { captions ->
                        return@withContext LyricsResponse(
                            trackName = cleanTitle,
                            artistName = primaryArtist,
                            plainLyrics = captions
                        )
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
            }
        }

        if (lastError != null) throw lastError
        LyricsResponse(trackName = cleanTitle, artistName = primaryArtist)
    }

    private fun findOnJioSaavn(track: String, artist: String): LyricsResponse? {
        val searchUrl = "https://www.jiosaavn.com/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("__call", "search.getResults")
            .addQueryParameter("_format", "json")
            .addQueryParameter("_marker", "0")
            .addQueryParameter("cc", "in")
            .addQueryParameter("includeMetaTags", "1")
            .addQueryParameter("q", "$track $artist".trim())
            .build()
        val searchRoot = httpClient.newCall(
            Request.Builder().url(searchUrl).header("Referer", "https://www.jiosaavn.com/").build()
        ).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("JioSaavn search HTTP ${response.code}")
            JSONObject(response.body?.string().orEmpty())
        }
        val results = searchRoot.optJSONArray("results") ?: return null
        val song = (0 until results.length())
            .mapNotNull(results::optJSONObject)
            .firstOrNull { it.optString("has_lyrics").equals("true", ignoreCase = true) }
            ?: return null
        val lyricsId = song.optString("id").takeIf(String::isNotBlank) ?: return null
        val lyricsUrl = "https://www.jiosaavn.com/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("__call", "lyrics.getLyrics")
            .addQueryParameter("lyrics_id", lyricsId)
            .addQueryParameter("_format", "json")
            .addQueryParameter("_marker", "0")
            .build()
        val lyricsRoot = httpClient.newCall(
            Request.Builder().url(lyricsUrl).header("Referer", "https://www.jiosaavn.com/").build()
        ).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("JioSaavn lyrics HTTP ${response.code}")
            JSONObject(response.body?.string().orEmpty())
        }
        val lyrics = lyricsRoot.optString("lyrics")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString() }
            .lines().joinToString("\n") { it.trim() }
            .trim()
            .takeIf(String::isNotBlank)
            ?: return null
        return LyricsResponse(
            trackName = song.optString("song").ifBlank { song.optString("title") }.ifBlank { track },
            artistName = song.optString("singers").ifBlank { artist },
            plainLyrics = lyrics
        )
    }

    private fun hasLyrics(response: LyricsResponse): Boolean =
        response.instrumental || !response.syncedLyrics.isNullOrBlank() || !response.plainLyrics.isNullOrBlank()

    private fun cleanTrackName(value: String, primaryArtist: String): String {
        val withoutTags = value
            .replace(Regex("(?i)\\s*\\((?:from\\s+[^)]*|[^)]*remix[^)]*|slowed(?:\\s*\\+\\s*reverb)?|super\\s+slowed|sped\\s+up|bass\\s+boosted|official\\s+audio|visualizer)[^)]*\\)"), " ")
            .replace(Regex("(?i)\\s*\\[(?:from\\s+[^\\]]*|[^\\]]*remix[^\\]]*|slowed(?:\\s*\\+\\s*reverb)?|super\\s+slowed|sped\\s+up|bass\\s+boosted|official\\s+audio|visualizer)[^\\]]*\\]"), " ")
        val withoutArtistPrefix = if (primaryArtist.isBlank()) withoutTags else {
            withoutTags.replaceFirst(Regex("(?i)^\\s*${Regex.escape(primaryArtist)}\\s*-\\s*"), "")
        }
        return withoutArtistPrefix.replace(Regex("\\s+"), " ").trim(' ', '-', '|').trim()
    }

    private fun cleanArtistName(value: String): String {
        val artist = value.trim()
        val separator = Regex("(?i),|\\s+feat\\.?|\\s+ft\\.?").find(artist)?.range?.first ?: artist.length
        return artist.substring(0, separator).replace(Regex("\\s+"), " ").trim()
    }

    companion object {
        private val TIMESTAMP = Regex("^\\[(\\d{1,2}):(\\d{2})[.:](\\d{2,3})](.*)$")
        private val httpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()

        fun parseSynced(text: String?): List<TimedLyricLine> = text.orEmpty().lineSequence()
            .mapNotNull { line ->
                val match = TIMESTAMP.matchEntire(line.trim()) ?: return@mapNotNull null
                val minutes = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val seconds = match.groupValues[2].toLongOrNull() ?: return@mapNotNull null
                val fractionText = match.groupValues[3]
                val fractionMs = fractionText.toLongOrNull()?.let { if (fractionText.length == 2) it * 10 else it } ?: 0L
                TimedLyricLine((minutes * 60 + seconds) * 1_000 + fractionMs, match.groupValues[4].trim())
            }
            .sortedBy(TimedLyricLine::timeMs)
            .toList()
    }
}
