package com.example.musifly.importing

import androidx.annotation.Keep
import androidx.room.withTransaction
import com.example.musifly.data.ImportedPlaylistMetaEntity
import com.example.musifly.data.ImportedPlaylistTrackEntity
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.MusiflyDatabase
import com.google.gson.Gson
import java.security.MessageDigest
import java.util.Locale

/** Where an imported playlist came from; persisted as the library `sourcePlatform` badge. */
enum class PlaylistSource(val label: String) {
    SPOTIFY("Spotify"),
    YOUTUBE_MUSIC("YouTube Music"),
    APPLE_MUSIC("Apple Music"),
    AMAZON_MUSIC("Amazon Music"),
    LOCAL_FILE("CSV / Custom");

    val databaseTag: String
        get() = if (this == LOCAL_FILE) "LOCAL_CSV" else name
}

/** Platforms recognized when a link is pasted into the unified importer. */
enum class ImportPlatform(val label: String) {
    SPOTIFY("Spotify"),
    AMAZON_MUSIC("Amazon Music"),
    YOUTUBE_MUSIC("YouTube Music"),
    APPLE_MUSIC("Apple Music"),
    UNKNOWN("Unknown link")
}

/** Auto-detects which importer a pasted link belongs to. */
fun detectImportPlatform(rawUrl: String): ImportPlatform {
    val url = rawUrl.trim().lowercase(Locale.ROOT)
    return when {
        url.startsWith("spotify:") || url.contains("open.spotify.com") || url.contains("spotify.link") ->
            ImportPlatform.SPOTIFY
        url.contains("music.amazon.") || (url.contains("amazon.") && url.contains("/music")) ->
            ImportPlatform.AMAZON_MUSIC
        url.contains("music.youtube.com") || url.contains("youtube.com") || url.contains("youtu.be") ->
            ImportPlatform.YOUTUBE_MUSIC
        url.contains("music.apple.com") || url.contains("itunes.apple.com") ->
            ImportPlatform.APPLE_MUSIC
        else -> ImportPlatform.UNKNOWN
    }
}

@Keep
data class ImportedTrack(
    val title: String,
    val artist: String = "",
    val isrc: String = "",
    val sourceUrl: String = "",
    val artworkUrl: String = ""
)

@Keep
data class ImportedPlaylist(
    val title: String,
    val coverUrl: String = "",
    val source: PlaylistSource,
    val tracks: List<ImportedTrack>,
    /** Stable upstream ID when the source exposes one; otherwise the playlist title is used. */
    val playlistId: String = ""
)

/**
 * Writes an [ImportedPlaylist] into the unified Room library so every platform's tracks
 * appear in the Library tab and play through the same audio engine.
 */
