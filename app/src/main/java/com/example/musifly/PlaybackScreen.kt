package com.example.musifly

import android.content.ComponentName
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.ImportedPlaylistMetaEntity
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.PlaylistPlaybackSettings
import com.example.musifly.importing.ImportedPlaylistRepository
import com.example.musifly.lyrics.LyricsRepository
import com.example.musifly.lyrics.LyricsState
import com.example.musifly.lyrics.TimedLyricLine
import com.example.musifly.playback.ActivePlaybackAudio
import com.example.musifly.playback.EqualizerPreset
import com.example.musifly.playback.MusicBrainzMetadataRepository
import com.example.musifly.playback.PlaybackKeys
import com.example.musifly.playback.PlaybackPreferences
import com.example.musifly.playback.PlaybackPreferencesRepository
import com.example.musifly.playback.PlaybackDiagnostics
import com.example.musifly.playback.PlaybackRepeatState
import com.example.musifly.playback.QueueManager
import com.example.musifly.playback.MediaSessionCommands
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import android.os.Bundle
import com.example.musifly.playback.ReccoBeatsRepository
import com.example.musifly.playback.StreamQuality
import com.example.musifly.playback.TrackDetails
import com.example.musifly.streaming.CatalogSearchRepository
import com.example.musifly.streaming.SearchResultTrack
import com.example.musifly.social.PrivacySettingsRepository
import com.example.musifly.ui.theme.*
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.roundToInt

