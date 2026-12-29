package com.example.musifly.streaming

import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.RecentSearchEntity
import com.example.musifly.data.RecentSearchDao
import com.example.musifly.data.SearchLyricIndexEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.security.MessageDigest

data class SearchResultTrack(
    val title: String,
    val artist: String,
    val sourceUrl: String,
    val artworkUrl: String = "",
    val durationMs: Long = 0,
    val platform: String
) {
    val id: String get() = MessageDigest.getInstance("SHA-256")
        .digest(("$platform:${sourceUrl.ifBlank { "$title|$artist" }}").toByteArray())
        .joinToString("") { "%02x".format(it) }

    fun libraryTrack() = LibraryTrackEntity(
        trackId = id, trackName = title, artistNames = artist,
        sourceUrl = sourceUrl, sourcePlatform = platform, artworkUrl = artworkUrl
    )

    fun recent() = RecentSearchEntity(
        id = "track:$id", kind = "track", query = "", title = title, artist = artist,
        sourceUrl = sourceUrl, artworkUrl = artworkUrl, platform = platform, durationMs = durationMs,
        updatedAtMs = System.currentTimeMillis()
    )
}

/** Searches catalog metadata only. Playback resolves a stream after the user selects a result. */
class CatalogSearchRepository(private val local: RecentSearchDao) {
    private companion object {
        const val MAX_SONG_DURATION_MS = 15 * 60 * 1_000L
    }
    private data class SourceResult(val tracks: List<SearchResultTrack>, val failed: Boolean = false)

    suspend fun search(query: String): List<SearchResultTrack> = supervisorScope {
        val term = query.trim()
        if (term.isEmpty()) return@supervisorScope emptyList()
        val saavn = async { source { searchSaavn(term) } }
        val youtube = async { source { searchYouTube(term) } }
        val lyrics = async { source { searchLyricKeywords(term) } }
        val lyricVideoSearch = if (YouTubeSearchMetadata.words(term).size >= 3) {
            async { source { searchYouTube("$term lyrics") } }
        } else null
        val saavnResult = saavn.await()
        val youtubeResult = youtube.await()
        val a = saavnResult.tracks
        val b = youtubeResult.tracks
        val c = lyrics.await().tracks
        val relevantCount = YouTubeSearchMetadata.distinct(a + b)
            .count { YouTubeSearchMetadata.isRelevant(it, term) }
        val lyricVideos = lyricVideoSearch?.await()
            ?: if (relevantCount < 3) source { searchYouTube("$term lyrics") } else SourceResult(emptyList())
        if (saavnResult.failed && youtubeResult.failed && lyricVideos.failed && c.isEmpty()) {
            throw IllegalStateException("Catalog search is unavailable")
        }
        val d = lyricVideos.tracks
        val merged = (0 until maxOf(a.size, b.size, c.size, d.size)).flatMap { i ->
            listOfNotNull(a.getOrNull(i), b.getOrNull(i), d.getOrNull(i), c.getOrNull(i))
        }
        YouTubeSearchMetadata.distinct(merged.filter { it.durationMs <= MAX_SONG_DURATION_MS }).take(20)
    }

    private suspend fun source(block: suspend () -> List<SearchResultTrack>): SourceResult =
        try {
            val tracks = withTimeoutOrNull(12_000) { block() }
            SourceResult(tracks.orEmpty(), failed = tracks == null)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            SourceResult(emptyList(), failed = true)
        }

    private suspend fun searchSaavn(query: String): List<SearchResultTrack> = runInterruptible(Dispatchers.IO) {
        val url = "https://www.jiosaavn.com/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("__call", "search.getResults")
            .addQueryParameter("_format", "json")
            .addQueryParameter("_marker", "0")
            .addQueryParameter("cc", "in")
            .addQueryParameter("q", query)
            .addQueryParameter("n", "20").build()
        val request = Request.Builder().url(url).header("User-Agent", ExtractorDownloader.USER_AGENT).build()
        StreamResolverRepository.streamClient.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Catalog search HTTP ${response.code}" }
            val root = org.json.JSONObject(response.body?.string().orEmpty())
            val rows = root.optJSONArray("results") ?: JSONArray()
            (0 until rows.length()).mapNotNull { index ->
                val row = rows.optJSONObject(index) ?: return@mapNotNull null
                val title = row.optString("title").ifBlank { row.optString("song") }
                val source = row.optString("perma_url")
                if (title.isBlank() || source.isBlank()) return@mapNotNull null
                val info = row.optJSONObject("more_info")
                val image = row.opt("image")
                val artwork = when (image) {
                    is String -> image
                    is JSONArray -> image.optJSONObject(image.length() - 1)?.optString("link").orEmpty()
                    else -> ""
                }
                val artist = row.optString("singers").ifBlank { info?.optString("music").orEmpty() }
                SearchResultTrack(
                    title = android.text.Html.fromHtml(title, android.text.Html.FROM_HTML_MODE_LEGACY).toString(),
                    artist = android.text.Html.fromHtml(artist, android.text.Html.FROM_HTML_MODE_LEGACY).toString(),
                    sourceUrl = source, artworkUrl = artwork,
                    durationMs = (info?.optLong("duration")?.takeIf { it > 0 } ?: row.optLong("duration")) * 1000,
                    platform = "JIOSAAVN"
                )
            }
        }
    }

    private suspend fun searchYouTube(query: String): List<SearchResultTrack> = runInterruptible(Dispatchers.IO) {
        ExtractorBootstrap.ensureInitialized()
        val service = ServiceList.YouTube
        val extractor = service.getSearchExtractor(service.getSearchQHFactory().fromQuery(query))
        extractor.fetchPage()
        extractor.initialPage.items.orEmpty().filterIsInstance<StreamInfoItem>()
            .filter { it.duration in 1L..(MAX_SONG_DURATION_MS / 1000) && it.url.isNotBlank() }.take(20).map { item ->
                val (title, artist) = YouTubeSearchMetadata.clean(item.name, item.uploaderName.orEmpty())
                SearchResultTrack(title, artist, item.url,
                    thumbnailUrl(item).orEmpty(),
                    item.duration * 1000, "YOUTUBE_MUSIC")
            }
    }

    private suspend fun searchLyricKeywords(query: String): List<SearchResultTrack> {
        val words = lyricTokens(query)
        val first = words.firstOrNull() ?: return emptyList()
        return local.findIndexedLyrics("%|$first|%").filter { entry ->
            words.all { entry.tokens.contains("|$it|") }
        }.map { SearchResultTrack(it.title, it.artist, it.sourceUrl, durationMs = it.durationMs, platform = it.platform) }
    }

    suspend fun indexLyrics(track: SearchResultTrack, lyrics: String) {
        val words = lyricTokens(lyrics.replace(Regex("\\[[0-9:.]+]"), " "))
        if (words.isEmpty()) return
        local.indexLyrics(SearchLyricIndexEntity(
            track.id, track.title, track.artist, track.sourceUrl, track.platform,
            track.durationMs, words.joinToString("|", prefix = "|", postfix = "|"),
            System.currentTimeMillis()
        ))
        local.trimLyricIndex()
    }

    private fun lyricTokens(text: String): List<String> =
        Regex("[\\p{L}\\p{N}]+").findAll(text.lowercase())
            .map { it.value }.filter { it.length > 1 }.distinct().map { word ->
                MessageDigest.getInstance("SHA-256").digest(word.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }.toList()
}
