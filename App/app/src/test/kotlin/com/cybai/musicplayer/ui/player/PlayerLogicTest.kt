package com.cybai.musicplayer.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLogicTest {
    private var next = 0L
    private fun reconcile(old: List<QueueEntry>, vararg ids: String) = reconcileQueue(old, ids.toList()) { next++ }

    @Test fun `same song twice gets two keys`() {
        assertEquals(3, reconcile(emptyList(), "a", "b", "a").map { it.key }.toSet().size)
    }

    @Test fun `keys survive a move past a duplicate`() {
        val moved = reconcile(emptyList(), "a", "b", "a").moved(0, 2)
        assertEquals(moved, reconcile(moved, "b", "a", "a"))
    }

    @Test fun `inserting and removing keeps the other keys`() {
        val before = reconcile(emptyList(), "a", "b", "c")
        val after = reconcile(before, "a", "x", "c")
        assertEquals(before[0], after[0])
        assertEquals(before[2], after[2])
        assertTrue(after[1].key !in before.map { it.key })
    }

    @Test fun `current index prefers the reported one, then the closest match`() {
        val ids = listOf("a", "b", "a", "c", "a")
        assertEquals(2, currentQueueIndex(ids, 2, "a"))
        assertEquals(4, currentQueueIndex(ids, 5, "a"))
        assertEquals(1, currentQueueIndex(ids, 0, "b"))
        assertEquals(-1, currentQueueIndex(ids, 0, "z"))
    }

    @Test fun `muted text is readable on every tint`() {
        for (hue in 0..360 step 5) for (saturation in listOf(0f, 0.5f, 1f)) {
            assertTrue(contrast(Color(0xFFA5B0A8), safeTint(hue.toFloat(), saturation, dark = true)) >= 4.5f)
            assertTrue(contrast(Color(0xFF4B564E), safeTint(hue.toFloat(), saturation, dark = false)) >= 4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
        return (high + 0.05f) / (low + 0.05f)
    }
}
