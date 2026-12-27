package com.cybai.musicplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueOrderTest {
    private val original = listOf<Long?>(1, 2, 3, 4)

    private fun restore(ids: List<Long>, current: Long, autoplay: Set<Long> = emptySet()): List<Long> =
        QueueOrder.restored(ids, ids.map { it in autoplay }, ids.indexOf(current), original).map { ids[it] }

    @Test fun `shuffle keeps every song and puts the current one first`() {
        val order = QueueOrder.shuffled(20, 7)
        assertEquals(7, order.first())
        assertEquals((0 until 20).toList(), order.sorted())
    }

    @Test fun `restores the original order`() =
        assertEquals(listOf<Long>(1, 2, 3, 4), restore(listOf(3, 1, 4, 2), current = 1))

    @Test fun `removed songs stay removed`() =
        assertEquals(listOf<Long>(1, 3, 4), restore(listOf(3, 1, 4), current = 3))

    @Test fun `play next stays next and queued songs go last`() =
        assertEquals(listOf<Long>(1, 2, 3, 9, 4, 8), restore(listOf(3, 9, 1, 4, 2, 8), current = 3))

    @Test fun `playing a song added while shuffled continues with the original queue`() =
        assertEquals(listOf<Long>(1, 2, 3, 9, 4), restore(listOf(3, 9, 1, 4, 2), current = 9))

    @Test fun `autoplay songs stay at the end`() {
        assertEquals(listOf<Long>(1, 2, 3, 4, 8, 9), restore(listOf(3, 1, 4, 2, 8, 9), current = 2, autoplay = setOf(8, 9)))
        assertEquals(listOf<Long>(1, 2, 3, 4, 8, 9), restore(listOf(3, 1, 4, 2, 8, 9), current = 8, autoplay = setOf(8, 9)))
    }
}
