package com.example.musifly.social

import android.content.Context
import com.example.musifly.data.ActivityType
import com.example.musifly.data.JamDao
import com.example.musifly.data.JamParticipantEntity
import com.example.musifly.data.JamQueueItemEntity
import com.example.musifly.data.JamSessionEntity
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.PlaylistVisibility
import com.google.gson.Gson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.security.SecureRandom
import java.util.UUID

/**
 * Real-time shared listening ("Jams").
 *
 * The host is authoritative for queue/playback and broadcasts snapshots over two transports:
 *  - an in-process loopback bus (multi-profile demo, tests, same-device join), and
 *  - a LAN transport (NSD discovery + TCP sockets) for real multi-device jams.
 *
 * Guests send queue commands to the host; host snapshots carry playback state so listeners
 * can follow along (see [expectedPositionMs]).
 */
class JamSessionManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val gson = Gson()
    private val db: MusiflyDatabase = MusiflyDatabase.get(appContext)
    private val jamDao: JamDao = db.jamDao()
    private val profileRepository = UserProfileRepository.get(appContext)
    private val privacyRepository = PrivacySettingsRepository(appContext)
    private val activityRepository = SocialActivityRepository(db.socialActivityDao(), privacyRepository, profileRepository)
    private val discovery = JamDiscovery(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val lock = Any()

    private val _state = MutableStateFlow(JamUiState())
    val state: StateFlow<JamUiState> = _state.asStateFlow()
    val discoveredJams: StateFlow<List<DiscoveredJam>> = discovery.jams

    private var lanHost: LanJamHost? = null
    private var lanClient: LanJamClient? = null
    private var guestViaLan = false
    private var guestEndpoint: Pair<String, Int>? = null
    private var reconnectJob: Job? = null
    private var leaving = false

    private var hostingSession: JamSessionEntity? = null
    private var participants = mutableListOf<JamParticipantEntity>()
    private var queue = mutableListOf<JamQueueItemEntity>()
    private var playback = JamPlaybackState()
    private var revision = 1L

    private var pendingJoinCode: String? = null
    private var pendingJoinDeferred: CompletableDeferred<JamSnapshot>? = null

    init {
        scope.launch {
            loopbackBus.collect { message -> handleInbound(message) }
        }
        // Sessions cannot survive a process restart because the LAN host does not persist.
        scope.launch {
            runCatching {
                jamDao.endSessionsHostedBy(profileRepository.current().userId, System.currentTimeMillis())
            }
        }
    }

    // region Hosting

    suspend fun hostJam(
        title: String,
        playlistId: String? = null,
        visibility: PlaylistVisibility = PlaylistVisibility.UNLISTED,
        seeds: List<JamTrackSeed> = emptyList(),
        profile: UserProfile = profileRepository.current()
    ): Result<JamSnapshot> = runCatching {
        synchronized(lock) {
            if (_state.value.role != null) throw IllegalStateException("Leave the current jam before hosting a new one.")
        }
        val now = System.currentTimeMillis()
        val session = JamSessionEntity(
            id = UUID.randomUUID().toString(),
            joinCode = generateJoinCode(),
            title = title.trim().ifEmpty { "Musifly Jam" },
            hostId = profile.userId,
            hostName = profile.displayName,
            playlistId = playlistId,
            visibility = visibility.name,
            isActive = true,
            createdAtEpochMs = now
        )
        val chosenSeeds = seeds.ifEmpty { DEFAULT_SEEDS }
        val queueItems = chosenSeeds.mapIndexed { index, seed ->
            JamQueueItemEntity(
                entryId = UUID.randomUUID().toString(),
                jamId = session.id,
                trackId = seed.trackId,
                title = seed.title,
                artist = seed.artist,
                streamUrl = seed.streamUrl,
                position = index,
                addedByUserId = profile.userId,
                addedByName = profile.displayName,
                addedAtEpochMs = now + index
            )
        }
        val hostParticipant = JamParticipantEntity(
            jamId = session.id,
            userId = profile.userId,
            displayName = profile.displayName,
            role = "HOST",
            isConnected = true,
            joinedAtEpochMs = now
        )
        val initialPlayback = JamPlaybackState(
            currentEntryId = queueItems.firstOrNull()?.entryId,
            isPlaying = false,
            positionMs = 0L,
            updatedAtEpochMs = now,
            hostId = profile.userId
        )
        val snapshot = JamSnapshot(session, listOf(hostParticipant), queueItems, initialPlayback, revision = 1L)
        synchronized(lock) {
            hostingSession = session
            participants = mutableListOf(hostParticipant)
            queue = queueItems.toMutableList()
            playback = initialPlayback
            revision = 1L
            leaving = false
            _state.value = JamUiState(
                role = JamRole.HOST,
                snapshot = snapshot,
                connection = JamConnectionState.HOSTING,
                message = "Jam live. Share code ${session.joinCode}."
            )
        }
        persistSnapshot(session, participants.toList(), queue.toList())
        activityRepository.recordJamActivity(
            ActivityType.JAM_STARTED,
            "${profile.displayName} started the jam \"${session.title}\"",
            session.id,
            PlaylistVisibility.from(session.visibility),
            profile,
            now
        )
        val server = LanJamHost(
            context = appContext,
            session = session,
            gson = gson,
            onMessage = { message -> handleInbound(message) },
            onPeerDisconnected = { senderId -> handlePeerLeft(senderId) },
            onLog = { log ->
                // Surface transport warnings without hiding the join code.
                val current = _state.value
                if (current.role == JamRole.HOST) {
                    _state.value = current.copy(
                        message = "Jam live. Share code ${session.joinCode}. $log"
                    )
                }
            }
        )
        val started = server.start(scope)
        synchronized(lock) { if (started) lanHost = server else server.stop() }
        synchronized(lock) { buildSnapshotLocked(session) }
    }

    /** Called by the playback service whenever the host's player state changes. */
    fun publishHostPlayback(currentEntryId: String?, isPlaying: Boolean, positionMs: Long) {
        val snapshot: JamSnapshot
        synchronized(lock) {
            val session = hostingSession ?: return
            if (_state.value.role != JamRole.HOST) return
            val now = System.currentTimeMillis()
            val updated = JamPlaybackState(
                currentEntryId = currentEntryId,
                isPlaying = isPlaying,
                positionMs = positionMs.coerceAtLeast(0L),
                updatedAtEpochMs = now,
                hostId = session.hostId
            )
            if (updated.currentEntryId == playback.currentEntryId &&
                updated.isPlaying == playback.isPlaying &&
                kotlin.math.abs(updated.positionMs - playback.positionMs) < 250L
            ) return
            playback = updated
            revision += 1L
            snapshot = buildSnapshotLocked(session)
            _state.value = _state.value.copy(snapshot = snapshot, connection = JamConnectionState.HOSTING)
        }
        broadcastSnapshot(snapshot, lanOnly = false)
    }

    suspend fun endJam() {
        val session: JamSessionEntity?
        val participantsCopy: List<JamParticipantEntity>
        synchronized(lock) {
            session = hostingSession
            participantsCopy = participants.toList()
            leaving = true
        }
        if (session == null) {
            _state.value = JamUiState()
            return
        }
        val endedAt = System.currentTimeMillis()
        val endedMessage = JamWireMessage(
            type = JamWireMessage.TYPE_SESSION_ENDED,
            senderId = session.hostId,
            senderName = session.hostName,
            jamId = session.id,
            joinCode = session.joinCode
        )
        loopbackBus.tryEmit(endedMessage)
        val server = synchronized(lock) { lanHost.also { lanHost = null } }
        server?.broadcast(endedMessage)
        server?.stop()
        synchronized(lock) {
            hostingSession = null
            participants = mutableListOf()
            queue = mutableListOf()
            playback = JamPlaybackState()
            revision = 1L
            leaving = false
            _state.value = JamUiState(message = "Jam ended.")
        }
        persistScope.launch {
            runCatching {
                jamDao.upsertSession(session.copy(isActive = false, endedAtEpochMs = endedAt))
                participantsCopy.forEach { jamDao.upsertParticipant(it.copy(isConnected = false)) }
            }
        }
        activityRepository.recordJamActivity(
            ActivityType.JAM_ENDED,
            "${session.hostName} ended the jam \"${session.title}\"",
            session.id,
            PlaylistVisibility.from(session.visibility),
            UserProfile(session.hostId, session.hostName),
            endedAt
        )
    }

    // endregion

    // region Guest / joining

    /** Joins a jam using its 6-character join code (LAN discovery or local loopback). */
    suspend fun joinJamByCode(rawCode: String, profile: UserProfile = profileRepository.current()): Result<JamSnapshot> = runCatching {
        val code = rawCode.trim().uppercase()
        if (code.length < 4) throw IllegalArgumentException("Enter the jam code shared by the host.")
        if (_state.value.role != null) throw IllegalStateException("Leave your current jam first.")
        val privacy = privacyRepository.current()
        if (!PrivacyPolicy.canAcceptJamInvite(privacy)) {
            throw IllegalStateException(
                if (privacy.isPrivateActive()) "Turn off Private Listening to join a jam."
                else "Jam invites are turned off in Privacy settings."
            )
        }
        val discovered = discoveredJams.value.firstOrNull { it.joinCode.equals(code, ignoreCase = true) }
        if (discovered != null) {
            joinLanJam(discovered, profile)
        } else {
            attemptJoin(profile, code, viaLan = false, endpoint = null, timeoutMs = LOOPBACK_JOIN_TIMEOUT_MS)
        }
    }

    suspend fun joinDiscoveredJam(jam: DiscoveredJam, profile: UserProfile = profileRepository.current()): Result<JamSnapshot> = runCatching {
        if (_state.value.role != null) throw IllegalStateException("Leave your current jam first.")
        val privacy = privacyRepository.current()
        if (!PrivacyPolicy.canAcceptJamInvite(privacy)) {
            throw IllegalStateException(
                if (privacy.isPrivateActive()) "Turn off Private Listening to join a jam."
                else "Jam invites are turned off in Privacy settings."
            )
        }
        joinLanJam(jam, profile)
    }

    private suspend fun joinLanJam(jam: DiscoveredJam, profile: UserProfile): JamSnapshot =
        attemptJoin(
            profile = profile,
            code = jam.joinCode.uppercase(),
            viaLan = true,
            endpoint = jam.host to jam.port,
            timeoutMs = LAN_JOIN_TIMEOUT_MS
        )

    private suspend fun attemptJoin(
        profile: UserProfile,
        code: String,
        viaLan: Boolean,
        endpoint: Pair<String, Int>?,
        timeoutMs: Long
    ): JamSnapshot {
        val deferred = CompletableDeferred<JamSnapshot>()
        synchronized(lock) {
            pendingJoinCode = code
            pendingJoinDeferred = deferred
            guestViaLan = viaLan
            leaving = false
        }
        _state.value = JamUiState(
            role = null,
            snapshot = null,
            connection = JamConnectionState.CONNECTING,
            message = if (viaLan) "Connecting to jam…" else "Looking for jam $code…"
        )
        try {
            if (viaLan && endpoint != null) {
                val client = LanJamClient(
                    gson = gson,
                    onMessage = { message -> handleInbound(message) },
                    onClosed = { reason -> handleGuestTransportClosed(reason) }
                )
                val connected = client.connect(scope, endpoint.first, endpoint.second)
                if (!connected) {
                    throw IllegalStateException("Could not reach the jam host at ${endpoint.first}:${endpoint.second}.")
                }
                synchronized(lock) {
                    lanClient = client
                    guestEndpoint = endpoint
                }
            }
            val joinMessage = JamWireMessage(
                type = JamWireMessage.TYPE_JOIN_REQUEST,
                senderId = profile.userId,
                senderName = profile.displayName,
                joinCode = code
            )
            val sent = if (viaLan) {
                synchronized(lock) { lanClient }?.send(joinMessage) == true
            } else {
                loopbackBus.tryEmit(joinMessage)
            }
            if (!sent) throw IllegalStateException("Could not send the join request.")
            val snapshot = withTimeoutOrNull(timeoutMs) { deferred.await() }
            if (snapshot == null) {
                throw IllegalStateException(
                    if (viaLan) "The jam host did not respond."
                    else "No live jam found for code $code. Check the code or find nearby jams on the same Wi-Fi."
                )
            }
            return snapshot
        } catch (error: Exception) {
            val shouldCleanup = synchronized(lock) {
                if (pendingJoinDeferred === deferred) {
                    pendingJoinDeferred = null
                    pendingJoinCode = null
                }
                _state.value.role != JamRole.GUEST
            }
            if (shouldCleanup) {
                val client = synchronized(lock) { lanClient.also { lanClient = null } }
                client?.close()
                synchronized(lock) { guestEndpoint = null }
                _state.value = JamUiState(connection = JamConnectionState.DISCONNECTED, message = error.message ?: "Could not join jam.")
            }
            throw error
        }
    }

    suspend fun leaveJam() {
        when (_state.value.role) {
            JamRole.HOST -> endJam()
            JamRole.GUEST -> leaveGuest()
            null -> _state.value = JamUiState()
        }
    }

    private suspend fun leaveGuest() {
        val current = _state.value
        val session = current.snapshot?.session
        val profile = profileRepository.current()
        synchronized(lock) { leaving = true; reconnectJob?.cancel(); reconnectJob = null }
        if (session != null) {
            val leaveMessage = JamWireMessage(
                type = JamWireMessage.TYPE_LEAVE,
                senderId = profile.userId,
                senderName = profile.displayName,
                jamId = session.id
            )
            sendGuestMessage(leaveMessage)
        }
        val client = synchronized(lock) { lanClient.also { lanClient = null } }
        client?.close()
        synchronized(lock) {
            pendingJoinCode = null
            pendingJoinDeferred?.cancel()
            pendingJoinDeferred = null
            guestEndpoint = null
            leaving = false
            _state.value = JamUiState(message = "Left the jam.")
        }
    }

    private fun handleGuestTransportClosed(reason: String?) {
        val current = _state.value
        if (current.role != JamRole.GUEST || leaving || !guestViaLan) return
        if (reconnectJob?.isActive == true) return
        _state.value = current.copy(
            connection = JamConnectionState.RECONNECTING,
            message = "Connection to the jam was interrupted. Reconnecting…"
        )
        reconnectJob = scope.launch {
            val endpoint = synchronized(lock) { guestEndpoint } ?: run {
                finishGuest("Connection to the jam was lost.")
                return@launch
            }
            repeat(3) { attempt ->
                delay(1_500L * (attempt + 1))
                if (_state.value.role != JamRole.GUEST || leaving) return@launch
                synchronized(lock) { lanClient }?.close()
                val newClient = LanJamClient(
                    gson = gson,
                    onMessage = { message -> handleInbound(message) },
                    onClosed = { r -> handleGuestTransportClosed(r) }
                )
                if (newClient.connect(scope, endpoint.first, endpoint.second)) {
                    synchronized(lock) { lanClient = newClient }
                    val snapshot = _state.value.snapshot ?: run {
                        newClient.close()
                        finishGuest("Connection to the jam was lost.")
                        return@launch
                    }
                    val profile = profileRepository.current()
                    val rejoin = JamWireMessage(
                        type = JamWireMessage.TYPE_JOIN_REQUEST,
                        senderId = profile.userId,
                        senderName = profile.displayName,
                        jamId = snapshot.session.id,
                        joinCode = snapshot.session.joinCode
                    )
                    if (newClient.send(rejoin)) {
                        // The host will broadcast a fresh snapshot; connection becomes CONNECTED there.
                        return@launch
                    }
                    newClient.close()
                }
            }
            finishGuest("Could not reconnect to the jam.")
        }
    }

    private fun finishGuest(message: String) {
        val client = synchronized(lock) { lanClient.also { lanClient = null } }
        client?.close()
        synchronized(lock) {
            reconnectJob?.cancel()
            reconnectJob = null
            pendingJoinCode = null
            pendingJoinDeferred = null
            guestEndpoint = null
            guestViaLan = false
            _state.value = JamUiState(connection = JamConnectionState.DISCONNECTED, message = message)
        }
    }

    private fun finishGuestAsHostEnded() {
        finishGuest("The host ended the jam.")
    }

    // endregion

    // region Queue operations (host applies locally, guests send commands)

    fun requestAddTrack(title: String, artist: String, streamUrl: String, trackId: String? = null): Boolean {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return false
        val profile = profileRepository.current()
        return when (_state.value.role) {
            JamRole.HOST -> {
                hostAddTrack(profile.userId, profile.displayName, trackId, cleanTitle, artist.trim(), streamUrl.trim())
                true
            }
            JamRole.GUEST -> sendGuestCommand(
                JamCommand(
                    action = JamCommand.ACTION_ADD_TRACK,
                    trackId = trackId,
                    title = cleanTitle,
                    artist = artist.trim(),
                    streamUrl = streamUrl.trim()
                )
            )
            null -> false
        }
    }

    fun requestRemoveTrack(entryId: String): Boolean {
        val profile = profileRepository.current()
        return when (_state.value.role) {
            JamRole.HOST -> {
                hostRemoveTrack(entryId, profile.userId)
                true
            }
            JamRole.GUEST -> sendGuestCommand(JamCommand(action = JamCommand.ACTION_REMOVE_TRACK, entryId = entryId))
            null -> false
        }
    }

    fun requestMoveTrack(entryId: String, toIndex: Int): Boolean {
        return when (_state.value.role) {
            JamRole.HOST -> {
                hostMoveTrack(entryId, toIndex)
                true
            }
            JamRole.GUEST -> sendGuestCommand(
                JamCommand(action = JamCommand.ACTION_MOVE_TRACK, entryId = entryId, toIndex = toIndex)
            )
            null -> false
        }
    }

    private fun hostAddTrack(
        userId: String,
        userName: String,
        trackId: String?,
        title: String,
        artist: String,
        streamUrl: String
    ) {
        val snapshot: JamSnapshot
        val session: JamSessionEntity
        val participantsCopy: List<JamParticipantEntity>
        val queueCopy: List<JamQueueItemEntity>
        synchronized(lock) {
            val activeSession = hostingSession ?: return
            if (_state.value.role != JamRole.HOST) return
            val now = System.currentTimeMillis()
            val item = JamQueueItemEntity(
                entryId = UUID.randomUUID().toString(),
                jamId = activeSession.id,
                trackId = trackId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                title = title,
                artist = artist,
                streamUrl = streamUrl,
                position = queue.size,
                addedByUserId = userId,
                addedByName = userName,
                addedAtEpochMs = now
            )
            queue.add(item)
            if (playback.currentEntryId == null) {
                playback = playback.copy(currentEntryId = item.entryId, updatedAtEpochMs = now)
            }
            revision += 1L
            snapshot = buildSnapshotLocked(activeSession)
            session = activeSession
            participantsCopy = participants.toList()
            queueCopy = queue.toList()
            _state.value = _state.value.copy(snapshot = snapshot)
        }
        broadcastSnapshot(snapshot)
        persistSnapshot(session, participantsCopy, queueCopy)
    }

    private fun hostRemoveTrack(entryId: String, actorId: String) {
        val snapshot: JamSnapshot
        val session: JamSessionEntity
        val participantsCopy: List<JamParticipantEntity>
        val queueCopy: List<JamQueueItemEntity>
        synchronized(lock) {
            val activeSession = hostingSession ?: return
            val index = queue.indexOfFirst { it.entryId == entryId }
            if (index < 0) return
            queue.removeAt(index)
            reindexQueueLocked()
            if (playback.currentEntryId == entryId) {
                val next = queue.getOrNull(index.coerceAtMost(queue.lastIndex))
                playback = playback.copy(
                    currentEntryId = next?.entryId,
                    positionMs = 0L,
                    isPlaying = if (next == null) false else playback.isPlaying,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            }
            revision += 1L
            snapshot = buildSnapshotLocked(activeSession)
            session = activeSession
            participantsCopy = participants.toList()
            queueCopy = queue.toList()
            _state.value = _state.value.copy(snapshot = snapshot)
        }
        broadcastSnapshot(snapshot)
        persistSnapshot(session, participantsCopy, queueCopy)
    }

    private fun hostMoveTrack(entryId: String, toIndex: Int) {
        val snapshot: JamSnapshot
        val session: JamSessionEntity
        val participantsCopy: List<JamParticipantEntity>
        val queueCopy: List<JamQueueItemEntity>
        synchronized(lock) {
            val activeSession = hostingSession ?: return
            val fromIndex = queue.indexOfFirst { it.entryId == entryId }
            if (fromIndex < 0) return
            val target = toIndex.coerceIn(0, queue.lastIndex)
            if (fromIndex == target) return
            val moved = queue.removeAt(fromIndex)
            queue.add(target, moved)
            reindexQueueLocked()
            revision += 1L
            snapshot = buildSnapshotLocked(activeSession)
            session = activeSession
            participantsCopy = participants.toList()
            queueCopy = queue.toList()
            _state.value = _state.value.copy(snapshot = snapshot)
        }
        broadcastSnapshot(snapshot)
        persistSnapshot(session, participantsCopy, queueCopy)
    }

    private fun reindexQueueLocked() {
        queue.sortBy { it.position }
        for (index in queue.indices) {
            val item = queue[index]
            if (item.position != index) queue[index] = item.copy(position = index)
        }
    }

    private fun sendGuestCommand(command: JamCommand): Boolean {
        val current = _state.value
        val session = current.snapshot?.session ?: return false
        val profile = profileRepository.current()
        val message = JamWireMessage(
            type = JamWireMessage.TYPE_COMMAND,
            senderId = profile.userId,
            senderName = profile.displayName,
            jamId = session.id,
            payload = gson.toJson(command)
        )
        val sent = sendGuestMessage(message)
        if (!sent) {
            _state.value = current.copy(message = "Could not reach the jam host.")
        }
        return sent
    }

    private fun sendGuestMessage(message: JamWireMessage): Boolean {
        return if (guestViaLan) {
            synchronized(lock) { lanClient }?.send(message) == true
        } else {
            loopbackBus.tryEmit(message)
        }
    }

    // endregion

    // region Inbound protocol handling

    private fun handleInbound(message: JamWireMessage) {
        val current = _state.value
        when (current.role) {
            JamRole.HOST -> handleHostInbound(message)
            JamRole.GUEST -> handleGuestInbound(message, current)
            null -> {
                if (message.type == JamWireMessage.TYPE_SNAPSHOT) {
                    val pendingCode = synchronized(lock) { pendingJoinCode } ?: return
                    val snapshot = parseSnapshot(message.payload) ?: return
                    if (snapshot.session.joinCode.equals(pendingCode, ignoreCase = true)) {
                        completePendingJoin(snapshot)
                    }
                }
            }
        }
    }

    private fun handleHostInbound(message: JamWireMessage) {
        val session = synchronized(lock) { hostingSession } ?: return
        if (message.senderId.isBlank() || message.senderId == session.hostId) return
        when (message.type) {
            JamWireMessage.TYPE_JOIN_REQUEST -> {
                if (message.joinCode.equals(session.joinCode, ignoreCase = true)) {
                    handleJoinRequest(message, session)
                }
            }
            JamWireMessage.TYPE_COMMAND -> if (message.jamId == session.id) {
                handleGuestCommand(message, session)
            }
            JamWireMessage.TYPE_LEAVE -> if (message.jamId == session.id) {
                handlePeerLeft(message.senderId)
            }
        }
    }

    private fun handleGuestInbound(message: JamWireMessage, current: JamUiState) {
        val jamId = current.snapshot?.session?.id ?: return
        when (message.type) {
            JamWireMessage.TYPE_SNAPSHOT -> {
                if (message.senderId == profileRepository.current().userId) return
                val snapshot = parseSnapshot(message.payload) ?: return
                if (snapshot.session.id != jamId) return
                handleGuestSnapshot(snapshot)
            }
            JamWireMessage.TYPE_SESSION_ENDED -> {
                if (message.jamId == jamId) finishGuestAsHostEnded()
            }
        }
    }

    private fun handleJoinRequest(message: JamWireMessage, session: JamSessionEntity) {
        val snapshot: JamSnapshot
        val sessionCopy: JamSessionEntity
        val participantsCopy: List<JamParticipantEntity>
        val queueCopy: List<JamQueueItemEntity>
        val isNewJoin: Boolean
        synchronized(lock) {
            val active = hostingSession ?: return
            if (!active.isActive) return
            val now = System.currentTimeMillis()
            val existingIndex = participants.indexOfFirst { it.userId == message.senderId }
            isNewJoin = existingIndex < 0
            val displayName = message.senderName.trim().ifBlank { "Guest" }.take(40)
            if (existingIndex >= 0) {
                participants[existingIndex] = participants[existingIndex].copy(displayName = displayName, isConnected = true)
            } else {
                participants.add(
                    JamParticipantEntity(
                        jamId = active.id,
                        userId = message.senderId,
                        displayName = displayName,
                        role = "GUEST",
                        isConnected = true,
                        joinedAtEpochMs = now
                    )
                )
            }
            revision += 1L
            snapshot = buildSnapshotLocked(active)
            sessionCopy = active
            participantsCopy = participants.toList()
            queueCopy = queue.toList()
            _state.value = _state.value.copy(snapshot = snapshot)
        }
        broadcastSnapshot(snapshot)
        persistSnapshot(sessionCopy, participantsCopy, queueCopy)
        if (isNewJoin) {
            scope.launch {
                runCatching {
                    activityRepository.recordJamActivity(
                        ActivityType.JAM_JOINED,
                        "${message.senderName.ifBlank { "A guest" }} joined the jam \"${session.title}\"",
                        session.id,
                        PlaylistVisibility.from(session.visibility),
                        UserProfile(message.senderId, message.senderName.ifBlank { "Guest" }),
                        System.currentTimeMillis()
                    )
                }
            }
        }
    }

    private fun handleGuestCommand(message: JamWireMessage, session: JamSessionEntity) {
        val participant = synchronized(lock) { participants.firstOrNull { it.userId == message.senderId } }
        if (participant == null || !participant.isConnected) {
            // Unknown guest: ask it to identify itself again.
            return
        }
        val command = runCatching { gson.fromJson(message.payload, JamCommand::class.java) }.getOrNull() ?: return
        when (command.action) {
            JamCommand.ACTION_ADD_TRACK -> {
                val title = command.title?.trim().orEmpty()
                if (title.isEmpty()) return
                hostAddTrack(
                    userId = message.senderId,
                    userName = message.senderName.trim().ifBlank { participant.displayName },
                    trackId = command.trackId,
                    title = title.take(160),
                    artist = command.artist?.trim().orEmpty().take(120),
                    streamUrl = command.streamUrl?.trim().orEmpty()
                )
            }
            JamCommand.ACTION_REMOVE_TRACK -> command.entryId?.let { hostRemoveTrack(it, message.senderId) }
            JamCommand.ACTION_MOVE_TRACK -> {
                val entryId = command.entryId ?: return
                val toIndex = command.toIndex ?: return
                hostMoveTrack(entryId, toIndex)
            }
            JamCommand.ACTION_LEAVE -> handlePeerLeft(message.senderId)
            // Playback transport is host-authoritative; guest play/pause/seek requests are ignored.
            JamCommand.ACTION_PLAY_PAUSE, JamCommand.ACTION_SEEK -> Unit
        }
    }

    private fun handlePeerLeft(senderId: String) {
        val snapshot: JamSnapshot
        val session: JamSessionEntity
        val participantsCopy: List<JamParticipantEntity>
        val queueCopy: List<JamQueueItemEntity>
        synchronized(lock) {
            val active = hostingSession ?: return
            val index = participants.indexOfFirst { it.userId == senderId && it.role != "HOST" }
            if (index < 0) return
            if (!participants[index].isConnected) return
            participants[index] = participants[index].copy(isConnected = false)
            revision += 1L
            snapshot = buildSnapshotLocked(active)
            session = active
            participantsCopy = participants.toList()
            queueCopy = queue.toList()
            _state.value = _state.value.copy(snapshot = snapshot)
        }
        broadcastSnapshot(snapshot)
        persistSnapshot(session, participantsCopy, queueCopy)
    }

    private fun completePendingJoin(snapshot: JamSnapshot) {
        val deferred: CompletableDeferred<JamSnapshot>?
        synchronized(lock) {
            val code = pendingJoinCode ?: return
            if (!snapshot.session.joinCode.equals(code, ignoreCase = true)) return
            deferred = pendingJoinDeferred
            pendingJoinDeferred = null
            pendingJoinCode = null
            leaving = false
            _state.value = JamUiState(
                role = JamRole.GUEST,
                snapshot = snapshot,
                connection = JamConnectionState.CONNECTED,
                message = "Joined \"${snapshot.session.title}\" · following ${snapshot.session.hostName}."
            )
        }
        deferred?.complete(snapshot)
    }

    private fun handleGuestSnapshot(snapshot: JamSnapshot) {
        if (!snapshot.session.isActive) {
            finishGuestAsHostEnded()
            return
        }
        val current = _state.value
        _state.value = current.copy(
            role = JamRole.GUEST,
            snapshot = snapshot,
            connection = JamConnectionState.CONNECTED,
            message = if (current.connection == JamConnectionState.CONNECTED) {
                current.message
            } else {
                "Joined \"${snapshot.session.title}\" · following ${snapshot.session.hostName}."
            }
        )
    }

    private fun parseSnapshot(payload: String?): JamSnapshot? {
        if (payload.isNullOrBlank()) return null
        return runCatching { gson.fromJson(payload, JamSnapshot::class.java) }.getOrNull()
    }

    private fun buildSnapshotLocked(session: JamSessionEntity): JamSnapshot = JamSnapshot(
        session = session,
        participants = participants.toList(),
        queue = queue.toList(),
        playback = playback,
        revision = revision
    )

    private fun broadcastSnapshot(snapshot: JamSnapshot, lanOnly: Boolean = false) {
        val message = JamWireMessage(
            type = JamWireMessage.TYPE_SNAPSHOT,
            senderId = snapshot.session.hostId,
            senderName = snapshot.session.hostName,
            jamId = snapshot.session.id,
            joinCode = snapshot.session.joinCode,
            payload = gson.toJson(snapshot)
        )
        if (!lanOnly) loopbackBus.tryEmit(message)
        synchronized(lock) { lanHost }?.broadcast(message)
    }

    private fun persistSnapshot(session: JamSessionEntity, participants: List<JamParticipantEntity>, queue: List<JamQueueItemEntity>) {
        persistScope.launch {
            runCatching {
                jamDao.upsertSession(session)
                participants.forEach { jamDao.upsertParticipant(it) }
                jamDao.deleteQueue(session.id)
                jamDao.upsertQueue(queue)
            }
        }
    }

    // endregion

    // region Discovery

    fun startDiscovery() = discovery.start()

    fun stopDiscovery() = discovery.stop()

    // endregion

    private fun generateJoinCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = SecureRandom()
        return (1..6).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    companion object {
        private const val LOOPBACK_JOIN_TIMEOUT_MS = 2_500L
        private const val LAN_JOIN_TIMEOUT_MS = 6_000L

        val DEFAULT_SEEDS: List<JamTrackSeed> = listOf(
            JamTrackSeed("soundhelix-1", "SoundHelix Song 1", "SoundHelix", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"),
            JamTrackSeed("soundhelix-2", "SoundHelix Song 2", "SoundHelix", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-2.mp3"),
            JamTrackSeed("soundhelix-3", "SoundHelix Song 3", "SoundHelix", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-3.mp3"),
            JamTrackSeed("soundhelix-4", "SoundHelix Song 4", "SoundHelix", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-4.mp3")
        )

        /** Shared in-process bus used for local multi-profile jams and unit tests. */
        private val loopbackBus = MutableSharedFlow<JamWireMessage>(extraBufferCapacity = 256)

        @Volatile private var instance: JamSessionManager? = null

        fun get(context: Context): JamSessionManager = instance ?: synchronized(this) {
            instance ?: JamSessionManager(context.applicationContext).also { instance = it }
        }
    }
}
