package com.example.musifly.importing

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Imports `.csv`, `.json` and `.m3u` playlist files picked with the system document picker. */
class LocalPlaylistFileImporter {
    suspend fun import(
        context: Context,
        uri: Uri,
        source: PlaylistSource = PlaylistSource.LOCAL_FILE
    ): ImportedPlaylist = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(context, uri) ?: "Imported playlist"
        val extension = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val text = context.contentResolver.openInputStream(uri)
            ?.bufferedReader()
            ?.use { it.readText() }
            ?: throw IllegalStateException("The selected file could not be read.")
        val tracks = when (extension) {
            "m3u", "m3u8" -> parseM3u(text)
            "csv" -> parseCsv(text)
            "json" -> parseJson(text)
            else -> throw IllegalArgumentException("Unsupported file type. Choose a .csv, .json or .m3u playlist.")
        }.distinctBy { it.title.lowercase(Locale.ROOT) to it.artist.lowercase(Locale.ROOT) }
        if (tracks.isEmpty()) {
            throw IllegalStateException("No tracks were found in that file.")
        }
        ImportedPlaylist(
            title = displayName.substringBeforeLast('.').ifBlank { "Imported playlist" },
            source = source,
            tracks = tracks,
            playlistId = uri.toString()
        )
    }

    private fun parseM3u(text: String): List<ImportedTrack> = buildList {
        var pendingInfo: String? = null
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF") -> pendingInfo = line.substringAfter(',', "").trim()
                line.startsWith("#") -> Unit
                else -> {
                    val info = pendingInfo
                    pendingInfo = null
                    val (artist, title) = splitArtistTitle(info)
                        ?: ("" to line.substringAfterLast('/').substringBefore('?').ifBlank { line })
                    if (title.isNotBlank()) add(ImportedTrack(title, artist))
                }
            }
        }
    }

    private fun splitArtistTitle(value: String?): Pair<String, String>? {
        if (value.isNullOrBlank()) return null
        val separator = value.indexOf(" - ")
        return if (separator > 0) {
            value.substring(0, separator).trim() to value.substring(separator + 3).trim()
        } else {
            "" to value.trim()
        }
    }

    /**
     * Reads standard CSV exports (Exportify, TuneMyMusic, generic "title, artist" lists).
     * Columns are matched by header name, so extra Album/ISRC columns are handled cleanly.
     */
    private fun parseCsv(text: String): List<ImportedTrack> {
        val rows = parseCsvRows(text.removePrefix("\uFEFF"))
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase(Locale.ROOT) }
        val titleIndex = header.indexOfFirst { it in TITLE_HEADERS }
        val artistIndex = header.indexOfFirst { it in ARTIST_HEADERS }
        val isrcIndex = header.indexOfFirst { it == "isrc" }
        val artworkIndex = header.indexOfFirst { it in setOf("artworkurl", "artwork_url", "image", "image_url", "album cover url") }
        val hasHeader = titleIndex >= 0 || artistIndex >= 0
        val dataRows = if (hasHeader) rows.drop(1) else rows
        val titleColumn = if (titleIndex >= 0) titleIndex else 0
        val artistColumn = if (artistIndex >= 0) artistIndex else 1
        return dataRows.mapNotNull { row ->
            val title = row.getOrNull(titleColumn)?.trim().orEmpty()
            if (title.isBlank()) {
                null
            } else {
                ImportedTrack(
                    title = title,
                    artist = row.getOrNull(artistColumn)?.trim().orEmpty(),
                    isrc = if (isrcIndex >= 0) row.getOrNull(isrcIndex)?.trim().orEmpty() else "",
                    artworkUrl = if (artworkIndex >= 0) row.getOrNull(artworkIndex)?.trim().orEmpty() else ""
                )
            }
        }
    }

    /** Full RFC-4180-style parser: quoted commas, escaped quotes and quoted line breaks. */
    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var index = 0
        fun endField() {
            fields += current.toString()
            current.clear()
        }
        fun endRow() {
            endField()
            if (fields.any { it.isNotBlank() }) rows += fields.toList()
            fields.clear()
        }
        while (index < text.length) {
            val char = text[index]
            when {
                char == '"' && inQuotes && index + 1 < text.length && text[index + 1] == '"' -> {
                    current.append('"')
                    index++
                }
                char == '"' -> inQuotes = !inQuotes
                char == ',' && !inQuotes -> endField()
                (char == '\n' || char == '\r') && !inQuotes -> {
                    if (char == '\r' && index + 1 < text.length && text[index + 1] == '\n') index++
                    endRow()
                }
                else -> current.append(char)
            }
            index++
        }
        if (current.isNotEmpty() || fields.isNotEmpty()) endRow()
        return rows
    }

    private fun parseJson(text: String): List<ImportedTrack> {
        val root = JsonParser.parseString(text)
        val tracks = mutableListOf<ImportedTrack>()
        collectJsonTracks(root, tracks)
        return tracks
    }

    private fun collectJsonTracks(element: JsonElement, out: MutableList<ImportedTrack>) {
        when (element) {
            is JsonArray -> element.forEach { collectJsonTracks(it, out) }
            is JsonObject -> {
                val explicitTitle = TITLE_KEYS.firstNotNullOfOrNull { key ->
                    element.get(key)?.let(::primitiveText)?.takeIf(String::isNotBlank)
                }
                val artist = ARTIST_KEYS.firstNotNullOfOrNull { key ->
                    element.get(key)?.let(::artistText)?.takeIf(String::isNotBlank)
                }.orEmpty()
                val nameTitle = element.get("name")?.let(::primitiveText)?.takeIf(String::isNotBlank)
                val title = explicitTitle ?: nameTitle?.takeIf { artist.isNotBlank() }
                if (title != null) out += ImportedTrack(title, artist)
                element.entrySet().forEach { (_, value) -> collectJsonTracks(value, out) }
            }
            else -> Unit
        }
    }

    private fun primitiveText(element: JsonElement): String? =
        if (element.isJsonPrimitive) element.asString else null

    private fun artistText(element: JsonElement): String? = when {
        element.isJsonPrimitive -> element.asString
        element.isJsonArray -> element.asJsonArray.mapNotNull { item ->
            when {
                item.isJsonPrimitive -> item.asString
                item.isJsonObject -> item.asJsonObject.get("name")?.let(::primitiveText)
                else -> null
            }
        }.joinToString(", ")
        element.isJsonObject -> element.asJsonObject.get("name")?.let(::primitiveText)
        else -> null
    }

    companion object {
        private val TITLE_HEADERS = setOf("title", "track", "track name", "song", "song title", "song name", "name")
        private val ARTIST_HEADERS = setOf(
            "artist", "artists", "artist name", "artist names", "artist name(s)",
            "artist(s)", "creator", "album artist", "album artist name(s)"
        )
        private val TITLE_KEYS = listOf("title", "trackName", "song", "track")
        private val ARTIST_KEYS = listOf("artist", "artists", "artistName", "artistNames", "creator", "albumArtist")

        fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
    }
}
