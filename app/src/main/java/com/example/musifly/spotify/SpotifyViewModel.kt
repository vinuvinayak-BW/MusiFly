package com.example.musifly.spotify

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.musifly.AppErrors
import com.example.musifly.AppExceptionMonitor
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.SavedTrackEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SpotifyUiState(
    val clientId: String = "",
    val tracks: List<SavedTrackEntity> = emptyList(),
    val isBusy: Boolean = false,
    val message: String = "Connect Spotify to import your playlists."
)

class SpotifyViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("spotify_oauth", Context.MODE_PRIVATE)
    private val trackDao = MusiflyDatabase.get(appContext).savedTrackDao()
    private val tokenClient = SpotifyTokenClient(appContext)
    private val libraryTrackDao = MusiflyDatabase.get(appContext).libraryTrackDao()
    private val playlistRepository = SpotifyPlaylistRepository(SpotifyApi.create(), trackDao, libraryTrackDao)
    private val mutableUiState = MutableStateFlow(
        SpotifyUiState(clientId = preferences.getString(KEY_CLIENT_ID, "").orEmpty())
    )
    val uiState: StateFlow<SpotifyUiState> = mutableUiState.asStateFlow()
    private var callbackInProgress = false

    init {
        viewModelScope.launch {
            runCatching {
                trackDao.observeUnexpired(System.currentTimeMillis()).collect { tracks ->
                    mutableUiState.update { it.copy(tracks = tracks) }
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                AppExceptionMonitor.record(error, "Spotify combine cache")
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                runCatching { trackDao.deleteExpired(System.currentTimeMillis()) }
            }
        }
    }

    fun updateClientId(clientId: String) {
        preferences.edit().putString(KEY_CLIENT_ID, clientId).apply()
        mutableUiState.update { it.copy(clientId = clientId) }
    }

    fun connectSpotify() {
        val clientId = mutableUiState.value.clientId.trim()
        if (clientId.isBlank()) {
            mutableUiState.update { it.copy(message = "Enter the Client ID from your Spotify Developer app.") }
            return
        }
        runCatching { tokenClient.startAuthorization(clientId) }
            .onFailure { error ->
                AppExceptionMonitor.record(error, "Spotify startAuthorization")
                mutableUiState.update {
                    it.copy(message = AppErrors.friendlyMessage(error, "Could not open Spotify sign-in."))
                }
            }
    }

    fun handleAuthorizationRedirect(uri: Uri?) {
        if (uri?.scheme != "musifly" || uri.host != "spotify-callback" || callbackInProgress) return
        callbackInProgress = true
        viewModelScope.launch {
            mutableUiState.update { it.copy(isBusy = true, message = "Signing in and syncing playlists…") }
            try {
                val token = tokenClient.exchangeRedirect(uri, mutableUiState.value.clientId)
                val summary = playlistRepository.fetchAndCachePlaylists(token)
                val detail = if (summary.skippedPlaylists == 0) "" else " ${summary.skippedPlaylists} playlist(s) were unavailable."
                mutableUiState.update {
                    it.copy(isBusy = false, message = "Imported ${summary.trackCount} tracks from Spotify.$detail")
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                AppExceptionMonitor.record(error, "Spotify auth/sync")
                val message = AppErrors.friendlyMessage(error, "Spotify sync failed. Please try again.")
                mutableUiState.update { it.copy(isBusy = false, message = message) }
            } finally {
                callbackInProgress = false
            }
        }
    }

    fun clearLocalCache() {
        viewModelScope.launch {
            runCatching {
                trackDao.replaceAll(emptyList())
                libraryTrackDao.deleteAll()
            }.onSuccess {
                mutableUiState.update { it.copy(message = "Local Spotify metadata cache cleared.") }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                AppExceptionMonitor.record(error, "Spotify clearLocalCache")
                mutableUiState.update {
                    it.copy(message = AppErrors.friendlyMessage(error, "Could not clear the local cache."))
                }
            }
        }
    }

    override fun onCleared() {
        tokenClient.close()
        super.onCleared()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SpotifyViewModel(context) as T
    }

    companion object {
        private const val KEY_CLIENT_ID = "client_id"
    }
}
