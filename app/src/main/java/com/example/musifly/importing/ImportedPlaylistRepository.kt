package com.example.musifly.importing

import androidx.annotation.Keep
import androidx.room.withTransaction
import com.example.musifly.data.ImportedPlaylistMetaEntity
import com.example.musifly.data.ImportedPlaylistCountRow
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.MusiflyDatabase
import com.google.gson.Gson
import java.util.Locale

/** A playlist imported from Spotify / YouTube Music / Apple Music / Amazon Music / a local file. */
@Keep
data class ImportedPlaylistSummary(
    val key: String,
    val name: String,
    val description: String,
    val platformLabel: String,
    val trackCount: Int,
    val sourcePlatform: String,
    val coverUrl: String,
    val createdAtEpochMs: Long
)

/**
 * Groups the flat `library_tracks` table into imported playlists and persists edits made in
 * the Playlist Edit Mode (rename, description, deleted tracks, explicit `sortOrder` indices).
 */
object ImportedPlaylistRepository {
    private val gson = Gson()

    fun decodeStringList(json: String): List<String> = runCatching {
        gson.fromJson(json, Array<String>::class.java)?.toList().orEmpty()
    }.getOrDefault(emptyList())

    fun belongsToPlaylist(track: LibraryTrackEntity, playlistKey: String): Boolean =
        decodeStringList(track.playlistIdsJson).contains(playlistKey)

    /** Tracks of an imported playlist in their persisted `sortOrder`. */
    fun tracksFor(tracks: List<LibraryTrackEntity>, playlistKey: String): List<LibraryTrackEntity> =
        tracks.filter { belongsToPlaylist(it, playlistKey) }
            .sortedWith(
                compareBy<LibraryTrackEntity> { it.sortOrder }
                    .thenBy { it.importedAtEpochMs }
                    .thenBy { it.trackName.lowercase(Locale.ROOT) }
            )

