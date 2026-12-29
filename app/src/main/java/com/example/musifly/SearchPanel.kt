package com.example.musifly

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import coil.compose.AsyncImage
import com.example.musifly.data.ImportedPlaylistMetaEntity
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.RecentSearchEntity
import com.example.musifly.importing.ImportedPlaylistSummary
import com.example.musifly.playback.QueueManager
import com.example.musifly.playback.QueueActionMenu
import com.example.musifly.playback.PlaybackPreferencesRepository
import com.example.musifly.playback.StreamQuality
import com.example.musifly.streaming.CatalogSearchRepository
import com.example.musifly.streaming.SearchResultTrack
import com.example.musifly.social.PrivacySettingsRepository
import com.example.musifly.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID
import androidx.compose.ui.unit.Dp
import com.example.musifly.importing.ImportedPlaylistRepository

/** Home navigation entry point for the same search panel used by the full player. */
@Composable
fun SearchRoute(
    controller: MediaController?,
    quality: StreamQuality,
    preferencesRepository: PlaybackPreferencesRepository,
    bottomPadding: Dp,
    externalQuery: String? = null,
    onExternalQueryConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val database = remember(context) { MusiflyDatabase.get(context) }
    val editDao = remember(database) { database.playlistEditDao() }
    val summaries by remember(editDao) { editDao.observePlaylistCounts() }.collectAsState(initial = emptyList())
    val playlists = remember(summaries) { ImportedPlaylistRepository.summariesFromMemberships(summaries) }
    val scope = rememberCoroutineScope()
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottomPadding)
    ) {
        item {
            SearchPanel(
                database = database, controller = controller, quality = quality,
                onQuality = { selected ->
                    scope.launch {
                        try {
                            preferencesRepository.setQuality(selected)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            AppExceptionMonitor.record(error, "Search quality")
                        }
                    }
                },
                playlists = playlists, externalQuery = externalQuery,
                onExternalQueryConsumed = onExternalQueryConsumed
            )
        }
    }
}

