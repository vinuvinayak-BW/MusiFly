package com.example.musifly.devices

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadOptions
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.CastState
import com.google.android.gms.cast.framework.CastStateListener
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

enum class SpeakerEndpointType(val label: String) {
    CAST("Cast"),
    CONNECT("Musifly Connect"),
    BLUETOOTH("Bluetooth / wired"),
    PHONE("This phone")
}

data class SpeakerEndpoint(
    val id: String,
    val name: String,
    val type: SpeakerEndpointType,
    val detail: String,
    val isSelected: Boolean = false
)

data class SpeakerConnectState(
    val castAvailable: Boolean = false,
    val castStateLabel: String = "Unavailable",
    val connectDiscoveryActive: Boolean = false,
    val endpoints: List<SpeakerEndpoint> = emptyList(),
    val activeEndpointId: String = PHONE_ENDPOINT_ID,
    val activeEndpointName: String = "This phone",
    val message: String = "",
    val lastSyncedTrack: String = ""
) {
    companion object {
        const val PHONE_ENDPOINT_ID = "phone"
    }
}

/**
 * Smart speaker support:
 *  - Cast: discovers Cast routes through the Cast SDK + MediaRouter and mirrors now-playing
 *    state to the active Cast session using RemoteMediaClient.
 *  - Musifly Connect: discovers speakers advertising `_musifly-connect._tcp.` over NSD and sends
 *    JSON playback commands to `http://host:port/command`.
 *  - Local audio outputs (Bluetooth, wired, USB) are listed so users can see where audio goes.
 */
class SpeakerConnectManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(SpeakerConnectState())
    val state: StateFlow<SpeakerConnectState> = _state.asStateFlow()
    val discoveredConnectSpeakers: StateFlow<List<ConnectSpeaker>> get() = _connectSpeakers

    private val _connectSpeakers = MutableStateFlow<List<ConnectSpeaker>>(emptyList())

    private var castContext: CastContext? = null
    private var mediaRouter: MediaRouter? = null
    private var routeSelector: MediaRouteSelector? = null
    private var castRoutes: List<MediaRouter.RouteInfo> = emptyList()
    private val nsdManager: NsdManager? = appContext.getSystemService(NsdManager::class.java)
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var discoveryActive = false

    private var lastLocalSnapshot: LocalPlaybackSnapshot? = null
    private var lastCastUrl: String? = null
    private var lastCastPlaying: Boolean? = null
    private var lastConnectKey: String? = null

    data class LocalPlaybackSnapshot(
        val mediaId: String,
        val title: String,
        val artist: String,
        val streamUrl: String,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long
    )

    private val castStateListener = CastStateListener { state -> onCastStateChanged(state) }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(session: CastSession, sessionId: String) {
            onCastSessionChanged(session)
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            onCastSessionChanged(session)
        }

        override fun onSessionEnded(session: CastSession, error: Int) {
            if (_state.value.activeEndpointId != SpeakerConnectState.PHONE_ENDPOINT_ID) {
                lastCastUrl = null
                lastCastPlaying = null
                _state.value = _state.value.copy(
                    activeEndpointId = SpeakerConnectState.PHONE_ENDPOINT_ID,
                    activeEndpointName = "This phone",
                    message = "Cast session ended. Playing on this phone."
                )
                rebuildEndpoints()
            }
        }

        override fun onSessionStarting(session: CastSession) {
            _state.value = _state.value.copy(message = "Connecting to Cast device…")
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            _state.value = _state.value.copy(message = "Could not start the Cast session (error $error).")
            rebuildEndpoints()
        }

        override fun onSessionEnding(session: CastSession) = Unit
        override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            _state.value = _state.value.copy(message = "Could not resume the Cast session (error $error).")
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
    }

    private val routeCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshCastRoutes(router)
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshCastRoutes(router)
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshCastRoutes(router)
        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refreshCastRoutes(router)
        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refreshCastRoutes(router)
    }

    init {
        initializeCast()
        rebuildEndpoints()
    }

    private fun initializeCast() {
        castContext = runCatching { CastContext.getSharedInstance(appContext) }.getOrNull()
        val context = castContext
        if (context == null) {
            _state.value = _state.value.copy(
                castAvailable = false,
                castStateLabel = "Cast unavailable (Google Play services required)",
                message = "Cast is not available on this device. Musifly Connect and Bluetooth speakers still work."
            )
            return
        }
        context.addCastStateListener(castStateListener)
        context.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
        val receiverId = runCatching {
            appContext.getString(com.example.musifly.R.string.cast_receiver_application_id)
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
        val selector = MediaRouteSelector.Builder()
            .addControlCategory(CastMediaControlIntent.categoryForCast(receiverId))
            .build()
        routeSelector = selector
        val router = MediaRouter.getInstance(appContext)
        mediaRouter = router
        router.addCallback(selector, routeCallback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        refreshCastRoutes(router)
        onCastStateChanged(context.castState)
    }

    private fun onCastStateChanged(castState: Int) {
        val label = when (castState) {
            CastState.CONNECTED -> "Connected"
            CastState.CONNECTING -> "Connecting"
            CastState.NOT_CONNECTED -> "Ready"
            CastState.NO_DEVICES_AVAILABLE -> "No Cast devices found"
            else -> "Unavailable"
        }
        _state.value = _state.value.copy(castAvailable = true, castStateLabel = label)
    }

    private fun refreshCastRoutes(router: MediaRouter) {
        val selector = routeSelector ?: return
        castRoutes = router.routes.filter { route -> route.matchesSelector(selector) && route.playbackType == MediaRouter.RouteInfo.PLAYBACK_TYPE_REMOTE }
        rebuildEndpoints()
    }

    private fun rebuildEndpoints() {
        val endpoints = mutableListOf<SpeakerEndpoint>()
        val activeId = _state.value.activeEndpointId

        endpoints += SpeakerEndpoint(
            id = SpeakerConnectState.PHONE_ENDPOINT_ID,
            name = "This phone",
            type = SpeakerEndpointType.PHONE,
            detail = "Local speaker or headphones",
            isSelected = activeId == SpeakerConnectState.PHONE_ENDPOINT_ID
        )
        castRoutes.forEach { route ->
            val selected = activeId == route.id || route.isSelected
            endpoints += SpeakerEndpoint(
                id = route.id,
                name = route.name,
                type = SpeakerEndpointType.CAST,
                detail = "Cast · ${_state.value.castStateLabel}",
                isSelected = selected
            )
        }
        _connectSpeakers.value.forEach { speaker ->
            val id = connectEndpointId(speaker)
            endpoints += SpeakerEndpoint(
                id = id,
                name = speaker.name,
                type = SpeakerEndpointType.CONNECT,
                detail = "Musifly Connect · ${speaker.host}:${speaker.port}",
                isSelected = activeId == id
            )
        }
        localAudioOutputs().forEach { output ->
            endpoints += SpeakerEndpoint(
                id = output.first,
                name = output.second,
                type = SpeakerEndpointType.BLUETOOTH,
                detail = "System audio output",
                isSelected = activeId == output.first
            )
        }
        val activeName = endpoints.firstOrNull { it.isSelected }?.name ?: "This phone"
        _state.value = _state.value.copy(
            endpoints = endpoints,
            connectDiscoveryActive = discoveryActive,
            activeEndpointName = activeName
        )
    }

    private fun localAudioOutputs(): List<Pair<String, String>> {
        val audioManager = appContext.getSystemService(AudioManager::class.java) ?: return emptyList()
        val relevantTypes = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
            AudioDeviceInfo.TYPE_AUX_LINE
        )
        return runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .filter { it.type in relevantTypes }
                .mapNotNull { device ->
                    val name = device.productName?.toString()?.trim().orEmpty().ifBlank { return@mapNotNull null }
                    "output:${device.id}" to name
                }
                .distinctBy { it.second }
        }.getOrDefault(emptyList())
    }

    // region Cast/speaker selection

    fun selectEndpoint(endpointId: String) {
        val endpoint = _state.value.endpoints.firstOrNull { it.id == endpointId }
        if (endpoint == null) {
            _state.value = _state.value.copy(message = "That device is no longer available.")
            return
        }
        when (endpoint.type) {
            SpeakerEndpointType.PHONE -> {
                disconnectRemote()
                _state.value = _state.value.copy(
                    activeEndpointId = SpeakerConnectState.PHONE_ENDPOINT_ID,
                    activeEndpointName = endpoint.name,
                    message = "Playing on this phone."
                )
                rebuildEndpoints()
            }
            SpeakerEndpointType.CAST -> selectCastRoute(endpoint.id)
            SpeakerEndpointType.CONNECT -> selectConnectSpeaker(endpoint.id)
            SpeakerEndpointType.BLUETOOTH -> {
                disconnectRemote()
                _state.value = _state.value.copy(
                    activeEndpointId = endpoint.id,
                    activeEndpointName = endpoint.name,
                    message = "Audio output: ${endpoint.name}. If audio stays on the phone, pick it in system Bluetooth settings."
                )
                rebuildEndpoints()
            }
        }
    }

    private fun selectCastRoute(routeId: String) {
        val router = mediaRouter
        val route = castRoutes.firstOrNull { it.id == routeId }
        if (router == null || route == null) {
            _state.value = _state.value.copy(message = "Cast device is not available right now.")
            return
        }
        _state.value = _state.value.copy(
            activeEndpointId = routeId,
            activeEndpointName = route.name.toString(),
            message = "Connecting to ${route.name}…"
        )
        runCatching { router.selectRoute(route) }
            .onFailure { _state.value = _state.value.copy(message = it.message ?: "Could not connect to Cast device.") }
    }

    private fun selectConnectSpeaker(routeId: String) {
        val speaker = _connectSpeakers.value.firstOrNull { connectEndpointId(it) == routeId } ?: return
        _state.value = _state.value.copy(
            activeEndpointId = routeId,
            activeEndpointName = speaker.name,
            message = "Connecting to ${speaker.name}…"
        )
        lastConnectKey = null
        val snapshot = lastLocalSnapshot
        if (snapshot != null) {
            sendConnectCommand(speaker, "play", snapshot, reconnect = true)
        } else {
            sendConnectCommand(speaker, "play", null, reconnect = true)
        }
        rebuildEndpoints()
    }

    fun disconnectRemote() {
        val manager = castContext?.sessionManager
        if (manager?.currentCastSession?.isConnected == true) {
            runCatching { manager.endCurrentSession(true) }
        }
        lastCastUrl = null
        lastCastPlaying = null
        lastConnectKey = null
        val active = _state.value.endpoints.firstOrNull { it.id == _state.value.activeEndpointId }
        if (active?.type == SpeakerEndpointType.CONNECT) {
            val speaker = _connectSpeakers.value.firstOrNull { connectEndpointId(it) == active.id }
            if (speaker != null) sendConnectCommand(speaker, "stop", null, reconnect = false)
        }
        _state.value = _state.value.copy(
            activeEndpointId = SpeakerConnectState.PHONE_ENDPOINT_ID,
            activeEndpointName = "This phone",
            message = ""
        )
        rebuildEndpoints()
    }

    private fun onCastSessionChanged(session: CastSession) {
        if (!session.isConnected) return
        val endpointId = session.remoteMediaClient?.let { _ -> null } ?: _state.value.activeEndpointId
        _state.value = _state.value.copy(
            activeEndpointId = if (endpointId == SpeakerConnectState.PHONE_ENDPOINT_ID) session.castDevice?.friendlyName?.let { name ->
                _state.value.endpoints.firstOrNull { it.type == SpeakerEndpointType.CAST && it.name == name }?.id
            } ?: endpointId else endpointId,
            message = "Connected to ${session.castDevice?.friendlyName ?: "Cast device"}."
        )
        lastCastUrl = null
        lastCastPlaying = null
        lastLocalSnapshot?.let { pushToCast(session, it) }
        rebuildEndpoints()
    }

    /** Keeps the active remote speaker in sync with local playback state. */
    fun syncLocalPlayback(
        mediaId: String,
        title: String,
        artist: String,
        streamUrl: String,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long
    ) {
        val snapshot = LocalPlaybackSnapshot(mediaId, title, artist, streamUrl, isPlaying, positionMs, durationMs)
        lastLocalSnapshot = snapshot
        val active = _state.value
        val endpoint = active.endpoints.firstOrNull { it.id == active.activeEndpointId }
        when (endpoint?.type) {
            SpeakerEndpointType.CAST -> {
                val session = castContext?.sessionManager?.currentCastSession
                if (session != null && session.isConnected) pushToCast(session, snapshot)
            }
            SpeakerEndpointType.CONNECT -> {
                val speaker = _connectSpeakers.value.firstOrNull { connectEndpointId(it) == active.activeEndpointId }
                if (speaker != null) {
                    val key = "${snapshot.mediaId}:${snapshot.isPlaying}"
                    if (key != lastConnectKey) {
                        lastConnectKey = key
                        sendConnectCommand(speaker, if (snapshot.isPlaying) "play" else "pause", snapshot, reconnect = false)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun pushToCast(session: CastSession, snapshot: LocalPlaybackSnapshot) {
        val client = session.remoteMediaClient ?: return
        val url = snapshot.streamUrl
        if (url.isBlank()) return
        when {
            url != lastCastUrl -> {
                val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
                    putString(MediaMetadata.KEY_TITLE, snapshot.title)
                    putString(MediaMetadata.KEY_ARTIST, snapshot.artist)
                }
                val mediaInfo = MediaInfo.Builder(url)
                    .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
                    .setContentType("audio/mpeg")
                    .setMetadata(metadata)
                    .build()
                val options = MediaLoadOptions.Builder()
                    .setAutoplay(snapshot.isPlaying)
                    .setPlayPosition(snapshot.positionMs)
                    .build()
                lastCastUrl = url
                lastCastPlaying = snapshot.isPlaying
                _state.value = _state.value.copy(lastSyncedTrack = snapshot.title, message = "Casting \"${snapshot.title}\".")
                runCatching { client.load(mediaInfo, options) }
                    .onFailure { _state.value = _state.value.copy(message = it.message ?: "Cast load failed.") }
            }
            lastCastPlaying != snapshot.isPlaying -> {
                lastCastPlaying = snapshot.isPlaying
                if (snapshot.isPlaying) runCatching { client.play() } else runCatching { client.pause() }
            }
        }
    }

    private fun sendConnectCommand(
        speaker: ConnectSpeaker,
        action: String,
        snapshot: LocalPlaybackSnapshot?,
        reconnect: Boolean
    ) {
        ioScope.launch {
            val result = runCatching {
                val payload = JSONObject().apply {
                    put("action", action)
                    if (snapshot != null) {
                        put("trackId", snapshot.mediaId)
                        put("title", snapshot.title)
                        put("artist", snapshot.artist)
                        put("streamUrl", snapshot.streamUrl)
                        put("positionMs", snapshot.positionMs)
                        put("durationMs", snapshot.durationMs)
                    }
                }
                var connection: HttpURLConnection? = null
                try {
                    connection = (URL("http://${speaker.host}:${speaker.port}/command").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 2_000
                        readTimeout = 2_000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                    connection.responseCode in 200..299
                } finally {
                    runCatching { connection?.disconnect() }
                }
            }
            result.onSuccess {
                if (reconnect) {
                    _state.value = _state.value.copy(message = "Connected to ${speaker.name}.")
                    rebuildEndpoints()
                }
            }.onFailure {
                if (reconnect) {
                    _state.value = _state.value.copy(
                        activeEndpointId = SpeakerConnectState.PHONE_ENDPOINT_ID,
                        activeEndpointName = "This phone",
                        message = "Could not reach ${speaker.name}. Playing on this phone."
                    )
                    rebuildEndpoints()
                }
            }
        }
    }

    // endregion

    // region Musifly Connect discovery (NSD)

    fun startConnectDiscovery() {
        val manager = nsdManager ?: return
        if (discoveryActive) return
        discoveryActive = true
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                mainHandler.post {
                    resolveQueue.addLast(serviceInfo)
                    resolveNextConnect()
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _connectSpeakers.value = _connectSpeakers.value.filterNot { it.serviceName == serviceInfo.serviceName }
                rebuildEndpoints()
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                discoveryActive = false
                runCatching { manager.stopServiceDiscovery(this) }
                rebuildEndpoints()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        _state.value = _state.value.copy(connectDiscoveryActive = true)
        runCatching { manager.discoverServices(CONNECT_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure {
                discoveryActive = false
                discoveryListener = null
                rebuildEndpoints()
            }
        rebuildEndpoints()
    }

    fun stopConnectDiscovery() {
        val manager = nsdManager ?: return
        val listener = discoveryListener ?: return
        discoveryListener = null
        discoveryActive = false
        resolveQueue.clear()
        runCatching { manager.stopServiceDiscovery(listener) }
        _state.value = _state.value.copy(connectDiscoveryActive = false)
        rebuildEndpoints()
    }

    private fun resolveNextConnect() {
        val manager = nsdManager ?: return
        if (resolving) return
        val next = resolveQueue.removeFirstOrNull() ?: return
        resolving = true
        runCatching {
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    mainHandler.post {
                        resolving = false
                        resolveNextConnect()
                    }
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val host = serviceInfo.host?.hostAddress
                    val name = serviceInfo.attributes["name"]?.toString(Charsets.UTF_8)?.trim()
                        .orEmpty().ifBlank { serviceInfo.serviceName }
                    mainHandler.post {
                        if (!host.isNullOrBlank() && serviceInfo.port > 0) {
                            val speaker = ConnectSpeaker(
                                serviceName = serviceInfo.serviceName,
                                name = name,
                                host = host,
                                port = serviceInfo.port
                            )
                            _connectSpeakers.value = _connectSpeakers.value.filterNot { it.serviceName == speaker.serviceName } + speaker
                            rebuildEndpoints()
                        }
                        resolving = false
                        resolveNextConnect()
                    }
                }
            })
        }.onFailure { resolving = false }
    }

    // endregion

    private fun connectEndpointId(speaker: ConnectSpeaker): String = "connect:${speaker.serviceName}"

    data class ConnectSpeaker(
        val serviceName: String,
        val name: String,
        val host: String,
        val port: Int
    )

    companion object {
        private const val CONNECT_SERVICE_TYPE = "_musifly-connect._tcp."

        @Volatile private var instance: SpeakerConnectManager? = null

        fun get(context: Context): SpeakerConnectManager = instance ?: synchronized(this) {
            instance ?: SpeakerConnectManager(context).also { instance = it }
        }
    }
}
