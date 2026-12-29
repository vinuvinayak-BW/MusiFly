package com.example.musifly.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession

/** Owns both playback decks while the session exposes only the active deck. */
@androidx.annotation.OptIn(UnstableApi::class)
class DualExoPlayerManager(
    primary: ExoPlayer,
    secondary: ExoPlayer,
    primarySelector: DefaultTrackSelector,
    secondarySelector: DefaultTrackSelector
) {
    var primaryPlayer: ExoPlayer = primary
        private set
    var secondaryPlayer: ExoPlayer = secondary
        private set
    var primaryTrackSelector: DefaultTrackSelector = primarySelector
        private set
    var secondaryTrackSelector: DefaultTrackSelector = secondarySelector
        private set

    fun promoteSecondary(session: MediaSession): ExoPlayer {
        val oldPrimary = primaryPlayer
        primaryPlayer = secondaryPlayer
        secondaryPlayer = oldPrimary
        val oldSelector = primaryTrackSelector
        primaryTrackSelector = secondaryTrackSelector
        secondaryTrackSelector = oldSelector
        session.setPlayer(primaryPlayer)
        return oldPrimary
    }
}
