package com.example.musifly.playback

import android.os.Bundle
import androidx.media3.common.MediaItem

data class TrackDetails(
    val writers: String?,
    val producers: String?,
    val label: String?,
    val bpm: Double?,
    val musicalKey: String?,
    val energy: Double?,
    val mood: String?
) {
    companion object {
        fun from(item: MediaItem?): TrackDetails {
            val extras = item?.mediaMetadata?.extras ?: Bundle.EMPTY
            return TrackDetails(
                writers = extras.getString(KEY_WRITERS).cleanOrNull(),
                producers = extras.getString(KEY_PRODUCERS).cleanOrNull(),
                label = extras.getString(KEY_LABEL).cleanOrNull(),
                bpm = extras.getDoubleOrNull(KEY_BPM)?.takeIf { it in 20.0..300.0 },
                musicalKey = extras.getString(KEY_KEY).cleanOrNull(),
                energy = extras.getDoubleOrNull(KEY_ENERGY)?.takeIf { it in 0.0..1.0 },
                mood = extras.getString(KEY_MOOD).cleanOrNull()
            )
        }

        const val KEY_WRITERS = "musifly.credits.writers"
        const val KEY_PRODUCERS = "musifly.credits.producers"
        const val KEY_LABEL = "musifly.credits.label"
        const val KEY_BPM = "musifly.analysis.bpm"
        const val KEY_KEY = "musifly.analysis.key"
        const val KEY_ENERGY = "musifly.analysis.energy"
        const val KEY_MOOD = "musifly.analysis.mood"

        private fun String?.cleanOrNull(): String? = this?.trim()?.takeIf(String::isNotEmpty)
        private fun Bundle.getDoubleOrNull(key: String): Double? = if (containsKey(key)) getDouble(key) else null
    }
}
