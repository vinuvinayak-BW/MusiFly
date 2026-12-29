@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.example.musifly.offline

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.OfflineCachedTrackEntity
import com.example.musifly.data.OfflineTrackEntity
import com.example.musifly.playback.QueueActionMenu
import com.example.musifly.ui.theme.BrushedSilver
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.polishedSilverText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Obsidian = Color(0xFF0C0F14)
private val Silver = Color(0xFFE2E8F0)

private data class BackupEntry(
    val local: OfflineCachedTrackEntity? = null,
    val download: OfflineTrackEntity? = null
) {
    val count get() = local?.playCount ?: download?.playCount ?: 0
    val lastPlayed get() = local?.lastPlayedAtMs ?: download?.lastPlayedAtMs ?: 0L
    val id get() = local?.cacheKey ?: "download:${download?.fileName}"
}

@Composable
fun rememberOfflineSnapshot(): OfflineSnapshot {
    val context = LocalContext.current.applicationContext
    val inventory = remember(context) { offlineInventory(context) }
    return inventory.collectAsState(initial = OfflineSnapshot()).value
}

@Composable
fun rememberIsOnline(): Boolean {
    val context = LocalContext.current.applicationContext
    return remember(context) { OfflineConnectivity.get(context).isOnline }.collectAsState().value
}

@Composable
fun OfflineModePill() {
    if (!rememberIsOnline()) {
        Surface(color = Obsidian, shape = RoundedCornerShape(50), border = BorderStroke(1.dp, Silver.copy(alpha = .2f))) {
            Text("Offline Mode • Playing Cached Tracks", Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                color = Silver, fontSize = androidx.compose.ui.unit.TextUnit.Unspecified)
        }
    }
}

@Composable
fun OfflineBackupCard(snapshot: OfflineSnapshot, onOpen: () -> Unit) {
    Surface(onClick = onOpen, modifier = Modifier.fillMaxWidth(), color = Obsidian,
        shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Silver.copy(alpha = .2f))) {
        Column(Modifier.padding(18.dp)) {
            Text(
                "↓  Offline Backup",
                color = PolishedPlatinum,
                fontFamily = OrbitronFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.polishedSilverText()
            )
            Text("${snapshot.count} cached tracks", color = BrushedSilver.copy(alpha = .85f))
        }
    }
}

@Composable
fun OfflineBackupScreen(controller: MediaController?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current.applicationContext
    val snapshot = rememberOfflineSnapshot()
    val online = rememberIsOnline()
    val scope = rememberCoroutineScope()
    var mostPlayed by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            var failures = 0
            withContext(Dispatchers.IO) {
                uris.forEach { uri ->
                    try { OfflineCacheManager.get(context).addDocument(uri) }
                    catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) { failures++ }
                }
            }
            message = if (failures > 0) "Could not add $failures audio file(s)." else
                "Local audio added. Play a track to cache it for offline listening."
        }
    }
    val entries = (snapshot.cachedTracks.map { BackupEntry(local = it) } +
        snapshot.downloads.map { BackupEntry(download = it) }).sortedWith(
        if (mostPlayed) compareByDescending<BackupEntry> { it.count }.thenByDescending { it.lastPlayed }
        else compareByDescending { it.lastPlayed }
    )
    val local = entries.mapNotNull { it.local }
    fun playLocal(tracks: List<OfflineCachedTrackEntity>, index: Int) {
        val player = controller ?: return
        val manager = OfflineCacheManager.getOrNull(context) ?: run {
            message = "Offline cache unavailable."
            return
        }
        player.setMediaItems(tracks.map(manager::mediaItem), index, 0L)
        player.prepare()
        player.play()
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OutlinedButton(onClick = onBack) { Text("‹ Library") }
            Text(
                "Offline Backup",
                color = PolishedPlatinum,
                fontFamily = OrbitronFamily,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.polishedSilverText()
            )
            Text("${snapshot.count} verified tracks", color = BrushedSilver.copy(alpha = .85f))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !mostPlayed, onClick = { mostPlayed = false }, label = { Text("Most recent") })
                FilterChip(selected = mostPlayed, onClick = { mostPlayed = true }, label = { Text("Most played") })
            }
        }
        items(entries, key = { it.id }) { entry ->
            val track = entry.local
            val download = entry.download
            if (track != null) {
                OfflineTrackLine(track.title, track.artist, controller != null,
                    controller, OfflineCacheManager.get(context).mediaItem(track)) { playLocal(local, local.indexOf(track)) }
            } else if (download != null) {
                val audio = EncryptedOfflineAudio(context, MusiflyDatabase.get(context).offlineTrackDao())
                OfflineTrackLine(download.title, download.artist, controller != null, controller, audio.mediaItem(download)) {
                    val player = controller ?: return@OfflineTrackLine
                    player.setMediaItem(audio.mediaItem(download))
                    player.prepare()
                    player.play()
                }
            }
        }
        item {
            OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }) { Text("Add local audio") }
            Text("Local files are cached as they play. Only complete copies appear above.", color = Silver.copy(alpha = .7f))
            if (message.isNotBlank()) Text(message, color = Silver)
        }
        items(snapshot.localTracks.filterNot { track -> snapshot.cachedTracks.any { it.cacheKey == track.cacheKey } },
            key = { "pending:${it.cacheKey}" }) { track ->
            OfflineTrackLine(track.title, "${track.artist} · Not cached", online && controller != null) {
                playLocal(listOf(track), 0)
            }
        }
    }
}

@Composable
private fun OfflineTrackLine(title: String, subtitle: String, enabled: Boolean,
    controller: MediaController? = null, item: MediaItem? = null, onPlay: () -> Unit) {
    Surface(color = Obsidian, shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Silver.copy(alpha = .2f))) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Silver)
                Text(subtitle, color = Silver.copy(alpha = .7f))
            }
            OutlinedButton(onClick = onPlay, enabled = enabled) { Text("Play") }
            if (item != null) QueueActionMenu(controller, item)
        }
    }
}

@Composable
fun OfflineCacheSettings() {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { OfflineCachePreferences(context) }
    val limit by prefs.limitBytes.collectAsState(initial = OfflineCachePreferences.DEFAULT)
    val snapshot = rememberOfflineSnapshot()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    Surface(color = Obsidian, shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Silver.copy(alpha = .2f))) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Offline audio cache", color = Silver)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OfflineCachePreferences.LIMITS.forEach { bytes ->
                    FilterChip(selected = bytes == limit, onClick = { scope.launch { prefs.setLimit(bytes) } },
                        label = { Text(when (bytes) {
                            OfflineCachePreferences.DEFAULT -> "1 GB"
                            2048L * OfflineCachePreferences.MB -> "2 GB"
                            else -> "500 MB"
                        }) })
                }
            }
            OutlinedButton(onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { OfflineCacheManager.get(context).clear() }
                    message = "Offline cache cleared. Encrypted downloads are kept."
                }
            }) { Text("Clear Offline Cache · ${snapshot.usedBytes / OfflineCachePreferences.MB} MB") }
            if (message.isNotBlank()) Text(message, color = Silver)
        }
    }
}
