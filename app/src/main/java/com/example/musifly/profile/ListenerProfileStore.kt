package com.example.musifly.profile

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Rich listener identity shown in the profile sheet (name lives in [com.example.musifly.social.UserProfileRepository]). */
data class ListenerProfile(
    val bio: String = "",
    val badge: String = "",
    val avatarPath: String? = null,
    val hasProfile: Boolean = false,
    val adaptivePhotoTheme: Boolean = true
)

private val Context.listenerProfileStore by preferencesDataStore(name = "listener_profile")

/** DataStore-backed profile details: bio, listening badge, copied avatar path and adaptive theme toggle. */
class ListenerProfileRepository(context: Context) {
    private val store = context.applicationContext.listenerProfileStore

    val profile: Flow<ListenerProfile> = store.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { values ->
            ListenerProfile(
                bio = values[BIO].orEmpty(),
                badge = values[BADGE].orEmpty(),
                avatarPath = values[AVATAR_PATH],
                hasProfile = values[HAS_PROFILE] ?: false,
                adaptivePhotoTheme = values[ADAPTIVE_PHOTO_THEME] ?: true
            )
        }

    suspend fun saveAvatar(path: String?) = store.edit { values ->
        if (path == null) values.remove(AVATAR_PATH) else values[AVATAR_PATH] = path
        if (path != null) values[HAS_PROFILE] = true
    }

    suspend fun save(bio: String, badge: String) = store.edit { values ->
        values[BIO] = bio.trim()
        values[BADGE] = badge
        values[HAS_PROFILE] = true
    }

    suspend fun setAdaptivePhotoTheme(enabled: Boolean) = store.edit { values ->
        values[ADAPTIVE_PHOTO_THEME] = enabled
    }

    companion object {
        private val BIO = stringPreferencesKey("bio")
        private val BADGE = stringPreferencesKey("badge")
        private val AVATAR_PATH = stringPreferencesKey("avatar_path")
        private val HAS_PROFILE = booleanPreferencesKey("has_profile")
        private val ADAPTIVE_PHOTO_THEME = booleanPreferencesKey("adaptive_photo_theme")
    }
}

/**
 * Copies a gallery photo into internal storage (`filesDir/profile_avatar.jpg`) so the avatar
 * survives after the temporary content URI permission expires.
 */
object ProfileAvatarStorage {
    const val FILE_NAME = "profile_avatar.jpg"

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    suspend fun import(context: Context, uri: Uri): File = withContext(Dispatchers.IO) {
        val target = file(context)
        val temporary = File(target.parentFile, "$FILE_NAME.tmp")
        val input = context.contentResolver.openInputStream(uri)
            ?: error("The selected photo could not be opened.")
        input.use { source ->
            temporary.outputStream().use { output -> source.copyTo(output) }
        }
        if (target.exists() && !target.delete()) {
            error("Could not replace the previous profile photo.")
        }
        check(temporary.renameTo(target)) { "Could not store the profile photo." }
        target
    }
}
