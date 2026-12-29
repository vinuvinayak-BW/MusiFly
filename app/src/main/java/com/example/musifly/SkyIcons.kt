package com.example.musifly

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Lightweight vector glyphs drawn with Canvas so the app needs no icon font dependency. */
enum class SkyGlyphKind {
    PLAY, PAUSE, NEXT, PREV, BACK, HOME, SEARCH, LIBRARY, LAB,
    SOCIAL, DEVICES, PRIVACY, QUEUE, LYRICS, SHUFFLE, CLOSE
}

@Composable
fun SkyGlyph(
    kind: SkyGlyphKind,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.095f
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun at(x: Float, y: Float) = Offset(x * w, y * h)

        when (kind) {
            SkyGlyphKind.PLAY -> {
                val path = Path().apply {
                    moveTo(0.32f * w, 0.20f * h)
                    lineTo(0.82f * w, 0.50f * h)
                    lineTo(0.32f * w, 0.80f * h)
                    close()
                }
                drawPath(path, tint)
            }

            SkyGlyphKind.PAUSE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = at(0.27f, 0.20f),
                    size = Size(0.16f * w, 0.60f * h),
                    cornerRadius = CornerRadius(0.06f * w, 0.06f * w)
                )
                drawRoundRect(
                    color = tint,
                    topLeft = at(0.57f, 0.20f),
                    size = Size(0.16f * w, 0.60f * h),
                    cornerRadius = CornerRadius(0.06f * w, 0.06f * w)
                )
            }

            SkyGlyphKind.NEXT -> {
                val path = Path().apply {
                    moveTo(0.20f * w, 0.22f * h)
                    lineTo(0.66f * w, 0.50f * h)
                    lineTo(0.20f * w, 0.78f * h)
                    close()
                }
                drawPath(path, tint)
                drawRoundRect(
                    color = tint,
                    topLeft = at(0.74f, 0.22f),
                    size = Size(0.10f * w, 0.56f * h),
                    cornerRadius = CornerRadius(0.05f * w, 0.05f * w)
                )
            }

            SkyGlyphKind.PREV -> {
                val path = Path().apply {
                    moveTo(0.80f * w, 0.22f * h)
                    lineTo(0.34f * w, 0.50f * h)
                    lineTo(0.80f * w, 0.78f * h)
                    close()
                }
                drawPath(path, tint)
                drawRoundRect(
                    color = tint,
                    topLeft = at(0.16f, 0.22f),
                    size = Size(0.10f * w, 0.56f * h),
                    cornerRadius = CornerRadius(0.05f * w, 0.05f * w)
                )
            }

            SkyGlyphKind.BACK -> {
                val path = Path().apply {
                    moveTo(0.62f * w, 0.20f * h)
                    lineTo(0.32f * w, 0.50f * h)
                    lineTo(0.62f * w, 0.80f * h)
                }
                drawPath(path, tint, style = stroke)
            }

            SkyGlyphKind.CLOSE -> {
                drawLine(tint, at(0.24f, 0.24f), at(0.76f, 0.76f), strokeWidth, StrokeCap.Round)
                drawLine(tint, at(0.76f, 0.24f), at(0.24f, 0.76f), strokeWidth, StrokeCap.Round)
            }

            SkyGlyphKind.HOME -> {
                val roof = Path().apply {
                    moveTo(0.12f * w, 0.50f * h)
                    lineTo(0.50f * w, 0.16f * h)
                    lineTo(0.88f * w, 0.50f * h)
                }
                drawPath(roof, tint, style = stroke)
                val body = Path().apply {
                    moveTo(0.24f * w, 0.46f * h)
                    lineTo(0.24f * w, 0.84f * h)
                    lineTo(0.76f * w, 0.84f * h)
                    lineTo(0.76f * w, 0.46f * h)
                }
                drawPath(body, tint, style = stroke)
            }

            SkyGlyphKind.SEARCH -> {
                drawCircle(tint, radius = 0.25f * w, center = at(0.44f, 0.44f), style = stroke)
                drawLine(tint, at(0.64f, 0.64f), at(0.84f, 0.84f), strokeWidth, StrokeCap.Round)
            }

            SkyGlyphKind.LIBRARY -> {
                drawLine(tint, at(0.40f, 0.28f), at(0.40f, 0.68f), strokeWidth, StrokeCap.Round)
                drawLine(tint, at(0.72f, 0.20f), at(0.72f, 0.60f), strokeWidth, StrokeCap.Round)
                drawLine(tint, at(0.40f, 0.30f), at(0.72f, 0.22f), strokeWidth * 1.15f, StrokeCap.Round)
                drawCircle(tint, radius = 0.105f * w, center = at(0.29f, 0.70f))
                drawCircle(tint, radius = 0.105f * w, center = at(0.61f, 0.62f))
            }

            SkyGlyphKind.LAB -> {
                listOf(0.26f to 0.38f, 0.50f to 0.64f, 0.74f to 0.46f).forEach { (y, knob) ->
                    drawLine(tint, at(0.16f, y), at(0.84f, y), strokeWidth * 0.8f, StrokeCap.Round)
                    drawCircle(tint, radius = 0.075f * w, center = at(knob, y))
                }
            }

            SkyGlyphKind.SOCIAL -> {
                drawCircle(tint, radius = 0.135f * w, center = at(0.36f, 0.34f))
                drawCircle(tint.copy(alpha = 0.72f), radius = 0.10f * w, center = at(0.68f, 0.40f))
                drawRoundRect(
                    color = tint,
                    topLeft = at(0.16f, 0.54f),
                    size = Size(0.42f * w, 0.28f * h),
                    cornerRadius = CornerRadius(0.14f * w, 0.14f * w)
                )
                drawRoundRect(
                    color = tint.copy(alpha = 0.72f),
                    topLeft = at(0.58f, 0.60f),
                    size = Size(0.30f * w, 0.22f * h),
                    cornerRadius = CornerRadius(0.11f * w, 0.11f * w)
                )
            }

            SkyGlyphKind.DEVICES -> {
                drawRoundRect(
                    color = tint,
                    topLeft = at(0.20f, 0.16f),
                    size = Size(0.60f * w, 0.68f * h),
                    cornerRadius = CornerRadius(0.14f * w, 0.14f * w),
                    style = stroke
                )
                drawCircle(tint, radius = 0.12f * w, center = at(0.50f, 0.56f), style = stroke)
                drawCircle(tint, radius = 0.035f * w, center = at(0.50f, 0.30f))
            }

            SkyGlyphKind.PRIVACY -> {
                drawRoundRect(
                    color = tint,
                    topLeft = at(0.26f, 0.46f),
                    size = Size(0.48f * w, 0.38f * h),
                    cornerRadius = CornerRadius(0.09f * w, 0.09f * w),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = at(0.35f, 0.16f),
                    size = Size(0.30f * w, 0.56f * h),
                    style = stroke
                )
                drawCircle(tint, radius = 0.045f * w, center = at(0.50f, 0.65f))
            }

            SkyGlyphKind.QUEUE -> {
                listOf(0.28f, 0.50f, 0.72f).forEach { y ->
                    drawCircle(tint, radius = 0.05f * w, center = at(0.20f, y))
                    drawLine(tint, at(0.36f, y), at(0.84f, y), strokeWidth, StrokeCap.Round)
                }
            }

            SkyGlyphKind.LYRICS -> {
                drawLine(tint, at(0.22f, 0.30f), at(0.78f, 0.30f), strokeWidth, StrokeCap.Round)
                drawLine(tint, at(0.22f, 0.50f), at(0.70f, 0.50f), strokeWidth, StrokeCap.Round)
                drawLine(tint, at(0.22f, 0.70f), at(0.56f, 0.70f), strokeWidth, StrokeCap.Round)
            }

            SkyGlyphKind.SHUFFLE -> {
                drawLine(tint, at(0.16f, 0.30f), at(0.68f, 0.70f), strokeWidth, StrokeCap.Round)
                drawLine(tint, at(0.16f, 0.70f), at(0.68f, 0.30f), strokeWidth, StrokeCap.Round)
                val down = Path().apply {
                    moveTo(0.84f * w, 0.74f * h)
                    lineTo(0.68f * w, 0.70f * h)
                    lineTo(0.80f * w, 0.58f * h)
                    close()
                }
                val up = Path().apply {
                    moveTo(0.84f * w, 0.26f * h)
                    lineTo(0.68f * w, 0.30f * h)
                    lineTo(0.80f * w, 0.42f * h)
                    close()
                }
                drawPath(down, tint)
                drawPath(up, tint)
            }
        }
    }
}
