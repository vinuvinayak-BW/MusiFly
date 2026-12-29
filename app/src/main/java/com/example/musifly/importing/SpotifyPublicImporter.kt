package com.example.musifly.importing

import android.util.Base64
import androidx.annotation.Keep
import com.example.musifly.AppErrors
import com.example.musifly.AppExceptionMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.util.concurrent.TimeUnit

/** What a pasted Spotify link points at. */
sealed interface SpotifyTarget {
    /** A public Spotify item; [type] is `playlist`, `album` or `artist`. */
    data class Public(val type: String, val id: String) : SpotifyTarget
    data class Profile(val userId: String) : SpotifyTarget
    data object Unknown : SpotifyTarget
}

/** A public playlist discovered on a Spotify profile page. */
@Keep
data class SpotifyPlaylistSummary(
    val id: String,
    val name: String,
    val subtitle: String = "",
    val coverUrl: String = ""
)

/**
 * Imports public Spotify content without any Client ID or OAuth:
 *
 *  1. short links are resolved and `?si=` tracking params stripped,
 *  2. Spotify's anonymous web-player token unlocks the public Web API
 *     (profile playlists + fully paginated playlist tracks),
 *  3. if that token endpoint ever changes, the embed/profile HTML is parsed
 *     (`#initial-state`, `__NEXT_DATA__`, `music:song` metas and playlist anchors).
 */
class SpotifyPublicImporter {
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Accepts `open.spotify.com/playlist/{id}`, `spotify:playlist:{id}` and links with query params. */
    fun extractPlaylistId(input: String): String? =
        extractPublicTarget(input)?.takeIf { it.first == "playlist" }?.second

