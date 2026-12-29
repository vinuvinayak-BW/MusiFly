package com.example.musifly.playback

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.core.content.ContextCompat
import android.os.Bundle
import coil.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SheetBlack = Color(0xFF0C0F14)
private val SheetSilver = Color(0xFFE2E8F0)
private val CardSilver = Color(0xFF1B212B)
private val Crimson = Color(0xFFB91C35)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpNextSheet(player: MediaController?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    var notice by remember { mutableStateOf("") }
    var noticeVersion by remember { mutableIntStateOf(0) }
    LaunchedEffect(noticeVersion) {
        if (notice.isNotEmpty()) {
            delay(2200)
            notice = ""
        }
    }
    var revision by remember(player) { mutableIntStateOf(0) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { revision++ }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    val directQueue by QueueManager.directQueueState.collectAsState()
    val snapshot = remember(player, revision, directQueue) {
        player?.let playerSnapshot@{ p ->
            directQueue?.let { queue ->
                val occurrences = mutableMapOf<String, Int>()
                return@playerSnapshot p.currentMediaItem to queue.tracks.mapIndexedNotNull { index, track ->
                    val occurrence = occurrences.getOrDefault(track.trackId, 0)
                    occurrences[track.trackId] = occurrence + 1
                    if (index <= queue.index) null else "${track.trackId}:$occurrence" to QueueManager.mediaItem(track)
                }
            }
            val window = androidx.media3.common.Timeline.Window()
            p.currentMediaItem to QueueManager.upcomingIndices(p).map { index ->
                p.currentTimeline.getWindow(index, window).uid.hashCode().toString() to p.getMediaItemAt(index)
            }
        } ?: (null to emptyList())
    }
    val listState = rememberLazyListState()
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    var openKey by remember { mutableStateOf<String?>(null) }
    var liftedKey by remember { mutableStateOf<String?>(null) }
    var centerY by remember { mutableFloatStateOf(0f) }
    val entries by rememberUpdatedState(snapshot.second)
    val currentPlayer by rememberUpdatedState(player)

    fun reorder(direction: Float) {
        val key = liftedKey ?: return
        val p = currentPlayer ?: return
        val visible = listState.layoutInfo.visibleItemsInfo
        val target = visible.firstOrNull { info ->
            centerY >= info.offset && centerY < info.offset + info.size
        } ?: return
        val from = entries.indexOfFirst { it.first == key }
        val to = entries.indexOfFirst { it.first == target.key }
        val midpoint = target.offset + target.size / 2f
        if (from >= 0 && to >= 0 && from != to &&
            ((direction > 0 && to > from && centerY >= midpoint) ||
                (direction < 0 && to < from && centerY <= midpoint))) {
            QueueManager.moveUpcoming(p, from, to)
        }
    }

    LaunchedEffect(liftedKey) {
        if (liftedKey == null) return@LaunchedEffect
        while (liftedKey != null) {
            val layout = listState.layoutInfo
            val speed = when {
                centerY < layout.viewportStartOffset + edge -> -6f
                centerY > layout.viewportEndOffset - edge -> 6f
                else -> 0f
            }
            if (speed != 0f && listState.scrollBy(speed) != 0f) reorder(speed)
            delay(16)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = SheetBlack, contentColor = SheetSilver) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.85f).padding(horizontal = 20.dp)
            .pointerInput(Unit) { detectTapGestures { openKey = null } }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Up next", style = MaterialTheme.typography.headlineSmall)
                    Text("${snapshot.second.size} tracks in queue", color = SheetSilver.copy(alpha = .7f))
                }
                val shuffled = player?.shuffleModeEnabled == true
                Surface(onClick = {
                    openKey = null
                    player?.let {
                        val future = it.sendCustomCommand(
                            SessionCommand(MediaSessionCommands.ACTION_SHUFFLE_UPCOMING, Bundle.EMPTY), Bundle.EMPTY
                        )
                        future.addListener({
                            val success = runCatching { future.get().resultCode == SessionResult.RESULT_SUCCESS }
                                .getOrDefault(false)
                            notice = if (success) "Shuffled upcoming tracks" else "Could not shuffle upcoming tracks"
                            noticeVersion++
                        }, mainExecutor)
                    }
                }, enabled = player != null && snapshot.second.isNotEmpty(), shape = RoundedCornerShape(50),
                    color = if (shuffled) SheetSilver else CardSilver,
                    border = BorderStroke(1.dp, SheetSilver.copy(alpha = .35f))) {
                    Text("Shuffle", Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                        color = if (shuffled) SheetBlack else SheetSilver, fontWeight = FontWeight.SemiBold)
                }
            }
            if (notice.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Surface(shape = RoundedCornerShape(50), color = CardSilver,
                    border = BorderStroke(1.dp, SheetSilver.copy(alpha = .3f))) {
                    Text(notice, Modifier.padding(horizontal = 14.dp, vertical = 7.dp), color = SheetSilver)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Now Playing", color = SheetSilver.copy(alpha = .7f))
            snapshot.first?.let {
                SongCard(it, highlighted = true, onClick = { openKey = null })
            } ?: Text("Nothing playing", color = SheetSilver.copy(alpha = .7f))
            Spacer(Modifier.height(16.dp))
            Text("Next in Queue", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            if (snapshot.second.isEmpty()) Text("No upcoming tracks", color = SheetSilver.copy(alpha = .7f))
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 28.dp)) {
                itemsIndexed(snapshot.second, key = { _, entry -> entry.first }) { index, entry ->
                    val key = entry.first
                    val lifted = liftedKey == key
                    val scale by animateFloatAsState(if (lifted) 1.03f else 1f, label = "queueLift")
                    val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
                    val translation = if (lifted && info != null) centerY - (info.offset + info.size / 2f) else 0f
                    val latestIndex by rememberUpdatedState(index)
                    QueueGestureRow(
                        item = entry.second, key = key, open = openKey == key,
                        lifted = lifted, scale = scale, offsetY = translation,
                        onOpen = { openKey = if (it) key else null },
                        onClick = {
                            if (openKey != null) openKey = null
                            else currentPlayer?.let { QueueManager.jumpUpcoming(it, latestIndex) }
                        },
                        onDelete = {
                            val position = entries.indexOfFirst { it.first == key }
                            if (position >= 0) currentPlayer?.let { QueueManager.removeUpcoming(it, position) }
                            openKey = null
                        },
                        onLift = {
                            openKey = null
                            liftedKey = key
                            val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
                            centerY = if (row != null) row.offset + row.size / 2f else 0f
                        },
                        onDrag = { delta ->
                            centerY += delta
                            reorder(delta)
                        },
                        onDrop = { liftedKey = null },
                        onMove = { step ->
                            val position = entries.indexOfFirst { it.first == key }
                            currentPlayer?.let { QueueManager.moveUpcoming(it, position, position + step) }
                        },
                        canMoveUp = index > 0, canMoveDown = index < snapshot.second.lastIndex
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueGestureRow(
    item: MediaItem, key: String, open: Boolean, lifted: Boolean, scale: Float, offsetY: Float,
    onOpen: (Boolean) -> Unit, onClick: () -> Unit, onDelete: () -> Unit,
    onLift: () -> Unit, onDrag: (Float) -> Unit, onDrop: () -> Unit,
    onMove: (Int) -> Unit, canMoveUp: Boolean, canMoveDown: Boolean
) {
    val density = LocalDensity.current
    val reveal = with(density) { 84.dp.toPx() }
    val deleteThreshold = with(density) { 160.dp.toPx() }
    val offset = remember(key) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var settling by remember(key) { mutableStateOf<Job?>(null) }
    var swiping by remember(key) { mutableStateOf(false) }
    var dragX by remember(key) { mutableFloatStateOf(0f) }
    var distance by remember(key) { mutableFloatStateOf(0f) }
    var deleting by remember(key) { mutableStateOf(false) }
    var width by remember(key) { mutableFloatStateOf(0f) }
    val latestOpen by rememberUpdatedState(open)
    val latestClick by rememberUpdatedState(onClick)
    val latestDelete by rememberUpdatedState(onDelete)
    val latestLift by rememberUpdatedState(onLift)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestDrop by rememberUpdatedState(onDrop)
    val latestSetOpen by rememberUpdatedState(onOpen)

    fun settle(target: Float) {
        settling?.cancel()
        settling = scope.launch {
            offset.snapTo(dragX)
            offset.animateTo(target, spring(dampingRatio = .8f, stiffness = 420f))
        }
    }
    fun delete() {
        if (deleting) return
        deleting = true
        settling?.cancel()
        val start = if (swiping) dragX else offset.value
        swiping = false
        settling = scope.launch {
            offset.snapTo(start)
            offset.animateTo(-width.coerceAtLeast(reveal), spring(stiffness = 450f))
            latestDelete()
        }
    }
    LaunchedEffect(open, lifted) {
        if ((!open || lifted) && !swiping && !deleting && offset.value != 0f) {
            settling?.cancel()
            offset.animateTo(0f, spring(dampingRatio = .8f, stiffness = 420f))
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().graphicsLayer {
        translationY = offsetY
        scaleX = scale
        scaleY = scale
    }.shadow(if (lifted) 14.dp else 0.dp, shape)
        .semantics {
            customActions = buildList {
                if (canMoveUp) add(CustomAccessibilityAction("Move up") { onMove(-1); true })
                if (canMoveDown) add(CustomAccessibilityAction("Move down") { onMove(1); true })
                add(CustomAccessibilityAction("Delete from queue") { delete(); true })
            }
        }
        .pointerInput(key) {
            detectDragGesturesAfterLongPress(
                onDragStart = { latestSetOpen(false); latestLift() },
                onDragEnd = { latestDrop() }, onDragCancel = { latestDrop() }
            ) { change, amount ->
                change.consume()
                latestDrag(amount.y)
            }
        }) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            Surface(onClick = { delete() }, enabled = open && !deleting,
                modifier = Modifier.width(84.dp).fillMaxHeight(), shape = shape,
                color = Crimson, contentColor = Color.White) {
                Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Delete, contentDescription = null)
                    Text("Delete", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth()
            .then(Modifier)
            .graphicsLayer { translationX = if (swiping) dragX else offset.value }
            .pointerInput(key, reveal, deleteThreshold) {
                width = size.width.toFloat()
                detectHorizontalDragGestures(
                    onDragStart = {
                        settling?.cancel()
                        dragX = offset.value
                        distance = offset.value
                        swiping = true
                        latestSetOpen(true)
                    },
                    onDragCancel = {
                        swiping = false
                        latestSetOpen(false)
                        settle(0f)
                    },
                    onDragEnd = {
                        if (distance <= -deleteThreshold) {
                            delete()
                        } else {
                            val show = dragX < -reveal * .35f
                            swiping = false
                            latestSetOpen(show)
                            settle(if (show) -reveal else 0f)
                        }
                    }
                ) { change, amount ->
                    change.consume()
                    distance += amount
                    dragX = (dragX + amount).coerceIn(-reveal, 0f)
                }
            }) {
            SongCard(item, lifted = lifted, onClick = {
                if (latestOpen) {
                    latestSetOpen(false)
                    dragX = offset.value
                    settle(0f)
                } else latestClick()
            })
        }
    }
}

@Composable
private fun SongCard(item: MediaItem, highlighted: Boolean = false, lifted: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = shape,
        color = if (highlighted) Color(0xFF202631) else CardSilver,
        border = BorderStroke(1.dp, SheetSilver.copy(alpha = if (lifted || highlighted) .9f else .2f))) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(model = item.mediaMetadata.artworkUri, contentDescription = null, modifier = Modifier.size(44.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.mediaMetadata.title?.toString().orEmpty().ifBlank { "Track" }, color = SheetSilver,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.mediaMetadata.artist?.toString().orEmpty().ifBlank { "Unknown artist" },
                    color = SheetSilver.copy(alpha = .7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!highlighted) Icon(Icons.Rounded.DragHandle, contentDescription = "Hold to reorder",
                tint = SheetSilver.copy(alpha = .55f), modifier = Modifier.size(24.dp))
        }
    }
}
