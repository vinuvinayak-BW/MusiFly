package com.example.musifly.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Colors for the dynamic Profile Header card: a gradient extracted from the user's avatar
 * plus text/badge colors chosen for WCAG-friendly contrast on that gradient.
 */
data class AdaptiveHeaderPalette(
    val top: Color,
    val mid: Color,
    val bottom: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val badgeBackground: Color,
    val badgeContent: Color,
    val badgeBorder: Color,
    val scrim: Color,
    val isLightBackground: Boolean
)

/**
 * Extracts dominant + vibrant colors from the saved profile photo with `androidx.palette`
 * on [Dispatchers.Default]. Monochrome photos (or missing photos) fall back to the app's
 * Obsidian `#0F172A` + Brushed Silver `#475569` gradient.
 */
object ProfilePaletteExtractor {
    private val FallbackObsidian = Color(0xFF0F172A)
    private val FallbackSilver = Color(0xFF475569)
    private val AppBackground = Color(0xFF050608)
    private val CrispWhite = Color(0xFFFFFFFF)
    private val DeepObsidian = Color(0xFF050608)

    private val cache = ConcurrentHashMap<String, AdaptiveHeaderPalette>()

    val Default: AdaptiveHeaderPalette = build(FallbackObsidian, FallbackSilver)

    suspend fun extract(file: File?): AdaptiveHeaderPalette {
        if (file == null || !file.exists()) return Default
        val cacheKey = "${file.absolutePath}|${file.lastModified()}|${file.length()}"
        cache[cacheKey]?.let { return it }
        return withContext(Dispatchers.Default) {
            cache[cacheKey]?.let { return@withContext it }
            val result = runCatching {
                val bitmap = decodeScaled(file) ?: return@runCatching Default
                val palette = Palette.from(bitmap).generate()
                val dominant = palette.dominantSwatch ?: palette.mutedSwatch
                val vibrant = palette.vibrantSwatch ?: palette.lightVibrantSwatch
                if (dominant == null && vibrant == null) {
                    // Fully monochrome / unreadable photo: use the silver-obsidian fallback.
                    Default
                } else {
                    val top = Color(vibrant?.rgb ?: dominant!!.rgb)
                    val mid = Color(dominant?.rgb ?: vibrant!!.rgb)
                    build(top, mid)
                }
            }.getOrDefault(Default)
            if (cache.size >= MAX_CACHE_ENTRIES) cache.clear()
            cache[cacheKey] = result
            result
        }
    }

    private fun decodeScaled(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > MAX_DECODE_SIZE || bounds.outHeight / sampleSize > MAX_DECODE_SIZE) {
            sampleSize *= 2
        }
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        )
    }

    private fun build(top: Color, mid: Color): AdaptiveHeaderPalette {
        val luminance = (
            ColorUtils.calculateLuminance(top.toArgb()) +
                ColorUtils.calculateLuminance(mid.toArgb())
            ) / 2.0
        val lightBackground = luminance > CONTRAST_LUMINANCE_THRESHOLD
        val textPrimary = if (lightBackground) DeepObsidian else CrispWhite
        val textSecondary = if (lightBackground) DeepObsidian.copy(alpha = 0.80f) else CrispWhite.copy(alpha = 0.82f)
        val badgeBackground = if (lightBackground) Color(0x66FFFFFF) else Color(0x40050608)
        val badgeContent = textPrimary
        val badgeBorder = if (lightBackground) Color(0x33050608) else Color(0x40FFFFFF)
        val scrim = if (lightBackground) Color(0x33FFFFFF) else Color(0x33050608)
        return AdaptiveHeaderPalette(
            top = top,
            mid = mid,
            bottom = AppBackground,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            badgeBackground = badgeBackground,
            badgeContent = badgeContent,
            badgeBorder = badgeBorder,
            scrim = scrim,
            isLightBackground = lightBackground
        )
    }

    private const val MAX_DECODE_SIZE = 160
    private const val MAX_CACHE_ENTRIES = 8
    // Luminance above which deep obsidian text gives the strongest contrast on the gradient.
    private const val CONTRAST_LUMINANCE_THRESHOLD = 0.36
}
