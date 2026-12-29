package com.example.musifly.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink

/** API 34 USB mixer preferences are best effort and scoped to this playback service. */
@RequiresApi(34)
@UnstableApi
class UsbBitPerfectController(context: Context) {
    private val manager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private var requestedDevice: AudioDeviceInfo? = null
    private var requestedAttributes: AudioMixerAttributes? = null
    private var format: Format? = null
    private var output: AudioSink.AudioTrackConfig? = null
    private var enabled = false
    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    init {
        runCatching { manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper())) }
            .onFailure { Log.w(TAG, "Cannot register audio device callback", it) }
    }

    fun update(enabled: Boolean, format: Format?, output: AudioSink.AudioTrackConfig?) {
        this.enabled = enabled
        this.format = format
        this.output = output
        refresh()
    }

    private fun refresh() {
        val input = format
        val sink = output
        val candidate = if (enabled && input != null && input.toActiveAudioFormat().isLossless &&
            input.sampleRate > 0 && sink != null && sink.sampleRate == input.sampleRate &&
            !sink.offload && !sink.tunneling && preservesBitDepth(input, sink.encoding)
        ) {
            runCatching {
                manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).asSequence()
                    .filter { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
                    .mapNotNull { device ->
                        val mixer = manager.getSupportedMixerAttributes(device).firstOrNull {
                            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                                it.format.sampleRate == sink.sampleRate &&
                                it.format.encoding == sink.encoding &&
                                it.format.channelMask == sink.channelConfig
                        }
                        mixer?.let { device to it }
                    }.firstOrNull()
            }.onFailure { Log.w(TAG, "Cannot query USB mixer attributes", it) }.getOrNull()
        } else null
        if (candidate?.first?.id == requestedDevice?.id && candidate?.second == requestedAttributes) return
        clearRequest()
        if (candidate != null) {
            val (device, mixer) = candidate
            val applied = runCatching { manager.setPreferredMixerAttributes(attributes, device, mixer) }
                .onFailure { Log.w(TAG, "Cannot request USB bit-perfect mixer", it) }.getOrDefault(false)
            if (applied) {
                requestedDevice = device
                requestedAttributes = mixer
            }
        }
    }

    private fun clearRequest() {
        val device = requestedDevice ?: return
        runCatching { manager.clearPreferredMixerAttributes(attributes, device) }
            .onFailure { Log.w(TAG, "Cannot clear USB mixer preference", it) }
        requestedDevice = null
        requestedAttributes = null
    }

    fun close() {
        enabled = false
        clearRequest()
        runCatching { manager.unregisterAudioDeviceCallback(callback) }
    }

    companion object {
        private const val TAG = "UsbBitPerfect"

        // Avoid requesting a 16-bit path for a higher-resolution source.
        private fun preservesBitDepth(format: Format, encoding: Int): Boolean {
            val bits = when {
                format.sampleMimeType == "audio/raw" -> when (format.pcmEncoding) {
                    C.ENCODING_PCM_16BIT -> 16
                    C.ENCODING_PCM_24BIT -> 24
                    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
                    else -> null
                }
                format.sampleMimeType == "audio/flac" -> {
                    val data = format.initializationData.firstOrNull()
                    val start = if (data != null && data.size >= 38 &&
                        data[0] == 0x66.toByte() && data[1] == 0x4c.toByte()) 8 else 0
                    if (data != null && data.size >= start + 14) {
                        (((data[start + 12].toInt() and 1) shl 4) or
                            ((data[start + 13].toInt() and 0xff) shr 4)) + 1
                    } else null
                }
                format.sampleMimeType == "audio/alac" -> {
                    val data = format.initializationData.firstOrNull()
                    if (data != null && data.size >= 24) data[data.size - 19].toInt() and 0xff else null
                }
                else -> null
            }
            return when (encoding) {
                AudioFormat.ENCODING_PCM_16BIT -> bits != null && bits <= 16
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> bits != null && bits <= 24
                AudioFormat.ENCODING_PCM_FLOAT -> bits != null && bits <= 24
                AudioFormat.ENCODING_PCM_32BIT -> bits == null || bits <= 32
                else -> false
            }
        }
    }
}
