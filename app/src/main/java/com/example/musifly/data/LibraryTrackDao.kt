package com.example.musifly.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryTrackDao {
    @Query("SELECT * FROM library_tracks ORDER BY trackName COLLATE NOCASE")
    fun observeAll(): Flow<List<LibraryTrackEntity>>

    @Query("SELECT * FROM library_tracks ORDER BY trackName COLLATE NOCASE")
    suspend fun getAll(): List<LibraryTrackEntity>

    @Query("SELECT * FROM library_tracks WHERE trackId = :id LIMIT 1")
    suspend fun get(id: String): LibraryTrackEntity?

    @Query("SELECT * FROM library_tracks WHERE trackName = :title COLLATE NOCASE AND artistNames = :artist COLLATE NOCASE LIMIT 1")
    suspend fun findByTitleAndArtist(title: String, artist: String): LibraryTrackEntity?

    @Upsert
    suspend fun upsertAll(tracks: List<LibraryTrackEntity>)

    @Upsert
    suspend fun upsert(track: LibraryTrackEntity)

    @Query("UPDATE library_tracks SET isLiked = :liked WHERE trackId = :id")
    suspend fun setLiked(id: String, liked: Boolean)

    @Query("UPDATE library_tracks SET lastPlayedEpochMs = :playedAt WHERE trackId = :id")
    suspend fun setLastPlayed(id: String, playedAt: Long)

    @Query("UPDATE library_tracks SET artworkUrl = :artworkUrl WHERE trackId = :id AND (artworkUrl = '' OR trim(artworkUrl) = '')")
    suspend fun updateTrackArtwork(id: String, artworkUrl: String)

    @Query("UPDATE library_tracks SET cachedStreamUrl = :url, cachedStreamExpiryMs = :expiryMs, cachedStreamProvider = :provider, cachedStreamSourcePageUrl = :sourcePageUrl, cachedStreamBitrate = :bitrate, cachedStreamQuality = :quality WHERE trackId = :id")
    suspend fun cacheStream(id: String, url: String, expiryMs: Long, provider: String, sourcePageUrl: String, bitrate: Int, quality: String)

    @Query("DELETE FROM library_tracks WHERE trackId = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM library_tracks")
    suspend fun deleteAll()
}
