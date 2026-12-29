package com.example.musifly

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun CreateCustomPlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, description: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = Color(0xFF12161D),
        titleContentColor = Color(0xFFF8FAFC),
        textContentColor = Color(0xFFCBD5E1),
        title = { Text("Create New Playlist", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(70) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Playlist Title") },
                    singleLine = true,
                    colors = playlistFieldColors()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(240) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Description (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    colors = playlistFieldColors()
                )
                Text("Saved privately in My Playlists (Musifly).", color = Color(0xFF94A3B8), modifier = Modifier.padding(start = 2.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { onCreate(title.trim(), description.trim()) }) {
                Text("Create", color = Color(0xFFE2E8F0), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Color(0xFF94A3B8)) } },
        modifier = Modifier.border(BorderStroke(1.dp, Color(0xFF8994A3)), RoundedCornerShape(26.dp))
    )
}

@Composable
private fun playlistFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color(0xFFF8FAFC),
    unfocusedTextColor = Color(0xFFE2E8F0),
    focusedBorderColor = Color(0xFFE2E8F0),
    unfocusedBorderColor = Color(0x667F8A99),
    focusedLabelColor = Color(0xFFE2E8F0),
    unfocusedLabelColor = Color(0xFF94A3B8),
    cursorColor = Color(0xFFF8FAFC)
)
