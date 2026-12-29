package com.example.musifly.importing

import android.webkit.CookieManager
import com.example.musifly.AppErrors
import com.example.musifly.AppExceptionMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Personal Spotify session obtained from the in-app WebView login:
 * the authenticated WebView supplies its web-player access token, which
 * unlocks the signed-in user's private playlists and Liked Songs.
 *
 * No Spotify Developer Client ID, redirect URI or API quota is involved.
 */
data class SpotifyWebSession(val accessToken: String, val userAgent: String)

class SpotifyAccountImporter {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** The logged-in session cookie, or null when the user is signed out. */
    fun sessionCookie(): String? {
        val cookie = runCatching {
            CookieManager.getInstance().getCookie("https://open.spotify.com")
        }.getOrNull().orEmpty()
        return cookie.takeIf { it.contains("sp_dc=") }
    }

    /** Clears the WebView cookie jar so the next sign-in starts fresh. */
    fun signOut() {
        runCatching {
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }
    }

    @Deprecated("Access tokens must be captured inside the authenticated Spotify WebView")
    suspend fun fetchPersonalToken(cookie: String): String = throw IllegalStateException("Sign in to Spotify again to capture a web session token.")

    /** All playlists of the signed-in user, plus a virtual "Liked Songs" entry. */
    suspend fun listMyPlaylists(session: SpotifyWebSession): List<SpotifyPlaylistSummary> = withContext(Dispatchers.IO) {
        try {
            val found = linkedMapOf<String, SpotifyPlaylistSummary>()
            fetchPlaylistPages("https://api.spotify.com/v1/me/playlists?limit=50", session)
                .forEach { summary -> found[summary.id] = summary }

            runCatching {
                val liked = apiGet("https://api.spotify.com/v1/me/tracks?limit=1", session)
                val total = liked.optInt("total")
                val firstTrack = liked.optJSONArray("items")?.optJSONObject(0)?.optJSONObject("track")
                SpotifyPlaylistSummary(
                    id = LIKED_SONGS_ID,
                    name = "Liked Songs",
                    subtitle = if (total > 0) "$total tracks" else "Your saved tracks",
                    coverUrl = firstImageUrl(firstTrack?.optJSONObject("album")?.optJSONArray("images"))
                )
            }.getOrNull()?.let { found.putIfAbsent(LIKED_SONGS_ID, it) }

            if (found.isEmpty()) throw IllegalStateException("No playlists were found on this account.")
            found.values.toList()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "SpotifyAccountImporter.listMyPlaylists")
            throw IllegalStateException(
                AppErrors.friendlyMessage(error, "Could not load your Spotify playlists. Try again."),
                error
            )
        }
    }

    /** Public playlists of any Spotify user, using the signed-in session token. */
    suspend fun listUserPlaylists(session: SpotifyWebSession, userId: String): List<SpotifyPlaylistSummary> = withContext(Dispatchers.IO) {
        try {
            val results = fetchPlaylistPages(
                "https://api.spotify.com/v1/users/$userId/playlists?limit=50",
                session
            )
            if (results.isEmpty()) {
                throw IllegalStateException("No public playlists were found on this profile.")
            }
            results
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "SpotifyAccountImporter.listUserPlaylists")
            throw IllegalStateException(
                AppErrors.friendlyMessage(error, "Could not load this profile's playlists."),
                error
            )
        }
    }

    /** Shared pagination for `/me/playlists` and `/users/{id}/playlists`. */
    private fun fetchPlaylistPages(firstUrl: String, session: SpotifyWebSession): List<SpotifyPlaylistSummary> {
        val found = linkedMapOf<String, SpotifyPlaylistSummary>()
        var url: String? = firstUrl
        var guard = 0
        while (!url.isNullOrBlank() && guard < MAX_PAGES) {
            val page = apiGet(url, session)
            val items = page.optJSONArray("items")
            if (items != null) {
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index) ?: continue
                    val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val count = item.optJSONObject("tracks")?.optInt("total") ?: 0
                    found.putIfAbsent(
                        id,
                        SpotifyPlaylistSummary(
                            id = id,
                            name = item.optString("name").ifBlank { "Playlist" },
                            subtitle = buildString {
                                if (!item.optBoolean("public")) append("Private")
                                if (count > 0) {
                                    if (isNotEmpty()) append(" · ")
                                    append("$count tracks")
                                }
                            },
                            coverUrl = firstImageUrl(item.optJSONArray("images"))
                        )
                    )
                }
            }
            url = page.optString("next").takeIf { it.isNotBlank() }
            guard++
        }
        return found.values.toList()
    }

    suspend fun importPlaylist(session: SpotifyWebSession, playlistId: String): ImportedPlaylist {        if (playlistId == LIKED_SONGS_ID) return importLikedSongs(session)
        return withContext(Dispatchers.IO) {
            try {
                val root = apiGet("https://api.spotify.com/v1/playlists/$playlistId", session)
                val title = root.optString("name")
                val cover = firstImageUrl(root.optJSONArray("images"))
                val tracks = mutableListOf<ImportedTrack>()
                var page: JSONObject? = root.optJSONObject("tracks")
                var guard = 0
                while (page != null && guard < MAX_PAGES) {
                    val items = page.optJSONArray("items")
                    if (items != null) {
                        for (index in 0 until items.length()) {
                            val item = items.optJSONObject(index) ?: continue
                            val track = item.optJSONObject("track") ?: item.optJSONObject("item") ?: continue
                            val name = track.optString("name").takeIf { it.isNotBlank() } ?: continue
                            tracks += ImportedTrack(name, joinArtists(track.optJSONArray("artists")),
                                artworkUrl = firstImageUrl(track.optJSONObject("album")?.optJSONArray("images")))
                        }
                    }
                    val next = page.optString("next")
                    page = if (next.isNotBlank()) apiGet(next, session) else null
                    guard++
                }
                if (tracks.isEmpty()) throw IllegalStateException("No tracks were found in this playlist.")
                ImportedPlaylist(
                    title = title.ifBlank { "Spotify playlist" },
                    coverUrl = cover,
                    source = PlaylistSource.SPOTIFY,
                    tracks = tracks,
                    playlistId = "spotify:$playlistId"
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "SpotifyAccountImporter.importPlaylist")
                throw IllegalStateException(
                    AppErrors.friendlyMessage(error, "Could not read this playlist. Try again."),
                    error
                )
            }
        }
    }

    suspend fun importLikedSongs(session: SpotifyWebSession): ImportedPlaylist = withContext(Dispatchers.IO) {
        try {
            val tracks = mutableListOf<ImportedTrack>()
            var cover = ""
            var url: String? = "https://api.spotify.com/v1/me/tracks?limit=50"
            var guard = 0
            while (!url.isNullOrBlank() && guard < MAX_PAGES) {
                val page = apiGet(url, session)
                val items = page.optJSONArray("items")
                if (items != null) {
                    for (index in 0 until items.length()) {
                        val track = items.optJSONObject(index)?.optJSONObject("track") ?: continue
                        val name = track.optString("name").takeIf { it.isNotBlank() } ?: continue
                        if (cover.isBlank()) {
                            cover = firstImageUrl(track.optJSONObject("album")?.optJSONArray("images"))
                        }
                        tracks += ImportedTrack(name, joinArtists(track.optJSONArray("artists")),
                            artworkUrl = firstImageUrl(track.optJSONObject("album")?.optJSONArray("images")))
                    }
                }
                url = page.optString("next").takeIf { it.isNotBlank() }
                guard++
            }
            if (tracks.isEmpty()) throw IllegalStateException("No liked songs were found.")
            ImportedPlaylist(
                title = "Liked Songs",
                coverUrl = cover,
                source = PlaylistSource.SPOTIFY,
                tracks = tracks,
                playlistId = "spotify:liked-songs"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "SpotifyAccountImporter.importLikedSongs")
            throw IllegalStateException(
                AppErrors.friendlyMessage(error, "Could not read your Liked Songs. Try again."),
                error
            )
        }
    }

    private fun apiGet(url: String, session: SpotifyWebSession): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("User-Agent", session.userAgent)
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            return when {
                response.code == 401 || response.code == 403 ->
                    throw IllegalStateException("Your Spotify session expired. Sign in again.")
                response.code == 404 ->
                    throw IllegalStateException("This Spotify item is not available for your account.")
                !response.isSuccessful ->
                    throw AppErrors.HttpStatusException(response.code, "Spotify returned HTTP ${response.code}.")
                else -> JSONObject(response.body?.string().orEmpty())
            }
        }
    }

    private fun joinArtists(array: org.json.JSONArray?): String {
        if (array == null) return ""
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.optString("name")?.takeIf { it.isNotBlank() }
        }.joinToString(", ")
    }

    private fun firstImageUrl(images: org.json.JSONArray?): String {
        if (images == null || images.length() == 0) return ""
        return images.optJSONObject(0)?.optString("url").orEmpty()
    }

    companion object {
        const val LIKED_SONGS_ID = "liked-songs"
        private const val MAX_PAGES = 20
    }
}
