package com.cybai.musicplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoplayRepeatsTest {
    @Test fun `half of a small library may come back`() =
        assertEquals(setOf<Long>(6, 5, 4), AutoplayRepeats.tooRecent(listOf(6, 5, 4, 3, 2, 1), librarySize = 6))

    @Test fun `two or three songs take turns`() {
        assertEquals(setOf<Long>(2), AutoplayRepeats.tooRecent(listOf(2, 1), librarySize = 2))
        assertEquals(setOf<Long>(3, 2), AutoplayRepeats.tooRecent(listOf(3, 2, 1), librarySize = 3))
    }

    @Test fun `the current song never comes right back`() {
        assertEquals(setOf<Long>(1), AutoplayRepeats.tooRecent(listOf(1), librarySize = 1))
        assertEquals(setOf<Long>(1), AutoplayRepeats.tooRecent(listOf(1), librarySize = 0))
    }

    @Test fun `a song played twice counts once`() =
        assertEquals(setOf<Long>(1, 2), AutoplayRepeats.tooRecent(listOf(1, 2, 1, 2, 3), librarySize = 4))

    @Test fun `at most twenty songs are held back`() =
        assertEquals((100L downTo 81L).toSet(), AutoplayRepeats.tooRecent((100L downTo 1L).toList(), librarySize = 100))
}
