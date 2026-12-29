package com.example.musifly

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.musifly.data.ActivityAudience
import com.example.musifly.data.ActivityType
import com.example.musifly.data.CollaboratorRole
import com.example.musifly.data.CollaboratorStatus
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.PlaylistCollaboratorEntity
import com.example.musifly.data.PlaylistTrackEntity
import com.example.musifly.data.PlaylistVisibility
import com.example.musifly.data.SocialActivityEntity
import com.example.musifly.data.UserPlaylistEntity
import com.example.musifly.importing.ImportedPlaylistRepository
import com.example.musifly.importing.ImportedPlaylistSummary
import com.example.musifly.playback.QueueManager
import com.example.musifly.social.CollaborationRepository
import com.example.musifly.social.DiscoveredJam
import com.example.musifly.social.JamRole
import com.example.musifly.social.JamSessionManager
import com.example.musifly.social.JamTrackSeed
import com.example.musifly.social.JamUiState
import com.example.musifly.social.PrivacyPreferences
import com.example.musifly.social.PrivacySettingsRepository
import com.example.musifly.social.SocialActivityRepository
import com.example.musifly.social.UserProfile
import com.example.musifly.social.UserProfileRepository
import com.example.musifly.ui.theme.ChromeSilver
import com.example.musifly.ui.theme.GlassOutline
import com.example.musifly.ui.theme.GlassSurfaceHigh
import com.example.musifly.ui.theme.ObsidianBlack
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PlatinumWhite
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.polishedSilverText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Deep-link payload for accepting a collaborative playlist invite. */
data class PendingPlaylistInvite(
    val playlistId: String,
    val role: CollaboratorRole = CollaboratorRole.EDITOR
)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SocialHubScreen(
    onBack: () -> Unit,
    onOpenPrivacy: () -> Unit = {},
    pendingInvite: PendingPlaylistInvite? = null,
    onInviteConsumed: () -> Unit = {},
    pendingJamCode: String? = null,
    onJamCodeConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val db = remember(context) { MusiflyDatabase.get(context) }
    val privacyRepository = remember(context) { PrivacySettingsRepository(context) }
    val profileRepository = remember(context) { UserProfileRepository.get(context) }
    val activityRepository = remember(db, privacyRepository, profileRepository) {
        SocialActivityRepository(db.socialActivityDao(), privacyRepository, profileRepository)
    }
    val collaboration = remember(db, activityRepository) {
        CollaborationRepository(
            playlistDao = db.socialPlaylistDao(),
            collaboratorDao = db.playlistCollaboratorDao(),
            trackDao = db.playlistTrackDao(),
            activityRepository = activityRepository,
            privacyRepository = privacyRepository,
            profileRepository = profileRepository
        )
    }
    val jamManager = remember(context) { JamSessionManager.get(context) }
    val scope = rememberCoroutineScope()

    val profile by profileRepository.profile.collectAsState()
    val privacy by privacyRepository.preferences.collectAsState(initial = PrivacyPreferences())
    val playlists by remember(profile.userId) { collaboration.observePlaylistsForUser(profile) }
        .collectAsState(initial = emptyList())
    val pendingInvites by remember(profile.userId) { collaboration.observePendingInvites(profile.userId) }
        .collectAsState(initial = emptyList())
    val feed by remember(profile.userId) { activityRepository.observeFeed(profile.userId) }
        .collectAsState(initial = emptyList())
    val jamState by jamManager.state.collectAsState()
    val discoveredJams by jamManager.discoveredJams.collectAsState()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selectedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedImportedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var editingUserPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingImportedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var savingEdits by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf("") }
    var bannerIsError by remember { mutableStateOf(false) }
    var profileName by remember(profile.userId) { mutableStateOf(profile.displayName) }
    var tracks by remember { mutableStateOf<List<PlaylistTrackEntity>>(emptyList()) }
    var collaborators by remember { mutableStateOf<List<PlaylistCollaboratorEntity>>(emptyList()) }
    val libraryTracks by remember(db) { db.libraryTrackDao().observeAll() }
        .collectAsState(initial = emptyList())
    val importedMetas by remember(db) { db.playlistEditDao().observeAll() }
        .collectAsState(initial = emptyList())
    val importedPlaylists = remember(libraryTracks, importedMetas) {
        ImportedPlaylistRepository.groupImportedPlaylists(libraryTracks, importedMetas)
    }

    // Shared playback controller so recap/playlist/custom playlists are playable right from the hub.
    var controller by remember { mutableStateOf<MediaController?>(null) }
    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, MusicPlaybackService::class.java))
        val controllerFuture = MediaController.Builder(context, token).buildAsync()
        controllerFuture.addListener({
            runCatching { controllerFuture.get() }
                .onSuccess { player -> controller = player }
                .onFailure { error ->
                    if (error !is CancellationException) {
                        AppExceptionMonitor.record(error, "SocialHub MediaController connect")
                    }
                }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            MediaController.releaseFuture(controllerFuture)
            controller = null
        }
    }

    val report: (Result<*>, String) -> Unit = { result, success ->
        result.onSuccess {
            banner = success
            bannerIsError = false
        }.onFailure {
            banner = it.message ?: "Something went wrong."
            bannerIsError = true
        }
    }

    // Live collaboration feedback from other editors/profiles.
    LaunchedEffect(collaboration, profile.userId) {
        collaboration.events.collect { event ->
            if (event.actorId != profile.userId) {
                banner = "${event.actorName} ${event.description}"
                bannerIsError = false
            }
        }
    }

    LaunchedEffect(profile.userId) {
        selectedPlaylistId = null
        selectedImportedKey = null
        editingUserPlaylistId = null
        editingImportedKey = null
        tracks = emptyList()
        collaborators = emptyList()
    }

    LaunchedEffect(selectedPlaylistId) {
        val id = selectedPlaylistId
        if (id == null) {
            tracks = emptyList()
            collaborators = emptyList()
            return@LaunchedEffect
        }
        launch { collaboration.observeTracks(id).collect { tracks = it } }
        launch { collaboration.observeCollaborators(id).collect { collaborators = it } }
    }

    LaunchedEffect(pendingInvite?.playlistId, pendingInvite?.role, profile.userId) {
        val invite = pendingInvite ?: return@LaunchedEffect
        tab = 0
        val result = collaboration.acceptInviteLink(invite.playlistId, invite.role, profile)
        result.onSuccess { collaborator ->
            banner = "Invite accepted · you joined as ${collaborator.roleValue.label}."
            bannerIsError = false
            selectedPlaylistId = invite.playlistId
        }.onFailure {
            banner = it.message ?: "Could not accept the playlist invite."
            bannerIsError = true
        }
        onInviteConsumed()
    }

    LaunchedEffect(pendingJamCode, profile.userId) {
        val code = pendingJamCode ?: return@LaunchedEffect
        tab = 1
        val result = jamManager.joinJamByCode(code, profile)
        result.onSuccess { snapshot ->
            banner = "Joined jam \"${snapshot.session.title}\"."
            bannerIsError = false
        }.onFailure {
            banner = it.message ?: "Could not join the jam."
            bannerIsError = true
        }
        onJamCodeConsumed()
    }

    LaunchedEffect(tab) {
        if (tab == 1) jamManager.startDiscovery() else jamManager.stopDiscovery()
    }
    DisposableEffect(Unit) {
        onDispose { jamManager.stopDiscovery() }
    }

    val selectedPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId }

    val copyToClipboard: (String, String) -> Unit = { label, value ->
        runCatching {
            val manager = context.getSystemService(ClipboardManager::class.java)
            manager?.setPrimaryClip(ClipData.newPlainText(label, value))
            banner = "Copied $label to the clipboard."
            bannerIsError = false
        }
    }

    Surface(Modifier.fillMaxSize(), color = MusiflyPalette.Background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text("SOCIAL HUB", color = MusiflyPalette.Accent, fontFamily = OrbitronFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Listen together",
                        color = PolishedPlatinum,
                        fontFamily = OrbitronFamily,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.polishedSilverText()
                    )
                }
                SkyCircleIconButton(kind = SkyGlyphKind.BACK, onClick = onBack, size = 42.dp)
            }
            Spacer(Modifier.height(8.dp))

            MusiflyCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("PROFILE", color = MusiflyPalette.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                        Text(
                            "Signed in as ${profile.displayName} · ${profile.userId.take(8)}",
                            color = MusiflyPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    MusiflyChipButton(
                        label = if (profile.userId == UserProfileRepository.DEFAULT_PROFILE_ID) "Switch demo profile" else "Switch back to You",
                        onClick = {
                            if (profile.userId == UserProfileRepository.DEFAULT_PROFILE_ID) {
                                profileRepository.switchProfile("friend-user", "Maya")
                                banner = "Switched to demo profile Maya. Open a second profile on another device (or switch back) to collaborate."
                            } else {
                                profileRepository.resetDemoProfile()
                                banner = "Switched back to You."
                            }
                            bannerIsError = false
                        }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it.take(40) },
                        label = { Text("Display name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    MusiflyChipButton("Save name", onClick = {
                        profileRepository.setDisplayName(profileName)
                        banner = "Display name updated."
                        bannerIsError = false
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            MusiflyBanner(banner, bannerIsError)
            if (banner.isNotBlank()) Spacer(Modifier.height(8.dp))
            MusiflyTabBar(
                tabs = listOf("Playlists", "Jams", "Activity"),
                selectedIndex = tab,
                onSelect = {
                    tab = it
                    banner = ""
                }
            )
            Spacer(Modifier.height(10.dp))

            when (tab) {
                0 -> PlaylistsTab(
                    controller = controller,
                    modifier = Modifier.weight(1f),
                    profile = profile,
                    playlists = playlists,
                    pendingInvites = pendingInvites,
                    defaultVisibility = privacy.defaultPlaylistVisibility,
                    selectedPlaylist = selectedPlaylist,
                    selectedImportedKey = selectedImportedKey,
                    importedPlaylists = importedPlaylists,
                    editingUserPlaylistId = editingUserPlaylistId,
                    editingImportedKey = editingImportedKey,
                    savingEdits = savingEdits,
                    tracks = tracks,
                    collaborators = collaborators,
                    libraryTracks = libraryTracks,
                    onSelect = {
                        selectedPlaylistId = it
                        selectedImportedKey = null
                    },
                    onCloseDetail = { selectedPlaylistId = null },
                    onSelectImported = { key ->
                        selectedImportedKey = if (selectedImportedKey == key) null else key
                        selectedPlaylistId = null
                    },
                    onCloseImportedDetail = { selectedImportedKey = null },
                    onEditUserPlaylist = { playlist ->
                        selectedImportedKey = null
                        editingImportedKey = null
                        editingUserPlaylistId = playlist.id
                    },
                    onEditImportedPlaylist = { summary ->
                        selectedPlaylistId = null
                        editingUserPlaylistId = null
                        editingImportedKey = summary.key
                    },
                    onCancelEdit = {
                        editingUserPlaylistId = null
                        editingImportedKey = null
                    },
                    onSaveUserEdits = { playlist, newName, newDescription, orderedTracks, removedEntryIds ->
                        scope.launch {
                            savingEdits = true
                            try {
                                collaboration.savePlaylistEdits(
                                    playlistId = playlist.id,
                                    newName = newName,
                                    newDescription = newDescription,
                                    orderedTracks = orderedTracks,
                                    removedEntryIds = removedEntryIds,
                                    actor = profile
                                ).getOrThrow()
                                editingUserPlaylistId = null
                                banner = "\"${newName.trim()}\" saved."
                                bannerIsError = false
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                AppExceptionMonitor.record(error, "social.savePlaylistEdits")
                                banner = AppErrors.friendlyMessage(error, "Could not save playlist changes.")
                                bannerIsError = true
                            } finally {
                                savingEdits = false
                            }
                        }
                    },
                    onSaveImportedEdits = { key, newName, newDescription, orderedTrackIds, removedTrackIds ->
                        scope.launch {
                            savingEdits = true
                            try {
                                ImportedPlaylistRepository.saveEdits(
                                    db = db,
                                    playlistKey = key,
                                    newName = newName,
                                    newDescription = newDescription,
                                    orderedTrackIds = orderedTrackIds,
                                    removedTrackIds = removedTrackIds
                                )
                                editingImportedKey = null
                                banner = "\"${newName.trim()}\" saved."
                                bannerIsError = false
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                AppExceptionMonitor.record(error, "social.saveImportedPlaylistEdits")
                                banner = AppErrors.friendlyMessage(error, "Could not save playlist changes.")
                                bannerIsError = true
                            } finally {
                                savingEdits = false
                            }
                        }
                    },
                    onPlayUserPlaylistTrack = { playlist, entries, index ->
                        val player = controller
                        if (player == null) {
                            banner = "Player is still connecting. Try again in a moment."
                            bannerIsError = true
                        } else if (entries.isNotEmpty()) {
                            runCatching {
                                QueueManager.loadPlaylistQueue(player, entries, playlist.id, playlist.name, index)
                            }.onSuccess {
                                banner = "Playing \"${entries.getOrNull(index)?.title ?: playlist.name}\" from ${playlist.name}."
                                bannerIsError = false
                            }.onFailure { error ->
                                AppExceptionMonitor.record(error, "social.playPlaylist")
                                banner = AppErrors.friendlyMessage(error, "Could not start playback.")
                                bannerIsError = true
                            }
                        }
                    },
                    onPlayImportedTrack = { summary, index ->
                        val player = controller
                        if (player == null) {
                            banner = "Player is still connecting. Try again in a moment."
                            bannerIsError = true
                        } else {
                            val entries = ImportedPlaylistRepository.tracksFor(libraryTracks, summary.key)
                            if (entries.isNotEmpty()) {
                                runCatching {
                                    QueueManager.loadQueue(
                                        player = player,
                                        tracks = entries,
                                        startIndex = index,
                                        playlistId = summary.key,
                                        playlistName = summary.name
                                    )
                                }.onSuccess {
                                    banner = "Playing \"${entries.getOrNull(index)?.trackName ?: summary.name}\" from ${summary.name}."
                                    bannerIsError = false
                                }.onFailure { error ->
                                    AppExceptionMonitor.record(error, "social.playImportedPlaylist")
                                    banner = AppErrors.friendlyMessage(error, "Could not start playback.")
                                    bannerIsError = true
                                }
                            }
                        }
                    },
                    onCreate = { name, description, visibility ->
                        scope.launch {
                            runCatching { collaboration.createPlaylist(name, description, visibility, profile) }
                                .onSuccess { playlist ->
                                    banner = "Playlist \"${playlist.name}\" created."
                                    bannerIsError = false
                                    selectedPlaylistId = playlist.id
                                }
                                .onFailure {
                                    banner = it.message ?: "Could not create playlist."
                                    bannerIsError = true
                                }
                        }
                    },
                    onAcceptInvite = { playlistId ->
                        scope.launch {
                            report(
                                collaboration.acceptInviteLink(playlistId, CollaboratorRole.EDITOR, profile),
                                "Invite accepted."
                            )
                        }
                    },
                    onVisibilityChange = { playlist, visibility ->
                        scope.launch {
                            report(
                                collaboration.setVisibility(playlist.id, visibility, profile),
                                "\"${playlist.name}\" is now ${visibility.label}."
                            )
                        }
                    },
                    onRename = { playlist, name ->
                        scope.launch {
                            report(collaboration.renamePlaylist(playlist.id, name, profile), "Playlist renamed.")
                        }
                    },
                    onDelete = { playlist ->
                        scope.launch {
                            val result = collaboration.deletePlaylist(playlist.id, profile)
                            result.onSuccess {
                                banner = "Playlist deleted."
                                bannerIsError = false
                                if (selectedPlaylistId == playlist.id) selectedPlaylistId = null
                            }.onFailure {
                                banner = it.message ?: "Could not delete playlist."
                                bannerIsError = true
                            }
                        }
                    },
                    onInvite = { playlist, name, role ->
                        scope.launch {
                            report(
                                collaboration.inviteCollaborator(playlist.id, name, role, profile),
                                "$name was added as ${role.label}."
                            )
                        }
                    },
                    onRemoveCollaborator = { playlist, userId ->
                        scope.launch {
                            report(collaboration.removeCollaborator(playlist.id, userId, profile), "Collaborator removed.")
                        }
                    },
                    onChangeRole = { playlist, userId, role ->
                        scope.launch {
                            report(collaboration.changeCollaboratorRole(playlist.id, userId, role, profile), "Role updated to ${role.label}.")
                        }
                    },
                    onAddManualTrack = { playlist, title, artist, url ->
                        scope.launch {
                            val result = collaboration.addTrack(playlist.id, "", title, artist, url, profile)
                            result.onSuccess {
                                banner = "\"${title.trim()}\" added to ${playlist.name}."
                                bannerIsError = false
                            }.onFailure {
                                banner = it.message ?: "Could not add the track."
                                bannerIsError = true
                            }
                        }
                    },
                    onAddLibraryTrack = { playlist, track ->
                        scope.launch {
                            report(
                                collaboration.addLibraryTrack(playlist.id, track, profile),
                                "\"${track.trackName}\" added to ${playlist.name}."
                            )
                        }
                    },
                    onMoveTrack = { playlist, entryId, toIndex ->
                        scope.launch {
                            report(collaboration.moveTrack(playlist.id, entryId, toIndex, profile), "Track reordered.")
                        }
                    },
                    onRemoveTrack = { playlist, entryId ->
                        scope.launch {
                            report(collaboration.removeTrack(playlist.id, entryId, profile), "Track removed.")
                        }
                    },
                    onCopyInviteLink = { playlist ->
                        copyToClipboard("invite link", "musifly://playlist-invite/${playlist.id}?role=EDITOR")
                    }
                )

                1 -> JamsTab(
                    modifier = Modifier.weight(1f),
                    profile = profile,
                    jamState = jamState,
                    discovered = discoveredJams,
                    onStartDiscovery = { jamManager.startDiscovery() },
                    onStopDiscovery = { jamManager.stopDiscovery() },
                    onHost = { title, visibility ->
                        scope.launch {
                            val result = jamManager.hostJam(title, visibility = visibility, profile = profile)
                            result.onSuccess { snapshot ->
                                banner = "Jam live · share code ${snapshot.session.joinCode}."
                                bannerIsError = false
                            }.onFailure {
                                banner = it.message ?: "Could not start the jam."
                                bannerIsError = true
                            }
                        }
                    },
                    onJoinByCode = { code ->
                        scope.launch {
                            val result = jamManager.joinJamByCode(code, profile)
                            result.onSuccess { snapshot ->
                                banner = "Joined jam \"${snapshot.session.title}\"."
                                bannerIsError = false
                            }.onFailure {
                                banner = it.message ?: "Could not join the jam."
                                bannerIsError = true
                            }
                        }
                    },
                    onJoinDiscovered = { jam ->
                        scope.launch {
                            val result = jamManager.joinDiscoveredJam(jam, profile)
                            result.onSuccess { snapshot ->
                                banner = "Joined jam \"${snapshot.session.title}\"."
                                bannerIsError = false
                            }.onFailure {
                                banner = it.message ?: "Could not join the jam."
                                bannerIsError = true
                            }
                        }
                    },
                    onLeave = {
                        scope.launch {
                            runCatching { jamManager.leaveJam() }
                            banner = "You left the jam."
                            bannerIsError = false
                        }
                    },
                    onEnd = {
                        scope.launch {
                            runCatching { jamManager.endJam() }
                            banner = "Jam ended."
                            bannerIsError = false
                        }
                    },
                    onAddTrack = { title, artist, url ->
                        val added = jamManager.requestAddTrack(title, artist, url)
                        banner = if (added) {
                            if (jamState.role == JamRole.GUEST) "Track request sent to the host." else "\"${title.trim()}\" added to the jam queue."
                        } else {
                            "Could not add the track."
                        }
                        bannerIsError = !added
                    },
                    onAddSeed = { seed ->
                        val added = jamManager.requestAddTrack(seed.title, seed.artist, seed.streamUrl, seed.trackId)
                        banner = if (added) "Added \"${seed.title}\" to the jam queue." else "Could not add the track."
                        bannerIsError = !added
                    },
                    onRemoveTrack = { entryId -> jamManager.requestRemoveTrack(entryId) },
                    onMoveTrack = { entryId, toIndex -> jamManager.requestMoveTrack(entryId, toIndex) },
                    onCopyJoinCode = { code -> copyToClipboard("jam code", code) }
                )

                else -> ActivityTab(
                    modifier = Modifier.weight(1f),
                    privacy = privacy,
                    feed = feed,
                    onOpenPrivacy = onOpenPrivacy,
                    onClear = {
                        scope.launch {
                            runCatching { activityRepository.clearAll() }
                            banner = "Activity feed cleared."
                            bannerIsError = false
                        }
                    },
                    onDelete = { event ->
                        scope.launch {
                            runCatching { activityRepository.delete(event.id) }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun PlaylistsTab(
    controller: MediaController?,
    modifier: Modifier,
    profile: UserProfile,
    playlists: List<UserPlaylistEntity>,
    pendingInvites: List<PlaylistCollaboratorEntity>,
    defaultVisibility: PlaylistVisibility,
    selectedPlaylist: UserPlaylistEntity?,
    selectedImportedKey: String?,
    importedPlaylists: List<ImportedPlaylistSummary>,
    editingUserPlaylistId: String?,
    editingImportedKey: String?,
    savingEdits: Boolean,
    tracks: List<PlaylistTrackEntity>,
    collaborators: List<PlaylistCollaboratorEntity>,
    libraryTracks: List<LibraryTrackEntity>,
    onSelect: (String) -> Unit,
    onCloseDetail: () -> Unit,
    onSelectImported: (String) -> Unit,
    onCloseImportedDetail: () -> Unit,
    onEditUserPlaylist: (UserPlaylistEntity) -> Unit,
    onEditImportedPlaylist: (ImportedPlaylistSummary) -> Unit,
    onCancelEdit: () -> Unit,
    onSaveUserEdits: (UserPlaylistEntity, String, String, List<PlaylistTrackEntity>, Set<String>) -> Unit,
    onSaveImportedEdits: (String, String, String, List<String>, Set<String>) -> Unit,
    onPlayUserPlaylistTrack: (UserPlaylistEntity, List<PlaylistTrackEntity>, Int) -> Unit,
    onPlayImportedTrack: (ImportedPlaylistSummary, Int) -> Unit,
    onCreate: (String, String, PlaylistVisibility) -> Unit,
    onAcceptInvite: (String) -> Unit,
    onVisibilityChange: (UserPlaylistEntity, PlaylistVisibility) -> Unit,
    onRename: (UserPlaylistEntity, String) -> Unit,
    onDelete: (UserPlaylistEntity) -> Unit,
    onInvite: (UserPlaylistEntity, String, CollaboratorRole) -> Unit,
    onRemoveCollaborator: (UserPlaylistEntity, String) -> Unit,
    onChangeRole: (UserPlaylistEntity, String, CollaboratorRole) -> Unit,
    onAddManualTrack: (UserPlaylistEntity, String, String, String) -> Unit,
    onAddLibraryTrack: (UserPlaylistEntity, LibraryTrackEntity) -> Unit,
    onMoveTrack: (UserPlaylistEntity, String, Int) -> Unit,
    onRemoveTrack: (UserPlaylistEntity, String) -> Unit,
    onCopyInviteLink: (UserPlaylistEntity) -> Unit
) {
    var createName by remember { mutableStateOf("") }
    var createDescription by remember { mutableStateOf("") }
    var createVisibility by remember { mutableStateOf<PlaylistVisibility?>(null) }
    val chosenVisibility = createVisibility ?: defaultVisibility

    // Edit Mode replaces the detail view with a dedicated, drag-reorderable LazyColumn.
    if (editingUserPlaylistId != null) {
        val editingPlaylist = playlists.firstOrNull { it.id == editingUserPlaylistId }
        if (editingPlaylist != null) {
            val tracksById = tracks.associateBy { it.entryId }
            PlaylistEditMode(
                playlistKey = editingPlaylist.id,
                initialName = editingPlaylist.name,
                initialDescription = editingPlaylist.description,
                initialTracks = tracks.map { EditablePlaylistTrack(it.entryId, it.title, it.artist) },
                modifier = modifier,
                saveLabel = "Done",
                saving = savingEdits,
                onCancel = onCancelEdit,
                onSave = { newName, newDescription, orderedTracks, removedIds ->
                    onSaveUserEdits(
                        editingPlaylist,
                        newName,
                        newDescription,
                        orderedTracks.mapNotNull { row -> tracksById[row.id] },
                        removedIds
                    )
                }
            )
            return
        }
    }

    if (editingImportedKey != null) {
        val editingSummary = importedPlaylists.firstOrNull { it.key == editingImportedKey }
        if (editingSummary == null) {
            LaunchedEffect(editingImportedKey) { onCancelEdit() }
            return
        }
        val editTracks = ImportedPlaylistRepository.tracksFor(libraryTracks, editingSummary.key)
        PlaylistEditMode(
            playlistKey = editingSummary.key,
            initialName = editingSummary.name,
            initialDescription = editingSummary.description,
            initialTracks = editTracks.map { EditablePlaylistTrack(it.trackId, it.trackName, it.artistNames) },
            modifier = modifier,
            saveLabel = "Save",
            saving = savingEdits,
            onCancel = onCancelEdit,
            onSave = { newName, newDescription, orderedTracks, removedIds ->
                onSaveImportedEdits(
                    editingSummary.key,
                    newName,
                    newDescription,
                    orderedTracks.map { it.id },
                    removedIds
                )
            }
        )
        return
    }

    LazyColumn(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            MusiflyCard(title = "CREATE COLLABORATIVE PLAYLIST", subtitle = "Invite friends as editors or viewers to co-edit the queue.") {
                OutlinedTextField(
                    value = createName,
                    onValueChange = { createName = it.take(60) },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = createDescription,
                    onValueChange = { createDescription = it.take(140) },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("VISIBILITY", color = MusiflyPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                MusiflyChipRow {
                    PlaylistVisibility.entries.forEach { option ->
                        MusiflyChipButton(option.label, selected = option == chosenVisibility) {
                            createVisibility = option
                        }
                    }
                }
                Text(chosenVisibility.description, color = MusiflyPalette.TextSecondary, fontSize = 11.sp)
                Button(
                    onClick = {
                        if (createName.isNotBlank()) {
                            onCreate(createName, createDescription, chosenVisibility)
                            createName = ""
                            createDescription = ""
                            createVisibility = null
                        }
                    },
                    enabled = createName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MusiflyPalette.Accent,
                        contentColor = MusiflyPalette.Background
                    )
                ) { Text("Create playlist", fontWeight = FontWeight.Bold) }
            }
        }

        if (pendingInvites.isNotEmpty()) {
            item {
                MusiflyCard(title = "PENDING INVITES") {
                    pendingInvites.forEach { invite ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Playlist invite", color = MusiflyPalette.TextPrimary, fontSize = 13.sp)
                                Text("Role: ${invite.roleValue.label} · from ${invite.invitedBy ?: "owner"}", color = MusiflyPalette.TextSecondary, fontSize = 11.sp)
                            }
                            MusiflyChipButton("Accept", selected = true) { onAcceptInvite(invite.playlistId) }
                        }
                    }
                }
            }
        }

        item { MusiflySectionLabel("Your playlists (${playlists.size})") }

        if (playlists.isEmpty()) {
            item {
                MusiflyCard {
                    Text("No playlists yet", color = MusiflyPalette.TextPrimary, fontWeight = FontWeight.Medium)
                    Text(
                        "Create one above, or accept an invite link (musifly://playlist-invite/…) to collaborate with friends.",
                        color = MusiflyPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        items(playlists, key = { it.id }) { playlist ->
            val isSelected = selectedPlaylist?.id == playlist.id
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (isSelected) MusiflyPalette.CardAlt else MusiflyPalette.Card, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                    .clickable { if (isSelected) onCloseDetail() else onSelect(playlist.id) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(playlist.name, color = MusiflyPalette.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        "${playlist.visibilityValue.label} · owned by ${playlist.ownerName}",
                        color = MusiflyPalette.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                Text(if (isSelected) "OPEN" else "SELECT", color = MusiflyPalette.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        val selected = selectedPlaylist
        if (selected != null) {
            item {
                PlaylistDetailHeader(
                    playlist = selected,
                    profile = profile,
                    collaborators = collaborators,
                    onCloseDetail = onCloseDetail,
                    onVisibilityChange = { onVisibilityChange(selected, it) },
                    onRename = { onRename(selected, it) },
                    onDelete = { onDelete(selected) },
                    onCopyInviteLink = { onCopyInviteLink(selected) },
                    onEdit = { onEditUserPlaylist(selected) },
                    onPlayAll = { onPlayUserPlaylistTrack(selected, tracks, 0) }
                )
            }
            item {
                AddTrackCard(
                    playlist = selected,
                    libraryTracks = libraryTracks,
                    canEdit = collaborators.any { it.userId == profile.userId && it.roleValue == CollaboratorRole.EDITOR } ||
                        selected.ownerId == profile.userId,
                    onAddManualTrack = { title, artist, url -> onAddManualTrack(selected, title, artist, url) },
                    onAddLibraryTrack = { track -> onAddLibraryTrack(selected, track) }
                )
            }
            item { MusiflySectionLabel("Tracks (${tracks.size})") }
            if (tracks.isEmpty()) {
                item {
                    MusiflyCard {
                        Text(
                            "This playlist has no tracks yet. Add one manually, pick a library track, or let an editor add songs.",
                            color = MusiflyPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            itemsIndexed(tracks, key = { _, track -> track.entryId }) { index, track ->
                val canEdit = selected.ownerId == profile.userId ||
                    collaborators.any { it.userId == profile.userId && it.roleValue == CollaboratorRole.EDITOR && it.statusValue == CollaboratorStatus.ACTIVE }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MusiflyPalette.Card, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .clickable { onPlayUserPlaylistTrack(selected, tracks, index) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${index + 1}", color = MusiflyPalette.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Column(Modifier.weight(1f)) {
                        Text(track.title, color = MusiflyPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            listOf(track.artist.ifBlank { "Unknown artist" }, "added by ${track.addedByName}", if (track.streamUrl.isBlank()) "resolves on play" else "audio ready").joinToString(" · "),
                            color = MusiflyPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    if (canEdit) {
                        MusiflyChipButton("↑", enabled = index > 0, onClick = { onMoveTrack(selected, track.entryId, index - 1) })
                        MusiflyChipButton("↓", enabled = index < tracks.lastIndex, onClick = { onMoveTrack(selected, track.entryId, index + 1) })
                        MusiflyChipButton("✕", onClick = { onRemoveTrack(selected, track.entryId) })
                    }
                    com.example.musifly.playback.QueueActionMenu(controller,
                        com.example.musifly.playback.QueueManager.mediaItem(track, selected.id, selected.name))
                }
            }
            item {
                CollaboratorsCard(
                    playlist = selected,
                    profile = profile,
                    collaborators = collaborators,
                    onInvite = { name, role -> onInvite(selected, name, role) },
                    onRemoveCollaborator = { userId -> onRemoveCollaborator(selected, userId) },
                    onChangeRole = { userId, role -> onChangeRole(selected, userId, role) }
                )
            }
        }

        if (importedPlaylists.isNotEmpty()) {
            item(key = "imported-playlists-header") {
                MusiflySectionLabel("Imported playlists (${importedPlaylists.size})")
            }
            items(importedPlaylists, key = { "imported-playlist-${it.key}" }) { imported ->
                val isSelected = selectedImportedKey == imported.key
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) MusiflyPalette.CardAlt else MusiflyPalette.Card,
                            RoundedCornerShape(14.dp)
                        )
                        .border(
                            1.dp,
                            if (isSelected) ChromeSilver else GlassOutline,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelectImported(imported.key) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            imported.name,
                            color = MusiflyPalette.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Text(
                            "${imported.platformLabel} · ${imported.trackCount} track${if (imported.trackCount == 1) "" else "s"}" +
                                if (imported.description.isNotBlank()) " · ${imported.description}" else "",
                            color = MusiflyPalette.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                    Text(
                        if (isSelected) "OPEN" else "SELECT",
                        color = MusiflyPalette.Accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            val imported = importedPlaylists.firstOrNull { it.key == selectedImportedKey }
            if (imported != null) {
                val importedTracks = ImportedPlaylistRepository.tracksFor(libraryTracks, imported.key)
                item(key = "imported-detail-${imported.key}") {
                    MusiflyCard(title = "IMPORTED PLAYLIST") {
                        Text(
                            imported.name,
                            color = MusiflyPalette.TextPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "${imported.platformLabel} · ${imported.trackCount} track${if (imported.trackCount == 1) "" else "s"} in your library",
                            color = MusiflyPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                        if (imported.description.isNotBlank()) {
                            Text(
                                imported.description,
                                color = MusiflyPalette.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconTextChipButton(
                                icon = Icons.Rounded.PlayArrow,
                                label = "Play",
                                enabled = importedTracks.isNotEmpty(),
                                onClick = { onPlayImportedTrack(imported, 0) }
                            )
                            IconTextChipButton(
                                icon = Icons.Rounded.Edit,
                                label = "Edit Playlist",
                                onClick = { onEditImportedPlaylist(imported) }
                            )
                            Spacer(Modifier.weight(1f))
                            MusiflyChipButton("Close", onClick = onCloseImportedDetail)
                        }
                    }
                }
                itemsIndexed(
                    items = importedTracks,
                    key = { _, track -> "imported-track-${imported.key}-${track.trackId}" }
                ) { index, track ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(MusiflyPalette.Card, RoundedCornerShape(12.dp))
                            .clickable { onPlayImportedTrack(imported, index) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "${index + 1}",
                            color = MusiflyPalette.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.trackName,
                                color = MusiflyPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                            Text(
                                track.artistNames.ifBlank { "Unknown artist" },
                                color = MusiflyPalette.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play ${track.trackName}",
                            tint = ChromeSilver,
                            modifier = Modifier.size(20.dp)
                        )
                        com.example.musifly.playback.QueueActionMenu(controller,
                            QueueManager.mediaItemInPlaylist(track, imported.key, imported.name))
                    }
                }
                if (importedTracks.isEmpty()) {
                    item(key = "imported-empty-${imported.key}") {
                        MusiflyCard {
                            Text(
                                "This imported playlist is empty.",
                                color = MusiflyPalette.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistDetailHeader(
    playlist: UserPlaylistEntity,
    profile: UserProfile,
    collaborators: List<PlaylistCollaboratorEntity>,
    onCloseDetail: () -> Unit,
    onVisibilityChange: (PlaylistVisibility) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onCopyInviteLink: () -> Unit,
    onEdit: () -> Unit,
    onPlayAll: () -> Unit
) {
    val isOwner = playlist.ownerId == profile.userId
    var renameText by remember(playlist.id) { mutableStateOf(playlist.name) }
    val myRole = if (isOwner) CollaboratorRole.OWNER else collaborators.firstOrNull { it.userId == profile.userId }?.roleValue
    val canEdit = isOwner || myRole == CollaboratorRole.EDITOR

    MusiflyCard(title = "PLAYLIST DETAILS") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(playlist.name, color = MusiflyPalette.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Owned by ${playlist.ownerName} · your role: ${myRole?.label ?: "No edit access"}",
                    color = MusiflyPalette.TextSecondary,
                    fontSize = 11.sp
                )
                if (playlist.description.isNotBlank()) {
                    Text(playlist.description, color = MusiflyPalette.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
            MusiflyChipButton("Close", onClick = onCloseDetail)
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconTextChipButton(
                icon = Icons.Rounded.PlayArrow,
                label = "Play",
                onClick = onPlayAll
            )
            if (canEdit) {
                IconTextChipButton(
                    icon = Icons.Rounded.Edit,
                    label = "Edit Playlist",
                    onClick = onEdit
                )
            }
        }

        Text("VISIBILITY", color = MusiflyPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        MusiflyChipRow {
            PlaylistVisibility.entries.forEach { option ->
                MusiflyChipButton(
                    label = option.label,
                    selected = playlist.visibilityValue == option,
                    enabled = isOwner,
                    onClick = { if (isOwner) onVisibilityChange(option) }
                )
            }
        }
        Text(
            if (isOwner) playlist.visibilityValue.description else "Only the owner (${playlist.ownerName}) can change playlist visibility.",
            color = MusiflyPalette.TextSecondary,
            fontSize = 11.sp
        )

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("INVITE LINK", color = MusiflyPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, modifier = Modifier.weight(1f))
            MusiflyChipButton("Copy invite link", onClick = onCopyInviteLink)
        }
        Text(
            "musifly://playlist-invite/${playlist.id}?role=EDITOR",
            color = MusiflyPalette.TextMuted,
            fontSize = 10.sp
        )

        if (myRole == CollaboratorRole.OWNER || myRole == CollaboratorRole.EDITOR) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(60) },
                    label = { Text("Rename playlist") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                MusiflyChipButton("Rename", enabled = renameText.isNotBlank() && renameText != playlist.name) { onRename(renameText) }
            }
        }
        if (isOwner) {
            MusiflyChipButton("Delete playlist", onClick = onDelete)
        }
    }
}

@Composable
private fun AddTrackCard(
    playlist: UserPlaylistEntity,
    libraryTracks: List<LibraryTrackEntity>,
    canEdit: Boolean,
    onAddManualTrack: (String, String, String) -> Unit,
    onAddLibraryTrack: (LibraryTrackEntity) -> Unit
) {
    var title by remember(playlist.id) { mutableStateOf("") }
    var artist by remember(playlist.id) { mutableStateOf("") }
    var url by remember(playlist.id) { mutableStateOf("") }
    var libraryQuery by remember(playlist.id) { mutableStateOf("") }
    val libraryMatches = remember(libraryQuery, libraryTracks) {
        if (libraryQuery.isBlank()) libraryTracks.take(5)
        else libraryTracks.filter {
            it.trackName.contains(libraryQuery, ignoreCase = true) ||
                it.artistNames.contains(libraryQuery, ignoreCase = true)
        }.take(5)
    }

    MusiflyCard(title = "ADD TRACK") {
        if (!canEdit) {
            Text(
                "You have view-only access. Ask the owner for the Editor role to add or reorder tracks.",
                color = MusiflyPalette.TextSecondary,
                fontSize = 12.sp
            )
            return@MusiflyCard
        }
        OutlinedTextField(title, { title = it.take(100) }, label = { Text("Track title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(artist, { artist = it.take(80) }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(url, { url = it.take(400) }, label = { Text("Audio URL (optional)") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Button(
            onClick = {
                onAddManualTrack(title, artist, url)
                title = ""
                artist = ""
                url = ""
            },
            enabled = title.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = MusiflyPalette.Accent, contentColor = MusiflyPalette.Background)
        ) { Text("Add track to playlist", fontWeight = FontWeight.Bold) }

        if (libraryTracks.isNotEmpty()) {
            Text("FROM YOUR LIBRARY", color = MusiflyPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            OutlinedTextField(
                value = libraryQuery,
                onValueChange = { libraryQuery = it.take(60) },
                label = { Text("Search library") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            libraryMatches.forEach { track ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(track.trackName, color = MusiflyPalette.TextPrimary, fontSize = 13.sp)
                        Text(track.artistNames.ifBlank { "Unknown artist" }, color = MusiflyPalette.TextSecondary, fontSize = 11.sp)
                    }
                    MusiflyChipButton("Add", onClick = { onAddLibraryTrack(track) })
                }
            }
            Text(
                "Library tracks don't store an audio URL; they're resolved automatically through NewPipe when played.",
                color = MusiflyPalette.TextMuted,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun CollaboratorsCard(
    playlist: UserPlaylistEntity,
    profile: UserProfile,
    collaborators: List<PlaylistCollaboratorEntity>,
    onInvite: (String, CollaboratorRole) -> Unit,
    onRemoveCollaborator: (String) -> Unit,
    onChangeRole: (String, CollaboratorRole) -> Unit
) {
    val isOwner = playlist.ownerId == profile.userId
    var inviteName by remember(playlist.id) { mutableStateOf("") }
    var inviteRole by remember(playlist.id) { mutableStateOf(CollaboratorRole.EDITOR) }

    MusiflyCard(title = "COLLABORATORS (${collaborators.size})") {
        collaborators.forEach { collaborator ->
            Column(
                Modifier.fillMaxWidth().background(MusiflyPalette.CardAlt, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            collaborator.displayName + if (collaborator.userId == profile.userId) " (you)" else "",
                            color = MusiflyPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "${collaborator.roleValue.label} · ${collaborator.statusValue.name.lowercase()}",
                            color = MusiflyPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    if (isOwner && collaborator.userId != playlist.ownerId) {
                        MusiflyChipButton("Remove", onClick = { onRemoveCollaborator(collaborator.userId) })
                    }
                }
                if (isOwner && collaborator.userId != playlist.ownerId) {
                    MusiflyChipRow {
                        MusiflyChipButton("Editor", selected = collaborator.roleValue == CollaboratorRole.EDITOR) {
                            onChangeRole(collaborator.userId, CollaboratorRole.EDITOR)
                        }
                        MusiflyChipButton("Viewer", selected = collaborator.roleValue == CollaboratorRole.VIEWER) {
                            onChangeRole(collaborator.userId, CollaboratorRole.VIEWER)
                        }
                    }
                }
            }
        }

        if (isOwner) {
            Spacer(Modifier.height(2.dp))
            Text("INVITE A COLLABORATOR", color = MusiflyPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            OutlinedTextField(
                value = inviteName,
                onValueChange = { inviteName = it.take(40) },
                label = { Text("Collaborator display name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            MusiflyChipRow {
                MusiflyChipButton("Editor · can edit tracks", selected = inviteRole == CollaboratorRole.EDITOR) {
                    inviteRole = CollaboratorRole.EDITOR
                }
                MusiflyChipButton("Viewer · read only", selected = inviteRole == CollaboratorRole.VIEWER) {
                    inviteRole = CollaboratorRole.VIEWER
                }
            }
            Button(
                onClick = {
                    onInvite(inviteName, inviteRole)
                    inviteName = ""
                },
                enabled = inviteName.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MusiflyPalette.Accent, contentColor = MusiflyPalette.Background)
            ) { Text("Send invite", fontWeight = FontWeight.Bold) }
        } else {
            Text(
                "Only ${playlist.ownerName} can invite people or change roles. Share the invite link with friends so they can join as an editor.",
                color = MusiflyPalette.TextSecondary,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun IconTextChipButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    val container by animateColorAsState(
        targetValue = when {
            !enabled -> GlassSurfaceHigh.copy(alpha = 0.5f)
            selected -> ChromeSilver
            else -> GlassSurfaceHigh
        },
        label = "iconTextChipContainer"
    )
    val content = when {
        !enabled -> MusiflyPalette.TextMuted
        selected -> ObsidianBlack
        else -> PlatinumWhite
    }
    val border = if (selected) ChromeSilver else GlassOutline
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(36.dp),
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, border),
        shadowElevation = 0.dp
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                color = content,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun JamsTab(
    modifier: Modifier,
    profile: UserProfile,
    jamState: JamUiState,
    discovered: List<DiscoveredJam>,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onHost: (String, PlaylistVisibility) -> Unit,
    onJoinByCode: (String) -> Unit,
    onJoinDiscovered: (DiscoveredJam) -> Unit,
    onLeave: () -> Unit,
    onEnd: () -> Unit,
    onAddTrack: (String, String, String) -> Unit,
    onAddSeed: (JamTrackSeed) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onMoveTrack: (String, Int) -> Unit,
    onCopyJoinCode: (String) -> Unit
) {
    LazyColumn(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        val role = jamState.role
        val snapshot = jamState.snapshot

        if (role == null || snapshot == null) {
            item {
                MusiflyCard(title = "HOST A JAM", subtitle = "A shared listening session. The host controls playback; everyone co-edits the queue and hears the same track.") {
                    var jamTitle by remember { mutableStateOf("") }
                    var visibility by remember { mutableStateOf(PlaylistVisibility.UNLISTED) }
                    OutlinedTextField(
                        value = jamTitle,
                        onValueChange = { jamTitle = it.take(50) },
                        label = { Text("Jam title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("JAM VISIBILITY", color = MusiflyPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    MusiflyChipRow {
                        PlaylistVisibility.entries.forEach { option ->
                            MusiflyChipButton(option.label, selected = option == visibility) { visibility = option }
                        }
                    }
                    Text(
                        "Starts with ${JamSessionManager.DEFAULT_SEEDS.size} sample tracks. Guests on the same Wi-Fi can find it nearby or join with the code.",
                        color = MusiflyPalette.TextMuted,
                        fontSize = 10.sp
                    )
                    Button(
                        onClick = {
                            onHost(jamTitle, visibility)
                            jamTitle = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = MusiflyPalette.Accent, contentColor = MusiflyPalette.Background)
                    ) { Text("Start hosting jam", fontWeight = FontWeight.Bold) }
                }
            }
            item {
                MusiflyCard(title = "JOIN WITH A CODE", subtitle = "Enter the 6-character code shown on the host's phone.") {
                    var code by remember { mutableStateOf("") }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it.filter { ch -> ch.isLetterOrDigit() }.uppercase().take(6) },
                            label = { Text("Jam code") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                onJoinByCode(code)
                                code = ""
                            },
                            enabled = code.length >= 4,
                            colors = ButtonDefaults.buttonColors(containerColor = MusiflyPalette.Accent, contentColor = MusiflyPalette.Background)
                        ) { Text("Join", fontWeight = FontWeight.Bold) }
                    }
                    if (!jamState.message.isBlank()) {
                        Text(jamState.message, color = MusiflyPalette.TextSecondary, fontSize = 11.sp)
                    }
                }
            }
            item {
                MusiflyCard(title = "NEARBY JAMS ON THIS WI-FI", subtitle = "Nearby sessions are discovered with network service discovery.") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MusiflyChipButton("Scan", selected = true, onClick = onStartDiscovery, modifier = Modifier.weight(1f))
                        MusiflyChipButton("Stop", onClick = onStopDiscovery, modifier = Modifier.weight(1f))
                    }
                    if (discovered.isEmpty()) {
                        Text(
                            "No nearby jams found yet. Ask the host to start a jam on the same Wi-Fi network, or join with their code.",
                            color = MusiflyPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                    } else {
                        discovered.forEach { jam ->
                            Row(
                                Modifier.fillMaxWidth().background(MusiflyPalette.CardAlt, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(jam.title.ifBlank { "Musifly Jam" }, color = MusiflyPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text("Hosted by ${jam.hostName.ifBlank { "Listener" }} · code ${jam.joinCode}", color = MusiflyPalette.TextSecondary, fontSize = 11.sp)
                                }
                                MusiflyChipButton("Join", selected = true) { onJoinDiscovered(jam) }
                            }
                        }
                    }
                }
            }
            if (jamState.message.isNotBlank() && role == null) {
                item {
                    MusiflyCard {
                        Text(jamState.message, color = MusiflyPalette.TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        } else {
            val isHost = role == JamRole.HOST
            item {
                JamRoomCard(
                    title = snapshot.session.title,
                    joinCode = snapshot.session.joinCode,
                    hostName = snapshot.session.hostName,
                    visibility = PlaylistVisibility.from(snapshot.session.visibility),
                    isHost = isHost,
                    connectionMessage = jamState.message,
                    onCopyJoinCode = { onCopyJoinCode(snapshot.session.joinCode) },
                    onLeaveOrEnd = { if (isHost) onEnd() else onLeave() }
                )
            }
            item {
                MusiflyCard(title = "PARTICIPANTS (${snapshot.participants.size})") {
                    snapshot.participants.forEach { participant ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    participant.displayName + if (participant.userId == profile.userId) " (you)" else "",
                                    color = MusiflyPalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "${participant.role.lowercase().replaceFirstChar { it.uppercase() }} · ${if (participant.isConnected) "connected" else "disconnected"}",
                                    color = if (participant.isConnected) MusiflyPalette.Accent else MusiflyPalette.TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
            item {
                MusiflyCard(title = "NOW PLAYING", subtitle = if (isHost) "Your playback is broadcast to everyone in the jam." else "You're following the host. Playback controls are host-only.") {
                    val current = snapshot.queue.firstOrNull { it.entryId == snapshot.playback.currentEntryId }
                    Text(
                        current?.let { "${it.title} · ${it.artist.ifBlank { "Unknown artist" }}" } ?: "Queue is empty",
                        color = MusiflyPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (snapshot.playback.isPlaying) "Playing" else "Paused",
                        color = MusiflyPalette.Accent,
                        fontSize = 11.sp
                    )
                    if (!isHost) {
                        Text(
                            "Open the player to see live playback — it syncs to the host automatically. Use the queue below to suggest changes.",
                            color = MusiflyPalette.TextMuted,
                            fontSize = 10.sp
                        )
                    }
                }
            }
            item {
                MusiflyCard(title = "ADD TO JAM QUEUE") {
                    var title by remember(snapshot.session.id) { mutableStateOf("") }
                    var artist by remember(snapshot.session.id) { mutableStateOf("") }
                    var url by remember(snapshot.session.id) { mutableStateOf("") }
                    Text("SAMPLE TRACKS", color = MusiflyPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    JamSessionManager.DEFAULT_SEEDS.chunked(2).forEach { rowSeeds ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowSeeds.forEach { seed ->
                                MusiflyChipButton(seed.title, modifier = Modifier.weight(1f)) { onAddSeed(seed) }
                            }
                        }
                    }
                    OutlinedTextField(title, { title = it.take(100) }, label = { Text("Track title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(artist, { artist = it.take(80) }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(url, { url = it.take(400) }, label = { Text("Stream URL") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = {
                            onAddTrack(title, artist, url)
                            title = ""
                            artist = ""
                            url = ""
                        },
                        enabled = title.isNotBlank() && url.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = MusiflyPalette.Accent, contentColor = MusiflyPalette.Background)
                    ) { Text(if (isHost) "Add to queue" else "Suggest to host", fontWeight = FontWeight.Bold) }
                }
            }
            item { MusiflySectionLabel("Shared queue (${snapshot.queue.size})") }
            if (snapshot.queue.isEmpty()) {
                item {
                    MusiflyCard {
                        Text("The queue is empty. Add a sample track or paste a stream URL.", color = MusiflyPalette.TextSecondary, fontSize = 12.sp)
                    }
                }
            }
            itemsIndexed(snapshot.queue, key = { _, item -> item.entryId }) { index, item ->
                val isCurrent = item.entryId == snapshot.playback.currentEntryId
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (isCurrent) MusiflyPalette.CardAlt else MusiflyPalette.Card, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(if (isCurrent) "▶" else "${index + 1}", color = MusiflyPalette.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = MusiflyPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "${item.artist.ifBlank { "Unknown artist" }} · added by ${item.addedByName}",
                            color = MusiflyPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    MusiflyChipButton("↑", enabled = index > 0, onClick = { onMoveTrack(item.entryId, index - 1) })
                    MusiflyChipButton("↓", enabled = index < snapshot.queue.lastIndex, onClick = { onMoveTrack(item.entryId, index + 1) })
                    MusiflyChipButton("✕", onClick = { onRemoveTrack(item.entryId) })
                }
            }
        }
    }
}

@Composable
private fun JamRoomCard(
    title: String,
    joinCode: String,
    hostName: String,
    visibility: PlaylistVisibility,
    isHost: Boolean,
    connectionMessage: String,
    onCopyJoinCode: () -> Unit,
    onLeaveOrEnd: () -> Unit
) {
    MusiflyCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(if (isHost) "YOU'RE HOSTING" else "YOU'RE LISTENING", color = MusiflyPalette.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(title, color = MusiflyPalette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("Hosted by $hostName · ${visibility.label}", color = MusiflyPalette.TextSecondary, fontSize = 11.sp)
            }
            MusiflyChipButton(if (isHost) "End jam" else "Leave", onClick = onLeaveOrEnd)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("JOIN CODE", color = MusiflyPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(joinCode, color = MusiflyPalette.Accent, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
            }
            MusiflyChipButton("Copy code", onClick = onCopyJoinCode)
        }
        if (connectionMessage.isNotBlank()) {
            Text(connectionMessage, color = MusiflyPalette.TextSecondary, fontSize = 11.sp)
        }
        Text(
            if (isHost) "Share the code or let guests find you on the same Wi-Fi. Open the player to control playback for everyone."
            else "Your player follows the host's playback. Queue changes you make are sent to the host in real time.",
            color = MusiflyPalette.TextMuted,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun ActivityTab(
    modifier: Modifier,
    privacy: PrivacyPreferences,
    feed: List<SocialActivityEntity>,
    onOpenPrivacy: () -> Unit,
    onClear: () -> Unit,
    onDelete: (SocialActivityEntity) -> Unit
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000L)
        }
    }
    val privateActive = privacy.isPrivateActive(now)
    LazyColumn(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            MusiflyCard(title = "PRIVACY STATUS") {
                if (privateActive) {
                    val endsAt = privacy.privateSessionEndsAtEpochMs
                    Text(
                        "Private Listening is on" + (endsAt?.let { " until ${formatClock(it)}" } ?: ""),
                        color = MusiflyPalette.Accent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Playback isn't recorded in your activity feed and jam/collab invites are paused while private mode is active.",
                        color = MusiflyPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    Text("Sharing follows your privacy controls", color = MusiflyPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Now playing: ${privacy.nowPlayingAudience.label} · Playlist activity: ${if (privacy.playlistActivitySharing) "on" else "off"} · Jam activity: ${if (privacy.jamActivitySharing) "on" else "off"}",
                        color = MusiflyPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MusiflyChipButton("Privacy controls", onClick = onOpenPrivacy, modifier = Modifier.weight(1f))
                    MusiflyChipButton("Clear feed", onClick = onClear, modifier = Modifier.weight(1f))
                }
            }
        }
        item {
            MusiflySectionLabel("Activity feed (${feed.size})")
        }
        if (feed.isEmpty()) {
            item {
                MusiflyCard {
                    Text("Nothing here yet", color = MusiflyPalette.TextPrimary, fontWeight = FontWeight.Medium)
                    Text(
                        "Play a song, edit a collaborative playlist, or start a jam. Events appear here according to your privacy settings.",
                        color = MusiflyPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }
        items(feed, key = { it.id }) { event ->
            val typeLabel = ActivityType.entries.firstOrNull { it.name == event.type }?.label ?: event.type
            val audienceLabel = ActivityAudience.entries.firstOrNull { it.name == event.audience }?.label ?: event.audience
            Column(
                Modifier.fillMaxWidth().background(MusiflyPalette.Card, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(typeLabel.uppercase(), color = MusiflyPalette.Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                    Text(
                        "${formatClock(event.createdAtEpochMs)} · ${if (event.shared) "shared with $audienceLabel" else "only you"}",
                        color = MusiflyPalette.TextSecondary,
                        fontSize = 10.sp
                    )
                }
                Text(event.summary, color = MusiflyPalette.TextPrimary, fontSize = 14.sp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("by ${event.actorName} · audience $audienceLabel", color = MusiflyPalette.TextMuted, fontSize = 10.sp)
                    MusiflyChipButton("Remove", onClick = { onDelete(event) })
                }
            }
        }
    }
}

private fun formatClock(epochMs: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
