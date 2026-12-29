package com.example.musifly

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.importing.ImportedPlaylistSummary
import com.example.musifly.ui.theme.ChromeSilver
import com.example.musifly.ui.theme.ObsidianBlack
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PlatinumWhite
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.polishedSilverText

private val destinationPlatforms = listOf(
    "SPOTIFY" to "Spotify",
    "YOUTUBE_MUSIC" to "YouTube Music",
    "APPLE_MUSIC" to "Apple Music",
    "AMAZON_MUSIC" to "Amazon Music",
    "MUSIFLY_CUSTOM" to "My Playlists (Musifly)",
    "LOCAL_CSV" to "Custom / Local"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveToPlaylistSheet(
    playlists: List<ImportedPlaylistSummary>,
    sourcePlaylistId: String?,
    onDismiss: () -> Unit,
    onSelectDestination: (ImportedPlaylistSummary) -> Unit,
    onCreatePlaylist: (name: String, description: String, sourcePlatform: String) -> Unit,
    customOnly: Boolean = false
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var creating by remember { mutableStateOf(false) }
    var showCustomCreateDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newDescription by remember { mutableStateOf("") }
    val creationPlatforms = if (customOnly) listOf("MUSIFLY_CUSTOM" to "My Playlists (Musifly)") else destinationPlatforms
    var newPlatform by remember(sourcePlaylistId, playlists, customOnly) {
        mutableStateOf(
            playlists.firstOrNull { it.key == sourcePlaylistId }?.sourcePlatform
                ?: "MUSIFLY_CUSTOM"
        )
    }
    val grouped = remember(playlists, sourcePlaylistId) {
        playlists.filterNot { it.key == sourcePlaylistId }.groupBy { it.sourcePlatform }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0B0E14),
        contentColor = PlatinumWhite,
        dragHandle = {
            Surface(
                Modifier.padding(top = 10.dp),
                color = ChromeSilver.copy(alpha = 0.65f),
                shape = RoundedCornerShape(50)
            ) { androidx.compose.foundation.layout.Box(Modifier.size(width = 38.dp, height = 4.dp)) }
        }
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text(
                "Select Destination Playlist",
                color = PolishedPlatinum,
                fontFamily = OrbitronFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(top = 12.dp, bottom = 14.dp).polishedSilverText()
            )
            Surface(
                onClick = {
                    if (customOnly) showCustomCreateDialog = true else creating = !creating
                },
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF171C24),
                border = BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = ChromeSilver)
                    Text(
                        if (!customOnly && creating) "Cancel new playlist" else "Create New Playlist",
                        color = PlatinumWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (creating) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(60) },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PlatinumWhite,
                            unfocusedTextColor = PlatinumWhite,
                            focusedBorderColor = ChromeSilver,
                            unfocusedBorderColor = ChromeSilver.copy(alpha = 0.45f),
                            focusedLabelColor = ChromeSilver,
                            unfocusedLabelColor = ChromeSilver.copy(alpha = 0.7f),
                            cursorColor = ChromeSilver
                        )
                    )
                    OutlinedTextField(
                        value = newDescription,
                        onValueChange = { newDescription = it.take(240) },
                        label = { Text("Description (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PlatinumWhite,
                            unfocusedTextColor = PlatinumWhite,
                            focusedBorderColor = ChromeSilver,
                            unfocusedBorderColor = ChromeSilver.copy(alpha = 0.45f),
                            focusedLabelColor = ChromeSilver,
                            unfocusedLabelColor = ChromeSilver.copy(alpha = 0.7f),
                            cursorColor = ChromeSilver
                        )
                    )
                    Text("SAVE IN", color = ChromeSilver, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    creationPlatforms.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (platform, label) ->
                                val selected = newPlatform == platform
                                Surface(
                                    onClick = { newPlatform = platform },
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) ChromeSilver else Color(0xFF171C24),
                                    border = BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.45f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        label,
                                        color = if (selected) ObsidianBlack else PlatinumWhite,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                    Button(
                        onClick = { onCreatePlaylist(newName.trim(), newDescription.trim(), newPlatform) },
                        enabled = newName.isNotBlank(),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = ChromeSilver, contentColor = ObsidianBlack),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Create & Select", fontWeight = FontWeight.Bold) }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                creationPlatforms.forEach { (platform, label) ->
                    val platformPlaylists = grouped[platform].orEmpty()
                    if (platformPlaylists.isNotEmpty()) {
                        item(key = "platform-$platform") {
                            Text(
                                label.uppercase(),
                                color = ChromeSilver,
                                fontSize = 10.sp,
                                letterSpacing = 1.3.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 9.dp, bottom = 2.dp)
                            )
                        }
                        items(platformPlaylists, key = { it.key }) { playlist ->
                            Surface(
                                onClick = { onSelectDestination(playlist) },
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF171C24),
                                border = BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.22f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = ChromeSilver)
                                    Column(Modifier.weight(1f)) {
                                        Text(playlist.name, color = PlatinumWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${playlist.trackCount} tracks · ${playlist.platformLabel}", color = ChromeSilver.copy(alpha = 0.8f), fontSize = 11.sp)
                                    }
                                    Text("›", color = ChromeSilver, fontSize = 23.sp)
                                }
                            }
                        }
                    }
                }
                if (grouped.isEmpty()) {
                    item {
                        Text(
                            "Create a playlist to choose it as the destination.",
                            color = ChromeSilver,
                            fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp)
                        )
                    }
                }
                item { androidx.compose.foundation.layout.Spacer(Modifier.size(22.dp)) }
            }
        }
    }
    if (showCustomCreateDialog) {
        CreateCustomPlaylistDialog(
            onDismiss = { showCustomCreateDialog = false },
            onCreate = { name, description ->
                showCustomCreateDialog = false
                onCreatePlaylist(name, description, "MUSIFLY_CUSTOM")
            }
        )
    }
}
