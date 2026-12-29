package com.example.musifly

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.importing.ImportPlatform
import com.example.musifly.importing.ImportedPlaylist
import com.example.musifly.importing.LocalPlaylistFileImporter
import com.example.musifly.importing.saveImportedPlaylist
import com.example.musifly.ui.theme.ChromeSilver
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PlatinumWhite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val ImportCardBackground = Color(0xFF14171D)
private val ImportCardBorder = Color(0xFF242A33)
private val ImportCsvButtonBackground = Color(0xFF1B2028)
private val ImportCoolGray = Color(0xFF94A3B8)

/**
 * Compact Home import hub: a four-platform launcher (Spotify, Apple Music,
 * YouTube Music, Amazon Music) plus a slim CSV / backup file importer.
 */
@Composable
fun ImportPlaylistsCard(
    modifier: Modifier = Modifier,
    onSelectPlatform: (ImportPlatform) -> Unit = {},
    onImportComplete: (ImportedPlaylist, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val database = remember(context) { MusiflyDatabase.get(context) }
    val fileImporter = remember { LocalPlaylistFileImporter() }
    var csvBusy by remember { mutableStateOf(false) }
    var csvMessage by remember { mutableStateOf("") }
    var csvMessageIsError by remember { mutableStateOf(false) }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || csvBusy) return@rememberLauncherForActivityResult
        csvBusy = true
        csvMessage = ""
        csvMessageIsError = false
        scope.launch {
            try {
                val playlist = fileImporter.import(context, uri)
                val saved = saveImportedPlaylist(database, playlist)
                csvMessage = "Imported \"${playlist.title}\" · $saved track${if (saved == 1) "" else "s"}."
                csvMessageIsError = false
                onImportComplete(playlist, saved)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "homeCsvImport")
                csvMessage = AppErrors.friendlyMessage(
                    error,
                    "Could not read that backup file. Choose a .csv, .json or .m3u file and try again."
                )
                csvMessageIsError = true
            } finally {
                csvBusy = false
            }
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(ImportCardBackground)
            .border(1.dp, ImportCardBorder, RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 16.dp)
    ) {
        Column(Modifier.padding(horizontal = 2.dp)) {
            Text(
                text = "IMPORT FROM",
                color = ChromeSilver,
                fontFamily = OrbitronFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Clean all imports from all site source",
                color = ImportCoolGray,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Top
        ) {
            ImportLauncherPlatforms.forEach { platform ->
                PlatformLauncherTile(
                    platform = platform,
                    onClick = { onSelectPlatform(platform) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Surface(
            onClick = { if (!csvBusy) csvPicker.launch(SPOTIFY_CSV_MIME_TYPES) },
            enabled = !csvBusy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
            color = ImportCsvButtonBackground,
            border = BorderStroke(1.dp, Color(0xFF2A303B))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (csvBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = ChromeSilver,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = ChromeSilver,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (csvBusy) "Importing backup…" else "Import CSV / Backup File",
                    color = PlatinumWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        if (csvMessage.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            MusiflyBanner(csvMessage, csvMessageIsError)
        }
    }
}

@Composable
private fun PlatformLauncherTile(
    platform: ImportPlatform,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(top = 2.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PlatformBrandIcon(platform = platform, size = 56.dp)
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(32.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Text(
                text = platform.importDisplayName(),
                color = PlatinumWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 15.sp,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

internal fun clipboardText(context: Context): String? {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return runCatching { clip.getItemAt(0).coerceToText(context)?.toString() }
        .getOrNull()
        ?.trim()
        ?.takeIf { it.isNotBlank() }
}

/** CSV types used by backup exports/files shared from streaming apps. */
private val SPOTIFY_CSV_MIME_TYPES = arrayOf(
    "text/csv",
    "text/comma-separated-values",
    "application/csv",
    "text/plain",
    "application/json",
    "audio/x-mpegurl",
    "*/*"
)
