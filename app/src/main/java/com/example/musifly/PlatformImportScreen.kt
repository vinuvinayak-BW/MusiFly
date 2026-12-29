package com.example.musifly

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.importing.AmazonMusicPlaylistImporter
import com.example.musifly.importing.AppleMusicPlaylistImporter
import com.example.musifly.importing.ImportPlatform
import com.example.musifly.importing.ImportedPlaylist
import com.example.musifly.importing.SpotifyAccountImporter
import com.example.musifly.importing.SpotifyPublicImporter
import com.example.musifly.importing.SpotifySessionStore
import com.example.musifly.importing.SpotifyTarget
import com.example.musifly.importing.YouTubeMusicPlaylistImporter
import com.example.musifly.importing.detectImportPlatform
import com.example.musifly.importing.saveImportedPlaylist
import com.example.musifly.ui.theme.ChromeSilver
import com.example.musifly.ui.theme.ObsidianBlack
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PlatinumWhite
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.polishedSilverText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val ImportLauncherPlatforms: List<ImportPlatform> = listOf(
    ImportPlatform.SPOTIFY,
    ImportPlatform.APPLE_MUSIC,
    ImportPlatform.YOUTUBE_MUSIC,
    ImportPlatform.AMAZON_MUSIC
)

private val SpotifyBrandGreen = Color(0xFF1ED760)
private val AppleBrandRed = Color(0xFFFA243C)
private val YouTubeBrandRed = Color(0xFFFF0000)
private val AmazonBrandBlue = Color(0xFF00A8E1)
private val PlatformCoolGray = Color(0xFF94A3B8)
private val PlatformCardDark = Color(0xFF14171D)
private val PlatformFieldDark = Color(0xFF0C0F14)
private val PlatformHairline = Color(0xFF242A33)

internal fun ImportPlatform.importDisplayName(): String = when (this) {
    ImportPlatform.SPOTIFY -> "Spotify"
    ImportPlatform.APPLE_MUSIC -> "Apple Music"
    ImportPlatform.YOUTUBE_MUSIC -> "YouTube Music"
    ImportPlatform.AMAZON_MUSIC -> "Amazon Music"
    ImportPlatform.UNKNOWN -> "Playlist"
}

internal fun ImportPlatform.importAccentColor(): Color = when (this) {
    ImportPlatform.SPOTIFY -> SpotifyBrandGreen
    ImportPlatform.APPLE_MUSIC -> AppleBrandRed
    ImportPlatform.YOUTUBE_MUSIC -> YouTubeBrandRed
    ImportPlatform.AMAZON_MUSIC -> AmazonBrandBlue
    ImportPlatform.UNKNOWN -> ChromeSilver
}

internal fun ImportPlatform.importOnAccentColor(): Color = when (this) {
    ImportPlatform.SPOTIFY, ImportPlatform.UNKNOWN -> ObsidianBlack
    else -> Color.White
}

private fun ImportPlatform.importPlaceholder(): String = when (this) {
    ImportPlatform.SPOTIFY -> "Paste Spotify playlist, album, or artist link..."
    ImportPlatform.APPLE_MUSIC -> "Paste Apple Music playlist or album link..."
    ImportPlatform.YOUTUBE_MUSIC -> "Paste YouTube Music playlist link..."
    ImportPlatform.AMAZON_MUSIC -> "Paste Amazon Music playlist link..."
    ImportPlatform.UNKNOWN -> "Paste a playlist link..."
}

/**
 * Hand-drawn brand tile shared by the Home launcher and the dedicated platform
 * import screen. Drawn with Canvas so each mark stays crisp at every size.
 */
