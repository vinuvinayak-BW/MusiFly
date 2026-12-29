package com.example.musifly.playback

/**
 * Stable playback keys shared between the Media3 service and the Compose UI.
 *
 * Keeping them outside [com.example.musifly.MusicPlaybackService] means screens can use
 * them without opting into Media3's `@UnstableApi`.
 */
object PlaybackKeys {
    const val SAMPLE_PLAYLIST_ID = "demo-playlist"
    const val EXTRA_TRACK_ID = "com.example.musifly.TRACK_ID"
    const val EXTRA_PLAYLIST_ID = "com.example.musifly.PLAYLIST_ID"
    const val EXTRA_PLAYLIST_NAME = "com.example.musifly.PLAYLIST_NAME"
}
