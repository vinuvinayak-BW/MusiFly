package com.example.musifly

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.musifly.devices.AudioOutputDevice
import com.example.musifly.devices.AudioOutputMonitor
import com.example.musifly.devices.AudioOutputProfile
import com.example.musifly.devices.AudioOutputProfileRepository
import com.example.musifly.devices.activeAudioOutputDevice
import com.example.musifly.playback.EqualizerPreset
import com.example.musifly.playback.PlaybackPreferencesRepository
import com.example.musifly.ui.theme.BorderHairline
import com.example.musifly.ui.theme.CloudSurface
import com.example.musifly.ui.theme.CoolSlate
import com.example.musifly.ui.theme.ErrorRedDeep
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.PureWhite
import com.example.musifly.ui.theme.SkyBlue
import com.example.musifly.ui.theme.SkyBlueDeep
import com.example.musifly.ui.theme.SkyTint
import com.example.musifly.ui.theme.SlateMuted
import com.example.musifly.ui.theme.SlateNavy
import com.example.musifly.ui.theme.polishedSilverText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * "Connected Audio & Car Profiles": automatically detects the current [android.media.AudioManager]
 * output and lets the user save per-Bluetooth-device tuning (EQ, bass, vocal clarity, loudness)
 * that re-applies whenever that car head unit or speaker connects again.
 */
