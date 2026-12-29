package com.example.musifly.social

import com.example.musifly.data.ActivityType
import com.example.musifly.data.CollaboratorRole
import com.example.musifly.data.CollaboratorStatus
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.PlaylistCollaboratorDao
import com.example.musifly.data.PlaylistCollaboratorEntity
import com.example.musifly.data.PlaylistTrackDao
import com.example.musifly.data.PlaylistTrackEntity
import com.example.musifly.data.PlaylistVisibility
import com.example.musifly.data.SocialPlaylistDao
import com.example.musifly.data.UserPlaylistEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import java.util.UUID

data class CollaborationEvent(
    val playlistId: String,
    val actorId: String,
    val actorName: String,
    val description: String,
    val timestampMs: Long = System.currentTimeMillis()
)

class CollaborationException(message: String) : IllegalStateException(message)

/**
 * Collaborative playlists: ownership, roles (owner/editor/viewer), per-playlist visibility,
 * co-editing operations and an event stream for live collaboration feedback.
 *
 * All mutations go through Room so every observer (including another local profile) sees
 * changes in real time. The event flow adds presence/activity feedback on top.
 */
class CollaborationRepository(
    private val playlistDao: SocialPlaylistDao,
    private val collaboratorDao: PlaylistCollaboratorDao,
    private val trackDao: PlaylistTrackDao,
    private val activityRepository: SocialActivityRepository,
    private val privacyRepository: PrivacySettingsRepository,
    private val profileRepository: UserProfileRepository,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _events = MutableSharedFlow<CollaborationEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<CollaborationEvent> = _events.asSharedFlow()

    fun observeAllPlaylists(): Flow<List<UserPlaylistEntity>> = playlistDao.observeAll()

    fun observePublicPlaylists(): Flow<List<UserPlaylistEntity>> = playlistDao.observePublic()

    fun observeShareablePlaylists(): Flow<List<UserPlaylistEntity>> = playlistDao.observeShareable()

    /** Playlists the given profile can see in their library: owned, collaborating on, or public. */
    fun observePlaylistsForUser(profile: UserProfile): Flow<List<UserPlaylistEntity>> =
        combine(playlistDao.observeAll(), collaboratorDao.observeActiveForUser(profile.userId)) { all, collaborations ->
            val collaboratorIds = collaborations.map { it.playlistId }.toSet()
            all.filter { playlist ->
                playlist.ownerId == profile.userId ||
                    playlist.id in collaboratorIds ||
                    playlist.visibilityValue == PlaylistVisibility.PUBLIC
            }
        }

    fun observePendingInvites(userId: String): Flow<List<PlaylistCollaboratorEntity>> =
        collaboratorDao.observePendingForUser(userId)

    fun observeTracks(playlistId: String): Flow<List<PlaylistTrackEntity>> = trackDao.observeTracks(playlistId)

    fun observeCollaborators(playlistId: String): Flow<List<PlaylistCollaboratorEntity>> =
        collaboratorDao.observeForPlaylist(playlistId)

    fun observePlaylist(playlistId: String): Flow<UserPlaylistEntity?> = playlistDao.observe(playlistId)

    suspend fun getPlaylist(playlistId: String): UserPlaylistEntity? = playlistDao.get(playlistId)

    suspend fun getCollaborators(playlistId: String): List<PlaylistCollaboratorEntity> =
        collaboratorDao.getForPlaylist(playlistId)

    suspend fun effectiveRole(playlistId: String, userId: String): CollaboratorRole? {
        val playlist = playlistDao.get(playlistId) ?: return null
        if (playlist.ownerId == userId) return CollaboratorRole.OWNER
        val collaborator = collaboratorDao.get(playlistId, userId) ?: return null
        return if (collaborator.statusValue == CollaboratorStatus.ACTIVE) collaborator.roleValue else null
    }

    suspend fun canEdit(playlistId: String, userId: String): Boolean {
        val role = effectiveRole(playlistId, userId) ?: return false
        return role == CollaboratorRole.OWNER || role == CollaboratorRole.EDITOR
    }

    /** Unlisted playlists are accessible when opened via a link (hasLink = true). */
    suspend fun canView(playlistId: String, userId: String, hasLink: Boolean = false): Boolean {
        val playlist = playlistDao.get(playlistId) ?: return false
        val role = effectiveRole(playlistId, userId)
        return when (playlist.visibilityValue) {
            PlaylistVisibility.PUBLIC -> true
            PlaylistVisibility.UNLISTED -> hasLink || role != null
            PlaylistVisibility.PRIVATE -> role != null
        }
    }

    suspend fun createPlaylist(
        name: String,
        description: String = "",
        visibility: PlaylistVisibility? = null,
        actor: UserProfile = profileRepository.current()
    ): UserPlaylistEntity {
        val cleanName = name.trim().ifEmpty { "Untitled playlist" }
        val now = clock()
        val chosenVisibility = visibility ?: privacyRepository.current(now).defaultPlaylistVisibility
        val playlist = UserPlaylistEntity(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            description = description.trim(),
            ownerId = actor.userId,
            ownerName = actor.displayName,
            visibility = chosenVisibility.name,
            updatedAtEpochMs = now,
            version = 1L
        )
        playlistDao.upsert(playlist)
        collaboratorDao.upsert(
            PlaylistCollaboratorEntity(
                playlistId = playlist.id,
                userId = actor.userId,
                displayName = actor.displayName,
                role = CollaboratorRole.OWNER.name,
                status = CollaboratorStatus.ACTIVE.name,
                invitedBy = actor.userId,
                joinedAtEpochMs = now
            )
        )
        activityRepository.recordPlaylistActivity(
            type = ActivityType.PLAYLIST_CREATED,
            summary = "${actor.displayName} created playlist \"$cleanName\"",
            playlistId = playlist.id,
            visibility = chosenVisibility,
            actor = actor,
            now = now
        )
        emit(playlist.id, actor, "created the playlist")
        return playlist
    }

    suspend fun renamePlaylist(playlistId: String, newName: String, actor: UserProfile = profileRepository.current()): Result<Unit> =
        runCatching {
            val clean = newName.trim().ifEmpty { throw CollaborationException("Playlist name cannot be empty.") }
            requireEditor(playlistId, actor.userId)
            val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
            playlistDao.upsert(playlist.copy(name = clean, updatedAtEpochMs = clock(), version = playlist.version + 1))
            activityRepository.recordPlaylistActivity(
                ActivityType.PLAYLIST_EDITED,
                "${actor.displayName} renamed playlist to \"$clean\"",
                playlistId,
                playlist.visibilityValue,
                actor,
                clock()
            )
            emit(playlistId, actor, "renamed the playlist to \"$clean\"")
        }

    suspend fun updateDescription(playlistId: String, description: String, actor: UserProfile = profileRepository.current()): Result<Unit> =
        runCatching {
            requireEditor(playlistId, actor.userId)
            val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
            playlistDao.upsert(playlist.copy(description = description.trim(), updatedAtEpochMs = clock(), version = playlist.version + 1))
            emit(playlistId, actor, "updated the description")
        }

    /** Only the owner may change visibility. */
    suspend fun setVisibility(playlistId: String, visibility: PlaylistVisibility, actor: UserProfile = profileRepository.current()): Result<Unit> =
        runCatching {
            val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
            if (playlist.ownerId != actor.userId) throw CollaborationException("Only the playlist owner can change visibility.")
            if (playlist.visibilityValue == visibility) return@runCatching
            val updated = playlist.copy(visibility = visibility.name, updatedAtEpochMs = clock(), version = playlist.version + 1)
            playlistDao.upsert(updated)
            activityRepository.recordPlaylistActivity(
                ActivityType.VISIBILITY_CHANGED,
                "${actor.displayName} changed \"${playlist.name}\" visibility to ${visibility.label}",
                playlistId,
                visibility,
                actor,
                clock()
            )
            emit(playlistId, actor, "changed visibility to ${visibility.label}")
        }

    suspend fun inviteCollaborator(
        playlistId: String,
        displayName: String,
        role: CollaboratorRole = CollaboratorRole.EDITOR,
        actor: UserProfile = profileRepository.current(),
        inviteeId: String = demoUserIdFor(displayName)
    ): Result<PlaylistCollaboratorEntity> = runCatching {
        val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
        if (playlist.ownerId != actor.userId) throw CollaborationException("Only the playlist owner can invite collaborators.")
        val cleanName = displayName.trim().ifEmpty { throw CollaborationException("Enter a collaborator name.") }
        if (inviteeId == playlist.ownerId) throw CollaborationException("The owner is already on this playlist.")
        if (role == CollaboratorRole.OWNER) throw CollaborationException("Ownership cannot be transferred by invite.")
        val now = clock()
        val collaborator = PlaylistCollaboratorEntity(
            playlistId = playlistId,
            userId = inviteeId,
            displayName = cleanName,
            role = role.name,
            status = CollaboratorStatus.ACTIVE.name,
            invitedBy = actor.userId,
            joinedAtEpochMs = now
        )
        collaboratorDao.upsert(collaborator)
        touch(playlist, now)
        activityRepository.recordPlaylistActivity(
            ActivityType.PLAYLIST_EDITED,
            "${actor.displayName} invited $cleanName as ${role.label}",
            playlistId,
            playlist.visibilityValue,
            actor,
            now
        )
        emit(playlistId, actor, "added $cleanName as ${role.label}")
        collaborator
    }

    /** Accepts a playlist invite link (musifly://playlist-invite/...). */
    suspend fun acceptInviteLink(
        playlistId: String,
        role: CollaboratorRole = CollaboratorRole.EDITOR,
        actor: UserProfile = profileRepository.current()
    ): Result<PlaylistCollaboratorEntity> = runCatching {
        val privacy = privacyRepository.current(clock())
        if (!PrivacyPolicy.canAcceptCollaborationInvite(privacy)) {
            throw CollaborationException("Collaboration invites are turned off in Privacy settings.")
        }
        val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("This playlist invite is no longer valid.")
        if (playlist.ownerId == actor.userId) throw CollaborationException("You already own this playlist.")
        val existing = collaboratorDao.get(playlistId, actor.userId)
        if (existing?.statusValue == CollaboratorStatus.ACTIVE) return@runCatching existing
        val inviteRole = if (role == CollaboratorRole.OWNER) CollaboratorRole.EDITOR else role
        val now = clock()
        val collaborator = PlaylistCollaboratorEntity(
            playlistId = playlistId,
            userId = actor.userId,
            displayName = actor.displayName,
            role = inviteRole.name,
            status = CollaboratorStatus.ACTIVE.name,
            invitedBy = playlist.ownerId,
            joinedAtEpochMs = now
        )
        collaboratorDao.upsert(collaborator)
        touch(playlist, now)
        activityRepository.recordPlaylistActivity(
            ActivityType.PLAYLIST_EDITED,
            "${actor.displayName} joined \"${playlist.name}\" as ${inviteRole.label}",
            playlistId,
            playlist.visibilityValue,
            actor,
            now
        )
        emit(playlistId, actor, "joined as ${inviteRole.label}")
        collaborator
    }

    suspend fun removeCollaborator(playlistId: String, userId: String, actor: UserProfile = profileRepository.current()): Result<Unit> =
        runCatching {
            val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
            if (playlist.ownerId != actor.userId && userId != actor.userId) {
                throw CollaborationException("Only the owner can remove collaborators.")
            }
            if (userId == playlist.ownerId) throw CollaborationException("The owner cannot be removed.")
            val removed = collaboratorDao.get(playlistId, userId)
            collaboratorDao.delete(playlistId, userId)
            touch(playlist, clock())
            if (removed != null && userId != actor.userId) {
                emit(playlistId, actor, "removed ${removed.displayName}")
            }
        }

    suspend fun changeCollaboratorRole(
        playlistId: String,
        userId: String,
        role: CollaboratorRole,
        actor: UserProfile = profileRepository.current()
    ): Result<Unit> = runCatching {
        val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
        if (playlist.ownerId != actor.userId) throw CollaborationException("Only the owner can change roles.")
        if (role == CollaboratorRole.OWNER) throw CollaborationException("Ownership cannot be transferred.")
        val collaborator = collaboratorDao.get(playlistId, userId) ?: throw CollaborationException("Collaborator not found.")
        if (collaborator.roleValue == CollaboratorRole.OWNER) throw CollaborationException("The owner's role cannot be changed.")
        collaboratorDao.upsert(collaborator.copy(role = role.name))
        touch(playlist, clock())
        emit(playlistId, actor, "changed ${collaborator.displayName} to ${role.label}")
    }

    suspend fun addTrack(
        playlistId: String,
        trackId: String,
        title: String,
        artist: String,
        streamUrl: String = "",
        actor: UserProfile = profileRepository.current()
    ): Result<PlaylistTrackEntity> = runCatching {
        requireEditor(playlistId, actor.userId)
        val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
        val cleanTitle = title.trim().ifEmpty { throw CollaborationException("Track title is required.") }
        val now = clock()
        val entry = PlaylistTrackEntity(
            entryId = UUID.randomUUID().toString(),
            playlistId = playlistId,
            trackId = trackId.ifBlank { UUID.randomUUID().toString() },
            title = cleanTitle,
            artist = artist.trim(),
            streamUrl = streamUrl.trim(),
            position = trackDao.maxPosition(playlistId) + 1,
            addedByUserId = actor.userId,
            addedByName = actor.displayName,
            addedAtEpochMs = now
        )
        trackDao.upsert(entry)
        touch(playlist, now)
        activityRepository.recordPlaylistActivity(
            ActivityType.TRACK_ADDED,
            "${actor.displayName} added \"$cleanTitle\" to \"${playlist.name}\"",
            playlistId,
            playlist.visibilityValue,
            actor,
            now
        )
        emit(playlistId, actor, "added \"$cleanTitle\"")
        entry
    }

    suspend fun addLibraryTrack(
        playlistId: String,
        track: LibraryTrackEntity,
        actor: UserProfile = profileRepository.current()
    ): Result<PlaylistTrackEntity> = addTrack(playlistId, track.trackId, track.trackName, track.artistNames, "", actor)

    suspend fun removeTrack(playlistId: String, entryId: String, actor: UserProfile = profileRepository.current()): Result<Unit> =
        runCatching {
            requireEditor(playlistId, actor.userId)
            val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
            val tracks = trackDao.getTracks(playlistId)
            val removed = tracks.firstOrNull { it.entryId == entryId } ?: return@runCatching
            trackDao.deleteEntry(entryId)
            reindex(playlistId, tracks.filterNot { it.entryId == entryId })
            touch(playlist, clock())
            activityRepository.recordPlaylistActivity(
                ActivityType.PLAYLIST_EDITED,
                "${actor.displayName} removed \"${removed.title}\" from \"${playlist.name}\"",
                playlistId,
                playlist.visibilityValue,
                actor,
                clock()
            )
            emit(playlistId, actor, "removed \"${removed.title}\"")
        }

    suspend fun moveTrack(
        playlistId: String,
        entryId: String,
        toIndex: Int,
        actor: UserProfile = profileRepository.current()
    ): Result<Unit> = runCatching {
        requireEditor(playlistId, actor.userId)
        val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
        val tracks = trackDao.getTracks(playlistId).toMutableList()
        val fromIndex = tracks.indexOfFirst { it.entryId == entryId }
        if (fromIndex < 0) return@runCatching
        val target = toIndex.coerceIn(0, tracks.lastIndex)
        if (fromIndex == target) return@runCatching
        val moved = tracks.removeAt(fromIndex)
        tracks.add(target, moved)
        reindex(playlistId, tracks)
        touch(playlist, clock())
        emit(playlistId, actor, "reordered the playlist")
    }

    /**
     * Persists a full edit-mode session in one pass: new title/description, removed entries
     * and the final `position` (sort order) indices for every remaining track.
     */
    suspend fun savePlaylistEdits(
        playlistId: String,
        newName: String,
        newDescription: String,
        orderedTracks: List<PlaylistTrackEntity>,
        removedEntryIds: Set<String>,
        actor: UserProfile = profileRepository.current()
    ): Result<Unit> = runCatching {
        requireEditor(playlistId, actor.userId)
        val playlist = playlistDao.get(playlistId) ?: throw CollaborationException("Playlist not found.")
        val cleanName = newName.trim().ifEmpty { throw CollaborationException("Playlist name cannot be empty.") }
        removedEntryIds.forEach { entryId -> trackDao.deleteEntry(entryId) }
        if (orderedTracks.isNotEmpty()) {
            trackDao.upsertAll(
                orderedTracks.mapIndexed { index, track ->
                    track.copy(playlistId = playlistId, position = index)
                }
            )
        }
        val now = clock()
        playlistDao.upsert(
            playlist.copy(
                name = cleanName,
                description = newDescription.trim(),
                updatedAtEpochMs = now,
                version = playlist.version + 1
            )
        )
        activityRepository.recordPlaylistActivity(
            type = ActivityType.PLAYLIST_EDITED,
            summary = "${actor.displayName} edited playlist \"$cleanName\"",
            playlistId = playlistId,
            visibility = playlist.visibilityValue,
            actor = actor,
            now = now
        )
        emit(playlistId, actor, "updated the playlist")
    }

    suspend fun deletePlaylist(playlistId: String, actor: UserProfile = profileRepository.current()): Result<Unit> =
        runCatching {
            val playlist = playlistDao.get(playlistId) ?: return@runCatching
            if (playlist.ownerId != actor.userId) throw CollaborationException("Only the owner can delete this playlist.")
            trackDao.deleteForPlaylist(playlistId)
            collaboratorDao.deleteForPlaylist(playlistId)
            playlistDao.delete(playlistId)
        }

    private suspend fun requireEditor(playlistId: String, userId: String) {
        if (!canEdit(playlistId, userId)) {
            throw CollaborationException("You do not have edit access to this playlist.")
        }
    }

    private suspend fun touch(playlist: UserPlaylistEntity, now: Long) {
        playlistDao.upsert(playlist.copy(updatedAtEpochMs = now, version = playlist.version + 1))
    }

    private suspend fun reindex(playlistId: String, ordered: List<PlaylistTrackEntity>) {
        if (ordered.isEmpty()) return
        trackDao.upsertAll(ordered.mapIndexed { index, track -> track.copy(playlistId = playlistId, position = index) })
    }

    private fun emit(playlistId: String, actor: UserProfile, description: String) {
        _events.tryEmit(
            CollaborationEvent(
                playlistId = playlistId,
                actorId = actor.userId,
                actorName = actor.displayName,
                description = description,
                timestampMs = clock()
            )
        )
    }

    companion object {
        /**
         * Maps well-known demo profile names to their local ids so a playlist owner can
         * invite "Maya" and then switch to the demo profile "Maya" on the same device to co-edit.
         * Any other name gets a fresh id (join via the invite link to take that seat).
         */
        fun demoUserIdFor(displayName: String): String = when (displayName.trim().lowercase()) {
            "maya" -> "friend-user"
            "you" -> UserProfileRepository.DEFAULT_PROFILE_ID
            else -> UUID.randomUUID().toString()
        }
    }
}
