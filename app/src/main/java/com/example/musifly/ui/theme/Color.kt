package com.example.musifly.ui.theme

import androidx.compose.ui.graphics.Color

// Musifly "Obsidian & Polished Silver" palette, matching the chrome-on-black logo.
val PolishedPlatinum = Color(0xFFF1F5F9) // Primary headings & active titles
val ChromeSilver = Color(0xFFE2E8F0)     // Chrome silver text & active controls
val BrushedSilver = Color(0xFFCBD5E1)    // Secondary subtitles & artist names
val PlatinumWhite = PolishedPlatinum
val MetallicGray = Color(0xFF94A3B8)     // Metallic slate secondary text
val DimSlate = Color(0xFF475569)
val ObsidianBlack = Color(0xFF050608)
val PitchBlack = Color(0xFF000000)
val GlassSurface = Color(0xFF0B0E13)
val GlassSurfaceHigh = Color(0xFF141920)
val GlassOutline = Color(0xFF2A303B)

// The original "Sky Blue & White" token names are kept as aliases so every screen
// inherits the dark Obsidian + Polished Silver theme without touching its state logic.
// No legacy blue tints remain: they all resolve to Chrome Silver (#E2E8F0).
val SkyBlue = ChromeSilver
val SkyBlueDeep = ChromeSilver
val SkyBluePressed = PolishedPlatinum
val SkyTint = Color(0xFF1B2129)
val SkyTintSoft = Color(0xFF12161C)
val PureWhite = ObsidianBlack
val CloudSurface = GlassSurface
val SlateNavy = ChromeSilver
val CoolSlate = MetallicGray
val SlateMuted = DimSlate
val BorderHairline = GlassOutline
val SkyGray = Color(0xFF334155)
val ErrorRed = Color(0xFFF87171)
val ErrorRedDeep = Color(0xFFFCA5A5)
val ErrorTint = Color(0xFF2A1416)
val WarningAmber = Color(0xFFFBBF24)
val WarningTint = Color(0xFF2A2110)
val SuccessGreen = Color(0xFF4ADE80)
val SuccessTint = Color(0xFF10241A)
