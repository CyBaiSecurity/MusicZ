package com.cybai.musicplayer.playback

import com.cybai.musicplayer.data.PlayEvent
import java.util.Calendar

/** One listen in progress. Turns heard time into a [PlayEvent]. */
class Listen(val songId: Long, private val startedAt: Long, var durationMs: Long) {
    var heardMs = 0L

    /** 30 s or half of the song was heard. */
    val countsAsPlay: Boolean
        get() = heardMs >= 30_000 || (durationMs > 0 && heardMs * 2 >= durationMs)

    val isLongEnough: Boolean get() = heardMs >= 2_000

    fun toEvent(reachedEnd: Boolean, movedOnByChoice: Boolean): PlayEvent? {
        if (!isLongEnough) return null
        val completed = reachedEnd || (durationMs > 0 && heardMs * 10 >= durationMs * 8)
        val start = Calendar.getInstance().apply { timeInMillis = startedAt }
        return PlayEvent(
            songId = songId,
            startedAt = startedAt,
            listenedMs = heardMs,
            durationMs = durationMs,
            completed = completed,
            skipped = movedOnByChoice && !completed && !countsAsPlay,
            hourOfDay = start.get(Calendar.HOUR_OF_DAY),
            dayOfWeek = start.get(Calendar.DAY_OF_WEEK)
        )
    }
}
