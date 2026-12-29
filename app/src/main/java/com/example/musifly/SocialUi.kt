package com.example.musifly

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.ui.theme.*
import kotlin.math.abs

/** Shared palette for every Musifly surface (Obsidian & Frosted Silver). */
object MusiflyPalette {
    val Background = ObsidianBlack
    val Surface = ObsidianBlack
    val Card = GlassSurface
    val CardAlt = SkyTint
    val Accent = ChromeSilver
    val AccentBright = ChromeSilver
    val AccentDeep = BrushedSilver
    val TextPrimary = PlatinumWhite
    val TextSecondary = MetallicGray
    val TextMuted = DimSlate
    val Border = GlassOutline
    val Hairline = GlassOutline
    val Warning = WarningAmber
    val Danger = ErrorRed
}

/** Frosted silver-glass card with a metallic rim and soft elevation. */
@Composable
fun MusiflyCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .silverGlassCard(shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (title != null) {
            Text(
                text = title.uppercase(),
                color = MusiflyPalette.AccentDeep,
                fontFamily = OrbitronFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
        }
        if (subtitle != null) {
            Text(subtitle, color = MusiflyPalette.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
        }
        content()
    }
}

/** Sky-blue or cloud-white pill button used for selections, filters and secondary actions. */
@Composable
fun MusiflyChipButton(
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val container by animateColorAsState(
        targetValue = if (selected) ChromeSilver else GlassSurfaceHigh,
        label = "chipContainer"
    )
    val content by animateColorAsState(
        targetValue = when {
            !enabled -> DimSlate
            selected -> ObsidianBlack
            else -> PlatinumWhite
        },
        label = "chipContent"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) ChromeSilver else GlassOutline,
        label = "chipBorder"
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(36.dp),
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp
    ) {
        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = content,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

/** Toggle pill used on the Now Playing screen and Audio Lab. */
@Composable
fun SkyPill(
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    silverSelected: Boolean = false,
    onClick: () -> Unit
) {
    val brightSelected = selected && silverSelected
    val container by animateColorAsState(
        targetValue = when {
            brightSelected -> Color(0xFFE2E8F0)
            selected -> SkyTint
            else -> Color(0x0FE2E8F0)
        },
        label = "skyPillContainer"
    )
    val content by animateColorAsState(
        targetValue = when {
            !enabled -> DimSlate
            brightSelected -> ObsidianBlack
            selected -> PlatinumWhite
            else -> MetallicGray
        },
        label = "skyPillContent"
    )
    val borderColor by animateColorAsState(
        targetValue = if (brightSelected) PlatinumWhite else if (selected) ChromeSilver else GlassOutline,
        label = "skyPillBorder"
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (brightSelected) 3.dp else 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                color = content,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

/** Primary sky-blue rounded call to action. */
@Composable
fun SkyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(50),
        contentPadding = PaddingValues(horizontal = 22.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = ChromeSilver,
            contentColor = ObsidianBlack,
            disabledContainerColor = GlassSurfaceHigh,
            disabledContentColor = DimSlate
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp
        )
    ) {
        Text(text, color = if (enabled) ObsidianBlack else DimSlate, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Hairline-bordered secondary outlined button. */
@Composable
fun SkyOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = BrushedSilver
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(50),
        contentPadding = PaddingValues(horizontal = 18.dp),
        border = BorderStroke(1.dp, if (enabled) GlassOutline else GlassOutline.copy(alpha = 0.6f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = contentColor,
            disabledContentColor = DimSlate
        )
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Round icon button with optional primary sky-blue fill. */
@Composable
fun SkyCircleIconButton(
    kind: SkyGlyphKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    primary: Boolean = false,
    enabled: Boolean = true,
    container: Color = if (primary) ChromeSilver else GlassSurfaceHigh,
    tint: Color = if (primary) ObsidianBlack else PlatinumWhite,
    borderColor: Color? = if (primary) null else GlassOutline,
    elevation: Dp = if (primary) 10.dp else 2.dp
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(size),
        shape = CircleShape,
        color = if (enabled) container else GlassSurface,
        contentColor = if (enabled) tint else DimSlate,
        border = borderColor?.let { BorderStroke(1.dp, it) },
        shadowElevation = if (enabled) elevation else 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            SkyGlyph(
                kind = kind,
                tint = if (enabled) tint else DimSlate,
                size = size * if (primary) 0.42f else 0.46f
            )
        }
    }
}

/** Brushed metallic silver play/pause control with a deep-black glyph. */
@Composable
fun SilverPlayButton(
    kind: SkyGlyphKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    Box(
        modifier
            .size(size)
            .shadow(
                elevation = if (enabled) 14.dp else 0.dp,
                shape = CircleShape,
                ambientColor = Color(0x55E2E8F0),
                spotColor = Color(0x66000000)
            )
            .clip(CircleShape)
            .background(if (enabled) SilverButtonBrush else Brush.linearGradient(listOf(GlassSurfaceHigh, GlassSurfaceHigh)))
            .border(1.dp, if (enabled) Color(0x66FFFFFF) else GlassOutline, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (loading) CircularProgressIndicator(
            modifier = Modifier.size(size * 0.38f),
            color = if (enabled) ObsidianBlack else DimSlate,
            strokeWidth = 2.5.dp
        ) else SkyGlyph(kind = kind, tint = if (enabled) ObsidianBlack else DimSlate, size = size * 0.40f)
    }
}

/** Shared outlined text-field colors for the dark frosted-glass look. */
@Composable
fun skyTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = PlatinumWhite,
    unfocusedTextColor = PlatinumWhite,
    disabledTextColor = DimSlate,
    focusedContainerColor = GlassSurface,
    unfocusedContainerColor = GlassSurface,
    disabledContainerColor = PitchBlack,
    cursorColor = ChromeSilver,
    focusedBorderColor = ChromeSilver,
    unfocusedBorderColor = GlassOutline,
    disabledBorderColor = GlassOutline,
    focusedLabelColor = BrushedSilver,
    unfocusedLabelColor = MetallicGray,
    disabledLabelColor = DimSlate,
    focusedPlaceholderColor = MetallicGray,
    unfocusedPlaceholderColor = DimSlate,
    focusedLeadingIconColor = BrushedSilver,
    unfocusedLeadingIconColor = MetallicGray,
    focusedTrailingIconColor = BrushedSilver,
    unfocusedTrailingIconColor = MetallicGray
)

@Composable
fun MusiflyToggleRow(
    label: String,
    description: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = MusiflyPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (description != null) {
                Text(description, color = MusiflyPalette.TextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBlack,
                checkedTrackColor = ChromeSilver,
                checkedBorderColor = ChromeSilver,
                uncheckedThumbColor = MetallicGray,
                uncheckedTrackColor = GlassSurfaceHigh,
                uncheckedBorderColor = GlassOutline
            )
        )
    }
}

@Composable
fun MusiflyChipRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
fun MusiflyBanner(message: String, isError: Boolean = false) {
    if (message.isBlank()) return
    val container = if (isError) ObsidianOverlay else SkyTint
    val content = if (isError) ChromeSilver else SkyBluePressed
    val stroke = if (isError) SilverOverlayBorder else SkyBlue.copy(alpha = 0.20f)
    Text(
        text = message,
        color = content,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 17.sp,
        modifier = Modifier
            .fillMaxWidth()
            .background(container, RoundedCornerShape(14.dp))
            .border(1.dp, stroke, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    )
}

@Composable
fun MusiflySectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        color = MusiflyPalette.TextPrimary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.4.sp,
        modifier = Modifier.padding(top = 4.dp)
    )
}

/** Animated spring-y segmented tab bar with a cloud track and sky-blue active pill. */
@Composable
fun MusiflyTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .silverGlassCard(RoundedCornerShape(50))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val container by animateColorAsState(
                targetValue = if (selected) ChromeSilver else Color.Transparent,
                label = "tabContainer"
            )
            val content by animateColorAsState(
                targetValue = if (selected) ObsidianBlack else MetallicGray,
                label = "tabContent"
            )
            Surface(
                onClick = { onSelect(index) },
                modifier = Modifier.weight(1f).height(36.dp),
                shape = RoundedCornerShape(50),
                color = container,
                contentColor = content,
                shadowElevation = 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        color = content,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Generated sky-gradient artwork with a frosted center disc and initials. */
@Composable
fun TrackArtwork(
    title: String,
    artist: String = "",
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    elevation: Dp = 16.dp,
    compact: Boolean = false
) {
    val palettes = remember {
        listOf(
            listOf(Color(0xFF94A3B8), Color(0xFF475569), Color(0xFF0F172A)),
            listOf(Color(0xFFCBD5E1), Color(0xFF64748B), Color(0xFF1E293B)),
            listOf(Color(0xFFE2E8F0), Color(0xFF64748B), Color(0xFF334155)),
            listOf(Color(0xFF64748B), Color(0xFF334155), Color(0xFF050608)),
            listOf(Color(0xFFB6C2D1), Color(0xFF52606F), Color(0xFF161C24))
        )
    }
    val seed = (title + "|" + artist).hashCode().let { if (it == Int.MIN_VALUE) 0 else abs(it) }
    val colors = palettes[seed % palettes.size]
    val shape = RoundedCornerShape(cornerRadius)
    val initials = remember(title) {
        title.trim().split(" ").filter { it.isNotBlank() }.take(2)
            .map { it.first().uppercaseChar() }.joinToString("").ifBlank { "♪" }
    }

    BoxWithConstraints(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color(0x33E2E8F0),
                spotColor = Color(0x66000000)
            )
            .clip(shape)
            .background(Brush.linearGradient(colors))
    ) {
        val d = if (maxWidth < maxHeight) maxWidth else maxHeight
        Box(
            Modifier
                .size(d * 0.90f)
                .align(Alignment.TopEnd)
                .offset(x = d * 0.34f, y = -d * 0.28f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f))
        )
        Box(
            Modifier
                .size(d * 0.62f)
                .align(Alignment.BottomStart)
                .offset(x = -d * 0.20f, y = d * 0.22f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.09f))
        )
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .height(d * 0.45f)
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(d * 0.56f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
                .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (compact) "♪" else initials,
                color = Color.White,
                fontSize = if (compact) 18.sp else (d.value * 0.16f).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Hidden diagnostics dialog: inspect, copy and clear AppExceptionMonitor logs. */
@Composable
fun CrashLogsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var logs by remember { mutableStateOf(AppExceptionMonitor.readLogs()) }
    var status by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GlassSurface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column {
                Text(
                    "Crash logs",
                    color = PolishedPlatinum,
                    fontFamily = OrbitronFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.polishedSilverText()
                )
                Text("Captured crashes & handled errors", color = CoolSlate, fontSize = 11.sp)
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                if (logs.isBlank()) {
                    Text("No errors recorded. You're all clear.", color = CoolSlate, fontSize = 13.sp)
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(CloudSurface)
                            .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        LazyColumn {
                            item {
                                Text(logs, color = CoolSlate, fontSize = 10.sp, lineHeight = 15.sp)
                            }
                        }
                    }
                }
                if (status.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(status, color = SkyBlueDeep, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkyOutlinedButton("Copy", onClick = {
                        runCatching {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Musifly crash logs", logs))
                        }.onSuccess {
                            status = if (logs.isBlank()) "Nothing to copy." else "Crash logs copied to clipboard."
                        }.onFailure {
                            AppExceptionMonitor.record(it, "crashLogs.copy")
                            status = "Could not copy logs."
                        }
                    })
                    SkyOutlinedButton("Clear", onClick = {
                        AppExceptionMonitor.clearLogs()
                        logs = AppExceptionMonitor.readLogs()
                        status = "Crash logs cleared."
                    })
                }
            }
        },
        confirmButton = { SkyButton("Close", onClick = onDismiss) }
    )
}
