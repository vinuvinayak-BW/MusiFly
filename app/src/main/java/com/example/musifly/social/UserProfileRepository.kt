package com.example.musifly.social

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class UserProfile(
    val userId: String,
    val displayName: String
)

/**
 * Lightweight local profile used for ownership, collaboration roles and jam identity.
 * A real account backend can replace this repository without touching the feature code.
 */
class UserProfileRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _profile = MutableStateFlow(loadProfile())
    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    fun current(): UserProfile = _profile.value

    fun setDisplayName(name: String) {
        val trimmed = name.trim().take(40).ifBlank { DEFAULT_NAME }
        synchronized(lock) {
            prefs.edit().putString(KEY_DISPLAY_NAME, trimmed).apply()
            _profile.value = _profile.value.copy(displayName = trimmed)
        }
    }

    /**
     * Switches to an alternate local profile. This makes it possible to exercise
     * multi-user collaboration and jam flows on a single device (and in tests).
     */
    fun switchProfile(userId: String, displayName: String) {
        val cleanId = userId.trim().ifBlank { return }
        val cleanName = displayName.trim().take(40).ifBlank { "Listener" }
        synchronized(lock) {
            prefs.edit()
                .putString(KEY_USER_ID, cleanId)
                .putString(KEY_DISPLAY_NAME, cleanName)
                .apply()
            _profile.value = UserProfile(cleanId, cleanName)
        }
    }

    fun resetDemoProfile() {
        switchProfile(DEFAULT_PROFILE_ID, DEFAULT_NAME)
    }

    private fun loadProfile(): UserProfile {
        val id = prefs.getString(KEY_USER_ID, null)?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString().also { prefs.edit().putString(KEY_USER_ID, it).apply() }
        val name = prefs.getString(KEY_DISPLAY_NAME, DEFAULT_NAME)?.takeIf { it.isNotBlank() } ?: DEFAULT_NAME
        return UserProfile(id, name)
    }

    companion object {
        const val DEFAULT_PROFILE_ID = "local-user"
        const val DEFAULT_NAME = "You"
        private const val PREFS = "musifly_social_profile"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_DISPLAY_NAME = "display_name"

        @Volatile private var instance: UserProfileRepository? = null

        fun get(context: Context): UserProfileRepository = instance ?: synchronized(this) {
            instance ?: UserProfileRepository(context).also { instance = it }
        }
    }
}
