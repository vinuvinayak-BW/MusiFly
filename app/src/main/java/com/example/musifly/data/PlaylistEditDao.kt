package com.example.musifly.data

import androidx.annotation.Keep
import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Imported playlist folder metadata. Track membership and playlist-specific ordering live
 * in [ImportedPlaylistTrackEntity]; the JSON fields on `library_tracks` remain for older
 * consumers while the library UI uses the normalized relation.
 */
@Keep
@Entity(tableName = "imported_playlist_meta")
data class ImportedPlaylistMetaEntity(
    @PrimaryKey val playlistKey: String,
    val name: String,
    val description: String = "",
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "'SPOTIFY'") val sourcePlatform: String = "SPOTIFY",
    @ColumnInfo(defaultValue = "''") val coverUrl: String = "",
    @ColumnInfo(defaultValue = "0") val createdAtEpochMs: Long = System.currentTimeMillis()
)

/** Explicit playlist-to-track membership with stable ordering and cascading Room relations. */
@Entity(
    tableName = "imported_playlist_tracks",
    primaryKeys = ["playlistKey", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = ImportedPlaylistMetaEntity::class,
            parentColumns = ["playlistKey"],
            childColumns = ["playlistKey"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = LibraryTrackEntity::class,
            parentColumns = ["trackId"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("playlistKey"), Index("trackId")]
)
data class ImportedPlaylistTrackEntity(
    val playlistKey: String,
    val trackId: String,
    val sortOrder: Int
)

data class ImportedPlaylistCountRow(
    val playlistKey: String,
    val name: String,
    val description: String,
    val sourcePlatform: String,
    val coverUrl: String,
    val createdAtEpochMs: Long,
    val trackCount: Int
)

@Dao
interface PlaylistEditDao {
    @Query(
        "SELECT p.playlistKey AS playlistKey, p.name AS name, p.description AS description, " +
            "p.sourcePlatform AS sourcePlatform, p.coverUrl AS coverUrl, p.createdAtEpochMs AS createdAtEpochMs, " +
            "COUNT(pt.trackId) AS trackCount FROM imported_playlist_meta p " +
            "LEFT JOIN imported_playlist_tracks pt ON pt.playlistKey = p.playlistKey " +
            "GROUP BY p.playlistKey ORDER BY p.createdAtEpochMs DESC, p.name COLLATE NOCASE"
    )
    fun observePlaylistCounts(): Flow<List<ImportedPlaylistCountRow>>

    @Query("SELECT * FROM imported_playlist_meta ORDER BY createdAtEpochMs DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<ImportedPlaylistMetaEntity>>

    @Query("SELECT * FROM imported_playlist_meta ORDER BY createdAtEpochMs DESC, name COLLATE NOCASE")
    suspend fun getAll(): List<ImportedPlaylistMetaEntity>

    @Query("SELECT * FROM imported_playlist_meta WHERE playlistKey = :key LIMIT 1")
    suspend fun get(key: String): ImportedPlaylistMetaEntity?

    @Upsert
    suspend fun upsert(meta: ImportedPlaylistMetaEntity)

    @Upsert
    suspend fun upsertTracks(tracks: List<ImportedPlaylistTrackEntity>)

    @Upsert
    suspend fun upsertTrackMembership(track: ImportedPlaylistTrackEntity)

    @Upsert
    suspend fun upsertLibraryTrack(track: LibraryTrackEntity)

    @Query("SELECT * FROM library_tracks WHERE trackId = :trackId LIMIT 1")
    suspend fun getLibraryTrack(trackId: String): LibraryTrackEntity?

    @Query("UPDATE library_tracks SET artworkUrl = :artworkUrl WHERE trackId = :id AND trim(artworkUrl) = ''")
    suspend fun fillTrackArtwork(id: String, artworkUrl: String)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM imported_playlist_tracks WHERE playlistKey = :playlistKey")
    suspend fun maxSortOrder(playlistKey: String): Int

    @Query(
        "SELECT pt.trackId FROM imported_playlist_tracks pt " +
            "INNER JOIN library_tracks t ON t.trackId = pt.trackId " +
            "WHERE pt.playlistKey = :playlistKey " +
            "AND t.trackName = :trackName COLLATE NOCASE " +
            "AND t.artistNames = :artistNames COLLATE NOCASE LIMIT 1"
    )
    suspend fun findDuplicateTrackId(playlistKey: String, trackName: String, artistNames: String): String?

    @Query("SELECT * FROM imported_playlist_tracks WHERE playlistKey = :playlistKey ORDER BY sortOrder ASC")
    suspend fun getMemberships(playlistKey: String): List<ImportedPlaylistTrackEntity>

    @Query("SELECT t.* FROM library_tracks t INNER JOIN imported_playlist_tracks pt ON pt.trackId = t.trackId WHERE pt.playlistKey = :key ORDER BY pt.sortOrder ASC")
    fun observeTracks(key: String): Flow<List<LibraryTrackEntity>>

    @Query("SELECT t.* FROM library_tracks t INNER JOIN imported_playlist_tracks pt ON pt.trackId = t.trackId WHERE pt.playlistKey = :key ORDER BY pt.sortOrder ASC")
    suspend fun getTracks(key: String): List<LibraryTrackEntity>

    @Query("DELETE FROM imported_playlist_tracks WHERE playlistKey = :key")
    suspend fun deleteTracks(key: String)

    @Query("DELETE FROM imported_playlist_tracks WHERE playlistKey = :key AND trackId = :trackId")
    suspend fun deleteTrack(key: String, trackId: String)

    @Query("UPDATE imported_playlist_tracks SET sortOrder = :sortOrder WHERE playlistKey = :key AND trackId = :trackId")
    suspend fun setTrackOrder(key: String, trackId: String, sortOrder: Int)

    @Transaction
    suspend fun copyTrackToPlaylist(track: LibraryTrackEntity, targetPlaylistId: String): Boolean {
        require(targetPlaylistId.isNotBlank()) { "Choose a destination playlist." }
        if (track.artworkUrl.isNotBlank()) fillTrackArtwork(track.trackId, track.artworkUrl)
        if (findDuplicateTrackId(targetPlaylistId, track.trackName, track.artistNames) != null) return false
        upsertTrackMembership(
            ImportedPlaylistTrackEntity(
                playlistKey = targetPlaylistId,
                trackId = track.trackId,
                sortOrder = maxSortOrder(targetPlaylistId) + 1
            )
        )
        updateLegacyPlaylistMembership(track, targetPlaylistId, add = true)
        return true
    }

    @Transaction
    suspend fun moveTrackToPlaylist(
        track: LibraryTrackEntity,
        sourcePlaylistId: String,
        targetPlaylistId: String
    ): Boolean {
        require(sourcePlaylistId.isNotBlank()) { "The source playlist is missing." }
        require(targetPlaylistId.isNotBlank()) { "Choose a destination playlist." }
        if (sourcePlaylistId == targetPlaylistId) return false
        val alreadyInDestination = findDuplicateTrackId(targetPlaylistId, track.trackName, track.artistNames) != null
        if (!alreadyInDestination) {
            upsertTrackMembership(
                ImportedPlaylistTrackEntity(
                    playlistKey = targetPlaylistId,
                    trackId = track.trackId,
                    sortOrder = maxSortOrder(targetPlaylistId) + 1
                )
            )
            updateLegacyPlaylistMembership(track, targetPlaylistId, add = true)
        }
        deleteTrack(sourcePlaylistId, track.trackId)
        updateLegacyPlaylistMembership(track, sourcePlaylistId, add = false)
        compactPlaylist(sourcePlaylistId)
        return !alreadyInDestination
    }

    @Transaction
    suspend fun removeTrackFromPlaylist(track: LibraryTrackEntity, playlistId: String) {
        deleteTrack(playlistId, track.trackId)
        updateLegacyPlaylistMembership(track, playlistId, add = false)
        compactPlaylist(playlistId)
    }

    @Transaction
    suspend fun transferTracksToPlaylist(
        tracks: List<LibraryTrackEntity>,
        sourcePlaylistId: String?,
        targetPlaylistId: String,
        move: Boolean
    ): Int {
        var transferred = 0
        tracks.forEach { track ->
            val changed = if (move && !sourcePlaylistId.isNullOrBlank()) {
                moveTrackToPlaylist(track, sourcePlaylistId, targetPlaylistId)
            } else {
                copyTrackToPlaylist(track, targetPlaylistId)
            }
            if (changed) transferred++
        }
        return transferred
    }

    @Transaction
    suspend fun compactPlaylist(playlistKey: String) {
        getMemberships(playlistKey).forEachIndexed { index, membership ->
            if (membership.sortOrder != index) setTrackOrder(playlistKey, membership.trackId, index)
        }
    }

    private suspend fun updateLegacyPlaylistMembership(
        originalTrack: LibraryTrackEntity,
        playlistId: String,
        add: Boolean
    ) {
        val track = getLibraryTrack(originalTrack.trackId) ?: originalTrack
        val ids = runCatching {
            val json = org.json.JSONArray(track.playlistIdsJson)
            (0 until json.length()).mapNotNull { json.optString(it).takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList()).toMutableList()
        val names = runCatching {
            val json = org.json.JSONArray(track.playlistNamesJson)
            (0 until json.length()).map { json.optString(it) }
        }.getOrDefault(emptyList()).toMutableList()
        val index = ids.indexOf(playlistId)
        if (add && index < 0) {
            ids += playlistId
            names += get(playlistId)?.name.orEmpty()
        } else if (!add && index >= 0) {
            ids.removeAt(index)
            if (index in names.indices) names.removeAt(index)
        }
        upsertLibraryTrack(
            track.copy(
                playlistIdsJson = org.json.JSONArray(ids).toString(),
                playlistNamesJson = org.json.JSONArray(names).toString()
            )
        )
    }

    @Query("DELETE FROM imported_playlist_meta WHERE playlistKey = :key")
    suspend fun delete(key: String)
}
