package com.example.musifly.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SocialPlaylistDao {
    @Query("SELECT * FROM user_playlists ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<UserPlaylistEntity>>

    @Query("SELECT * FROM user_playlists WHERE id = :id")
    fun observe(id: String): Flow<UserPlaylistEntity?>

    @Query("SELECT * FROM user_playlists WHERE id = :id")
    suspend fun get(id: String): UserPlaylistEntity?

    @Query("SELECT * FROM user_playlists ORDER BY updatedAtEpochMs DESC")
    suspend fun getAll(): List<UserPlaylistEntity>

    @Query("SELECT * FROM user_playlists WHERE visibility = 'PUBLIC' ORDER BY updatedAtEpochMs DESC")
    fun observePublic(): Flow<List<UserPlaylistEntity>>

    @Query("SELECT * FROM user_playlists WHERE visibility IN ('PUBLIC', 'UNLISTED') ORDER BY updatedAtEpochMs DESC")
    fun observeShareable(): Flow<List<UserPlaylistEntity>>

    @Query("SELECT * FROM user_playlists WHERE ownerId = :userId ORDER BY updatedAtEpochMs DESC")
    fun observeOwned(userId: String): Flow<List<UserPlaylistEntity>>

    @Upsert
    suspend fun upsert(playlist: UserPlaylistEntity)

    @Query("DELETE FROM user_playlists WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface PlaylistCollaboratorDao {
    @Query("SELECT * FROM playlist_collaborators WHERE playlistId = :playlistId ORDER BY joinedAtEpochMs ASC")
    fun observeForPlaylist(playlistId: String): Flow<List<PlaylistCollaboratorEntity>>

    @Query("SELECT * FROM playlist_collaborators WHERE playlistId = :playlistId ORDER BY joinedAtEpochMs ASC")
    suspend fun getForPlaylist(playlistId: String): List<PlaylistCollaboratorEntity>

    @Query("SELECT * FROM playlist_collaborators WHERE playlistId = :playlistId AND userId = :userId LIMIT 1")
    suspend fun get(playlistId: String, userId: String): PlaylistCollaboratorEntity?

    @Query("SELECT * FROM playlist_collaborators WHERE userId = :userId AND status = 'ACTIVE'")
    fun observeActiveForUser(userId: String): Flow<List<PlaylistCollaboratorEntity>>

    @Query("SELECT * FROM playlist_collaborators WHERE userId = :userId AND status = 'PENDING' ORDER BY joinedAtEpochMs DESC")
    fun observePendingForUser(userId: String): Flow<List<PlaylistCollaboratorEntity>>

    @Upsert
    suspend fun upsert(collaborator: PlaylistCollaboratorEntity)

    @Query("DELETE FROM playlist_collaborators WHERE playlistId = :playlistId AND userId = :userId")
    suspend fun delete(playlistId: String, userId: String)

    @Query("DELETE FROM playlist_collaborators WHERE playlistId = :playlistId")
    suspend fun deleteForPlaylist(playlistId: String)
}

@Dao
interface PlaylistTrackDao {
    @Query("UPDATE playlist_tracks SET artworkUrl = :artworkUrl WHERE (trackId = :id OR entryId = :id) AND trim(artworkUrl) = ''")
    suspend fun updateTrackArtwork(id: String, artworkUrl: String)

    @Query("SELECT artworkUrl FROM playlist_tracks WHERE (trackId = :id OR entryId = :id) AND trim(artworkUrl) != '' LIMIT 1")
    suspend fun findTrackArtwork(id: String): String?
    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC, addedAtEpochMs ASC")
    fun observeTracks(playlistId: String): Flow<List<PlaylistTrackEntity>>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC, addedAtEpochMs ASC")
    suspend fun getTracks(playlistId: String): List<PlaylistTrackEntity>

    @Query("SELECT * FROM playlist_tracks WHERE entryId = :entryId LIMIT 1")
    suspend fun getEntry(entryId: String): PlaylistTrackEntity?

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: String): Int

    @Upsert
    suspend fun upsert(track: PlaylistTrackEntity)

    @Upsert
    suspend fun upsertAll(tracks: List<PlaylistTrackEntity>)

    @Query("DELETE FROM playlist_tracks WHERE entryId = :entryId")
    suspend fun deleteEntry(entryId: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun deleteForPlaylist(playlistId: String)
}

@Dao
interface SocialActivityDao {
    @Query("SELECT * FROM social_activity ORDER BY createdAtEpochMs DESC LIMIT :limit")
    fun observeAll(limit: Int = 100): Flow<List<SocialActivityEntity>>

    @Query("SELECT * FROM social_activity WHERE shared = 1 AND audience != 'ONLY_ME' ORDER BY createdAtEpochMs DESC LIMIT :limit")
    fun observeShared(limit: Int = 100): Flow<List<SocialActivityEntity>>

    /** Feed visible to the signed-in user: own local entries plus anything shared. */
    @Query("SELECT * FROM social_activity WHERE shared = 1 OR actorId = :viewerId ORDER BY createdAtEpochMs DESC LIMIT :limit")
    fun observeForViewer(viewerId: String, limit: Int = 100): Flow<List<SocialActivityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: SocialActivityEntity)

    @Query("DELETE FROM social_activity WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM social_activity")
    suspend fun deleteAll()
}

@Dao
interface JamDao {
    @Upsert
    suspend fun upsertSession(session: JamSessionEntity)

    @Query("SELECT * FROM jam_sessions WHERE id = :id")
    suspend fun getSession(id: String): JamSessionEntity?

    @Query("SELECT * FROM jam_sessions WHERE id = :id")
    fun observeSession(id: String): Flow<JamSessionEntity?>

    @Query("SELECT * FROM jam_sessions ORDER BY createdAtEpochMs DESC LIMIT 20")
    fun observeRecentSessions(): Flow<List<JamSessionEntity>>

    @Query("SELECT * FROM jam_sessions WHERE joinCode = :joinCode AND isActive = 1 ORDER BY createdAtEpochMs DESC LIMIT 1")
    suspend fun findActiveByCode(joinCode: String): JamSessionEntity?

    @Query("UPDATE jam_sessions SET isActive = 0, endedAtEpochMs = :endedAt WHERE isActive = 1 AND hostId = :hostId")
    suspend fun endSessionsHostedBy(hostId: String, endedAt: Long)

    @Upsert
    suspend fun upsertParticipant(participant: JamParticipantEntity)

    @Query("SELECT * FROM jam_participants WHERE jamId = :jamId ORDER BY joinedAtEpochMs ASC")
    suspend fun getParticipants(jamId: String): List<JamParticipantEntity>

    @Query("SELECT * FROM jam_participants WHERE jamId = :jamId ORDER BY joinedAtEpochMs ASC")
    fun observeParticipants(jamId: String): Flow<List<JamParticipantEntity>>

    @Query("DELETE FROM jam_participants WHERE jamId = :jamId AND userId = :userId")
    suspend fun deleteParticipant(jamId: String, userId: String)

    @Upsert
    suspend fun upsertQueueItem(item: JamQueueItemEntity)

    @Upsert
    suspend fun upsertQueue(items: List<JamQueueItemEntity>)

    @Query("SELECT * FROM jam_queue_items WHERE jamId = :jamId ORDER BY position ASC, addedAtEpochMs ASC")
    suspend fun getQueue(jamId: String): List<JamQueueItemEntity>

    @Query("SELECT * FROM jam_queue_items WHERE jamId = :jamId ORDER BY position ASC, addedAtEpochMs ASC")
    fun observeQueue(jamId: String): Flow<List<JamQueueItemEntity>>

    @Query("DELETE FROM jam_queue_items WHERE entryId = :entryId")
    suspend fun deleteQueueItem(entryId: String)

    @Query("DELETE FROM jam_queue_items WHERE jamId = :jamId")
    suspend fun deleteQueue(jamId: String)

    @Query("UPDATE jam_queue_items SET position = :position WHERE entryId = :entryId")
    suspend fun updateQueuePosition(entryId: String, position: Int)
}
