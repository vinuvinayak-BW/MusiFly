package com.example.musifly.social

import com.example.musifly.data.ActivityAudience
import com.example.musifly.data.PlaylistVisibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyPolicyTest {
    private val now = 1_000_000L

    @Test
    fun `private session is active without an expiry until turned off`() {
        val prefs = PrivacyPreferences(privateListening = true, privateSessionEndsAtEpochMs = null)
        assertTrue(prefs.isPrivateActive(now))
    }

    @Test
    fun `private session expires at its deadline`() {
        val active = PrivacyPreferences(privateListening = true, privateSessionEndsAtEpochMs = now + 1)
        val expired = PrivacyPreferences(privateListening = true, privateSessionEndsAtEpochMs = now)
        assertTrue(active.isPrivateActive(now))
        assertFalse(expired.isPrivateActive(now))
    }

    @Test
    fun `private session is inactive when toggle is off even with future deadline`() {
        val prefs = PrivacyPreferences(privateListening = false, privateSessionEndsAtEpochMs = now + 60_000)
        assertFalse(prefs.isPrivateActive(now))
    }

    @Test
    fun `playback is never recorded during an active private session`() {
        val prefs = PrivacyPreferences(
            privateListening = true,
            privateSessionEndsAtEpochMs = now + 60_000,
            listeningHistorySharing = true,
            nowPlayingAudience = NowPlayingAudience.EVERYONE
        )
        assertNull(PrivacyPolicy.playbackDecision(prefs, now))
    }

    @Test
    fun `playback is recorded again once private session expires`() {
        val prefs = PrivacyPreferences(
            privateListening = true,
            privateSessionEndsAtEpochMs = now - 1,
            listeningHistorySharing = true,
            nowPlayingAudience = NowPlayingAudience.FRIENDS
        )
        assertEquals(ActivityDecision(ActivityAudience.FRIENDS, shared = true), PrivacyPolicy.playbackDecision(prefs, now))
    }

    @Test
    fun `playback history toggle off skips recording`() {
        val prefs = PrivacyPreferences(listeningHistorySharing = false, nowPlayingAudience = NowPlayingAudience.FRIENDS)
        assertNull(PrivacyPolicy.playbackDecision(prefs, now))
    }

    @Test
    fun `now playing audience no one skips recording`() {
        val prefs = PrivacyPreferences(listeningHistorySharing = true, nowPlayingAudience = NowPlayingAudience.NO_ONE)
        assertNull(PrivacyPolicy.playbackDecision(prefs, now))
    }

    @Test
    fun `now playing audience everyone shares publicly`() {
        val prefs = PrivacyPreferences(listeningHistorySharing = true, nowPlayingAudience = NowPlayingAudience.EVERYONE)
        assertEquals(ActivityDecision(ActivityAudience.PUBLIC, shared = true), PrivacyPolicy.playbackDecision(prefs, now))
    }

    @Test
    fun `appearing offline keeps playback local only`() {
        val prefs = PrivacyPreferences(
            listeningHistorySharing = true,
            nowPlayingAudience = NowPlayingAudience.EVERYONE,
            appearOnline = false
        )
        assertEquals(ActivityDecision(ActivityAudience.ONLY_ME, shared = false), PrivacyPolicy.playbackDecision(prefs, now))
    }

    @Test
    fun `playlist activity follows playlist visibility when sharing is on`() {
        val prefs = PrivacyPreferences(appearOnline = true, playlistActivitySharing = true)
        assertEquals(
            ActivityDecision(ActivityAudience.PUBLIC, shared = true),
            PrivacyPolicy.playlistDecision(prefs, PlaylistVisibility.PUBLIC, now)
        )
        assertEquals(
            ActivityDecision(ActivityAudience.FRIENDS, shared = true),
            PrivacyPolicy.playlistDecision(prefs, PlaylistVisibility.UNLISTED, now)
        )
        assertEquals(
            ActivityDecision(ActivityAudience.ONLY_ME, shared = false),
            PrivacyPolicy.playlistDecision(prefs, PlaylistVisibility.PRIVATE, now)
        )
    }

    @Test
    fun `playlist sharing toggle off or private session hides activity from others`() {
        val sharingOff = PrivacyPreferences(playlistActivitySharing = false)
        assertEquals(
            ActivityDecision(ActivityAudience.ONLY_ME, shared = false),
            PrivacyPolicy.playlistDecision(sharingOff, PlaylistVisibility.PUBLIC, now)
        )
        val privateActive = PrivacyPreferences(
            privateListening = true,
            privateSessionEndsAtEpochMs = now + 60_000
        )
        assertNull(PrivacyPolicy.playlistDecision(privateActive, PlaylistVisibility.PUBLIC, now))
    }

    @Test
    fun `jam activity follows jam visibility and sharing toggles`() {
        val prefs = PrivacyPreferences(appearOnline = true, jamActivitySharing = true)
        assertEquals(
            ActivityDecision(ActivityAudience.PUBLIC, shared = true),
            PrivacyPolicy.jamDecision(prefs, PlaylistVisibility.PUBLIC, now)
        )
        assertEquals(
            ActivityDecision(ActivityAudience.FRIENDS, shared = true),
            PrivacyPolicy.jamDecision(prefs, PlaylistVisibility.UNLISTED, now)
        )
        assertEquals(
            ActivityDecision(ActivityAudience.ONLY_ME, shared = false),
            PrivacyPolicy.jamDecision(prefs, PlaylistVisibility.PRIVATE, now)
        )
        val sharingOff = prefs.copy(jamActivitySharing = false)
        assertEquals(
            ActivityDecision(ActivityAudience.ONLY_ME, shared = false),
            PrivacyPolicy.jamDecision(sharingOff, PlaylistVisibility.PUBLIC, now)
        )
    }

    @Test
    fun `jam invites are refused during private listening`() {
        val open = PrivacyPreferences(allowJamInvites = true)
        assertTrue(PrivacyPolicy.canAcceptJamInvite(open, now))
        val privateActive = PrivacyPreferences(
            allowJamInvites = true,
            privateListening = true,
            privateSessionEndsAtEpochMs = now + 60_000
        )
        assertFalse(PrivacyPolicy.canAcceptJamInvite(privateActive, now))
        val expired = privateActive.copy(privateSessionEndsAtEpochMs = now - 1)
        assertTrue(PrivacyPolicy.canAcceptJamInvite(expired, now))
        val disabled = PrivacyPreferences(allowJamInvites = false)
        assertFalse(PrivacyPolicy.canAcceptJamInvite(disabled, now))
    }

    @Test
    fun `collaboration invites follow their own toggle even in private mode`() {
        val enabled = PrivacyPreferences(allowCollaborationInvites = true, privateListening = true)
        assertTrue(PrivacyPolicy.canAcceptCollaborationInvite(enabled))
        assertFalse(PrivacyPolicy.canAcceptCollaborationInvite(enabled.copy(allowCollaborationInvites = false)))
    }

    @Test
    fun `jam playback expected position advances only while playing`() {
        val playing = JamPlaybackState(
            currentEntryId = "entry-1",
            isPlaying = true,
            positionMs = 5_000L,
            updatedAtEpochMs = now - 2_500L
        )
        assertEquals(7_500L, playing.expectedPositionMs(now))

        val paused = playing.copy(isPlaying = false)
        assertEquals(5_000L, paused.expectedPositionMs(now))

        // A clock that appears to move backwards must not rewind the expected position.
        assertEquals(5_000L, playing.expectedPositionMs(now - 10_000L))

        // Default state is silent at zero.
        assertEquals(0L, JamPlaybackState().expectedPositionMs(now))
    }
}