@Composable
internal fun PlatformBrandIcon(
    platform: ImportPlatform,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val accent = platform.importAccentColor()
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.285f))
            .background(accent),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            when (platform) {
                ImportPlatform.SPOTIFY -> {
                    val stroke = Stroke(width = w * 0.078f, cap = StrokeCap.Round)
                    fun wave(y: Float, widthFraction: Float) {
                        val left = w * (0.5f - widthFraction / 2f)
                        val right = w * (0.5f + widthFraction / 2f)
                        val path = Path().apply {
                            moveTo(left, h * (y + 0.055f))
                            quadraticTo(w * 0.5f, h * (y - 0.10f), right, h * (y + 0.055f))
                        }
                        drawPath(path, Color.White, style = stroke)
                    }
                    wave(0.30f, 0.56f)
                    wave(0.49f, 0.44f)
                    wave(0.68f, 0.32f)
                }

                ImportPlatform.APPLE_MUSIC -> {
                    val headRadius = w * 0.102f
                    val leftHead = Offset(w * 0.33f, h * 0.71f)
                    val rightHead = Offset(w * 0.67f, h * 0.63f)
                    drawCircle(Color.White, radius = headRadius, center = leftHead)
                    drawCircle(Color.White, radius = headRadius, center = rightHead)
                    val stemWidth = w * 0.064f
                    val leftStemX = leftHead.x + headRadius - stemWidth / 2f
                    val rightStemX = rightHead.x + headRadius - stemWidth / 2f
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(leftStemX, h * 0.25f),
                        size = Size(stemWidth, h * 0.46f),
                        cornerRadius = CornerRadius(stemWidth / 2f, stemWidth / 2f)
                    )
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(rightStemX, h * 0.17f),
                        size = Size(stemWidth, h * 0.46f),
                        cornerRadius = CornerRadius(stemWidth / 2f, stemWidth / 2f)
                    )
                    val beam = Path().apply {
                        moveTo(leftStemX, h * 0.26f)
                        lineTo(rightStemX + stemWidth, h * 0.18f)
                        lineTo(rightStemX + stemWidth, h * 0.275f)
                        lineTo(leftStemX, h * 0.355f)
                        close()
                    }
                    drawPath(beam, Color.White)
                }

                ImportPlatform.YOUTUBE_MUSIC -> {
                    drawCircle(Color.White, radius = w * 0.27f, center = Offset(w * 0.5f, h * 0.5f))
                    val play = Path().apply {
                        moveTo(w * 0.44f, h * 0.36f)
                        lineTo(w * 0.65f, h * 0.5f)
                        lineTo(w * 0.44f, h * 0.64f)
                        close()
                    }
                    drawPath(play, accent)
                }

                ImportPlatform.AMAZON_MUSIC -> {
                    drawOval(
                        color = Color.White,
                        topLeft = Offset(w * 0.26f, h * 0.50f),
                        size = Size(w * 0.22f, w * 0.16f)
                    )
                    val stemWidth = w * 0.072f
                    val stemX = w * 0.45f
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(stemX, h * 0.24f),
                        size = Size(stemWidth, h * 0.36f),
                        cornerRadius = CornerRadius(stemWidth / 2f, stemWidth / 2f)
                    )
                    val flag = Path().apply {
                        moveTo(stemX + stemWidth * 0.7f, h * 0.26f)
                        quadraticTo(w * 0.69f, h * 0.32f, w * 0.64f, h * 0.46f)
                    }
                    drawPath(
                        flag,
                        Color.White,
                        style = Stroke(width = w * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    val smile = Path().apply {
                        moveTo(w * 0.25f, h * 0.72f)
                        quadraticTo(w * 0.5f, h * 0.87f, w * 0.75f, h * 0.72f)
                    }
                    drawPath(smile, Color.White, style = Stroke(width = w * 0.062f, cap = StrokeCap.Round))
                }

                ImportPlatform.UNKNOWN -> Unit
            }
        }
    }
}

/**
 * Dedicated, full-screen import flow for one platform (Spotify, Apple Music,
 * YouTube Music or Amazon Music) with public link import and, for Spotify,
 * the private-library WebView importer.
 */
