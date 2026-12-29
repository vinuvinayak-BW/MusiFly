package com.example.musifly

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.isActive
import kotlin.math.atan2
import kotlin.math.PI

@Composable
fun SpinningVinylDisc(
    artworkUrl: String?,
    title: String,
    isPlaying: Boolean,
    discSize: Dp,
    modifier: Modifier = Modifier,
    isScratching: Boolean = false,
    onScratchStart: () -> Unit = {},
    onScratchDelta: (Float) -> Unit = {},
    onScratchEnd: (cancelled: Boolean) -> Unit = {}
) {
    var angle by remember { mutableFloatStateOf(0f) }
    var hasRotated by remember { mutableStateOf(false) }

    LaunchedEffect(isPlaying, isScratching) {
        if (isPlaying && !isScratching) {
            hasRotated = true
            var previousFrame = withFrameNanos { it }
            while (isActive) {
                val frame = withFrameNanos { it }
                // Cap the delta so resuming from background never snaps the disc around.
                val deltaNanos = (frame - previousFrame).coerceIn(0L, 100_000_000L)
                angle = (angle + deltaNanos / 1_000_000_000f * DEGREES_PER_SECOND) % 360f
                previousFrame = frame
            }
        } else if (!isScratching && hasRotated) {
            val startAngle = angle
            val startNanos = withFrameNanos { it }
            var elapsed: Long
            do {
                val frame = withFrameNanos { it }
                elapsed = frame - startNanos
                val fraction = (elapsed.toFloat() / STOP_EASE_NANOS).coerceIn(0f, 1f)
                // Linear brake that starts at DEGREES_PER_SECOND and reaches 0 at the end,
                // so the spin-to-stop has no speed jump when playback pauses.
                val easedTravel = fraction - 0.5f * fraction * fraction
                angle = (startAngle + DEGREES_PER_SECOND * STOP_EASE_SECONDS * easedTravel) % 360f
            } while (elapsed < STOP_EASE_NANOS)
        }
    }

    var lastTouchAngle by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = modifier
            .size(discSize)
            .shadow(10.dp, CircleShape, ambientColor = Color(0x667C8796), spotColor = Color(0x99000000))
            .graphicsLayer { rotationZ = angle }
            .pointerInput(discSize, onScratchStart, onScratchDelta, onScratchEnd) {
                detectDragGestures(
                    onDragStart = { point ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        lastTouchAngle = (atan2(point.y - cy, point.x - cx) * 180f / PI.toFloat())
                        onScratchStart()
                    },
                    onDragEnd = { onScratchEnd(false) },
                    onDragCancel = { onScratchEnd(true) },
                    onDrag = { change, _ ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val current = atan2(change.position.y - cy, change.position.x - cx) * 180f / PI.toFloat()
                        var delta = current - lastTouchAngle
                        if (delta > 180f) delta -= 360f
                        if (delta < -180f) delta += 360f
                        lastTouchAngle = current
                        angle = (angle + delta) % 360f
                        onScratchDelta(delta)
                        change.consume()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(discSize)) {
            val radius = size.minDimension / 2f
            val center = this.center
            drawCircle(Color(0xFF0A0C10), radius = radius)

            // Fine pressing grooves remain visible through the broad black vinyl face.
            for (index in 0 until GROOVE_COUNT) {
                val grooveRadius = radius * (0.56f + index * 0.031f)
                drawCircle(
                    color = if (index % 3 == 0) Color(0xFF313843) else Color(0xFF202630),
                    radius = grooveRadius,
                    center = center,
                    style = Stroke(width = (0.55.dp).toPx())
                )
            }
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0x22FFFFFF),
                        Color(0x05FFFFFF),
                        Color(0x33FFFFFF),
                        Color.Transparent
                    ),
                    center = center
                ),
                radius = radius * 0.98f
            )
            drawCircle(
                color = Color(0xFFCBD5E1),
                radius = radius - (0.75.dp).toPx(),
                style = Stroke(width = 1.5.dp.toPx())
            )
            if (isScratching) {
                drawCircle(
                    color = Color(0xDDEFF6FF),
                    radius = radius - (0.75.dp).toPx(),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawCircle(color = Color(0x33FFFFFF), radius = radius * 1.03f)
            }
        }

        val labelSize = discSize * 0.5f
        if (!artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = "$title album artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(labelSize)
                    .clip(CircleShape)
                    .border(1.5.dp, Color(0xFFE2E8F0), CircleShape)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(labelSize)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8), Color(0xFF475569))
                        )
                    )
                    .border(1.5.dp, Color(0xFFE2E8F0), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "♪",
                    color = Color(0xFF0A0C10),
                    fontSize = (discSize.value * 0.22f).sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Box(
            Modifier
                .size(discSize * 0.08f)
                .clip(CircleShape)
                .background(Color(0xFF050608))
                .border(0.7.dp, Color(0x99E2E8F0), CircleShape)
        )
    }
}

private const val DEGREES_PER_SECOND = 80f
private const val STOP_EASE_SECONDS = 0.24f
private const val STOP_EASE_NANOS = 240_000_000L
private const val GROOVE_COUNT = 14
