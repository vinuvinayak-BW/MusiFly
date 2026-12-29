package com.example.musifly.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/**
 * High-contrast "Obsidian & Polished Silver" Material 3 scheme.
 *
 * Musifly deliberately stays on this dark scheme (no dynamic color / light takeover)
 * so every screen shares the same pitch-black depth, chrome accent and metallic silver typography.
 */
val MusiflyObsidianColorScheme = darkColorScheme(
    primary = ChromeSilver,
    onPrimary = ObsidianBlack,
    primaryContainer = GlassSurfaceHigh,
    onPrimaryContainer = PolishedPlatinum,
    secondary = BrushedSilver,
    onSecondary = ObsidianBlack,
    secondaryContainer = GlassSurfaceHigh,
    onSecondaryContainer = PolishedPlatinum,
    tertiary = MetallicGray,
    onTertiary = ObsidianBlack,
    tertiaryContainer = GlassSurface,
    onTertiaryContainer = BrushedSilver,
    background = ObsidianBlack,
    onBackground = PolishedPlatinum,
    surface = ObsidianBlack,
    onSurface = PolishedPlatinum,
    surfaceVariant = GlassSurface,
    onSurfaceVariant = BrushedSilver,
    surfaceContainerLowest = PitchBlack,
    surfaceContainerLow = GlassSurface,
    surfaceContainer = GlassSurface,
    surfaceContainerHigh = GlassSurfaceHigh,
    surfaceContainerHighest = SkyTint,
    outline = SkyGray,
    outlineVariant = GlassOutline,
    error = ErrorRed,
    onError = PitchBlack,
    errorContainer = ErrorTint,
    onErrorContainer = ErrorRedDeep
)

@Composable
fun MusiflyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MusiflyObsidianColorScheme,
        typography = Typography,
        content = content
    )
}
