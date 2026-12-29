package com.example.musifly.playback

import com.example.musifly.data.LibraryTrackEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackDiagnosticsTest {
    private val track = LibraryTrackEntity("selected", "Selected song", "Artist")

    @After fun cleanup() {
        PlaybackDiagnostics.setPendingTrack(null)
        PlaybackDiagnostics.setBuffering(false)
    }

    @Test fun keepsSelectionUntilServiceAndControllerConfirm() {
        PlaybackDiagnostics.setPendingTrack(track)
        PlaybackDiagnostics.confirmPendingTrack("previous", true)
        PlaybackDiagnostics.confirmPendingTrack(track.trackId, false)
        assertEquals(track, PlaybackDiagnostics.pendingTrack.value)
        PlaybackDiagnostics.markPendingSubmitted(track.trackId)
        PlaybackDiagnostics.confirmPendingTrack(track.trackId, true)
        assertEquals(track, PlaybackDiagnostics.pendingTrack.value)
        PlaybackDiagnostics.confirmPendingTrack(track.trackId, false)
        assertNull(PlaybackDiagnostics.pendingTrack.value)
    }

    @Test fun staleFailureDoesNotDismissNewSelection() {
        PlaybackDiagnostics.setPendingTrack(track)
        PlaybackDiagnostics.abandonPendingTrack("previous")
        assertEquals(track, PlaybackDiagnostics.pendingTrack.value)
        PlaybackDiagnostics.abandonPendingTrack(track.trackId)
        assertNull(PlaybackDiagnostics.pendingTrack.value)
    }

    @Test fun failureUsesFriendlyMessage() {
        PlaybackDiagnostics.publishPlaybackFailure()
        assertEquals("Track unavailable — tap to retry", PlaybackDiagnostics.error.value)
        PlaybackDiagnostics.clear()
        assertNull(PlaybackDiagnostics.error.value)
    }
}
