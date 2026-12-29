package com.example.musifly.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

fun interface SmartShuffleRecommender {
    suspend fun recommend(current: MediaItem, queue: List<MediaItem>): List<MediaItem>
}

/** Offline fallback catalog. Replace with a personalized recommendation API without changing queue/UI code. */
private val recommendationCatalog: List<MediaItem> = listOf(
    MediaItem.Builder()
        .setMediaId("soundhelix-3")
        .setUri("https://www.soundhelix.com/examples/mp3/SoundHelix-Song-3.mp3")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("SoundHelix Song 3")
                .setArtist("SoundHelix")
                .setIsPlayable(true)
                .build()
        )
        .build(),
    MediaItem.Builder()
        .setMediaId("soundhelix-4")
        .setUri("https://www.soundhelix.com/examples/mp3/SoundHelix-Song-4.mp3")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("SoundHelix Song 4")
                .setArtist("SoundHelix")
                .setIsPlayable(true)
                .build()
        )
        .build()
)

class LocalSmartShuffleRecommender : SmartShuffleRecommender {
    override suspend fun recommend(current: MediaItem, queue: List<MediaItem>): List<MediaItem> {
        val existingIds = queue.mapTo(mutableSetOf()) { it.mediaId }
        val currentArtist = current.mediaMetadata.artist?.toString()?.lowercase().orEmpty()
        return recommendationCatalog
            .filterNot { it.mediaId in existingIds }
            .sortedByDescending { candidate ->
                val artist = candidate.mediaMetadata.artist?.toString()?.lowercase().orEmpty()
                if (artist == currentArtist && artist.isNotBlank()) 1 else 0
            }
    }
}
