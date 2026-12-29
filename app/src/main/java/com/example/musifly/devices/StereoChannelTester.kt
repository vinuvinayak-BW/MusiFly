package com.example.musifly.devices

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

enum class StereoTestChannel { LEFT, RIGHT, BOTH }

/** Plays a short, low-level stereo PCM tone on the normal media route. */
class StereoChannelTester(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()

    suspend fun play(channel: StereoTestChannel) = coroutineScope {
        val testJob = coroutineContext[Job]
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener({ change ->
                if (change < 0) testJob?.cancel()
            }, Handler(Looper.getMainLooper()))
            .build()
        check(audioManager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            "Audio focus is unavailable. Try again after other audio stops."
        }
        try {
            withContext(Dispatchers.IO) {
                val samples = stereoTestSamples(channel)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
                    .build()
                try {
                    check(track.state == AudioTrack.STATE_INITIALIZED) { "Could not initialize stereo output." }
                    check(track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING) == samples.size) {
                        "Could not write the stereo test tone."
                    }
                    track.play()
                    val deadline = android.os.SystemClock.elapsedRealtime() + 4_000L
                    while (track.playbackHeadPosition < FRAME_COUNT &&
                        android.os.SystemClock.elapsedRealtime() < deadline) {
                        delay(40)
                    }
                } finally {
                    runCatching { track.stop() }
                    track.release()
                }
            }
        } finally {
            audioManager.abandonAudioFocusRequest(focus)
        }
    }

    companion object {
        internal const val SAMPLE_RATE = 44_100
        internal const val FRAME_COUNT = SAMPLE_RATE * 3 / 2

        internal fun stereoTestSamples(channel: StereoTestChannel): ShortArray {
            val rampFrames = SAMPLE_RATE / 100
            return ShortArray(FRAME_COUNT * 2).also { samples ->
                for (frame in 0 until FRAME_COUNT) {
                    val envelope = min(1.0, min(frame, FRAME_COUNT - 1 - frame).toDouble() / rampFrames)
                    val value = (sin(2 * PI * 440 * frame / SAMPLE_RATE) * Short.MAX_VALUE * 0.15 * envelope).toInt().toShort()
                    samples[frame * 2] = if (channel != StereoTestChannel.RIGHT) value else 0
                    samples[frame * 2 + 1] = if (channel != StereoTestChannel.LEFT) value else 0
                }
            }
        }
    }
}
