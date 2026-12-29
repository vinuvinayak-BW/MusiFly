package com.example.musifly.achievements

import android.content.Context
import androidx.annotation.Keep
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.ListeningHistoryEntity
import com.example.musifly.data.SmartPlaylistEntity
import com.example.musifly.data.UserPlaylistEntity
import com.google.gson.Gson
import java.util.Calendar

/** A single badge shown on the Profile screen (unlocked with a date, or locked with progress). */
@Keep
data class AchievementProgress(
    val id: String,
    val title: String,
    val description: String,
    val unlocked: Boolean,
    val unlockedAtMs: Long? = null,
    val progressText: String,
    val progressFraction: Float
)

@Keep
data class AchievementInput(
    val history: List<ListeningHistoryEntity>,
    val playlistCount: Int,
    val usesHiFi: Boolean = false,
    val bluetoothPlaybackRecorded: Boolean = false,
    val nowMs: Long = System.currentTimeMillis()
)

/**
 * Evaluates listening activity and unlocks Musifly's five metallic achievements:
 * First Spin, Playlist Curator, Hi-Fi Audiophile, Night Owl and Roadtripper.
 */
object AchievementEngine {
    const val ID_FIRST_SPIN = "first_spin"
    const val ID_PLAYLIST_CURATOR = "playlist_curator"
    const val ID_HIFI_AUDIOPHILE = "hifi_audiophile"
    const val ID_NIGHT_OWL = "night_owl"
    const val ID_ROADTRIPPER = "roadtripper"

    val allIds = listOf(
        ID_FIRST_SPIN,
        ID_PLAYLIST_CURATOR,
        ID_HIFI_AUDIOPHILE,
        ID_NIGHT_OWL,
        ID_ROADTRIPPER
    )

    const val CURATOR_TARGET = 3
    const val HI_FI_TARGET_MS = 5L * 60L * 60L * 1_000L
    const val NIGHT_OWL_TARGET = 10

    fun evaluate(
        input: AchievementInput,
        unlockedAt: Map<String, Long> = emptyMap()
    ): List<AchievementProgress> {
        val history = input.history
        val totalMs = history.sumOf { it.listenedMs.coerceAtLeast(0L) }
        val nightTracks = history
            .filter { isLateNight(it.timestampMs) }
            .sortedBy { it.timestampMs }

        val firstSpinUnlockedAt = history.minOfOrNull { it.timestampMs }
        val nightOwlUnlockedAt = nightTracks.getOrNull(NIGHT_OWL_TARGET - 1)?.timestampMs
        val totalHours = totalMs / 3_600_000.0

        return listOf(
            AchievementProgress(
                id = ID_FIRST_SPIN,
                title = "First Spin",
                description = "Play your first track on Musifly.",
                unlocked = history.isNotEmpty(),
                unlockedAtMs = if (history.isNotEmpty()) {
                    unlockedAt[ID_FIRST_SPIN] ?: firstSpinUnlockedAt
                } else null,
                progressText = "${history.isNotEmpty().let { if (it) 1 else 0 }}/1 track",
                progressFraction = if (history.isNotEmpty()) 1f else 0f
            ),
            AchievementProgress(
                id = ID_PLAYLIST_CURATOR,
                title = "Playlist Curator",
                description = "Import or create 3 or more playlists.",
                unlocked = input.playlistCount >= CURATOR_TARGET,
                unlockedAtMs = if (input.playlistCount >= CURATOR_TARGET) {
                    unlockedAt[ID_PLAYLIST_CURATOR] ?: input.nowMs
                } else null,
                progressText = "${input.playlistCount.coerceAtMost(CURATOR_TARGET)}/$CURATOR_TARGET playlists",
                progressFraction = (input.playlistCount.toFloat() / CURATOR_TARGET).coerceIn(0f, 1f)
            ),
            AchievementProgress(
                id = ID_HIFI_AUDIOPHILE,
                title = "Hi-Fi Audiophile",
                description = "Listen for 5+ hours, or use custom EQ / Lossless mode.",
                unlocked = totalMs >= HI_FI_TARGET_MS || input.usesHiFi,
                unlockedAtMs = if (totalMs >= HI_FI_TARGET_MS || input.usesHiFi) {
                    unlockedAt[ID_HIFI_AUDIOPHILE] ?: input.nowMs
                } else null,
                progressText = when {
                    totalMs >= HI_FI_TARGET_MS -> "5/5 hrs"
                    input.usesHiFi -> "${formatHours(totalHours)}/5 hrs · Hi-Fi on"
                    else -> "${formatHours(totalHours)}/5 hrs"
                },
                progressFraction = when {
                    totalMs >= HI_FI_TARGET_MS || input.usesHiFi -> 1f
                    else -> (totalMs.toFloat() / HI_FI_TARGET_MS).coerceIn(0f, 1f)
                }
            ),
            AchievementProgress(
                id = ID_NIGHT_OWL,
                title = "Night Owl",
                description = "Listen to 10 tracks between 11 PM and 4 AM.",
                unlocked = nightTracks.size >= NIGHT_OWL_TARGET,
                unlockedAtMs = if (nightTracks.size >= NIGHT_OWL_TARGET) {
                    unlockedAt[ID_NIGHT_OWL] ?: nightOwlUnlockedAt
                } else null,
                progressText = "${nightTracks.size.coerceAtMost(NIGHT_OWL_TARGET)}/$NIGHT_OWL_TARGET late-night tracks",
                progressFraction = (nightTracks.size.toFloat() / NIGHT_OWL_TARGET).coerceIn(0f, 1f)
            ),
            AchievementProgress(
                id = ID_ROADTRIPPER,
                title = "Roadtripper",
                description = "Play music while connected to Bluetooth or Car Audio.",
                unlocked = input.bluetoothPlaybackRecorded,
                unlockedAtMs = if (input.bluetoothPlaybackRecorded) {
                    unlockedAt[ID_ROADTRIPPER] ?: input.nowMs
                } else null,
                progressText = if (input.bluetoothPlaybackRecorded) "Bluetooth / Car Audio played" else "Connect Bluetooth or Car Audio",
                progressFraction = if (input.bluetoothPlaybackRecorded) 1f else 0f
            )
        )
    }

