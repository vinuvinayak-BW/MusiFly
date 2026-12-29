package com.example.musifly

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import com.example.musifly.playback.ActivePlaybackAudio
import com.example.musifly.playback.UsbBitPerfectController
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.example.musifly.data.JamQueueItemEntity
import com.example.musifly.data.OfflineCachedTrackEntity
import com.example.musifly.data.ImportedPlaylistMetaEntity
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.OfflineTrackEntity
import com.example.musifly.data.PlaylistTrackEntity
import com.example.musifly.data.PlaylistVisibility
import com.example.musifly.data.SmartPlaylistRepository
import com.example.musifly.data.UserPlaylistEntity
import com.example.musifly.achievements.AchievementStore
import com.example.musifly.achievements.ListeningHistoryLogger
import com.example.musifly.devices.AudioOutputKind
import com.example.musifly.devices.SpeakerConnectManager
import com.example.musifly.devices.WearPlaybackState
import com.example.musifly.devices.WearStatePublisher
import com.example.musifly.devices.readAudioOutputDevices
import com.example.musifly.offline.EncryptedOfflineAudio
import com.example.musifly.offline.OfflinePlayTracker
import com.example.musifly.offline.OfflineCacheManager
import com.example.musifly.offline.OfflineAwareDataSourceFactory
import com.example.musifly.playback.DualExoPlayerManager
import com.example.musifly.playback.EqualizerPreset
import com.example.musifly.playback.MediaSessionCommands
import com.example.musifly.playback.PlaybackPreferences
import com.example.musifly.playback.PlaybackPreferencesRepository
import com.example.musifly.playback.PlaybackDiagnostics
import com.example.musifly.playback.PlaybackKeys
import com.example.musifly.playback.PlaybackRepeatState
import com.example.musifly.playback.PlaybackResumptionStore
import com.example.musifly.playback.QueueManager
import com.example.musifly.data.RecentSearchEntity
import com.example.musifly.playback.StreamUrlCache
import com.example.musifly.playback.SavedPlaybackItem
import com.example.musifly.playback.SavedPlaybackState
import com.example.musifly.playback.StreamQuality
import com.example.musifly.playback.toActiveAudioFormat
import com.example.musifly.social.JamRole
import com.example.musifly.social.JamSessionManager
import com.example.musifly.social.JamSnapshot
import com.example.musifly.social.PrivacyPreferences
import com.example.musifly.social.PrivacySettingsRepository
import com.example.musifly.social.SocialActivityRepository
import com.example.musifly.social.UserProfileRepository
import com.example.musifly.streaming.ResolvedAudioTrack
import com.example.musifly.streaming.StreamResolverRepository
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.coroutines.coroutineContext

@UnstableApi
class MusicPlaybackService : MediaLibraryService() {
    private lateinit var playerManager: DualExoPlayerManager
    private val primaryPlayer: ExoPlayer get() = playerManager.primaryPlayer
    private val secondaryPlayer: ExoPlayer get() = playerManager.secondaryPlayer
    private val primaryTrackSelector: DefaultTrackSelector get() = playerManager.primaryTrackSelector
    private val secondaryTrackSelector: DefaultTrackSelector get() = playerManager.secondaryTrackSelector
    private var librarySession: MediaLibrarySession? = null
    private lateinit var preferencesRepository: PlaybackPreferencesRepository
    private lateinit var privacyRepository: PrivacySettingsRepository
    private lateinit var profileRepository: UserProfileRepository
    private lateinit var socialActivityRepository: SocialActivityRepository
    private lateinit var jamManager: JamSessionManager
    private lateinit var speakerManager: SpeakerConnectManager
    private lateinit var wearPublisher: WearStatePublisher
    private lateinit var resumptionStore: PlaybackResumptionStore
    private lateinit var database: MusiflyDatabase
    private lateinit var offlinePlayTracker: OfflinePlayTracker
    private lateinit var listeningHistoryLogger: ListeningHistoryLogger
    private lateinit var achievementStore: AchievementStore
    private val trackRepository = StreamResolverRepository()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun rememberSearchPlayback(item: MediaItem?) {
        val metadata = item?.mediaMetadata ?: return
        val extras = metadata.extras ?: return
        if (!extras.getBoolean(QueueManager.FROM_SEARCH)) return
        val title = metadata.title?.toString().orEmpty()
        val artist = metadata.artist?.toString().orEmpty()
        if (title.isBlank()) return
        val entry = RecentSearchEntity(
            id = "track:${item.mediaId}", kind = "track", query = "", title = title, artist = artist,
            sourceUrl = extras.getString("com.example.musifly.SOURCE_URL").orEmpty(),
            artworkUrl = metadata.artworkUri?.toString().orEmpty(),
            platform = extras.getString("com.example.musifly.SOURCE_PLATFORM").orEmpty(),
            durationMs = extras.getLong(QueueManager.SEARCH_DURATION),
            updatedAtMs = System.currentTimeMillis()
        )
        serviceScope.launch {
            try {
                if (!privacyRepository.current().isPrivateActive()) {
                    database.recentSearchDao().upsert(entry)
                    database.recentSearchDao().trim("track")
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "Save recent search playback")
            }
        }
    }
    private var usbMixer: UsbBitPerfectController? = null
    private val decoderFormats = java.util.IdentityHashMap<ExoPlayer, Pair<String, Format>>()
    private val outputConfigs = java.util.IdentityHashMap<ExoPlayer, AudioSink.AudioTrackConfig>()
    private var preferences = PlaybackPreferences()
    private var privacyPreferences = PrivacyPreferences()
    private var crossfadeDurationMs = 0L
    private var crossfadeJob: Job? = null
    private var bufferingWatchdogJob: Job? = null
    private var automationJob: Job? = null
    private var preloadJob: Job? = null
    private var eqJob: Job? = null
    private val equalizers = mutableMapOf<Int, Equalizer>()
    private var activePlaylistId: String? = null
    private var playlistJob: Job? = null
    private var effectiveEqPreset = EqualizerPreset.FLAT
    private var sleepGain = 1f
    private var primaryFadeGain = 1f
    private var secondaryFadeGain = 1f
    private var internalPlayerMutation = false
    private var transitionTargetIndex = -1
    private var lastSocialTrackKey: String? = null
    private var hostJamQueueSignature: String = ""
    private var guestJamQueueSignature: String = ""
    private var loopTick = 0L
    private val retriedErrorMediaIds = LinkedHashSet<String>()
    private val failedErrorMediaIds = LinkedHashSet<String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var foregroundFallback: Runnable? = null
    private var preloadRetryBlockedUntilMs = 0L
    private var lastAutomationErrorAtMs = 0L
    private var repeatingTrackId: String? = null
    private var repeatingTrackIndex: Int = -1
    private var repeatRestartPending: Boolean = false

