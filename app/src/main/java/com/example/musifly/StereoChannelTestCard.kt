package com.example.musifly

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.devices.AudioOutputMonitor
import com.example.musifly.devices.StereoChannelTester
import com.example.musifly.devices.StereoTestChannel
import com.example.musifly.devices.mediaOutputLabel
import com.example.musifly.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun StereoChannelTestCard() {
    val context = LocalContext.current.applicationContext
    val monitor = remember(context) { AudioOutputMonitor(context) }
    val tester = remember(context) { StereoChannelTester(context) }
    val devices by monitor.devices.collectAsState()
    val scope = rememberCoroutineScope()
    var output by remember(context) { mutableStateOf("Checking media output…") }
    var testing by remember { mutableStateOf<StereoTestChannel?>(null) }
    var message by remember { mutableStateOf("") }

    DisposableEffect(monitor) {
        monitor.register()
        onDispose { monitor.unregister() }
    }
    LaunchedEffect(context, devices) {
        while (true) {
            output = mediaOutputLabel(context, devices)
            delay(1_500)
        }
    }

    fun play(channel: StereoTestChannel) {
        if (testing != null) return
        testing = channel
        message = ""
        scope.launch {
            try {
                tester.play(channel)
                message = "Test complete."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "stereo channel test")
                message = error.message ?: "Could not play the test tone."
            } finally {
                testing = null
            }
        }
    }

    MusiflyCard(title = "Test Stereo Channels (L / R)", subtitle = "Listen for the tone in the indicated channel.") {
        Text(output, color = PlatinumWhite, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                StereoTestChannel.LEFT to "Left (L)",
                StereoTestChannel.RIGHT to "Right (R)",
                StereoTestChannel.BOTH to "Both (Stereo)"
            ).forEach { (channel, label) ->
                MusiflyChipButton(
                    label = label,
                    selected = testing == channel,
                    enabled = testing == null,
                    modifier = Modifier.weight(1f),
                    onClick = { play(channel) }
                )
            }
        }
        Text("Plays a quiet 1.5-second tone. Start with a comfortable volume.", color = CoolSlate, fontSize = 12.sp)
        if (message.isNotBlank()) Text(message, color = CoolSlate, fontSize = 12.sp)
    }
}
