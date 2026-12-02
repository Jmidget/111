package com.jmidget.otosessionplayer

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun extractSeedColorFromUri(context: Context, artUri: Uri?, fallbackColor: Color): Color {
    if (artUri == null) return fallbackColor
    return withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(artUri)?.use { stream ->
                val bmp = BitmapFactory.decodeStream(stream) ?: return@withContext fallbackColor
                val palette = Palette.from(bmp).generate()
                val argb = palette.getVibrantColor(
                    palette.getMutedColor(
                        palette.getDominantColor(fallbackColor.toArgb())
                    )
                )
                Color(argb)
            } ?: fallbackColor
        } catch (e: Exception) {
            fallbackColor
        }
    }
}

fun buildDynamicOtoScheme(seed: Color, darkTheme: Boolean): ColorScheme {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seed.toArgb(), hsl)
    val hue = hsl[0]
    val sat = hsl[1].coerceIn(0.30f, 0.78f)

    fun hslColor(h: Float, s: Float, l: Float): Color =
        Color(ColorUtils.HSLToColor(floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))))

    return if (darkTheme) {
        darkColorScheme(
            primary = hslColor(hue, sat, 0.78f),
            onPrimary = hslColor(hue, 0.80f, 0.18f),
            primaryContainer = hslColor(hue, sat * 0.85f, 0.28f),
            onPrimaryContainer = hslColor(hue, 0.85f, 0.90f),
            secondaryContainer = hslColor(hue, sat * 0.45f, 0.22f),
            onSecondaryContainer = hslColor(hue, 0.40f, 0.90f),
            background = hslColor(hue, 0.16f, 0.07f),
            surface = hslColor(hue, 0.16f, 0.07f),
            surfaceContainerLowest = hslColor(hue, 0.16f, 0.05f),
            surfaceContainerLow = hslColor(hue, 0.16f, 0.10f),
            surfaceContainer = hslColor(hue, 0.16f, 0.13f),
            surfaceContainerHigh = hslColor(hue, 0.16f, 0.17f),
            surfaceContainerHighest = hslColor(hue, 0.16f, 0.22f),
            onSurface = hslColor(hue, 0.12f, 0.92f),
            onSurfaceVariant = hslColor(hue, 0.10f, 0.74f)
        )
    } else {
        lightColorScheme(
            primary = hslColor(hue, sat, 0.38f),
            onPrimary = Color.White,
            primaryContainer = hslColor(hue, sat * 0.85f, 0.90f),
            onPrimaryContainer = hslColor(hue, 0.80f, 0.15f),
            secondaryContainer = hslColor(hue, sat * 0.50f, 0.91f),
            onSecondaryContainer = hslColor(hue, 0.50f, 0.16f),
            background = hslColor(hue, 0.28f, 0.97f),
            surface = hslColor(hue, 0.28f, 0.97f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = hslColor(hue, 0.26f, 0.95f),
            surfaceContainer = hslColor(hue, 0.24f, 0.93f),
            surfaceContainerHigh = hslColor(hue, 0.22f, 0.90f),
            surfaceContainerHighest = hslColor(hue, 0.20f, 0.86f),
            onSurface = hslColor(hue, 0.15f, 0.12f),
            onSurfaceVariant = hslColor(hue, 0.12f, 0.34f)
        )
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSecs = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSecs / 3600L
    val mins = (totalSecs % 3600L) / 60L
    val secs = totalSecs % 60L
    return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format("%02d:%02d", mins, secs)
    }
}

suspend fun loadSongBitmap(context: Context, song: Song): android.graphics.Bitmap? {
    return withContext(Dispatchers.IO) {
        try {
            val mmr = android.media.MediaMetadataRetriever()
            mmr.setDataSource(context, song.contentUri)
            val pic = mmr.embeddedPicture
            mmr.release()
            if (pic != null && pic.isNotEmpty()) {
                return@withContext BitmapFactory.decodeByteArray(pic, 0, pic.size)
            }
        } catch (_: Throwable) {}

        try {
            context.contentResolver.openInputStream(song.albumArtUri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (_: Throwable) {
            null
        }
    }
}
