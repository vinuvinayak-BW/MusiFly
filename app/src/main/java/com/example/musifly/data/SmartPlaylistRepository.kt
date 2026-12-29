package com.example.musifly.data

import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

data class SmartPlaylistRules(
    val likedOnly: Boolean = false,
    val releaseYearFrom: Int? = null,
    val releaseYearTo: Int? = null,
    val notPlayedWithinMonths: Int? = null,
    val minimumBpm: Double? = null,
    val notInAnyPlaylist: Boolean = false
)

class SmartPlaylistRepository(
    private val playlistDao: SmartPlaylistDao,
    private val trackDao: LibraryTrackDao,
    private val gson: Gson = Gson()
) {
    val playlists: Flow<List<SmartPlaylistEntity>> = playlistDao.observeAll()
    val publicPlaylists: Flow<List<SmartPlaylistEntity>> = playlistDao.observePublic()

    fun observeTracks(playlist: SmartPlaylistEntity): Flow<List<LibraryTrackEntity>> {
        val rules = runCatching { gson.fromJson(playlist.rulesJson, SmartPlaylistRules::class.java) }
            .getOrNull() ?: SmartPlaylistRules()
        return trackDao.observeAll().map { tracks -> tracks.filter { it.matches(rules) } }
    }

    fun matchingTracks(tracks: List<LibraryTrackEntity>, playlist: SmartPlaylistEntity): List<LibraryTrackEntity> {
        val rules = runCatching { gson.fromJson(playlist.rulesJson, SmartPlaylistRules::class.java) }
            .getOrNull() ?: SmartPlaylistRules()
        return tracks.filter { it.matches(rules) }
    }

    suspend fun save(
        name: String,
        rules: SmartPlaylistRules,
        id: String? = null,
        visibility: PlaylistVisibility = PlaylistVisibility.PRIVATE
    ): SmartPlaylistEntity {
        val existing = id?.let { playlistDao.get(it) }
        val playlist = SmartPlaylistEntity(
            id = id ?: UUID.randomUUID().toString(),
            name = name.trim(),
            rulesJson = gson.toJson(rules),
            visibility = (existing?.visibility ?: visibility.name)
        )
        playlistDao.upsert(playlist)
        return playlist
    }

    suspend fun setVisibility(id: String, visibility: PlaylistVisibility) {
        playlistDao.setVisibility(id, visibility.name)
    }

    suspend fun delete(id: String) = playlistDao.deleteRuleById(id)

    private fun LibraryTrackEntity.matches(rules: SmartPlaylistRules): Boolean {
        val now = System.currentTimeMillis()
        val playedBefore = rules.notPlayedWithinMonths?.let { months ->
            lastPlayedEpochMs == 0L || lastPlayedEpochMs < now - months.coerceAtLeast(0) * 30L * 24 * 60 * 60 * 1_000
        } ?: true
        val hasPlaylist = runCatching { gson.fromJson(playlistIdsJson, Array<String>::class.java).isNotEmpty() }.getOrDefault(false)
        return (!rules.likedOnly || isLiked) &&
            (rules.releaseYearFrom == null || (releaseYear ?: Int.MIN_VALUE) >= rules.releaseYearFrom) &&
            (rules.releaseYearTo == null || (releaseYear ?: Int.MAX_VALUE) <= rules.releaseYearTo) &&
            playedBefore &&
            (rules.minimumBpm == null || (bpm ?: Double.NEGATIVE_INFINITY) >= rules.minimumBpm) &&
            (!rules.notInAnyPlaylist || !hasPlaylist)
    }
}
