package com.example.musifly.devices

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.musifly.playback.EqualizerPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Per-device sound profile applied automatically when a Bluetooth output connects. */
data class AudioOutputProfile(
    val deviceKey: String,
    val deviceName: String,
    val eqPreset: EqualizerPreset = EqualizerPreset.FLAT,
    val bassBoostDb: Int = 0,
    val vocalClarityDb: Int = 0,
    val loudnessGainDb: Int = 0,
    val autoApply: Boolean = true
)

private val Context.audioOutputProfileStore by preferencesDataStore(name = "audio_output_profiles")

/**
 * Persists [AudioOutputProfile]s keyed by Bluetooth MAC address (or device name when the
 * address is unavailable) so a car head unit or speaker always gets the same tuning.
 */
class AudioOutputProfileRepository(context: Context) {
    private val store = context.applicationContext.audioOutputProfileStore

    val profiles: Flow<List<AudioOutputProfile>> = store.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { values -> decodeProfiles(values[PROFILES]) }

    suspend fun profileFor(deviceKey: String): AudioOutputProfile? =
        profiles.first().firstOrNull { it.deviceKey == deviceKey }

    suspend fun save(profile: AudioOutputProfile) {
        store.edit { values ->
            val updated = decodeProfiles(values[PROFILES])
                .filterNot { it.deviceKey == profile.deviceKey } + profile
            values[PROFILES] = encodeProfiles(updated)
        }
    }

    suspend fun remove(deviceKey: String) {
        store.edit { values ->
            val updated = decodeProfiles(values[PROFILES]).filterNot { it.deviceKey == deviceKey }
            values[PROFILES] = encodeProfiles(updated)
        }
    }

    companion object {
        private val PROFILES = stringPreferencesKey("profiles_json")

        internal fun encodeProfiles(profiles: List<AudioOutputProfile>): String {
            val array = JSONArray()
            profiles.forEach { profile ->
                array.put(
                    JSONObject().apply {
                        put("deviceKey", profile.deviceKey)
                        put("deviceName", profile.deviceName)
                        put("eqPreset", profile.eqPreset.name)
                        put("bassBoostDb", profile.bassBoostDb)
                        put("vocalClarityDb", profile.vocalClarityDb)
                        put("loudnessGainDb", profile.loudnessGainDb)
                        put("autoApply", profile.autoApply)
                    }
                )
            }
            return array.toString()
        }

        internal fun decodeProfiles(raw: String?): List<AudioOutputProfile> = runCatching {
            val array = JSONArray(raw ?: "[]")
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val deviceKey = item.optString("deviceKey")
                    if (deviceKey.isBlank()) continue
                    add(
                        AudioOutputProfile(
                            deviceKey = deviceKey,
                            deviceName = item.optString("deviceName").ifBlank { "Audio device" },
                            eqPreset = EqualizerPreset.entries.firstOrNull { it.name == item.optString("eqPreset") }
                                ?: EqualizerPreset.FLAT,
                            bassBoostDb = item.optInt("bassBoostDb", 0).coerceIn(0, 12),
                            vocalClarityDb = item.optInt("vocalClarityDb", 0).coerceIn(0, 12),
                            loudnessGainDb = item.optInt("loudnessGainDb", 0).coerceIn(-6, 6),
                            autoApply = item.optBoolean("autoApply", true)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