    /** Accepts `/playlist/`, `/album/` and `/artist/` links (and their spotify: URIs). */
    fun extractPublicTarget(input: String): Pair<String, String>? {
        val match = PUBLIC_TARGET.find(input.trim()) ?: return null
        val type = match.groupValues.getOrNull(1)?.lowercase() ?: return null
        val id = match.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() } ?: return null
        return type to id
    }

    /** Accepts `open.spotify.com/user/{id}` links or a bare username/handle. */
    fun extractUserId(input: String): String? {
        val clean = input.trim().removeSuffix("/")
        if (clean.isBlank()) return null
        USER_ID.find(clean)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
        return clean.takeIf { !it.contains("/") && !it.contains(".") && !it.contains(":") }
    }

    /** Resolves short links and decides whether the input is a public item, a profile or unknown. */
    suspend fun resolveTarget(input: String): SpotifyTarget = withContext(Dispatchers.IO) {
        val resolved = runCatching { resolveUrl(input) }.getOrDefault(input.trim())
        val public = extractPublicTarget(resolved) ?: extractPublicTarget(input)
        if (public != null) return@withContext SpotifyTarget.Public(public.first, public.second)
        val userId = extractUserId(resolved) ?: extractUserId(input)
        if (userId != null) return@withContext SpotifyTarget.Profile(userId)
        SpotifyTarget.Unknown
    }

    suspend fun importPlaylist(playlistId: String): ImportedPlaylist = importPublic("playlist", playlistId)

    /** Imports a public playlist, album or artist top-tracks page. */
    suspend fun importPublic(rawType: String, rawId: String): ImportedPlaylist = withContext(Dispatchers.IO) {
        val type = rawType.trim().lowercase().takeIf { it in PUBLIC_TYPES } ?: "playlist"
        val id = rawId.trim()
        require(id.isNotBlank()) { "Paste a Spotify link." }
        try {
            val token = runCatching { fetchAccessToken() }.getOrNull()
            if (token != null) {
                runCatching { fetchViaApi(type, id, token) }.getOrNull()
                    ?.let { return@withContext it.copy(playlistId = "spotify:$type:$id") }
            }
            parsePlaylistHtml(
                fetchHtml("https://open.spotify.com/embed/$type/$id", PRIVATE_PLAYLIST_MESSAGE)
            ).copy(playlistId = "spotify:$type:$id")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "SpotifyPublicImporter.importPublic")
            throw IllegalStateException(
                AppErrors.friendlyMessage(error, "Could not read that Spotify link. Check the link and try again."),
                error
            )
        }
    }

    suspend fun listUserPlaylists(userId: String): List<SpotifyPlaylistSummary> = withContext(Dispatchers.IO) {
        val id = extractUserId(userId) ?: userId.trim()
        require(id.isNotBlank()) { "Paste your Spotify profile link or username." }
        try {
            val token = runCatching { fetchAccessToken() }.getOrNull()
            if (token != null) {
                val apiPlaylists = runCatching { fetchUserPlaylistsViaApi(id, token) }.getOrNull()
                if (!apiPlaylists.isNullOrEmpty()) return@withContext apiPlaylists
            }
            fetchUserPlaylistsFromHtml(id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "SpotifyPublicImporter.listUserPlaylists")
            throw IllegalStateException(
                AppErrors.friendlyMessage(error, "Could not read that Spotify profile. Check the link and try again."),
                error
            )
        }
    }

    // region Step 1: URL resolution

    private fun resolveUrl(input: String): String {
        var clean = input.trim()
        if (clean.startsWith("spotify:")) {
            val parts = clean.removePrefix("spotify:").split(":").filter(String::isNotBlank)
            clean = when (parts.firstOrNull()) {
                "playlist" -> "https://open.spotify.com/playlist/${parts.getOrNull(1).orEmpty()}"
                "album" -> "https://open.spotify.com/album/${parts.getOrNull(1).orEmpty()}"
                "artist" -> "https://open.spotify.com/artist/${parts.getOrNull(1).orEmpty()}"
                "user" -> "https://open.spotify.com/user/${parts.getOrNull(1).orEmpty()}"
                else -> clean
            }
        }
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return clean
        clean = clean.substringBefore('?').substringBefore('#')
        val host = runCatching { java.net.URI(clean).host }.getOrNull().orEmpty().lowercase()
        val needsRedirect = host == "spotify.link" || host == "spotify.app" || host.endsWith(".spotify.app")
        if (!needsRedirect) return clean
        val request = Request.Builder()
            .url(clean)
            .header("User-Agent", DESKTOP_CHROME_UA)
            .build()
        return runCatching {
            client.newCall(request).execute().use { response -> response.request.url.toString() }
        }.getOrDefault(clean).substringBefore('?').substringBefore('#')
    }

    // endregion

    // region Step 2: anonymous web token + Web API

    private fun fetchAccessToken(): String {
        val request = Request.Builder()
            .url("https://open.spotify.com/get_access_token?reason=transport&productType=web_player")
            .header("User-Agent", DESKTOP_CHROME_UA)
            .header("Accept", "application/json")
            .header("Referer", "https://open.spotify.com/")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("Spotify anonymous token request failed (HTTP ${response.code}).")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            val token = json.optString("accessToken").ifBlank { json.optString("access_token") }
            if (token.isBlank()) error("Spotify did not return an anonymous token.")
            return token
        }
    }

    private fun apiGet(url: String, token: String, unavailableMessage: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("User-Agent", DESKTOP_CHROME_UA)
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            return when {
                response.code == 401 || response.code == 403 || response.code == 404 ->
                    throw IllegalStateException(unavailableMessage)
                !response.isSuccessful ->
                    throw AppErrors.HttpStatusException(response.code, "Spotify returned HTTP ${response.code}.")
                else -> JSONObject(response.body?.string().orEmpty())
            }
        }
    }

    private fun fetchViaApi(type: String, id: String, token: String): ImportedPlaylist = when (type) {
        "album" -> fetchAlbumViaApi(id, token)
        "artist" -> fetchArtistViaApi(id, token)
        else -> fetchPlaylistViaApi(id, token)
    }

    private fun fetchAlbumViaApi(albumId: String, token: String): ImportedPlaylist {
        val root = apiGet("https://api.spotify.com/v1/albums/$albumId", token, PRIVATE_PLAYLIST_MESSAGE)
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
                    val name = item.optString("name").takeIf { it.isNotBlank() } ?: continue
                    tracks += ImportedTrack(name, joinArtists(item.optJSONArray("artists")),
                        artworkUrl = firstImageUrl(item.optJSONObject("album")?.optJSONArray("images")))
                }
            }
            val next = page.optString("next")
            page = if (next.isNotBlank()) apiGet(next, token, PRIVATE_PLAYLIST_MESSAGE) else null
            guard++
        }
        if (tracks.isEmpty()) throw IllegalStateException(NO_TRACKS_MESSAGE)
        return ImportedPlaylist(
            title = title.ifBlank { "Spotify album" },
            coverUrl = cover,
            source = PlaylistSource.SPOTIFY,
            tracks = tracks
        )
    }

    private fun fetchArtistViaApi(artistId: String, token: String): ImportedPlaylist {
        val artist = apiGet("https://api.spotify.com/v1/artists/$artistId", token, PRIVATE_PLAYLIST_MESSAGE)
        val name = artist.optString("name")
        val cover = firstImageUrl(artist.optJSONArray("images"))
        val topTracks = apiGet(
            "https://api.spotify.com/v1/artists/$artistId/top-tracks?market=US",
            token,
            PRIVATE_PLAYLIST_MESSAGE
        )
        val tracks = mutableListOf<ImportedTrack>()
        val array = topTracks.optJSONArray("tracks")
        if (array != null) {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val trackName = item.optString("name").takeIf { it.isNotBlank() } ?: continue
                tracks += ImportedTrack(trackName, joinArtists(item.optJSONArray("artists")),
                    artworkUrl = firstImageUrl(item.optJSONObject("album")?.optJSONArray("images")))
            }
        }
        if (tracks.isEmpty()) throw IllegalStateException(NO_TRACKS_MESSAGE)
        return ImportedPlaylist(
            title = "${name.ifBlank { "Artist" }} · Top tracks",
            coverUrl = cover,
            source = PlaylistSource.SPOTIFY,
            tracks = tracks
        )
    }

    private fun fetchPlaylistViaApi(playlistId: String, token: String): ImportedPlaylist {        val root = apiGet(
            "https://api.spotify.com/v1/playlists/$playlistId",
            token,
            PRIVATE_PLAYLIST_MESSAGE
        )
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
            page = if (next.isNotBlank()) {
                apiGet(next, token, PRIVATE_PLAYLIST_MESSAGE)
            } else {
                null
            }
            guard++
        }
        if (tracks.isEmpty()) throw IllegalStateException(NO_TRACKS_MESSAGE)
        return ImportedPlaylist(
            title = title.ifBlank { "Spotify playlist" },
            coverUrl = cover,
            source = PlaylistSource.SPOTIFY,
            tracks = tracks
        )
    }

    private fun fetchUserPlaylistsViaApi(userId: String, token: String): List<SpotifyPlaylistSummary> {
        val found = linkedMapOf<String, SpotifyPlaylistSummary>()
        var url: String? = "https://api.spotify.com/v1/users/$userId/playlists?limit=50"
        var guard = 0
        while (!url.isNullOrBlank() && guard < MAX_PAGES) {
            val page = apiGet(url, token, PRIVATE_PROFILE_MESSAGE)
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
                            subtitle = if (count > 0) "$count tracks" else "",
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

    // endregion

    // region Step 3: HTML / embedded JSON fallback

    private fun fetchHtml(url: String, unavailableMessage: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_CHROME_UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .build()
        client.newCall(request).execute().use { response ->
            return when {
                response.code == 401 || response.code == 403 || response.code == 404 ->
                    throw IllegalStateException(unavailableMessage)
                !response.isSuccessful ->
                    throw AppErrors.HttpStatusException(response.code, "Spotify returned HTTP ${response.code}.")
                else -> response.body?.string().orEmpty()
            }
        }
    }

    private fun fetchUserPlaylistsFromHtml(userId: String): List<SpotifyPlaylistSummary> {
        val document = Jsoup.parse(
            fetchHtml("https://open.spotify.com/user/$userId", PRIVATE_PROFILE_MESSAGE)
        )
        val found = linkedMapOf<String, SpotifyPlaylistSummary>()
        parseEmbeddedState(document, found)
        document.select("a[href*=/playlist/]").forEach { anchor ->
            val playlistId = PLAYLIST_ID.find(anchor.attr("href"))?.groupValues?.getOrNull(1)
                ?: return@forEach
            val label = anchor.text().trim().ifBlank { "Playlist" }
            found.putIfAbsent(playlistId, SpotifyPlaylistSummary(id = playlistId, name = label))
        }
        if (found.isEmpty()) throw IllegalStateException(NO_PLAYLISTS_MESSAGE)
        return found.values.toList()
    }

    private fun parsePlaylistHtml(html: String): ImportedPlaylist {
        val document = Jsoup.parse(html)
        var title = document.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
            .substringBefore(" - playlist")
            .substringBefore(" | Spotify")
        var cover = document.selectFirst("meta[property=og:image]")?.attr("content").orEmpty()
        val tracks = mutableListOf<ImportedTrack>()

        val roots = embeddedJsonRoots(document)
        roots.forEach { root ->
            val entity = findPlaylistEntity(root) ?: return@forEach
            title = entity.optString("name").takeIf { it.isNotBlank() }
                ?: entity.optString("title").takeIf { it.isNotBlank() }
                ?: title
            cover = coverArtOf(entity).ifBlank { cover }
            val list = entity.optJSONArray("trackList") ?: return@forEach
            for (index in 0 until list.length()) {
                val item = list.optJSONObject(index) ?: continue
                val name = item.optString("title").ifBlank { item.optString("name") }
                if (name.isBlank()) continue
                tracks += ImportedTrack(
                    title = name,
                    artist = item.optString("subtitle").ifBlank { item.optString("artistName") }
                )
            }
        }

        if (tracks.isEmpty()) {
            document.select("a[href*=/track/]").forEach { anchor ->
                val label = anchor.text().trim()
                if (label.isNotBlank()) tracks += ImportedTrack(label, "")
            }
        }

        if (tracks.isEmpty()) {
            // Last resort: music:song metas only carry track URLs, so resolve titles via oEmbed.
            document.select("meta[property=music:song]")
                .mapNotNull { meta -> TRACK_ID.find(meta.attr("content"))?.groupValues?.getOrNull(1) }
                .distinct()
                .take(MAX_OEMBED_TRACKS)
                .forEach { trackId ->
                    runCatching { oembedTitle(trackId) }.getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?.let { tracks += ImportedTrack(it, "") }
                }
        }

        if (tracks.isEmpty()) {
            document.select("script[type=application/ld+json]").forEach { script ->
                val node = runCatching { JSONObject(script.data()) }.getOrNull() ?: return@forEach
                if (title.isBlank()) title = node.optString("name")
                node.optString("image").takeIf { it.startsWith("http") && cover.isBlank() }?.let { cover = it }
                collectRecordingTracks(node, tracks)
            }
        }

        val unique = tracks.distinctBy {
            it.title.lowercase() to it.artist.lowercase()
        }
        if (unique.isEmpty()) throw IllegalStateException(NO_TRACKS_MESSAGE)
        return ImportedPlaylist(
            title = title.ifBlank { "Spotify playlist" },
            coverUrl = cover,
            source = PlaylistSource.SPOTIFY,
            tracks = unique
        )
    }

    private fun parseEmbeddedState(document: Document, found: MutableMap<String, SpotifyPlaylistSummary>) {
        embeddedJsonRoots(document).forEach { root -> collectPlaylistSummaries(root, found) }
    }

    /** Both `<script id="__NEXT_DATA__">` and Base64 `<script id="initial-state">` payloads. */
    private fun embeddedJsonRoots(document: Document): List<JSONObject> {
        val roots = mutableListOf<JSONObject>()
        document.selectFirst("script#__NEXT_DATA__")?.data()?.let { raw ->
            runCatching { JSONObject(raw) }.getOrNull()?.let(roots::add)
        }
        document.selectFirst("script#initial-state")?.data()?.let { raw ->
            decodeInitialState(raw)?.let(roots::add)
        }
        return roots
    }

    private fun decodeInitialState(raw: String): JSONObject? {
        val trimmed = raw.trim()
        runCatching { JSONObject(trimmed) }.getOrNull()?.let { return it }
        val decoded = runCatching {
            String(Base64.decode(trimmed, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull() ?: return null
        return runCatching { JSONObject(decoded) }.getOrNull()
    }

    private fun oembedTitle(trackId: String): String? {
        val request = Request.Builder()
            .url("https://open.spotify.com/oembed?url=https://open.spotify.com/track/$trackId")
            .header("User-Agent", DESKTOP_CHROME_UA)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return runCatching {
                JSONObject(response.body?.string().orEmpty()).optString("title")
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    // endregion

    // region JSON helpers

    /** Walks the embed JSON until it finds the playlist entity holding `trackList`. */
    private fun findPlaylistEntity(value: Any?): JSONObject? {
        when (value) {
            is JSONObject -> {
                if (value.has("trackList")) return value
                val keys = value.keys()
                while (keys.hasNext()) {
                    findPlaylistEntity(value.opt(keys.next()))?.let { return it }
                }
            }
            is JSONArray -> for (index in 0 until value.length()) {
                findPlaylistEntity(value.opt(index))?.let { return it }
            }
        }
        return null
    }

    private fun coverArtOf(entity: JSONObject): String {
        val candidates = listOf(
            entity.optJSONObject("coverArt")?.optJSONArray("sources"),
            entity.optJSONObject("visualIdentity")?.optJSONArray("image"),
            entity.optJSONArray("images")
        )
        candidates.forEach { sources ->
            if (sources != null && sources.length() > 0) {
                val last = sources.optJSONObject(sources.length() - 1)
                last?.optString("url")?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        return ""
    }

    private fun collectPlaylistSummaries(value: Any?, out: MutableMap<String, SpotifyPlaylistSummary>) {
        when (value) {
            is JSONObject -> {
                val uri = value.optString("uri")
                val name = value.optString("name")
                val id = when {
                    uri.startsWith("spotify:playlist:") -> uri.removePrefix("spotify:playlist:")
                    value.optString("type") == "playlist" && value.optString("id").isNotBlank() ->
                        value.optString("id")
                    else -> null
                }
                if (id != null && name.isNotBlank()) {
                    out.putIfAbsent(
                        id,
                        SpotifyPlaylistSummary(
                            id = id,
                            name = name,
                            subtitle = value.optString("subtitle"),
                            coverUrl = coverArtOf(value)
                        )
                    )
                }
                val keys = value.keys()
                while (keys.hasNext()) collectPlaylistSummaries(value.opt(keys.next()), out)
            }
            is JSONArray -> for (index in 0 until value.length()) {
                collectPlaylistSummaries(value.opt(index), out)
            }
        }
    }

    private fun collectRecordingTracks(value: Any?, out: MutableList<ImportedTrack>) {
        when (value) {
            is JSONObject -> {
                val type = value.optString("@type")
                val name = value.optString("name").takeIf { it.isNotBlank() }
                val artist = artistOf(value.opt("byArtist"))
                if (type == "MusicRecording" || (name != null && artist.isNotBlank() && !value.has("track"))) {
                    if (name != null) out += ImportedTrack(name, artist)
                    return
                }
                val keys = value.keys()
                while (keys.hasNext()) collectRecordingTracks(value.opt(keys.next()), out)
            }
            is JSONArray -> for (index in 0 until value.length()) collectRecordingTracks(value.opt(index), out)
        }
    }

    private fun artistOf(value: Any?): String = when (value) {
        is JSONObject -> value.optString("name")
        is JSONArray -> (0 until value.length()).mapNotNull { index ->
            (value.opt(index) as? JSONObject)?.optString("name")?.takeIf { it.isNotBlank() }
        }.joinToString(", ")
        is String -> value
        else -> ""
    }

    private fun joinArtists(array: JSONArray?): String {
        if (array == null) return ""
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.optString("name")?.takeIf { it.isNotBlank() }
        }.joinToString(", ")
    }

    private fun firstImageUrl(images: JSONArray?): String {
        if (images == null || images.length() == 0) return ""
        return images.optJSONObject(0)?.optString("url").orEmpty()
    }

    // endregion

    companion object {
        private val PLAYLIST_ID = Regex("playlist[/:]([A-Za-z0-9]+)", RegexOption.IGNORE_CASE)
        private val PUBLIC_TARGET = Regex("(playlist|album|artist)[/:]([A-Za-z0-9]+)", RegexOption.IGNORE_CASE)
        private val USER_ID = Regex("/user/([^/?#]+)", RegexOption.IGNORE_CASE)
        private val TRACK_ID = Regex("/track/([A-Za-z0-9]+)", RegexOption.IGNORE_CASE)
        private val PUBLIC_TYPES = setOf("playlist", "album", "artist")
        private const val MAX_PAGES = 20
        private const val MAX_OEMBED_TRACKS = 25
        private const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val PRIVATE_PLAYLIST_MESSAGE =
            "This Spotify playlist is private or unavailable. Open it in Spotify, tap Share → Copy link, and make sure it is public."
        private const val PRIVATE_PROFILE_MESSAGE =
            "This Spotify profile is private or unavailable. Make sure your profile and playlists are public."
        private const val NO_PLAYLISTS_MESSAGE =
            "No public playlists could be read from this profile. Spotify hides profile playlists from signed-out visitors: sign in under Import Private Playlists, or paste a specific playlist link."
        private const val NO_TRACKS_MESSAGE =
            "No tracks were found. This playlist may be private or empty. Use Share → Copy link on a public playlist."
    }
}
