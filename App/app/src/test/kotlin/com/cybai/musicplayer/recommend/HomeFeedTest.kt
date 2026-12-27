package com.cybai.musicplayer.recommend

import com.cybai.musicplayer.data.PlayEvent
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFeedTest {
    private var events = emptyList<PlayEvent>()
    private val feed = HomeFeed({ events }, { ListeningMoment(1_000_000_000_000, 20, 3) })
    private val songs = (1L..12).map {
        Song(it, "Song $it", "/$it.mp3", 200_000, "u$it", it, artist = "Artist ${it % 4}", analyzedAt = 1)
    }

    private fun update(songs: List<Song>, mood: Mood? = null, seed: Long = 1) = runBlocking { feed.update(songs, mood, seed) }

    @Test fun `listening does not move anything`() {
        val before = update(songs)
        events = listOf(PlayEvent(1, 5, 999_999_000_000, 200_000, 200_000, completed = true, skipped = false, hourOfDay = 20, dayOfWeek = 3))
        assertSame(before, update(songs.map { if (it.id == 5L) it.copy(playCount = 1, totalListenTimeMs = 5_000) else it }))
    }

    @Test fun `a like shows at once without moving the song`() {
        val before = update(songs)
        val after = update(songs.map { if (it.id == 5L) it.copy(isFavorite = true) else it })
        assertEquals(before.map { s -> s.songs.map { it.id } }, after.map { s -> s.songs.map { it.id } })
        assertTrue(after.flatMap { it.songs }.filter { it.id == 5L }.all { it.isFavorite })
    }

    @Test fun `moods found one by one count only when all songs are done`() {
        val waiting = songs.map { it.copy(analyzedAt = null) }
        val before = update(waiting)
        val half = waiting.map { if (it.id <= 6) it.copy(moods = "RELAX", analyzedAt = 1) else it }
        assertEquals(before.map { it.id }, update(half).map { it.id })
        assertTrue(update(half.map { it.copy(analyzedAt = 1) }).any { it.id == "mood_RELAX" })
    }

    @Test fun `new songs, moods and refreshes update the picks`() {
        update(songs)
        assertTrue(update(songs, Mood.PARTY).isEmpty())
        assertEquals(1, update(songs.map { if (it.id == 5L) it.copy(moods = "PARTY") else it }, Mood.PARTY).first().songs.size)
        assertNotEquals(update(songs, seed = 1), update(songs, seed = 2))
        assertTrue(update(songs.drop(1)).none { s -> s.songs.any { it.id == 1L } })
    }
}
