package com.example.musifly.playback

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Path
import retrofit2.http.Query

private interface MusicBrainzApi {
    @Headers("User-Agent: Musifly/1.0 (Android music player)")
    @GET("recording/")
    suspend fun search(
        @Query("query") query: String,
        @Query("fmt") format: String = "json",
        @Query("limit") limit: Int = 1
    ): RecordingSearchResponse

    @Headers("User-Agent: Musifly/1.0 (Android music player)")
    @GET("recording/{id}")
    suspend fun lookup(
        @Path("id") id: String,
        @Query("inc") includes: String = "artist-rels+work-rels+recording-rels+releases",
        @Query("fmt") format: String = "json"
    ): RecordingDetailsResponse
}

@Keep
private data class RecordingSearchResponse(val recordings: List<RecordingSearchHit> = emptyList())
@Keep
private data class RecordingSearchHit(val id: String? = null)
@Keep
private data class RecordingDetailsResponse(
    val relations: List<RecordingRelation> = emptyList(),
    val releases: List<RecordingRelease> = emptyList()
)
@Keep
private data class RecordingRelation(val type: String? = null, val artist: MusicBrainzArtist? = null)
@Keep
private data class MusicBrainzArtist(val name: String? = null)
@Keep
private data class RecordingRelease(@SerializedName("label-info") val labelInfo: List<LabelInfo> = emptyList())
@Keep
private data class LabelInfo(val label: MusicBrainzLabel? = null)
@Keep
private data class MusicBrainzLabel(val name: String? = null)

/** Fetches attribution where MusicBrainz has it. Its API is rate-limited to one request per second. */
class MusicBrainzMetadataRepository {
    private val api = Retrofit.Builder()
        .baseUrl("https://musicbrainz.org/ws/2/")
        .addConverterFactory(GsonConverterFactory.create())
        .build().create(MusicBrainzApi::class.java)

    suspend fun findCredits(title: String, artist: String): Triple<String?, String?, String?> = requestLock.withLock {
        val query = "recording:\"${escapeQuery(title)}\" AND artist:\"${escapeQuery(artist)}\""
        val id = rateLimited { api.search(query).recordings.firstOrNull()?.id } ?: return@withLock Triple(null, null, null)
        val details = rateLimited { api.lookup(id) }
        val writers = details.relations.filter { relation ->
            val type = relation.type.orEmpty().lowercase()
            type.contains("composer") || type.contains("lyricist") || type.contains("writer") || type.contains("songwriter")
        }.mapNotNull { it.artist?.name }.distinct().takeIf { it.isNotEmpty() }?.joinToString()
        val producers = details.relations.filter { it.type.orEmpty().contains("producer", ignoreCase = true) }
            .mapNotNull { it.artist?.name }.distinct().takeIf { it.isNotEmpty() }?.joinToString()
        val labels = details.releases.flatMap { it.labelInfo }.mapNotNull { it.label?.name }
            .distinct().takeIf { it.isNotEmpty() }?.joinToString()
        Triple(writers, producers, labels)
    }

    private suspend fun <T> rateLimited(request: suspend () -> T): T {
        val wait = MIN_INTERVAL_MS - (System.currentTimeMillis() - lastRequestAt)
        if (wait > 0) delay(wait)
        val result = request()
        lastRequestAt = System.currentTimeMillis()
        return result
    }

    private fun escapeQuery(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")

    companion object {
        private const val MIN_INTERVAL_MS = 1_100L
        private val requestLock = Mutex()
        @Volatile private var lastRequestAt = 0L
    }
}
