package com.example.musifly.importing

import com.example.musifly.AppErrors
import com.example.musifly.AppExceptionMonitor
import com.example.musifly.streaming.ExtractorBootstrap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeService
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/**
 * Reads a public/unlisted YouTube or YouTube Music playlist with NewPipeExtractor.
 * No API key is required; playlist pages are fetched through the shared downloader.
 */
class YouTubeMusicPlaylistImporter {
    suspend fun import(url: String): ImportedPlaylist = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
            "Paste the full playlist link, starting with https://."
        }
        require("youtube.com" in cleanUrl || "youtu.be" in cleanUrl) {
            "That does not look like a YouTube link."
        }
        try {
            ExtractorBootstrap.ensureInitialized()
            val service = YoutubeService(YOUTUBE_SERVICE_ID)
            val info = PlaylistInfo.getInfo(service, cleanUrl)

            val tracks = mutableListOf<ImportedTrack>()
            info.relatedItems.orEmpty().forEach { item ->
                if (item is StreamInfoItem) tracks += item.toImportedTrack()
            }
            var page = info.nextPage
            var guard = 0
            while (page != null && guard < MAX_PAGES) {
                val more = PlaylistInfo.getMoreItems(service, cleanUrl, page)
                more.items.orEmpty().forEach { item ->
                    if (item is StreamInfoItem) tracks += item.toImportedTrack()
                }
                page = more.nextPage
                guard++
            }
            if (tracks.isEmpty()) {
                throw IllegalStateException("This playlist has no readable tracks. Make sure it is public or unlisted.")
            }
            ImportedPlaylist(
                title = info.name?.takeIf { it.isNotBlank() } ?: "YouTube Music playlist",
                coverUrl = info.thumbnails.maxByOrNull { it.height }?.url.orEmpty(),
                source = PlaylistSource.YOUTUBE_MUSIC,
                tracks = tracks,
                playlistId = Regex("[?&]list=([^&]+)").find(cleanUrl)?.groupValues?.getOrNull(1).orEmpty()
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "YouTubeMusicPlaylistImporter")
            val fallback = "Could not read that YouTube playlist. Check the link and your connection, then try again."
            val message = AppErrors.friendlyMessage(error, fallback)
            if (error is IllegalStateException && error.message == message) throw error
            throw IllegalStateException(message, error)
        }
    }

    private fun StreamInfoItem.toImportedTrack() = ImportedTrack(
        title = name?.takeIf { it.isNotBlank() } ?: "Unknown title",
        artist = uploaderName.orEmpty(),
        sourceUrl = url.orEmpty(),
        artworkUrl = thumbnails.maxByOrNull { it.height }?.url.orEmpty()
    )

    companion object {
        private const val YOUTUBE_SERVICE_ID = 0
        private const val MAX_PAGES = 20
    }
}
