package com.example.musifly.spotify

import com.example.musifly.AppExceptionMonitor
import com.example.musifly.data.SavedTrackDao
import com.example.musifly.data.SavedTrackEntity
import com.example.musifly.data.LibraryTrackDao
import com.example.musifly.data.LibraryTrackEntity
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

class SpotifyPlaylistRepository(
    private val api: SpotifyApi,
    private val savedTrackDao: SavedTrackDao,
    private val libraryTrackDao: LibraryTrackDao
) {
    private val gson = Gson()

    /**
     * Fetches the user's Spotify playlists and caches them locally.
     *
     * HTTP 403/404 on individual playlists are skipped (followed playlists may be unreadable);
     * rate limits (429), expired OAuth (401) and network failures are rethrown so the caller can
     * show a dedicated user-facing banner via [com.example.musifly.AppErrors].
     */
    suspend fun fetchAndCachePlaylists(accessToken: String): SyncSummary = withContext(Dispatchers.IO) {
        val authorization = "Bearer $accessToken"
        val cachedUntil = System.currentTimeMillis() + CACHE_TTL_MS
        val importedTracks = mutableListOf<SavedTrackEntity>()
        val importedLibraryTracks = mutableListOf<LibraryTrackEntity>()
        var playlistOffset = 0
        var skippedPlaylists = 0

        while (true) {
            val playlistPage = try {
                api.getMyPlaylists(authorization, offset = playlistOffset)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "Spotify getMyPlaylists")
                throw error
            }
            if (playlistPage.items.isEmpty()) break

            for (playlist in playlistPage.items) {
                try {
                    var itemOffset = 0
                    while (true) {
                        val itemPage = api.getPlaylistItems(
                            authorization = authorization,
                            playlistId = playlist.id,
                            offset = itemOffset
                        )
                        for (entry in itemPage.items) {
                            val track = entry.item ?: entry.legacyTrack ?: continue
                            val name = track.name?.takeIf(String::isNotBlank) ?: continue
                            val id = track.id ?: track.uri ?: continue
                            val artists = track.artists.mapNotNull { it.name?.takeIf(String::isNotBlank) }
                                .joinToString(", ")
                            importedTracks += SavedTrackEntity(
                                playlistId = playlist.id,
                                playlistName = playlist.name,
                                trackId = id,
                                trackName = name,
                                artistNames = artists,
                                expiresAtEpochMs = cachedUntil
                            )
                            importedLibraryTracks += LibraryTrackEntity(
                                trackId = id,
                                trackName = name,
                                artistNames = artists,
                                releaseYear = track.album?.releaseDate?.take(4)?.toIntOrNull(),
                                playlistIdsJson = gson.toJson(listOf(playlist.id)),
                                playlistNamesJson = gson.toJson(listOf(playlist.name)),
                                importedAtEpochMs = System.currentTimeMillis(),
                                sourcePlatform = "SPOTIFY",
                                artworkUrl = track.album?.images?.maxByOrNull { it.height ?: 0 }?.url.orEmpty()
                            )
                        }
                        if (itemPage.next == null || itemPage.items.isEmpty()) break
                        itemOffset += itemPage.items.size
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (httpError: HttpException) {
                    if (httpError.code() !in setOf(403, 404)) {
                        AppExceptionMonitor.record(httpError, "Spotify getPlaylistItems")
                        throw httpError
                    }
                    // Followed playlists may not be readable to this account; import the rest.
                    skippedPlaylists++
                } catch (error: Exception) {
                    AppExceptionMonitor.record(error, "Spotify getPlaylistItems")
                    throw error
                }
            }

            if (playlistPage.next == null) break
            playlistOffset += playlistPage.items.size
        }

        val uniqueTracks = importedTracks.distinctBy { it.playlistId to it.trackId }
        savedTrackDao.replaceAll(uniqueTracks)
        val durableTracks = importedLibraryTracks.groupBy { it.trackId }.map { (trackId, rows) ->
            val first = rows.first()
            val previous = libraryTrackDao.get(trackId)
            // Stored JSON is untrusted/legacy data: a malformed row must not abort the whole sync.
            val playlistIds = rows.flatMap { parseStringList(it.playlistIdsJson) }.distinct()
            val playlistNames = rows.flatMap { parseStringList(it.playlistNamesJson) }.distinct()
            first.copy(
                isLiked = previous?.isLiked ?: false,
                lastPlayedEpochMs = previous?.lastPlayedEpochMs ?: 0L,
                playlistIdsJson = gson.toJson(playlistIds),
                playlistNamesJson = gson.toJson(playlistNames)
            )
        }
        libraryTrackDao.upsertAll(durableTracks)
        SyncSummary(uniqueTracks.size, skippedPlaylists)
    }

    private fun parseStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            gson.fromJson(json, Array<String>::class.java)?.filterNotNull().orEmpty().toList()
        }.getOrDefault(emptyList())
    }

    data class SyncSummary(val trackCount: Int, val skippedPlaylists: Int)

    companion object {
        // Room holds a short lived UI cache. A fresh login fetches current Spotify data again.
        private const val CACHE_TTL_MS = 60 * 60 * 1_000L
    }
}
