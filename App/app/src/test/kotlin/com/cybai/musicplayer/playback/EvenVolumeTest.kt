package com.cybai.musicplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class EvenVolumeTest {
    @Test fun `loud songs end up at the same level`() {
        // 6 dB over the target is about half the volume.
        assertEquals(0.501f, EvenVolume.volumeFor(-10f), 0.001f)
        assertEquals(0.708f, EvenVolume.volumeFor(-13f), 0.001f)
    }

    @Test fun `quiet and unmeasured songs play at full volume`() {
        for (loudness in listOf(-16f, -40f, null, Float.NaN, Float.NEGATIVE_INFINITY)) {
            assertEquals("$loudness", 1f, EvenVolume.volumeFor(loudness), 0f)
        }
    }

    @Test fun `never turned down by more than 12 dB`() {
        assertEquals(0.251f, EvenVolume.volumeFor(0f), 0.001f)
    }
}