@Composable
fun PlatformImportScreen(
    platform: ImportPlatform,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onImportComplete: (ImportedPlaylist, Int) -> Unit = { _, _ -> }
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val database = remember(context) { MusiflyDatabase.get(context) }
    val spotifyImporter = remember { SpotifyPublicImporter() }
    val appleImporter = remember { AppleMusicPlaylistImporter() }
    val youtubeImporter = remember { YouTubeMusicPlaylistImporter() }
    val amazonImporter = remember { AmazonMusicPlaylistImporter() }
    val accountImporter = remember { SpotifyAccountImporter() }
    val sessionStore = remember(context) { SpotifySessionStore(context) }

    var linkInput by rememberSaveable(platform) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var messageIsError by remember { mutableStateOf(false) }
    var signedIn by remember { mutableStateOf(accountImporter.sessionCookie() != null) }
    var loginVisible by remember { mutableStateOf(false) }

    LaunchedEffect(sessionStore) {
        if (sessionStore.read() != null) signedIn = true
    }

    LaunchedEffect(loginVisible) {
        if (!loginVisible && accountImporter.sessionCookie() != null) signedIn = true
    }

    fun signOutOfSpotify() {
        accountImporter.signOut()
        scope.launch { sessionStore.clear() }
        signedIn = false
        message = "Signed out of Spotify."
        messageIsError = false
    }

    fun startImport() {
        if (busy) return
        val rawLink = linkInput.trim()
        if (rawLink.isBlank()) {
            message = "Paste a ${platform.importDisplayName()} link first."
            messageIsError = true
            return
        }
        if (detectImportPlatform(rawLink) != platform) {
            message = "That link doesn't look like a ${platform.importDisplayName()} link."
            messageIsError = true
            return
        }
        busy = true
        message = ""
        messageIsError = false
        scope.launch {
            try {
                val playlist = when (platform) {
                    ImportPlatform.SPOTIFY -> when (val target = spotifyImporter.resolveTarget(rawLink)) {
                        is SpotifyTarget.Public -> spotifyImporter.importPublic(target.type, target.id)
                        is SpotifyTarget.Profile ->
                            throw IllegalArgumentException("Paste a playlist, album, or artist link to import tracks.")
                        SpotifyTarget.Unknown ->
                            throw IllegalArgumentException("Paste a playlist, album, or artist link to import tracks.")
                    }

                    ImportPlatform.APPLE_MUSIC -> appleImporter.import(rawLink)
                    ImportPlatform.YOUTUBE_MUSIC -> youtubeImporter.import(rawLink)
                    ImportPlatform.AMAZON_MUSIC -> amazonImporter.import(rawLink)
                    ImportPlatform.UNKNOWN ->
                        throw IllegalArgumentException("Choose a supported platform first.")
                }
                val saved = saveImportedPlaylist(database, playlist)
                val trackWord = if (saved == 1) "track" else "tracks"
                message = "Imported \"${playlist.title}\" · $saved $trackWord from ${platform.importDisplayName()}."
                messageIsError = false
                onImportComplete(playlist, saved)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppExceptionMonitor.record(error, "platformImport.${platform.name}")
                message = AppErrors.friendlyMessage(
                    error,
                    "Could not read that ${platform.importDisplayName()} link. Check the link and try again."
                )
                messageIsError = true
            } finally {
                busy = false
            }
        }
    }

    val accent = platform.importAccentColor()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
            .imePadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(58.dp)
                .padding(horizontal = 12.dp)
        ) {
            Surface(
                onClick = onBack,
                modifier = Modifier.align(Alignment.CenterStart).size(40.dp),
                shape = CircleShape,
                color = PlatformCardDark,
                border = BorderStroke(1.dp, PlatformHairline)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBackIos,
                        contentDescription = "Back",
                        tint = PlatinumWhite,
                        modifier = Modifier.size(17.dp).padding(start = 2.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlatformBrandIcon(platform = platform, size = 24.dp)
                Text(
                    text = "Import from ${platform.importDisplayName()}",
                    color = PolishedPlatinum,
                    fontFamily = OrbitronFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.polishedSilverText()
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().height(148.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(148.dp)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    accent.copy(alpha = 0.34f),
                                    accent.copy(alpha = 0.11f),
                                    Color.Transparent
                                )
                            ),
                            CircleShape
                        )
                )
                PlatformBrandIcon(
                    platform = platform,
                    size = 64.dp,
                    modifier = Modifier.shadow(
                        elevation = 14.dp,
                        shape = RoundedCornerShape(18.dp),
                        ambientColor = accent.copy(alpha = 0.45f),
                        spotColor = accent.copy(alpha = 0.55f)
                    )
                )
            }

            Text(
                text = "Import playlists, albums, or artists instantly into your library",
                color = PlatformCoolGray,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 10.dp)
            )

            Spacer(Modifier.height(20.dp))

            LinkInputCard(
                platform = platform,
                linkInput = linkInput,
                onLinkChange = {
                    linkInput = it
                    if (messageIsError) {
                        message = ""
                        messageIsError = false
                    }
                },
                onPaste = {
                    val pasted = clipboardText(context)
                    if (pasted.isNullOrBlank()) {
                        message = "Clipboard is empty. Copy a link first."
                        messageIsError = true
                    } else {
                        linkInput = pasted
                        message = ""
                        messageIsError = false
                    }
                },
                busy = busy,
                onImport = ::startImport
            )

            if (message.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                MusiflyBanner(message, messageIsError)
            }

            if (platform == ImportPlatform.SPOTIFY) {
                Spacer(Modifier.height(22.dp))
                OrDivider()
                Spacer(Modifier.height(22.dp))
                PrivateLibrarySyncCard(
                    signedIn = signedIn,
                    busy = busy,
                    onSignIn = { loginVisible = true },
                    onSignOut = ::signOutOfSpotify,
                    onBrowsePlaylists = { loginVisible = true }
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    if (loginVisible) {
        SpotifyLoginDialog(
            onDismiss = { loginVisible = false },
            onPlaylistImported = { playlist ->
                scope.launch {
                    try {
                        val count = saveImportedPlaylist(database, playlist)
                        val trackWord = if (count == 1) "track" else "tracks"
                        message = "Imported \"${playlist.title}\" · $count $trackWord from Spotify."
                        messageIsError = false
                        onImportComplete(playlist, count)
                        if (accountImporter.sessionCookie() != null) signedIn = true
                    } catch (error: Exception) {
                        AppExceptionMonitor.record(error, "platformImport.spotifyWeb.save")
                        message = AppErrors.friendlyMessage(error, "Could not save the Spotify playlist.")
                        messageIsError = true
                    } finally {
                        loginVisible = false
                    }
                }
            },
            onImportError = { error ->
                message = error
                messageIsError = true
            }
        )
    }
}

@Composable
private fun LinkInputCard(
    platform: ImportPlatform,
    linkInput: String,
    onLinkChange: (String) -> Unit,
    onPaste: () -> Unit,
    busy: Boolean,
    onImport: () -> Unit
) {
    val accent = platform.importAccentColor()
    val onAccent = platform.importOnAccentColor()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(PlatformCardDark)
            .border(1.dp, PlatformHairline, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BasicTextField(
            value = linkInput,
            onValueChange = onLinkChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = TextStyle(color = PlatinumWhite, fontSize = 14.sp, lineHeight = 19.sp),
            cursorBrush = SolidColor(accent),
            decorationBox = { innerTextField ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .background(PlatformFieldDark, RoundedCornerShape(16.dp))
                        .border(
                            width = 1.dp,
                            color = if (linkInput.isBlank()) Color(0xFF262D37) else accent.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (linkInput.isBlank()) {
                            Text(
                                text = platform.importPlaceholder(),
                                color = Color(0xFF64748B),
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                maxLines = 2
                            )
                        }
                        innerTextField()
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = onPaste,
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF1D232C),
                        border = BorderStroke(1.dp, Color(0xFF323A46))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Paste",
                                color = PlatinumWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        )

        Button(
            onClick = onImport,
            enabled = !busy && linkInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = onAccent,
                disabledContainerColor = accent.copy(alpha = 0.28f),
                disabledContentColor = onAccent.copy(alpha = 0.55f)
            )
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = onAccent,
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(9.dp))
                Text("Importing…", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            } else {
                Text("Import Playlist", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }

        Text(
            text = "Supports public playlists, albums, and top tracks",
            color = PlatformCoolGray,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun OrDivider() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, PlatformHairline)))
        )
        Text(
            text = "—  OR  —",
            color = PlatformCoolGray,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(Brush.horizontalGradient(listOf(PlatformHairline, Color.Transparent)))
        )
    }
}

