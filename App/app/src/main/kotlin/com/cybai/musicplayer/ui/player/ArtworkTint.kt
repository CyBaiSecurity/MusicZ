package com.cybai.musicplayer.ui.player

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class ArtworkHue(val hue: Float, val saturation: Float)

/** A soft background colour taken from the artwork. Keeps the previous colour until the new one is ready. */
@Composable
internal fun artworkTint(url: String?): Color {
    val context = LocalContext.current
    val hue by produceState<ArtworkHue?>(null, url) {
        value = if (url == null) null else {
            val request = ImageRequest.Builder(context).data(url).size(128).allowHardware(false).build()
            context.imageLoader.execute(request).drawable?.let { drawable ->
                withContext(Dispatchers.Default) {
                    val palette = Palette.from(drawable.toBitmap()).generate()
                    (palette.vibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch)
                        ?.hsl?.let { ArtworkHue(it[0], it[1]) }
                }
            }
        }
    }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return hue?.let { safeTint(it.hue, it.saturation, dark) } ?: MaterialTheme.colorScheme.surfaceContainerHigh
}

/** Only the hue really comes from the artwork: fixed lightness keeps theme text readable on any cover. */
internal fun safeTint(hue: Float, saturation: Float, dark: Boolean): Color =
    Color.hsl(hue.coerceIn(0f, 360f), saturation.coerceIn(0f, 0.45f), if (dark) 0.16f else 0.88f)
