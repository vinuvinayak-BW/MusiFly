package com.example.musifly.playback

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private val QueueBlack = Color(0xFF0C0F14)
private val QueueSilver = Color(0xFFE2E8F0)

object QueueNotice {
    data class Notice(val text: String, val id: Long)
    private val mutable = MutableStateFlow<Notice?>(null)
    val state = mutable.asStateFlow()
    private var sequence = 0L
    fun show(text: String) { mutable.value = Notice(text, ++sequence) }
    fun dismiss(notice: Notice) { mutable.compareAndSet(notice, null) }
}

@Composable
fun BoxScope.QueueNoticeOverlay() {
    val notice by QueueNotice.state.collectAsState()
    LaunchedEffect(notice) {
        val current = notice ?: return@LaunchedEffect
        delay(2200)
        QueueNotice.dismiss(current)
    }
    notice?.let {
        Surface(modifier = Modifier.align(Alignment.BottomCenter).padding(start = 20.dp, end = 20.dp, bottom = 92.dp),
            color = QueueBlack, contentColor = QueueSilver, shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, QueueSilver.copy(alpha = .25f))) {
            Text(it.text, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
        }
    }
}

@Composable
fun QueueActionMenu(player: Player?, item: MediaItem, modifier: Modifier = Modifier, iconTint: Color = QueueSilver) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Queue actions", tint = iconTint)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, containerColor = QueueBlack) {
            listOf("Play Next" to true, "Add to Queue" to false).forEach { (label, next) ->
                DropdownMenuItem(text = { Text(label, color = QueueSilver) }, enabled = player != null,
                    onClick = {
                        expanded = false
                        val success = runCatching {
                            player?.let {
                                if (next) QueueManager.playNext(it, item) else QueueManager.addToQueue(it, item)
                            } ?: false
                        }.getOrDefault(false)
                        QueueNotice.show(if (success) "Added to queue" else "Could not update queue")
                    })
            }
        }
    }
}
