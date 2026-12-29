package com.example.musifly.playback

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class StreamQuality(val maxAudioBitrate: Int, val label: String) {
    LOW(96_000, "Low"),
    NORMAL(160_000, "Normal"),
    HIGH(320_000, "High"),
    LOSSLESS(Int.MAX_VALUE, "Lossless / Hi-Fi")
}

enum class EqualizerPreset(val label: String) {
    FLAT("Flat"),
    VOCAL("Vocal"),
    BASS("Bass"),
    TREBLE("Treble"),
    JAZZ("Jazz")
}

data class PlaybackPreferences(
    val quality: StreamQuality = StreamQuality.NORMAL,
    val equalizerPreset: EqualizerPreset = EqualizerPreset.FLAT,
    val crossfadeSeconds: Int = 0,
    val sleepDeadlineEpochMs: Long? = null,
    val sleepFadeSeconds: Int = 30,
    val vocalReductionDb: Int = 0,
    val bassBoostDb: Int = 0,
    val vocalClarityDb: Int = 0,
    val loudnessGainDb: Int = 0
)

private val Context.playbackDataStore by preferencesDataStore(name = "playback_preferences")

class PlaybackPreferencesRepository(context: Context) {
    private val store = context.applicationContext.playbackDataStore

    val preferences: Flow<PlaybackPreferences> = store.data
        .catch { error ->
            if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
        }
        .map { values ->
            PlaybackPreferences(
                quality = values[QUALITY]?.let { value -> StreamQuality.entries.firstOrNull { it.name == value } }
                    ?: StreamQuality.NORMAL,
                equalizerPreset = values[EQ_PRESET]?.let { value -> EqualizerPreset.entries.firstOrNull { it.name == value } }
                    ?: EqualizerPreset.FLAT,
                crossfadeSeconds = (values[CROSSFADE_SECONDS] ?: 0).coerceIn(0, 12),
                sleepDeadlineEpochMs = values[SLEEP_DEADLINE],
                sleepFadeSeconds = (values[SLEEP_FADE_SECONDS] ?: 30).coerceIn(5, 60),
                vocalReductionDb = (values[VOCAL_REDUCTION_DB] ?: 0).coerceIn(0, 12),
                bassBoostDb = (values[BASS_BOOST_DB] ?: 0).coerceIn(0, 12),
                vocalClarityDb = (values[VOCAL_CLARITY_DB] ?: 0).coerceIn(0, 12),
                loudnessGainDb = (values[LOUDNESS_GAIN_DB] ?: 0).coerceIn(-6, 6)
            )
        }

    suspend fun setQuality(value: StreamQuality) = store.edit { it[QUALITY] = value.name }
    suspend fun setEqualizerPreset(value: EqualizerPreset) = store.edit { it[EQ_PRESET] = value.name }
    suspend fun setCrossfadeSeconds(value: Int) = store.edit { it[CROSSFADE_SECONDS] = value.coerceIn(0, 12) }
    suspend fun setSleepFadeSeconds(value: Int) = store.edit { it[SLEEP_FADE_SECONDS] = value.coerceIn(5, 60) }
    suspend fun setVocalReductionDb(value: Int) = store.edit { it[VOCAL_REDUCTION_DB] = value.coerceIn(0, 12) }
    suspend fun setBassBoostDb(value: Int) = store.edit { it[BASS_BOOST_DB] = value.coerceIn(0, 12) }
    suspend fun setVocalClarityDb(value: Int) = store.edit { it[VOCAL_CLARITY_DB] = value.coerceIn(0, 12) }
    suspend fun setLoudnessGainDb(value: Int) = store.edit { it[LOUDNESS_GAIN_DB] = value.coerceIn(-6, 6) }
    suspend fun setSleepDeadline(epochMs: Long?) = store.edit {
        if (epochMs == null) it.remove(SLEEP_DEADLINE) else it[SLEEP_DEADLINE] = epochMs
    }

    suspend fun startSleepTimer(minutes: Int) = setSleepDeadline(System.currentTimeMillis() + minutes * 60_000L)

    suspend fun snoozeSleepTimer(minutes: Int = 10) {
        val current = preferences.map { it.sleepDeadlineEpochMs }.first()
        val base = current?.takeIf { it > System.currentTimeMillis() } ?: System.currentTimeMillis()
        setSleepDeadline(base + minutes * 60_000L)
    }

    companion object {
        private val QUALITY = stringPreferencesKey("stream_quality")
        private val EQ_PRESET = stringPreferencesKey("equalizer_preset")
        private val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        private val SLEEP_DEADLINE = longPreferencesKey("sleep_deadline_epoch_ms")
        private val SLEEP_FADE_SECONDS = intPreferencesKey("sleep_fade_seconds")
        private val VOCAL_REDUCTION_DB = intPreferencesKey("vocal_reduction_db")
        private val BASS_BOOST_DB = intPreferencesKey("bass_boost_db")
        private val VOCAL_CLARITY_DB = intPreferencesKey("vocal_clarity_db")
        private val LOUDNESS_GAIN_DB = intPreferencesKey("loudness_gain_db")
    }
}
