package com.cybai.musicplayer.ui.player

import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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

internal data class ArtworkHue(val hue: Float, val saturation: Float)

/** Player backgrounds in the colour of the cover. [bar] is the mini player, [sheet] the panel with the queue. */
internal data class PlayerColors(val top: Color, val bottom: Color, val sheet: Color, val bar: Color)

/** Lets the player open in the colour the mini player already shows. */
private val knownHues = LruCache<String, ArtworkHue>(200)

/** Keeps the previous colours until the new ones are ready, then fades over. */
@Composable
internal fun playerColors(url: String?): PlayerColors {
    val context = LocalContext.current
    val hue by produceState(url?.let(knownHues::get), url) {
        value = url?.let { knownHues.get(it) } ?: url?.let {
            val request = ImageRequest.Builder(context).data(url).size(128).allowHardware(false).build()
            context.imageLoader.execute(request).drawable?.let { drawable ->
                withContext(Dispatchers.Default) {
                    val palette = Palette.from(drawable.toBitmap()).generate()
                    (palette.vibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch)
                        ?.hsl?.let { ArtworkHue(it[0], it[1]) }
                }
            }?.also { knownHues.put(url, it) }
        }
    }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val target = colorsFor(hue, dark)
    @Composable
    fun fade(color: Color) = animateColorAsState(color, tween(600), label = "player color").value
    return PlayerColors(fade(target.top), fade(target.bottom), fade(target.sheet), fade(target.bar))
}

/** Only the hue really comes from the cover: fixed lightness keeps text readable on any of them. */
internal fun colorsFor(cover: ArtworkHue?, dark: Boolean): PlayerColors {
    val hue = cover?.hue?.coerceIn(0f, 360f) ?: 140f
    val saturation = cover?.saturation?.coerceIn(0f, 1f) ?: 0.1f
    fun shade(maxSaturation: Float, lightness: Float) = Color.hsl(hue, saturation.coerceAtMost(maxSaturation), lightness)
    return if (dark) PlayerColors(shade(0.5f, 0.24f), shade(0.36f, 0.09f), shade(0.36f, 0.14f), shade(0.36f, 0.18f))
    else PlayerColors(shade(0.45f, 0.82f), shade(0.45f, 0.95f), shade(0.45f, 0.92f), shade(0.45f, 0.88f))
}

/** Second-line text on any of the [PlayerColors]. */
internal fun mutedOn(onSurface: Color) = onSurface.copy(alpha = 0.8f)