@Composable
private fun Seek3SecondButton(
    label: String,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(44.dp).semantics { this.contentDescription = contentDescription },
        shape = CircleShape,
        color = if (enabled) Color(0xFF171C24) else Color(0xFF242A33),
        contentColor = PlatinumWhite,
        border = BorderStroke(1.dp, ChromeSilver.copy(alpha = if (enabled) 0.55f else 0.25f)),
        shadowElevation = 2.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = if (enabled) PlatinumWhite else SlateMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlaybackScreen(onOpenSpotify: () -> Unit, onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var future by remember { mutableStateOf<ListenableFuture<MediaController>?>(null) }
    var playing by remember { mutableStateOf(false) }
    var playRequested by remember { mutableStateOf(false) }
    var playerState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var activeMediaItem by remember { mutableStateOf<MediaItem?>(null) }
    val activeAudioSnapshot by ActivePlaybackAudio.state.collectAsState()
    val activeAudioFormat = activeAudioSnapshot?.takeIf { it.mediaId == activeMediaItem?.mediaId }?.format
    var queueItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var contentTab by remember { mutableStateOf(0) } // 0 = Up Next, 1 = Lyrics, 2 = Search
    var queueSheetOpen by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }
    var trackDetails by remember { mutableStateOf(TrackDetails.from(null)) }
    var lyricLines by remember { mutableStateOf<List<TimedLyricLine>>(emptyList()) }
    var plainLyrics by remember { mutableStateOf("") }
    var instrumentalLyrics by remember { mutableStateOf(false) }
    var lyricsStatus by remember { mutableStateOf("") }
    val lyricListState = rememberLazyListState()
    var playbackSettingsOpen by remember { mutableStateOf(false) }
    var playbackPreferences by remember { mutableStateOf(PlaybackPreferences()) }
    var playlistId by remember { mutableStateOf(PlaybackKeys.SAMPLE_PLAYLIST_ID) }
    var playlistCrossfade by remember { mutableFloatStateOf(0f) }
    var playlistEq by remember { mutableStateOf<EqualizerPreset?>(null) }
    var bannerMessage by remember { mutableStateOf("") }
    var bannerIsError by remember { mutableStateOf(false) }
    var crashLogsOpen by remember { mutableStateOf(false) }
    var playlistMenuExpanded by remember { mutableStateOf(false) }
    var showMoveToPlaylist by remember { mutableStateOf(false) }
    var showAddToCustomPlaylist by remember { mutableStateOf(false) }
    var isScratching by remember { mutableStateOf(false) }
    var resumeAfterScratch by remember { mutableStateOf(false) }
    var scratchDeltaMs by remember { mutableLongStateOf(0L) }
    var playlistTransferMove by remember { mutableStateOf(false) }
    var activeLibraryTrack by remember { mutableStateOf<LibraryTrackEntity?>(null) }
    val scope = rememberCoroutineScope()
    val smartShuffleRecommender = remember { ReccoBeatsRepository() }
    val lyricsRepository = remember { LyricsRepository() }
    val repeatOneEnabled by PlaybackRepeatState.isRepeatEnabled.collectAsState()
    val repeatPlayCount by PlaybackRepeatState.repeatCount.collectAsState()
    val playbackFailure by PlaybackDiagnostics.error.collectAsState(initial = null)
    val smartShuffleOn by QueueManager.smartShuffleEnabled.collectAsState()
    val trackDetailsRepository = remember { MusicBrainzMetadataRepository() }
    val preferencesRepository = remember(context) { PlaybackPreferencesRepository(context) }
    val database = remember(context) { MusiflyDatabase.get(context) }
    val catalogSearch = remember(database) { CatalogSearchRepository(database.recentSearchDao()) }
    val privacySettings = remember(context) { PrivacySettingsRepository(context) }
    val playlistSettingsDao = remember(database) { database.playlistPlaybackSettingsDao() }
    val playlistEditDao = remember(database) { database.playlistEditDao() }
    val playlistSummaries by remember(playlistEditDao) { playlistEditDao.observePlaylistCounts() }
        .collectAsState(initial = emptyList())
    val importedPlaylists = remember(playlistSummaries) {
        ImportedPlaylistRepository.summariesFromMemberships(playlistSummaries)
    }

    fun launchCatching(source: String, successMessage: String? = null, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                if (successMessage != null) {
                    bannerMessage = successMessage
                    bannerIsError = false
                } else if (bannerIsError) {
                    bannerMessage = ""
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, source)
                bannerMessage = "The action could not be completed. Please try again."
                bannerIsError = true
            }
        }
    }

    fun controllerAction(source: String, block: (MediaController) -> Unit) {
        val player = controller ?: return
        runCatching { block(player) }
            .onFailure { error ->
                AppExceptionMonitor.record(error, source)
                bannerMessage = "The player could not complete that action."
                bannerIsError = true
            }
    }

    fun performSmartShuffle() {
        val player = controller
        if (player?.currentMediaItem == null) {
            bannerMessage = "Play a track first, then try Smart Shuffle."
            bannerIsError = true
            return
        }
        val future = player.sendCustomCommand(
            SessionCommand(MediaSessionCommands.ACTION_TOGGLE_SMART_SHUFFLE, Bundle.EMPTY), Bundle.EMPTY
        )
        future.addListener({
            val success = runCatching { future.get().resultCode == SessionResult.RESULT_SUCCESS }.getOrDefault(false)
            bannerMessage = if (success) "" else "No upcoming tracks to shuffle."
            bannerIsError = !success
        }, ContextCompat.getMainExecutor(context))
    }

    LaunchedEffect(preferencesRepository) {
        try {
            preferencesRepository.preferences.collect { playbackPreferences = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "preferences.collect")
            bannerMessage = "Could not load playback settings."
            bannerIsError = true
        }
    }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, MusicPlaybackService::class.java))
        val controllerFuture = MediaController.Builder(context, token).buildAsync()
        future = controllerFuture
        controllerFuture.addListener({
            runCatching { controllerFuture.get() }
                .onSuccess { player ->
                    controller = player
                    playing = player.isPlaying
                    playRequested = player.playWhenReady
                    playerState = player.playbackState
                    currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
                    position = player.currentPosition
                    duration = player.duration.coerceAtLeast(0L)
                    activeMediaItem = player.currentMediaItem
                    queueItems = player.queueSnapshot()
                }
                .onFailure { error ->
                    if (error !is CancellationException) {
                        AppExceptionMonitor.record(error, "MediaController connect")
                        bannerMessage = "Could not connect to playback. Try again in a moment."
                        bannerIsError = true
                    }
                }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            future?.let { MediaController.releaseFuture(it) }
            future = null
            controller = null
        }
    }

    DisposableEffect(controller) {
        val player = controller ?: return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { playRequested = playWhenReady }
            override fun onPlaybackStateChanged(playbackState: Int) { playerState = playbackState }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
                duration = player.duration.coerceAtLeast(0L)
                position = player.currentPosition
                activeMediaItem = mediaItem
                queueItems = player.queueSnapshot()
            }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                queueItems = player.queueSnapshot()
            }
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                activeMediaItem = player.currentMediaItem
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(controller) {
        while (true) {
            controller?.let { player ->
                runCatching {
                    playing = player.isPlaying
                    playRequested = player.playWhenReady
                    playerState = player.playbackState
                    currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
                    position = player.currentPosition
                    duration = player.duration.coerceAtLeast(0L)
                    activeMediaItem = player.currentMediaItem
                    queueItems = player.queueSnapshot()
                }.onFailure { error ->
                    if (error !is CancellationException) {
                        AppExceptionMonitor.record(error, "player polling")
                    }
                }
            }
            delay(500)
        }
    }

    val activeTrack = activeMediaItem ?: queueItems.getOrNull(currentIndex)
    LaunchedEffect(activeTrack?.mediaId) {
        trackDetails = TrackDetails.from(activeTrack)
        val title = activeTrack?.mediaMetadata?.title?.toString().orEmpty()
        val artist = activeTrack?.mediaMetadata?.artist?.toString().orEmpty()
        if (title.isNotBlank() && artist.isNotBlank()) {
            try {
                val (writers, producers, label) = trackDetailsRepository.findCredits(title, artist)
                trackDetails = trackDetails.copy(
                    writers = trackDetails.writers ?: writers,
                    producers = trackDetails.producers ?: producers,
                    label = trackDetails.label ?: label
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "MusicBrainz credits")
            }
            try {
                val analysis = smartShuffleRecommender.findAnalysis(title, artist)
                if (analysis != null) {
                    trackDetails = trackDetails.copy(
                        bpm = trackDetails.bpm ?: analysis.bpm,
                        musicalKey = trackDetails.musicalKey ?: analysis.key,
                        energy = trackDetails.energy ?: analysis.energy,
                        mood = trackDetails.mood ?: analysis.mood
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "ReccoBeats analysis")
            }
        }
    }
    LaunchedEffect(activeTrack?.mediaId) {
        val title = activeTrack?.mediaMetadata?.title?.toString().orEmpty()
        val artist = activeTrack?.mediaMetadata?.artist?.toString().orEmpty()
        lyricLines = emptyList()
        plainLyrics = ""
        instrumentalLyrics = false
        if (title.isBlank() || artist.isBlank()) {
            lyricsStatus = "Track title and artist are required to find lyrics."
        } else {
            lyricsStatus = "Looking up lyrics…"
            try {
                val extras = activeTrack?.mediaMetadata?.extras
                val sourceUrl = extras?.getString("com.example.musifly.SOURCE_URL").orEmpty()
                val sourcePlatform = extras?.getString("com.example.musifly.SOURCE_PLATFORM").orEmpty()
                when (val state = lyricsRepository.findState(
                    track = title,
                    artist = artist,
                    durationMs = duration,
                    sourceUrl = sourceUrl,
                    isYouTubeMusic = sourcePlatform.equals("YOUTUBE_MUSIC", ignoreCase = true) ||
                        sourceUrl.contains("youtube.com", ignoreCase = true) ||
                        sourceUrl.contains("youtu.be", ignoreCase = true)
                )) {
                    is LyricsState.Available -> {
                        lyricLines = LyricsRepository.parseSynced(state.lyrics.syncedLyrics)
                        plainLyrics = state.lyrics.plainLyrics.orEmpty()
                        lyricsStatus = if (lyricLines.isNotEmpty()) "Synced lyrics" else "Unsynced lyrics"
                        try {
                            if (!privacySettings.current().isPrivateActive()) {
                                catalogSearch.indexLyrics(
                                    SearchResultTrack(
                                        title, artist, sourceUrl, durationMs = duration,
                                        platform = sourcePlatform.ifBlank { "LOCAL" }
                                    ),
                                    plainLyrics.ifBlank { state.lyrics.syncedLyrics.orEmpty() }
                                )
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            AppExceptionMonitor.record(error, "Index lyrics for search")
                        }
                    }
                    LyricsState.Instrumental -> {
                        instrumentalLyrics = true
                        lyricsStatus = "Instrumental track"
                    }
                    LyricsState.Unavailable -> {
                        lyricsStatus = "No lyrics found"
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "Lyrics lookup")
                lyricsStatus = "Lyrics are unavailable. Try again later."
            }
        }
    }
    val activeLyricIndex = lyricLines.indexOfLast { it.timeMs <= position }.coerceAtLeast(0)
    LaunchedEffect(contentTab, activeLyricIndex) {
        if (contentTab == 1 && lyricLines.isNotEmpty()) lyricListState.animateScrollToItem(activeLyricIndex)
    }

    BackHandler {
        when {
            playbackSettingsOpen -> playbackSettingsOpen = false
            contentTab != 0 -> contentTab = 0
            else -> onBack()
        }
    }

    val activeTitle = activeTrack?.mediaMetadata?.title?.toString().orEmpty().ifBlank {
        if (activeTrack == null) "Nothing playing" else "Untitled track"
    }
    val activeArtist = activeTrack?.mediaMetadata?.artist?.toString().orEmpty().ifBlank {
        if (activeTrack == null) "Find a track in Search to start listening" else "Unknown artist"
    }
    val activeSourcePlaylistId = activeTrack?.mediaMetadata?.extras
        ?.getString(PlaybackKeys.EXTRA_PLAYLIST_ID).orEmpty()

    fun chooseNowPlayingTransfer(move: Boolean) {
        val item = activeTrack ?: return
        playlistTransferMove = move
        scope.launch {
            val extras = item.mediaMetadata.extras
            val trackId = extras?.getString(PlaybackKeys.EXTRA_TRACK_ID).orEmpty()
            activeLibraryTrack = (if (trackId.isNotBlank()) database.libraryTrackDao().get(trackId) else null)
                ?: database.libraryTrackDao().findByTitleAndArtist(
                    item.mediaMetadata.title?.toString().orEmpty(),
                    item.mediaMetadata.artist?.toString().orEmpty()
                )
            if (activeLibraryTrack == null) {
                bannerMessage = "This track is not in your imported library."
                bannerIsError = true
            } else {
                showMoveToPlaylist = true
            }
        }
    }

    fun playingTrackForCustomPlaylist(): LibraryTrackEntity {
        val artwork = activeTrack?.mediaMetadata?.artworkUri?.toString().orEmpty()
        activeLibraryTrack?.let { return it.copy(artworkUrl = it.artworkUrl.ifBlank { artwork }) }
        val extras = activeTrack?.mediaMetadata?.extras
        val uri = activeTrack?.localConfiguration?.uri?.toString().orEmpty()
        val sourceUrl = extras?.getString("com.example.musifly.SOURCE_URL").orEmpty().ifBlank { uri }
        return LibraryTrackEntity(
            trackId = extras?.getString(PlaybackKeys.EXTRA_TRACK_ID).orEmpty().ifBlank {
                activeTrack?.mediaId?.ifBlank { null } ?: "now-playing-${UUID.randomUUID()}"
            },
            trackName = activeTitle,
            artistNames = activeArtist,
            sourcePlatform = "MUSIFLY_CUSTOM",
            sourceUrl = sourceUrl,
            cachedStreamUrl = uri.takeIf { it.startsWith("https://") }.orEmpty(),
            cachedStreamExpiryMs = if (uri.startsWith("https://")) System.currentTimeMillis() + 4 * 60 * 60 * 1_000L else 0L,
            artworkUrl = artwork
        )
    }

    fun transferNowPlaying(targetId: String, targetName: String) {
        val track = activeLibraryTrack ?: return
        scope.launch {
            runCatching {
                if (playlistTransferMove && activeSourcePlaylistId.isNotBlank()) {
                    playlistEditDao.moveTrackToPlaylist(track, activeSourcePlaylistId, targetId)
                } else {
                    playlistEditDao.copyTrackToPlaylist(track, targetId)
                }
            }.onSuccess {
                bannerMessage = "${if (playlistTransferMove) "Moved" else "Added"} '${track.trackName}' to '$targetName'"
                bannerIsError = false
                showMoveToPlaylist = false
            }.onFailure { error ->
                AppExceptionMonitor.record(error, "nowPlaying.playlist.transfer")
                bannerMessage = "Could not transfer this track."
                bannerIsError = true
            }
        }
    }

    fun removeNowPlayingFromPlaylist() {
        if (activeSourcePlaylistId.isBlank()) return
        val item = activeTrack ?: return
        scope.launch {
            val trackId = item.mediaMetadata.extras?.getString(PlaybackKeys.EXTRA_TRACK_ID).orEmpty()
            val track = (if (trackId.isNotBlank()) database.libraryTrackDao().get(trackId) else null)
                ?: database.libraryTrackDao().findByTitleAndArtist(
                    item.mediaMetadata.title?.toString().orEmpty(),
                    item.mediaMetadata.artist?.toString().orEmpty()
                )
            if (track == null) return@launch
            runCatching {
                playlistEditDao.removeTrackFromPlaylist(track, activeSourcePlaylistId)
            }.onSuccess {
                bannerMessage = "Removed '${track.trackName}' from the current playlist"
                bannerIsError = false
            }.onFailure { error ->
                AppExceptionMonitor.record(error, "nowPlaying.playlist.remove")
                bannerMessage = "Could not remove this track."
                bannerIsError = true
            }
        }
    }

    val sleepRemainingMs = playbackPreferences.sleepDeadlineEpochMs?.let { it - System.currentTimeMillis() }
    val sleepActive = sleepRemainingMs != null && sleepRemainingMs > 0L
    val qualityPillLabel = when {
        playbackPreferences.quality == StreamQuality.LOSSLESS -> "Hi-Fi"
        else -> playbackPreferences.quality.label
    }
    val qualityPillSelected = activeAudioFormat?.isLossless == true || playbackPreferences.quality != StreamQuality.NORMAL

    if (playbackSettingsOpen) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(CloudSurface, PureWhite)))) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("AUDIO LAB", color = SkyBlueDeep, fontFamily = OrbitronFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Audio settings",
                                color = PolishedPlatinum,
                                fontFamily = OrbitronFamily,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.polishedSilverText()
                            )
                        }
                        SkyOutlinedButton("Back to player", onClick = { playbackSettingsOpen = false })
                    }
                }
                if (bannerMessage.isNotBlank()) {
                    item { MusiflyBanner(bannerMessage, bannerIsError) }
                }
                item {
                    AudioSettingsPanel(
                        preferences = playbackPreferences,
                        playlistId = playlistId,
                        playlistCrossfade = playlistCrossfade,
                        playlistEq = playlistEq,
                        onPlaylistIdChange = { playlistId = it },
                        onPlaylistCrossfadeChange = { playlistCrossfade = it },
                        onPlaylistEqChange = { playlistEq = it },
                        onSetQuality = { quality ->
                            launchCatching("setQuality") { preferencesRepository.setQuality(quality) }
                        },
                        onSetEqualizerPreset = { preset ->
                            launchCatching("setEqualizerPreset") { preferencesRepository.setEqualizerPreset(preset) }
                        },
                        onSetVocalReductionDb = { db ->
                            launchCatching("setVocalReductionDb") { preferencesRepository.setVocalReductionDb(db) }
                        },
                        onSetCrossfadeSeconds = { seconds ->
                            launchCatching("setCrossfadeSeconds") { preferencesRepository.setCrossfadeSeconds(seconds) }
                        },
                        onSetSleepFadeSeconds = { seconds ->
                            launchCatching("setSleepFadeSeconds") { preferencesRepository.setSleepFadeSeconds(seconds) }
                        },
                        onStartSleepTimer = { minutes ->
                            launchCatching("startSleepTimer", "Sleep timer set for $minutes minutes.") {
                                preferencesRepository.startSleepTimer(minutes)
                            }
                        },
                        onSnoozeSleepTimer = {
                            launchCatching("snoozeSleepTimer", "Sleep timer snoozed by 10 minutes.") {
                                preferencesRepository.snoozeSleepTimer()
                            }
                        },
                        onClearSleepTimer = {
                            launchCatching("clearSleepTimer", "Sleep timer cancelled.") {
                                preferencesRepository.setSleepDeadline(null)
                            }
                        },
                        onSavePlaylistSettings = {
                            launchCatching("savePlaylistSettings", "Playlist override saved.") {
                                playlistSettingsDao.upsert(
                                    PlaylistPlaybackSettings(
                                        playlistId.trim(),
                                        playlistCrossfade.roundToInt(),
                                        playlistEq?.name
                                    )
                                )
                            }
                        },
                        onViewCrashLogs = { crashLogsOpen = true }
                    )
                }
            }
        }
    } else {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF10141A),
                            Color(0xFF080B0F),
                            PureWhite
                        )
                    )
                )
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    PlayerTopBar(
                        onBack = onBack,
                        onOpenSettings = { playbackSettingsOpen = true }
                    )
                }

                item { Spacer(Modifier.height(10.dp)) }

                item {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .size(320.dp)
                                .background(
                                    Brush.radialGradient(
                                        listOf(Color(0x33E2E8F0), Color.Transparent)
                                    ),
                                    CircleShape
                                )
                        )
                        SpinningVinylDisc(
                            artworkUrl = activeTrack?.mediaMetadata?.artworkUri?.toString(),
                            title = activeTitle,
                            isPlaying = playing,
                            discSize = 265.dp,
                            isScratching = isScratching,
                            onScratchStart = {
                                controller?.let { player ->
                                    resumeAfterScratch = player.isPlaying
                                    scratchDeltaMs = 0L
                                    isScratching = true
                                    if (resumeAfterScratch) player.pause()
                                }
                            },
                            onScratchDelta = { angleDelta ->
                                controller?.let { player ->
                                    val delta = (angleDelta / 360f * 15_000f).toLong()
                                    scratchDeltaMs += delta
                                    val max = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                    val next = (position + delta).coerceIn(0L, max)
                                    position = next
                                    player.seekTo(next)
                                }
                            },
                            onScratchEnd = {
                                isScratching = false
                                if (resumeAfterScratch) {
                                    PlaybackDiagnostics.setMiniPlayerDismissed(false)
                                    controller?.play()
                                }
                                resumeAfterScratch = false
                            }
                        )
                        if (isScratching) {
                            Text(
                                text = "${timeLabel(position)} (${if (scratchDeltaMs <= 0L) "-" else "+"}${timeLabel(kotlin.math.abs(scratchDeltaMs))})",
                                color = PolishedPlatinum,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 10.dp)
                                    .background(Color(0xEE0B0E14), RoundedCornerShape(50))
                                    .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(50))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                item { Spacer(Modifier.height(20.dp)) }

                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = activeTitle,
                            color = PolishedPlatinum,
                            fontFamily = OrbitronFamily,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.polishedSilverText(),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 32.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = activeArtist,
                            color = BrushedSilver,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        activeAudioFormat?.let { format ->
                            Spacer(Modifier.height(8.dp))
                            val label = buildString {
                                if (format.isLossless) append("HI-FI LOSSLESS · ")
                                append(format.displayCodec.uppercase())
                                if (format.sampleRateHz > 0) append(" · ${"%.1f".format(format.sampleRateHz / 1_000.0)} kHz")
                                if (format.bitrate > 0) append(" · ${format.bitrate / 1_000} kbps")
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (format.isLossless) Color(0xFF0C0F14) else CloudSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (format.isLossless) Color(0xFFE0E0E0) else BorderHairline
                                )
                            ) {
                                Text(
                                    text = label,
                                    color = if (format.isLossless) Color(0xFFE0E0E0) else CoolSlate,
                                    fontSize = 10.sp,
                                    fontWeight = if (format.isLossless) FontWeight.Bold else FontWeight.Medium,
                                    letterSpacing = 0.6.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Track details · SongDNA",
                                color = SkyBlueDeep,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable(enabled = activeTrack != null) { detailsOpen = true }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                            Box {
                                Text(
                                    text = "⋮",
                                    color = ChromeSilver,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(enabled = activeTrack != null) { playlistMenuExpanded = true }
                                        .padding(horizontal = 9.dp, vertical = 2.dp)
                                )
                                DropdownMenu(
                                    expanded = playlistMenuExpanded,
                                    onDismissRequest = { playlistMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Play Next") },
                                        onClick = {
                                            playlistMenuExpanded = false
                                            val item = activeTrack
                                            val success = item != null && controller?.let { QueueManager.playNext(it, item) } == true
                                            com.example.musifly.playback.QueueNotice.show(if (success) "Added to queue" else "Could not update queue")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Add to Queue") },
                                        onClick = {
                                            playlistMenuExpanded = false
                                            val item = activeTrack
                                            val success = item != null && controller?.let { QueueManager.addToQueue(it, item) } == true
                                            com.example.musifly.playback.QueueNotice.show(if (success) "Added to queue" else "Could not update queue")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Add to Custom Playlist") },
                                        onClick = { playlistMenuExpanded = false; showAddToCustomPlaylist = true }
                                    )
                                    if (activeSourcePlaylistId.isNotBlank()) {
                                        DropdownMenuItem(
                                            text = { Text("Move to Playlist…") },
                                            onClick = { playlistMenuExpanded = false; chooseNowPlayingTransfer(move = true) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Remove from Playlist") },
                                            onClick = { playlistMenuExpanded = false; removeNowPlayingFromPlaylist() }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Add to Another Playlist…") },
                                        onClick = { playlistMenuExpanded = false; chooseNowPlayingTransfer(move = false) }
                                    )
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(10.dp)) }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SkyPill(
                            label = if (smartShuffleOn) "Smart Shuffle • On" else "Smart Shuffle",
                            selected = smartShuffleOn,
                            onClick = { performSmartShuffle() }
                        )
                        SkyPill(
                            label = if (!repeatOneEnabled) "↻ Repeat" else "↻ Repeat • $repeatPlayCount/3",
                            selected = repeatOneEnabled,
                            enabled = controller?.currentMediaItem != null,
                            onClick = {
                                PlaybackRepeatState.toggle()
                            }
                        )
                        SkyPill(
                            label = if (contentTab == 1) "Lyrics · On" else "Lyrics",
                            selected = contentTab == 1,
                            onClick = { contentTab = if (contentTab == 1) 0 else 1 }
                        )
                        SkyPill(
                            label = if (playbackPreferences.vocalReductionDb > 0) "Karaoke · On" else "Karaoke",
                            selected = playbackPreferences.vocalReductionDb > 0,
                            onClick = {
                                val next = if (playbackPreferences.vocalReductionDb > 0) 0 else 6
                                launchCatching("setVocalReductionDb") { preferencesRepository.setVocalReductionDb(next) }
                            }
                        )
                        SkyPill(
                            label = qualityPillLabel,
                            selected = qualityPillSelected,
                            onClick = {
                                val next = StreamQuality.entries[(playbackPreferences.quality.ordinal + 1) % StreamQuality.entries.size]
                                launchCatching("setQuality") { preferencesRepository.setQuality(next) }
                            }
                        )
                        SkyPill(
                            label = if (sleepActive && sleepRemainingMs != null) "Sleep · ${formatSleepRemaining(sleepRemainingMs)}" else "Sleep Timer",
                            selected = sleepActive,
                            onClick = {
                                if (sleepActive) {
                                    launchCatching("clearSleepTimer") { preferencesRepository.setSleepDeadline(null) }
                                } else {
                                    launchCatching("startSleepTimer") { preferencesRepository.startSleepTimer(30) }
                                }
                            }
                        )
                    }
                }

                item { Spacer(Modifier.height(14.dp)) }

                item {
                    Column(Modifier.fillMaxWidth()) {
                        val sliderMax = duration.coerceAtLeast(1L).toFloat()
                        Box(Modifier.fillMaxWidth().height(48.dp)) {
                            Slider(
                                value = position.toFloat().coerceIn(0f, sliderMax),
                                onValueChange = { position = it.toLong() },
                                onValueChangeFinished = { controllerAction("seek") { it.seekTo(position) } },
                                valueRange = 0f..sliderMax,
                                enabled = controller != null,
                                colors = SliderDefaults.colors(
                                    thumbColor = SkyBlue,
                                    activeTrackColor = SkyBlue,
                                    inactiveTrackColor = SkyTint,
                                    activeTickColor = Color.Transparent,
                                    inactiveTickColor = Color.Transparent,
                                    disabledThumbColor = SkyGray,
                                    disabledActiveTrackColor = SkyGray,
                                    disabledInactiveTrackColor = SkyTint.copy(alpha = 0.7f),
                                    disabledActiveTickColor = Color.Transparent,
                                    disabledInactiveTickColor = Color.Transparent
                                ),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(timeLabel(position), color = CoolSlate, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "-${timeLabel((duration - position).coerceAtLeast(0L))}",
                                color = CoolSlate,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                item { Spacer(Modifier.height(8.dp)) }

                item {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val gap = if (maxWidth < 340.dp) 8.dp else 12.dp
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
                        ) {
                        SkyCircleIconButton(
                            kind = SkyGlyphKind.PREV,
                            onClick = { controllerAction("previous") { QueueManager.skipToPrevious(it) } },
                            size = 44.dp,
                            enabled = controller != null
                        )
                        Seek3SecondButton(
                            label = "-3s",
                            contentDescription = "Rewind 3 seconds",
                            enabled = controller != null,
                            onClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                controllerAction("seekBackward3Seconds") {
                                    position = QueueManager.seekBackward3Seconds(it)
                                }
                            }
                        )
                        SilverPlayButton(
                            kind = if (playing && playerState == Player.STATE_READY) {
                                SkyGlyphKind.PAUSE
                            } else {
                                SkyGlyphKind.PLAY
                            },
                            onClick = {
                                controllerAction("playPause") {
                                    if (it.playWhenReady) it.pause() else {
                                        PlaybackDiagnostics.setMiniPlayerDismissed(false)
                                        it.play()
                                    }
                                }
                            },
                            size = 72.dp,
                            enabled = controller != null,
                            loading = playRequested && playerState == Player.STATE_BUFFERING
                        )
                        Seek3SecondButton(
                            label = "+3s",
                            contentDescription = "Forward 3 seconds",
                            enabled = controller != null,
                            onClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                controllerAction("seekForward3Seconds") {
                                    position = QueueManager.seekForward3Seconds(it)
                                }
                            }
                        )
                        SkyCircleIconButton(
                            kind = SkyGlyphKind.NEXT,
                            onClick = { controllerAction("next") { QueueManager.skipToNext(it) } },
                            size = 44.dp,
                            enabled = controller != null
                        )
                        }
                    }
                }

                if (bannerMessage.isNotBlank()) {
                    item {
                        Spacer(Modifier.height(12.dp))
                        MusiflyBanner(bannerMessage, bannerIsError)
                    }
                }
                if (playbackFailure != null) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        PlaybackFailureBanner()
                    }
                }

                item { Spacer(Modifier.height(18.dp)) }

                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(PureWhite.copy(alpha = 0.82f), RoundedCornerShape(50))
                            .border(1.dp, BorderHairline, RoundedCornerShape(50))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            "Up Next" to SkyGlyphKind.QUEUE,
                            "Lyrics" to SkyGlyphKind.LYRICS,
                            "Search" to SkyGlyphKind.SEARCH
                        ).forEachIndexed { index, (label, glyph) ->
                            val selected = contentTab == index
                            Surface(
                                onClick = { if (index == 0) queueSheetOpen = true else contentTab = index },
                                modifier = Modifier.weight(1f).height(38.dp),
                                shape = RoundedCornerShape(50),
                                color = if (selected) SkyTint else Color.Transparent,
                                contentColor = if (selected) SkyBlueDeep else CoolSlate,
                                border = if (selected) BorderStroke(1.dp, SkyBlue.copy(alpha = 0.45f)) else null,
                                shadowElevation = 0.dp
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    SkyGlyph(glyph, if (selected) SkyBlueDeep else CoolSlate, size = 15.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        label,
                                        color = if (selected) SkyBlueDeep else CoolSlate,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(12.dp)) }

                when (contentTab) {
                    0 -> {
                        item {
                            SkyPill(label = "Open Up Next", selected = true, onClick = { queueSheetOpen = true })
                        }
                    }
                    1 -> {
                        item {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .height(320.dp)
                                    .silverGlassCard(RoundedCornerShape(24.dp))
                                    .padding(16.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "LYRICS",
                                        color = SkyBlueDeep,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.4.sp
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ChromeSilver.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = when {
                                                lyricLines.isNotEmpty() -> "SYNCED"
                                                plainLyrics.isNotBlank() -> "PLAIN LYRICS"
                                                instrumentalLyrics -> "INSTRUMENTAL"
                                                else -> "LYRICS"
                                            },
                                            color = PlatinumWhite,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.6.sp,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        lyricsStatus,
                                        modifier = Modifier.weight(1f),
                                        color = CoolSlate,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        textAlign = TextAlign.End,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                if (lyricLines.isNotEmpty()) {
                                    LazyColumn(
                                        state = lyricListState,
                                        modifier = Modifier.fillMaxWidth().weight(1f)
                                    ) {
                                        itemsIndexed(lyricLines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
                                            val isActive = index == activeLyricIndex
                                            val distance = index - activeLyricIndex
                                            val alpha = when {
                                                isActive -> 1f
                                                distance > 0 -> (0.9f - distance * 0.05f).coerceIn(0.45f, 0.9f)
                                                else -> 0.35f
                                            }
                                            val lineColor = if (isActive) SlateNavy else SlateMuted.copy(alpha = alpha)
                                            Text(
                                                text = line.text.ifBlank { "♪" },
                                                color = lineColor,
                                                fontSize = if (isActive) 20.sp else 16.sp,
                                                lineHeight = if (isActive) 28.sp else 23.sp,
                                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { controllerAction("seekToLyric") { it.seekTo(line.timeMs) } }
                                                    .padding(vertical = 7.dp)
                                            )
                                        }
                                    }
                                } else if (instrumentalLyrics) {
                                    Box(
                                        Modifier.fillMaxWidth().weight(1f),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Surface(
                                                shape = CircleShape,
                                                color = ChromeSilver.copy(alpha = 0.14f),
                                                border = BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.42f)),
                                                modifier = Modifier.size(68.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = "♫",
                                                        color = PlatinumWhite,
                                                        fontSize = 34.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(12.dp))
                                            Text(
                                                text = "Instrumental Track",
                                                color = PlatinumWhite,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                } else if (plainLyrics.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .verticalScroll(rememberScrollState()),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = plainLyrics,
                                            color = PolishedPlatinum,
                                            fontSize = 16.sp,
                                            lineHeight = 26.sp,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)
                                        )
                                    }
                                } else {
                                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = lyricsStatus.ifBlank { "No lyrics available for this track yet." },
                                            color = CoolSlate,
                                            fontSize = 14.sp,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        item {
                            SearchPanel(
                                database = database,
                                controller = controller,
                                quality = playbackPreferences.quality,
                                onQuality = { quality -> launchCatching("setSearchQuality") { preferencesRepository.setQuality(quality) } },
                                playlists = importedPlaylists
                            )
                        }
                    }
                }
            }
        }
    }

    if (queueSheetOpen) com.example.musifly.playback.UpNextSheet(controller) { queueSheetOpen = false }
    if (detailsOpen) TrackDetailsDialog(activeTrack, trackDetails) { detailsOpen = false }
    if (crashLogsOpen) CrashLogsDialog { crashLogsOpen = false }
    if (showMoveToPlaylist) {
        MoveToPlaylistSheet(
            playlists = importedPlaylists,
            sourcePlaylistId = activeSourcePlaylistId.takeIf(String::isNotBlank),
            onDismiss = { showMoveToPlaylist = false },
            onSelectDestination = { destination -> transferNowPlaying(destination.key, destination.name) },
            onCreatePlaylist = { name, description, platform ->
                val key = "custom-${UUID.randomUUID()}"
                scope.launch {
                    runCatching {
                        playlistEditDao.upsert(
                            ImportedPlaylistMetaEntity(
                                playlistKey = key,
                                name = name,
                                description = description,
                                sourcePlatform = platform,
                                createdAtEpochMs = System.currentTimeMillis()
                            )
                        )
                        val track = activeLibraryTrack ?: error("No library track is selected")
                        playlistEditDao.transferTracksToPlaylist(
                            tracks = listOf(track),
                            sourcePlaylistId = activeSourcePlaylistId.takeIf(String::isNotBlank),
                            targetPlaylistId = key,
                            move = playlistTransferMove
                        )
                    }.onSuccess {
                        bannerMessage = "${if (playlistTransferMove) "Moved" else "Added"} '${activeLibraryTrack?.trackName.orEmpty()}' to '$name'"
                        bannerIsError = false
                        showMoveToPlaylist = false
                    }.onFailure { error ->
                        AppExceptionMonitor.record(error, "nowPlaying.playlist.createAndTransfer")
                        bannerMessage = "Could not create the destination playlist."
                        bannerIsError = true
                    }
                }
            }
        )
    }
    if (showAddToCustomPlaylist) {
        MoveToPlaylistSheet(
            playlists = importedPlaylists.filter { it.sourcePlatform == "MUSIFLY_CUSTOM" },
            sourcePlaylistId = null,
            onDismiss = { showAddToCustomPlaylist = false },
            onSelectDestination = { destination ->
                scope.launch {
                    val track = playingTrackForCustomPlaylist()
                    runCatching {
                        playlistEditDao.upsertLibraryTrack(track)
                        playlistEditDao.copyTrackToPlaylist(track, destination.key)
                    }.onSuccess { added ->
                        bannerMessage = if (added) "Added '${track.trackName}' to '${destination.name}'" else "'${track.trackName}' is already in '${destination.name}'"
                        bannerIsError = false
                    }.onFailure { error ->
                        AppExceptionMonitor.record(error, "nowPlaying.addCustomPlaylist")
                        bannerMessage = "Could not add the track to that playlist."
                        bannerIsError = true
                    }
                    showAddToCustomPlaylist = false
                }
            },
            onCreatePlaylist = { name, description, _ ->
                scope.launch {
                    val track = playingTrackForCustomPlaylist()
                    runCatching {
                        val key = "musifly-${UUID.randomUUID()}"
                        playlistEditDao.upsert(ImportedPlaylistMetaEntity(key, name, description, sourcePlatform = "MUSIFLY_CUSTOM"))
                        playlistEditDao.upsertLibraryTrack(track)
                        playlistEditDao.copyTrackToPlaylist(track, key)
                    }.onSuccess {
                        bannerMessage = "Created '$name' and added '${track.trackName}'"
                        bannerIsError = false
                    }.onFailure { error ->
                        AppExceptionMonitor.record(error, "nowPlaying.createCustomPlaylist")
                        bannerMessage = "Could not create the playlist."
                        bannerIsError = true
                    }
                    showAddToCustomPlaylist = false
                }
            },
            customOnly = true
        )
    }
}

