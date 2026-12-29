package com.example.musifly

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.musifly.ui.theme.ChromeSilver
import com.example.musifly.ui.theme.DimSlate
import com.example.musifly.ui.theme.ErrorRed
import com.example.musifly.ui.theme.GlassOutline
import com.example.musifly.ui.theme.GlassSurface
import com.example.musifly.ui.theme.GlassSurfaceHigh
import com.example.musifly.ui.theme.MetallicGray
import com.example.musifly.ui.theme.ObsidianBlack
import com.example.musifly.ui.theme.PlatinumWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Lightweight row model shared by edit mode for user playlists and imported playlists. */
data class EditablePlaylistTrack(
    val id: String,
    val title: String,
    val artist: String
)

/**
 * Full-screen Playlist Edit Mode used by every playlist detail screen.
 *
 *  - Rename the playlist and update its description.
 *  - Remove tracks with the delete icon.
 *  - Reorder tracks by long-pressing the drag handle (`detectDragGesturesAfterLongPress`).
 *    The picked-up card scales to 1.04f, rises with a 14.dp chrome-tinted shadow, gets a
 *    Chrome Silver border (`#E2E8F0`) with a `#33E2E8F0` glow, and surrounding rows shift
 *    via `animateItem()`.
 *  - Tapping Done/Save sends the final order and removed ids to the caller for Room persistence.
 */
