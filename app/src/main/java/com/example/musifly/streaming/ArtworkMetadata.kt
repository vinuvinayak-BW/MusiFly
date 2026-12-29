package com.example.musifly.streaming

import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

internal fun highResolutionArtwork(url: String?): String? = url?.trim()
    ?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
    ?.replace("150x150", "500x500")
    ?.replace("50x50", "500x500")
    ?.replace("100x100bb", "600x600bb")
    ?.replaceFirst("http://", "https://")

internal fun saavnArtwork(song: JSONObject): String? {
    val image = song.opt("image") ?: song.optJSONObject("more_info")?.opt("image")
    return when (image) {
        is String -> highResolutionArtwork(image)
        is JSONArray -> (0 until image.length()).mapNotNull { index ->
            val row = image.optJSONObject(index)
            val url = highResolutionArtwork(row?.optString("link") ?: image.optString(index))
            val size = Regex("""\d+""").find(row?.optString("quality").orEmpty())?.value?.toIntOrNull() ?: index
            url?.let { size to it }
        }.maxByOrNull { it.first }?.second
        else -> null
    }
}

internal fun thumbnailUrl(item: StreamInfo): String? =
    highResolutionArtwork(item.thumbnails.maxByOrNull { it.height }?.url)

internal fun thumbnailUrl(item: StreamInfoItem): String? =
    highResolutionArtwork(item.thumbnails.maxByOrNull { it.height }?.url)