    private val primaryListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) = attachEqualizer(audioSessionId)

        override fun onTracksChanged(tracks: Tracks) = listenerSafely("primary.onTracksChanged") {
            selectHiFiRepresentation(primaryPlayer, primaryTrackSelector, tracks)
        }

        override fun onPlayerError(error: PlaybackException) {
            bufferingWatchdogJob?.cancel()
            bufferingWatchdogJob = null
            PlaybackDiagnostics.setBuffering(false)
            handlePrimaryPlayerError(error)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            refreshActiveAudio()
            if (primaryPlayer.isPlaying) {
                PlaybackDiagnostics.confirmPendingTrack(mediaItem?.mediaId, playingInService = true)
            }
            if (::offlinePlayTracker.isInitialized) offlinePlayTracker.finish()
            if (mediaItem != null) PlaybackDiagnostics.setMiniPlayerDismissed(false)
            mediaItem?.let(::fillMissingDirectArtwork)
            if (primaryPlayer.isPlaying) rememberSearchPlayback(mediaItem)
            val repeatEnabled = PlaybackRepeatState.isRepeatEnabled.value
            if (repeatEnabled && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                repeatingTrackIndex >= 0 && primaryPlayer.currentMediaItemIndex != repeatingTrackIndex
            ) {
                if (handleRepeatOneCompletion()) return
            } else if (repeatEnabled && !internalPlayerMutation && mediaItem != null) {
                when (reason) {
                    Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> {
                        if (mediaItem.mediaId != repeatingTrackId || primaryPlayer.currentMediaItemIndex != repeatingTrackIndex) {
                            PlaybackRepeatState.reset()
                        }
                    }
                    Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> {
                        if (mediaItem.mediaId != repeatingTrackId) PlaybackRepeatState.reset()
                        else repeatingTrackIndex = primaryPlayer.currentMediaItemIndex
                    }
                    else -> Unit
                }
            }
            if (internalPlayerMutation) return
            listenerSafely("primary.onMediaItemTransition") {
                preloadRetryBlockedUntilMs = 0L
                cancelCrossfade(resetSecondary = true)
                updatePlaylist(mediaItem)
                recordSocialPlayback(mediaItem)
                listeningHistoryLogger.onTrackChanged(mediaItem, primaryPlayer.isPlaying)
                if (primaryPlayer.isPlaying) recordBluetoothPlaybackIfNeeded()
                publishBridgedState()
                saveResumptionState()
            }
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (!internalPlayerMutation && reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                cancelCrossfade(resetSecondary = true)
            }
            listenerSafely("primary.onPositionDiscontinuity") {
                publishBridgedState()
                saveResumptionState()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) requestNormalAudioMode()
            if (!playWhenReady && !internalPlayerMutation) cancelCrossfade(resetSecondary = true)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) PlaybackDiagnostics.setMiniPlayerDismissed(false)
            listenerSafely("primary.onIsPlayingChanged") {
                if (isPlaying) {
                    PlaybackDiagnostics.confirmPendingTrack(primaryPlayer.currentMediaItem?.mediaId, playingInService = true)
                    rememberSearchPlayback(primaryPlayer.currentMediaItem)
                    PlaybackDiagnostics.clear()
                    listeningHistoryLogger.onPlayingStarted(primaryPlayer.currentMediaItem)
                    recordBluetoothPlaybackIfNeeded()
                } else {
                    listeningHistoryLogger.onPlayingPaused()
                }
                publishBridgedState()
                saveResumptionState()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            PlaybackDiagnostics.setBuffering(
                playbackState == Player.STATE_BUFFERING && primaryPlayer.playWhenReady
            )
            if (playbackState == Player.STATE_READY || playbackState == Player.STATE_IDLE) {
                bufferingWatchdogJob?.cancel()
                bufferingWatchdogJob = null
                PlaybackDiagnostics.setBuffering(false)
            }
            if (playbackState == Player.STATE_IDLE) cancelCrossfade(resetSecondary = true)
            if (playbackState == Player.STATE_BUFFERING) startBufferingWatchdog()
            if (playbackState == Player.STATE_READY) {
                repeatRestartPending = false
                if (!privacyPreferences.privateListening) {
                    val item = primaryPlayer.currentMediaItem
                    val duration = primaryPlayer.duration
                    if (item != null) serviceScope.launch {
                        try { OfflineCacheManager.getOrNull(this@MusicPlaybackService)?.indexStream(item, duration) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) { AppExceptionMonitor.record(error, "Index cached stream") }
                    }
                }
            }
            if (playbackState == Player.STATE_ENDED && !repeatRestartPending) {
                if (!handleRepeatOneCompletion()) QueueManager.advanceDirectQueue(primaryPlayer)
            }
            if (playbackState == Player.STATE_ENDED) offlinePlayTracker.finish()
            listenerSafely("primary.onPlaybackStateChanged") { publishBridgedState() }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (!internalPlayerMutation) cancelCrossfade(resetSecondary = true)
            listenerSafely("primary.onShuffleModeEnabledChanged") { publishBridgedState() }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (PlaybackRepeatState.isRepeatEnabled.value && repeatMode != Player.REPEAT_MODE_OFF) {
                primaryPlayer.repeatMode = Player.REPEAT_MODE_OFF
            }
            if (!internalPlayerMutation) cancelCrossfade(resetSecondary = true)
            listenerSafely("primary.onRepeatModeChanged") { publishBridgedState() }
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (!internalPlayerMutation) {
                cancelCrossfade(resetSecondary = true)
                preloadNextTrack()
            }
            listenerSafely("primary.onTimelineChanged") {
                publishBridgedState()
                saveResumptionState()
            }
        }
    }

    private val secondaryAudioListener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) = listenerSafely("secondary.onTracksChanged") {
            selectHiFiRepresentation(secondaryPlayer, secondaryTrackSelector, tracks)
        }
        override fun onAudioSessionIdChanged(audioSessionId: Int) = attachEqualizer(audioSessionId)
        override fun onPlayerError(error: PlaybackException) {
            AppExceptionMonitor.record(error, "secondaryPlayer")
            // Avoid a tight preload/cancel loop when the next stream is also broken.
            preloadRetryBlockedUntilMs = System.currentTimeMillis() + PRELOAD_ERROR_BACKOFF_MS
            if (!internalPlayerMutation) cancelCrossfade(resetSecondary = true)
        }
    }

    private inline fun listenerSafely(source: String, block: () -> Unit) {
        try {
            block()
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, source)
        }
    }

    private inline fun <T> mutatePlayer(block: () -> T): T {
        internalPlayerMutation = true
        return try {
            block()
        } finally {
            internalPlayerMutation = false
        }
    }

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PlaybackPreferencesRepository(this)
        privacyRepository = PrivacySettingsRepository(this)
        profileRepository = UserProfileRepository.get(this)
        database = MusiflyDatabase.get(this)
        offlinePlayTracker = OfflinePlayTracker(database.offlineCacheDao(), database.offlineTrackDao(), serviceScope)
        socialActivityRepository = SocialActivityRepository(
            database.socialActivityDao(),
            privacyRepository,
            profileRepository
        )
        listeningHistoryLogger = ListeningHistoryLogger(database.listeningHistoryDao())
        achievementStore = AchievementStore(this)
        jamManager = JamSessionManager.get(this)
        speakerManager = SpeakerConnectManager.get(this)
        wearPublisher = WearStatePublisher(this)
        resumptionStore = PlaybackResumptionStore(this)

        if (Build.VERSION.SDK_INT >= 34) usbMixer = UsbBitPerfectController(this)
        val primarySelector = DefaultTrackSelector(this)
        val secondarySelector = DefaultTrackSelector(this)
        playerManager = DualExoPlayerManager(
            createPlayer(primarySelector), createPlayer(secondarySelector), primarySelector, secondarySelector
        )
        primaryPlayer.addListener(primaryListener)
        secondaryPlayer.addListener(secondaryAudioListener)

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        librarySession = MediaLibrarySession.Builder(this, primaryPlayer, LibraryCallback())
            .setId("MusiflyLibrary")
            .setSessionActivity(sessionActivity)
            .setCustomLayout(sessionLayout())
            .build()

        serviceScope.launch {
            PlaybackRepeatState.isRepeatEnabled.collect { enabled -> configureLimitedRepeat(enabled) }
        }
        serviceScope.launch {
            try {
                preferencesRepository.preferences.collectLatest { value ->
                    preferences = value
                    crossfadeDurationMs = value.crossfadeSeconds * 1_000L
                    listenerSafely("preferences.applyTrackQuality") { applyTrackQuality(value) }
                    if (activePlaylistId == null) applyEqualizerPreset(value.equalizerPreset)
                    else applyEqualizerPreset(effectiveEqPreset)
                    updatePlaylist(primaryPlayer.currentMediaItem)
                    preloadNextTrack()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "preferences collector")
            }
        }
        serviceScope.launch {
            try {
                privacyRepository.preferences.collectLatest { value ->
                    privacyPreferences = value
                    listenerSafely("privacy.publishBridgedState") { publishBridgedState() }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "privacy collector")
            }
        }
        automationJob = serviceScope.launch { playbackAutomationLoop() }
        updatePlaylist(primaryPlayer.currentMediaItem)
        publishBridgedState()
        saveResumptionState()
    }

    /**
     * Android 14+ throws ForegroundServiceDidNotStartInTimeException when a service started via
     * startForegroundService() (Android Auto, Bluetooth media buttons, Wear) fails to call
     * startForeground() within the platform window. Media3 1.11 normally promotes the service
     * when its controller connects; the fallback below guarantees a timely foreground start even
     * if the controller is delayed while the phone is locked.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = try {
            super.onStartCommand(intent, flags, startId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "MusicPlaybackService.onStartCommand")
            START_STICKY
        }
        scheduleForegroundFallback()
        return result
    }

    private fun scheduleForegroundFallback() {
        foregroundFallback?.let(mainHandler::removeCallbacks)
        val check = Runnable {
            foregroundFallback = null
            if (!isPlaybackOngoing()) startIdleForegroundSafely()
        }
        foregroundFallback = check
        mainHandler.postDelayed(check, FOREGROUND_FALLBACK_DELAY_MS)
    }

    private fun startIdleForegroundSafely() {
        if (isPlaybackOngoing()) return
        try {
            val notificationManager = getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && notificationManager != null) {
                val channel = NotificationChannel(
                    FALLBACK_CHANNEL_ID,
                    "Playback",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps Musifly playback ready for car, watch and lock-screen controls."
                    setShowBadge(false)
                }
                notificationManager.createNotificationChannel(channel)
            }
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentIntent = PendingIntent.getActivity(
                this,
                1,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(this, FALLBACK_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_session_private)
                .setContentTitle(getString(R.string.app_name))
                .setContentText("Ready to play")
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build()
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
            // Use Media3's default notification id so its next update replaces this placeholder.
            ServiceCompat.startForeground(this, MEDIA_NOTIFICATION_ID, notification, type)
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "startIdleForegroundSafely")
            // If the OS forbids a foreground start, do not crash the process; stop cleanly.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                error !is android.app.ForegroundServiceStartNotAllowedException
            ) {
                runCatching { stopSelf() }
            }
        }
    }

    private fun sessionLayout(): List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName("Shuffle")
            .setSessionCommand(SessionCommand(MediaSessionCommands.ACTION_SHUFFLE_UPCOMING, Bundle.EMPTY))
            .build(),
        CommandButton.Builder(CommandButton.ICON_REPEAT_OFF)
            .setDisplayName("Repeat")
            .setSessionCommand(SessionCommand(MediaSessionCommands.ACTION_CYCLE_REPEAT, Bundle.EMPTY))
            .build(),
        CommandButton.Builder(CommandButton.ICON_REPEAT_ONE)
            .setDisplayName("Repeat current song (3 replays)")
            .setSessionCommand(SessionCommand(MediaSessionCommands.ACTION_TOGGLE_REPEAT_ONE_LIMITED, Bundle.EMPTY))
            .build(),
        CommandButton.Builder(CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName("Like")
            .setSessionCommand(SessionCommand(MediaSessionCommands.ACTION_TOGGLE_LIKE, Bundle.EMPTY))
            .build(),
        CommandButton.Builder()
            .setIconResId(R.drawable.ic_session_private)
            .setDisplayName("Private session")
            .setSessionCommand(SessionCommand(MediaSessionCommands.ACTION_TOGGLE_PRIVATE, Bundle.EMPTY))
            .build(),
        CommandButton.Builder(CommandButton.ICON_STOP)
            .setDisplayName("Stop and dismiss player")
            .setSessionCommand(SessionCommand(MediaSessionCommands.ACTION_STOP_AND_DISMISS, Bundle.EMPTY))
            .build()
    )

    private fun configureLimitedRepeat(enabled: Boolean) {
        if (enabled) {
            val item = primaryPlayer.currentMediaItem
            if (item == null || primaryPlayer.currentMediaItemIndex == C.INDEX_UNSET) {
                PlaybackRepeatState.reset()
                return
            }
            cancelCrossfade(resetSecondary = true)
            // The service owns the capped loop, so Media3's unlimited repeat stays off.
            primaryPlayer.repeatMode = Player.REPEAT_MODE_OFF
            repeatingTrackId = item.mediaId
            repeatingTrackIndex = primaryPlayer.currentMediaItemIndex
            repeatRestartPending = false
        } else {
            repeatingTrackId = null
            repeatingTrackIndex = -1
            repeatRestartPending = false
        }
        publishBridgedState()
    }

    /** Returns true when a queued auto-transition was intercepted and a replay started. */
    private fun handleRepeatOneCompletion(): Boolean {
        if (!PlaybackRepeatState.isRepeatEnabled.value || repeatingTrackIndex < 0) return false
        if (repeatRestartPending) return true
        if (PlaybackRepeatState.recordReplay()) {
            repeatRestartPending = true
            try {
                mutatePlayer {
                    primaryPlayer.seekTo(repeatingTrackIndex, 0L)
                    primaryPlayer.playWhenReady = true
                    primaryPlayer.play()
                }
            } finally {
                repeatRestartPending = false
            }
            return true
        }

        PlaybackRepeatState.reset()
        repeatingTrackId = null
        repeatingTrackIndex = -1
        val message = "Repeat finished (3/3) — playing next track"
        StreamResolverRepository.logStatus(message)

        if (primaryPlayer.playbackState == Player.STATE_ENDED && primaryPlayer.hasNextMediaItem()) {
            primaryPlayer.seekToNextMediaItem()
            primaryPlayer.playWhenReady = true
            primaryPlayer.play()
        }
        return false
    }

    private fun createPlayer(selector: DefaultTrackSelector): ExoPlayer {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,
                30_000,
                400,
                1_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(10_000)
        val upstream = OfflineCacheManager.getOrNull(this)?.cacheDataSourceFactory(httpDataSourceFactory)
            ?: httpDataSourceFactory
        val dataSources = OfflineAwareDataSourceFactory(this, DefaultDataSource.Factory(this, upstream))
        val resolving = ResolvingDataSource.Factory(dataSources) { resolveLazyStream(it) }
        val renderers = DefaultRenderersFactory(this).setEnableAudioFloatOutput(true)
        return ExoPlayer.Builder(this, renderers)
            .setTrackSelector(selector)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving))
            .build().apply {
                val deck = this
                addAnalyticsListener(object : AnalyticsListener {
                    override fun onAudioInputFormatChanged(
                        eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?
                    ) {
                        if (eventTime.mediaPeriodId != null && eventTime.currentMediaPeriodId != null &&
                            eventTime.mediaPeriodId != eventTime.currentMediaPeriodId) return
                        deck.currentMediaItem?.let { decoderFormats[deck] = it.mediaId to format }
                        if (::playerManager.isInitialized && deck === primaryPlayer) refreshActiveAudio()
                    }
                    override fun onAudioTrackInitialized(
                        eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig
                    ) {
                        outputConfigs[deck] = audioTrackConfig
                        if (::playerManager.isInitialized && deck === primaryPlayer) refreshActiveAudio()
                    }
                    override fun onAudioTrackReleased(
                        eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig
                    ) {
                        if (outputConfigs[deck] === audioTrackConfig) outputConfigs.remove(deck)
                        if (::playerManager.isInitialized && deck === primaryPlayer) refreshActiveAudio()
                    }
                })
                volume = 1.0f
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
                )
            }
    }


    /** Retries a direct stream on another provider when the active URL stalls after prepare(). */
    private fun startBufferingWatchdog() {
        if (bufferingWatchdogJob?.isActive == true || !::playerManager.isInitialized) return
        val item = primaryPlayer.currentMediaItem ?: return
        val uri = item.localConfiguration?.uri ?: return
        // Lazy queue entries perform their own bounded three-tier resolve before a URL is opened.
        if (uri.scheme.equals(QueueManager.RESOLVE_SCHEME, ignoreCase = true)) return
        val mediaId = item.mediaId

        bufferingWatchdogJob = serviceScope.launch {
            delay(BUFFERING_WATCHDOG_MS)
            val current = primaryPlayer.currentMediaItem
            if (current?.mediaId != mediaId ||
                primaryPlayer.playbackState != Player.STATE_BUFFERING ||
                !primaryPlayer.playWhenReady
            ) return@launch

            val title = current.mediaMetadata.title?.toString().orEmpty()
            val artist = current.mediaMetadata.artist?.toString().orEmpty()
            if (title.isBlank()) {
                reportPlaybackResolutionError("current track", IllegalStateException("Stream timed out while buffering"))
                primaryPlayer.stop()
                return@launch
            }
            val cacheKey = StreamUrlCache.key(title, artist, preferences.quality.name)
            val previousStream = StreamUrlCache.remove(cacheKey)
            val source = previousStream?.sourceProvider
                ?: "NewPipe"
            StreamResolverRepository.logStatus("Stream timed out while buffering from $source. Trying next source...")

            val fallback = runCatching { resolveStream(title, artist, setOf(source)) }
            val resolved = fallback.getOrNull()
            if (resolved == null) {
                val cause = fallback.exceptionOrNull()
                if (cause is CancellationException) throw cause
                val detail = cause?.message?.takeIf(String::isNotBlank) ?: "No fallback stream found"
                reportPlaybackResolutionError(
                    title,
                    IllegalStateException("Stream timed out while buffering. $detail")
                )
                bufferingWatchdogJob = null
                primaryPlayer.stop()
                return@launch
            }

            // The queue could change while the replacement URL was being resolved.
            if (primaryPlayer.currentMediaItem?.mediaId != mediaId) return@launch
            bufferingWatchdogJob = null
            val metadata = current.mediaMetadata.buildUpon()
                .setTitle(current.mediaMetadata.title ?: resolved.title)
                .setArtist(current.mediaMetadata.artist ?: resolved.artist)
                .setArtworkUri(current.mediaMetadata.artworkUri ?: resolved.artworkUrl?.let(Uri::parse))
                .setIsPlayable(true)
                .build()
            val replacement = refreshedStreamItem(current, resolved.streamUrl, metadata)
            val index = primaryPlayer.currentMediaItemIndex
            if (index == C.INDEX_UNSET) return@launch
            primaryPlayer.volume = 1.0f
            primaryPlayer.replaceMediaItem(index, replacement)
            primaryPlayer.playWhenReady = true
            primaryPlayer.prepare()
            primaryPlayer.play()
        }
    }

    /**
     * Resolves [QueueManager.RESOLVE_SCHEME] URIs on ExoPlayer's loading thread, so a queued
     * track can be played or skipped to before its stream URL is known.
     */
    private fun resolveLazyStream(dataSpec: DataSpec): DataSpec {
        if (!dataSpec.uri.scheme.equals(QueueManager.RESOLVE_SCHEME, ignoreCase = true)) return dataSpec
        val title = dataSpec.uri.getQueryParameter("title").orEmpty()
        val artist = dataSpec.uri.getQueryParameter("artist").orEmpty()
        val sourceUrl = dataSpec.uri.getQueryParameter("sourceUrl").orEmpty()
        val trackId = dataSpec.uri.getQueryParameter("trackId").orEmpty()
        if (trackId.isNotBlank()) {
            val downloaded = runBlocking { database.offlineTrackDao().get(trackId) }
            if (downloaded != null) {
                val file = java.io.File(filesDir, "offline_audio/${downloaded.fileName}.mfl")
                if (file.isFile && file.length() == downloaded.sizeBytes) {
                    return dataSpec.buildUpon()
                        .setUri(EncryptedOfflineAudio.offlineUri(downloaded.fileName))
                        .setKey(null).build()
                }
            }
        }
        if (title.isBlank()) throw IllegalStateException("This queued track has no title to resolve.")
        val resolved = try {
            runBlocking {
                resolveStream(
                    title,
                    artist,
                    sourceUrl = sourceUrl,
                    trackId = trackId
                )
            }
        } catch (interrupted: InterruptedException) {
            // Media3 interrupts its loader when a queue is replaced or canceled.
            Thread.currentThread().interrupt()
            throw java.io.InterruptedIOException("Playback load canceled").apply { initCause(interrupted) }
        } catch (error: Exception) {
            if (error !is CancellationException) AppExceptionMonitor.record(error, "Lazy stream resolution")
            throw error
        }
        return dataSpec.buildUpon()
            .setUri(Uri.parse(resolved.streamUrl))
            // Let the cache key include the actual stream URL for lazily resolved sources.
            .setKey(null)
            .build()
    }

    /** Resolves through the 2-hour LRU cache so repeat plays and skips are instant. */
    private suspend fun resolveStream(
        title: String,
        artist: String,
        excludedSources: Set<String> = emptySet(),
        sourceUrl: String = "",
        trackId: String = ""
    ): ResolvedAudioTrack {
        val cacheKey = StreamUrlCache.key(title, artist, preferences.quality.name)
        val excluded = excludedSources
        val dao = database.libraryTrackDao()
        val entity = if (trackId.isNotBlank()) dao.get(trackId) else dao.findByTitleAndArtist(title, artist)
        suspend fun withArtwork(track: ResolvedAudioTrack): ResolvedAudioTrack {
            val known = entity?.artworkUrl?.takeIf(String::isNotBlank)
            val enriched = if (known != null) track.copy(artworkUrl = known)
                else trackRepository.ensureArtwork(track, title, artist)
            val artwork = enriched.artworkUrl?.takeIf(String::isNotBlank) ?: return enriched
            val id = entity?.trackId ?: trackId
            if (id.isNotBlank()) {
                publishTrackArtwork(id, artwork)
                saveTrackArtwork(id, artwork)
            }
            return enriched
        }
        StreamUrlCache.get(cacheKey)?.let { cached ->
            if (cached.sourceProvider !in excluded) {
                return withArtwork(cached).also { StreamUrlCache.put(cacheKey, it) }
            }
        }
        val now = System.currentTimeMillis()
        val persisted = entity?.takeIf {
            it.cachedStreamUrl.isNotBlank() &&
                it.cachedStreamExpiryMs > now &&
                it.cachedStreamQuality == preferences.quality.name &&
                it.cachedStreamProvider !in excluded
        }?.let {
            ResolvedAudioTrack(
                title = title,
                artist = artist,
                sourcePageUrl = it.cachedStreamSourcePageUrl.ifBlank { "https://www.youtube.com" },
                streamUrl = it.cachedStreamUrl,
                bitrateBitsPerSecond = it.cachedStreamBitrate,
                sourceProvider = it.cachedStreamProvider.ifBlank { "Cached stream" },
                artworkUrl = it.artworkUrl.takeIf(String::isNotBlank)
            )
        }
        if (persisted != null) {
            return withArtwork(persisted).also { StreamUrlCache.put(cacheKey, it) }
        }
        val resolved = trackRepository.findHighestBitrate(
            title, artist, preferences.quality, excluded, sourceUrl
        )
        val enriched = withArtwork(resolved)
        StreamUrlCache.put(cacheKey, enriched)
        entity?.let {
            database.libraryTrackDao().cacheStream(
                id = it.trackId,
                url = resolved.streamUrl,
                expiryMs = System.currentTimeMillis() + StreamUrlCache.TTL_MS,
                provider = resolved.sourceProvider,
                sourcePageUrl = resolved.sourcePageUrl,
                bitrate = resolved.bitrateBitsPerSecond,
                quality = preferences.quality.name
            )
        }
        return enriched
    }

    private suspend fun saveTrackArtwork(id: String, artwork: String) {
        try {
            database.libraryTrackDao().updateTrackArtwork(id, artwork)
            database.playlistTrackDao().updateTrackArtwork(id, artwork)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "Save track artwork")
        }
    }

    /** Already-resolved URLs can bypass the lazy stream resolver. */
    private fun fillMissingDirectArtwork(item: MediaItem) {
        val uri = item.localConfiguration?.uri ?: return
        if (uri.scheme != "https" && uri.scheme != "http") return
        if (!item.mediaMetadata.artworkUri?.toString().isNullOrBlank()) return
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val artist = item.mediaMetadata.artist?.toString().orEmpty()
        val id = item.mediaMetadata.extras?.getString(PlaybackKeys.EXTRA_TRACK_ID)
            ?.takeIf(String::isNotBlank) ?: item.mediaId
        if (title.isBlank() || id.isBlank()) return
        serviceScope.launch {
            val stored = try {
                database.libraryTrackDao().get(id)?.artworkUrl?.takeIf(String::isNotBlank)
                    ?: database.playlistTrackDao().findTrackArtwork(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "Read track artwork")
                null
            }
            if (!stored.isNullOrBlank()) {
                publishTrackArtwork(id, stored)
                return@launch
            }
            val result = trackRepository.ensureArtwork(
                ResolvedAudioTrack(title, artist, "", uri.toString(), 0), title, artist
            )
            val artwork = result.artworkUrl?.takeIf(String::isNotBlank) ?: return@launch
            publishTrackArtwork(id, artwork)
            saveTrackArtwork(id, artwork)
        }
    }

    /** Metadata-only replacement keeps the current media URI and playback position intact. */
    private fun publishTrackArtwork(trackId: String, artworkUrl: String) {
        serviceScope.launch {
            if (!::playerManager.isInitialized) return@launch
            val wasMutating = internalPlayerMutation
            internalPlayerMutation = true
            try {
                listOf(primaryPlayer, secondaryPlayer).forEach { player ->
                    for (index in 0 until player.mediaItemCount) {
                        val item = player.getMediaItemAt(index)
                        val id = item.mediaMetadata.extras?.getString(PlaybackKeys.EXTRA_TRACK_ID) ?: item.mediaId
                        if (id != trackId || !item.mediaMetadata.artworkUri?.toString().isNullOrBlank()) continue
                        val updated = item.buildUpon().setMediaMetadata(
                            item.mediaMetadata.buildUpon().setArtworkUri(Uri.parse(artworkUrl)).build()
                        ).build()
                        runCatching { player.replaceMediaItem(index, updated) }
                            .onFailure { AppExceptionMonitor.record(it, "Update player artwork") }
                    }
                }
            } finally {
                internalPlayerMutation = wasMutating
            }
        }
    }

    private fun reportPlaybackResolutionError(title: String, error: Throwable, source: String? = null) {
        val statusCode = AppErrors.httpCode(error)
        val detail = error.message?.takeIf { it.isNotBlank() } ?: "No playable audio stream was found."
        val sourcePrefix = source?.let { "$it: " }.orEmpty()
        val reason = sourcePrefix + (statusCode?.let { "HTTP $it: $detail" } ?: detail)
        AppExceptionMonitor.record(error, "Playback stream resolution for '$title' ($reason)")
        PlaybackDiagnostics.publishPlaybackFailure()
    }

    private fun applyTrackQuality(value: PlaybackPreferences) {
        val mimePreferences = if (value.quality == StreamQuality.LOSSLESS) {
            arrayOf("audio/flac", "audio/alac", "audio/raw")
        } else emptyArray()
        listOf(primaryTrackSelector, secondaryTrackSelector).forEach { selector ->
            val builder = selector.buildUponParameters().setMaxAudioBitrate(value.quality.maxAudioBitrate)
            builder.setPreferredAudioMimeTypes(*mimePreferences)
            selector.parameters = builder.build()
        }
        selectHiFiRepresentation(primaryPlayer, primaryTrackSelector, primaryPlayer.currentTracks)
        selectHiFiRepresentation(secondaryPlayer, secondaryTrackSelector, secondaryPlayer.currentTracks)
    }

    /** Hi-Fi pins the highest supported lossless representation (then sample rate/bitrate); other modes keep ABR enabled. */
    private fun selectHiFiRepresentation(player: ExoPlayer, selector: DefaultTrackSelector, tracks: Tracks) {
        if (preferences.quality != StreamQuality.LOSSLESS) {
            selector.parameters = selector.parameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
            return
        }
        val candidate = tracks.groups.asSequence()
            .filter { it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { group -> (0 until group.length).asSequence()
                .filter(group::isTrackSupported)
                .map { index -> Triple(group, index, group.getTrackFormat(index)) }
            }
            .maxWithOrNull(
                compareBy<Triple<Tracks.Group, Int, androidx.media3.common.Format>> { it.third.toActiveAudioFormat().isLossless }
                    .thenBy { it.third.bitrate.coerceAtLeast(0) }
                    .thenBy { it.third.sampleRate.coerceAtLeast(0) }
            ) ?: return
        val (group, trackIndex, _) = candidate
        val override = TrackSelectionOverride(group.mediaTrackGroup, trackIndex)
        if (selector.parameters.overrides[group.mediaTrackGroup] != override) {
            selector.parameters = selector.parameters.buildUpon().setOverrideForType(override).build()
        }
    }

    override fun onGetSession(controllerInfo: ControllerInfo): MediaLibrarySession? = librarySession

    override fun onDestroy() {
        PlaybackRepeatState.reset()
        foregroundFallback?.let(mainHandler::removeCallbacks)
        foregroundFallback = null
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { saveResumptionState() }
        if (::listeningHistoryLogger.isInitialized) {
            runCatching { listeningHistoryLogger.flush() }
        }
        if (::wearPublisher.isInitialized) {
            runCatching { wearPublisher.publish(WearPlaybackState(connected = false)) }
        }
        serviceScope.cancel()
        runCatching { cancelCrossfade(resetSecondary = false) }
        if (::playerManager.isInitialized) {
            runCatching { primaryPlayer.removeListener(primaryListener) }
            runCatching { secondaryPlayer.removeListener(secondaryAudioListener) }
            runCatching { releaseEqualizer() }
            runCatching { usbMixer?.close() }
            usbMixer = null
            ActivePlaybackAudio.clear()
            decoderFormats.clear()
            outputConfigs.clear()
            runCatching { librarySession?.release() }
            librarySession = null
            runCatching { primaryPlayer.release() }
            runCatching { secondaryPlayer.release() }
        }
        super.onDestroy()
    }

    // region Playback error recovery

    private fun handlePrimaryPlayerError(error: PlaybackException) {
        AppExceptionMonitor.record(error, "primaryPlayer errorCode=${error.errorCode}")
        if (!::playerManager.isInitialized) return
        val failedItem = primaryPlayer.currentMediaItem
        val mediaId = failedItem?.mediaId?.takeIf(String::isNotBlank)
            ?: "index:${primaryPlayer.currentMediaItemIndex}"
        val title = failedItem?.mediaMetadata?.title?.toString().orEmpty()
        val artist = failedItem?.mediaMetadata?.artist?.toString().orEmpty()

        // First failure on a track: re-resolve its stream once. Further failures skip the track.
        if (retriedErrorMediaIds.add(mediaId)) {
            if (retriedErrorMediaIds.size > MAX_ERROR_RETRY_ENTRIES) {
                retriedErrorMediaIds.remove(retriedErrorMediaIds.first())
            }
            retryStreamOnce(mediaId, title, artist, failedItem)
        } else {
            val failedTrack = title.ifBlank { "current track" }
            val cacheKey = StreamUrlCache.key(title, artist, preferences.quality.name)
            val source = StreamUrlCache.get(cacheKey)?.sourceProvider ?: "ExoPlayer"
            reportPlaybackResolutionError(failedTrack, error, source)
            skipAfterPlaybackError(mediaId)
        }
    }

    private fun retryStreamOnce(mediaId: String, title: String, artist: String, failedItem: MediaItem?) {
        val position = primaryPlayer.currentPosition.coerceAtLeast(0L)
        val playWhenReady = primaryPlayer.playWhenReady
        if (failedItem == null || title.isBlank()) {
            skipAfterPlaybackError(mediaId)
            return
        }
        val uri = failedItem.localConfiguration?.uri?.toString().orEmpty()
        val resolveRemotely = artist.isNotBlank() &&
            !uri.startsWith(EncryptedOfflineAudio.SCHEME) &&
            (!failedItem.mediaMetadata.extras?.getString(EXTRA_TRACK_ID).isNullOrBlank() ||
                failedItem.mediaMetadata.extras?.getBoolean(EXTRA_NEEDS_RESOLUTION) == true ||
                (uri.isNotBlank() && !uri.contains("soundhelix.com", ignoreCase = true)))

        if (!resolveRemotely) {
            // Nothing searchable (offline file, demo URL): retry the same source once from position.
            serviceScope.launch {
                val stillCurrent = primaryPlayer.currentMediaItem?.mediaId == failedItem.mediaId
                if (!stillCurrent) return@launch
                runCatching {
                    mutatePlayer {
                        val index = primaryPlayer.currentMediaItemIndex
                        if (index == C.INDEX_UNSET) error("No current media item to retry")
                        primaryPlayer.seekTo(index, position)
                        primaryPlayer.prepare()
                        if (playWhenReady) primaryPlayer.play()
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    AppExceptionMonitor.record(error, "retry same source")
                    skipAfterPlaybackError(mediaId)
                }
            }
            return
        }

        serviceScope.launch {
            val failedStream = StreamUrlCache.remove(
                StreamUrlCache.key(title, artist, preferences.quality.name)
            )
            val sourceUrl = failedItem.mediaMetadata.extras?.getString("com.example.musifly.SOURCE_URL").orEmpty()
            val resolution = runCatching {
                resolveStream(
                    title,
                    artist,
                    failedStream?.let { setOf(it.sourceProvider) }.orEmpty(),
                    sourceUrl
                )
            }
            val resolved = resolution.getOrNull()
            if (resolved == null) {
                val error = resolution.exceptionOrNull()
                if (error is CancellationException) throw error
                if (error != null) {
                    AppExceptionMonitor.record(error, "retry stream resolution")
                    reportPlaybackResolutionError(title, error)
                }
                if (primaryPlayer.currentMediaItem?.mediaId == failedItem.mediaId) {
                    skipAfterPlaybackError(mediaId)
                }
                return@launch
            }
            // The queue may have changed while the network request was in flight.
            val currentItem = primaryPlayer.currentMediaItem
            if (currentItem?.mediaId != failedItem.mediaId) return@launch
            val refreshedMetadata = failedItem.mediaMetadata.buildUpon()
                .setTitle(failedItem.mediaMetadata.title ?: resolved.title)
                .setArtist(failedItem.mediaMetadata.artist ?: resolved.artist)
                .setArtworkUri(failedItem.mediaMetadata.artworkUri ?: resolved.artworkUrl?.let(Uri::parse))
                .setIsPlayable(true)
                .build()
            val refreshedItem = refreshedStreamItem(failedItem, resolved.streamUrl, refreshedMetadata)
            runCatching {
                mutatePlayer {
                    val index = primaryPlayer.currentMediaItemIndex
                    if (index == C.INDEX_UNSET || primaryPlayer.mediaItemCount == 0) {
                        error("Queue empty during retry")
                    }
                    primaryPlayer.replaceMediaItem(index, refreshedItem)
                    primaryPlayer.playWhenReady = playWhenReady
                    primaryPlayer.prepare()
                    if (playWhenReady) primaryPlayer.play()
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                AppExceptionMonitor.record(error, "retry replaceMediaItem")
                skipAfterPlaybackError(mediaId)
            }
        }
    }

    private fun refreshedStreamItem(item: MediaItem, url: String, metadata: MediaMetadata): MediaItem {
        val builder = item.buildUpon().setUri(url).setMediaMetadata(metadata)
        if (item.localConfiguration?.customCacheKey?.startsWith(OfflineCacheManager.STREAM_PREFIX) == true) {
            val key = OfflineCacheManager.streamCacheKey(item.mediaId, preferences.quality.name, url)
            val extras = Bundle(metadata.extras ?: Bundle()).apply {
                putString(QueueManager.EXTRA_RESOLVED_CACHE_KEY, key)
                putString("com.example.musifly.DIRECT_STREAM_URL", url)
            }
            builder.setCustomCacheKey(key)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(url)).build())
                .setMediaMetadata(metadata.buildUpon().setExtras(extras).build())
        }
        return builder.build()
    }

    private fun skipAfterPlaybackError(mediaId: String) {
        if (!::playerManager.isInitialized) return
        if (PlaybackDiagnostics.pendingTrack.value?.trackId == mediaId) {
            PlaybackDiagnostics.abandonPendingTrack(mediaId)
            primaryPlayer.pause()
            return
        }
        failedErrorMediaIds.add(mediaId)
        if (failedErrorMediaIds.size > MAX_ERROR_RETRY_ENTRIES) {
            failedErrorMediaIds.remove(failedErrorMediaIds.first())
        }
        val itemCount = primaryPlayer.mediaItemCount
        val currentIndex = primaryPlayer.currentMediaItemIndex
        if (itemCount <= 1 || currentIndex == C.INDEX_UNSET) {
            stopAfterPlaybackErrors()
            return
        }
        // Skip past tracks that already failed so repeat modes cannot loop on broken streams.
        val nextIndex = (1 until itemCount)
            .map { offset -> (currentIndex + offset) % itemCount }
            .firstOrNull { index ->
                val id = primaryPlayer.getMediaItemAt(index).mediaId.takeIf(String::isNotBlank)
                    ?: "index:$index"
                id !in failedErrorMediaIds
            }
        if (nextIndex == null) {
            stopAfterPlaybackErrors()
            return
        }
        serviceScope.launch {
            runCatching {
                mutatePlayer {
                    cancelCrossfade(resetSecondary = true)
                    primaryPlayer.seekTo(nextIndex, 0L)
                    primaryPlayer.playWhenReady = true
                    primaryPlayer.prepare()
                    primaryPlayer.play()
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                AppExceptionMonitor.record(error, "skipAfterPlaybackError[$mediaId]")
            }
        }
    }

    private fun stopAfterPlaybackErrors() {
        // Every track failed (or the queue is empty): stop instead of looping forever.
        runCatching {
            mutatePlayer {
                cancelCrossfade(resetSecondary = true)
                primaryPlayer.pause()
            }
        }
        retriedErrorMediaIds.clear()
        failedErrorMediaIds.clear()
        listenerSafely("stopAfterPlaybackErrors") { publishBridgedState() }
    }

    // endregion

    /** Prepare an independent deck with the queue beginning at the primary deck's next item. */
    private fun preloadNextTrack() {
        if (!::playerManager.isInitialized ||
            PlaybackRepeatState.isRepeatEnabled.value ||
            crossfadeDurationMs <= 0 || !primaryPlayer.hasNextMediaItem() || crossfadeJob?.isActive == true ||
            primaryPlayer.playbackState != Player.STATE_READY || !primaryPlayer.isPlaying
        ) return
        if (System.currentTimeMillis() < preloadRetryBlockedUntilMs) return
        val nextIndex = primaryPlayer.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        val queuedItems = listOf(primaryPlayer.getMediaItemAt(nextIndex))
        val secondaryIds = (0 until secondaryPlayer.mediaItemCount).map { secondaryPlayer.getMediaItemAt(it).mediaId }
        val targetAlreadyQueued = transitionTargetIndex == nextIndex &&
            secondaryIds == queuedItems.map { it.mediaId } &&
            (preloadJob?.isActive == true ||
                secondaryPlayer.playbackState == Player.STATE_READY ||
                secondaryPlayer.playbackState == Player.STATE_BUFFERING)
        if (targetAlreadyQueued || preloadJob?.isActive == true) return
        transitionTargetIndex = nextIndex
        preloadJob = serviceScope.launch {
            try {
                mutatePlayer {
                    secondaryPlayer.pause()
                    secondaryPlayer.volume = 1f
                    secondaryPlayer.stop()
                    secondaryPlayer.setMediaItems(queuedItems, 0, 0L)
                    secondaryPlayer.prepare()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "preloadNextTrack")
                if (transitionTargetIndex == nextIndex) transitionTargetIndex = -1
            } finally {
                val current = coroutineContext[Job]
                if (preloadJob === current) preloadJob = null
            }
        }
    }

    private suspend fun playbackAutomationLoop() {
        while (coroutineContext.isActive) {
            try {
                loopTick++
                offlinePlayTracker.tick(primaryPlayer)
                updateSleepGain()
                runJamPlaybackSync()
                if (loopTick % 10L == 0L) publishBridgedState()
                if (loopTick % 50L == 0L) saveResumptionState()
                if (loopTick % 100L == 0L && primaryPlayer.isPlaying &&
                    primaryPlayer.playbackState == Player.STATE_READY
                ) {
                    // Healthy playback: allow future retries for previously failed tracks.
                    retriedErrorMediaIds.clear()
                    failedErrorMediaIds.clear()
                }
                if (loopTick % 300L == 0L && privacyPreferences.privateListening) {
                    runCatching { privacyRepository.expireIfNeeded() }
                        .onFailure { AppExceptionMonitor.record(it, "privacy.expireIfNeeded") }
                }
                if (crossfadeJob?.isActive != true) {
                    preloadNextTrack()
                    val duration = primaryPlayer.duration
                    val remaining = duration - primaryPlayer.currentPosition
                    if (primaryPlayer.isPlaying && crossfadeDurationMs > 0 && primaryPlayer.hasNextMediaItem() &&
                        duration > crossfadeDurationMs && remaining in 1..crossfadeDurationMs &&
                        secondaryPlayer.mediaItemCount > 0 && secondaryPlayer.playbackState == Player.STATE_READY
                    ) startCrossfade()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // A single failing tick (jam sync, audio effect, device bridge) must not kill
                // the automation loop for the rest of the playback session.
                val now = System.currentTimeMillis()
                if (now - lastAutomationErrorAtMs > 10_000L) {
                    lastAutomationErrorAtMs = now
                    AppExceptionMonitor.record(error, "playbackAutomationLoop")
                }
            }
            delay(100)
        }
    }

    // region Jam & device bridges

    private fun runJamPlaybackSync() {
        val jamState = jamManager.state.value
        when (jamState.role) {
            JamRole.HOST -> {
                val snapshot = jamState.snapshot ?: return
                syncHostJamQueue(snapshot)
                jamManager.publishHostPlayback(
                    primaryPlayer.currentMediaItem?.mediaId,
                    primaryPlayer.isPlaying,
                    primaryPlayer.currentPosition.coerceAtLeast(0L)
                )
            }
            JamRole.GUEST -> {
                val snapshot = jamState.snapshot ?: return
                if (loopTick % 3L == 0L) followGuestJam(snapshot)
            }
            null -> {
                hostJamQueueSignature = ""
                guestJamQueueSignature = ""
            }
        }
    }

    /** Hosts keep their local player queue aligned with the authoritative jam queue. */
    private fun syncHostJamQueue(snapshot: JamSnapshot) {
        val playable = snapshot.queue.filter { it.streamUrl.isNotBlank() }
        val signature = playable.joinToString("|") { "${it.entryId}:${it.streamUrl}" } + "#" + snapshot.queue.size
        if (signature == hostJamQueueSignature) return
        val previousSignature = hostJamQueueSignature
        hostJamQueueSignature = signature
        if (playable.isEmpty()) {
            if (previousSignature.isNotEmpty()) {
                cancelCrossfade(resetSecondary = true)
                runCatching {
                    mutatePlayer {
                        primaryPlayer.stop()
                        primaryPlayer.clearMediaItems()
                    }
                }.onFailure { AppExceptionMonitor.record(it, "syncHostJamQueue.clear") }
            }
            return
        }
        val currentId = primaryPlayer.currentMediaItem?.mediaId
        val wasPlaying = primaryPlayer.playWhenReady
        val targetId = snapshot.playback.currentEntryId ?: playable.first().entryId
        val startIndex = playable.indexOfFirst { it.entryId == targetId }.let { if (it < 0) 0 else it }
        val startPosition = if (currentId == targetId) primaryPlayer.currentPosition.coerceAtLeast(0L)
        else snapshot.playback.positionMs.coerceAtLeast(0L)
        cancelCrossfade(resetSecondary = true)
        runCatching {
            mutatePlayer {
                primaryPlayer.setMediaItems(playable.map(::jamMediaItem), startIndex, startPosition)
                primaryPlayer.prepare()
                if (wasPlaying) primaryPlayer.play()
            }
        }.onFailure {
            AppExceptionMonitor.record(it, "syncHostJamQueue")
            hostJamQueueSignature = previousSignature
        }
    }

    /** Guests follow the host's queue and transport position in near real time. */
    private fun followGuestJam(snapshot: JamSnapshot) {
        val playable = snapshot.queue.filter { it.streamUrl.isNotBlank() }
        if (playable.isEmpty()) return
        val playback = snapshot.playback
        val expectedCurrent = playback.currentEntryId?.takeIf { id -> playable.any { it.entryId == id } }
            ?: playable.first().entryId
        val targetIndex = playable.indexOfFirst { it.entryId == expectedCurrent }.coerceAtLeast(0)
        val expectedPosition = playback.expectedPositionMs().coerceAtLeast(0L)
        val signature = playable.joinToString("|") { "${it.entryId}:${it.streamUrl}" }
        val currentIds = (0 until primaryPlayer.mediaItemCount).map { primaryPlayer.getMediaItemAt(it).mediaId }
        val queueChanged = signature != guestJamQueueSignature || currentIds != playable.map { it.entryId }
        if (queueChanged) {
            guestJamQueueSignature = signature
            cancelCrossfade(resetSecondary = true)
            runCatching {
                mutatePlayer {
                    primaryPlayer.setMediaItems(playable.map(::jamMediaItem), targetIndex, expectedPosition)
                    primaryPlayer.prepare()
                    if (playback.isPlaying) primaryPlayer.play() else primaryPlayer.pause()
                }
            }.onFailure {
                AppExceptionMonitor.record(it, "followGuestJam")
                guestJamQueueSignature = ""
            }
            return
        }
        val duration = primaryPlayer.duration
        val clampedPosition = if (duration > 0L) expectedPosition.coerceAtMost(duration) else expectedPosition
        if (primaryPlayer.currentMediaItemIndex != targetIndex) {
            primaryPlayer.seekTo(targetIndex, clampedPosition)
        } else if (kotlin.math.abs(primaryPlayer.currentPosition - expectedPosition) > 1_500L) {
            primaryPlayer.seekTo(clampedPosition)
        }
        if (primaryPlayer.playbackState == Player.STATE_IDLE) primaryPlayer.prepare()
        if (playback.isPlaying && !primaryPlayer.playWhenReady) primaryPlayer.play()
        if (!playback.isPlaying && primaryPlayer.playWhenReady) primaryPlayer.pause()
    }

    private fun jamMediaItem(item: JamQueueItemEntity): MediaItem = MediaItem.Builder()
        .setMediaId(item.entryId)
        .setUri(item.streamUrl)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(item.title)
                .setArtist(item.artist)
                .setSubtitle("Jam · added by ${item.addedByName}")
                .setIsPlayable(true)
                .setExtras(Bundle().apply {
                    putString(EXTRA_TRACK_ID, item.trackId)
                    putString(EXTRA_JAM_ID, item.jamId)
                })
                .build()
        )
        .build()

    private fun publishBridgedState() {
        if (!::playerManager.isInitialized || !::wearPublisher.isInitialized) return
        val item = primaryPlayer.currentMediaItem
        val metadata = item?.mediaMetadata
        val title = metadata?.title?.toString().orEmpty().ifBlank { "Musifly" }
        val artist = metadata?.artist?.toString().orEmpty()
        val url = item?.localConfiguration?.uri?.toString().orEmpty()
        val position = primaryPlayer.currentPosition.coerceAtLeast(0L)
        val duration = primaryPlayer.duration.takeIf { it > 0L } ?: 0L
        val isPlaying = primaryPlayer.isPlaying
        val privateActive = privacyPreferences.isPrivateActive()
        runCatching {
            wearPublisher.publish(
                WearPlaybackState(
                    connected = true,
                    trackId = item?.mediaId.orEmpty(),
                    title = title,
                    artist = artist,
                    isPlaying = isPlaying,
                    positionMs = position,
                    durationMs = duration,
                    shuffle = primaryPlayer.shuffleModeEnabled,
                    privateSession = privateActive
                )
            )
        }
        runCatching {
            if (item != null && (url.startsWith("https://") || url.startsWith("http://"))) {
                speakerManager.syncLocalPlayback(
                    mediaId = item.mediaId,
                    title = title,
                    artist = artist,
                    streamUrl = url,
                    isPlaying = isPlaying,
                    positionMs = position,
                    durationMs = duration
                )
            }
        }
    }

    private fun recordSocialPlayback(item: MediaItem?) {
        if (item == null) return
        val title = item.mediaMetadata.title?.toString().orEmpty().ifBlank { return }
        val artist = item.mediaMetadata.artist?.toString().orEmpty()
        val key = "${item.mediaId}|$title"
        if (key == lastSocialTrackKey) return
        lastSocialTrackKey = key
        val trackId = item.mediaMetadata.extras?.getString(EXTRA_TRACK_ID)?.takeIf { it.isNotBlank() } ?: item.mediaId
        serviceScope.launch {
            runCatching { socialActivityRepository.recordPlayback(trackId, title, artist) }
        }
    }

    /**
     * Roadtripper achievement: once playback starts while a Bluetooth or car-audio output
     * device is connected, persist the flag. Best-effort; never interrupts playback.
     */
    private fun recordBluetoothPlaybackIfNeeded() {
        if (!::achievementStore.isInitialized) return
        if (achievementStore.isBluetoothPlaybackRecorded()) return
        val devices = runCatching { readAudioOutputDevices(this) }.getOrDefault(emptyList())
        val bluetoothOrCar = devices.any { device ->
            device.isBluetooth || device.kind == AudioOutputKind.BLUETOOTH_CAR
        }
        if (bluetoothOrCar) {
            achievementStore.recordBluetoothPlayback()
        }
    }

    private fun saveResumptionState() {
        if (!::playerManager.isInitialized || !::resumptionStore.isInitialized) return
        val count = primaryPlayer.mediaItemCount
        if (count == 0) return
        val items = (0 until count).map { index ->
            val item = primaryPlayer.getMediaItemAt(index)
            SavedPlaybackItem(
                mediaId = item.mediaId,
                uri = item.localConfiguration?.uri?.toString(),
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty()
            )
        }
        resumptionStore.save(
            SavedPlaybackState(
                items = items,
                index = primaryPlayer.currentMediaItemIndex.coerceAtLeast(0),
                positionMs = primaryPlayer.currentPosition.coerceAtLeast(0L),
                savedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private suspend fun toggleCurrentLike() {
        val item = primaryPlayer.currentMediaItem ?: return
        val trackId = item.mediaMetadata.extras?.getString(EXTRA_TRACK_ID)?.takeIf { it.isNotBlank() }
            ?: item.mediaId
        val dao = MusiflyDatabase.get(this).libraryTrackDao()
        val existing = dao.get(trackId) ?: return
        dao.setLiked(trackId, !existing.isLiked)
    }

    // endregion

    private suspend fun updateSleepGain() {
        val deadline = preferences.sleepDeadlineEpochMs ?: run {
            sleepGain = 1f
            applyDeckVolumes()
            return
        }
        val remaining = deadline - System.currentTimeMillis()
        val fadeDuration = preferences.sleepFadeSeconds * 1_000L
        sleepGain = if (remaining <= 0L) 0f else if (remaining < fadeDuration) remaining.toFloat() / fadeDuration else 1f
        applyDeckVolumes()
        if (remaining <= 0L) {
            runCatching { primaryPlayer.pause() }
            runCatching { secondaryPlayer.pause() }
            runCatching { preferencesRepository.setSleepDeadline(null) }
                .onFailure { AppExceptionMonitor.record(it, "sleep timer clear") }
            sleepGain = 1f
            primaryFadeGain = 1f
            secondaryFadeGain = 1f
            runCatching { primaryPlayer.volume = 1f }
            runCatching { secondaryPlayer.volume = 1f }
        }
    }

    private fun startCrossfade() {
        if (PlaybackRepeatState.isRepeatEnabled.value || crossfadeJob?.isActive == true || !::playerManager.isInitialized) return
        val oldPrimary = primaryPlayer
        val incoming = secondaryPlayer
        if (!oldPrimary.playWhenReady || !oldPrimary.isPlaying) return
        val durationMs = crossfadeDurationMs
        val target = oldPrimary.nextMediaItemIndex
        if (target == C.INDEX_UNSET || incoming.mediaItemCount == 0) return
        if (incoming.playbackState != Player.STATE_READY) return
        preloadJob?.cancel()
        preloadJob = null
        transitionTargetIndex = target
        try {
            mutatePlayer {
                incoming.seekTo(0L)
                primaryFadeGain = 1f
                secondaryFadeGain = 0f
                applyDeckVolumes()
                incoming.play()
            }
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "startCrossfade.init")
            cancelCrossfade(resetSecondary = true)
            return
        }

        crossfadeJob = serviceScope.launch {
            try {
                val steps = (durationMs / 50L).coerceAtLeast(1L).toInt()
                repeat(steps) { step ->
                    if (!oldPrimary.isPlaying || !incoming.isPlaying) {
                        cancelCrossfade(resetSecondary = true)
                        return@launch
                    }
                    val progress = (step + 1f) / steps
                    primaryFadeGain = cos(progress * Math.PI / 2.0).toFloat().coerceIn(0f, 1f)
                    secondaryFadeGain = sin(progress * Math.PI / 2.0).toFloat().coerceIn(0f, 1f)
                    applyDeckVolumes()
                    delay(50L)
                }
                primaryFadeGain = 1f
                secondaryFadeGain = 1f
                applyDeckVolumes()
                oldPrimary.pause()
                swapPlayers()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "startCrossfade")
                cancelCrossfade(resetSecondary = true)
            } finally {
                val current = coroutineContext[Job]
                if (crossfadeJob === current) crossfadeJob = null
            }
        }
    }

    private fun swapPlayers() {
        val session = librarySession ?: run {
            runCatching { cancelCrossfade(resetSecondary = true) }
            return
        }
        val outgoing = playerManager.primaryPlayer
        val incoming = playerManager.secondaryPlayer
        val remainingQueue = ((transitionTargetIndex + 1).coerceAtLeast(0) until outgoing.mediaItemCount)
            .map(outgoing::getMediaItemAt)
        try {
            mutatePlayer {
                // Detach listeners from the decks they currently belong to before swapping.
                runCatching { outgoing.removeListener(primaryListener) }
                runCatching { incoming.removeListener(secondaryAudioListener) }
                playerManager.promoteSecondary(session)
                if (remainingQueue.isNotEmpty()) primaryPlayer.addMediaItems(remainingQueue)
                primaryPlayer.addListener(primaryListener)
                secondaryPlayer.addListener(secondaryAudioListener)
                primaryFadeGain = 1f
                secondaryFadeGain = 1f
                primaryPlayer.volume = sleepGain.coerceIn(0f, 1f)
                attachEqualizer(primaryPlayer.audioSessionId)
                refreshActiveAudio()
                secondaryPlayer.pause()
                secondaryPlayer.volume = 1f
                secondaryPlayer.stop()
                secondaryPlayer.clearMediaItems()
                transitionTargetIndex = -1
                crossfadeJob = null
            }
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "swapPlayers")
            // Best-effort restore so the outgoing deck is not left half-swapped.
            runCatching {
                if (::playerManager.isInitialized) {
                    primaryPlayer.removeListener(primaryListener)
                    secondaryPlayer.removeListener(secondaryAudioListener)
                    primaryPlayer.addListener(primaryListener)
                    secondaryPlayer.addListener(secondaryAudioListener)
                    secondaryPlayer.pause()
                }
            }
        }
        updatePlaylist(primaryPlayer.currentMediaItem)
        publishBridgedState()
        saveResumptionState()
        preloadNextTrack()
    }

    private fun cancelCrossfade(resetSecondary: Boolean) {
        val running = crossfadeJob?.isActive == true
        crossfadeJob?.cancel()
        crossfadeJob = null
        primaryFadeGain = 1f
        secondaryFadeGain = 1f
        if (!::playerManager.isInitialized) return
        if (running || resetSecondary) {
            runCatching { primaryPlayer.volume = sleepGain.coerceIn(0f, 1f) }
        }
        runCatching { secondaryPlayer.pause() }
        runCatching { secondaryPlayer.volume = 1f }
        if (resetSecondary) {
            preloadJob?.cancel()
            preloadJob = null
            runCatching {
                secondaryPlayer.stop()
                secondaryPlayer.clearMediaItems()
            }
            transitionTargetIndex = -1
        }
    }

    private fun applyDeckVolumes() {
        if (!::playerManager.isInitialized) return
        runCatching {
            primaryPlayer.volume = (sleepGain * primaryFadeGain).coerceIn(0f, 1f)
            secondaryPlayer.volume = (sleepGain * secondaryFadeGain).coerceIn(0f, 1f)
        }.onFailure { AppExceptionMonitor.record(it, "applyDeckVolumes") }
    }

    private fun updatePlaylist(item: MediaItem?) {
        val id = item?.mediaMetadata?.extras?.getString(EXTRA_PLAYLIST_ID)
        if (id == activePlaylistId) return
        activePlaylistId = id
        playlistJob?.cancel()
        playlistJob = null
        // Switching playlist invalidates any crossfade/preload prepared for the old queue.
        cancelCrossfade(resetSecondary = true)
        if (id == null) {
            crossfadeDurationMs = preferences.crossfadeSeconds * 1_000L
            applyEqualizerPreset(preferences.equalizerPreset)
            return
        }
        playlistJob = serviceScope.launch {
            try {
                MusiflyDatabase.get(this@MusicPlaybackService).playlistPlaybackSettingsDao().observe(id)
                    .collectLatest { settings ->
                        crossfadeDurationMs = (settings?.crossfadeSeconds?.coerceIn(0, 12)
                            ?: preferences.crossfadeSeconds) * 1_000L
                        val preset = settings?.equalizerPreset?.let { key ->
                            EqualizerPreset.entries.firstOrNull { it.name == key }
                        } ?: preferences.equalizerPreset
                        applyEqualizerPreset(preset)
                        preloadNextTrack()
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "playlist settings observe")
            }
        }
    }

    private fun requestNormalAudioMode() {
        runCatching {
            val manager = getSystemService(AudioManager::class.java) ?: return@runCatching
            // Do not change the system's cellular-call mode.
            if (manager.mode != AudioManager.MODE_IN_CALL && manager.mode != AudioManager.MODE_NORMAL) {
                manager.mode = AudioManager.MODE_NORMAL
            }
        }.onFailure { AppExceptionMonitor.record(it, "Set normal media audio mode") }
    }

    private fun isFlatEqualizer(): Boolean =
        effectiveEqPreset == EqualizerPreset.FLAT &&
            preferences.vocalReductionDb == 0 && preferences.bassBoostDb == 0 &&
            preferences.vocalClarityDb == 0 && preferences.loudnessGainDb == 0

    private fun isUnprocessedHiFi(): Boolean =
        preferences.quality == StreamQuality.LOSSLESS && isFlatEqualizer()

    private fun refreshActiveAudio() {
        if (!::playerManager.isInitialized) return
        val player = primaryPlayer
        val entry = decoderFormats[player]?.takeIf { it.first == player.currentMediaItem?.mediaId }
        if (entry == null) ActivePlaybackAudio.clear()
        else ActivePlaybackAudio.publish(entry.first, entry.second)
        usbMixer?.update(
            isUnprocessedHiFi() && crossfadeDurationMs == 0L && preferences.sleepDeadlineEpochMs == null &&
                crossfadeJob?.isActive != true,
            entry?.second, outputConfigs[player]
        )
    }

    private fun attachEqualizer(sessionId: Int, applyPreset: Boolean = true) {
        if (sessionId <= 0 || isFlatEqualizer()) return
        if (equalizers.containsKey(sessionId)) return
        val equalizer = runCatching {
            Equalizer(0, sessionId).apply { enabled = true }
        }.onFailure {
            AppExceptionMonitor.record(it, "Equalizer attach session=$sessionId")
        }.getOrNull() ?: return
        equalizers[sessionId] = equalizer
        pruneEqualizers(keepSessionId = sessionId)
        if (applyPreset) applyEqualizerPreset(effectiveEqPreset)
    }

    /** Releases stale Equalizer instances bound to old audio sessions (e.g. Bluetooth swaps). */
    private fun pruneEqualizers(keepSessionId: Int) {
        if (equalizers.size <= MAX_EQUALIZERS) return
        val activeSessions = setOfNotNull(
            keepSessionId,
            if (::playerManager.isInitialized) primaryPlayer.audioSessionId else null,
            if (::playerManager.isInitialized) secondaryPlayer.audioSessionId else null
        )
        val stale = equalizers.keys.filter { it !in activeSessions }
        for (sessionId in stale) {
            if (equalizers.size <= MAX_EQUALIZERS) break
            equalizers.remove(sessionId)?.let { old ->
                runCatching { old.release() }
                    .onFailure { AppExceptionMonitor.record(it, "Equalizer prune release") }
            }
        }
    }

    private fun applyEqualizerPreset(preset: EqualizerPreset) {
        effectiveEqPreset = preset
        if (isFlatEqualizer()) {
            releaseEqualizer()
            refreshActiveAudio()
            return
        }
        if (::playerManager.isInitialized) {
            attachEqualizer(primaryPlayer.audioSessionId, false)
            attachEqualizer(secondaryPlayer.audioSessionId, false)
        }
        refreshActiveAudio()
        val attachedEqualizers = equalizers.values.toList()
        eqJob?.cancel()
        eqJob = null
        if (attachedEqualizers.isEmpty()) return
        val vocalReductionDb = preferences.vocalReductionDb
        val bassBoostDb = preferences.bassBoostDb
        val vocalClarityDb = preferences.vocalClarityDb
        val loudnessGainDb = preferences.loudnessGainDb
        eqJob = serviceScope.launch {
            try {
                val bands = attachedEqualizers.mapNotNull { eq ->
                    runCatching {
                        val limits = eq.bandLevelRange
                        if (limits == null || limits.size < 2) return@runCatching null
                        val low = minOf(limits[0].toInt(), limits[1].toInt())
                        val high = maxOf(limits[0].toInt(), limits[1].toInt())
                        eq to (0 until eq.numberOfBands.toInt()).map { index ->
                            val band = index.toShort()
                            val hz = eq.getCenterFreq(band) / 1_000
                            val presetLevel = when (preset) {
                                EqualizerPreset.FLAT -> 0
                                EqualizerPreset.VOCAL -> if (hz in 1_000..5_000) 250 else if (hz < 500) -100 else 0
                                EqualizerPreset.BASS -> if (hz < 250) 350 else if (hz > 5_000) -50 else 0
                                EqualizerPreset.TREBLE -> if (hz > 4_000) 300 else if (hz < 250) -50 else 0
                                EqualizerPreset.JAZZ -> if (hz < 200 || hz in 2_000..4_000 || hz > 8_000) 150 else 0
                            }
                            val bassBoost = if (hz < 250) bassBoostDb * 80 else 0
                            val vocalClarity = if (hz in 1_000..5_000) vocalClarityDb * 80 else 0
                            val loudness = loudnessGainDb * 60
                            val vocalAttenuation = if (hz in 1_000..4_000) vocalReductionDb * 100 else 0
                            val start = eq.getBandLevel(band).toInt()
                            val target = (presetLevel + bassBoost + vocalClarity + loudness - vocalAttenuation).coerceIn(low, high)
                            Triple(band, start, target)
                        }
                    }.onFailure {
                        AppExceptionMonitor.record(it, "Equalizer build bands")
                    }.getOrNull()
                }
                if (bands.isEmpty()) return@launch
                var bandWriteFailure: Throwable? = null
                repeat(20) { step ->
                    bands.forEach { (eq, eqBands) ->
                        eqBands.forEach { (band, start, end) ->
                            runCatching { eq.setBandLevel(band, (start + (end - start) * (step + 1) / 20).toShort()) }
                                .onFailure { if (bandWriteFailure == null) bandWriteFailure = it }
                        }
                    }
                    delay(15)
                }
                bandWriteFailure?.let { AppExceptionMonitor.record(it, "Equalizer setBandLevel") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "applyEqualizerPreset")
            } finally {
                val current = coroutineContext[Job]
                if (eqJob === current) eqJob = null
            }
        }
    }

    private fun releaseEqualizer() {
        eqJob?.cancel(); eqJob = null
        equalizers.values.forEach { eq ->
            runCatching { eq.enabled = false }
            runCatching { eq.release() }
        }
        equalizers.clear()
    }

    // region Media library session (Android Auto, Wear OS, Cast/Connect, Assistant)

    private fun <T> backgroundFuture(block: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        serviceScope.launch {
            try {
                future.set(block())
            } catch (cancelled: CancellationException) {
                future.setException(cancelled)
            } catch (error: Exception) {
                future.setException(error)
            }
        }
        return future
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: ControllerInfo): MediaSession.ConnectionResult {
            val defaults = super.onConnect(session, controller)
            if (!defaults.isAccepted) return defaults
            val commands = androidx.media3.session.SessionCommands.Builder().apply {
                defaults.availableSessionCommands.commands.forEach { add(it) }
                // Mirror SessionCommands.Builder.addAllLibraryCommands() (package-private in Media3 1.11.1)
                // so MediaLibrarySession exposes onGetLibraryRoot / onGetChildren / onSearch to the
                // Android Auto MediaBrowserService bridge.
                add(SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT)
                add(SessionCommand.COMMAND_CODE_LIBRARY_SUBSCRIBE)
                add(SessionCommand.COMMAND_CODE_LIBRARY_UNSUBSCRIBE)
                add(SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN)
                add(SessionCommand.COMMAND_CODE_LIBRARY_GET_ITEM)
                add(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH)
                add(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT)
                add(SessionCommand(MediaSessionCommands.ACTION_SHUFFLE_UPCOMING, Bundle.EMPTY))
                add(SessionCommand(MediaSessionCommands.ACTION_TOGGLE_SMART_SHUFFLE, Bundle.EMPTY))
            }.build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .setAvailablePlayerCommands(Player.Commands.Builder().addAllCommands().build())
                .build()
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            // Media3 exposes root style hints through the result's LibraryParams extras.
            val extras = Bundle(params?.extras ?: Bundle.EMPTY).apply {
                putBoolean(CONTENT_STYLE_SUPPORTED, true)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            }
            val rootParams = LibraryParams.Builder()
                .setRecent(params?.isRecent ?: false)
                .setOffline(params?.isOffline ?: false)
                .setSuggested(params?.isSuggested ?: false)
                .setExtras(extras)
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(carRootItem(), rootParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (parentId == ROOT_ID) {
                val tabs = paginate(carTabs(), page, pageSize)
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(tabs), params))
            }
            return backgroundFuture {
                try {
                    val children = withContext(Dispatchers.IO) { buildChildren(parentId, page, pageSize) }
                    LibraryResult.ofItemList(ImmutableList.copyOf(children), params)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    AppExceptionMonitor.record(error, "Android Auto children: $parentId")
                    LibraryResult.ofError(SessionError.ERROR_UNKNOWN, params)
                }
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = backgroundFuture {
            runCatching { withContext(Dispatchers.IO) { buildItem(mediaId) } }
                .fold(
                    onSuccess = { item ->
                        if (item != null) LibraryResult.ofItem(item, null)
                        else LibraryResult.ofError(SessionError.ERROR_BAD_VALUE, null)
                    },
                    onFailure = { LibraryResult.ofError(SessionError.ERROR_UNKNOWN, null) }
                )
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            if (query.isBlank()) {
                return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE, params))
            }
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = backgroundFuture {
            runCatching {
                val results = buildSearchResults(query)
                val from = (page.coerceAtLeast(0) * pageSize.coerceAtLeast(1)).coerceAtMost(results.size)
                val to = (from + pageSize.coerceAtLeast(1)).coerceAtMost(results.size)
                results.subList(from, to)
            }.fold(
                onSuccess = { LibraryResult.ofItemList(ImmutableList.copyOf(it), params) },
                onFailure = { LibraryResult.ofError(SessionError.ERROR_UNKNOWN, params) }
            )
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = backgroundFuture {
            val resolved = mediaItems.map { item -> resolvePlayableItem(item) }
            MediaSession.MediaItemsWithStartPosition(resolved, startIndex, startPositionMs)
        }

        override fun onAddMediaItems(
            session: MediaSession,
            controller: ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = backgroundFuture {
            mediaItems.map { item -> resolvePlayableItem(item) }.toMutableList()
        }

        override fun onPlaybackResumption(
            session: MediaSession,
            controller: ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = backgroundFuture {
            val saved = resumptionStore.load()
            if (saved != null) {
                val items = resumptionStore.toMediaItems(saved)
                if (items.isNotEmpty()) {
                    return@backgroundFuture MediaSession.MediaItemsWithStartPosition(
                        items,
                        saved.index.coerceIn(0, items.lastIndex),
                        saved.positionMs
                    )
                }
            }
            val current = (0 until primaryPlayer.mediaItemCount).map(primaryPlayer::getMediaItemAt)
            if (current.isNotEmpty()) {
                MediaSession.MediaItemsWithStartPosition(
                    current,
                    primaryPlayer.currentMediaItemIndex.coerceAtLeast(0),
                    primaryPlayer.currentPosition.coerceAtLeast(0L)
                )
            } else {
                MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
            }
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (!::playerManager.isInitialized) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_UNKNOWN))
            }
            val result = try {
                when (customCommand.customAction) {
                    MediaSessionCommands.ACTION_TOGGLE_SMART_SHUFFLE -> {
                        val changed = mutatePlayer { QueueManager.toggleSmartShuffle(primaryPlayer) }
                        if (changed) {
                            cancelCrossfade(resetSecondary = true)
                            preloadNextTrack()
                            publishBridgedState()
                        }
                        SessionResult(if (changed) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE)
                    }
                    MediaSessionCommands.ACTION_SHUFFLE_UPCOMING -> {
                        val shuffled = mutatePlayer { QueueManager.shuffleUpcomingOnly(primaryPlayer) }
                        if (shuffled) {
                            cancelCrossfade(resetSecondary = true)
                            preloadNextTrack()
                        }
                        publishBridgedState()
                        SessionResult(if (shuffled) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE)
                    }
                    MediaSessionCommands.ACTION_TOGGLE_SHUFFLE -> {
                        primaryPlayer.shuffleModeEnabled = !primaryPlayer.shuffleModeEnabled
                        publishBridgedState()
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                    MediaSessionCommands.ACTION_CYCLE_REPEAT -> {
                        if (PlaybackRepeatState.isRepeatEnabled.value) {
                            PlaybackRepeatState.reset()
                            primaryPlayer.repeatMode = Player.REPEAT_MODE_OFF
                        } else {
                            primaryPlayer.repeatMode = when (primaryPlayer.repeatMode) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                        }
                        publishBridgedState()
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                    MediaSessionCommands.ACTION_TOGGLE_REPEAT_ONE_LIMITED -> {
                        if (primaryPlayer.currentMediaItem != null) PlaybackRepeatState.toggle()
                        publishBridgedState()
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                    MediaSessionCommands.ACTION_TOGGLE_LIKE -> {
                        serviceScope.launch {
                            runCatching { toggleCurrentLike() }
                                .onFailure { AppExceptionMonitor.record(it, "toggleCurrentLike") }
                        }
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                    MediaSessionCommands.ACTION_TOGGLE_PRIVATE -> {
                        serviceScope.launch {
                            runCatching { privacyRepository.togglePrivateSession() }
                                .onFailure { AppExceptionMonitor.record(it, "togglePrivateSession") }
                        }
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                    MediaSessionCommands.ACTION_NEXT -> {
                        PlaybackRepeatState.reset()
                        cancelCrossfade(resetSecondary = true)
                        QueueManager.skipToNext(primaryPlayer)
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                    MediaSessionCommands.ACTION_PREVIOUS -> {
                        PlaybackRepeatState.reset()
                        cancelCrossfade(resetSecondary = true)
                        QueueManager.skipToPrevious(primaryPlayer)
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                    MediaSessionCommands.ACTION_STOP_AND_DISMISS -> {
                        QueueManager.cancelDirectPlayback()
                        PlaybackDiagnostics.setMiniPlayerDismissed(true)
                        cancelCrossfade(resetSecondary = true)
                        preloadJob?.cancel()
                        bufferingWatchdogJob?.cancel()
                        PlaybackDiagnostics.setBuffering(false)
                        PlaybackDiagnostics.clear()
                        PlaybackRepeatState.reset()
                        repeatingTrackId = null
                        repeatingTrackIndex = -1
                        repeatRestartPending = false
                        runCatching {
                            primaryPlayer.repeatMode = Player.REPEAT_MODE_OFF
                            primaryPlayer.playWhenReady = false
                            primaryPlayer.pause()
                            primaryPlayer.stop()
                            primaryPlayer.clearMediaItems()
                            secondaryPlayer.playWhenReady = false
                            secondaryPlayer.pause()
                            secondaryPlayer.stop()
                            secondaryPlayer.clearMediaItems()
                        }
                        foregroundFallback?.let(mainHandler::removeCallbacks)
                        foregroundFallback = null
                        ServiceCompat.stopForeground(this@MusicPlaybackService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                    else -> SessionResult(SessionError.ERROR_NOT_SUPPORTED)
                }
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "LibraryCallback.onCustomCommand")
                SessionResult(SessionError.ERROR_UNKNOWN)
            }
            return Futures.immediateFuture(result)
        }
    }

    private suspend fun buildChildren(parentId: String, page: Int, pageSize: Int): List<MediaItem> {
        val db = MusiflyDatabase.get(this)
        val libraryDao = db.libraryTrackDao()
        val socialPlaylistDao = db.socialPlaylistDao()
        val smartPlaylistDao = db.smartPlaylistDao()
        val playlistTrackDao = db.playlistTrackDao()
        val offlineDao = db.offlineTrackDao()

        val all: List<MediaItem> = when {
            parentId == ROOT_ID -> carTabs()
            parentId == LIBRARY_ID -> libraryDao.getAll().map(::libraryMediaItem)
            parentId == PLAYLISTS_ID -> {
                val user = socialPlaylistDao.getAll().map(::playlistMediaItem)
                val smart = smartPlaylistDao.getAll().map(::smartPlaylistMediaItem)
                val imported = db.playlistEditDao().getAll().map(::importedPlaylistMediaItem)
                user + imported + smart
            }
            parentId == PUBLIC_ID -> {
                val user = socialPlaylistDao.getAll()
                    .filter { it.visibilityValue == PlaylistVisibility.PUBLIC }
                    .map(::playlistMediaItem)
                val smart = smartPlaylistDao.getAll()
                    .filter { it.visibilityValue == PlaylistVisibility.PUBLIC }
                    .map(::smartPlaylistMediaItem)
                user + smart
            }
            parentId == OFFLINE_ID -> {
                val downloads = offlineDao.getAll().filter { track ->
                    java.io.File(filesDir, "offline_audio/${track.fileName}.mfl").let { it.isFile && it.length() == track.sizeBytes }
                }.map(::offlineMediaItem)
                val cached = database.offlineCacheDao().getAll()
                val manager = OfflineCacheManager.getOrNull(this)
                val verified = if (manager == null) emptyList() else withContext(Dispatchers.IO) {
                    cached.filter(manager::isComplete).map(::cachedMediaItem)
                }
                downloads + verified
            }
            parentId.startsWith(IMPORTED_PLAYLIST_PREFIX) -> {
                db.playlistEditDao().getTracks(parentId.removePrefix(IMPORTED_PLAYLIST_PREFIX)).map(::libraryMediaItem)
            }
            parentId.startsWith(PLAYLIST_PREFIX) -> {
                val playlistId = parentId.removePrefix(PLAYLIST_PREFIX)
                if (db.playlistEditDao().get(playlistId) != null) {
                    db.playlistEditDao().getTracks(playlistId).map(::libraryMediaItem)
                } else playlistTrackDao.getTracks(playlistId).map(::playlistEntryMediaItem)
            }
            parentId.startsWith(SMART_PREFIX) -> {
                val smartId = parentId.removePrefix(SMART_PREFIX)
                val smart = smartPlaylistDao.get(smartId)
                if (smart == null) emptyList()
                else {
                    val repository = SmartPlaylistRepository(smartPlaylistDao, libraryDao)
                    repository.matchingTracks(libraryDao.getAll(), smart).map { track ->
                        smartTrackMediaItem(smartId, track)
                    }
                }
            }
            else -> emptyList()
        }
        return paginate(all, page, pageSize)
    }

    private fun paginate(all: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return all
        val size = pageSize.toLong()
        val from = (page.coerceAtLeast(0).toLong() * size).coerceAtMost(all.size.toLong()).toInt()
        val to = (from + size).coerceAtMost(all.size.toLong()).toInt()
        return all.subList(from, to)
    }

    private fun carRootItem(): MediaItem = MediaItem.Builder().setMediaId(ROOT_ID)
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Musifly")
            .setIsBrowsable(true).setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build()

    private fun carTabs(): List<MediaItem> = listOf(
        categoryItem(PLAYLISTS_ID, "Playlists", "Your playlists"),
        categoryItem(LIBRARY_ID, "All Songs", "Your library tracks"),
        categoryItem(OFFLINE_ID, "Offline Backup", "Locally available audio")
    )

    private suspend fun buildItem(mediaId: String): MediaItem? {
        val db = MusiflyDatabase.get(this)
        return when {
            mediaId == ROOT_ID -> carRootItem()
            mediaId == LIBRARY_ID -> categoryItem(LIBRARY_ID, "All Songs", "Your library tracks")
            mediaId == PLAYLISTS_ID -> categoryItem(PLAYLISTS_ID, "Playlists", "Your playlists and collaborations")
            mediaId == PUBLIC_ID -> categoryItem(PUBLIC_ID, "Public playlists", "Playlists shared publicly")
            mediaId == OFFLINE_ID -> categoryItem(OFFLINE_ID, "Offline Backup", "Locally available audio")
            mediaId.startsWith(IMPORTED_PLAYLIST_PREFIX) -> {
                db.playlistEditDao().get(mediaId.removePrefix(IMPORTED_PLAYLIST_PREFIX))?.let(::importedPlaylistMediaItem)
            }
            mediaId.startsWith(PLAYLIST_PREFIX) -> {
                val key = mediaId.removePrefix(PLAYLIST_PREFIX)
                val imported = db.playlistEditDao().get(key)
                if (imported != null) importedPlaylistMediaItem(imported)
                else db.socialPlaylistDao().get(key)?.let(::playlistMediaItem)
            }
            mediaId.startsWith(SMART_PREFIX) -> {
                val smart = db.smartPlaylistDao().get(mediaId.removePrefix(SMART_PREFIX))
                smart?.let(::smartPlaylistMediaItem)
            }
            mediaId.startsWith(LIBRARY_TRACK_PREFIX) -> {
                db.libraryTrackDao().get(mediaId.removePrefix(LIBRARY_TRACK_PREFIX))?.let(::libraryMediaItem)
            }
            mediaId.startsWith(OfflineCacheManager.STREAM_PREFIX) || mediaId.startsWith(OfflineCacheManager.KEY_PREFIX) -> {
                val track = db.offlineCacheDao().get(mediaId)
                val manager = OfflineCacheManager.getOrNull(this)
                if (track != null && manager != null && withContext(Dispatchers.IO) { manager.isComplete(track) })
                    cachedMediaItem(track) else null
            }
            mediaId.startsWith(OFFLINE_TRACK_PREFIX) -> {
                val fileName = mediaId.removePrefix(OFFLINE_TRACK_PREFIX)
                db.offlineTrackDao().getAll().firstOrNull { it.fileName == fileName }?.let(::offlineMediaItem)
            }
            mediaId.startsWith(SMART_TRACK_PREFIX) -> {
                val rest = mediaId.removePrefix(SMART_TRACK_PREFIX)
                val separator = rest.indexOf(':')
                if (separator <= 0) null
                else {
                    val smartId = rest.substring(0, separator)
                    val trackId = rest.substring(separator + 1)
                    db.libraryTrackDao().get(trackId)?.let { smartTrackMediaItem(smartId, it) }
                }
            }
            else -> db.playlistTrackDao().getEntry(mediaId)?.let(::playlistEntryMediaItem)
        }
    }

    private suspend fun buildSearchResults(query: String): List<MediaItem> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        val db = MusiflyDatabase.get(this)
        val libraryDao = db.libraryTrackDao()
        val socialPlaylistDao = db.socialPlaylistDao()
        val smartPlaylistDao = db.smartPlaylistDao()
        val playlistTrackDao = db.playlistTrackDao()
        val offlineDao = db.offlineTrackDao()

        val results = mutableListOf<MediaItem>()
        libraryDao.getAll()
            .filter { it.trackName.lowercase().contains(needle) || it.artistNames.lowercase().contains(needle) }
            .forEach { results += libraryMediaItem(it) }
        offlineDao.getAll()
            .filter { it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle) }
            .forEach { results += offlineMediaItem(it) }
        socialPlaylistDao.getAll().forEach { playlist ->
            if (playlist.visibilityValue == PlaylistVisibility.PUBLIC &&
                (playlist.name.lowercase().contains(needle) || playlist.description.lowercase().contains(needle) ||
                    playlist.ownerName.lowercase().contains(needle))
            ) {
                results += playlistMediaItem(playlist)
            }
            playlistTrackDao.getTracks(playlist.id)
                .filter { it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle) }
                .forEach { results += playlistEntryMediaItem(it) }
        }
        smartPlaylistDao.getAll().forEach { smart ->
            if (smart.visibilityValue == PlaylistVisibility.PUBLIC && smart.name.lowercase().contains(needle)) {
                results += smartPlaylistMediaItem(smart)
            }
        }
        return results.distinctBy { it.mediaId }
    }

    private suspend fun resolvePlayableItem(request: MediaItem): MediaItem {
        // Android Auto's legacy browser can send only a media ID on playFromMediaId.
        // Restore the browsed item before creating a lazy stream request.
        val item = if (request.mediaMetadata.title.isNullOrBlank() && request.mediaId.isNotBlank()) {
            buildItem(request.mediaId) ?: request
        } else request
        if (item.mediaId.startsWith(OfflineCacheManager.STREAM_PREFIX)) {
            val track = database.offlineCacheDao().get(item.mediaId)
                ?: throw IllegalArgumentException("Cached audio is no longer available.")
            return item.buildUpon().setUri(track.sourceUri).setCustomCacheKey(track.cacheKey).build()
        }
        // MediaController strips localConfiguration.uri across Binder IPC, so the direct
        // stream URL resolved by QueueManager travels in RequestMetadata.mediaUri (and as
        // a bundled extra fallback). Prefer it before any lazy-resolution fallback.
        val directUri = item.requestMetadata.mediaUri?.toString()
            ?: item.mediaMetadata.extras?.getString("com.example.musifly.DIRECT_STREAM_URL")
        if (!directUri.isNullOrBlank() && (directUri.startsWith("https://") || directUri.startsWith("http://"))) {
            return item.buildUpon()
                .setUri(Uri.parse(directUri))
                .setCustomCacheKey(item.mediaMetadata.extras?.getString(QueueManager.EXTRA_RESOLVED_CACHE_KEY))
                .build()
        }
        // Preserve a controller's already playable URI and all of its local configuration.
        val suppliedScheme = item.localConfiguration?.uri?.scheme
        if (suppliedScheme.equals("https", ignoreCase = true) || suppliedScheme.equals("http", ignoreCase = true)) {
            return item
        }
        // MediaController may omit LocalConfiguration when sending an item to the session.
        // Restore the explicitly resolved selection before falling back to lazy resolution.
        val resolvedExtras = item.mediaMetadata.extras
        val resolvedUri = resolvedExtras?.getString(QueueManager.EXTRA_STREAM_CACHE_LOOKUP)
            ?.let(StreamUrlCache::get)?.streamUrl?.takeIf(String::isNotBlank)
        if (resolvedUri != null && (item.localConfiguration?.uri == null ||
                item.localConfiguration?.uri?.scheme == QueueManager.RESOLVE_SCHEME ||
                item.localConfiguration?.uri.toString() == resolvedUri)) {
            return item.buildUpon().setUri(resolvedUri)
                .setCustomCacheKey(resolvedExtras?.getString(QueueManager.EXTRA_RESOLVED_CACHE_KEY))
                .build()
        }
        if (item.mediaId.startsWith(OfflineCacheManager.KEY_PREFIX) ||
            item.mediaId.startsWith(OfflineCacheManager.STREAM_PREFIX)) {
            val track = database.offlineCacheDao().get(item.mediaId)
                ?: throw IllegalArgumentException("Local audio is no longer in the library.")
            return cachedMediaItem(track)
        }
        // QueueManager uses a musifly-resolve URI for lazy items. Preserve that URI so
        // ExoPlayer resolves only the item it is about to load; eagerly resolving every
        // item in onAddMediaItems caused the tapped track (and the rest of its queue) to
        // be searched repeatedly before playback began.
        if (item.localConfiguration?.uri != null) return item
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val artist = item.mediaMetadata.artist?.toString().orEmpty()
        if (title.isBlank()) return item
        val extras = item.mediaMetadata.extras
        val trackId = extras?.getString(EXTRA_TRACK_ID)
        if (!trackId.isNullOrBlank()) {
            // Controllers may omit the local URI when parceling a queue. Recreate the lazy
            // request here instead of resolving every playlist item on the session thread.
            val uri = Uri.Builder().scheme(QueueManager.RESOLVE_SCHEME).authority("track")
                .appendQueryParameter("title", title)
                .appendQueryParameter("artist", artist)
                .appendQueryParameter("trackId", trackId)
                .appendQueryParameter("sourceUrl", extras?.getString("com.example.musifly.SOURCE_URL").orEmpty())
                .build()
            return item.buildUpon().setUri(uri).build()
        }
        val resolved = try {
            resolveStream(title, artist)
        } catch (error: Exception) {
            if (error !is CancellationException) AppExceptionMonitor.record(error, "Media item resolution")
            throw error
        }
        val metadata = item.mediaMetadata.buildUpon()
            .setTitle(resolved.title)
            .setArtist(resolved.artist)
            .setArtworkUri(item.mediaMetadata.artworkUri ?: resolved.artworkUrl?.let(Uri::parse))
            .setIsPlayable(true)
            .apply {
                val existingExtras = item.mediaMetadata.extras
                if (existingExtras != null) setExtras(Bundle(existingExtras))
            }
            .build()
        return item.buildUpon()
            .setUri(resolved.streamUrl)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun categoryItem(id: String, title: String, subtitle: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setMediaType(if (id == PLAYLISTS_ID) MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
                    else MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build()
        )
        .build()

    private fun playlistMediaItem(playlist: UserPlaylistEntity): MediaItem = MediaItem.Builder()
        .setMediaId(PLAYLIST_PREFIX + playlist.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(playlist.name)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                .setSubtitle("${playlist.visibilityValue.label} · ${playlist.ownerName}")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build()
        )
        .build()

    private fun importedPlaylistMediaItem(playlist: ImportedPlaylistMetaEntity): MediaItem = MediaItem.Builder()
        .setMediaId(PLAYLIST_PREFIX + playlist.playlistKey)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(playlist.name)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                .setSubtitle(playlist.sourcePlatform)
                .setArtworkUri(playlist.coverUrl.takeIf(String::isNotBlank)?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build()
        ).build()

    private fun smartPlaylistMediaItem(playlist: com.example.musifly.data.SmartPlaylistEntity): MediaItem = MediaItem.Builder()
        .setMediaId(SMART_PREFIX + playlist.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(playlist.name)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                .setSubtitle("Smart playlist · ${playlist.visibilityValue.label}")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build()
        )
        .build()

    private fun libraryMediaItem(track: LibraryTrackEntity): MediaItem = MediaItem.Builder()
        .setMediaId(LIBRARY_TRACK_PREFIX + track.trackId)
        .setUri(Uri.Builder().scheme(QueueManager.RESOLVE_SCHEME).authority("track")
            .appendQueryParameter("title", track.trackName)
            .appendQueryParameter("artist", track.artistNames)
            .appendQueryParameter("trackId", track.trackId)
            .appendQueryParameter("sourceUrl", track.sourceUrl).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.trackName)
                .setArtist(track.artistNames)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setArtworkUri(track.artworkUrl.takeIf(String::isNotBlank)?.let(Uri::parse))
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setExtras(Bundle().apply {
                    putBoolean(EXTRA_NEEDS_RESOLUTION, true)
                    putString(EXTRA_TRACK_ID, track.trackId)
                    putString("com.example.musifly.SOURCE_URL", track.sourceUrl)
                })
                .build()
        )
        .build()

    private fun smartTrackMediaItem(smartId: String, track: LibraryTrackEntity): MediaItem =
        libraryMediaItem(track).buildUpon().setMediaId("$SMART_TRACK_PREFIX$smartId:${track.trackId}").build()

    private fun playlistEntryMediaItem(entry: PlaylistTrackEntity): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId(entry.entryId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(entry.title)
                    .setArtist(entry.artist)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setArtworkUri(entry.artworkUrl.takeIf(String::isNotBlank)?.let(Uri::parse))
                    .setSubtitle("Added by ${entry.addedByName}")
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setExtras(Bundle().apply {
                        putString(EXTRA_TRACK_ID, entry.trackId.ifBlank { entry.entryId })
                        if (entry.streamUrl.isBlank()) putBoolean(EXTRA_NEEDS_RESOLUTION, true)
                    })
                    .build()
            )
        if (entry.streamUrl.isNotBlank()) builder.setUri(entry.streamUrl)
        else builder.setUri(
            Uri.Builder().scheme(QueueManager.RESOLVE_SCHEME).authority("track")
                .appendQueryParameter("title", entry.title)
                .appendQueryParameter("artist", entry.artist)
                .appendQueryParameter("trackId", entry.trackId.ifBlank { entry.entryId }).build()
        )
        return builder.build()
    }

    private fun cachedMediaItem(track: OfflineCachedTrackEntity): MediaItem = MediaItem.Builder()
        .setMediaId(track.cacheKey)
        .setUri(track.sourceUri)
        .setCustomCacheKey(track.cacheKey)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
            .setArtworkUri(track.artworkUrl?.takeIf(String::isNotBlank)?.let(Uri::parse))
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setIsPlayable(true).setIsBrowsable(false).build())
        .build()

    private fun offlineMediaItem(track: OfflineTrackEntity): MediaItem = MediaItem.Builder()
        .setMediaId(OFFLINE_TRACK_PREFIX + track.fileName)
        .setUri(EncryptedOfflineAudio.offlineUri(track.fileName))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setExtras(Bundle().apply { putString(EXTRA_TRACK_ID, track.trackId) })
                .build()
        )
        .build()

    // endregion

    companion object {
private const val BUFFERING_WATCHDOG_MS = 20_000L
        private const val REPEAT_LIMIT_STATUS_DURATION_MS = 3_000L
        private const val MAX_EQUALIZERS = 4
        private const val MAX_ERROR_RETRY_ENTRIES = 100
        private const val PRELOAD_ERROR_BACKOFF_MS = 5_000L
        private const val FOREGROUND_FALLBACK_DELAY_MS = 2_500L
        private const val FALLBACK_CHANNEL_ID = "musifly_playback_ready"
        private const val MEDIA_NOTIFICATION_ID = 1001
        // Media3 does not expose the legacy content-style support flag as a constant.
        private const val CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        const val ROOT_ID = "musifly_root"
        const val LIBRARY_ID = "tab_recent"
        const val PLAYLISTS_ID = "tab_playlists"
        const val PUBLIC_ID = "category:public"
        const val OFFLINE_ID = "tab_offline"
        const val IMPORTED_PLAYLIST_PREFIX = "imported-playlist:"
        const val PLAYLIST_PREFIX = "playlist_"
        const val SMART_PREFIX = "smart:"
        const val LIBRARY_TRACK_PREFIX = "library:"
        const val SMART_TRACK_PREFIX = "smarttrack:"
        const val OFFLINE_TRACK_PREFIX = "offline:"
        const val EXTRA_PLAYLIST_ID = "com.example.musifly.PLAYLIST_ID"
        const val EXTRA_TRACK_ID = "com.example.musifly.TRACK_ID"
        const val EXTRA_JAM_ID = "com.example.musifly.JAM_ID"
        const val EXTRA_NEEDS_RESOLUTION = "com.example.musifly.NEEDS_RESOLUTION"
    }
}