@Composable
fun PlaylistEditMode(
    playlistKey: String,
    initialName: String,
    initialDescription: String,
    initialTracks: List<EditablePlaylistTrack>,
    modifier: Modifier = Modifier,
    saveLabel: String = "Done",
    saving: Boolean = false,
    onTransferSelected: (trackIds: List<String>, move: Boolean) -> Unit = { _, _ -> },
    onCancel: () -> Unit,
    onSave: (
        name: String,
        description: String,
        orderedTracks: List<EditablePlaylistTrack>,
        removedIds: Set<String>
    ) -> Unit
) {
    var name by remember(playlistKey) { mutableStateOf(initialName) }
    var description by remember(playlistKey) { mutableStateOf(initialDescription) }
    var tracks by remember(playlistKey) { mutableStateOf(initialTracks) }
    val originalIds = remember(playlistKey) { initialTracks.map { it.id }.toSet() }
    var draggingId by remember(playlistKey) { mutableStateOf<String?>(null) }
    var selectedIds by remember(playlistKey) { mutableStateOf<Set<String>>(emptySet()) }
    var draggedDistance by remember(playlistKey) { mutableFloatStateOf(0f) }
    val listState = rememberLazyListState()
    val autoScrollEdgePx = with(LocalDensity.current) { 72.dp.toPx() }

    val removedIds = remember(tracks, originalIds) {
        originalIds - tracks.map { it.id }.toSet()
    }

    // Gentle auto-scroll when the picked-up row is dragged near the top/bottom edge.
    LaunchedEffect(draggingId) {
        val id = draggingId ?: return@LaunchedEffect
        while (isActive) {
            val layout = listState.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.key == id }
            if (item == null) {
                delay(16)
                continue
            }
            val center = item.offset + draggedDistance + item.size / 2f
            val scroll = when {
                center < layout.viewportStartOffset + autoScrollEdgePx -> -28f
                center > layout.viewportEndOffset - autoScrollEdgePx -> 28f
                else -> 0f
            }
            if (scroll != 0f) {
                val consumed = listState.scrollBy(scroll)
                if (consumed != 0f) draggedDistance += consumed
            }
            delay(16)
        }
    }

    fun moveDraggedTrack(track: EditablePlaylistTrack, deltaY: Float) {
        draggedDistance += deltaY
        val visible = listState.layoutInfo.visibleItemsInfo
        val current: LazyListItemInfo = visible.firstOrNull { it.key == track.id } ?: return
        val pointerCenter = current.offset + draggedDistance + current.size / 2f
        val target = visible.firstOrNull { info ->
            info.key != track.id && pointerCenter >= info.offset && pointerCenter <= info.offset + info.size
        } ?: return
        val targetKey = target.key as? String ?: return
        val from = tracks.indexOfFirst { it.id == track.id }
        val to = tracks.indexOfFirst { it.id == targetKey }
        if (from < 0 || to < 0 || from == to) return
        val updated = tracks.toMutableList()
        val moved = updated.removeAt(from)
        updated.add(to, moved)
        tracks = updated
        // The picked-up composable jumps to the swapped slot; compensate so it stays under the finger.
        draggedDistance -= (target.offset - current.offset)
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = if (selectedIds.isEmpty()) 32.dp else 112.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
        item(key = "edit-header") {
            MusiflyCard(title = "EDITING PLAYLIST") {
                Text(
                    "Rename or reorder tracks. Select songs to move or copy them to another playlist.",
                    color = MusiflyPalette.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Playlist title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = skyTextFieldColors()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(200) },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = skyTextFieldColors()
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${tracks.size} track${if (tracks.size == 1) "" else "s"}",
                        color = MusiflyPalette.TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (removedIds.isNotEmpty()) {
                        Text(
                            "${removedIds.size} removed",
                            color = ErrorRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "edit-empty") {
                MusiflyCard {
                    Text(
                        "No tracks left in this playlist. Cancel to keep the original list or tap $saveLabel to save the empty playlist.",
                        color = MusiflyPalette.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }

        itemsIndexed(
            items = tracks,
            key = { _, track -> track.id }
        ) { index, track ->
            val isDragging = draggingId == track.id
            val scale by animateFloatAsState(
                targetValue = if (isDragging) 1.04f else 1f,
                animationSpec = tween(140),
                label = "playlistDragScale"
            )
            val shadowRise by animateDpAsState(
                targetValue = if (isDragging) 14.dp else 0.dp,
                animationSpec = tween(140),
                label = "playlistDragShadow"
            )
            val borderColor by animateColorAsState(
                targetValue = if (isDragging) ChromeSilver else GlassOutline,
                animationSpec = tween(140),
                label = "playlistDragBorder"
            )
            val shape = RoundedCornerShape(14.dp)
            val baseModifier = Modifier
                .fillMaxWidth()
                .then(if (isDragging) Modifier.zIndex(1f) else Modifier.animateItem())
                .graphicsLayer {
                    translationY = if (isDragging) draggedDistance else 0f
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(
                    elevation = shadowRise,
                    shape = shape,
                    clip = false,
                    ambientColor = Color(0x33E2E8F0),
                    spotColor = Color(0x33E2E8F0)
                )
                .clip(shape)
                .background(
                    if (isDragging) GlassSurfaceHigh else GlassSurface,
                    shape
                )
                .border(1.dp, borderColor, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp)

            Row(
                modifier = baseModifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${index + 1}",
                    color = if (isDragging) ChromeSilver else MusiflyPalette.Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(22.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title,
                        color = PlatinumWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track.artist.ifBlank { "Unknown artist" },
                        color = MetallicGray,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { tracks = tracks.filterNot { it.id == track.id } },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove ${track.title}",
                        tint = ErrorRed.copy(alpha = 0.9f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Checkbox(
                    checked = track.id in selectedIds,
                    onCheckedChange = { checked ->
                        selectedIds = if (checked) selectedIds + track.id else selectedIds - track.id
                    }
                )
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(
                            if (isDragging) ChromeSilver.copy(alpha = 0.20f) else Color.Transparent
                        )
                        .pointerInput(track.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingId = track.id
                                    draggedDistance = 0f
                                },
                                onDragEnd = {
                                    draggingId = null
                                    draggedDistance = 0f
                                },
                                onDragCancel = {
                                    draggingId = null
                                    draggedDistance = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (draggingId == track.id) {
                                        moveDraggedTrack(track, dragAmount.y)
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = "Long-press and drag to reorder ${track.title}",
                        tint = if (isDragging) ChromeSilver else MetallicGray,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        item(key = "edit-footer") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MusiflyChipButton(
                    label = "Cancel",
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                    onClick = onCancel
                )
                Button(
                    onClick = { onSave(name, description, tracks, removedIds) },
                    enabled = name.isNotBlank() && !saving,
                    modifier = Modifier.weight(1.4f).height(48.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ChromeSilver,
                        contentColor = ObsidianBlack,
                        disabledContainerColor = GlassSurfaceHigh,
                        disabledContentColor = DimSlate
                    )
                ) {
                    Text(
                        text = if (saving) "Saving…" else saveLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        }

        if (selectedIds.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xEE0B0E14))
                    .border(1.dp, ChromeSilver.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onTransferSelected(selectedIds.toList(), true) },
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = ChromeSilver, contentColor = ObsidianBlack)
                ) { Text("Move (${selectedIds.size})", fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { onTransferSelected(selectedIds.toList(), false) },
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlassSurfaceHigh,
                        contentColor = PlatinumWhite
                    )
                ) { Text("Copy (${selectedIds.size})", fontWeight = FontWeight.Bold) }
            }
        }
    }
}
