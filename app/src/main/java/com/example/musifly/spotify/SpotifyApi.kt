package com.example.musifly.spotify

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

interface SpotifyApi {
    @GET("me/playlists")
    suspend fun getMyPlaylists(
        @Header("Authorization") authorization: String,
        @Query("limit") limit: Int = PAGE_SIZE,
        @Query("offset") offset: Int
    ): SpotifyPage<SpotifyPlaylist>

    @GET("playlists/{playlistId}/items")
    suspend fun getPlaylistItems(
        @Header("Authorization") authorization: String,
        @Path("playlistId") playlistId: String,
        @Query("limit") limit: Int = PAGE_SIZE,
        @Query("offset") offset: Int
    ): SpotifyPage<SpotifyPlaylistEntry>

    companion object {
        const val PAGE_SIZE = 50

        fun create(): SpotifyApi = Retrofit.Builder()
            .baseUrl("https://api.spotify.com/v1/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SpotifyApi::class.java)
    }
}

@Keep
data class SpotifyPage<T>(
    val items: List<T> = emptyList(),
    val next: String? = null
)

@Keep
data class SpotifyPlaylist(
    val id: String,
    val name: String
)

@Keep
data class SpotifyPlaylistEntry(
    @SerializedName("item") val item: SpotifyTrack? = null,
    // Keep compatibility with older payloads while Spotify clients roll over.
    @SerializedName("track") val legacyTrack: SpotifyTrack? = null
)

@Keep
data class SpotifyTrack(
    val id: String? = null,
    val uri: String? = null,
    val name: String? = null,
    val artists: List<SpotifyArtist> = emptyList(),
    @SerializedName("is_local") val isLocal: Boolean = false,
    val album: SpotifyAlbum? = null
)

@Keep
data class SpotifyArtist(val name: String? = null)

@Keep
data class SpotifyAlbum(
    @SerializedName("release_date") val releaseDate: String? = null,
    val images: List<SpotifyImage> = emptyList()
)

@Keep
data class SpotifyImage(val url: String? = null, val height: Int? = null, val width: Int? = null)
