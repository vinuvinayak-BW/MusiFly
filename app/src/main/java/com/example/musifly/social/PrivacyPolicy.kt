package com.example.musifly.social

import com.example.musifly.data.ActivityAudience
import com.example.musifly.data.PlaylistVisibility

/** Result of evaluating privacy settings for a social event. Null means "do not record". */
data class ActivityDecision(
    val audience: ActivityAudience,
    val shared: Boolean
)

/**
 * Pure privacy gating rules. Keeping these functions free of Android dependencies makes them
 * straightforward to test and to reuse from the playback service, collaboration repo and jam hub.
 */
object PrivacyPolicy {
    fun playbackDecision(privacy: PrivacyPreferences, now: Long = System.currentTimeMillis()): ActivityDecision? {
        if (privacy.isPrivateActive(now)) return null
        if (!privacy.listeningHistorySharing) return null
        val audience = when (privacy.nowPlayingAudience) {
            NowPlayingAudience.NO_ONE -> return null
            NowPlayingAudience.FRIENDS -> ActivityAudience.FRIENDS
            NowPlayingAudience.EVERYONE -> ActivityAudience.PUBLIC
        }
        return if (privacy.appearOnline) ActivityDecision(audience, shared = true)
        else ActivityDecision(ActivityAudience.ONLY_ME, shared = false)
    }

    fun playlistDecision(
        privacy: PrivacyPreferences,
        visibility: PlaylistVisibility,
        now: Long = System.currentTimeMillis()
    ): ActivityDecision? {
        if (privacy.isPrivateActive(now)) return null
        if (!privacy.playlistActivitySharing || !privacy.appearOnline) {
            return ActivityDecision(ActivityAudience.ONLY_ME, shared = false)
        }
        return when (visibility) {
            PlaylistVisibility.PUBLIC -> ActivityDecision(ActivityAudience.PUBLIC, shared = true)
            PlaylistVisibility.UNLISTED -> ActivityDecision(ActivityAudience.FRIENDS, shared = true)
            PlaylistVisibility.PRIVATE -> ActivityDecision(ActivityAudience.ONLY_ME, shared = false)
        }
    }

    fun jamDecision(
        privacy: PrivacyPreferences,
        jamVisibility: PlaylistVisibility,
        now: Long = System.currentTimeMillis()
    ): ActivityDecision? {
        if (privacy.isPrivateActive(now)) return null
        if (!privacy.jamActivitySharing || !privacy.appearOnline) {
            return ActivityDecision(ActivityAudience.ONLY_ME, shared = false)
        }
        return when (jamVisibility) {
            PlaylistVisibility.PUBLIC -> ActivityDecision(ActivityAudience.PUBLIC, shared = true)
            PlaylistVisibility.UNLISTED -> ActivityDecision(ActivityAudience.FRIENDS, shared = true)
            PlaylistVisibility.PRIVATE -> ActivityDecision(ActivityAudience.ONLY_ME, shared = false)
        }
    }

    fun canAcceptCollaborationInvite(privacy: PrivacyPreferences): Boolean = privacy.allowCollaborationInvites

    fun canAcceptJamInvite(privacy: PrivacyPreferences, now: Long = System.currentTimeMillis()): Boolean =
        privacy.allowJamInvites && !privacy.isPrivateActive(now)
}
