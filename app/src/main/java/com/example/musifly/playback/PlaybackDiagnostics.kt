package com.example.musifly.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.musifly.data.LibraryTrackEntity

/** Small process-wide bridge for playback errors reported by the media service. */
object PlaybackDiagnostics {
    const val PLAYBACK_FAILURE_MESSAGE = "Track unavailable — tap to retry"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var clearJob: Job? = null
    private var generation = 0L
    private val mutableError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = mutableError.asStateFlow()
    private val mutableBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = mutableBuffering.asStateFlow()
    private var bufferingTimeout: Job? = null
    private var bufferingGeneration = 0L
    private val mutableMiniPlayerDismissed = MutableStateFlow(false)
    val isMiniPlayerDismissed: StateFlow<Boolean> = mutableMiniPlayerDismissed.asStateFlow()
    private val mutablePendingTrack = MutableStateFlow<LibraryTrackEntity?>(null)
    val pendingTrack: StateFlow<LibraryTrackEntity?> = mutablePendingTrack.asStateFlow()
    private var pendingSubmittedId: String? = null
    private var pendingPlaying = false
    private var pendingObserved = false

    @Synchronized
    internal fun setPendingTrack(track: LibraryTrackEntity?) {
        pendingSubmittedId = null
        pendingPlaying = false
        pendingObserved = false
        mutablePendingTrack.value = track
    }

    @Synchronized
    internal fun markPendingSubmitted(id: String) {
        if (mutablePendingTrack.value?.trackId == id) pendingSubmittedId = id
    }

    /** Keep the selected metadata visible until both the service and controller agree. */
    @Synchronized
    internal fun confirmPendingTrack(id: String?, playingInService: Boolean) {
        if (id == null || id != pendingSubmittedId) return
        if (playingInService) pendingPlaying = true else pendingObserved = true
        if (pendingPlaying && pendingObserved) {
            setPendingTrack(null)
            setBuffering(false)
        }
    }

    @Synchronized
    internal fun abandonPendingTrack(id: String) {
        if (mutablePendingTrack.value?.trackId == id) {
            setPendingTrack(null)
            setBuffering(false)
        }
    }

    @Synchronized
    fun publishPlaybackFailure(message: String = PLAYBACK_FAILURE_MESSAGE) {
        clearJob?.cancel()
        val current = ++generation
        mutableError.value = message
        clearJob = scope.launch {
            delay(3_000)
            synchronized(this@PlaybackDiagnostics) {
                if (generation == current) mutableError.value = null
            }
        }
    }

    @Synchronized
    fun clear() {
        clearJob?.cancel()
        generation++
        clearJob = null
        mutableError.value = null
    }
    @Synchronized
    fun setBuffering(buffering: Boolean) {
        bufferingTimeout?.cancel()
        val current = ++bufferingGeneration
        mutableBuffering.value = buffering
        bufferingTimeout = if (buffering) scope.launch {
            // A disconnected controller or failed request may never deliver a player callback.
            delay(30_000)
            synchronized(this@PlaybackDiagnostics) {
                if (current == bufferingGeneration) mutableBuffering.value = false
            }
        } else null
    }
    internal fun setMiniPlayerDismissed(dismissed: Boolean) {
        mutableMiniPlayerDismissed.value = dismissed
    }
}
