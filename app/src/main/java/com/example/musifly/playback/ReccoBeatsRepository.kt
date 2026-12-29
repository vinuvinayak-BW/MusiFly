package com.example.musifly.playback

import androidx.annotation.Keep
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.musifly.streaming.NewPipeTrackRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.ConcurrentHashMap

private interface ReccoBeatsApi {
    @GET("track/search")
    suspend fun search(@Query("searchText") text: String, @Query("page") page: Int = 0, @Query("size") size: Int = 10): ReccoTrackPage

    @GET("track/{id}/audio-features")
    suspend fun audioFeatures(@Path("id") id: String): ReccoAudioFeatures

    @GET("track/recommendation")
    suspend fun recommendations(@Query("seeds") seeds: List<String>, @Query("size") size: Int = 8): ReccoTrackPage
}

@Keep
private data class ReccoTrackPage(val content: List<ReccoTrack> = emptyList())
@Keep
private data class ReccoTrack(
    val id: String? = null,
    val trackTitle: String? = null,
    val artists: List<ReccoArtist> = emptyList()
)
@Keep
private data class ReccoArtist(val name: String? = null)
@Keep
private data class ReccoAudioFeatures(
    val tempo: Double? = null,
    val key: Int? = null,
    val mode: Int? = null,
    val energy: Double? = null,
    val valence: Double? = null
)

data class TrackAudioAnalysis(val bpm: Double?, val key: String?, val energy: Double?, val mood: String?)

/** ReccoBeats recommendations/features plus NewPipe URL resolution for playable recommendations. */
class ReccoBeatsRepository(
    private val streamRepository: NewPipeTrackRepository = NewPipeTrackRepository()
) : SmartShuffleRecommender {
    private val api: ReccoBeatsApi = Retrofit.Builder()
        .baseUrl("https://api.reccobeats.com/v1/")
        .addConverterFactory(GsonConverterFactory.create())
        .build().create(ReccoBeatsApi::class.java)
    private val analysisCache = ConcurrentHashMap<String, TrackAudioAnalysis>()
    private val localFallback = LocalSmartShuffleRecommender()

    suspend fun findAnalysis(title: String, artist: String): TrackAudioAnalysis? = runCatching {
        val record = searchBest(title, artist) ?: return null
        val id = record.id ?: return null
        analysisCache[id]?.let { return it }
        val raw = rateLimited { api.audioFeatures(id) }
        TrackAudioAnalysis(raw.tempo, keyName(raw.key, raw.mode), raw.energy, mood(raw.energy, raw.valence))
            .also { analysisCache[id] = it }
    }.getOrNull()

    override suspend fun recommend(current: MediaItem, queue: List<MediaItem>): List<MediaItem> {
        val title = current.mediaMetadata.title?.toString().orEmpty()
        val artist = current.mediaMetadata.artist?.toString().orEmpty()
        if (title.isBlank() || artist.isBlank()) return emptyList()
        return runCatching {
            val seed = searchBest(title, artist)?.id ?: return@runCatching emptyList()
            val tracks = rateLimited { api.recommendations(listOf(seed), size = 8) }.content
                .filter { !it.trackTitle.isNullOrBlank() && it.artists.isNotEmpty() }
                .filterNot { candidate ->
                    val name = candidate.trackTitle.orEmpty().lowercase()
                    queue.any { it.mediaMetadata.title?.toString()?.lowercase() == name }
                }
                .take(3)
            val playable = tracks.mapNotNull { recommendation ->
                val name = recommendation.trackTitle.orEmpty()
                val by = recommendation.artists.firstNotNullOfOrNull { it.name }.orEmpty()
                runCatching {
                    val resolved = streamRepository.findHighestBitrate(name, by, StreamQuality.HIGH)
                    MediaItem.Builder().setMediaId(resolved.sourcePageUrl).setUri(resolved.streamUrl)
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(resolved.title).setArtist(resolved.artist)
                            .setSubtitle("Smart Shuffle recommendation").build()).build()
                }.getOrNull()
            }
            if (playable.isEmpty()) localFallback.recommend(current, queue) else playable
        }.getOrElse { localFallback.recommend(current, queue) }
    }

    private suspend fun searchBest(title: String, artist: String): ReccoTrack? {
        val query = "$title $artist"
        val results = rateLimited { api.search(query).content }
        val normalizedArtist = artist.lowercase()
        return results.maxByOrNull { result ->
            val resultArtist = result.artists.mapNotNull { it.name }.joinToString(" ").lowercase()
            (if (resultArtist.contains(normalizedArtist)) 10 else 0) +
                (if (result.trackTitle.equals(title, ignoreCase = true)) 20 else 0)
        }
    }

    private suspend fun <T> rateLimited(request: suspend () -> T): T = rateLimitMutex.withLock {
        val waitMs = MIN_REQUEST_INTERVAL_MS - (System.currentTimeMillis() - lastRequestAt)
        if (waitMs > 0) delay(waitMs)
        request().also { lastRequestAt = System.currentTimeMillis() }
    }

    private fun keyName(key: Int?, mode: Int?): String? {
        val pitch = key ?: return null
        if (pitch !in 0..11) return null
        val major = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
        val minor = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
        return "${(if (mode == 0) minor else major)[pitch]} ${if (mode == 0) "minor" else "major"}"
    }

    private fun mood(energy: Double?, valence: Double?): String? {
        if (energy == null || valence == null) return null
        return when {
            energy >= 0.7 && valence >= 0.6 -> "Upbeat and energetic"
            energy >= 0.7 -> "Intense"
            energy < 0.35 && valence < 0.4 -> "Calm and introspective"
            energy < 0.35 -> "Relaxed"
            valence >= 0.65 -> "Bright"
            valence < 0.35 -> "Melancholic"
            else -> "Balanced"
        }
    }

    companion object {
        private const val MIN_REQUEST_INTERVAL_MS = 350L
        private val rateLimitMutex = Mutex()
        @Volatile private var lastRequestAt = 0L
    }
}
