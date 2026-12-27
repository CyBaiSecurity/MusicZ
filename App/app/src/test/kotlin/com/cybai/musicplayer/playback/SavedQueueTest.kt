package com.cybai.musicplayer.playback

import com.cybai.musicplayer.playback.SavedQueue.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SavedQueueTest {
    @get:Rule val folder = TemporaryFolder()

    private val queue = SavedQueue(
        listOf(Entry(1), Entry(2), Entry(3, radio = true), Entry(2), Entry(4, autoplay = true)),
        currentIndex = 3, positionMs = 61_000, title = "Relax mix", repeatMode = 2
    )

    private fun SavedQueue.ids() = songs.map { it.songId }

    @Test fun `comes back as it was saved`() {
        for (title in listOf("Relax mix", null, "", "=1 ünï 🎵")) {
            val saved = queue.copy(title = title)
            assertEquals(saved, SavedQueue.decode(saved.encode()))
        }
    }

    @Test fun `an emptied queue stays empty`() {
        val empty = SavedQueue(emptyList(), 0, 0, null, 0)
        assertEquals(empty, SavedQueue.decode(empty.encode()))
    }

    @Test fun `a title with a line break does not damage the rest`() =
        assertEquals(queue.copy(title = "a b"), SavedQueue.decode(queue.copy(title = "a\nb").encode()))

    @Test fun `damaged text is no queue`() {
        val text = queue.encode()
        for (length in text.indices) assertNull(SavedQueue.decode(text.take(length)))
        assertNull(SavedQueue.decode(text.replace("1 2 3r", "1 x 3r")))
        assertNull(SavedQueue.decode(queue.copy(currentIndex = 5).encode()))
        assertNull(SavedQueue.decode(queue.copy(currentIndex = -1).encode()))
        assertNull(SavedQueue.decode(queue.copy(positionMs = -1).encode()))
        assertNull(SavedQueue.decode(queue.copy(repeatMode = 9).encode()))
    }

    @Test fun `nothing changes when every song is still there`() =
        assertEquals(queue, queue.keepOnly(setOf(1, 2, 3, 4)))

    @Test fun `the current song stays current when songs before it are gone`() {
        val kept = queue.keepOnly(setOf(2, 4))
        assertEquals(listOf<Long>(2, 2, 4), kept.ids())
        assertEquals(1, kept.currentIndex)
        assertEquals(61_000, kept.positionMs)
    }

    @Test fun `the next song starts from the beginning when the current one is gone`() {
        val kept = queue.keepOnly(setOf(1, 3, 4))
        assertEquals(listOf<Long>(1, 3, 4), kept.ids())
        assertEquals(2, kept.currentIndex)
        assertEquals(0, kept.positionMs)
    }

    @Test fun `the song before is used when the last one was playing and is gone`() {
        val kept = queue.copy(currentIndex = 4).keepOnly(setOf(1, 3))
        assertEquals(1, kept.currentIndex)
        assertEquals(0, kept.positionMs)
    }

    @Test fun `no songs left is an empty queue`() {
        val kept = queue.keepOnly(emptySet())
        assertEquals(emptyList<Long>(), kept.ids())
        assertEquals(0, kept.currentIndex)
    }

    @Test fun `the file keeps the newest queue and survives damage`() {
        val file = QueueFile(folder.root)
        assertNull(file.read())
        file.write(queue)
        file.write(queue.copy(currentIndex = 0))
        assertEquals(queue.copy(currentIndex = 0), file.read())
        assertEquals(listOf("queue.txt"), folder.root.list()?.toList())
        File(folder.root, "queue.txt").writeBytes(byteArrayOf(0, -1, 7))
        assertNull(file.read())
    }
}
