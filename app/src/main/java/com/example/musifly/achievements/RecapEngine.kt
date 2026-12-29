package com.example.musifly.achievements

import androidx.annotation.Keep
import androidx.room.withTransaction
import com.example.musifly.data.CollaboratorRole
import com.example.musifly.data.CollaboratorStatus
import com.example.musifly.data.ListeningHistoryEntity
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.PlaylistCollaboratorEntity
import com.example.musifly.data.PlaylistTrackEntity
import com.example.musifly.data.PlaylistVisibility
import com.example.musifly.data.UserPlaylistEntity
import com.example.musifly.social.UserProfile
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class RecapPeriod(val label: String) {
    MONTH("This Month"),
    YEAR("This Year")
}

@Keep
data class RecapTrack(
    val trackId: String,
    val title: String,
    val artist: String,
    val playCount: Int,
    val listenedMs: Long
)

@Keep
data class RecapPlaylist(
    val name: String,
    val playCount: Int
)

@Keep
data class RecapSummary(
    val period: RecapPeriod,
    val periodTitle: String,
    val totalListenedMs: Long,
    val totalTracksPlayed: Int,
    val topTracks: List<RecapTrack>,
    val topPlaylists: List<RecapPlaylist>
)

/** Aggregates listening history into a monthly or yearly recap. */
object RecapEngine {
    fun build(
        history: List<ListeningHistoryEntity>,
        period: RecapPeriod,
        nowMs: Long = System.currentTimeMillis()
    ): RecapSummary {
        val startMs = periodStartMs(period, nowMs)
        val filtered = history.filter { it.timestampMs >= startMs && it.timestampMs <= nowMs + DAY_MS }
        val totalMs = filtered.sumOf { it.listenedMs.coerceAtLeast(0L) }

        val topTracks = filtered
            .groupBy { it.trackId.ifBlank { "${it.trackTitle.lowercase(Locale.ROOT)}|${it.artistName.lowercase(Locale.ROOT)}" } }
            .map { (key, plays) ->
                val first = plays.first()
                RecapTrack(
                    trackId = key,
                    title = plays.maxByOrNull { it.listenedMs }?.trackTitle?.takeIf { it.isNotBlank() } ?: first.trackTitle,
                    artist = plays.maxByOrNull { it.listenedMs }?.artistName?.takeIf { it.isNotBlank() } ?: first.artistName,
                    playCount = plays.size,
                    listenedMs = plays.sumOf { it.listenedMs.coerceAtLeast(0L) }
                )
            }
            .sortedWith(compareByDescending<RecapTrack> { it.playCount }.thenByDescending { it.listenedMs }.thenBy { it.title.lowercase(Locale.ROOT) })
            .take(TOP_TRACK_LIMIT)

        val topPlaylists = filtered
            .map { it.playlistName.trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
            .map { (name, count) -> RecapPlaylist(name, count) }
            .sortedWith(compareByDescending<RecapPlaylist> { it.playCount }.thenBy { it.name.lowercase(Locale.ROOT) })
            .take(TOP_PLAYLIST_LIMIT)

        return RecapSummary(
            period = period,
            periodTitle = periodTitle(period, nowMs),
            totalListenedMs = totalMs,
            totalTracksPlayed = filtered.size,
            topTracks = topTracks,
            topPlaylists = topPlaylists
        )
    }

    fun periodStartMs(period: RecapPeriod, nowMs: Long = System.currentTimeMillis()): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            when (period) {
                RecapPeriod.MONTH -> set(Calendar.DAY_OF_MONTH, 1)
                RecapPeriod.YEAR -> set(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return calendar.timeInMillis
    }

    fun periodTitle(period: RecapPeriod, nowMs: Long = System.currentTimeMillis()): String {
        val date = Date(nowMs)
        return when (period) {
            RecapPeriod.MONTH -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(date)
            RecapPeriod.YEAR -> SimpleDateFormat("yyyy", Locale.getDefault()).format(date)
        }
    }

    /**
     * Turns the recap's top tracks into a real private playlist in Room that can be played,
     * edited and opened from the Social Hub.
     */
    suspend fun saveRecapAsPlaylist(
        db: MusiflyDatabase,
        profile: UserProfile,
        summary: RecapSummary,
        nowMs: Long = System.currentTimeMillis()
    ): UserPlaylistEntity {
        if (summary.topTracks.isEmpty()) {
            throw IllegalStateException("Play at least one track in this period before saving a recap.")
        }
        val playlistName = when (summary.period) {
            RecapPeriod.MONTH -> "Monthly Recap · ${summary.periodTitle}"
            RecapPeriod.YEAR -> "Yearly Recap · ${summary.periodTitle}"
        }
        val playlist = UserPlaylistEntity(
            id = UUID.randomUUID().toString(),
            name = playlistName,
            description = "Your top ${summary.topTracks.size} tracks from ${summary.periodTitle}.",
            ownerId = profile.userId,
            ownerName = profile.displayName,
            visibility = PlaylistVisibility.PRIVATE.name,
            updatedAtEpochMs = nowMs,
            version = 1L
        )
        db.withTransaction {
            db.socialPlaylistDao().upsert(playlist)
            db.playlistCollaboratorDao().upsert(
                PlaylistCollaboratorEntity(
                    playlistId = playlist.id,
                    userId = profile.userId,
                    displayName = profile.displayName,
                    role = CollaboratorRole.OWNER.name,
                    status = CollaboratorStatus.ACTIVE.name,
                    invitedBy = profile.userId,
                    joinedAtEpochMs = nowMs
                )
            )
            db.playlistTrackDao().upsertAll(
                summary.topTracks.mapIndexed { index, track ->
                    PlaylistTrackEntity(
                        entryId = UUID.randomUUID().toString(),
                        playlistId = playlist.id,
                        trackId = track.trackId,
                        title = track.title,
                        artist = track.artist,
                        streamUrl = "",
                        position = index,
                        addedByUserId = profile.userId,
                        addedByName = profile.displayName,
                        addedAtEpochMs = nowMs
                    )
                }
            )
        }
        return playlist
    }

    private const val TOP_TRACK_LIMIT = 5
    private const val TOP_PLAYLIST_LIMIT = 5
    private const val DAY_MS = 24L * 60L * 60L * 1_000L
}
