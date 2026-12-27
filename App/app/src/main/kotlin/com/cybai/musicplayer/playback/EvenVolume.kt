package com.cybai.musicplayer.playback

import kotlin.math.pow

/**
 * Plays loud songs softer, so the volume stays about the same from song to song. Each song gets one fixed volume:
 * its own quiet and loud parts stay as they are. Quiet songs are never boosted, because that can distort.
 */
object EvenVolume {
    private const val TARGET_DB = -16f
    /** A wrong measurement must not make a song nearly silent. */
    private const val MOST_CUT_DB = -12f

    /** 1 is full volume. Songs that are not measured yet play at full volume. */
    fun volumeFor(loudnessDb: Float?): Float {
        if (loudnessDb == null || !loudnessDb.isFinite()) return 1f
        return 10f.pow((TARGET_DB - loudnessDb).coerceIn(MOST_CUT_DB, 0f) / 20)
    }
}
