package com.example.musifly.streaming

import java.util.Locale

/** Normalizes display metadata without changing the source URL used for playback. */
internal object YouTubeSearchMetadata {
    private val videoTag = Regex(
        """(?i)[(\[]\s*(?:lyrics?|lyric\s+video|lyrics\s+video|official\s+(?:audio|(?:music\s+)?video)|visualizer)\s*[)\]]"""
    )
    private val trailingTag = Regex("""(?i)\s*[-–—]\s*(?:lyrics?|lyric\s+video|official\s+(?:audio|(?:music\s+)?video)|visualizer)\s*$""")
    private val artistSeparator = Regex("""\s+[-–—]\s+""")
    private val wordPattern = Regex("""[\p{L}\p{N}]+""")
    private val videoId = Regex("""(?:[?&]v=|youtu\.be/|youtube\.com/(?:shorts|embed)/)([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE)

    fun clean(title: String, uploader: String): Pair<String, String> {
        val stripped = title.replace(videoTag, " ").replace(trailingTag, "")
            .replace(Regex("""\s+"""), " ").trim()
        val parts = stripped.split(artistSeparator, limit = 2)
        return if (parts.size == 2 && parts.all { it.isNotBlank() }) {
            parts[1].trim() to parts[0].trim()
        } else {
            stripped.ifBlank { title.trim() } to uploader.trim()
        }
    }

    fun words(value: String): List<String> =
        wordPattern.findAll(value.lowercase(Locale.ROOT)).map { it.value }.toList()

    private fun normalized(value: String): String = words(value).joinToString(" ")
    private fun normalizedArtist(value: String): String = normalized(value)
        .removeSuffix(" topic").removeSuffix("vevo").trim()

    fun isRelevant(track: SearchResultTrack, query: String): Boolean {
        val terms = words(query).distinct()
        if (terms.isEmpty()) return false
        val metadata = words("${track.title} ${track.artist}").toSet()
        val matches = terms.count { it in metadata }
        return matches * 5 >= terms.size * 3
    }

    fun distinct(tracks: List<SearchResultTrack>): List<SearchResultTrack> {
        val urls = mutableSetOf<String>()
        val accepted = mutableListOf<SearchResultTrack>()
        for (track in tracks) {
            val id = videoId.find(track.sourceUrl)?.groupValues?.getOrNull(1)
            val urlKey = id?.let { "youtube:$it" } ?: track.sourceUrl.trim().takeIf { it.isNotEmpty() }
            if (urlKey != null && urlKey in urls) continue
            val title = normalized(track.title)
            val artist = normalizedArtist(track.artist)
            val duplicate = title.isNotEmpty() && accepted.any { previous ->
                val previousArtist = normalizedArtist(previous.artist)
                normalized(previous.title) == title &&
                    (previousArtist == artist || previousArtist.isEmpty() || artist.isEmpty())
            }
            if (duplicate) continue
            if (urlKey != null) urls.add(urlKey)
            accepted.add(track)
        }
        return accepted
    }
}
