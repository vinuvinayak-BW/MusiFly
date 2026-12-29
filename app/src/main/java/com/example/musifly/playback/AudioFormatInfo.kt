package com.example.musifly.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveAudioFormat(
    val codec: String,
    val sampleRateHz: Int,
    val bitrate: Int,
    val mimeType: String,
    val isLossless: Boolean
) {
    val displayCodec: String get() = codec.ifBlank { mimeType.substringAfter('/') }
}

/** Reads the selected representation. Decoder input events are preferred for live reporting. */
fun Tracks.activeAudioFormat(): ActiveAudioFormat? {
    val format = groups.asSequence()
        .filter { it.type == C.TRACK_TYPE_AUDIO }
        .flatMap { group -> (0 until group.length).asSequence().filter(group::isTrackSelected).map(group::getTrackFormat) }
        .firstOrNull() ?: return null
    return format.toActiveAudioFormat()
}

@androidx.annotation.OptIn(UnstableApi::class)
fun Format.toActiveAudioFormat(): ActiveAudioFormat {
    val mime = sampleMimeType.orEmpty().lowercase()
    val codec = codecs.orEmpty().lowercase()
    val lossless = isLosslessAudio(mime, codec)
    val displayName = when {
        mime.contains("flac") -> "FLAC"
        mime == "audio/alac" -> "ALAC"
        mime == "audio/raw" -> "PCM"
        mime.contains("wav") -> "WAV"
        mime == "audio/mp4a-latm" -> "AAC"
        mime == "audio/mpeg" -> "MP3"
        mime == "audio/opus" -> "Opus"
        else -> codecs?.substringBefore(',') ?: sampleMimeType.orEmpty()
    }
    return ActiveAudioFormat(
        codec = displayName,
        sampleRateHz = sampleRate.takeIf { it > 0 } ?: Format.NO_VALUE,
        bitrate = bitrate.takeIf { it > 0 } ?: Format.NO_VALUE,
        mimeType = sampleMimeType.orEmpty(),
        isLossless = lossless
    )
}

internal fun isLosslessAudio(mimeType: String, codecs: String): Boolean {
    val mime = mimeType.trim().lowercase()
    val codec = codecs.trim().lowercase()
    return mime in setOf("audio/flac", "audio/x-flac", "audio/alac", "audio/raw", "audio/wav", "audio/x-wav") ||
        (mime.isBlank() && (codec.startsWith("flac") || codec.startsWith("alac") || codec.startsWith("pcm")))
}

/** Decoder input format for the active service deck. */
object ActivePlaybackAudio {
    data class Snapshot(val mediaId: String, val format: ActiveAudioFormat)
    private val mutable = MutableStateFlow<Snapshot?>(null)
    val state = mutable.asStateFlow()
    fun publish(mediaId: String, format: Format) {
        mutable.value = Snapshot(mediaId, format.toActiveAudioFormat())
    }
    fun clear() { mutable.value = null }
}
