package com.example.musifly

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Frosted silver glass fill: translucent chrome at the top fading into slate. */
val SilverGlassFillTop = Color(0x26E2E8F0)
val SilverGlassFillBottom = Color(0x0D94A3B8)

/** Metallic rim highlight going from bright chrome (top-left) to shadowed slate (bottom-right). */
val SilverRimBright = Color(0x99FFFFFF)
val SilverRimShadow = Color(0x2694A3B8)
val ObsidianOverlay = Color(0xFF0C0F14)
val SilverOverlayBorder = Color(0x33E2E8F0)

/** Opaque backing for floating controls over scrolling content. */
fun Modifier.obsidianOverlay(shape: Shape): Modifier = this
    .clip(shape)
    .background(ObsidianOverlay, shape)
    .border(1.dp, SilverOverlayBorder, shape)

/**
 * Reusable frosted silver-glass card surface:
 *  - translucent silver vertical gradient over the dark backdrop,
 *  - crisp 1dp diagonal metallic rim highlight,
 *  - soft backdrop glow/elevation so cards float above pitch black.
 *
 * Foreground text is never blurred: this is a translucent fill + rim, not a backdrop blur.
 */
fun Modifier.silverGlassCard(shape: Shape = RoundedCornerShape(20.dp)): Modifier = this
    .shadow(
        elevation = 12.dp,
        shape = shape,
        ambientColor = Color(0x26E2E8F0),
        spotColor = Color(0x59000000)
    )
    .clip(shape)
    .background(
        brush = Brush.verticalGradient(
            colors = listOf(SilverGlassFillTop, SilverGlassFillBottom)
        ),
        shape = shape
    )
    .border(
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(SilverRimBright, SilverRimShadow)
            )
        ),
        shape = shape
    )

/** Brushed-metal silver gradient used by primary controls (play button, chrome accents). */
val SilverButtonBrush: Brush
    get() = Brush.linearGradient(listOf(Color(0xFFF8FAFC), Color(0xFF94A3B8)))