    fun groupImportedPlaylists(
        tracks: List<LibraryTrackEntity>,
        metas: List<ImportedPlaylistMetaEntity>
    ): List<ImportedPlaylistSummary> {
        val metaByKey = metas.associateBy { it.playlistKey }
        val grouped = LinkedHashMap<String, MutableList<LibraryTrackEntity>>()
        tracks.forEach { track ->
            decodeStringList(track.playlistIdsJson)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .forEach { key -> grouped.getOrPut(key) { mutableListOf() }.add(track) }
        }
        return (grouped.keys + metaByKey.keys).distinct().map { key ->
            val members = grouped[key].orEmpty()
            val sorted = members.sortedWith(
                compareBy<LibraryTrackEntity> { it.sortOrder }
                    .thenBy { it.importedAtEpochMs }
                    .thenBy { it.trackName.lowercase(Locale.ROOT) }
            )
            val fallbackName = sorted.firstNotNullOfOrNull { nameForTrack(it, key) } ?: "Imported playlist"
            val meta = metaByKey[key]
            val first = sorted.firstOrNull()
            val platform = meta?.sourcePlatform ?: first?.sourcePlatform.orEmpty()
            ImportedPlaylistSummary(
                key = key,
                name = meta?.name?.takeIf { it.isNotBlank() } ?: fallbackName,
                description = meta?.description.orEmpty(),
                platformLabel = platformLabel(platform),
                trackCount = sorted.size,
                sourcePlatform = platform,
                coverUrl = meta?.coverUrl.orEmpty(),
                createdAtEpochMs = meta?.createdAtEpochMs ?: first?.importedAtEpochMs ?: 0L
            )
        }.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    fun summariesFromMemberships(rows: List<ImportedPlaylistCountRow>): List<ImportedPlaylistSummary> =
        rows.map { row ->
            ImportedPlaylistSummary(
                key = row.playlistKey,
                name = row.name,
                description = row.description,
                platformLabel = platformLabel(row.sourcePlatform),
                trackCount = row.trackCount,
                sourcePlatform = row.sourcePlatform,
                coverUrl = row.coverUrl,
                createdAtEpochMs = row.createdAtEpochMs
            )
        }

    /**
     * Persists edit-mode changes for an imported playlist:
     *  - stores renamed title + description in `imported_playlist_meta`,
     *  - updates `playlistNamesJson` on every track so playback/history show the new title,
     *  - removes deleted tracks (or just unlinks them when they belong to another playlist),
     *  - writes the new ordering into `library_tracks.sortOrder`.
     */
    suspend fun saveEdits(
        db: MusiflyDatabase,
        playlistKey: String,
        newName: String,
        newDescription: String,
        orderedTrackIds: List<String>,
        removedTrackIds: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleanName = newName.trim().ifEmpty { throw IllegalArgumentException("Playlist name cannot be empty.") }
        db.withTransaction {
            val trackDao = db.libraryTrackDao()
            val editDao = db.playlistEditDao()
            val all = trackDao.getAll()
            val affected = all.filter { belongsToPlaylist(it, playlistKey) }
            val existingMeta = editDao.get(playlistKey)
            if (affected.isEmpty() && existingMeta == null) throw IllegalStateException("This playlist no longer exists.")
            val fallbackName = existingMeta?.name?.takeIf { it.isNotBlank() }
                ?: affected.firstNotNullOfOrNull { nameForTrack(it, playlistKey) }
                ?: "Imported playlist"

            editDao.upsert(
                ImportedPlaylistMetaEntity(
                    playlistKey = playlistKey,
                    name = cleanName,
                    description = newDescription.trim(),
                    updatedAtEpochMs = nowMs,
                    sourcePlatform = existingMeta?.sourcePlatform ?: affected.firstOrNull()?.sourcePlatform.orEmpty(),
                    coverUrl = existingMeta?.coverUrl.orEmpty(),
                    createdAtEpochMs = existingMeta?.createdAtEpochMs ?: affected.minOfOrNull { it.importedAtEpochMs } ?: nowMs
                )
            )

            val orderByTrackId = orderedTrackIds.withIndex().associate { (index, id) -> id to index }
            val updated = mutableListOf<LibraryTrackEntity>()
            affected.forEach { track ->
                val ids = decodeStringList(track.playlistIdsJson).toMutableList()
                val names = decodeStringList(track.playlistNamesJson).toMutableList()
                while (names.size < ids.size) names.add(fallbackName)
                val index = ids.indexOf(playlistKey)
                if (track.trackId in removedTrackIds) {
                    if (index >= 0) {
                        ids.removeAt(index)
                        if (index < names.size) names.removeAt(index)
                    }
                    if (ids.isEmpty()) {
                        trackDao.delete(track.trackId)
                    } else {
                        editDao.deleteTrack(playlistKey, track.trackId)
                        updated += track.copy(
                            playlistIdsJson = gson.toJson(ids),
                            playlistNamesJson = gson.toJson(names)
                        )
                    }
                } else {
                    if (index >= 0) {
                        if (index < names.size) names[index] = cleanName else names.add(cleanName)
                    }
                    val newSortOrder = orderByTrackId[track.trackId] ?: track.sortOrder
                    editDao.setTrackOrder(playlistKey, track.trackId, newSortOrder)
                    updated += track.copy(
                        playlistNamesJson = gson.toJson(names),
                        sortOrder = newSortOrder
                    )
                }
            }
            if (updated.isNotEmpty()) trackDao.upsertAll(updated)
        }
    }

    private fun nameForTrack(track: LibraryTrackEntity, playlistKey: String): String? {
        val ids = decodeStringList(track.playlistIdsJson)
        val names = decodeStringList(track.playlistNamesJson)
        val index = ids.indexOf(playlistKey)
        return if (index in names.indices) names[index].takeIf { it.isNotBlank() } else null
    }

    private fun platformLabel(sourcePlatform: String): String = when (sourcePlatform.uppercase(Locale.ROOT)) {
        "SPOTIFY" -> "Spotify"
        "YOUTUBE_MUSIC" -> "YouTube Music"
        "APPLE_MUSIC" -> "Apple Music"
        "AMAZON_MUSIC" -> "Amazon Music"
        "LOCAL_FILE", "LOCAL_CSV" -> "CSV / Custom"
        "MUSIFLY_CUSTOM" -> "My Playlists (Musifly)"
        else -> "Imported"
    }
}
