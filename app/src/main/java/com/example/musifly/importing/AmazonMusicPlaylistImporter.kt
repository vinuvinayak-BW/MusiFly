package com.example.musifly.importing

import com.example.musifly.AppErrors
import com.example.musifly.AppExceptionMonitor
import com.example.musifly.streaming.ExtractorDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Imports a shared Amazon Music playlist from any regional storefront
 * (music.amazon.com / .in / .co.uk / ...) by reading the public page HTML,
 * JSON-LD and embedded state. No API key is required.
 */
class AmazonMusicPlaylistImporter {
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun import(url: String): ImportedPlaylist = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("https://") && cleanUrl.contains("amazon.")) {
            "Paste a shared Amazon Music playlist link."
        }
        try {
            val request = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", ExtractorDownloader.USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403 || response.code == 404) {
                    throw IllegalStateException(PRIVATE_PLAYLIST_MESSAGE)
                }
                if (!response.isSuccessful) {
                    throw AppErrors.HttpStatusException(
                        response.code,
                        "Amazon Music returned HTTP ${response.code}."
                    )
                }
                val html = response.body?.string().orEmpty()
                parsePlaylist(Jsoup.parse(html, cleanUrl), cleanUrl)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "AmazonMusicPlaylistImporter")
            val message = AppErrors.friendlyMessage(
                error,
                "Could not read that Amazon Music playlist. Check the link and your connection, then try again."
            )
            if (error is IllegalStateException && error.message == message) throw error
            throw IllegalStateException(message, error)
        }
    }

    private fun parsePlaylist(document: Document, cleanUrl: String): ImportedPlaylist {
        var title = document.selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
        var cover = document.selectFirst("meta[property=og:image]")?.attr("content").orEmpty()
        val tracks = mutableListOf<ImportedTrack>()

        document.select("script[type=application/ld+json]").forEach { script ->
            parseJsonLd(script.data()) { node ->
                playlistName(node)?.let { name -> if (title.isBlank()) title = name }
                node.optString("image").takeIf { it.startsWith("http") && cover.isBlank() }
                    ?.let { cover = it }
                collectRecordingTracks(node, tracks)
            }
        }

        if (tracks.isEmpty()) {
            document.select("script").forEach { script ->
                val raw = script.data().trim()
                if (!raw.startsWith("{") && !raw.startsWith("[")) return@forEach
                runCatching { JSONObject(raw) }.getOrNull()?.let { collectEmbeddedTracks(it, tracks) }
                runCatching { JSONArray(raw) }.getOrNull()?.let { collectEmbeddedTracks(it, tracks) }
            }
        }

        if (tracks.isEmpty()) {
            // Amazon Music web components expose the track name/artist as attributes.
            document.select("music-image-row").forEach { row ->
                val name = row.attr("primary-text").ifBlank { row.attr("title") }
                if (name.isNotBlank()) tracks += ImportedTrack(name, row.attr("secondary-text"))
            }
        }

        val unique = tracks.distinctBy {
            it.title.lowercase(Locale.ROOT) to it.artist.lowercase(Locale.ROOT)
        }
        if (unique.isEmpty()) throw IllegalStateException(PRIVATE_PLAYLIST_MESSAGE)
        title = title.removeSuffix(" on Amazon Music").trim()
        return ImportedPlaylist(
            title = title.ifBlank { "Amazon Music playlist" },
            coverUrl = cover,
            source = PlaylistSource.AMAZON_MUSIC,
            tracks = unique,
            playlistId = cleanUrl
        )
    }

    private fun parseJsonLd(raw: String, onObject: (JSONObject) -> Unit) {
        val trimmed = raw.trim()
        runCatching {
            if (trimmed.startsWith("[")) {
                val array = JSONArray(trimmed)
                for (index in 0 until array.length()) {
                    (array.opt(index) as? JSONObject)?.let(onObject)
                }
            } else {
                JSONObject(trimmed).let(onObject)
            }
        }
    }

    private fun playlistName(node: JSONObject): String? {
        val name = node.optString("name").takeIf { it.isNotBlank() }
        if (node.optString("@type") == "MusicPlaylist" && name != null) return name
        val keys = node.keys()
        while (keys.hasNext()) {
            when (val child = node.opt(keys.next())) {
                is JSONObject -> playlistName(child)?.let { return it }
                is JSONArray -> for (index in 0 until child.length()) {
                    (child.opt(index) as? JSONObject)?.let { item ->
                        playlistName(item)?.let { return it }
                    }
                }
            }
        }
        return null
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

    private fun collectEmbeddedTracks(value: Any?, out: MutableList<ImportedTrack>) {
        when (value) {
            is JSONObject -> {
                val explicitTitle = value.optString("title").ifBlank { value.optString("trackName") }
                val artist = artistOf(
                    value.opt("artistName") ?: value.opt("artist") ?: value.opt("artists") ?: value.opt("byArtist")
                )
                val name = value.optString("name")
                val title = explicitTitle.ifBlank { name.takeIf { artist.isNotBlank() }.orEmpty() }
                if (title.isNotBlank()) out += ImportedTrack(title, artist)
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key !in TRACK_KEYS) collectEmbeddedTracks(value.opt(key), out)
                }
            }
            is JSONArray -> for (index in 0 until value.length()) collectEmbeddedTracks(value.opt(index), out)
        }
    }

    private fun artistOf(value: Any?): String = when (value) {
        is String -> value
        is JSONObject -> value.optString("name")
        is JSONArray -> buildList {
            for (index in 0 until value.length()) {
                when (val item = value.opt(index)) {
                    is JSONObject -> item.optString("name").takeIf { it.isNotBlank() }?.let(::add)
                    is String -> item.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.joinToString(", ")
        else -> ""
    }

    companion object {
        private val TRACK_KEYS = setOf("title", "trackName", "name", "artist", "artistName", "artists", "byArtist")
        private const val PRIVATE_PLAYLIST_MESSAGE =
            "This Amazon Music playlist is private or unavailable. Open it in Amazon Music, tap Share, and copy a public playlist link."
    }
}
