package io.github.ruffleess.kittu.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.ruffleess.kittu.playback.artwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class ArtColors(
    val top: Color,
    val bottom: Color,
    val content: Color,
    val accent: Color,
    val onAccent: Color,
    val dark: Boolean,
)

private fun Color.withLuminance(dark: Boolean, limit: Float): Color {
    var color = this
    var step = 0
    while (step < 20 && (if (dark) color.luminance() > limit else color.luminance() < limit)) {
        color = lerp(color, if (dark) Color.Black else Color.White, 0.12f)
        step++
    }
    return color
}

private fun Int.toColor() = Color(this)

private fun extract(bitmap: Bitmap, darkTheme: Boolean): ArtColors {
    val palette = Palette.from(bitmap).maximumColorCount(24).generate()
    val swatches = palette.swatches
    val population = swatches.sumOf { it.population }.coerceAtLeast(1)
    val brightness = swatches.sumOf { Color(it.rgb).luminance().toDouble() * it.population } / population
    val useDark = if (darkTheme) brightness < 0.45 else brightness < 0.06
    val dominant = palette.dominantSwatch?.rgb?.toColor() ?: Color.Gray
    return if (useDark) {
        val top = (palette.darkVibrantSwatch ?: palette.darkMutedSwatch ?: palette.mutedSwatch)?.rgb?.toColor()?.withLuminance(true, 0.12f)
            ?: dominant.withLuminance(true, 0.12f)
        val accent = (palette.lightVibrantSwatch ?: palette.vibrantSwatch ?: palette.lightMutedSwatch)?.rgb?.toColor()?.withLuminance(false, 0.45f)
            ?: Color(0xFFE0E0E0)
        ArtColors(top, lerp(top, Color(0xFF080808), 0.75f), Color(0xFFF5F5F5), accent, Color(0xFF101010), true)
    } else {
        val top = (palette.lightVibrantSwatch ?: palette.lightMutedSwatch ?: palette.mutedSwatch)?.rgb?.toColor()?.withLuminance(false, 0.62f)
            ?: dominant.withLuminance(false, 0.62f)
        val accent = (palette.darkVibrantSwatch ?: palette.vibrantSwatch ?: palette.darkMutedSwatch)?.rgb?.toColor()?.withLuminance(true, 0.18f)
            ?: Color(0xFF202020)
        ArtColors(top, lerp(top, Color(0xFFFAFAFA), 0.7f), Color(0xFF141414), accent, Color.White, false)
    }
}

@Composable
fun rememberArtColors(url: String?, darkTheme: Boolean): ArtColors {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val fallback = ArtColors(
        scheme.primaryContainer, scheme.surface, scheme.onSurface, scheme.primary, scheme.onPrimary, darkTheme,
    )
    val extracted by produceState<ArtColors?>(null, url, darkTheme) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(artwork(url, 226))
                    .allowHardware(false)
                    .size(160)
                    .build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                result?.image?.toBitmap()?.let { extract(it, darkTheme) }
            }.getOrNull()
        } ?: value
    }
    val target = extracted ?: fallback
    val spec = tween<Color>(600)
    val top by animateColorAsState(target.top, spec, label = "top")
    val bottom by animateColorAsState(target.bottom, spec, label = "bottom")
    val content by animateColorAsState(target.content, spec, label = "content")
    val accent by animateColorAsState(target.accent, spec, label = "accent")
    val onAccent by animateColorAsState(target.onAccent, spec, label = "onAccent")
    return ArtColors(top, bottom, content, accent, onAccent, target.dark)
}

fun ColorScheme.forArt(colors: ArtColors): ColorScheme {
    val muted = colors.content.copy(alpha = 0.72f)
    val container = colors.accent.copy(alpha = 0.22f).compositeOver(colors.bottom)
    val high = colors.content.copy(alpha = 0.10f).compositeOver(colors.bottom)
    return copy(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        primaryContainer = container,
        onPrimaryContainer = colors.content,
        secondaryContainer = container,
        onSecondaryContainer = colors.content,
        surface = colors.bottom,
        onSurface = colors.content,
        onSurfaceVariant = muted,
        background = colors.bottom,
        onBackground = colors.content,
        surfaceContainerLow = high,
        surfaceContainer = high,
        surfaceContainerHigh = high,
        surfaceContainerHighest = colors.content.copy(alpha = 0.16f).compositeOver(colors.bottom),
        surfaceVariant = high,
        outline = muted,
        outlineVariant = colors.content.copy(alpha = 0.2f),
        inverseSurface = colors.content,
        inverseOnSurface = colors.bottom,
    )
}
