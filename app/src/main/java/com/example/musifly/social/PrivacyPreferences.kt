package com.example.musifly.social

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.musifly.data.ActivityAudience
import com.example.musifly.data.PlaylistVisibility
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class NowPlayingAudience(val label: String) {
    NO_ONE("No one"),
    FRIENDS("Friends"),
    EVERYONE("Everyone");

    companion object {
        fun from(value: String?): NowPlayingAudience =
            entries.firstOrNull { it.name == value } ?: FRIENDS
    }
}

data class PrivacyPreferences(
    val privateListening: Boolean = false,
    val privateSessionEndsAtEpochMs: Long? = null,
    val defaultPlaylistVisibility: PlaylistVisibility = PlaylistVisibility.PRIVATE,
    val nowPlayingAudience: NowPlayingAudience = NowPlayingAudience.FRIENDS,
    val listeningHistorySharing: Boolean = true,
    val playlistActivitySharing: Boolean = true,
    val jamActivitySharing: Boolean = true,
    val appearOnline: Boolean = true,
    val allowCollaborationInvites: Boolean = true,
    val allowJamInvites: Boolean = true,
    val profileVisibility: ActivityAudience = ActivityAudience.FRIENDS
) {
    /** True while a private listening session is active and has not expired. */
    fun isPrivateActive(now: Long = System.currentTimeMillis()): Boolean =
        privateListening && (privateSessionEndsAtEpochMs == null || privateSessionEndsAtEpochMs > now)
}

private val Context.privacyDataStore by preferencesDataStore(name = "privacy_preferences")

class PrivacySettingsRepository(context: Context) {
    private val store = context.applicationContext.privacyDataStore

    val preferences: Flow<PrivacyPreferences> = store.data
        .catch { error ->
            if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
        }
        .map { values -> values.toPrivacyPreferences() }

    suspend fun current(now: Long = System.currentTimeMillis()): PrivacyPreferences {
        val value = preferences.first()
        if (value.privateListening && !value.isPrivateActive(now)) {
            clearExpiredPrivateSession()
            return value.copy(privateListening = false, privateSessionEndsAtEpochMs = null)
        }
        return value
    }

    suspend fun enablePrivateSession(durationMinutes: Int = DEFAULT_PRIVATE_DURATION_MINUTES) {
        val minutes = durationMinutes.coerceIn(1, 24 * 60)
        store.edit { values ->
            values[PRIVATE_LISTENING] = true
            values[PRIVATE_ENDS_AT] = System.currentTimeMillis() + minutes * 60_000L
        }
    }

    suspend fun disablePrivateSession() {
        store.edit { values ->
            values[PRIVATE_LISTENING] = false
            values.remove(PRIVATE_ENDS_AT)
        }
    }

    suspend fun togglePrivateSession(durationMinutes: Int = DEFAULT_PRIVATE_DURATION_MINUTES) {
        if (current().isPrivateActive()) disablePrivateSession() else enablePrivateSession(durationMinutes)
    }

    /** Extends an active private session (called periodically while the app is in use). */
    suspend fun refreshPrivateSession(durationMinutes: Int = DEFAULT_PRIVATE_DURATION_MINUTES) {
        val value = preferences.first()
        if (!value.isPrivateActive()) return
        store.edit { values ->
            values[PRIVATE_ENDS_AT] = System.currentTimeMillis() + durationMinutes.coerceIn(1, 24 * 60) * 60_000L
        }
    }

    /** Ends an expired private session. Safe to call often; it is a no-op when nothing expired. */
    suspend fun expireIfNeeded(now: Long = System.currentTimeMillis()): Boolean {
        val value = preferences.first()
        if (value.privateListening && !value.isPrivateActive(now)) {
            clearExpiredPrivateSession()
            return true
        }
        return false
    }

    private suspend fun clearExpiredPrivateSession() {
        store.edit { values ->
            values[PRIVATE_LISTENING] = false
            values.remove(PRIVATE_ENDS_AT)
        }
    }

    suspend fun setDefaultPlaylistVisibility(value: PlaylistVisibility) = store.edit {
        it[DEFAULT_VISIBILITY] = value.name
    }

    suspend fun setNowPlayingAudience(value: NowPlayingAudience) = store.edit {
        it[NOW_PLAYING_AUDIENCE] = value.name
    }

    suspend fun setListeningHistorySharing(enabled: Boolean) = store.edit { it[SHARE_HISTORY] = enabled }
    suspend fun setPlaylistActivitySharing(enabled: Boolean) = store.edit { it[SHARE_PLAYLIST_ACTIVITY] = enabled }
    suspend fun setJamActivitySharing(enabled: Boolean) = store.edit { it[SHARE_JAM_ACTIVITY] = enabled }
    suspend fun setAppearOnline(enabled: Boolean) = store.edit { it[APPEAR_ONLINE] = enabled }
    suspend fun setAllowCollaborationInvites(enabled: Boolean) = store.edit { it[ALLOW_COLLAB_INVITES] = enabled }
    suspend fun setAllowJamInvites(enabled: Boolean) = store.edit { it[ALLOW_JAM_INVITES] = enabled }
    suspend fun setProfileVisibility(value: ActivityAudience) = store.edit { it[PROFILE_VISIBILITY] = value.name }

    private fun androidx.datastore.preferences.core.Preferences.toPrivacyPreferences(): PrivacyPreferences =
        PrivacyPreferences(
            privateListening = this[PRIVATE_LISTENING] ?: false,
            privateSessionEndsAtEpochMs = this[PRIVATE_ENDS_AT],
            defaultPlaylistVisibility = PlaylistVisibility.from(this[DEFAULT_VISIBILITY]),
            nowPlayingAudience = NowPlayingAudience.from(this[NOW_PLAYING_AUDIENCE]),
            listeningHistorySharing = this[SHARE_HISTORY] ?: true,
            playlistActivitySharing = this[SHARE_PLAYLIST_ACTIVITY] ?: true,
            jamActivitySharing = this[SHARE_JAM_ACTIVITY] ?: true,
            appearOnline = this[APPEAR_ONLINE] ?: true,
            allowCollaborationInvites = this[ALLOW_COLLAB_INVITES] ?: true,
            allowJamInvites = this[ALLOW_JAM_INVITES] ?: true,
            profileVisibility = ActivityAudience.entries.firstOrNull { it.name == this[PROFILE_VISIBILITY] }
                ?: ActivityAudience.FRIENDS
        )

    companion object {
        const val DEFAULT_PRIVATE_DURATION_MINUTES = 6 * 60

        private val PRIVATE_LISTENING = booleanPreferencesKey("private_listening")
        private val PRIVATE_ENDS_AT = longPreferencesKey("private_ends_at_epoch_ms")
        private val DEFAULT_VISIBILITY = stringPreferencesKey("default_playlist_visibility")
        private val NOW_PLAYING_AUDIENCE = stringPreferencesKey("now_playing_audience")
        private val SHARE_HISTORY = booleanPreferencesKey("share_listening_history")
        private val SHARE_PLAYLIST_ACTIVITY = booleanPreferencesKey("share_playlist_activity")
        private val SHARE_JAM_ACTIVITY = booleanPreferencesKey("share_jam_activity")
        private val APPEAR_ONLINE = booleanPreferencesKey("appear_online")
        private val ALLOW_COLLAB_INVITES = booleanPreferencesKey("allow_collaboration_invites")
        private val ALLOW_JAM_INVITES = booleanPreferencesKey("allow_jam_invites")
        private val PROFILE_VISIBILITY = stringPreferencesKey("profile_visibility")
    }
}