@Composable
fun SearchPanel(
    database: MusiflyDatabase,
    controller: MediaController?,
    quality: StreamQuality,
    onQuality: (StreamQuality) -> Unit,
    playlists: List<ImportedPlaylistSummary>,
    externalQuery: String? = null,
    onExternalQueryConsumed: () -> Unit = {}
) {
    val dao = remember(database) { database.recentSearchDao() }
    val edits = remember(database) { database.playlistEditDao() }
    val queries by remember(dao) { dao.observe("query") }.collectAsState(initial = emptyList())
    val recentTracks by remember(dao) { dao.observe("track") }.collectAsState(initial = emptyList())
    val repository = remember(dao) { CatalogSearchRepository(dao) }
    val context = LocalContext.current
    val privacy = remember(context) { PrivacySettingsRepository(context) }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResultTrack>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var adding by remember { mutableStateOf<SearchResultTrack?>(null) }

    fun search(text: String) {
        val term = text.trim()
        if (term.isEmpty()) return
        searchJob?.cancel()
        query = term
        searching = true
        searched = false
        results = emptyList()
        message = ""
        searchJob = scope.launch {
            try {
                if (!privacy.current().isPrivateActive()) dao.upsert(RecentSearchEntity(
                    id = "query:${term.lowercase()}", kind = "query", query = term,
                    title = "", artist = "", sourceUrl = "", artworkUrl = "",
                    platform = "", durationMs = 0, updatedAtMs = System.currentTimeMillis()
                ))
                dao.trim("query")
                results = repository.search(term)
                searched = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Search could not be completed. Please try again."
            } finally {
                if (query == term) searching = false
            }
        }
    }

    val consumeExternalQuery by rememberUpdatedState(onExternalQueryConsumed)
    LaunchedEffect(externalQuery) {
        if (!externalQuery.isNullOrBlank()) {
            search(externalQuery)
            consumeExternalQuery()
        }
    }

    fun play(track: SearchResultTrack, list: List<SearchResultTrack>) {
        val player = controller ?: run {
            message = "Player is connecting. Please try again."
            return
        }
        val index = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        message = ""
        QueueManager.loadSearchQueue(player, list, index, quality) { message = it }
    }

    fun addToPlaylist(track: SearchResultTrack, key: String, name: String, create: Boolean, description: String = "") {
        scope.launch {
            try {
                if (create) edits.upsert(ImportedPlaylistMetaEntity(key, name, description, sourcePlatform = "MUSIFLY_CUSTOM"))
                val entry = edits.getLibraryTrack(track.id) ?: track.libraryTrack().also {
                    edits.upsertLibraryTrack(it)
                }
                if (entry.artworkUrl.isBlank() && track.artworkUrl.isNotBlank()) {
                    database.libraryTrackDao().updateTrackArtwork(entry.trackId, track.artworkUrl)
                }
                val added = edits.copyTrackToPlaylist(entry, key)
                message = if (added) "Added to $name" else "Already in $name"
                adding = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Could not add the track to the playlist."
                adding = null
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().silverGlassCard(RoundedCornerShape(24.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("SEARCH", color = ChromeSilver, fontFamily = OrbitronFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                searchJob?.cancel()
                searching = false
                searched = false
                results = emptyList()
                message = ""
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search song or track") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = {
                    searchJob?.cancel()
                    query = ""
                    results = emptyList()
                    searching = false
                    searched = false
                    message = ""
                }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search(query) }),
            shape = RoundedCornerShape(18.dp),
            colors = skyTextFieldColors()
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StreamQuality.entries.forEach { option ->
                FilterChip(selected = quality == option, onClick = { onQuality(option) }, label = { Text(option.label) })
            }
        }
        Button(onClick = { search(query) }, enabled = query.isNotBlank() && !searching, modifier = Modifier.fillMaxWidth()) {
            Text("Search")
        }
        if (searching) CircularProgressIndicator(Modifier.size(24.dp))
        if (message.isNotBlank()) Text(message, color = ChromeSilver, fontSize = 13.sp)
        if (query.isBlank()) {
            Text(
                "Recent Searches",
                color = PolishedPlatinum,
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                letterSpacing = 0.8.sp,
                modifier = Modifier.polishedSilverText()
            )
            if (queries.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent queries", Modifier.weight(1f), color = PlatinumWhite, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { scope.launch { dao.clear("query") } }) { Text("Clear") }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    queries.forEach { recent ->
                        Surface(
                            onClick = { search(recent.query) }, shape = RoundedCornerShape(50),
                            color = Color(0xFF252C36), border = BorderStroke(1.dp, ChromeSilver.copy(alpha = .45f))
                        ) { Text(recent.query, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = PlatinumWhite) }
                    }
                }
            }
            if (recentTracks.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recently played from Search", Modifier.weight(1f), color = PlatinumWhite, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { scope.launch { dao.clear("track") } }) { Text("Clear") }
                }
                recentTracks.forEach { recent ->
                    val track = recent.toSearchTrack()
                    SearchTrackRow(track, "Replay", controller, onPlay = { play(track, listOf(track)) }, onAdd = { adding = track })
                }
            }
        } else if (searched) {
            Text("Results", color = PolishedPlatinum, fontFamily = OrbitronFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = 0.8.sp)
            if (results.isEmpty()) Text("No matching tracks found.", color = CoolSlate)
            results.forEach { track ->
                SearchTrackRow(track, "Play", controller, onPlay = { play(track, results) }, onAdd = { adding = track })
            }
        }
    }
    adding?.let { track ->
        MoveToPlaylistSheet(
            playlists = playlists.filter { it.sourcePlatform == "MUSIFLY_CUSTOM" },
            sourcePlaylistId = null, onDismiss = { adding = null }, customOnly = true,
            onSelectDestination = { addToPlaylist(track, it.key, it.name, false) },
            onCreatePlaylist = { name, description, _ -> addToPlaylist(track, "musifly-${UUID.randomUUID()}", name, true, description) }
        )
    }
}

private fun RecentSearchEntity.toSearchTrack() = SearchResultTrack(
    title, artist, sourceUrl, artworkUrl, durationMs, platform
)

@Composable
private fun SearchTrackRow(track: SearchResultTrack, action: String, controller: MediaController?, onPlay: () -> Unit, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF171C24))
            .clickable(onClick = onPlay).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.artworkUrl.takeIf(String::isNotBlank), contentDescription = null,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF303844))
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = ChromeSilver, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val seconds = track.durationMs / 1000
            val duration = if (seconds > 0) " · ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}" else ""
            Text(track.artist + duration, color = CoolSlate, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (action == "Replay") {
            TextButton(onClick = onPlay) { Text("Replay") }
            TextButton(onClick = onAdd) {
                Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, tint = ChromeSilver)
                Text("Add")
            }
        } else {
            IconButton(onClick = onAdd) { Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Add to playlist", tint = ChromeSilver) }
        }
        QueueActionMenu(controller, QueueManager.mediaItem(track.libraryTrack()))
    }
}
