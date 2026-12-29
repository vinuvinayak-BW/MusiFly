package com.example.musifly
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.musifly.achievements.AchievementEngine
import com.example.musifly.achievements.AchievementInput
import com.example.musifly.achievements.AchievementProgress
import com.example.musifly.achievements.AchievementStore
import com.example.musifly.achievements.RecapEngine
import com.example.musifly.achievements.RecapPeriod
import com.example.musifly.achievements.RecapSummary
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.playback.EqualizerPreset
import com.example.musifly.playback.PlaybackPreferences
import com.example.musifly.playback.PlaybackPreferencesRepository
import com.example.musifly.playback.StreamQuality
import com.example.musifly.profile.AdaptiveHeaderPalette
import com.example.musifly.profile.ListenerProfile
import com.example.musifly.profile.ListenerProfileRepository
import com.example.musifly.profile.ProfileAvatarStorage
import com.example.musifly.profile.ProfilePaletteExtractor
import com.example.musifly.social.UserProfileRepository
import com.example.musifly.ui.theme.BorderHairline
import com.example.musifly.ui.theme.ChromeSilver
import com.example.musifly.ui.theme.CloudSurface
import com.example.musifly.ui.theme.CoolSlate
import com.example.musifly.ui.theme.DimSlate
import com.example.musifly.ui.theme.GlassOutline
import com.example.musifly.ui.theme.GlassSurfaceHigh
import com.example.musifly.ui.theme.MetallicGray
import com.example.musifly.ui.theme.ObsidianBlack
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PlatinumWhite
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.PureWhite
import com.example.musifly.ui.theme.SkyBlue
import com.example.musifly.ui.theme.SkyBlueDeep
import com.example.musifly.ui.theme.SkyTint
import com.example.musifly.ui.theme.SlateNavy
import com.example.musifly.ui.theme.polishedSilverText
import com.example.musifly.MusiflyToggleRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
private val LISTENER_BADGES = listOf("Hi-Fi Listener", "Bass Head", "Roadtripper", "Collector", "Night Owl")
/** Circular avatar photo rendered with Coil, falling back to the listener's initial. */
@Composable
fun ProfilePhoto(
    name: String,
    avatarFile: File?,
    modifier: Modifier = Modifier,
    initialSize: TextUnit = 18.sp
) {
    Box(
        modifier
            .clip(CircleShape)
            .background(SkyTint)
            .border(1.dp, SkyBlue.copy(alpha = 0.30f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (avatarFile != null && avatarFile.exists()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(avatarFile)
                    .memoryCacheKey("profile-avatar-${avatarFile.lastModified()}")
                    .crossfade(true)
                    .build(),
                contentDescription = "Profile photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.trim().firstOrNull()?.uppercase() ?: "M",
                color = SkyBlueDeep,
                fontSize = initialSize,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
/**
 * Modal sheet opened from the top-left avatar: editable local profile with an adaptive
 * Palette-derived header, listening achievements and monthly/yearly recaps.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileAccountSheet(
    displayName: String,
    initialBio: String,
    initialBadge: String,
    avatarFile: File?,
    hasProfile: Boolean,
    onDismiss: () -> Unit,
    onOpenSocial: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember(context) { MusiflyDatabase.get(context) }
    val userRepository = remember(context) { UserProfileRepository.get(context) }
    val listenerRepository = remember(context) { ListenerProfileRepository(context) }
    val preferencesRepository = remember(context) { PlaybackPreferencesRepository(context) }
    val achievementStore = remember(context) { AchievementStore(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(displayName) }
    var bio by remember { mutableStateOf(initialBio) }
    var badge by remember { mutableStateOf(initialBadge) }
    var currentAvatar by remember { mutableStateOf(avatarFile) }
    var message by remember { mutableStateOf("") }
    var messageIsError by remember { mutableStateOf(false) }
    var importingPhoto by remember { mutableStateOf(false) }
    // Keep the local avatar in sync when the parent flow updates (e.g. after saving).
    LaunchedEffect(avatarFile?.absolutePath, avatarFile?.lastModified()) {
        if (avatarFile != null && avatarFile.exists() &&
            avatarFile.absolutePath != currentAvatar?.absolutePath ||
            (avatarFile != null && avatarFile.exists() && avatarFile.lastModified() != currentAvatar?.lastModified())
        ) {
            currentAvatar = avatarFile
        }
    }
    // Collect adaptive photo theme preference from DataStore
    val listenerProfile by listenerRepository.profile.collectAsState(initial = ListenerProfile())
    var adaptiveThemeEnabled by remember { mutableStateOf(listenerProfile.adaptivePhotoTheme) }
    // Keep adaptive theme in sync with DataStore
    LaunchedEffect(listenerProfile.adaptivePhotoTheme) {
        adaptiveThemeEnabled = listenerProfile.adaptivePhotoTheme
    }
    // Decode a scaled bitmap from the saved avatar and extract Palette colors on Dispatchers.Default.
    var headerPalette by remember { mutableStateOf(ProfilePaletteExtractor.Default) }
    LaunchedEffect(currentAvatar?.absolutePath, currentAvatar?.lastModified(), currentAvatar?.length()) {
        headerPalette = ProfilePaletteExtractor.extract(currentAvatar)
    }
    // Live listening data powering achievements + recaps.
    val history by remember(db) { db.listeningHistoryDao().observeAll() }
        .collectAsState(initial = emptyList())
    val libraryTracks by remember(db) { db.libraryTrackDao().observeAll() }
        .collectAsState(initial = emptyList())
    val userPlaylists by remember(db) { db.socialPlaylistDao().observeAll() }
        .collectAsState(initial = emptyList())
    val smartPlaylists by remember(db) { db.smartPlaylistDao().observeAll() }
        .collectAsState(initial = emptyList())
    val playbackPreferences by preferencesRepository.preferences
        .collectAsState(initial = PlaybackPreferences())
    val importedKeys = remember(libraryTracks) { AchievementEngine.importedPlaylistKeys(libraryTracks) }
    val playlistCount = remember(importedKeys, userPlaylists, smartPlaylists) {
        AchievementEngine.countPlaylists(importedKeys, userPlaylists, smartPlaylists)
    }
    val usesHiFi = playbackPreferences.quality == StreamQuality.LOSSLESS ||
        playbackPreferences.equalizerPreset != EqualizerPreset.FLAT ||
        playbackPreferences.vocalReductionDb != 0 ||
        playbackPreferences.bassBoostDb != 0 ||
        playbackPreferences.vocalClarityDb != 0 ||
        playbackPreferences.loudnessGainDb != 0
    val bluetoothPlaybackRecorded = remember(history, playlistCount, usesHiFi) {
        achievementStore.isBluetoothPlaybackRecorded()
    }
    val achievements = remember(history, playlistCount, usesHiFi, bluetoothPlaybackRecorded) {
        AchievementEngine.evaluate(
            input = AchievementInput(
                history = history,
                playlistCount = playlistCount,
                usesHiFi = usesHiFi,
                bluetoothPlaybackRecorded = bluetoothPlaybackRecorded
            ),
            unlockedAt = achievementStore.unlockedAt()
        )
    }
    LaunchedEffect(achievements) {
        achievementStore.syncUnlocks(achievements)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importingPhoto = true
            try {
                val file = ProfileAvatarStorage.import(context, uri)
                listenerRepository.saveAvatar(file.absolutePath)
                currentAvatar = file
                message = "Profile photo updated."
                messageIsError = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "profile.importAvatar")
                message = AppErrors.friendlyMessage(error, "Could not save the selected photo.")
                messageIsError = true
            } finally {
                importingPhoto = false
            }
        }
    }
    val launchPhotoPicker = {
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        contentColor = SlateNavy
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (hasProfile) "PROFILE & ACCOUNT" else "CREATE YOUR PROFILE",
                        color = SkyBlueDeep,
                        fontFamily = OrbitronFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (hasProfile) "Profile & Account" else "Create your profile",
                        color = PolishedPlatinum,
                        fontFamily = OrbitronFamily,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.polishedSilverText()
                    )
                }
                SkyCircleIconButton(kind = SkyGlyphKind.CLOSE, onClick = onDismiss, size = 40.dp)
            }
            AdaptiveProfileHeader(
                palette = headerPalette,
                name = name,
                bio = bio,
                badge = badge,
                avatarFile = currentAvatar,
                importingPhoto = importingPhoto,
                onChoosePhoto = launchPhotoPicker,
                adaptiveThemeEnabled = adaptiveThemeEnabled,
                onThemeToggle = { enabled ->
                    adaptiveThemeEnabled = enabled
                    scope.launch {
                        listenerRepository.setAdaptivePhotoTheme(enabled)
                    }
                }
            )
            if (message.isNotBlank()) {
                MusiflyBanner(message, messageIsError)
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Display name") },
                shape = RoundedCornerShape(14.dp),
                colors = skyTextFieldColors()
            )
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(80) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Bio / tagline") },
                placeholder = { Text("Alex • Car Audio Enthusiast") },
                shape = RoundedCornerShape(14.dp),
                colors = skyTextFieldColors()
            )
            Text(
                "AUDIO & LISTENING BADGE",
                color = SkyBlueDeep,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LISTENER_BADGES.forEach { option ->
                    MusiflyChipButton(
                        label = option,
                        selected = badge == option,
                        onClick = { badge = if (badge == option) "" else option }
                    )
                }
            }
            SkyButton(
                text = "Save profile",
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        try {
                            userRepository.setDisplayName(name)
                            listenerRepository.save(bio, badge)
                            message = "Profile saved."
                            messageIsError = false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            AppExceptionMonitor.record(error, "profile.save")
                            message = AppErrors.friendlyMessage(error, "Could not save your profile.")
                            messageIsError = true
                        }
                    }
                }
            )
            Surface(
                onClick = onOpenSocial,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = CloudSurface,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(34.dp).background(SkyTint, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = SkyBlueDeep,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Social Hub & Jam Sessions",
                            color = SlateNavy,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Collaborate on playlists and join live jams",
                            color = CoolSlate,
                            fontSize = 10.sp
                        )
                    }
                    Text("›", color = CoolSlate, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                }
            }
            // Frosted-silver feedback row: opens GitHub Issues in the browser.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF232A34),
                                Color(0xFF141920),
                                Color(0xFF1E242D)
                            )
                        )
                    )
                    .border(1.dp, ChromeSilver.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clickable {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/vinuvinayak-BW/MusiFly/issues/new/choose")
                                )
                            )
                        }.onFailure { error ->
                            AppExceptionMonitor.record(error, "profile.openIssueTracker")
                            message = "Could not open the issue tracker in your browser."
                            messageIsError = true
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(ChromeSilver.copy(alpha = 0.16f))
                        .border(1.dp, ChromeSilver.copy(alpha = 0.42f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = null,
                        tint = ChromeSilver,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Report a Bug / Request Feature",
                        color = PolishedPlatinum,
                        fontFamily = OrbitronFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp
                    )
                    Text(
                        "Opens GitHub Issues in your browser",
                        color = MetallicGray,
                        fontSize = 10.sp
                    )
                }
                Text("›", color = ChromeSilver, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            }
            AchievementsSection(achievements = achievements)
            RecapsSection(
                history = history,
                db = db,
                userRepository = userRepository,
                onMessage = { text: String, isError: Boolean ->
                    message = text
                    messageIsError = isError
                }
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(CloudSurface, RoundedCornerShape(14.dp))
                    .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Local profile", color = SlateNavy, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text("Stored on this device", color = CoolSlate, fontSize = 10.sp)
            }
        }
    }
}
/**
 * Animated background brush for the adaptive profile header.
 * Provides an organic "ink-spread" radial gradient expansion from the avatar center
 * when adaptive theme is enabled, smoothly transitioning to/from the linear gradient.
 */
@Composable
private fun AnimatedHeaderBackground(
    enabled: Boolean,
    palette: AdaptiveHeaderPalette,
    avatarCenter: Offset,
    headerSize: IntSize
): Brush {
    val progress by animateFloatAsState(
        targetValue = if (enabled) 1f else 0f,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "inkSpreadProgress"
    )
    val width = headerSize.width.toFloat()
    val height = headerSize.height.toFloat()
    val maxRadius = (Math.hypot(
        Math.max(avatarCenter.x.toDouble(), (width - avatarCenter.x).toDouble()),
        Math.max(avatarCenter.y.toDouble(), (height - avatarCenter.y).toDouble())
    ) * 1.1).toFloat().coerceAtLeast(1f)
    val animatedRadius = progress * maxRadius
    return if (progress > 0f) {
        // Radial gradient expanding from avatar center - organic ink spread effect
        Brush.radialGradient(
            0f to palette.top,
            (progress * 0.6f).coerceIn(0f, 1f) to palette.mid,
            progress.coerceIn(0f, 1f) to palette.bottom,
            center = avatarCenter,
            radius = maxRadius,
            tileMode = TileMode.Clamp
        )
    } else {
        // Linear gradient when adaptive theme is disabled
        Brush.linearGradient(
            0f to palette.top,
            0.58f to palette.mid,
            1f to palette.bottom,
            start = Offset.Zero,
            end = Offset(0f, height)
        )
    }
}
/**
 * Adaptive Profile Header card: multi-stop gradient extracted from the profile photo that
 * blends into the app's `#050608` obsidian at the bottom edge, with auto-contrast text/icon
 * colors selected from the gradient's luminance.
 * Features organic ink-spread reveal animation and synchronized WCAG text transitions.
 */
@Composable
private fun AdaptiveProfileHeader(
    palette: AdaptiveHeaderPalette,
    name: String,
    bio: String,
    badge: String,
    avatarFile: File?,
    importingPhoto: Boolean,
    onChoosePhoto: () -> Unit,
    adaptiveThemeEnabled: Boolean,
    onThemeToggle: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val chipShape = RoundedCornerShape(50)
    // Synchronized animated colors for WCAG high-contrast text transition
    // Duration matches ink-spread animation (650ms) for seamless morphing
    val animatedTextPrimary by animateColorAsState(
        targetValue = palette.textPrimary,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "textPrimary"
    )
    val animatedTextSecondary by animateColorAsState(
        targetValue = palette.textSecondary,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "textSecondary"
    )
    val animatedBadgeContent by animateColorAsState(
        targetValue = palette.badgeContent,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "badgeContent"
    )
    val animatedBadgeBackground by animateColorAsState(
        targetValue = palette.badgeBackground,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "badgeBackground"
    )
    val animatedBadgeBorder by animateColorAsState(
        targetValue = palette.badgeBorder,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "badgeBorder"
    )
    // Fallback default palette (Obsidian + Brushed Silver) for when adaptive theme is OFF
    val defaultPalette = ProfilePaletteExtractor.Default
    // Use adaptive palette when enabled, default when disabled
    val effectivePalette = if (adaptiveThemeEnabled) palette else defaultPalette
    // Avatar center offset (relative to header top-left) - calculated from known layout
    // Avatar is at 16dp padding + 36dp (half of 72dp) = 52dp from left/top
    val density = LocalDensity.current
    val avatarOffsetPx = with(density) { (16.dp + 36.dp).toPx() }
    val avatarCenter = remember { Offset(avatarOffsetPx, avatarOffsetPx) }
    // Header size will be determined by the Box constraints - use a fixed reasonable size for gradient calculation
    // The gradient will scale with the actual header size
    val headerSize = remember { IntSize(400, 200) } // Approximate header size for gradient calculation
    // Get animated background brush
    val animatedBackground = AnimatedHeaderBackground(
        enabled = adaptiveThemeEnabled,
        palette = effectivePalette,
        avatarCenter = avatarCenter,
        headerSize = headerSize
    )
    Box(
        Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 12.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(0x33E2E8F0),
                spotColor = Color(0x66000000)
            )
            .clip(shape)
            .background(animatedBackground)
            .border(1.dp, effectivePalette.badgeBorder, shape)
    ) {
        // Subtle scrim layer for extra readability over busy photos.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(effectivePalette.scrim.copy(alpha = 0.12f), Color.Transparent)
                    )
                )
        )
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !importingPhoto, onClick = onChoosePhoto)
                                .border(2.dp, animatedBadgeBorder, CircleShape)
                        ) {
                            ProfilePhoto(
                                name = name,
                                avatarFile = avatarFile,
                                modifier = Modifier.fillMaxSize(),
                                initialSize = 26.sp
                            )
                            if (importingPhoto) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(Color(0x66000000)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "PROFILE HEADER",
                                color = animatedTextSecondary,
                                fontFamily = OrbitronFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp
                            )
                            Text(
                                name.ifBlank { "Your profile" },
                                color = animatedTextPrimary,
                                fontFamily = OrbitronFamily,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                bio.ifBlank { "Add a bio or tagline below" },
                                color = animatedTextSecondary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (badge.isNotBlank()) {
                                Row(
                                    Modifier
                                        .padding(top = 5.dp)
                                        .clip(chipShape)
                                        .background(animatedBadgeBackground)
                                        .border(1.dp, animatedBadgeBorder, chipShape)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = null,
                                        tint = animatedBadgeContent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = badge,
                                        color = animatedBadgeContent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = onChoosePhoto,
                            enabled = !importingPhoto,
                            shape = chipShape,
                            color = animatedBadgeBackground,
                            contentColor = animatedBadgeContent,
                            border = BorderStroke(1.dp, animatedBadgeBorder)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoCamera,
                                    contentDescription = null,
                                    tint = animatedBadgeContent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (importingPhoto) "Importing…" else "Choose photo",
                                    color = animatedBadgeContent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        // Adaptive Photo Theme toggle
                        MusiflyToggleRow(
                            label = "Adaptive Photo Theme",
                            description = "Match header colors to your profile photo",
                            checked = adaptiveThemeEnabled,
                            onCheckedChange = onThemeToggle
                        )
                    }
                    // Space at the bottom edge so the gradient can melt into #050608.
                    Spacer(Modifier.height(6.dp))
                }
            }
    }
@Composable
private fun AchievementsSection(achievements: List<AchievementProgress>) {
    val unlockedCount = achievements.count { it.unlocked }
    MusiflyCard(
        title = "Listening Achievements",
        subtitle = "$unlockedCount of ${achievements.size} badges unlocked · metallic badges are earned for real listening milestones."
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            achievements.chunked(2).forEach { rowItems ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { achievement ->
                        AchievementBadgeCard(
                            achievement = achievement,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
private fun achievementIcon(id: String): ImageVector = when (id) {
    AchievementEngine.ID_FIRST_SPIN -> Icons.Rounded.MusicNote
    AchievementEngine.ID_PLAYLIST_CURATOR -> Icons.Rounded.QueueMusic
    AchievementEngine.ID_HIFI_AUDIOPHILE -> Icons.Rounded.Headphones
    AchievementEngine.ID_NIGHT_OWL -> Icons.Rounded.NightlightRound
    AchievementEngine.ID_ROADTRIPPER -> Icons.Rounded.DirectionsCar
    else -> Icons.Rounded.MusicNote
}
private fun formatUnlockDate(epochMs: Long?): String {
    if (epochMs == null) return "Unlocked"
    return "Unlocked " + SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(epochMs))
}
@Composable
private fun AchievementBadgeCard(
    achievement: AchievementProgress,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    if (achievement.unlocked) {
        val metallicBrush = Brush.linearGradient(
            colors = listOf(
                Color(0xFFF8FAFC),
                Color(0xFFE2E8F0),
                Color(0xFF94A3B8),
                Color(0xFFCBD5E1),
                Color(0xFFF8FAFC)
            ),
            start = Offset(0f, 0f),
            end = Offset(520f, 360f)
        )
        Column(
            modifier
                .shadow(
                    elevation = 8.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color(0x55E2E8F0),
                    spotColor = Color(0x6622D3EE)
                )
                .clip(shape)
                .background(metallicBrush, shape)
                .border(1.dp, Color.White.copy(alpha = 0.75f), shape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = achievementIcon(achievement.id),
                    contentDescription = null,
                    tint = ObsidianBlack,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "UNLOCKED",
                    color = ObsidianBlack.copy(alpha = 0.75f),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
            Text(
                achievement.title,
                color = ObsidianBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                achievement.description,
                color = ObsidianBlack.copy(alpha = 0.78f),
                fontSize = 10.sp,
                lineHeight = 13.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                formatUnlockDate(achievement.unlockedAtMs),
                color = ObsidianBlack.copy(alpha = 0.70f),
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    } else {
        Column(
            modifier
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0x14E2E8F0), Color(0x0A94A3B8))
                    ),
                    shape
                )
                .border(1.dp, GlassOutline, shape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = achievementIcon(achievement.id),
                    contentDescription = null,
                    tint = DimSlate,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "LOCKED",
                    color = DimSlate,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
            Text(
                achievement.title,
                color = MetallicGray,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                achievement.description,
                color = DimSlate,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            LinearProgressIndicator(
                progress = { achievement.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                color = MetallicGray,
                trackColor = GlassOutline
            )
            Text(
                achievement.progressText,
                color = MetallicGray,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
@Composable
private fun RecapsSection(
    history: List<com.example.musifly.data.ListeningHistoryEntity>,
    db: MusiflyDatabase,
    userRepository: UserProfileRepository,
    onMessage: (String, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var period by remember { mutableStateOf(RecapPeriod.MONTH) }
    var saving by remember { mutableStateOf(false) }
    val summary: RecapSummary = remember(history, period) { RecapEngine.build(history, period) }
    MusiflyCard(
        title = "Your Recaps",
        subtitle = "A look back at what you played — save your top tracks as a playlist in one tap."
    ) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RecapPeriod.entries.forEach { option ->
                MusiflyChipButton(
                    label = option.label,
                    selected = period == option,
                    onClick = { period = option }
                )
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .silverGlassCard(RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        formatRecapDuration(summary.totalListenedMs),
                        color = PlatinumWhite,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${summary.totalTracksPlayed} play${if (summary.totalTracksPlayed == 1) "" else "s"} · ${summary.periodTitle}",
                        color = MetallicGray,
                        fontSize = 11.sp
                    )
                }
                Text(
                    if (period == RecapPeriod.MONTH) "MONTHLY" else "YEARLY",
                    color = ChromeSilver,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
            }
            if (summary.topTracks.isEmpty()) {
                Text(
                    "No plays logged in this period yet. Start listening and your top songs will appear here.",
                    color = MetallicGray,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            } else {
                RecapLabel("Top 5 Most Played Songs")
                summary.topTracks.forEachIndexed { index, track ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "${index + 1}",
                            color = ChromeSilver,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(16.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.title,
                                color = PlatinumWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                track.artist.ifBlank { "Unknown artist" },
                                color = MetallicGray,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            "${track.playCount}x",
                            color = ChromeSilver,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            if (summary.topPlaylists.isNotEmpty()) {
                RecapLabel("Top Favorite Playlists")
                summary.topPlaylists.forEach { playlist ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            playlist.name,
                            color = PlatinumWhite,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${playlist.playCount} play${if (playlist.playCount == 1) "" else "s"}",
                            color = MetallicGray,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
        SkyButton(
            text = if (saving) "Saving recap…" else "Save Recap as Playlist",
            enabled = summary.topTracks.isNotEmpty() && !saving,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (saving) return@SkyButton
                scope.launch {
                    saving = true
                    try {
                        val playlist = RecapEngine.saveRecapAsPlaylist(db, userRepository.current(), summary)
                        onMessage("Saved \"${playlist.name}\" to your playlists.", false)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        AppExceptionMonitor.record(error, "recap.savePlaylist")
                        onMessage(
                            AppErrors.friendlyMessage(error, "Could not save the recap playlist."),
                            true
                        )
                    } finally {
                        saving = false
                    }
                }
            }
        )
    }
}
@Composable
private fun RecapLabel(text: String) {
    Text(
        text = text.uppercase(Locale.ROOT),
        color = SkyBlueDeep,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp
    )
}
private fun formatRecapDuration(ms: Long): String {
    val totalMs = ms.coerceAtLeast(0L)
    val hours = totalMs / 3_600_000.0
    return if (hours >= 1.0) {
        val formatted = String.format(Locale.US, "%.1f", hours)
        val trimmed = if (formatted.endsWith(".0")) formatted.dropLast(2) else formatted
        "$trimmed hrs"
    } else {
        "${totalMs / 60_000L} min"
    }
}
