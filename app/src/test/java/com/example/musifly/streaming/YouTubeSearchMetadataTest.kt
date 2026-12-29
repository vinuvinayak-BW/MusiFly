package com.example.musifly.streaming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeSearchMetadataTest {
    @Test fun cleansVideoTagsAndSeparatesArtist() {
        assertEquals(
            "Night Drive" to "Example Artist",
            YouTubeSearchMetadata.clean("Example Artist - Night Drive (Official Audio) [Lyric Video]", "Channel")
        )
        assertEquals("Night Drive" to "Channel", YouTubeSearchMetadata.clean("Night Drive (Visualizer)", "Channel"))
        assertEquals("Night Drive" to "Channel", YouTubeSearchMetadata.clean("Night Drive (Lyrics)", "Channel"))
    }

    @Test fun deduplicatesVideoUrlsAndMatchingSongs() {
        val video = SearchResultTrack("Night Drive", "Example Artist", "https://www.youtube.com/watch?v=abcdefghijk", platform = "YOUTUBE_MUSIC")
        val sameVideo = video.copy(sourceUrl = "https://youtu.be/abcdefghijk")
        val catalog = video.copy(sourceUrl = "https://example.test/song", platform = "JIOSAAVN")
        val differentArtist = catalog.copy(artist = "Another Artist", sourceUrl = "https://example.test/other")
        assertEquals(listOf(video, differentArtist), YouTubeSearchMetadata.distinct(listOf(video, sameVideo, catalog, differentArtist)))
    }

    @Test fun countsRelevantMetadata() {
        val track = SearchResultTrack("Night Drive", "Example Artist", "", platform = "JIOSAAVN")
        assertTrue(YouTubeSearchMetadata.isRelevant(track, "night drive"))
        assertFalse(YouTubeSearchMetadata.isRelevant(track, "a distant lyric phrase"))
    }
}
