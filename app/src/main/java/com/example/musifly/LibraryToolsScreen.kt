package com.example.musifly

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.data.LibraryTrackEntity
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.PlaylistVisibility
import com.example.musifly.data.SmartPlaylistEntity
import com.example.musifly.data.SmartPlaylistRepository
import com.example.musifly.data.SmartPlaylistRules
import com.example.musifly.ui.theme.BorderHairline
import com.example.musifly.ui.theme.CloudSurface
import com.example.musifly.ui.theme.CoolSlate
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.PureWhite
import com.example.musifly.ui.theme.SkyBlue
import com.example.musifly.ui.theme.SkyBlueDeep
import com.example.musifly.ui.theme.SkyTint
import com.example.musifly.ui.theme.SlateMuted
import com.example.musifly.ui.theme.SlateNavy
import com.example.musifly.ui.theme.polishedSilverText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun LibraryToolsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember(context) { MusiflyDatabase.get(context) }
    val repository = remember(db) { SmartPlaylistRepository(db.smartPlaylistDao(), db.libraryTrackDao()) }
    val playlists by repository.playlists.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<SmartPlaylistEntity?>(null) }
    var matches by remember { mutableStateOf<List<LibraryTrackEntity>>(emptyList()) }
    var name by remember { mutableStateOf("Recently neglected favorites") }
    var likedOnly by remember { mutableStateOf(true) }
    var excludePlaylists by remember { mutableStateOf(false) }
    var yearFrom by remember { mutableStateOf("2020") }
    var yearTo by remember { mutableStateOf("2024") }
    var notPlayedMonths by remember { mutableStateOf("6") }
    var minimumBpm by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var messageIsError by remember { mutableStateOf(false) }
    var newPlaylistVisibility by remember { mutableStateOf(PlaylistVisibility.PRIVATE) }
    val activeVisibility = selected?.visibilityValue ?: newPlaylistVisibility

    LaunchedEffect(selected) {
        val chosen = selected
        if (chosen == null) {
            matches = emptyList()
        } else {
            try {
                repository.observeTracks(chosen).collect { matches = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "smartPlaylist.observeTracks")
                matches = emptyList()
                message = AppErrors.friendlyMessage(error, "Could not load smart playlist tracks.")
                messageIsError = true
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = PureWhite) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "LIBRARY TOOLS",
                            color = SkyBlueDeep,
                            fontFamily = OrbitronFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Smart playlists",
                            color = PolishedPlatinum,
                            fontFamily = OrbitronFamily,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.polishedSilverText()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Build rule-based playlists that update as your library changes.",
                            color = CoolSlate,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                    Spacer(Modifier.padding(horizontal = 6.dp))
                    SkyCircleIconButton(kind = SkyGlyphKind.BACK, onClick = onBack, size = 42.dp)
                }
            }

            if (message.isNotBlank()) {
                item { MusiflyBanner(message, messageIsError) }
            }

            item {
                MusiflyCard(title = "Rule builder") {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = skyTextFieldColors()
                    )

                    Text(
                        "VISIBILITY",
                        color = SkyBlueDeep,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlaylistVisibility.entries.forEach { option ->
                            MusiflyChipButton(
                                label = option.label,
                                selected = activeVisibility == option,
                                modifier = Modifier.weight(1f)
                            ) {
                                val chosen = selected
                                if (chosen == null) {
                                    newPlaylistVisibility = option
                                } else {
                                    scope.launch {
                                        try {
                                            repository.setVisibility(chosen.id, option)
                                            selected = chosen.copy(visibility = option.name)
                                            message = "Visibility of \"${chosen.name}\" set to ${option.label}."
                                            messageIsError = false
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            AppExceptionMonitor.record(error, "smartPlaylist.setVisibility")
                                            message = AppErrors.friendlyMessage(
                                                error,
                                                "Could not change visibility. Try again."
                                            )
                                            messageIsError = true
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text(activeVisibility.description, color = CoolSlate, fontSize = 11.sp, lineHeight = 16.sp)

                    MusiflyToggleRow(
                        label = "Liked tracks only",
                        checked = likedOnly,
                        onCheckedChange = { likedOnly = it }
                    )
                    MusiflyToggleRow(
                        label = "Tracks not in any playlist",
                        checked = excludePlaylists,
                        onCheckedChange = { excludePlaylists = it }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = yearFrom,
                            onValueChange = { yearFrom = it.filter(Char::isDigit).take(4) },
                            label = { Text("Year from") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            colors = skyTextFieldColors()
                        )
                        OutlinedTextField(
                            value = yearTo,
                            onValueChange = { yearTo = it.filter(Char::isDigit).take(4) },
                            label = { Text("Year to") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            colors = skyTextFieldColors()
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = notPlayedMonths,
                            onValueChange = { notPlayedMonths = it.filter(Char::isDigit).take(2) },
                            label = { Text("Not played in months") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            colors = skyTextFieldColors()
                        )
                        OutlinedTextField(
                            value = minimumBpm,
                            onValueChange = { minimumBpm = it.filter { c -> c.isDigit() || c == '.' }.take(3) },
                            label = { Text("Minimum BPM") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            colors = skyTextFieldColors()
                        )
                    }

                    SkyButton(
                        text = if (selected == null) "Create smart playlist" else "Update selected",
                        enabled = name.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                try {
                                    val rules = SmartPlaylistRules(
                                        likedOnly = likedOnly,
                                        releaseYearFrom = yearFrom.toIntOrNull(),
                                        releaseYearTo = yearTo.toIntOrNull(),
                                        notPlayedWithinMonths = notPlayedMonths.toIntOrNull(),
                                        minimumBpm = minimumBpm.toDoubleOrNull(),
                                        notInAnyPlaylist = excludePlaylists
                                    )
                                    selected = repository.save(
                                        name.ifBlank { "Smart playlist" },
                                        rules,
                                        selected?.id,
                                        visibility = if (selected == null) newPlaylistVisibility else activeVisibility
                                    )
                                    message = "Playlist rule saved. Results update as the library changes."
                                    messageIsError = false
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    AppExceptionMonitor.record(error, "smartPlaylist.save")
                                    message = AppErrors.friendlyMessage(
                                        error,
                                        "Could not save the smart playlist. Try again."
                                    )
                                    messageIsError = true
                                }
                            }
                        }
                    )
                }
            }

            item {
                Text(
                    "SAVED RULES (${playlists.size})",
                    color = SkyBlueDeep,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (playlists.isEmpty()) {
                item {
                    MusiflyCard {
                        Text("No smart playlists yet.", color = SlateNavy, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Build a rule above and save it to see matching tracks here.",
                            color = CoolSlate,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            } else {
                items(playlists, key = SmartPlaylistEntity::id) { playlist ->
                    val isSelected = selected?.id == playlist.id
                    Surface(
                        onClick = { selected = playlist },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSelected) SkyTint else PureWhite,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) SkyBlue.copy(alpha = 0.40f) else BorderHairline
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    playlist.name,
                                    color = SlateNavy,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    "Playlist visibility · ${playlist.visibilityValue.label}",
                                    color = CoolSlate,
                                    fontSize = 11.sp
                                )
                            }
                            Spacer(Modifier.padding(horizontal = 4.dp))
                            Text(
                                if (isSelected) "SELECTED" else "OPEN",
                                color = if (isSelected) SkyBlueDeep else SlateMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            Spacer(Modifier.padding(horizontal = 3.dp))
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        try {
                                            repository.delete(playlist.id)
                                            if (selected?.id == playlist.id) selected = null
                                            message = "Deleted smart playlist"
                                            messageIsError = false
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            AppExceptionMonitor.record(error, "smartPlaylist.delete")
                                            message = AppErrors.friendlyMessage(error, "Could not delete the smart playlist.")
                                            messageIsError = true
                                        }
                                    }
                                },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete ${playlist.name}",
                                    tint = SkyBlueDeep,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (selected != null) {
                item {
                    Column(Modifier.padding(top = 6.dp)) {
                        Text(
                            selected?.name.orEmpty(),
                            color = SlateNavy,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${matches.size} matching track${if (matches.size == 1) "" else "s"}",
                            color = CoolSlate,
                            fontSize = 12.sp
                        )
                    }
                }
                if (matches.isEmpty()) {
                    item {
                        MusiflyCard {
                            Text(
                                "No tracks match this rule yet.",
                                color = CoolSlate,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    items(matches, key = LibraryTrackEntity::trackId) { track ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = CloudSurface,
                            border = BorderStroke(1.dp, BorderHairline)
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                Text(
                                    track.trackName,
                                    color = SlateNavy,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    track.artistNames.ifBlank { "Unknown artist" },
                                    color = CoolSlate,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                                val meta = listOfNotNull(
                                    track.releaseYear?.toString(),
                                    track.bpm?.let { "${it.toInt()} BPM" }
                                ).joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        meta,
                                        color = SkyBlueDeep,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.navigationBarsPadding().height(10.dp)) }
        }
    }
}
