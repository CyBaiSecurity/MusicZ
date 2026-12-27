package com.cybai.musicplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoplayExclusionsTest {
    private fun tooRecent(current: Long, heard: List<Long>, librarySize: Int) =
        AutoplayExclusions.tooRecent(current, heard, librarySize)

    @Test fun `songs above the tapped one may still be added`() =
        assertEquals(setOf<Long>(4), AutoplayExclusions.heardOrComing(listOf(1, 2, 3, 4), current = 3, heard = listOf(4)))

    @Test fun `heard songs and songs to come are not added`() =
        assertEquals(
            setOf<Long>(9, 2, 3, 4),
            AutoplayExclusions.heardOrComing(listOf(1, 2, 3, null, 4), current = 2, heard = listOf(9, 2))
        )

    @Test fun `half of a small library may come back`() =
        assertEquals(setOf<Long>(6, 5, 4), tooRecent(6, listOf(1, 2, 3, 4, 5, 6), librarySize = 6))

    @Test fun `two or three songs take turns`() {
        assertEquals(setOf<Long>(2), tooRecent(2, listOf(1, 2), librarySize = 2))
        assertEquals(setOf<Long>(3, 2), tooRecent(3, listOf(1, 2, 3), librarySize = 3))
    }

    @Test fun `the current song never comes right back`() {
        assertEquals(setOf<Long>(1), tooRecent(1, emptyList(), librarySize = 1))
        assertEquals(setOf<Long>(1), tooRecent(1, emptyList(), librarySize = 0))
    }

    @Test fun `at most twenty songs are held back`() =
        assertEquals((81L..100L).toSet(), tooRecent(100, (1L..100L).toList(), librarySize = 100))
}
