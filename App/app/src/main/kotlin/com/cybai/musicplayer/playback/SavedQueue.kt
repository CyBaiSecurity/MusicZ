package com.cybai.musicplayer.playback

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** The queue as it is kept on the phone while the player is closed. [repeatMode] is the player's own number. */
data class SavedQueue(
    val songs: List<Entry>,
    val currentIndex: Int,
    val positionMs: Long,
    val title: String?,
    val repeatMode: Int
) {
    data class Entry(val songId: Long, val autoplay: Boolean = false, val radio: Boolean = false)

    /**
     * Leaves out every song that is not in [songIds]. The current song stays current; when it is gone, the next one
     * takes its place from the start, or the one before it when it was the last.
     */
    fun keepOnly(songIds: Set<Long>): SavedQueue {
        val kept = songs.filter { it.songId in songIds }
        val keptBefore = songs.take(currentIndex).count { it.songId in songIds }
        val currentStays = songs.getOrNull(currentIndex)?.let { it.songId in songIds } ?: false
        return copy(
            songs = kept,
            currentIndex = keptBefore.coerceAtMost(kept.lastIndex).coerceAtLeast(0),
            positionMs = if (currentStays) positionMs else 0
        )
    }

    fun encode(): String = listOf(
        HEADER,
        currentIndex,
        positionMs,
        repeatMode,
        if (title == null) "" else TITLE_MARK + title.replace('\n', ' '),
        songs.joinToString(" ") { "${it.songId}${if (it.autoplay) AUTOPLAY_MARK else if (it.radio) RADIO_MARK else ""}" },
        FOOTER
    ).joinToString("\n")

    companion object {
        private const val HEADER = "MusicZ queue 1"
        /** Shows that the file was written to the end. */
        private const val FOOTER = "end"
        private const val TITLE_MARK = "="
        private const val AUTOPLAY_MARK = "a"
        private const val RADIO_MARK = "r"

        /** Null when [text] is damaged. */
        fun decode(text: String): SavedQueue? {
            val lines = text.split('\n')
            if (lines.size != 7 || lines.first() != HEADER || lines.last() != FOOTER) return null
            val index = lines[1].toIntOrNull() ?: return null
            val position = lines[2].toLongOrNull()?.takeIf { it >= 0 } ?: return null
            val repeatMode = lines[3].toIntOrNull()?.takeIf { it in 0..2 } ?: return null
            val title = if (lines[4].startsWith(TITLE_MARK)) lines[4].removePrefix(TITLE_MARK) else null
            val songs = lines[5].split(' ').filter { it.isNotEmpty() }.map {
                val id = it.removeSuffix(AUTOPLAY_MARK).removeSuffix(RADIO_MARK).toLongOrNull() ?: return null
                Entry(id, autoplay = it.endsWith(AUTOPLAY_MARK), radio = it.endsWith(RADIO_MARK))
            }
            if (index !in songs.indices && !(songs.isEmpty() && index == 0)) return null
            return SavedQueue(songs, index, position, title, repeatMode)
        }
    }
}

/** Reads and writes the [SavedQueue]. Not for the main thread, and not for two threads at once. */
class QueueFile(private val directory: File) {
    private val file = File(directory, "queue.txt")

    /** Null when there is none or it is damaged. */
    fun read(): SavedQueue? = try {
        SavedQueue.decode(file.readText())
    } catch (e: IOException) {
        null
    }

    /** The old queue stays whole until the new one is complete. */
    @Throws(IOException::class)
    fun write(queue: SavedQueue) {
        val temporary = File(directory, "queue.txt.tmp")
        FileOutputStream(temporary).use {
            it.write(queue.encode().toByteArray())
            it.fd.sync()
        }
        if (!temporary.renameTo(file)) throw IOException("Could not replace $file")
    }
}