@Composable
fun DevicesScreen(
    onBack: () -> Unit,
    initialMode: String? = null
) {
    val context = LocalContext.current
    val monitor = remember(context) { AudioOutputMonitor(context) }
    val outputs by monitor.devices.collectAsState()
    val active = remember(outputs) { activeAudioOutputDevice(outputs) }
    val profileRepository = remember(context) { AudioOutputProfileRepository(context) }
    val profiles by profileRepository.profiles.collectAsState(initial = emptyList())
    val preferencesRepository = remember(context) { PlaybackPreferencesRepository(context) }
    val scope = rememberCoroutineScope()

    var banner by remember { mutableStateOf("") }
    var bannerIsError by remember { mutableStateOf(false) }
    var appliedFor by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<AudioOutputProfile?>(null) }

    var canReadBluetooth by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        canReadBluetooth = granted
        monitor.refresh()
    }

    LaunchedEffect(canReadBluetooth) {
        if (!canReadBluetooth && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    DisposableEffect(monitor) {
        monitor.register()
        onDispose { monitor.unregister() }
    }

    // Auto-apply the saved profile whenever a matching Bluetooth output becomes active.
    LaunchedEffect(active?.key, profiles) {
        val device = active
        if (device == null || !device.isBluetooth) {
            appliedFor = null
            return@LaunchedEffect
        }
        if (appliedFor == device.key) return@LaunchedEffect
        val profile = profiles.firstOrNull { it.deviceKey == device.key && it.autoApply }
            ?: return@LaunchedEffect
        appliedFor = device.key
        try {
            applyProfileTuning(preferencesRepository, profile)
            banner = "Auto-applied \"${profile.deviceName}\" tuning to ${device.name}."
            bannerIsError = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "audioProfile.autoApply")
            banner = AppErrors.friendlyMessage(error, "Could not apply the saved audio profile.")
            bannerIsError = true
        }
    }

    fun saveProfile(profile: AudioOutputProfile) {
        scope.launch {
            try {
                profileRepository.save(profile)
                draft = profile
                appliedFor = profile.deviceKey
                applyProfileTuning(preferencesRepository, profile)
                banner = "Saved and applied the \"${profile.deviceName}\" profile."
                bannerIsError = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "audioProfile.save")
                banner = AppErrors.friendlyMessage(error, "Could not save the audio profile.")
                bannerIsError = true
            }
        }
    }

    fun applyNow(profile: AudioOutputProfile) {
        scope.launch {
            try {
                applyProfileTuning(preferencesRepository, profile)
                banner = "Applied the \"${profile.deviceName}\" tuning."
                bannerIsError = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "audioProfile.apply")
                banner = AppErrors.friendlyMessage(error, "Could not apply the audio profile.")
                bannerIsError = true
            }
        }
    }

    fun deleteProfile(profile: AudioOutputProfile) {
        scope.launch {
            try {
                profileRepository.remove(profile.deviceKey)
                if (draft?.deviceKey == profile.deviceKey) draft = null
                if (appliedFor == profile.deviceKey) appliedFor = null
                banner = "Removed the profile for ${profile.deviceName}."
                bannerIsError = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "audioProfile.delete")
                banner = AppErrors.friendlyMessage(error, "Could not delete the audio profile.")
                bannerIsError = true
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = PureWhite) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "AUDIO & CAR",
                            color = SkyBlueDeep,
                            fontFamily = OrbitronFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Connected Audio & Car Profiles",
                            color = PolishedPlatinum,
                            fontFamily = OrbitronFamily,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            lineHeight = 28.sp,
                            modifier = Modifier.polishedSilverText()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Detect the active output automatically and keep custom clarity settings per Bluetooth device.",
                            color = CoolSlate,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    SkyCircleIconButton(kind = SkyGlyphKind.BACK, onClick = onBack, size = 42.dp)
                }
            }

            if (banner.isNotBlank()) {
                item { MusiflyBanner(banner, bannerIsError) }
            }

            item {
                MusiflyCard(
                    title = "ACTIVE AUDIO OUTPUT",
                    subtitle = "Live from Android AudioManager"
                ) {
                    val device = active
                    if (device == null) {
                        Text("No audio output detected.", color = CoolSlate, fontSize = 12.sp)
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(52.dp).clip(CircleShape).background(SkyTint),
                                contentAlignment = Alignment.Center
                            ) {
                                SkyGlyph(SkyGlyphKind.DEVICES, SkyBlueDeep, size = 25.dp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    device.name,
                                    color = SlateNavy,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(device.kind.label, color = CoolSlate, fontSize = 12.sp)
                                device.address?.let { address ->
                                    Text(address, color = SlateMuted, fontSize = 10.sp)
                                }
                            }
                            StatusPill(if (device.isBluetooth) "WIRELESS" else "CONNECTED")
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (device.isBluetooth) {
                                "This output can carry a saved profile. Musifly re-applies it automatically every time the device connects."
                            } else {
                                "Connect Bluetooth headphones, a car head unit or a speaker to save a per-device profile."
                            },
                            color = CoolSlate,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                        if (device.isBluetooth) {
                            SkyButton(
                                text = if (profiles.any { it.deviceKey == device.key }) {
                                    "Edit this device's profile"
                                } else {
                                    "Create a profile for this device"
                                },
                                onClick = {
                                    draft = profiles.firstOrNull { it.deviceKey == device.key }
                                        ?: AudioOutputProfile(deviceKey = device.key, deviceName = device.name)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (!canReadBluetooth && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                item {
                    MusiflyCard(title = "BLUETOOTH ACCESS", subtitle = "Optional, improves car & speaker detection") {
                        Text(
                            "Allow nearby device access so Musifly can read Bluetooth names and device classes. Outputs are still detected without it.",
                            color = CoolSlate,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        SkyButton(
                            text = "Allow Bluetooth access",
                            onClick = { permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                MusiflyCard(
                    title = "AVAILABLE OUTPUTS",
                    subtitle = "${outputs.size} device${if (outputs.size == 1) "" else "s"} reported by AudioManager"
                ) {
                    if (outputs.isEmpty()) {
                        Text("No outputs reported yet.", color = CoolSlate, fontSize = 12.sp)
                    }
                    outputs.forEach { device ->
                        OutputRow(device = device, isActive = device.key == active?.key)
                    }
                }
            }

            draft?.let { current ->
                val existing = profiles.firstOrNull { it.deviceKey == current.deviceKey }
                item {
                    MusiflyCard(
                        title = "AUDIO OUTPUT PROFILE",
                        subtitle = "Saved for ${current.deviceName}"
                    ) {
                        Text(
                            "EQ PRESET",
                            color = SkyBlueDeep,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EqualizerPreset.entries.forEach { preset ->
                                MusiflyChipButton(
                                    label = preset.label,
                                    selected = current.eqPreset == preset,
                                    onClick = { draft = current.copy(eqPreset = preset) }
                                )
                            }
                        }
                        TuningSlider(
                            label = "Bass boost",
                            value = "${current.bassBoostDb} dB",
                            sliderValue = current.bassBoostDb.toFloat(),
                            range = 0f..12f,
                            steps = 11,
                            onChange = { draft = current.copy(bassBoostDb = it.roundToInt()) }
                        )
                        TuningSlider(
                            label = "Vocal clarity",
                            value = "${current.vocalClarityDb} dB",
                            sliderValue = current.vocalClarityDb.toFloat(),
                            range = 0f..12f,
                            steps = 11,
                            onChange = { draft = current.copy(vocalClarityDb = it.roundToInt()) }
                        )
                        TuningSlider(
                            label = "Loudness / gain compensation",
                            value = "${if (current.loudnessGainDb > 0) "+" else ""}${current.loudnessGainDb} dB",
                            sliderValue = current.loudnessGainDb.toFloat(),
                            range = -6f..6f,
                            steps = 11,
                            onChange = { draft = current.copy(loudnessGainDb = it.roundToInt()) }
                        )
                        MusiflyToggleRow(
                            label = "Auto-apply on connect",
                            description = "Re-tune automatically whenever ${current.deviceName} connects.",
                            checked = current.autoApply,
                            onCheckedChange = { draft = current.copy(autoApply = it) }
                        )
                        HorizontalDivider(color = BorderHairline)
                        SkyButton(
                            text = if (existing == null) "Save profile" else "Save changes",
                            onClick = { saveProfile(current) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MusiflyChipButton(
                                label = "Apply now",
                                modifier = Modifier.weight(1f),
                                onClick = { applyNow(current) }
                            )
                            MusiflyChipButton(
                                label = "Close",
                                modifier = Modifier.weight(1f),
                                onClick = { draft = null }
                            )
                            if (existing != null) {
                                SkyOutlinedButton(
                                    text = "Delete",
                                    contentColor = ErrorRedDeep,
                                    modifier = Modifier.weight(1f),
                                    onClick = { deleteProfile(existing) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    "SAVED PROFILES (${profiles.size})",
                    color = SkyBlueDeep,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (profiles.isEmpty()) {
                item {
                    MusiflyCard {
                        Text(
                            "No device profiles yet.",
                            color = SlateNavy,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Connect a car head unit, speaker or headphones and tune them once. Musifly remembers each device by MAC address.",
                            color = CoolSlate,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            } else {
                items(profiles, key = { it.deviceKey }) { profile ->
                    SavedProfileRow(
                        profile = profile,
                        onApply = { applyNow(profile) },
                        onEdit = { draft = profile },
                        onDelete = { deleteProfile(profile) }
                    )
                }
            }

            item { Spacer(Modifier.navigationBarsPadding().height(10.dp)) }
        }
    }
}

private suspend fun applyProfileTuning(
    repository: PlaybackPreferencesRepository,
    profile: AudioOutputProfile
) {
    repository.setEqualizerPreset(profile.eqPreset)
    repository.setBassBoostDb(profile.bassBoostDb)
    repository.setVocalClarityDb(profile.vocalClarityDb)
    repository.setLoudnessGainDb(profile.loudnessGainDb)
}

@Composable
private fun StatusPill(text: String) {
    Text(
        text = text,
        color = SkyBlueDeep,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier
            .background(SkyTint, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun OutputRow(device: AudioOutputDevice, isActive: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (isActive) SkyTint else CloudSurface, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                device.name,
                color = SlateNavy,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(device.kind.label, color = CoolSlate, fontSize = 10.sp)
        }
        Text(
            if (isActive) "ACTIVE" else "READY",
            color = if (isActive) SkyBlueDeep else SlateMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun TuningSlider(
    label: String,
    value: String,
    sliderValue: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = SlateNavy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = SkyBlueDeep, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    SkySlider(
        value = sliderValue,
        onValueChange = onChange,
        valueRange = range,
        steps = steps
    )
}

@Composable
private fun SavedProfileRow(
    profile: AudioOutputProfile,
    onApply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().silverGlassCard(RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(SkyTint),
                contentAlignment = Alignment.Center
            ) {
                SkyGlyph(SkyGlyphKind.DEVICES, SkyBlueDeep, size = 18.dp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    profile.deviceName,
                    color = SlateNavy,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(profile.summary(), color = CoolSlate, fontSize = 10.sp, maxLines = 2)
            }
            if (profile.autoApply) {
                Text(
                    "AUTO",
                    color = SkyBlueDeep,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier
                        .background(SkyTint, RoundedCornerShape(50))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MusiflyChipButton(label = "Apply", modifier = Modifier.weight(1f), onClick = onApply)
            MusiflyChipButton(label = "Edit", modifier = Modifier.weight(1f), onClick = onEdit)
            SkyOutlinedButton(
                text = "Delete",
                contentColor = ErrorRedDeep,
                modifier = Modifier.weight(1f),
                onClick = onDelete
            )
        }
    }
}

private fun AudioOutputProfile.summary(): String = buildList {
    add("EQ ${eqPreset.label}")
    if (bassBoostDb > 0) add("Bass +$bassBoostDb")
    if (vocalClarityDb > 0) add("Clarity +$vocalClarityDb")
    if (loudnessGainDb != 0) add("Gain ${if (loudnessGainDb > 0) "+" else ""}$loudnessGainDb")
    add(if (autoApply) "Auto-apply" else "Manual")
}.joinToString(" · ")
