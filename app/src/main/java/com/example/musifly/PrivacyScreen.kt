package com.example.musifly

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.data.ActivityAudience
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.PlaylistVisibility
import com.example.musifly.social.NowPlayingAudience
import com.example.musifly.social.PrivacyPolicy
import com.example.musifly.social.PrivacyPreferences
import com.example.musifly.social.PrivacySettingsRepository
import com.example.musifly.social.SocialActivityRepository
import com.example.musifly.social.UserProfileRepository
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.polishedSilverText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val privacyRepository = remember(context) { PrivacySettingsRepository(context) }
    val db = remember(context) { MusiflyDatabase.get(context) }
    val profileRepository = remember(context) { UserProfileRepository.get(context) }
    val activityRepository = remember(db, privacyRepository, profileRepository) {
        SocialActivityRepository(db.socialActivityDao(), privacyRepository, profileRepository)
    }
    val scope = rememberCoroutineScope()
    val prefs by privacyRepository.preferences.collectAsState(initial = PrivacyPreferences())
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var message by remember { mutableStateOf("") }
    var messageIsError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            val current = System.currentTimeMillis()
            now = current
            // Housekeeping: clear an expired private session in the background.
            if (current % 15_000L < 1_100L) {
                runCatching { privacyRepository.expireIfNeeded(current) }
            }
            delay(1_000L)
        }
    }

    val privateActive = prefs.isPrivateActive(now)
    val endsAt = prefs.privateSessionEndsAtEpochMs

    fun act(block: suspend () -> Unit, success: String) {
        scope.launch {
            runCatching { block() }
                .onSuccess {
                    message = success
                    messageIsError = false
                }
                .onFailure {
                    message = it.message ?: "Could not update privacy settings."
                    messageIsError = true
                }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MusiflyPalette.Background) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text("PRIVACY", color = MusiflyPalette.Accent, fontFamily = OrbitronFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Privacy controls",
                        color = PolishedPlatinum,
                        fontFamily = OrbitronFamily,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.polishedSilverText()
                    )
                }
                SkyCircleIconButton(kind = SkyGlyphKind.BACK, onClick = onBack, size = 42.dp)
            }
            MusiflyBanner(message, messageIsError)
            if (message.isNotBlank()) Spacer(Modifier.height(1.dp))

            MusiflyCard(title = "PRIVATE LISTENING") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (privateActive) "Private session active" else "Private session off",
                            color = if (privateActive) MusiflyPalette.Accent else MusiflyPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            when {
                                privateActive && endsAt != null -> "Auto-ends at ${formatClock(endsAt)} (${remainingLabel(endsAt - now)} left)"
                                privateActive -> "Stays on until you turn it off"
                                prefs.privateListening -> "Session expired — private mode is no longer active"
                                else -> "Default session: ${PrivacySettingsRepository.DEFAULT_PRIVATE_DURATION_MINUTES / 60} hours, then auto-expires"
                            },
                            color = MusiflyPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = privateActive,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                act({ privacyRepository.enablePrivateSession() }, "Private Listening is on. It will auto-expire after 6 hours.")
                            } else {
                                act({ privacyRepository.disablePrivateSession() }, "Private Listening ended.")
                            }
                        },
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                            checkedThumbColor = MusiflyPalette.Background,
                            checkedTrackColor = MusiflyPalette.Accent,
                            uncheckedThumbColor = MusiflyPalette.TextSecondary,
                            uncheckedTrackColor = MusiflyPalette.CardAlt,
                            uncheckedBorderColor = MusiflyPalette.Border
                        )
                    )
                }
                Text(
                    "While Private Listening is on, songs you play are never added to your activity feed or listening history, now-playing sharing pauses, and jam / collaboration invites are paused. It always expires automatically so you can't accidentally stay invisible forever.",
                    color = MusiflyPalette.TextSecondary,
                    fontSize = 11.sp
                )
                MusiflyChipRow {
                    MusiflyChipButton(
                        "Extend 6h",
                        enabled = privateActive,
                        modifier = Modifier.weight(1f)
                    ) { act({ privacyRepository.refreshPrivateSession() }, "Private session extended by 6 hours.") }
                    MusiflyChipButton(
                        "End now",
                        enabled = privateActive || prefs.privateListening,
                        modifier = Modifier.weight(1f)
                    ) { act({ privacyRepository.disablePrivateSession() }, "Private Listening ended.") }
                }
            }

            MusiflyCard(title = "DEFAULT PLAYLIST VISIBILITY", subtitle = "Used for new playlists you create. You can override it per playlist.") {
                MusiflyChipRow {
                    PlaylistVisibility.entries.forEach { option ->
                        MusiflyChipButton(
                            label = option.label,
                            selected = prefs.defaultPlaylistVisibility == option,
                            modifier = Modifier.weight(1f)
                        ) {
                            act({ privacyRepository.setDefaultPlaylistVisibility(option) }, "New playlists default to ${option.label}.")
                        }
                    }
                }
                Text(
                    prefs.defaultPlaylistVisibility.description,
                    color = MusiflyPalette.TextSecondary,
                    fontSize = 11.sp
                )
            }

            MusiflyCard(title = "NOW PLAYING AUDIENCE", subtitle = "Who can see what you're listening to when sharing is on.") {
                MusiflyChipRow {
                    NowPlayingAudience.entries.forEach { option ->
                        MusiflyChipButton(
                            label = option.label,
                            selected = prefs.nowPlayingAudience == option,
                            modifier = Modifier.weight(1f)
                        ) {
                            act({ privacyRepository.setNowPlayingAudience(option) }, "Now-playing audience set to ${option.label}.")
                        }
                    }
                }
                val decision = PrivacyPolicy.playbackDecision(prefs, now)
                val summary = when {
                    privateActive -> "Private Listening is on: nothing is recorded."
                    decision == null -> "With these settings, playback is not recorded in your activity feed."
                    decision.shared -> "Playback is shared with: ${decision.audience.label}."
                    else -> "Playback is recorded for you only (${decision.audience.label})."
                }
                Text(summary, color = MusiflyPalette.Accent, fontSize = 11.sp)
            }

            MusiflyCard(title = "ACTIVITY SHARING") {
                MusiflyToggleRow(
                    label = "Share listening history",
                    description = "Record songs you play in the activity feed",
                    checked = prefs.listeningHistorySharing,
                    onCheckedChange = { enabled ->
                        act({ privacyRepository.setListeningHistorySharing(enabled) }, if (enabled) "Listening history sharing on." else "Listening history sharing off.")
                    }
                )
                MusiflyToggleRow(
                    label = "Share playlist activity",
                    description = "Show edits to public and unlisted collaborative playlists",
                    checked = prefs.playlistActivitySharing,
                    onCheckedChange = { enabled ->
                        act({ privacyRepository.setPlaylistActivitySharing(enabled) }, if (enabled) "Playlist activity sharing on." else "Playlist activity sharing off.")
                    }
                )
                MusiflyToggleRow(
                    label = "Share jam activity",
                    description = "Let others see when you start, join or end jams",
                    checked = prefs.jamActivitySharing,
                    onCheckedChange = { enabled ->
                        act({ privacyRepository.setJamActivitySharing(enabled) }, if (enabled) "Jam activity sharing on." else "Jam activity sharing off.")
                    }
                )
                MusiflyToggleRow(
                    label = "Appear online",
                    description = "When off, activity stays private to you and invites are refused",
                    checked = prefs.appearOnline,
                    onCheckedChange = { enabled ->
                        act({ privacyRepository.setAppearOnline(enabled) }, if (enabled) "You appear online." else "You're now appearing offline.")
                    }
                )
            }

            MusiflyCard(title = "INVITES & PROFILE") {
                MusiflyToggleRow(
                    label = "Allow collaboration invites",
                    description = "Accept musifly://playlist-invite links",
                    checked = prefs.allowCollaborationInvites,
                    onCheckedChange = { enabled ->
                        act({ privacyRepository.setAllowCollaborationInvites(enabled) }, if (enabled) "Collaboration invites allowed." else "Collaboration invites blocked.")
                    }
                )
                MusiflyToggleRow(
                    label = "Allow jam invites",
                    description = "Join jams by code, link or nearby discovery (paused in Private Listening)",
                    checked = prefs.allowJamInvites,
                    onCheckedChange = { enabled ->
                        act({ privacyRepository.setAllowJamInvites(enabled) }, if (enabled) "Jam invites allowed." else "Jam invites blocked.")
                    }
                )
                Text("PROFILE VISIBILITY", color = MusiflyPalette.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                MusiflyChipRow {
                    ActivityAudience.entries.forEach { option ->
                        MusiflyChipButton(
                            label = option.label,
                            selected = prefs.profileVisibility == option,
                            modifier = Modifier.weight(1f)
                        ) {
                            act({ privacyRepository.setProfileVisibility(option) }, "Profile visibility set to ${option.label}.")
                        }
                    }
                }
                Text(
                    "Per-playlist visibility (Public / Unlisted / Private) is set on each playlist in the Social Hub and Library Tools. Only the playlist owner can change it.",
                    color = MusiflyPalette.TextSecondary,
                    fontSize = 11.sp
                )
            }

            MusiflyCard(title = "ACTIVITY DATA") {
                Text(
                    "Clear every entry from your activity feed on this device. New entries are only created while your settings allow sharing.",
                    color = MusiflyPalette.TextSecondary,
                    fontSize = 12.sp
                )
                MusiflyChipButton("Clear activity feed", onClick = {
                    scope.launch {
                        runCatching { activityRepository.clearAll() }
                            .onSuccess {
                                message = "Activity feed cleared."
                                messageIsError = false
                            }
                            .onFailure {
                                message = it.message ?: "Could not clear the activity feed."
                                messageIsError = true
                            }
                    }
                })
            }
            Spacer(Modifier.navigationBarsPadding().height(18.dp))
        }
    }
}

private fun formatClock(epochMs: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))

private fun remainingLabel(remainingMs: Long): String {
    val totalMinutes = (remainingMs.coerceAtLeast(0L) / 60_000L)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}
