package com.example.musifly

import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.PlaylistPlaybackSettings
import com.example.musifly.playback.EqualizerPreset
import com.example.musifly.playback.PlaybackKeys
import com.example.musifly.playback.PlaybackPreferences
import com.example.musifly.playback.PlaybackPreferencesRepository
import com.example.musifly.playback.StreamQuality
import com.example.musifly.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

fun formatSleepRemaining(remainingMs: Long): String {
    val totalMinutes = remainingMs.coerceAtLeast(0L) / 60_000L
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

@Composable
internal fun SkySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    enabled: Boolean = true
) {
    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        valueRange = valueRange,
        steps = steps,
        enabled = enabled,
        colors = SliderDefaults.colors(
            thumbColor = SkyBlue,
            activeTrackColor = SkyBlue,
            inactiveTrackColor = SkyTint,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
            disabledThumbColor = SkyGray,
            disabledActiveTrackColor = SkyGray,
            disabledInactiveTrackColor = SkyTint.copy(alpha = 0.7f),
            disabledActiveTickColor = Color.Transparent,
            disabledInactiveTickColor = Color.Transparent
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * Shared, stateless Audio Lab controls used both by the full Now Playing settings mode
 * and by the Audio Lab tab in the main shell.
 */
@Composable
fun AudioSettingsPanel(
    preferences: PlaybackPreferences,
    playlistId: String,
    playlistCrossfade: Float,
    playlistEq: EqualizerPreset?,
    onPlaylistIdChange: (String) -> Unit,
    onPlaylistCrossfadeChange: (Float) -> Unit,
    onPlaylistEqChange: (EqualizerPreset?) -> Unit,
    onSetQuality: (StreamQuality) -> Unit,
    onSetEqualizerPreset: (EqualizerPreset) -> Unit,
    onSetVocalReductionDb: (Int) -> Unit,
    onSetCrossfadeSeconds: (Int) -> Unit,
    onSetSleepFadeSeconds: (Int) -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onSnoozeSleepTimer: () -> Unit,
    onClearSleepTimer: () -> Unit,
    onSavePlaylistSettings: () -> Unit,
    onViewCrashLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        MusiflyCard(title = "Streaming quality") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StreamQuality.entries.forEach { quality ->
                    MusiflyChipButton(
                        label = quality.label,
                        selected = preferences.quality == quality,
                        onClick = { onSetQuality(quality) }
                    )
                }
            }
            Text(
                "Adaptive for DASH/HLS streams. Progressive URLs have one available bitrate; Hi-Fi depends on the source.",
                color = CoolSlate,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }

        MusiflyCard(title = "Equalizer") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EqualizerPreset.entries.forEach { preset ->
                    MusiflyChipButton(
                        label = preset.label,
                        selected = preferences.equalizerPreset == preset,
                        onClick = { onSetEqualizerPreset(preset) }
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Vocal reduction", color = SlateNavy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${preferences.vocalReductionDb} dB", color = SkyBlueDeep, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            SkySlider(
                value = preferences.vocalReductionDb.toFloat(),
                onValueChange = { onSetVocalReductionDb(it.roundToInt()) },
                valueRange = 0f..12f,
                steps = 11
            )
            SkyPill(
                label = if (preferences.vocalReductionDb > 0) "Karaoke vocal reduction · On" else "Karaoke vocal reduction",
                selected = preferences.vocalReductionDb > 0,
                onClick = { onSetVocalReductionDb(if (preferences.vocalReductionDb > 0) 0 else 6) }
            )
            Text("EQ based reduction; results vary by track and device.", color = CoolSlate, fontSize = 11.sp, lineHeight = 16.sp)
        }

        MusiflyCard(title = "Crossfade") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Global crossfade", color = SlateNavy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${preferences.crossfadeSeconds}s", color = SkyBlueDeep, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            SkySlider(
                value = preferences.crossfadeSeconds.toFloat(),
                onValueChange = { onSetCrossfadeSeconds(it.roundToInt()) },
                valueRange = 0f..12f,
                steps = 11
            )
            HorizontalDivider(color = BorderHairline)
            Text("PLAYLIST OVERRIDES", color = SkyBlueDeep, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            OutlinedTextField(
                value = playlistId,
                onValueChange = onPlaylistIdChange,
                label = { Text("Playlist ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = skyTextFieldColors()
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Crossfade override", color = SlateNavy, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text("${playlistCrossfade.roundToInt()}s (0 = gapless)", color = CoolSlate, fontSize = 11.sp)
            }
            SkySlider(
                value = playlistCrossfade,
                onValueChange = onPlaylistCrossfadeChange,
                valueRange = 0f..12f,
                steps = 11
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EqualizerPreset.entries.forEach { preset ->
                    MusiflyChipButton(
                        label = if (playlistEq == preset) "✓ ${preset.label}" else preset.label,
                        selected = playlistEq == preset,
                        onClick = { onPlaylistEqChange(if (playlistEq == preset) null else preset) }
                    )
                }
            }
            SkyButton(
                text = "Save playlist settings",
                onClick = onSavePlaylistSettings,
                enabled = playlistId.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }

        MusiflyCard(title = "Sleep timer") {
            val remaining = preferences.sleepDeadlineEpochMs?.let { it - System.currentTimeMillis() }
            val active = remaining != null && remaining > 0L
            Text(
                text = if (active) "Fading out in ${formatSleepRemaining(remaining!!)}" else "No sleep timer running",
                color = if (active) SkyBlueDeep else CoolSlate,
                fontSize = 12.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Fade duration", color = SlateNavy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${preferences.sleepFadeSeconds}s", color = SkyBlueDeep, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            SkySlider(
                value = preferences.sleepFadeSeconds.toFloat(),
                onValueChange = { onSetSleepFadeSeconds(it.roundToInt()) },
                valueRange = 5f..60f,
                steps = 10
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(15, 30, 60).forEach { minutes ->
                    MusiflyChipButton(label = "$minutes min", onClick = { onStartSleepTimer(minutes) })
                }
                MusiflyChipButton(label = "Snooze +10m", onClick = onSnoozeSleepTimer)
                MusiflyChipButton(label = "Cancel", enabled = preferences.sleepDeadlineEpochMs != null, onClick = onClearSleepTimer)
            }
        }

        // Subtle diagnostics entry kept deliberately low-contrast ("hidden" crash logs access).
        Box(Modifier.fillMaxWidth().padding(top = 2.dp), contentAlignment = Alignment.Center) {
            Text(
                text = "View crash logs",
                color = SlateMuted.copy(alpha = 0.55f),
                fontSize = 10.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onViewCrashLogs)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

/** Self-contained Audio Lab tab: collects preferences, saves changes and shows crash logs. */
@Composable
fun AudioLabScreen(
    modifier: Modifier = Modifier,
    bottomPadding: androidx.compose.ui.unit.Dp = 28.dp
) {
    val context = LocalContext.current
    val preferencesRepository = remember(context) { PlaybackPreferencesRepository(context) }
    val playlistSettingsDao = remember(context) { MusiflyDatabase.get(context).playlistPlaybackSettingsDao() }
    val scope = rememberCoroutineScope()

    var preferences by remember { mutableStateOf(PlaybackPreferences()) }
    var playlistId by remember { mutableStateOf(PlaybackKeys.SAMPLE_PLAYLIST_ID) }
    var playlistCrossfade by remember { mutableFloatStateOf(0f) }
    var playlistEq by remember { mutableStateOf<EqualizerPreset?>(null) }
    var banner by remember { mutableStateOf("") }
    var bannerIsError by remember { mutableStateOf(false) }
    var crashLogsOpen by remember { mutableStateOf(false) }

    LaunchedEffect(preferencesRepository) {
        try {
            preferencesRepository.preferences.collect { preferences = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "audioLab.preferences")
            banner = AppErrors.friendlyMessage(error, "Could not load audio settings.")
            bannerIsError = true
        }
    }

    fun launchCatching(source: String, successMessage: String? = null, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                if (successMessage != null) {
                    banner = successMessage
                    bannerIsError = false
                } else if (bannerIsError) {
                    banner = ""
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, source)
                banner = AppErrors.friendlyMessage(error, "The audio setting could not be saved. Please try again.")
                bannerIsError = true
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("AUDIO LAB", color = SkyBlueDeep, fontFamily = OrbitronFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Tune your sound",
                    color = PolishedPlatinum,
                    fontFamily = OrbitronFamily,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.polishedSilverText()
                )
                Spacer(Modifier.height(4.dp))
                Text("Quality, equalizer, crossfade and sleep timer.", color = CoolSlate, fontSize = 13.sp)
            }
        }
        if (banner.isNotBlank()) {
            item { MusiflyBanner(banner, bannerIsError) }
        }
        item {
            AudioSettingsPanel(                preferences = preferences,
                playlistId = playlistId,
                playlistCrossfade = playlistCrossfade,
                playlistEq = playlistEq,
                onPlaylistIdChange = { playlistId = it },
                onPlaylistCrossfadeChange = { playlistCrossfade = it },
                onPlaylistEqChange = { playlistEq = it },
                onSetQuality = { quality ->
                    launchCatching("setQuality") { preferencesRepository.setQuality(quality) }
                },
                onSetEqualizerPreset = { preset ->
                    launchCatching("setEqualizerPreset") { preferencesRepository.setEqualizerPreset(preset) }
                },
                onSetVocalReductionDb = { db ->
                    launchCatching("setVocalReductionDb") { preferencesRepository.setVocalReductionDb(db) }
                },
                onSetCrossfadeSeconds = { seconds ->
                    launchCatching("setCrossfadeSeconds") { preferencesRepository.setCrossfadeSeconds(seconds) }
                },
                onSetSleepFadeSeconds = { seconds ->
                    launchCatching("setSleepFadeSeconds") { preferencesRepository.setSleepFadeSeconds(seconds) }
                },
                onStartSleepTimer = { minutes ->
                    launchCatching("startSleepTimer", "Sleep timer set for $minutes minutes.") {
                        preferencesRepository.startSleepTimer(minutes)
                    }
                },
                onSnoozeSleepTimer = {
                    launchCatching("snoozeSleepTimer", "Sleep timer snoozed by 10 minutes.") {
                        preferencesRepository.snoozeSleepTimer()
                    }
                },
                onClearSleepTimer = {
                    launchCatching("clearSleepTimer", "Sleep timer cancelled.") {
                        preferencesRepository.setSleepDeadline(null)
                    }
                },
                onSavePlaylistSettings = {
                    launchCatching("savePlaylistSettings", "Playlist override saved.") {
                        playlistSettingsDao.upsert(
                            PlaylistPlaybackSettings(
                                playlistId.trim(),
                                playlistCrossfade.roundToInt(),
                                playlistEq?.name
                            )
                        )
                    }
                },
                onViewCrashLogs = { crashLogsOpen = true }
            )
        }
        item { StereoChannelTestCard() }
        item { StorageAndCacheCard() }
        item { com.example.musifly.offline.OfflineCacheSettings() }
    }

    if (crashLogsOpen) {
        CrashLogsDialog { crashLogsOpen = false }
    }
}

/**
 * Cache/storage management that used to live on the Home screen.
 * Shows Spotify metadata cache size and encrypted offline audio usage.
 */
@Composable
private fun StorageAndCacheCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val database = remember(context) { MusiflyDatabase.get(context) }
    val offlineDirectory = remember(context) { java.io.File(context.filesDir, "offline_audio") }

    var metadataTracks by remember { mutableIntStateOf(0) }
    var offlineBytes by remember { mutableLongStateOf(0L) }
    var offlineDownloads by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var messageIsError by remember { mutableStateOf(false) }

    suspend fun refreshStats() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        metadataTracks = runCatching { database.savedTrackDao().count() }.getOrDefault(0)
        val files = offlineDirectory.listFiles().orEmpty().filter { it.isFile }
        offlineDownloads = files.count { it.extension == "mfl" }
        offlineBytes = files.sumOf { it.length() }
    }

    LaunchedEffect(offlineDirectory) { refreshStats() }

    MusiflyCard(title = "Storage & cache") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Spotify metadata cache", color = SlateNavy, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(
                "$metadataTracks track${if (metadataTracks == 1) "" else "s"}",
                color = SkyBlueDeep,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Offline audio", color = SlateNavy, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(
                "${formatStorageBytes(offlineBytes)} · $offlineDownloads download${if (offlineDownloads == 1) "" else "s"}",
                color = SkyBlueDeep,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            "Clearing the metadata cache removes temporary Spotify track metadata. Imported library tracks and encrypted offline downloads are kept.",
            color = CoolSlate,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
        if (message.isNotBlank()) {
            Text(
                message,
                color = if (messageIsError) ErrorRedDeep else SkyBluePressed,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
        SkyOutlinedButton(
            text = "Clear metadata cache",
            enabled = metadataTracks > 0,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                scope.launch {
                    try {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            database.savedTrackDao().deleteAll()
                        }
                        refreshStats()
                        message = "Spotify metadata cache cleared."
                        messageIsError = false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        AppExceptionMonitor.record(error, "audioLab.clearMetadataCache")
                        message = AppErrors.friendlyMessage(error, "Could not clear the metadata cache.")
                        messageIsError = true
                    }
                }
            }
        )
    }
}

private fun formatStorageBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1_024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1_024.0)
    else -> "$bytes B"
}