suspend fun saveImportedPlaylist(db: MusiflyDatabase, playlist: ImportedPlaylist): Int {
    val gson = Gson()
    val playlistKey = importedPlaylistKey(playlist)
    val sourcePlatform = playlist.source.databaseTag
    val sourceTracks = playlist.tracks
        .filter { it.title.isNotBlank() }
        .distinctBy { "${it.title.trim().lowercase(Locale.ROOT)}|${it.artist.trim().lowercase(Locale.ROOT)}" }
    if (sourceTracks.isEmpty()) {
        throw IllegalStateException("No tracks were found in this playlist.")
    }
    val now = System.currentTimeMillis()
    db.withTransaction {
        val trackDao = db.libraryTrackDao()
        val playlistDao = db.playlistEditDao()
        val oldMeta = playlistDao.get(playlistKey)
        playlistDao.upsert(
            ImportedPlaylistMetaEntity(
                playlistKey = playlistKey,
                name = playlist.title.trim().ifBlank { "Imported playlist" },
                description = oldMeta?.description.orEmpty(),
                updatedAtEpochMs = now,
                sourcePlatform = sourcePlatform,
                coverUrl = playlist.coverUrl,
                createdAtEpochMs = oldMeta?.createdAtEpochMs?.takeIf { it > 0 } ?: now
            )
        )
        val entities = sourceTracks.mapIndexed { index, track ->
            val id = importedTrackId(playlist.source, track)
            val existing = trackDao.get(id)
            val ids = (ImportedPlaylistRepository.decodeStringList(existing?.playlistIdsJson.orEmpty()) + playlistKey).distinct()
            val names = ImportedPlaylistRepository.decodeStringList(existing?.playlistNamesJson.orEmpty()).toMutableList()
            val oldIds = ImportedPlaylistRepository.decodeStringList(existing?.playlistIdsJson.orEmpty())
            while (names.size < oldIds.size) names.add("")
            val oldMembershipIndex = oldIds.indexOf(playlistKey)
            if (oldMembershipIndex >= 0 && oldMembershipIndex < names.size) {
                names[oldMembershipIndex] = playlist.title.trim()
            } else {
                names += playlist.title.trim()
            }
            LibraryTrackEntity(
                trackId = id,
                trackName = track.title.trim(),
                artistNames = track.artist.trim(),
                releaseYear = existing?.releaseYear,
                bpm = existing?.bpm,
                lastPlayedEpochMs = existing?.lastPlayedEpochMs ?: 0L,
                isLiked = existing?.isLiked ?: false,
                playlistIdsJson = gson.toJson(ids),
                playlistNamesJson = gson.toJson(names),
                importedAtEpochMs = existing?.importedAtEpochMs ?: now,
                sourcePlatform = sourcePlatform,
                sortOrder = index,
                sourceUrl = track.sourceUrl.ifBlank { existing?.sourceUrl.orEmpty() },
                cachedStreamUrl = existing?.cachedStreamUrl.orEmpty(),
                cachedStreamExpiryMs = existing?.cachedStreamExpiryMs ?: 0L,
                cachedStreamProvider = existing?.cachedStreamProvider.orEmpty(),
                cachedStreamSourcePageUrl = existing?.cachedStreamSourcePageUrl.orEmpty(),
                cachedStreamBitrate = existing?.cachedStreamBitrate ?: 0,
                cachedStreamQuality = existing?.cachedStreamQuality.orEmpty(),
                artworkUrl = existing?.artworkUrl?.takeIf(String::isNotBlank) ?: track.artworkUrl
            )
        }
        val retainedIds = entities.mapTo(mutableSetOf()) { it.trackId }
        trackDao.getAll()
            .filter { it.trackId !in retainedIds && ImportedPlaylistRepository.belongsToPlaylist(it, playlistKey) }
            .forEach { stale ->
                val oldIds = ImportedPlaylistRepository.decodeStringList(stale.playlistIdsJson)
                val oldNames = ImportedPlaylistRepository.decodeStringList(stale.playlistNamesJson)
                val membershipIndex = oldIds.indexOf(playlistKey)
                if (membershipIndex >= 0) {
                    trackDao.upsert(
                        stale.copy(
                            playlistIdsJson = gson.toJson(oldIds.filterIndexed { index, _ -> index != membershipIndex }),
                            playlistNamesJson = gson.toJson(oldNames.filterIndexed { index, _ -> index != membershipIndex })
                        )
                    )
                }
            }
        trackDao.upsertAll(entities)
        playlistDao.deleteTracks(playlistKey)
        playlistDao.upsertTracks(
            entities.mapIndexed { index, track ->
                ImportedPlaylistTrackEntity(playlistKey, track.trackId, index)
            }
        )
    }
    return sourceTracks.size
}

fun importedPlaylistKey(playlist: ImportedPlaylist): String {
    val sourceIdentity = playlist.playlistId.trim()
    val identity = if (sourceIdentity.isNotBlank()) sourceIdentity else playlist.title.trim().lowercase(Locale.ROOT)
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(identity.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    return "import:${playlist.source.name}:$digest"
}

/** Stable per-track id so re-importing the same playlist updates instead of duplicating rows. */
private fun importedTrackId(source: PlaylistSource, track: ImportedTrack): String {
    val normalized = track.isrc.trim().takeIf { it.isNotBlank() }
        ?: "${track.title.trim().lowercase(Locale.ROOT)}|${track.artist.trim().lowercase(Locale.ROOT)}"
    val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
    return "import:${source.name}:" + digest.joinToString("") { "%02x".format(it) }.take(24)
}