@Composable
private fun PlayerTopBar(onBack: () -> Unit, onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        SkyCircleIconButton(
            kind = SkyGlyphKind.BACK,
            onClick = onBack,
            size = 40.dp,
            container = PureWhite.copy(alpha = 0.85f),
            elevation = 0.dp
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "NOW PLAYING",
                color = PolishedPlatinum,
                fontFamily = OrbitronFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                modifier = Modifier.polishedSilverText()
            )
            Text("Musifly", color = CoolSlate, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        }
        SkyCircleIconButton(
            kind = SkyGlyphKind.LAB,
            onClick = onOpenSettings,
            size = 40.dp,
            container = PureWhite.copy(alpha = 0.85f),
            elevation = 0.dp
        )
    }
}

@Composable
private fun TrackDetailsDialog(item: MediaItem?, details: TrackDetails, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CloudSurface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column {
                Text(
                    item?.mediaMetadata?.title?.toString().orEmpty().ifBlank { "Track details" },
                    color = PolishedPlatinum,
                    fontFamily = OrbitronFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    letterSpacing = 0.8.sp
                )
                Text(
                    item?.mediaMetadata?.artist?.toString().orEmpty().ifBlank { "Musifly" },
                    fontSize = 13.sp,
                    color = BrushedSilver
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("CREDITS", color = SkyBlueDeep, fontFamily = OrbitronFamily, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CloudSurface)
                        .border(1.dp, BorderHairline, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailLine("Writers", details.writers)
                    DetailLine("Producers", details.producers)
                    DetailLine("Label", details.label)
                }
                Spacer(Modifier.height(2.dp))
                Text("SONGDNA", color = SkyBlueDeep, fontFamily = OrbitronFamily, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CloudSurface)
                        .border(1.dp, BorderHairline, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailLine("Tempo", details.bpm?.let { "${it.toInt()} BPM" })
                    DetailLine("Key", details.musicalKey)
                    DetailLine("Energy", details.energy?.let { "${(it * 100).toInt()}%" })
                    DetailLine("Mood", details.mood)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = SkyBlueDeep, fontWeight = FontWeight.SemiBold) } }
    )
}

@Composable
private fun DetailLine(label: String, value: String?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = CoolSlate, fontSize = 13.sp)
        Text(
            value?.takeIf { it.isNotBlank() } ?: "Not provided",
            color = if (value.isNullOrBlank()) SlateMuted else SlateNavy,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End
        )
    }
}

private fun Player.queueSnapshot(): List<MediaItem> = runCatching {
    // Read the count once; if the timeline shrinks mid-iteration, keep the items that still exist.
    val count = mediaItemCount
    (0 until count).mapNotNull { index ->
        if (index < mediaItemCount) getMediaItemAt(index) else null
    }
}.getOrDefault(emptyList())

private fun timeLabel(milliseconds: Long): String {
    val seconds = milliseconds / 1_000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
