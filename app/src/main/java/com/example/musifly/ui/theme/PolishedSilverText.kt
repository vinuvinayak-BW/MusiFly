package com.example.musifly.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Subtle metallic chrome sweep used on primary screen titles.
 * Matches the polished-silver finish of the Musifly wordmark.
 */
val PolishedSilverGradient: Brush = Brush.linearGradient(
    colors = listOf(
        Color(0xFFFFFFFF),
        Color(0xFFCBD5E1),
        Color(0xFFF8FAFC),
        Color(0xFF94A3B8)
    )
)

/**
 * Applies a polished metallic silver gradient to the content drawn by this
 * element — intended for single-color Text titles. Rendered through an
 * offscreen layer with SrcIn so glyph anti-aliasing is preserved.
 */
fun Modifier.polishedSilverText(): Modifier = this
    .graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    }
    .drawWithContent {
        drawContent()
        drawRect(brush = PolishedSilverGradient, blendMode = BlendMode.SrcIn)
    }