    /** Counts imported library playlists + user playlists + smart playlists without duplicates. */
    fun countPlaylists(
        importedPlaylistKeys: Set<String>,
        userPlaylists: List<UserPlaylistEntity>,
        smartPlaylists: List<SmartPlaylistEntity>
    ): Int {
        val userIds = userPlaylists.map { it.id }.toSet()
        val smartIds = smartPlaylists.map { it.id }.toSet()
        return (importedPlaylistKeys + userIds + smartIds).size
    }

    /** Extracts every playlist key stored on imported library tracks. */
    fun importedPlaylistKeys(libraryTracks: List<LibraryTrackEntity>): Set<String> {
        val gson = Gson()
        return libraryTracks.flatMap { track ->
            runCatching {
                gson.fromJson(track.playlistIdsJson, Array<String>::class.java)?.toList().orEmpty()
            }.getOrDefault(emptyList())
        }.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    private fun isLateNight(timestampMs: Long): Boolean {
        val hour = Calendar.getInstance().apply { timeInMillis = timestampMs }.get(Calendar.HOUR_OF_DAY)
        return hour >= 23 || hour < 4
    }

    private fun formatHours(hours: Double): String {
        val rounded = kotlin.math.round(hours * 10.0) / 10.0
        return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else String.format(java.util.Locale.US, "%.1f", rounded)
    }
}

/**
 * Persists unlock timestamps and the Roadtripper (Bluetooth / Car Audio) playback flag so
 * badges keep their original unlock dates across sessions.
 */
class AchievementStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun unlockedAt(): Map<String, Long> = AchievementEngine.allIds.mapNotNull { id ->
        val value = prefs.getLong("unlocked_$id", 0L)
        if (value > 0L) id to value else null
    }.toMap()

    fun unlockedAt(id: String): Long? = prefs.getLong("unlocked_$id", 0L).takeIf { it > 0L }

    /** Stores the first unlock time; later calls for the same achievement keep the original date. */
    fun markUnlocked(id: String, atMs: Long = System.currentTimeMillis()) {
        if (unlockedAt(id) != null) return
        prefs.edit().putLong("unlocked_$id", atMs.coerceAtLeast(1L)).apply()
    }

    fun syncUnlocks(achievements: List<AchievementProgress>) {
        val editor = prefs.edit()
        var changed = false
        achievements.forEach { achievement ->
            if (achievement.unlocked && unlockedAt(achievement.id) == null) {
                editor.putLong("unlocked_${achievement.id}", (achievement.unlockedAtMs ?: System.currentTimeMillis()).coerceAtLeast(1L))
                changed = true
            }
        }
        if (changed) editor.apply()
    }

    fun recordBluetoothPlayback() {
        if (!prefs.getBoolean(KEY_BLUETOOTH_PLAYED, false)) {
            prefs.edit().putBoolean(KEY_BLUETOOTH_PLAYED, true).apply()
        }
    }

    fun isBluetoothPlaybackRecorded(): Boolean = prefs.getBoolean(KEY_BLUETOOTH_PLAYED, false)

    companion object {
        private const val PREFS = "musifly_achievements"
        private const val KEY_BLUETOOTH_PLAYED = "bluetooth_playback_recorded"
    }
}
