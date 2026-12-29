package com.example.musifly.social

import com.example.musifly.data.ActivityAudience
import com.example.musifly.data.ActivityType
import com.example.musifly.data.PlaylistVisibility
import com.example.musifly.data.SocialActivityDao
import com.example.musifly.data.SocialActivityEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Records social/activity events after applying the user's privacy controls.
 * Events that privacy settings disallow are simply not persisted, so private listening
 * sessions never leave a trace in the activity feed or listening history.
 */
class SocialActivityRepository(
    private val dao: SocialActivityDao,
    private val privacyRepository: PrivacySettingsRepository,
    private val profileRepository: UserProfileRepository,
    private val clock: () -> Long = System::currentTimeMillis
) {
    fun observeFeed(viewerId: String): Flow<List<SocialActivityEntity>> = dao.observeForViewer(viewerId)

    fun observeAll(): Flow<List<SocialActivityEntity>> = dao.observeAll()

    suspend fun recordPlayback(
        trackId: String?,
        title: String,
        artist: String,
        actor: UserProfile = profileRepository.current(),
        now: Long = clock()
    ): SocialActivityEntity? {
        val privacy = privacyRepository.current(now)
        val decision = PrivacyPolicy.playbackDecision(privacy, now) ?: return null
        val summary = if (artist.isBlank()) "Listening to $title" else "Listening to $title · $artist"
        return insert(actor, ActivityType.NOW_PLAYING, summary, decision, now, trackId = trackId)
    }

    suspend fun recordPlaylistActivity(
        type: ActivityType,
        summary: String,
        playlistId: String?,
        visibility: PlaylistVisibility,
        actor: UserProfile = profileRepository.current(),
        now: Long = clock()
    ): SocialActivityEntity? {
        val privacy = privacyRepository.current(now)
        val decision = PrivacyPolicy.playlistDecision(privacy, visibility, now) ?: return null
        return insert(actor, type, summary, decision, now, playlistId = playlistId)
    }

    suspend fun recordJamActivity(
        type: ActivityType,
        summary: String,
        jamId: String?,
        visibility: PlaylistVisibility,
        actor: UserProfile = profileRepository.current(),
        now: Long = clock()
    ): SocialActivityEntity? {
        val privacy = privacyRepository.current(now)
        val decision = PrivacyPolicy.jamDecision(privacy, visibility, now) ?: return null
        return insert(actor, type, summary, decision, now, jamId = jamId)
    }

    suspend fun delete(id: String) = dao.delete(id)

    suspend fun clearAll() = dao.deleteAll()

    private suspend fun insert(
        actor: UserProfile,
        type: ActivityType,
        summary: String,
        decision: ActivityDecision,
        now: Long,
        playlistId: String? = null,
        jamId: String? = null,
        trackId: String? = null
    ): SocialActivityEntity {
        val event = SocialActivityEntity(
            id = UUID.randomUUID().toString(),
            actorId = actor.userId,
            actorName = actor.displayName,
            type = type.name,
            summary = summary,
            playlistId = playlistId,
            jamId = jamId,
            trackId = trackId,
            audience = decision.audience.name,
            shared = decision.shared,
            createdAtEpochMs = now
        )
        dao.insert(event)
        return event
    }
}
