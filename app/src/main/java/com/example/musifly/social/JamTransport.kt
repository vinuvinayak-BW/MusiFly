package com.example.musifly.social

import android.content.Context
import android.os.Build
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import com.example.musifly.data.JamSessionEntity
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

private const val JAM_SERVICE_TYPE = "_musifly-jam._tcp."

/**
 * Hosts a jam on the local network. Advertises the join code over NSD and accepts
 * multiple guest connections over newline-delimited JSON TCP messages.
 */
internal class LanJamHost(
    private val context: Context,
    private val session: JamSessionEntity,
    private val gson: Gson,
    private val onMessage: (JamWireMessage) -> Unit,
    private val onPeerDisconnected: (String) -> Unit,
    private val onLog: (String) -> Unit
) {
    private data class ClientConnection(
        val socket: Socket,
        val writer: PrintWriter,
        @Volatile var senderId: String? = null
    )

    private val clients = ConcurrentHashMap<String, ClientConnection>()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val running = AtomicBoolean(false)

    val port: Int get() = serverSocket?.localPort ?: -1

    fun start(scope: CoroutineScope): Boolean {
        if (running.get()) return true
        return try {
            val server = ServerSocket(0)
            serverSocket = server
            running.set(true)
            acquireMulticastLock()
            registerService(server.localPort)
            acceptJob = scope.launch(Dispatchers.IO) {
                while (isActive && running.get()) {
                    val socket = try {
                        server.accept()
                    } catch (error: Exception) {
                        break
                    }
                    attachClient(scope, socket)
                }
            }
            true
        } catch (error: Exception) {
            onLog("LAN hosting unavailable: ${error.message ?: "socket error"}. Local jam is still active.")
            stop()
            false
        }
    }

    fun broadcast(message: JamWireMessage) {
        if (!running.get()) return
        val json = gson.toJson(message)
        clients.values.forEach { client ->
            runCatching {
                synchronized(client.writer) {
                    client.writer.println(json)
                    client.writer.flush()
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        acceptJob?.cancel()
        acceptJob = null
        clients.values.forEach { connection ->
            runCatching { connection.socket.close() }
        }
        clients.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        unregisterService()
        releaseMulticastLock()
    }

    private fun attachClient(scope: CoroutineScope, socket: Socket) {
        val clientId = UUID.randomUUID().toString()
        runCatching { socket.tcpNoDelay = true }
        val writer = PrintWriter(BufferedWriter(socket.getOutputStream().writer()), true)
        clients[clientId] = ClientConnection(socket, writer)
        scope.launch(Dispatchers.IO) {
            var lastSenderId: String? = null
            try {
                val reader = socket.getInputStream().bufferedReader()
                while (running.get()) {
                    val line = reader.readLine() ?: break
                    val message = runCatching { gson.fromJson(line, JamWireMessage::class.java) }.getOrNull() ?: continue
                    lastSenderId = message.senderId.ifBlank { lastSenderId }
                    clients[clientId]?.senderId = lastSenderId
                    onMessage(message)
                }
            } catch (_: Exception) {
            } finally {
                val removed = clients.remove(clientId)
                runCatching { socket.close() }
                val sender = removed?.senderId ?: lastSenderId
                if (!sender.isNullOrBlank()) onPeerDisconnected(sender)
            }
        }
    }

    private fun registerService(port: Int) {
        val manager = context.getSystemService(NsdManager::class.java) ?: return
        nsdManager = manager
        val info = NsdServiceInfo().apply {
            serviceName = "Musifly-${session.joinCode}"
            serviceType = JAM_SERVICE_TYPE
            setPort(port)
            setAttribute("code", session.joinCode)
            setAttribute("host", session.hostName)
            setAttribute("title", session.title)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                onLog("Jam discovery registration failed ($errorCode). Share the join code instead.")
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { onLog("Jam discovery unavailable: ${it.message ?: "NSD error"}.") }
    }

    private fun unregisterService() {
        val manager = nsdManager
        val listener = registrationListener
        if (manager != null && listener != null) {
            runCatching { manager.unregisterService(listener) }
        }
        registrationListener = null
        nsdManager = null
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val lock = wifi?.createMulticastLock("musifly-jam-host")?.apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
        }
    }

    private fun releaseMulticastLock() {
        runCatching { multicastLock?.release() }
        multicastLock = null
    }
}

/** TCP client used by jam guests connected over the local network. */
internal class LanJamClient(
    private val gson: Gson,
    private val onMessage: (JamWireMessage) -> Unit,
    private val onClosed: (String?) -> Unit
) {
    private var socket: Socket? = null
    private var writer: PrintWriter? = null
    private var readerJob: Job? = null
    private val connected = AtomicBoolean(false)

    suspend fun connect(scope: CoroutineScope, host: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val target = Socket()
            target.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            target.tcpNoDelay = true
            socket = target
            writer = PrintWriter(BufferedWriter(target.getOutputStream().writer()), true)
            connected.set(true)
            readerJob = scope.launch(Dispatchers.IO) {
                var reason: String? = null
                try {
                    val reader: BufferedReader = target.getInputStream().bufferedReader()
                    while (connected.get()) {
                        val line = reader.readLine() ?: break
                        val message = runCatching { gson.fromJson(line, JamWireMessage::class.java) }.getOrNull() ?: continue
                        onMessage(message)
                    }
                } catch (error: Exception) {
                    reason = error.message
                } finally {
                    if (connected.compareAndSet(true, false)) {
                        onClosed(reason)
                    }
                }
            }
            true
        } catch (error: Exception) {
            false
        }
    }

    fun send(message: JamWireMessage): Boolean {
        if (!connected.get()) return false
        val writer = writer ?: return false
        return runCatching {
            synchronized(writer) {
                writer.println(gson.toJson(message))
                writer.flush()
            }
            true
        }.getOrDefault(false)
    }

    fun close() {
        connected.set(false)
        readerJob?.cancel()
        readerJob = null
        runCatching { writer?.close() }
        runCatching { socket?.close() }
        writer = null
        socket = null
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 4_000
    }
}

/** Discovers Musifly jams advertised on the local network via NSD. */
class JamDiscovery(context: Context) {
    private val appContext = context.applicationContext
    private val nsdManager: NsdManager? = appContext.getSystemService(NsdManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _jams = MutableStateFlow<List<DiscoveredJam>>(emptyList())
    val jams: StateFlow<List<DiscoveredJam>> = _jams.asStateFlow()

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var started = false

    fun start() {
        val manager = nsdManager ?: return
        if (started) return
        started = true
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                mainHandler.post {
                    resolveQueue.addLast(serviceInfo)
                    resolveNextLocked()
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _jams.value = _jams.value.filterNot { it.serviceName == serviceInfo.serviceName }
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                started = false
                runCatching { manager.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        runCatching { manager.discoverServices(JAM_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { started = false }
    }

    fun stop() {
        val manager = nsdManager ?: return
        val listener = discoveryListener ?: return
        discoveryListener = null
        started = false
        resolveQueue.clear()
        runCatching { manager.stopServiceDiscovery(listener) }
        _jams.value = emptyList()
    }

    private fun resolveNextLocked() {
        val manager = nsdManager ?: return
        if (resolving) return
        val next = resolveQueue.removeFirstOrNull() ?: return
        resolving = true
        runCatching {
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    mainHandler.post {
                        resolving = false
                        resolveNextLocked()
                    }
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    // getHostAddresses() is API 34+; older devices use the deprecated single host.
                    val host = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        serviceInfo.hostAddresses.firstOrNull()?.hostAddress
                    } else {
                        @Suppress("DEPRECATION")
                        serviceInfo.host?.hostAddress
                    }
                    val attributes = serviceInfo.attributes
                    val joinCode = attributes.stringValue("code").uppercase()
                    val hostName = attributes.stringValue("host").ifBlank { "Host" }
                    val title = attributes.stringValue("title").ifBlank { "Jam session" }
                    mainHandler.post {
                        if (!host.isNullOrBlank() && joinCode.isNotBlank()) {
                            val discovered = DiscoveredJam(
                                serviceName = serviceInfo.serviceName,
                                host = host,
                                port = serviceInfo.port,
                                joinCode = joinCode,
                                hostName = hostName,
                                title = title
                            )
                            _jams.value = _jams.value.filterNot { it.serviceName == discovered.serviceName } + discovered
                        }
                        resolving = false
                        resolveNextLocked()
                    }
                }
            })
        }.onFailure {
            resolving = false
        }
    }

    private fun Map<String, ByteArray>.stringValue(key: String): String =
        this[key]?.toString(Charsets.UTF_8)?.trim().orEmpty()
}
