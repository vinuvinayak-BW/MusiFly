package com.example.musifly.devices

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Human-readable category for an audio output, used by the Audio & Car screen. */
enum class AudioOutputKind(val label: String) {
    PHONE_SPEAKER("Phone speaker"),
    EARPIECE("Earpiece"),
    WIRED_HEADPHONES("Wired headphones"),
    WIRED_HEADSET("Wired headset"),
    USB_AUDIO("USB audio"),
    BLUETOOTH_CAR("Bluetooth car system"),
    BLUETOOTH_SPEAKER("Bluetooth speaker"),
    BLUETOOTH_HEADPHONES("Bluetooth headphones"),
    BLUETOOTH("Bluetooth audio"),
    HDMI("HDMI output"),
    OTHER("Audio output")
}

/** Snapshot of one currently available [AudioManager] output device. */
data class AudioOutputDevice(
    val id: Int,
    val name: String,
    val kind: AudioOutputKind,
    val address: String?,
    val isBluetooth: Boolean,
    val key: String
)

/** Stable key for per-device profiles: prefer the MAC address, fall back to the name. */
fun audioOutputDeviceKey(address: String?, name: String): String =
    address?.takeIf { it.isNotBlank() }
        ?.let { "mac:${it.uppercase()}" }
        ?: "name:${name.trim().lowercase()}"

/**
 * Observes [AudioManager] output devices (phone speaker, wired, USB, Bluetooth car kits,
 * speakers and headphones) and re-emits the list whenever a device is added or removed.
 */
class AudioOutputMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val _devices = MutableStateFlow(readAudioOutputDevices(appContext))
    val devices: StateFlow<List<AudioOutputDevice>> = _devices.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    fun refresh() {
        _devices.value = readAudioOutputDevices(appContext)
    }

    fun register() {
        runCatching {
            audioManager?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }
    }

    fun unregister() {
        runCatching { audioManager?.unregisterAudioDeviceCallback(callback) }
    }
}

/** All currently available output devices, classified into [AudioOutputKind]. */
fun readAudioOutputDevices(context: Context): List<AudioOutputDevice> {
    val audioManager = context.getSystemService(AudioManager::class.java) ?: return emptyList()
    val infos = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }
        .getOrDefault(emptyList())
    val canReadBluetooth = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED
    val bonded = if (canReadBluetooth) {
        runCatching {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
        }.getOrDefault(emptySet())
    } else {
        emptySet()
    }
    return infos.map { info ->
        val kind = classifyOutput(info, bonded, canReadBluetooth)
        val name = info.productName?.toString()?.takeIf { it.isNotBlank() } ?: kind.label
        // AudioDeviceInfo#getAddress is API 28+; older devices fall back to the product name.
        val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.address?.takeIf { it.isNotBlank() && it != "00:00:00:00:00:00" }
        } else {
            null
        }
        AudioOutputDevice(
            id = info.id,
            name = name,
            kind = kind,
            address = address,
            isBluetooth = info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                info.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            key = audioOutputDeviceKey(address, name)
        )
    }.distinctBy { it.key }
}

/**
 * Best-effort active output. Android does not expose the current media route before
 * API 33 audio attributes, so we pick the most specific connected device by priority.
 */
fun activeAudioOutputDevice(devices: List<AudioOutputDevice>): AudioOutputDevice? {
    val priority = listOf(
        AudioOutputKind.BLUETOOTH_CAR,
        AudioOutputKind.BLUETOOTH_SPEAKER,
        AudioOutputKind.BLUETOOTH_HEADPHONES,
        AudioOutputKind.BLUETOOTH,
        AudioOutputKind.USB_AUDIO,
        AudioOutputKind.WIRED_HEADSET,
        AudioOutputKind.WIRED_HEADPHONES,
        AudioOutputKind.HDMI,
        AudioOutputKind.EARPIECE,
        AudioOutputKind.PHONE_SPEAKER,
        AudioOutputKind.OTHER
    )
    return priority.firstNotNullOfOrNull { kind -> devices.firstOrNull { it.kind == kind } }
}

private fun classifyOutput(
    info: AudioDeviceInfo,
    bonded: Set<BluetoothDevice>,
    canReadBluetooth: Boolean
): AudioOutputKind = when (info.type) {
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioOutputKind.PHONE_SPEAKER
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioOutputKind.EARPIECE
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> AudioOutputKind.WIRED_HEADPHONES
    AudioDeviceInfo.TYPE_WIRED_HEADSET -> AudioOutputKind.WIRED_HEADSET
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_ACCESSORY -> AudioOutputKind.USB_AUDIO
    AudioDeviceInfo.TYPE_HDMI -> AudioOutputKind.HDMI
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> classifyBluetooth(info, bonded, canReadBluetooth)
    else -> AudioOutputKind.OTHER
}

@SuppressLint("MissingPermission") // Caller checks BLUETOOTH_CONNECT and every access is wrapped in runCatching.
private fun classifyBluetooth(
    info: AudioDeviceInfo,
    bonded: Set<BluetoothDevice>,
    canReadBluetooth: Boolean
): AudioOutputKind {
    val name = info.productName?.toString().orEmpty()
    // Bonded-device details require BLUETOOTH_CONNECT on Android 12+; the caller checks it first.
    val infoAddress = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.address else null
    val device = if (canReadBluetooth) {
        runCatching {
            bonded.firstOrNull { it.address.equals(infoAddress, ignoreCase = true) }
        }.getOrNull()
    } else {
        null
    }
    val deviceClass = if (canReadBluetooth) {
        runCatching { device?.bluetoothClass?.deviceClass }.getOrNull()
    } else {
        null
    }
    return when (deviceClass) {
        BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> AudioOutputKind.BLUETOOTH_CAR
        BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO -> AudioOutputKind.BLUETOOTH_SPEAKER
        BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
        BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET -> AudioOutputKind.BLUETOOTH_HEADPHONES
        else -> kindFromName(name)
    }
}

/** Name heuristics for Bluetooth devices whose class is unavailable (permission denied). */
private fun kindFromName(rawName: String): AudioOutputKind {
    val name = rawName.lowercase()
    return when {
        listOf("car", "auto", "vehicle", "head unit", "mylink", "sync").any(name::contains) ->
            AudioOutputKind.BLUETOOTH_CAR
        listOf("buds", "headphone", "headset", "airpods", "beats").any(name::contains) ->
            AudioOutputKind.BLUETOOTH_HEADPHONES
        listOf("speaker", "soundbar", "boom", "jbl", "bose", "sonos", "marshall", "hifi").any(name::contains) ->
            AudioOutputKind.BLUETOOTH_SPEAKER
        else -> AudioOutputKind.BLUETOOTH
    }
}
