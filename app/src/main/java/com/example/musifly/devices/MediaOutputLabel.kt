package com.example.musifly.devices

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** The anticipated media route on API 33+, with a connected-device fallback on older devices. */
fun mediaOutputLabel(context: Context, connected: List<AudioOutputDevice>): String {
    if (Build.VERSION.SDK_INT >= 33) {
        val route = runCatching {
            val manager = context.getSystemService(AudioManager::class.java)
            val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            manager?.getAudioDevicesForAttributes(attributes).orEmpty()
        }.getOrDefault(emptyList())
        if (route.isNotEmpty()) return route.joinToString(", ") { info ->
            val type = when (info.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth voice"
                AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE Audio"
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headset"
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB DAC"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in Speaker"
                else -> "Audio output"
            }
            val name = info.productName?.toString()?.takeIf { it.isNotBlank() }
            if (name == null || name.equals(type, ignoreCase = true)) type else "$type · $name"
        }
    }
    val device = activeAudioOutputDevice(connected) ?: return "Media output unavailable"
    return "Connected · ${device.kind.label} · ${device.name}"
}
