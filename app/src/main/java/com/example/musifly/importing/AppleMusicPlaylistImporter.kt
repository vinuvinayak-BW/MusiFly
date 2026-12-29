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
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Imports a public Apple Music playlist by reading its public web page and extracting the
 * embedded JSON-LD (MusicPlaylist / MusicRecording) metadata. No developer token is needed.
 */
class AppleMusicPlaylistImporter {
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun import(url: String): ImportedPlaylist = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("https://") && "music.apple.com" in cleanUrl) {
            "Paste a public music.apple.com playlist link."
        }
        try {
            val request = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", ExtractorDownloader.USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw AppErrors.HttpStatusException(
                        response.code,
                        "Apple Music returned HTTP ${response.code}."
                    )
                }
                val html = response.body?.string().orEmpty()
                val document = Jsoup.parse(html, cleanUrl)

                var title = ""
                var cover = document.selectFirst("meta[property=og:image]")?.attr("content").orEmpty()
                val tracks = mutableListOf<ImportedTrack>()

                document.select("script[type=application/ld+json]").forEach { script ->
                    parseJsonLd(script.data()) { node ->
                        if (title.isBlank()) title = playlistName(node).orEmpty()
                        if (cover.isBlank()) cover = node.optString("image").takeIf { it.startsWith("http") }.orEmpty()
                        collectTracks(node, tracks)
                    }
                }

                if (title.isBlank()) {
                    title = document.selectFirst("meta[property=og:title]")?.attr("content")
                        ?.substringBefore(" - ")
                        ?: document.title().substringBefore(" - ")
                }
                val unique = tracks.distinctBy {
                    it.title.lowercase(Locale.ROOT) to it.artist.lowercase(Locale.ROOT)
                }
                if (unique.isEmpty()) {
                    throw IllegalStateException("No tracks were found on that Apple Music page. Make sure the playlist is public.")
                }
                ImportedPlaylist(
                    title = title.ifBlank { "Apple Music playlist" },
                    coverUrl = cover,
                    source = PlaylistSource.APPLE_MUSIC,
                    tracks = unique,
                    playlistId = cleanUrl
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "AppleMusicPlaylistImporter")
            val message = AppErrors.friendlyMessage(
                error,
                "Could not read that Apple Music playlist. Check the link and your connection, then try again."
            )
            if (error is IllegalStateException && error.message == message) throw error
            throw IllegalStateException(message, error)
        }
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
        val type = node.optString("@type")
        val name = node.optString("name").takeIf { it.isNotBlank() }
        if (type == "MusicPlaylist" && name != null) return name
        val keys = node.keys()
        while (keys.hasNext()) {
            val child = node.opt(keys.next())
            when (child) {
                is JSONObject -> playlistName(child)?.let { return it }
                is JSONArray -> for (index in 0 until child.length()) {
                    (child.opt(index) as? JSONObject)?.let { item -> playlistName(item)?.let { return it } }
                }
            }
        }
        return null
    }

    private fun collectTracks(value: Any?, out: MutableList<ImportedTrack>) {
        when (value) {
            is JSONObject -> {
                val type = value.optString("@type")
                val name = value.optString("name").takeIf { it.isNotBlank() }
                val artist = artistOf(value.opt("byArtist"))
                val isRecording = type == "MusicRecording" ||
                    (name != null && artist.isNotBlank() && !value.has("track"))
                if (isRecording && name != null) {
                    out += ImportedTrack(name, artist)
                    return
                }
                val keys = value.keys()
                while (keys.hasNext()) collectTracks(value.opt(keys.next()), out)
            }
            is JSONArray -> for (index in 0 until value.length()) collectTracks(value.opt(index), out)
        }
    }

    private fun artistOf(value: Any?): String = when (value) {
        is JSONObject -> value.optString("name")
        is JSONArray -> buildList {
            for (index in 0 until value.length()) {
                when (val item = value.opt(index)) {
                    is JSONObject -> item.optString("name").takeIf { it.isNotBlank() }?.let(::add)
                    is String -> item.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.joinToString(", ")
        is String -> value
        else -> ""
    }
}
