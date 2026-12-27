package com.cybai.musicplayer.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.cybai.musicplayer.data.Song
import java.io.File
import java.util.concurrent.atomic.AtomicLong

private const val KEY_QUEUE_ID = "queueId"
private const val KEY_DURATION = "durationMs"
private const val KEY_AUTOPLAY = "autoplay"
private const val KEY_RADIO = "radio"

private val nextQueueId = AtomicLong(1)

fun Song.toMediaItem(autoplay: Boolean = false, radio: Boolean = false): MediaItem {
    val uri = fileOrWebUri(filePath)
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        // Items read back from a MediaController have lost their uri; this copy survives, so they can be added again.
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist?.takeIf { it.isNotBlank() })
                .setArtworkUri(artwork?.takeIf { it.isNotBlank() }?.let(::fileOrWebUri))
                .setExtras(Bundle().apply {
                    putLong(KEY_QUEUE_ID, nextQueueId.getAndIncrement())
                    putLong(KEY_DURATION, durationMs)
                    putBoolean(KEY_AUTOPLAY, autoplay)
                    putBoolean(KEY_RADIO, radio)
                })
                .build()
        )
        .build()
}

/** Paths go through [Uri.fromFile] so names with # or % still open. */
private fun fileOrWebUri(value: String): Uri =
    if (value.startsWith("/")) Uri.fromFile(File(value)) else Uri.parse(value)

/** Tells two entries of the same song apart. Null for items another app added. */
val MediaItem.queueId: Long?
    get() = mediaMetadata.extras?.getLong(KEY_QUEUE_ID)?.takeIf { it != 0L }

/** Length from the library, for use until the player has read the file. */
val MediaItem.libraryDurationMs: Long
    get() = mediaMetadata.extras?.getLong(KEY_DURATION) ?: 0L

val MediaItem.addedByAutoplay: Boolean
    get() = mediaMetadata.extras?.getBoolean(KEY_AUTOPLAY) ?: false

/** Chosen by the app as part of a radio. Unlike autoplay songs, it stays when the queue is repeated. */
val MediaItem.addedByRadio: Boolean
    get() = mediaMetadata.extras?.getBoolean(KEY_RADIO) ?: false

/** Picked by the app, not by the user, so it may be swapped for other picks. */
val MediaItem.isSuggestion: Boolean
    get() = addedByAutoplay || addedByRadio

/** Swaps out everything but the playing item, so the sound never stops. */
fun Player.replaceQueueAroundCurrent(next: List<MediaItem>) {
    val current = currentMediaItemIndex
    removeMediaItems(current + 1, mediaItemCount)
    removeMediaItems(0, current)
    addMediaItems(next)
}
