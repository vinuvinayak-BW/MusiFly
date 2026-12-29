package com.example.musifly.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

private const val PATH_STATE = "/musifly/state"
private const val PATH_REQUEST_STATE = "/musifly/request_state"
private const val PATH_COMMAND = "/musifly/command"

private val Background = Color(0xFF050608)
private val Card = Color(0xFF1B2129)
private val Accent = Color(0xFFE2E8F0)
private val AccentDeep = Color(0xFF94A3B8)
private val Muted = Color(0xFF94A3B8)
private val Ink = Color(0xFFF8FAFC)

data class WearPlaybackState(
    val connected: Boolean = false,
    val title: String = "Musifly",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val privateSession: Boolean = false,
    val receivedAtMs: Long = 0L
)

class WearMainActivity : ComponentActivity(), MessageClient.OnMessageReceivedListener {
    private val playbackState = MutableStateFlow(WearPlaybackState())
    private var messageClient: MessageClient? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by playbackState.collectAsState()
            WearApp(
                state = state,
                onPlayPause = { sendCommand("play_pause") },
                onNext = { sendCommand("next") },
                onPrevious = { sendCommand("previous") },
                onToggleShuffle = { sendCommand("toggle_shuffle") },
                onTogglePrivate = { sendCommand("toggle_private") },
                onSeekBack = { sendCommand("seek_backward") },
                onSeekForward = { sendCommand("seek_forward") }
            )
            LaunchedEffect(Unit) {
                while (true) {
                    send(PATH_REQUEST_STATE, "{}")
                    delay(2_500)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching {
            Wearable.getMessageClient(applicationContext).also { client ->
                messageClient = client
                client.addListener(this)
            }
        }
    }

    override fun onStop() {
        runCatching { messageClient?.removeListener(this) }
        super.onStop()
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != PATH_STATE) return
        val payload = runCatching { JSONObject(String(messageEvent.data, Charsets.UTF_8)) }.getOrNull() ?: return
        playbackState.value = WearPlaybackState(
            connected = payload.optBoolean("connected", false),
            title = payload.optString("title", "Musifly").ifBlank { "Musifly" },
            artist = payload.optString("artist", ""),
            isPlaying = payload.optBoolean("isPlaying", false),
            positionMs = payload.optLong("positionMs", 0L),
            durationMs = payload.optLong("durationMs", 0L),
            shuffle = payload.optBoolean("shuffle", false),
            privateSession = payload.optBoolean("privateSession", false),
            receivedAtMs = System.currentTimeMillis()
        )
    }

    private fun sendCommand(action: String, positionMs: Long? = null) {
        val payload = JSONObject().apply {
            put("action", action)
            if (positionMs != null) put("positionMs", positionMs)
        }
        send(PATH_COMMAND, payload.toString())
    }

    private fun send(path: String, payload: String) {
        val client = runCatching { Wearable.getMessageClient(applicationContext) }.getOrNull() ?: return
        messageClient = client
        runCatching {
            Wearable.getNodeClient(applicationContext).connectedNodes.addOnSuccessListener { nodes ->
                nodes.forEach { node ->
                    runCatching {
                        client.sendMessage(node.id, path, payload.toByteArray(Charsets.UTF_8))
                    }
                }
            }
        }
    }
}

@Composable
private fun WearApp(
    state: WearPlaybackState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onTogglePrivate: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit
) {
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.receivedAtMs, state.isPlaying) {
        while (state.isPlaying) {
            tick = System.currentTimeMillis()
            delay(500)
        }
    }
    val elapsed = if (state.isPlaying && state.receivedAtMs > 0L) {
        (System.currentTimeMillis() - state.receivedAtMs).coerceAtLeast(0L)
    } else 0L
    val position = (state.positionMs + elapsed).coerceAtMost(state.durationMs.coerceAtLeast(state.positionMs))
    val progress = if (state.durationMs > 0L) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    // Reference tick so the progress recomposes while playing.
    @Suppress("UNUSED_VARIABLE") val observedTick = tick

    Surface(Modifier.fillMaxSize(), color = Background) {
        Box(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            if (!state.connected) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("MUSIFLY", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Text("Open Musifly on your phone to start playing.", color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("MUSIFLY", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Text(
                        state.title,
                        color = Ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        state.artist.ifBlank { "Unknown artist" },
                        color = Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = Accent,
                        trackColor = Card
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(position), color = Muted, fontSize = 9.sp)
                        Text("-${formatTime((state.durationMs - position).coerceAtLeast(0L))}", color = Muted, fontSize = 9.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallRoundButton("⏪", onClick = onSeekBack)
                        RoundButton(if (state.isPlaying) "⏸" else "▶", onClick = onPlayPause, primary = true)
                        SmallRoundButton("⏩", onClick = onSeekForward)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallRoundButton("⏮", onClick = onPrevious)
                        SmallRoundButton("⏭", onClick = onNext)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToggleChip(if (state.shuffle) "Shuffle on" else "Shuffle", active = state.shuffle, onClick = onToggleShuffle)
                        ToggleChip(if (state.privateSession) "Private" else "Share", active = state.privateSession, onClick = onTogglePrivate)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundButton(label: String, onClick: () -> Unit, primary: Boolean = false) {
    Button(
        onClick = onClick,
        modifier = Modifier.size(if (primary) 48.dp else 38.dp),
        shape = CircleShape,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (primary) Accent else Card,
            contentColor = if (primary) Background else Ink
        )
    ) {
        Text(label, fontSize = if (primary) 18.sp else 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SmallRoundButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.size(32.dp),
        shape = CircleShape,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Card, contentColor = Ink)
    ) {
        Text(label, fontSize = 12.sp)
    }
}

@Composable
private fun ToggleChip(label: String, active: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        modifier = Modifier.height(26.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) Accent.copy(alpha = 0.16f) else Card,
            contentColor = if (active) AccentDeep else Muted
        )
    ) {
        Text(label, fontSize = 9.sp)
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1_000).coerceAtLeast(0L)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
