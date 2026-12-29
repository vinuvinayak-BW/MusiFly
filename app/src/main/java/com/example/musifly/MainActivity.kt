package com.example.musifly

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.app.SearchManager
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.offline.OfflineBackupCard
import com.example.musifly.offline.OfflineBackupScreen
import com.example.musifly.offline.OfflineModePill
import com.example.musifly.offline.rememberIsOnline
import com.example.musifly.offline.rememberOfflineSnapshot
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.musifly.data.CollaboratorRole
import com.example.musifly.data.LibraryTrackDao
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.ImportedPlaylistMetaEntity
import com.example.musifly.importing.ImportPlatform
import com.example.musifly.importing.ImportedPlaylist
import com.example.musifly.importing.ImportedPlaylistRepository
import com.example.musifly.importing.ImportedPlaylistSummary
import com.example.musifly.importing.importedPlaylistKey
import com.example.musifly.playback.PlaybackPreferences
import com.example.musifly.playback.PlaybackPreferencesRepository
import com.example.musifly.playback.PlaybackDiagnostics
import com.example.musifly.playback.QueueManager
import com.example.musifly.playback.QueueNoticeOverlay
import com.example.musifly.playback.QueueActionMenu
import com.example.musifly.playback.MediaSessionCommands
import com.example.musifly.playback.StreamUrlCache
import com.example.musifly.playback.StreamQuality
import com.example.musifly.profile.ListenerProfile
import com.example.musifly.profile.ListenerProfileRepository
import com.example.musifly.social.UserProfileRepository
import com.example.musifly.spotify.SpotifyUiState
import com.example.musifly.spotify.SpotifyViewModel
import com.example.musifly.streaming.StreamResolverRepository
import com.example.musifly.streaming.ResolvedAudioTrack
import com.example.musifly.ui.theme.BorderHairline
import com.example.musifly.ui.theme.BrushedSilver
import com.example.musifly.ui.theme.ChromeSilver
import com.example.musifly.ui.theme.DimSlate
import com.example.musifly.ui.theme.GlassOutline
import com.example.musifly.ui.theme.GlassSurfaceHigh
import com.example.musifly.ui.theme.MetallicGray
import com.example.musifly.ui.theme.ObsidianBlack
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PlatinumWhite
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.polishedSilverText
import com.example.musifly.ui.theme.CloudSurface
import com.example.musifly.ui.theme.CoolSlate
import com.example.musifly.ui.theme.ErrorRedDeep
import com.example.musifly.ui.theme.MusiflyTheme
import com.example.musifly.ui.theme.PureWhite
import com.example.musifly.ui.theme.SkyBlue
import com.example.musifly.ui.theme.SkyBlueDeep
import com.example.musifly.ui.theme.SkyTint
import com.example.musifly.ui.theme.SlateMuted
import com.example.musifly.ui.theme.SlateNavy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.UUID
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.channels.Channel
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var spotifyViewModel: SpotifyViewModel
    private val pendingInvite = mutableStateOf<PendingPlaylistInvite?>(null)
    private val pendingJamCode = mutableStateOf<String?>(null)
    private val companionMode = mutableStateOf<String?>(null)
    private val pendingScreen = mutableStateOf<String?>(null)
    private val pendingSearchQuery = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        spotifyViewModel = ViewModelProvider(
            this,
            SpotifyViewModel.Factory(applicationContext)
        )[SpotifyViewModel::class.java]
        if (savedInstanceState == null) handleDeepLink(intent)
        setContent {
            MusiflyTheme {
                val state by spotifyViewModel.uiState.collectAsStateWithLifecycle()
                var screen by rememberSaveable { mutableStateOf(SCREEN_HOME) }
                var splashVisible by rememberSaveable { mutableStateOf(true) }

                LaunchedEffect(Unit) {
                    delay(900)
                    splashVisible = false
                }

                LaunchedEffect(pendingScreen.value) {
                    pendingScreen.value?.let { target ->
                        screen = target
                        pendingScreen.value = null
                    }
                }

                Box(Modifier.fillMaxSize()) {
                    when (screen) {
                        SCREEN_PLAYER -> PlaybackScreen(
                            onOpenSpotify = { screen = SCREEN_HOME },
                            onBack = { screen = SCREEN_HOME }
                        )
                        SCREEN_TOOLS -> LibraryToolsScreen(onBack = { screen = SCREEN_HOME })
                        SCREEN_SOCIAL -> SocialHubScreen(
                            onBack = { screen = SCREEN_HOME },
                            onOpenPrivacy = { screen = SCREEN_PRIVACY },
                            pendingInvite = pendingInvite.value,
                            onInviteConsumed = { pendingInvite.value = null },
                            pendingJamCode = pendingJamCode.value,
                            onJamCodeConsumed = { pendingJamCode.value = null }
                        )
                        SCREEN_PRIVACY -> PrivacyScreen(onBack = { screen = SCREEN_SOCIAL })
                        SCREEN_DEVICES -> DevicesScreen(
                            onBack = { screen = SCREEN_HOME },
                            initialMode = companionMode.value
                        )
                        else -> MainShell(
                            state = state,
                            onOpenPlayer = { screen = SCREEN_PLAYER },
                            onOpenLibraryTools = { screen = SCREEN_TOOLS },
                            onOpenSocial = { screen = SCREEN_SOCIAL },
                            onOpenPrivacy = { screen = SCREEN_PRIVACY },
                            onOpenDevices = {
                                companionMode.value = null
                                screen = SCREEN_DEVICES
                            },
                            pendingSearchQuery = pendingSearchQuery.value,
                            onSearchQueryConsumed = { pendingSearchQuery.value = null }
                        )
                    }
                    AnimatedVisibility(
                        visible = splashVisible,
                        enter = fadeIn(animationSpec = tween(220)),
                        exit = fadeOut(animationSpec = tween(320))
                    ) {
                        BrandSplash()
                    }
                    QueueNoticeOverlay()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    /**
     * Handles deep links:
     *  - musifly://spotify-callback?...                         (Spotify PKCE sign-in)
     *  - musifly://playlist-invite/{playlistId}?role=EDITOR     (collaborative playlist invite)
     *  - musifly://jam/{joinCode}                               (join a jam session)
     *  - musifly://companion/{watch|car|speaker}                (device companion mode)
     */
    private fun handleDeepLink(intent: Intent?) {
        if (intent?.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            pendingSearchQuery.value = intent.getStringExtra(SearchManager.QUERY)
        }
        val data = intent?.data ?: return
        if (data.scheme != "musifly") return
        when (data.host) {
            "spotify-callback" -> {
                spotifyViewModel.handleAuthorizationRedirect(data)
                setIntent(Intent(this, MainActivity::class.java))
            }
            "playlist-invite" -> {
                val playlistId = data.pathSegments?.firstOrNull { it.isNotBlank() }
                    ?: data.getQueryParameter("playlistId")
                    ?: return
                val parsedRole = CollaboratorRole.from(data.getQueryParameter("role"))
                pendingInvite.value = PendingPlaylistInvite(
                    playlistId = playlistId,
                    role = if (parsedRole == CollaboratorRole.OWNER) CollaboratorRole.EDITOR else parsedRole
                )
                pendingScreen.value = SCREEN_SOCIAL
                setIntent(Intent(this, MainActivity::class.java))
            }
            "jam" -> {
                val code = data.pathSegments?.firstOrNull { it.isNotBlank() }
                    ?: data.getQueryParameter("code")
                    ?: return
                pendingJamCode.value = code
                pendingScreen.value = SCREEN_SOCIAL
                setIntent(Intent(this, MainActivity::class.java))
            }
            "companion" -> {
                val mode = data.pathSegments?.firstOrNull { it.isNotBlank() }
                    ?: data.getQueryParameter("mode")
                    ?: "watch"
                companionMode.value = mode
                pendingScreen.value = SCREEN_DEVICES
                setIntent(Intent(this, MainActivity::class.java))
            }
        }
    }

    companion object {
        const val SCREEN_HOME = "home"
        const val SCREEN_PLAYER = "player"
        const val SCREEN_TOOLS = "tools"
        const val SCREEN_SOCIAL = "social"
        const val SCREEN_PRIVACY = "privacy"
        const val SCREEN_DEVICES = "devices"
    }
}

private data class PlaylistImportNotice(
    val id: Long,
    val playlistName: String,
    val trackCount: Int,
    val playNow: () -> Unit
)

private enum class ShellTab(val label: String, val glyph: SkyGlyphKind) {
    HOME("Home", SkyGlyphKind.HOME),
    SEARCH("Search", SkyGlyphKind.SEARCH),
    LIBRARY("Library", SkyGlyphKind.LIBRARY),
    AUDIO_LAB("Audio Lab", SkyGlyphKind.LAB)
}

/**
 * Main four-tab shell with a floating mini-player and white bottom navigation bar.
 * The full-screen player, tools, social hub, privacy and devices screens stay as
 * separate routes managed by [MainActivity].
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun MainShell(
    state: SpotifyUiState,
    onOpenPlayer: () -> Unit,
    onOpenLibraryTools: () -> Unit,
    onOpenSocial: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDevices: () -> Unit,
    pendingSearchQuery: String? = null,
    onSearchQueryConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var activeImportPlatform by rememberSaveable { mutableStateOf<String?>(null) }
    val importSnackbarHostState = remember { SnackbarHostState() }
    val importNoticeQueue = remember { Channel<PlaylistImportNotice>(Channel.UNLIMITED) }
    var activeImportNotice by remember { mutableStateOf<PlaylistImportNotice?>(null) }

    LaunchedEffect(importNoticeQueue, importSnackbarHostState) {
        for (notice in importNoticeQueue) {
            activeImportNotice = notice
            val result = importSnackbarHostState.showSnackbar(
                message = notice.id.toString(),
                actionLabel = "Play Now",
                withDismissAction = true,
                duration = SnackbarDuration.Indefinite
            )
            if (result == SnackbarResult.ActionPerformed) notice.playNow()
            activeImportNotice = null
        }
    }

    LaunchedEffect(importSnackbarHostState.currentSnackbarData) {
        val current = importSnackbarHostState.currentSnackbarData ?: return@LaunchedEffect
        delay(5_000L)
        current.dismiss()
    }

    // Assistant / media-search intents land on the Search tab with the spoken query.
    LaunchedEffect(pendingSearchQuery) {
        if (!pendingSearchQuery.isNullOrBlank()) selectedTab = 1
    }

    // Shared playback controller for the floating mini-player and in-shell playback actions.
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var resolvingStream by remember { mutableStateOf(false) }
    var trackTitle by remember { mutableStateOf("") }
    var trackArtist by remember { mutableStateOf("") }
    var currentTrackId by remember { mutableStateOf<String?>(null) }
    var trackArtworkUrl by remember { mutableStateOf<String?>(null) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }

    val preferencesRepository = remember(context) { PlaybackPreferencesRepository(context) }
    var preferences by remember { mutableStateOf(PlaybackPreferences()) }
    val playbackError by PlaybackDiagnostics.error.collectAsStateWithLifecycle()
    val pendingTrack by PlaybackDiagnostics.pendingTrack.collectAsStateWithLifecycle()
    val serviceBuffering by PlaybackDiagnostics.isBuffering.collectAsStateWithLifecycle()
    val isMiniPlayerDismissed by PlaybackDiagnostics.isMiniPlayerDismissed.collectAsStateWithLifecycle()

    LaunchedEffect(preferencesRepository) {
        try {
            preferencesRepository.preferences.collect { preferences = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "MainShell.preferences.collect")
        }
    }

    fun refresh(player: MediaController) {
        playing = player.playbackState == Player.STATE_READY && player.isPlaying
        buffering = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        val item = player.currentMediaItem
        PlaybackDiagnostics.confirmPendingTrack(item?.mediaId, playingInService = false)
        currentTrackId = item?.mediaId?.takeIf(String::isNotBlank)
        trackTitle = item?.mediaMetadata?.title?.toString().orEmpty()
        trackArtist = item?.mediaMetadata?.artist?.toString().orEmpty()
        trackArtworkUrl = item?.mediaMetadata?.artworkUri?.toString()
        position = player.currentPosition.coerceAtLeast(0L)
        duration = player.duration.coerceAtLeast(0L)
    }

    fun controllerAction(source: String, block: (MediaController) -> Unit) {
        val player = controller ?: return
        runCatching { block(player) }.onFailure { error ->
            AppExceptionMonitor.record(error, source)
        }
    }

    val importPlayScope = rememberCoroutineScope()
    val importPlaylistDao = remember(context) { MusiflyDatabase.get(context).playlistEditDao() }
    fun playImportedFromPlatform(key: String, name: String) {
        if (key.isBlank() || name.isBlank()) return
        importPlayScope.launch {
            val queue = runCatching { importPlaylistDao.getTracks(key) }.getOrElse { error ->
                AppExceptionMonitor.record(error, "home.platformImport.play")
                emptyList()
            }
            if (queue.isNotEmpty()) {
                launchImportedQueuePlayback(controller, queue, 0, preferences.quality, key, name) { _, _ -> }
            }
        }
    }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, MusicPlaybackService::class.java))
        val controllerFuture = MediaController.Builder(context, token).buildAsync()
        controllerFuture.addListener({
            runCatching { controllerFuture.get() }
                .onSuccess { player ->
                    controller = player
                    refresh(player)
                }
                .onFailure { error ->
                    if (error !is CancellationException) {
                        AppExceptionMonitor.record(error, "MainShell MediaController connect")
                    }
                }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            MediaController.releaseFuture(controllerFuture)
            controller = null
        }
    }

    DisposableEffect(controller) {
        val player = controller ?: return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { refresh(player) }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { refresh(player) }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { refresh(player) }
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) { refresh(player) }
            override fun onPlaybackStateChanged(playbackState: Int) { refresh(player) }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(controller) {
        while (true) {
            controller?.let { player ->
                runCatching { refresh(player) }.onFailure { error ->
                    if (error !is CancellationException) {
                        AppExceptionMonitor.record(error, "MainShell player polling")
                    }
                }
            }
            delay(500)
        }
    }

    BackHandler(enabled = selectedTab != 0) { selectedTab = 0 }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentBottom = navBottom + 190.dp

    Box(Modifier.fillMaxSize().background(PureWhite)) {
        val importPlatform = activeImportPlatform?.let { name ->
            runCatching { ImportPlatform.valueOf(name) }.getOrNull()
        }
        if (importPlatform != null) {
            PlatformImportScreen(
                platform = importPlatform,
                bottomPadding = navBottom + 20.dp,
                onBack = { activeImportPlatform = null },
                onImportComplete = { playlist, count ->
                    importNoticeQueue.trySend(
                        PlaylistImportNotice(
                            id = System.nanoTime(),
                            playlistName = playlist.title,
                            trackCount = count,
                            playNow = {
                                playImportedFromPlatform(
                                    importedPlaylistKey(playlist),
                                    playlist.title
                                )
                            }
                        )
                    )
                }
            )
        } else {
        when (selectedTab) {
            0 -> HomeTab(
                onOpenLibraryTools = onOpenLibraryTools,
                onOpenSocial = onOpenSocial,
                onOpenPlatformImport = { activeImportPlatform = it.name },
                onOpenPrivacy = onOpenPrivacy,
                onOpenDevices = onOpenDevices,
                onSelectTab = { selectedTab = it },
                controller = controller,
                quality = preferences.quality,
                bottomPadding = contentBottom,
                onResolvingChange = {
                    resolvingStream = it
                    if (it) PlaybackDiagnostics.clear()
                },
                onImportComplete = { playlist, count, playNow ->
                    importNoticeQueue.trySend(
                        PlaylistImportNotice(
                            id = System.nanoTime(),
                            playlistName = playlist.title,
                            trackCount = count,
                            playNow = playNow
                        )
                    )
                }
            )
            1 -> SearchRoute(
                controller = controller,
                quality = preferences.quality,
                preferencesRepository = preferencesRepository,
                bottomPadding = contentBottom,
                externalQuery = pendingSearchQuery,
                onExternalQueryConsumed = onSearchQueryConsumed
            )
            2 -> LibraryTab(
                state = state,
                controller = controller,
                quality = preferences.quality,
                onResolvingChange = {
                    resolvingStream = it
                    if (it) PlaybackDiagnostics.clear()
                },
                onOpenLibraryTools = onOpenLibraryTools,
                onOpenDevices = onOpenDevices,
                onOpenPrivacy = onOpenPrivacy,
                onOpenSearch = { selectedTab = 1 },
                bottomPadding = contentBottom
            )
            else -> AudioLabScreen(
                modifier = Modifier.fillMaxSize(),
                bottomPadding = contentBottom
            )
        }

        // Soft white fade behind the floating chrome so scrolling content stays readable.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(250.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, PureWhite.copy(alpha = 0.92f), PureWhite)
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (playbackError != null) PlaybackFailureBanner()
            if ((pendingTrack != null || trackTitle.isNotBlank()) && !isMiniPlayerDismissed) {
                MiniPlayerBar(
                    trackId = pendingTrack?.trackId ?: currentTrackId,
                    title = pendingTrack?.trackName ?: trackTitle,
                    artist = pendingTrack?.artistNames ?: trackArtist,
                    artworkUrl = if (pendingTrack != null) pendingTrack?.artworkUrl?.takeIf(String::isNotBlank) else trackArtworkUrl,
                    playing = pendingTrack == null && playing,
                    buffering = pendingTrack != null || buffering || resolvingStream || serviceBuffering,
                    positionMs = if (pendingTrack != null) 0L else position,
                    durationMs = if (pendingTrack != null) 0L else duration,
                    connected = controller != null,
                    onOpen = onOpenPlayer,
                    onPlayPause = {
                        if (pendingTrack != null) QueueManager.cancelDirectPlayback()
                        else controllerAction("miniPlayer.playPause") { player ->
                            if (player.playWhenReady) player.pause() else {
                                PlaybackDiagnostics.setMiniPlayerDismissed(false)
                                player.play()
                            }
                        }
                    },
                    onNext = {
                        controllerAction("miniPlayer.next") { player ->
                            QueueManager.skipToNext(player)
                        }
                    },
                    onPrevious = {
                        controllerAction("miniPlayer.previous") { player ->
                            QueueManager.skipToPrevious(player)
                        }
                    },
                    onDismissMiniPlayer = {
                        QueueManager.cancelDirectPlayback()
                        controllerAction("miniPlayer.dismiss") { player ->
                            PlaybackDiagnostics.setMiniPlayerDismissed(true)
                            runCatching {
                                player.playWhenReady = false
                                player.pause()
                                player.stop()
                                player.clearMediaItems()
                            }.onFailure { error ->
                                AppExceptionMonitor.record(error, "miniPlayer.dismiss.controller")
                            }
                            player.sendCustomCommand(
                                SessionCommand(MediaSessionCommands.ACTION_STOP_AND_DISMISS, Bundle.EMPTY),
                                Bundle.EMPTY
                            )
                        }
                    }
                )
            }
            BottomNavBar(selectedTab = selectedTab, onSelect = { selectedTab = it })
        }
        }

        SnackbarHost(
            hostState = importSnackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    start = 14.dp,
                    end = 14.dp,
                    bottom = if (importPlatform != null) navBottom + 18.dp else 170.dp
                ),
            snackbar = { data ->
                activeImportNotice?.let { notice -> PlaylistImportedSnackbar(data, notice) }
            }
        )
    }
}

@Composable
private fun PlaylistImportedSnackbar(data: SnackbarData, notice: PlaylistImportNotice) {
    val shape = RoundedCornerShape(22.dp)
    AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { it },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xF02A3038), Color(0xF0181C21), Color(0xF02A3038))
                    )
                )
                .border(1.dp, ChromeSilver.copy(alpha = 0.72f), shape)
                .padding(start = 13.dp, top = 13.dp, bottom = 13.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .background(
                        Brush.radialGradient(listOf(ChromeSilver.copy(alpha = 0.38f), Color.Transparent)),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Playlist imported",
                    tint = ChromeSilver,
                    modifier = Modifier.size(29.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Playlist Imported!",
                    color = PlatinumWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Added '${notice.playlistName}' (${notice.trackCount} ${if (notice.trackCount == 1) "track" else "tracks"}) to Your Library",
                    color = ChromeSilver,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = data::performAction,
                shape = RoundedCornerShape(14.dp),
                color = ChromeSilver,
                contentColor = ObsidianBlack
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Play Now", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            IconButton(onClick = data::dismiss, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss playlist confirmation",
                    tint = MetallicGray,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun BottomNavBar(selectedTab: Int, onSelect: (Int) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().silverGlassCard(RoundedCornerShape(26.dp)),
        shape = RoundedCornerShape(26.dp),
        color = Color.Transparent,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ShellTab.entries.forEachIndexed { index, tab ->
                val selected = index == selectedTab
                val container by animateColorAsState(
                    targetValue = if (selected) SkyTint else Color.Transparent,
                    label = "shellNavContainer"
                )
                val content by animateColorAsState(
                    targetValue = if (selected) ChromeSilver else MetallicGray,
                    label = "shellNavContent"
                )
                Surface(
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f).height(54.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = container,
                    contentColor = content
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        SkyGlyph(tab.glyph, content, size = 21.dp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            color = content,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaybackFailureBanner() {
    val message by PlaybackDiagnostics.error.collectAsStateWithLifecycle()
    Row(
        modifier = Modifier.fillMaxWidth()
            .obsidianOverlay(RoundedCornerShape(15.dp))
            .clickable { QueueManager.retryLastPlayback() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = message ?: PlaybackDiagnostics.PLAYBACK_FAILURE_MESSAGE,
            color = ChromeSilver,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 5
        )
    }
}

@Composable
private fun MiniPlayerBar(
    trackId: String?,
    title: String,
    artist: String,
    artworkUrl: String?,
    playing: Boolean,
    buffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    connected: Boolean,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onDismissMiniPlayer: () -> Unit
) {
    val offsetY = remember(trackId) { Animatable(0f) }
    val dragScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 45.dp.toPx() }
    val displayTitle = title.ifBlank { "Nothing playing" }
    val displayArtist = artist.ifBlank {
        if (connected) "Tap to open the full player" else "Connecting to playback…"
    }
    val fraction = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Surface(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(trackId) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        if (dragAmount > 0f) {
                            dragScope.launch {
                                offsetY.snapTo((offsetY.value + dragAmount).coerceAtLeast(0f))
                            }
                        }
                    },
                    onDragEnd = {
                        dragScope.launch {
                            if (offsetY.value > dismissThresholdPx) {
                                offsetY.animateTo(250f, animationSpec = tween(180))
                                onDismissMiniPlayer()
                            } else {
                                offsetY.animateTo(
                                    0f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        dragScope.launch {
                            offsetY.animateTo(
                                0f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
                            )
                        }
                    }
                )
            }
            .graphicsLayer {
                translationY = offsetY.value
            }
            .obsidianOverlay(RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        color = ObsidianOverlay,
        shadowElevation = 0.dp
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpinningVinylDisc(
                    artworkUrl = artworkUrl,
                    title = displayTitle,
                    isPlaying = playing,
                    discSize = 46.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = displayTitle,
                        color = SlateNavy,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = displayArtist,
                        color = CoolSlate,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(6.dp))
                MiniPlayerButton(
                    kind = SkyGlyphKind.PREV,
                    primary = false,
                    enabled = connected,
                    onClick = onPrevious
                )
                Spacer(Modifier.width(6.dp))
                MiniPlayerButton(
                    kind = if (playing) SkyGlyphKind.PAUSE else SkyGlyphKind.PLAY,
                    primary = true,
                    enabled = connected,
                    loading = buffering,
                    onClick = onPlayPause
                )
                Spacer(Modifier.width(6.dp))
                MiniPlayerButton(
                    kind = SkyGlyphKind.NEXT,
                    primary = false,
                    enabled = connected,
                    onClick = onNext
                )
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = SkyBlue,
                trackColor = SkyTint,
                gapSize = 0.dp,
                drawStopIndicator = {}
            )
        }
    }
}

@Composable
private fun MiniPlayerButton(
    kind: SkyGlyphKind,
    primary: Boolean,
    enabled: Boolean,
    loading: Boolean = false,
    onClick: () -> Unit
) {
    val container = when {
        !enabled -> GlassSurfaceHigh
        primary -> ChromeSilver
        else -> GlassSurfaceHigh
    }
    val glyphTint = when {
        !enabled -> DimSlate
        primary -> ObsidianBlack
        else -> PlatinumWhite
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(if (primary) 40.dp else 34.dp),
        shape = CircleShape,
        color = container,
        contentColor = glyphTint,
        border = if (primary) null else BorderStroke(1.dp, BorderHairline)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (loading) CircularProgressIndicator(
                modifier = Modifier.size(if (primary) 18.dp else 14.dp),
                strokeWidth = 2.dp,
                color = glyphTint
            ) else SkyGlyph(kind = kind, tint = glyphTint, size = if (primary) 18.dp else 15.dp)
        }
    }
}

@Composable
private fun HomeTab(
    onOpenLibraryTools: () -> Unit,
    onOpenSocial: () -> Unit,
    onOpenPlatformImport: (ImportPlatform) -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDevices: () -> Unit,
    onSelectTab: (Int) -> Unit,
    controller: MediaController?,
    quality: StreamQuality,
    bottomPadding: Dp,
    onResolvingChange: (Boolean) -> Unit,
    onImportComplete: (ImportedPlaylist, Int, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val homeOnline = rememberIsOnline()
    val profile by remember(context) {
        UserProfileRepository.get(context).profile
    }.collectAsState()
    val listenerRepository = remember(context) { ListenerProfileRepository(context) }
    val listenerProfile by listenerRepository.profile.collectAsState(initial = ListenerProfile())
    val avatarFile = listenerProfile.avatarPath
        ?.let(::File)
        ?.takeIf { it.exists() }
    var profileSheetOpen by remember { mutableStateOf(false) }
    var createPlaylistOpen by remember { mutableStateOf(false) }

    val libraryTrackDao = remember(context) { MusiflyDatabase.get(context).libraryTrackDao() }
    val libraryFlow = remember(libraryTrackDao) {
        libraryTrackDao.observeAll()
            .catch { error ->
                AppExceptionMonitor.record(error, "home.library.observe")
                emit(emptyList<LibraryTrackEntity>())
            }
    }
    val importedTracks by libraryFlow.collectAsState(initial = emptyList())
    val playlistEditDao = remember(libraryTrackDao) { MusiflyDatabase.get(context).playlistEditDao() }
    val playlistCounts by remember(playlistEditDao) { playlistEditDao.observePlaylistCounts() }
        .collectAsState(initial = emptyList())
    val importedPlaylists = remember(playlistCounts) {
        ImportedPlaylistRepository.summariesFromMemberships(playlistCounts)
            .sortedByDescending { it.createdAtEpochMs }
    }
    var playMessage by remember { mutableStateOf("") }
    var playMessageIsError by remember { mutableStateOf(false) }

    fun playPlaylistByKey(key: String, name: String) {
        scope.launch {
            val queue = playlistEditDao.getTracks(key)
            if (queue.isEmpty()) {
                playMessage = "This playlist has no tracks yet."
                playMessageIsError = true
                return@launch
            }
            launchImportedQueuePlayback(
                controller, queue, 0, quality, key, name
            ) { message, isError ->
                playMessage = message
                playMessageIsError = isError
            }
        }
    }

    fun playImportedPlaylist(playlist: ImportedPlaylist) =
        playPlaylistByKey(importedPlaylistKey(playlist), playlist.title)

    fun playImportedSummary(playlist: ImportedPlaylistSummary) =
        playPlaylistByKey(playlist.key, playlist.name)

    // Home playlist detail flow: tapping a poster opens the full track list; only the
    // corner play badge starts instant playback from track 1.
    var selectedPlaylistKey by rememberSaveable { mutableStateOf<String?>(null) }
    var editingHomePlaylist by remember { mutableStateOf(false) }
    var savingHomeEdits by remember { mutableStateOf(false) }
    var homeSearchQuery by remember { mutableStateOf("") }
    var homeBanner by remember { mutableStateOf("") }
    var homeBannerIsError by remember { mutableStateOf(false) }
    var homeTransferTracks by remember { mutableStateOf<List<LibraryTrackEntity>>(emptyList()) }
    var homeTransferSourceKey by remember { mutableStateOf<String?>(null) }
    var homeTransferMove by remember { mutableStateOf(false) }
    var showHomeDestinationPicker by remember { mutableStateOf(false) }

    val selectedHomePlaylist = importedPlaylists.firstOrNull { it.key == selectedPlaylistKey }
    val selectedHomeTracks by remember(playlistEditDao, selectedPlaylistKey) {
        selectedPlaylistKey?.let(playlistEditDao::observeTracks)
            ?: kotlinx.coroutines.flow.flowOf(emptyList<LibraryTrackEntity>())
    }.collectAsState(initial = emptyList())

    if (selectedHomePlaylist != null) {
        val summary = selectedHomePlaylist
        BackHandler(enabled = editingHomePlaylist && !showHomeDestinationPicker) {
            editingHomePlaylist = false
        }
        if (editingHomePlaylist) {
            PlaylistEditMode(
                playlistKey = summary.key,
                initialName = summary.name,
                initialDescription = summary.description,
                initialTracks = selectedHomeTracks.map {
                    EditablePlaylistTrack(it.trackId, it.trackName, it.artistNames)
                },
                modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp),
                saveLabel = "Save",
                saving = savingHomeEdits,
                onTransferSelected = { ids, move ->
                    val picked = selectedHomeTracks.filter { it.trackId in ids }
                    if (picked.isNotEmpty()) {
                        homeTransferTracks = picked
                        homeTransferSourceKey = summary.key
                        homeTransferMove = move
                        editingHomePlaylist = false
                        showHomeDestinationPicker = true
                    }
                },
                onCancel = { editingHomePlaylist = false },
                onSave = { name, description, ordered, removed ->
                    scope.launch {
                        savingHomeEdits = true
                        runCatching {
                            ImportedPlaylistRepository.saveEdits(
                                MusiflyDatabase.get(context),
                                summary.key,
                                name,
                                description,
                                ordered.map { it.id },
                                removed
                            )
                        }.onSuccess {
                            editingHomePlaylist = false
                            homeBanner = "Saved '${name.trim()}'"
                            homeBannerIsError = false
                        }.onFailure { error ->
                            AppExceptionMonitor.record(error, "home.importedPlaylist.saveEdits")
                            homeBanner = "Could not save playlist changes."
                            homeBannerIsError = true
                            editingHomePlaylist = false
                        }
                        savingHomeEdits = false
                    }
                }
            )
        } else {
            HomePlaylistDetail(
                playlist = summary,
                tracks = selectedHomeTracks,
                searchQuery = homeSearchQuery,
                onSearchQueryChange = { homeSearchQuery = it },
                banner = homeBanner,
                bannerIsError = homeBannerIsError,
                bottomPadding = bottomPadding,
                onBack = {
                    selectedPlaylistKey = null
                    editingHomePlaylist = false
                    homeSearchQuery = ""
                    homeBanner = ""
                    homeBannerIsError = false
                },
                onEdit = {
                    homeBanner = ""
                    homeBannerIsError = false
                    editingHomePlaylist = true
                },
                onPlayTrack = { fullIndex ->
                    launchImportedQueuePlayback(
                        controller, selectedHomeTracks, fullIndex, quality, summary.key, summary.name
                    ) { message, isError ->
                        homeBanner = message
                        homeBannerIsError = isError
                    }
                },
                onPlayAll = {
                    launchImportedQueuePlayback(
                        controller, selectedHomeTracks, 0, quality, summary.key, summary.name
                    ) { message, isError ->
                        homeBanner = message
                        homeBannerIsError = isError
                    }
                },
                onShuffle = {
                    if (selectedHomeTracks.isNotEmpty()) {
                        launchImportedQueuePlayback(
                            controller, selectedHomeTracks.shuffled(), 0, quality, summary.key, summary.name
                        ) { message, isError ->
                            homeBanner = message
                            homeBannerIsError = isError
                        }
                    }
                }
            )
        }
        if (showHomeDestinationPicker) {
            MoveToPlaylistSheet(
                playlists = importedPlaylists,
                sourcePlaylistId = homeTransferSourceKey,
                onDismiss = {
                    showHomeDestinationPicker = false
                    homeTransferTracks = emptyList()
                },
                onSelectDestination = { destination ->
                    val payload = homeTransferTracks
                    val sourceId = homeTransferSourceKey
                    val move = homeTransferMove
                    showHomeDestinationPicker = false
                    homeTransferTracks = emptyList()
                    if (payload.isNotEmpty()) {
                        scope.launch {
                            runCatching {
                                playlistEditDao.transferTracksToPlaylist(
                                    payload, sourceId, destination.key, move
                                )
                            }.onSuccess {
                                val verb = if (move) "Moved" else "Added"
                                homeBanner = if (payload.size == 1) {
                                    "$verb '${payload.first().trackName}' to '${destination.name}'"
                                } else {
                                    "$verb ${payload.size} tracks to '${destination.name}'"
                                }
                                homeBannerIsError = false
                            }.onFailure { error ->
                                AppExceptionMonitor.record(error, "home.playlist.transfer")
                                homeBanner = "Could not transfer the selected tracks."
                                homeBannerIsError = true
                            }
                        }
                    }
                },
                onCreatePlaylist = { name, description, platform ->
                    val payload = homeTransferTracks
                    val sourceId = homeTransferSourceKey
                    val move = homeTransferMove
                    val key = "custom-${UUID.randomUUID()}"
                    showHomeDestinationPicker = false
                    homeTransferTracks = emptyList()
                    if (payload.isNotEmpty()) {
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
                                playlistEditDao.transferTracksToPlaylist(payload, sourceId, key, move)
                            }.onSuccess {
                                homeBanner = if (move) {
                                    "Moved '${payload.firstOrNull()?.trackName.orEmpty()}' to '$name'"
                                } else {
                                    "Added ${payload.size} track${if (payload.size == 1) "" else "s"} to '$name'"
                                }
                                homeBannerIsError = false
                            }.onFailure { error ->
                                AppExceptionMonitor.record(error, "home.playlist.createAndTransfer")
                                homeBanner = "Could not create the destination playlist."
                                homeBannerIsError = true
                            }
                        }
                    }
                }
            )
        }
        return
    }
    if (selectedPlaylistKey != null) {
        LaunchedEffect(selectedPlaylistKey) { selectedPlaylistKey = null }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(top = 12.dp, bottom = maxOf(bottomPadding, 160.dp)),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!homeOnline) item { OfflineModePill() }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileAvatar(
                    name = profile.displayName,
                    avatarFile = avatarFile,
                    onClick = { profileSheetOpen = true }
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "Your Library",
                    color = PolishedPlatinum,
                    fontFamily = OrbitronFamily,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.weight(1f).polishedSilverText()
                )
                Row(
                    modifier = Modifier.padding(end = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeaderIconButton(Icons.Default.Search, "Search") { onSelectTab(1) }
                    HeaderIconButton(Icons.Default.Add, "Create playlist") { createPlaylistOpen = true }
                }
            }
        }

        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val filters: List<Pair<String, () -> Unit>> = listOf(
                    "Playlists" to { onSelectTab(2) },
                    "Smart Rules" to onOpenLibraryTools,
                    "Audio & Car" to onOpenDevices,
                    "Privacy" to onOpenPrivacy
                )
                items(filters, key = { it.first }) { (label, action) ->
                    FilterChip(
                        selected = false,
                        onClick = action,
                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color(0x14E2E8F0),
                            labelColor = PlatinumWhite,
                            selectedContainerColor = SkyTint,
                            selectedLabelColor = ChromeSilver
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = false,
                            borderColor = GlassOutline,
                            selectedBorderColor = ChromeSilver
                        )
                    )
                }
            }
        }

        item {
            ImportPlaylistsCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                onSelectPlatform = onOpenPlatformImport,
                onImportComplete = { playlist, count ->
                    onImportComplete(playlist, count) { playImportedPlaylist(playlist) }
                }
            )
        }

        item(key = "your-playlists-header") {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp)) {
                Text(
                    "YOUR PLAYLISTS",
                    color = SkyBlueDeep,
                    fontFamily = OrbitronFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    if (importedPlaylists.isEmpty()) "All your imported and custom playlists live here"
                    else "${importedPlaylists.size} ${if (importedPlaylists.size == 1) "playlist" else "playlists"} across all your sources",
                    color = MetallicGray,
                    fontSize = 11.sp
                )
            }
        }

        if (importedPlaylists.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).background(SkyTint),
                        contentAlignment = Alignment.Center
                    ) {
                        SkyGlyph(SkyGlyphKind.LIBRARY, SkyBlueDeep, size = 26.dp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "No playlists yet",
                        color = PolishedPlatinum,
                        fontFamily = OrbitronFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Choose a platform above or import a backup file, and your playlists will appear here.",
                        color = CoolSlate,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(
                items = importedPlaylists.chunked(2),
                key = { row -> row.joinToString("|") { it.key } }
            ) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { playlist ->
                        ImportedPlaylistPosterCard(
                            playlist = playlist,
                            onClick = {
                                homeSearchQuery = ""
                                homeBanner = ""
                                homeBannerIsError = false
                                selectedPlaylistKey = playlist.key
                            },
                            onPlay = { playImportedSummary(playlist) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        if (playMessage.isNotBlank()) {
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    MusiflyBanner(playMessage, playMessageIsError)
                }
            }
        }
    }

    if (profileSheetOpen) {
        ProfileAccountSheet(
            displayName = profile.displayName,
            initialBio = listenerProfile.bio,
            initialBadge = listenerProfile.badge,
            avatarFile = avatarFile,
            hasProfile = listenerProfile.hasProfile,
            onDismiss = { profileSheetOpen = false },
            onOpenSocial = {
                profileSheetOpen = false
                onOpenSocial()
            }
        )
    }
    if (createPlaylistOpen) {
        CreateCustomPlaylistDialog(
            onDismiss = { createPlaylistOpen = false },
            onCreate = { name, description ->
                scope.launch {
                    runCatching {
                        playlistEditDao.upsert(
                            ImportedPlaylistMetaEntity(
                                playlistKey = "musifly-${UUID.randomUUID()}",
                                name = name,
                                description = description,
                                sourcePlatform = "MUSIFLY_CUSTOM",
                                createdAtEpochMs = System.currentTimeMillis()
                            )
                        )
                    }.onFailure { AppExceptionMonitor.record(it, "home.createCustomPlaylist") }
                }
                createPlaylistOpen = false
            }
        )
    }
}

@Composable
private fun ProfileAvatar(
    name: String,
    avatarFile: File?,
    onClick: () -> Unit
) {
    Box(Modifier.size(46.dp).clip(CircleShape).clickable(onClick = onClick)) {
        ProfilePhoto(
            name = name,
            avatarFile = avatarFile,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(13.dp)
                .clip(CircleShape)
                .background(SkyBlue)
                .border(2.dp, PureWhite, CircleShape)
        )
    }
}

@Composable
private fun HeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(CloudSurface)
            .border(1.dp, BorderHairline, CircleShape)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = SkyBlueDeep,
            modifier = Modifier.size(19.dp)
        )
    }
}

private fun launchImportedQueuePlayback(
    player: MediaController?,
    tracks: List<LibraryTrackEntity>,
    startIndex: Int,
    quality: StreamQuality,
    playlistId: String? = null,
    playlistName: String? = null,
    onStatus: (message: String, isError: Boolean) -> Unit
) {
    if (player == null) {
        onStatus("MediaController is null. Player is connecting.", true)
        return
    }
    if (tracks.isEmpty() || startIndex !in tracks.indices) {
        onStatus("This playlist has no playable tracks.", true)
        return
    }
    try {
        onStatus("", false)
        QueueManager.playLibraryDirect(player, tracks, startIndex, quality, playlistId, playlistName) {
            onStatus(it, true)
        }
    } catch (error: Exception) {
        AppExceptionMonitor.record(error, "playlist.play")
        PlaybackDiagnostics.setBuffering(false)
        PlaybackDiagnostics.publishPlaybackFailure()
        onStatus(PlaybackDiagnostics.PLAYBACK_FAILURE_MESSAGE, true)
    }
}
@Composable
private fun LibraryTab(
    state: SpotifyUiState,
    controller: MediaController?,
    quality: StreamQuality,
    onResolvingChange: (Boolean) -> Unit,
    onOpenLibraryTools: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenSearch: () -> Unit,
    bottomPadding: Dp
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val online = rememberIsOnline()
    val offlineSnapshot = rememberOfflineSnapshot()
    var offlineOpen by rememberSaveable { mutableStateOf(false) }
    val database = remember(context) { MusiflyDatabase.get(context) }
    val libraryTrackDao = remember(database) { database.libraryTrackDao() }
    val playlistEditDao = remember(database) { database.playlistEditDao() }
    val libraryFlow = remember(libraryTrackDao) {
        libraryTrackDao.observeAll()
            .catch { error ->
                AppExceptionMonitor.record(error, "library.observe")
                emit(emptyList<LibraryTrackEntity>())
            }
    }
    val tracks by libraryFlow.collectAsState(initial = emptyList())
    val playlistCounts by remember(playlistEditDao) { playlistEditDao.observePlaylistCounts() }
        .collectAsState(initial = null)
    val importedPlaylists = remember(playlistCounts) {
        ImportedPlaylistRepository.summariesFromMemberships(playlistCounts.orEmpty())
    }
    var selectedPlatform by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedImportedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var editingImportedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var savingPlaylistEdits by remember { mutableStateOf(false) }
    val selectedPlaylist = importedPlaylists.firstOrNull { it.key == selectedImportedKey }
    val selectedPlaylistTracks by remember(playlistEditDao, selectedImportedKey) {
        selectedImportedKey?.let(playlistEditDao::observeTracks)
            ?: kotlinx.coroutines.flow.flowOf(emptyList<LibraryTrackEntity>())
    }.collectAsState(initial = emptyList())
    var banner by remember { mutableStateOf("") }
    var bannerIsError by remember { mutableStateOf(false) }
    var showDestinationPicker by remember { mutableStateOf(false) }
    var transferTracks by remember { mutableStateOf<List<LibraryTrackEntity>>(emptyList()) }
    var transferSourceKey by remember { mutableStateOf<String?>(null) }
    var transferMove by remember { mutableStateOf(false) }
    var createPlaylistOpen by remember { mutableStateOf(false) }

    fun playImportedQueue(
        queue: List<LibraryTrackEntity>,
        startIndex: Int,
        playlist: ImportedPlaylistSummary? = null
    ) {
        if (queue.isEmpty()) return
        launchImportedQueuePlayback(
            controller, queue, startIndex, quality, playlist?.key, playlist?.name
        ) { message, isError ->
            banner = message
            bannerIsError = isError
        }
    }

    fun beginPlaylistTransfer(trackIds: List<String>, sourceKey: String, move: Boolean) {
        val selectedTracks = selectedPlaylistTracks.filter { it.trackId in trackIds }
        if (selectedTracks.isEmpty()) return
        transferTracks = selectedTracks
        transferSourceKey = sourceKey
        transferMove = move
        editingImportedKey = null
        showDestinationPicker = true
    }

    fun transferToPlaylist(targetId: String, targetName: String) {
        val sourceId = transferSourceKey
        val payload = transferTracks
        if (payload.isEmpty()) return
        scope.launch {
            runCatching {
                playlistEditDao.transferTracksToPlaylist(payload, sourceId, targetId, transferMove)
            }.onSuccess {
                val verb = if (transferMove) "Moved" else "Added"
                val name = payload.first().trackName
                banner = if (payload.size == 1) "$verb '$name' to '$targetName'"
                else "$verb ${payload.size} tracks to '$targetName'"
                bannerIsError = false
                showDestinationPicker = false
                transferTracks = emptyList()
                if (transferMove && selectedPlaylist?.key == sourceId) selectedImportedKey = sourceId
            }.onFailure { error ->
                AppExceptionMonitor.record(error, "library.playlist.transfer")
                banner = "Could not transfer the selected tracks."
                bannerIsError = true
            }
        }
    }

    if (offlineOpen) {
        OfflineBackupScreen(controller) { offlineOpen = false }
        return
    }
    val editingSummary = importedPlaylists.firstOrNull { it.key == editingImportedKey }
    if (editingImportedKey != null && editingSummary == null) {
        LaunchedEffect(editingImportedKey) { editingImportedKey = null }
        return
    }
    if (editingSummary != null) {
        PlaylistEditMode(
            playlistKey = editingSummary.key,
            initialName = editingSummary.name,
            initialDescription = editingSummary.description,
            initialTracks = selectedPlaylistTracks.map {
                EditablePlaylistTrack(it.trackId, it.trackName, it.artistNames)
            },
            modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp),
            saveLabel = "Save",
            saving = savingPlaylistEdits,
            onTransferSelected = { ids, move -> beginPlaylistTransfer(ids, editingSummary.key, move) },
            onCancel = { editingImportedKey = null },
            onSave = { name, description, ordered, removed ->
                scope.launch {
                    savingPlaylistEdits = true
                    runCatching {
                        ImportedPlaylistRepository.saveEdits(
                            database,
                            editingSummary.key,
                            name,
                            description,
                            ordered.map { it.id },
                            removed
                        )
                    }.onSuccess {
                        editingImportedKey = null
                        selectedImportedKey = editingSummary.key
                    }.onFailure { error ->
                        AppExceptionMonitor.record(error, "library.importedPlaylist.saveEdits")
                        banner = "Could not save playlist changes."
                        bannerIsError = true
                    }
                    savingPlaylistEdits = false
                }
            }
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!online) item { OfflineModePill() }
        if (selectedPlaylist == null && selectedPlatform == null) {
            item { OfflineBackupCard(offlineSnapshot) { offlineOpen = true } }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("LIBRARY", color = SkyBlueDeep, fontFamily = OrbitronFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Your library",
                        color = PolishedPlatinum,
                        fontFamily = OrbitronFamily,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.polishedSilverText()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Saved tracks, smart playlists and listening tools.", color = CoolSlate, fontSize = 13.sp, lineHeight = 18.sp)
                }
                HeaderIconButton(Icons.Default.Add, "Create playlist") { createPlaylistOpen = true }
            }
        }

        item {
            MusiflyCard(title = "Explore") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShortcutTile(
                        title = "Library tools",
                        description = "Smart playlists & rules",
                        glyph = SkyGlyphKind.LIBRARY,
                        onClick = onOpenLibraryTools,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShortcutTile(
                        title = "Devices",
                        description = "Watch, car & speakers",
                        glyph = SkyGlyphKind.DEVICES,
                        onClick = onOpenDevices,
                        modifier = Modifier.weight(1f)
                    )
                    ShortcutTile(
                        title = "Privacy",
                        description = "Listening visibility",
                        glyph = SkyGlyphKind.PRIVACY,
                        onClick = onOpenPrivacy,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (banner.isNotBlank()) {
            item { MusiflyBanner(banner, bannerIsError) }
        }

        when {
            playlistCounts == null -> {
                item { CircularProgressIndicator(Modifier.size(24.dp), color = SkyBlueDeep) }
            }
            selectedPlaylist != null -> {
                item(key = "playlist-detail-header-${selectedPlaylist.key}") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SkyOutlinedButton("‹ ${selectedPlaylist.platformLabel}", onClick = { selectedImportedKey = null })
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                selectedPlaylist.name,
                                color = PolishedPlatinum,
                                fontFamily = OrbitronFamily,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.polishedSilverText()
                            )
                            Text("${selectedPlaylist.platformLabel} · ${selectedPlaylistTracks.size} tracks", color = CoolSlate, fontSize = 11.sp)
                        }
                        IconButton(onClick = { editingImportedKey = selectedPlaylist.key }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit playlist", tint = CoolSlate)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(76.dp).clip(RoundedCornerShape(18.dp))) {
                            if (selectedPlaylist.coverUrl.isNotBlank()) {
                                AsyncImage(
                                    model = selectedPlaylist.coverUrl,
                                    contentDescription = "${selectedPlaylist.name} cover art",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                TrackArtwork(selectedPlaylist.name, selectedPlaylist.platformLabel, Modifier.fillMaxSize(), 18.dp, 0.dp, true)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(selectedPlaylist.description.ifBlank { "Imported from ${selectedPlaylist.platformLabel}" }, color = CoolSlate, fontSize = 12.sp, lineHeight = 17.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SkyButton(
                                    text = "Play All",
                                    onClick = { playImportedQueue(selectedPlaylistTracks, 0, selectedPlaylist) },
                                    modifier = Modifier.weight(1f),
                                    enabled = selectedPlaylistTracks.isNotEmpty()
                                )
                                SkyOutlinedButton(
                                    text = "Shuffle",
                                    onClick = { playImportedQueue(selectedPlaylistTracks.shuffled(), 0, selectedPlaylist) },
                                    modifier = Modifier.weight(1f),
                                    enabled = selectedPlaylistTracks.isNotEmpty()
                                )
                            }
                        }
                    }
                }
                itemsIndexed(selectedPlaylistTracks, key = { _, track -> "${selectedPlaylist.key}:${track.trackId}" }) { index, track ->
                    LibraryTrackRow(
                        track = track,
                        controller = controller,
                        onClick = { playImportedQueue(selectedPlaylistTracks, index, selectedPlaylist) },
                        onMove = { beginPlaylistTransfer(listOf(track.trackId), selectedPlaylist.key, move = true) },
                        onCopy = { beginPlaylistTransfer(listOf(track.trackId), selectedPlaylist.key, move = false) },
                        onRemove = {
                            scope.launch {
                                playlistEditDao.removeTrackFromPlaylist(track, selectedPlaylist.key)
                                banner = "Removed '${track.trackName}' from '${selectedPlaylist.name}'"
                                bannerIsError = false
                            }
                        }
                    )
                }
            }
            selectedPlatform != null -> {
                val platformPlaylists = importedPlaylists.filter { it.sourcePlatform == selectedPlatform }
                item(key = "platform-header-$selectedPlatform") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SkyOutlinedButton("‹ Platforms", onClick = { selectedPlatform = null })
                        Spacer(Modifier.width(10.dp))
                        Text(
                            platformPlaylists.firstOrNull()?.platformLabel ?: selectedPlatform.orEmpty(),
                            color = PolishedPlatinum,
                            fontFamily = OrbitronFamily,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.polishedSilverText()
                        )
                    }
                }
                items(platformPlaylists, key = { it.key }) { playlist ->
                    ImportedPlaylistCard(
                        playlist,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        onClick = { selectedImportedKey = playlist.key }
                    )
                }
            }
            importedPlaylists.isNotEmpty() -> {
                val folders = importedPlaylists.groupBy { it.sourcePlatform }
                item(key = "platform-folders-title") {
                    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text("PLAYLIST SOURCES", color = SkyBlueDeep, fontFamily = OrbitronFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                        Text("${importedPlaylists.size} imported playlists", color = SlateMuted, fontSize = 11.sp)
                    }
                }
                items(folders.entries.toList(), key = { "source-${it.key}" }) { (source, playlists) ->
                    SourceFolderCard(
                        sourcePlatform = source,
                        platformLabel = playlists.first().platformLabel,
                        playlistCount = playlists.size,
                        trackCount = playlists.sumOf { it.trackCount },
                        onClick = { selectedPlatform = source }
                    )
                }
            }
            playlistCounts != null && importedPlaylists.isEmpty() -> {
                item {
                    MusiflyCard(title = "Your library is empty") {
                        Text(
                            if (state.tracks.isNotEmpty()) "You have ${state.tracks.size} Spotify cache tracks. Import a playlist to create source folders here."
                            else "Import a playlist on Home to create your platform folders and playlist library.",
                            color = CoolSlate,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        Spacer(Modifier.height(12.dp))
                        SkyPill("Search a track", selected = true, onClick = onOpenSearch)
                    }
                }
            }
            else -> Unit
        }
    }

    if (showDestinationPicker) {
        MoveToPlaylistSheet(
            playlists = importedPlaylists,
            sourcePlaylistId = transferSourceKey,
            onDismiss = { showDestinationPicker = false },
            onSelectDestination = { destination ->
                transferToPlaylist(destination.key, destination.name)
            },
            onCreatePlaylist = { name, description, platform ->
                val key = "custom-${UUID.randomUUID()}"
                scope.launch {
                    runCatching {
                        val meta = ImportedPlaylistMetaEntity(
                            playlistKey = key,
                            name = name,
                            description = description,
                            sourcePlatform = platform,
                            createdAtEpochMs = System.currentTimeMillis()
                        )
                        playlistEditDao.upsert(meta)
                        playlistEditDao.transferTracksToPlaylist(transferTracks, transferSourceKey, key, transferMove)
                    }.onSuccess {
                        banner = if (transferMove) "Moved '${transferTracks.firstOrNull()?.trackName.orEmpty()}' to '$name'"
                        else "Added ${transferTracks.size} track${if (transferTracks.size == 1) "" else "s"} to '$name'"
                        bannerIsError = false
                        showDestinationPicker = false
                        transferTracks = emptyList()
                    }.onFailure { error ->
                        AppExceptionMonitor.record(error, "library.playlist.createAndTransfer")
                        banner = "Could not create the destination playlist."
                        bannerIsError = true
                    }
                }
            }
        )
    }
    if (createPlaylistOpen) {
        CreateCustomPlaylistDialog(
            onDismiss = { createPlaylistOpen = false },
            onCreate = { name, description ->
                scope.launch {
                    runCatching {
                        playlistEditDao.upsert(
                            ImportedPlaylistMetaEntity(
                                playlistKey = "musifly-${UUID.randomUUID()}",
                                name = name,
                                description = description,
                                sourcePlatform = "MUSIFLY_CUSTOM",
                                createdAtEpochMs = System.currentTimeMillis()
                            )
                        )
                    }.onSuccess {
                        selectedPlatform = "MUSIFLY_CUSTOM"
                    }.onFailure { error ->
                        AppExceptionMonitor.record(error, "library.createCustomPlaylist")
                    }
                }
                createPlaylistOpen = false
            }
        )
    }
}

private fun playlistPlatformName(sourcePlatform: String): String = when (sourcePlatform) {
    "SPOTIFY" -> "Spotify"
    "YOUTUBE_MUSIC" -> "YouTube Music"
    "APPLE_MUSIC" -> "Apple Music"
    "AMAZON_MUSIC" -> "Amazon Music"
    "LOCAL_CSV", "LOCAL_FILE" -> "CSV / Custom"
    "MUSIFLY_CUSTOM" -> "Musifly Custom"
    else -> "Playlist"
}

@Composable
private fun ImportedPlaylistPosterCard(
    playlist: ImportedPlaylistSummary,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
        ) {
            if (playlist.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = playlist.coverUrl,
                    contentDescription = "${playlist.name} cover art",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                TrackArtwork(
                    title = playlist.name,
                    artist = playlist.platformLabel,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 18.dp,
                    elevation = 0.dp
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(64.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xB312161D))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = playlistPlatformName(playlist.sourcePlatform),
                    color = ChromeSilver,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC12161D))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play ${playlist.name}",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = playlist.name,
            color = PolishedPlatinum,
            fontFamily = OrbitronFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${playlist.trackCount} ${if (playlist.trackCount == 1) "track" else "tracks"}",
            color = Color(0xFF94A3B8),
            fontSize = 11.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun HomePlaylistDetail(
    playlist: ImportedPlaylistSummary,
    tracks: List<LibraryTrackEntity>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    banner: String,
    bannerIsError: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit
) {
    BackHandler(onBack = onBack)
    val filteredTracks = remember(tracks, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) tracks
        else tracks.filter { track ->
            track.trackName.contains(query, ignoreCase = true) ||
                track.artistNames.contains(query, ignoreCase = true)
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = maxOf(bottomPadding, 160.dp)
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "home-detail-nav") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onBack,
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF14171D),
                    border = BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBackIos,
                            contentDescription = null,
                            tint = ChromeSilver,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            "Home",
                            color = ChromeSilver,
                            fontFamily = OrbitronFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    onClick = onEdit,
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF14171D),
                    border = BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = ChromeSilver,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            "Edit",
                            color = ChromeSilver,
                            fontFamily = OrbitronFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp
                        )
                    }
                }
            }
        }
        item(key = "home-detail-hero-${playlist.key}") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(112.dp).clip(RoundedCornerShape(20.dp))) {
                    if (playlist.coverUrl.isNotBlank()) {
                        AsyncImage(
                            model = playlist.coverUrl,
                            contentDescription = "${playlist.name} cover art",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        TrackArtwork(
                            title = playlist.name,
                            artist = playlist.platformLabel,
                            modifier = Modifier.fillMaxSize(),
                            cornerRadius = 20.dp,
                            elevation = 0.dp
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        playlistPlatformName(playlist.sourcePlatform).uppercase(Locale.ROOT),
                        color = SkyBlueDeep,
                        fontFamily = OrbitronFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        playlist.name,
                        color = PolishedPlatinum,
                        fontFamily = OrbitronFamily,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 25.sp,
                        letterSpacing = 0.8.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.polishedSilverText()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${tracks.size} ${if (tracks.size == 1) "track" else "tracks"}",
                        color = MetallicGray,
                        fontSize = 12.sp
                    )
                    if (playlist.description.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            playlist.description,
                            color = MetallicGray,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        item(key = "home-detail-actions") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SkyButton(
                    text = "Play All",
                    onClick = onPlayAll,
                    modifier = Modifier.weight(1f),
                    enabled = tracks.isNotEmpty()
                )
                SkyOutlinedButton(
                    text = "Shuffle",
                    onClick = onShuffle,
                    modifier = Modifier.weight(1f),
                    enabled = tracks.isNotEmpty()
                )
            }
        }
        item(key = "home-detail-search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search in playlist", color = DimSlate, fontSize = 13.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MetallicGray,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = MetallicGray,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                },
                textStyle = TextStyle(color = PlatinumWhite, fontSize = 14.sp),
                shape = RoundedCornerShape(16.dp),
                colors = skyTextFieldColors()
            )
        }
        if (banner.isNotBlank()) {
            item(key = "home-detail-banner") { MusiflyBanner(banner, bannerIsError) }
        }
        if (tracks.isEmpty()) {
            item(key = "home-detail-empty") {
                MusiflyCard(title = "No tracks yet") {
                    Text(
                        "Add songs to this playlist from Library, or import from a platform.",
                        color = MusiflyPalette.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        } else if (filteredTracks.isEmpty()) {
            item(key = "home-detail-no-match") {
                Text(
                    "No tracks match \"${searchQuery.trim()}\".",
                    color = MetallicGray,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        } else {
            itemsIndexed(
                items = filteredTracks,
                key = { _, track -> "${playlist.key}:${track.trackId}" }
            ) { _, track ->
                val fullIndex = tracks.indexOfFirst { it.trackId == track.trackId }
                HomePlaylistTrackRow(
                    number = fullIndex + 1,
                    track = track,
                    onClick = { if (fullIndex >= 0) onPlayTrack(fullIndex) }
                )
            }
        }
    }
}

@Composable
private fun HomePlaylistTrackRow(
    number: Int,
    track: LibraryTrackEntity,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0F1319),
        border = BorderStroke(1.dp, GlassOutline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = number.toString().padStart(2, '0'),
                color = DimSlate,
                fontFamily = OrbitronFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(26.dp)
            )
            TrackArtwork(
                title = track.trackName,
                artist = track.artistNames,
                modifier = Modifier.size(44.dp),
                cornerRadius = 12.dp,
                elevation = 0.dp,
                compact = true
            )
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.trackName,
                    color = PlatinumWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artistNames.ifBlank { "Unknown artist" },
                    color = MetallicGray,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(ChromeSilver),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play ${track.trackName}",
                    tint = ObsidianBlack,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun ImportedPlaylistCard(
    playlist: ImportedPlaylistSummary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val badge = when (playlist.sourcePlatform) {
        "SPOTIFY" -> "♫  Spotify"
        "YOUTUBE_MUSIC" -> "▶  YouTube Music"
        "APPLE_MUSIC" -> "♪  Apple Music"
        "AMAZON_MUSIC" -> "♪  Amazon Music"
        "LOCAL_CSV", "LOCAL_FILE" -> "▤  CSV / Custom"
        "MUSIFLY_CUSTOM" -> "✦  My Playlists"
        else -> playlist.platformLabel
    }
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF12161D),
        border = BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.35f)),
        shadowElevation = 8.dp
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(62.dp).clip(RoundedCornerShape(14.dp))) {
                if (playlist.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = playlist.coverUrl,
                        contentDescription = "${playlist.name} cover art",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    TrackArtwork(playlist.name, playlist.platformLabel, Modifier.fillMaxSize(), 14.dp, 0.dp, true)
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(badge, color = ChromeSilver, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Spacer(Modifier.height(3.dp))
                Text(playlist.name, color = PlatinumWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${playlist.trackCount} tracks", color = SlateMuted, fontSize = 10.sp)
            }
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play playlist", tint = ChromeSilver, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SourceFolderCard(
    sourcePlatform: String,
    platformLabel: String,
    playlistCount: Int,
    trackCount: Int,
    onClick: () -> Unit
) {
    val badge = when (sourcePlatform) {
        "SPOTIFY" -> "♫"
        "YOUTUBE_MUSIC" -> "▶"
        "APPLE_MUSIC" -> "♪"
        "AMAZON_MUSIC" -> "a"
        "LOCAL_CSV", "LOCAL_FILE" -> "▤"
        "MUSIFLY_CUSTOM" -> "✦"
        else -> "♫"
    }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF11151B),
        border = BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.38f)),
        shadowElevation = 8.dp
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(Color(0xFF252C35)),
                contentAlignment = Alignment.Center
            ) {
                Text(badge, color = ChromeSilver, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(platformLabel, color = PlatinumWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("$playlistCount playlists  •  $trackCount tracks", color = SlateMuted, fontSize = 11.sp)
            }
            Text("›", color = ChromeSilver, fontSize = 30.sp, fontWeight = FontWeight.Light)
        }
    }
}

@Composable
private fun LibraryTrackRow(
    track: LibraryTrackEntity,
    controller: MediaController? = null,
    onClick: () -> Unit,
    onMove: () -> Unit = {},
    onCopy: () -> Unit = {},
    onRemove: () -> Unit = {}
) {
    var menuExpanded by remember(track.trackId) { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = PureWhite,
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TrackArtwork(
                title = track.trackName,
                artist = track.artistNames,
                modifier = Modifier.size(46.dp),
                cornerRadius = 14.dp,
                elevation = 3.dp,
                compact = true
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.trackName,
                    color = SlateNavy,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    track.artistNames.ifBlank { "Unknown artist" },
                    color = CoolSlate,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val platform = when (track.sourcePlatform) {
                    "SPOTIFY" -> "Spotify"
                    "YOUTUBE_MUSIC" -> "YouTube Music"
                    "APPLE_MUSIC" -> "Apple Music"
                    "AMAZON_MUSIC" -> "Amazon Music"
                    "LOCAL_FILE", "LOCAL_CSV" -> "CSV / Custom"
                    else -> null
                }
                val meta = buildList {
                    platform?.let(::add)
                    if (track.isLiked) add("Liked")
                    track.releaseYear?.let { add(it.toString()) }
                    track.bpm?.let { bpm -> add("${bpm.toInt()} BPM") }
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        color = SkyBlueDeep,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Actions for ${track.trackName}", tint = CoolSlate)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Move to Playlist…") },
                        onClick = { menuExpanded = false; onMove() }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Another Playlist…") },
                        onClick = { menuExpanded = false; onCopy() }
                    )
                    DropdownMenuItem(
                        text = { Text("Remove from Playlist") },
                        onClick = { menuExpanded = false; onRemove() }
                    )
                }
            }
            QueueActionMenu(controller, QueueManager.mediaItem(track), iconTint = CoolSlate)
            IconButton(
                onClick = onClick,
                modifier = Modifier.size(36.dp).clip(CircleShape).background(ChromeSilver)
            ) {
                SkyGlyph(SkyGlyphKind.PLAY, ObsidianBlack, size = 16.dp)
            }
        }
    }
}

@Composable
private fun ShortcutTile(
    title: String,
    description: String,
    glyph: SkyGlyphKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 112.dp),
        shape = RoundedCornerShape(18.dp),
        color = PureWhite,
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(SkyTint),
                contentAlignment = Alignment.Center
            ) {
                SkyGlyph(glyph, SkyBlueDeep, size = 17.dp)
            }
            Text(
                title,
                color = SlateNavy,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                description,
                color = CoolSlate,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