@Composable
private fun PrivateLibrarySyncCard(
    signedIn: Boolean,
    busy: Boolean,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onBrowsePlaylists: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF1B2028), Color(0xFF11151B))))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(Color(0xFF3B4452), Color(0xFF1F252E))),
                shape = shape
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "SYNC PRIVATE LIBRARY",
            color = ChromeSilver,
            fontFamily = OrbitronFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp
        )

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(SpotifyBrandGreen.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                PlatformBrandIcon(platform = ImportPlatform.SPOTIFY, size = 24.dp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (signedIn) "Signed in to Spotify" else "Not signed in",
                    color = PlatinumWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (signedIn) {
                        "Private playlists & Liked Songs"
                    } else {
                        "Connect Spotify to sync private playlists"
                    },
                    color = PlatformCoolGray,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = if (signedIn) onSignOut else onSignIn,
                enabled = !busy,
                shape = RoundedCornerShape(50),
                color = Color(0xFF232A33),
                border = BorderStroke(1.dp, Color(0xFF363F4C))
            ) {
                Text(
                    text = if (signedIn) "Sign Out" else "Sign In",
                    color = PlatinumWhite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    maxLines = 1
                )
            }
        }

        Button(
            onClick = onBrowsePlaylists,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = ChromeSilver,
                contentColor = ObsidianBlack,
                disabledContainerColor = ChromeSilver.copy(alpha = 0.4f),
                disabledContentColor = ObsidianBlack.copy(alpha = 0.6f)
            )
        ) {
            Text("Browse My Playlists", fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        Text(
            text = "Uses Spotify's own login inside the app. Musifly never sees your password.",
            color = PlatformCoolGray.copy(alpha = 0.85f),
            fontSize = 10.sp,
            lineHeight = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
