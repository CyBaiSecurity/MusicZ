package com.cybai.musicplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTest {
    private fun listen(heard: Long, duration: Long = 200_000) = Listen(1, 0, duration).apply { heardMs = heard }

    @Test fun `ignores listens under two seconds`() =
        assertNull(listen(1_999).toEvent(reachedEnd = true, movedOnByChoice = true))

    @Test fun `early skip by choice is a skip`() {
        val event = listen(10_000).toEvent(reachedEnd = false, movedOnByChoice = true)!!
        assertTrue(event.skipped)
        assertFalse(event.completed)
        assertEquals(10_000, event.listenedMs)
    }

    @Test fun `stopping early without moving on is not a skip`() =
        assertFalse(listen(10_000).toEvent(reachedEnd = false, movedOnByChoice = false)!!.skipped)

    @Test fun `moving on after 30 seconds or half is not a skip`() {
        assertFalse(listen(30_000).toEvent(reachedEnd = false, movedOnByChoice = true)!!.skipped)
        assertFalse(listen(10_000, 20_000).toEvent(reachedEnd = false, movedOnByChoice = true)!!.skipped)
    }

    @Test fun `80 percent or the end is completed`() {
        assertTrue(listen(160_000).toEvent(reachedEnd = false, movedOnByChoice = true)!!.completed)
        assertFalse(listen(159_999).toEvent(reachedEnd = false, movedOnByChoice = true)!!.completed)
        assertTrue(listen(5_000).toEvent(reachedEnd = true, movedOnByChoice = false)!!.completed)
    }

    @Test fun `unknown duration needs 30 seconds`() {
        assertFalse(listen(29_999, 0).countsAsPlay)
        assertTrue(listen(30_000, 0).countsAsPlay)
    }
}
