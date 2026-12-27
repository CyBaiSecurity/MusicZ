package com.cybai.musicplayer.recommend

import com.cybai.musicplayer.data.PlayEvent
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood
import com.cybai.musicplayer.mood.moodSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class RecommenderTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val now = 1_700_000_000_000L
    private val evening = ListeningMoment(now, 20, Calendar.WEDNESDAY)

    private fun song(id: Long, artist: String? = "Artist $id", moods: String? = null, liked: Boolean = false, plays: Int = 0) = Song(
        id = id, title = "Song $id", filePath = "/$id.mp3", durationMs = 200_000, sourceUrl = "", dateAdded = now - 90 * day + id,
        artist = artist, moods = moods, isFavorite = liked, playCount = plays
    )

    private fun library(size: Int) = (1L..size).map { song(it) }

    private fun play(id: Long, ago: Long, atHour: Int = 13, on: Int = Calendar.WEDNESDAY) =
        PlayEvent(0, id, now - ago, 200_000, 200_000, completed = true, skipped = false, hourOfDay = atHour, dayOfWeek = on)

    private fun skip(id: Long, ago: Long) =
        PlayEvent(0, id, now - ago, 5_000, 200_000, completed = false, skipped = true, hourOfDay = 13, dayOfWeek = Calendar.WEDNESDAY)

    private fun plays(id: Long, count: Int, daysAgo: Int = 1, atHour: Int = 13) =
        (0 until count).map { play(id, (daysAgo + it) * day, atHour) }

    private fun home(songs: List<Song>, events: List<PlayEvent> = emptyList(), mood: Mood? = null, seed: Long = 1, at: ListeningMoment = evening) =
        Recommender.home(songs, events, at, mood, seed)

    private fun List<HomeSection>.ids(id: String) = first { it.id == id }.songs.map { it.id }
    private fun List<HomeSection>.has(id: String) = any { it.id == id }

    private fun radio(current: Song, songs: List<Song>, events: List<PlayEvent> = emptyList(), exclude: Set<Long> = emptySet(), limit: Int = 20) =
        Recommender.radio(current, songs, events, evening, exclude, limit, 1).map { it.id }

    private fun longestArtistRun(songs: List<Song>): Int {
        var longest = 0
        var run = 0
        songs.forEachIndexed { i, s ->
            run = if (i > 0 && songs[i - 1].artist == s.artist) run + 1 else 1
            longest = maxOf(longest, run)
        }
        return longest
    }

    @Test fun `empty library gives no sections`() = assertTrue(home(emptyList()).isEmpty())

    @Test fun `new library gets quick picks and recently added, and no claims about listening`() {
        val sections = home(library(40))
        assertEquals(listOf("quick_picks", "recently_added"), sections.map { it.id })
        assertEquals(20, sections.first().songs.size)
        assertEquals((40L downTo 26L).toList(), sections.ids("recently_added"))
        assertTrue(sections.all { it.reasons.isEmpty() })
    }

    @Test fun `single song library works even right after playing it`() {
        val sections = home(library(1), listOf(play(1, 5 * 60_000L)))
        assertEquals(listOf("quick_picks"), sections.map { it.id })
        assertEquals(listOf(1L), sections.ids("quick_picks"))
    }

    @Test fun `sections are never empty, repeated or near copies, and ids are unique`() {
        val songs = (1L..60L).map { song(it, "Artist ${it % 7}", moods = if (it % 2 == 0L) "RELAX,FOCUS,SLEEP" else "PARTY,WORKOUT") }
        val events = (1L..30L).flatMap { plays(it, (it % 6).toInt(), daysAgo = (it * 3).toInt(), atHour = 20) }
        val sections = home(songs, events)
        assertEquals(sections.size, sections.map { it.id }.toSet().size)
        sections.forEach { s ->
            assertTrue(s.songs.isNotEmpty())
            assertEquals(s.songs.size, s.songs.map { it.id }.toSet().size)
            assertTrue(s.reasons.keys.all { id -> s.songs.any { it.id == id } })
        }
        for (a in sections) for (b in sections) if (a !== b) assertNotEquals(a.songs.toSet(), b.songs.toSet())
        assertTrue(sections.count { it.id.startsWith("mood_") } in 1..3)
    }

    @Test fun `same input and seed give the same home, whatever order the data arrives in`() {
        val songs = library(50)
        val events = (1L..20L).flatMap { plays(it, 3) }
        assertEquals(home(songs, events), home(songs, events))
        assertEquals(home(songs, events).ids("quick_picks"), home(songs.reversed(), events.reversed()).ids("quick_picks"))
    }

    @Test fun `refresh reshuffles equal songs but keeps clear favorites on top and disliked ones out`() {
        val songs = library(60)
        val events = plays(1, 10) + (2L..10L).flatMap { id -> (1..4).map { skip(id, it * day) } }
        val refreshes = (1L..10L).map { home(songs, events, seed = it).ids("quick_picks") }
        assertTrue(refreshes.toSet().size > 5)
        refreshes.forEach {
            assertEquals(1L, it.first())
            assertTrue(it.none { id -> id in 2L..10L })
        }
    }

    @Test fun `recent listens outweigh old ones`() {
        val events = plays(1, 4, daysAgo = 100) + plays(2, 4, daysAgo = 2)
        assertEquals(listOf(2L, 1L), home(library(2), events).ids("quick_picks"))
    }

    @Test fun `one skip does not sink a song that is usually finished`() {
        val events = plays(1, 5) + skip(1, day) + plays(2, 1)
        assertEquals(1L, home(library(30), events).ids("quick_picks").first())
    }

    @Test fun `songs usually played at this hour rank higher, across midnight too`() {
        val events = plays(1, 6, atHour = 12) + plays(2, 6, atHour = 23)
        val midnight = ListeningMoment(now, 0, Calendar.WEDNESDAY)
        val noon = ListeningMoment(now, 12, Calendar.WEDNESDAY)
        assertEquals(2L, home(library(2), events, at = midnight).ids("quick_picks").first())
        assertEquals(1L, home(library(2), events, at = noon).ids("quick_picks").first())
    }

    @Test fun `one listen at this hour does not beat a steady favorite`() {
        val events = plays(1, 4, atHour = 8) + plays(2, 1, atHour = 20)
        assertEquals(1L, home(library(2), events).ids("quick_picks").first())
    }

    @Test fun `weekend songs rank higher at the weekend`() {
        val events = (0..7).flatMap { listOf(play(1, (it + 1) * day, on = Calendar.TUESDAY), play(2, (it + 1) * day, on = Calendar.SUNDAY)) }
        val saturday = ListeningMoment(now, 13, Calendar.SATURDAY)
        val monday = ListeningMoment(now, 13, Calendar.MONDAY)
        (1L..5L).forEach { seed ->
            assertEquals(2L, home(library(2), events, at = saturday, seed = seed).ids("quick_picks").first())
            assertEquals(1L, home(library(2), events, at = monday, seed = seed).ids("quick_picks").first())
        }
    }

    @Test fun `songs heard in the last two hours are held back from quick picks`() {
        val events = plays(1, 10) + play(1, hour)
        assertFalse(1L in home(library(30), events).ids("quick_picks"))
        assertTrue(1L in home(library(30), plays(1, 10) + play(1, 3 * hour)).ids("quick_picks"))
    }

    @Test fun `never played songs surface even when there are plenty of favorites`() {
        val picks = home(library(60), (1L..40L).flatMap { plays(it, 5) }).ids("quick_picks")
        assertTrue(picks.count { it > 40 } in 3..6)
    }

    @Test fun `liking an artist lifts their other songs, with channel suffixes ignored`() {
        val songs = library(80) + song(100, "Daft Punk") + song(101, "DaftPunkVEVO") + song(102, "daft punk - Topic")
        val quick = home(songs, plays(100, 8)).first { it.id == "quick_picks" }
        val ids = quick.songs.map { it.id }
        assertTrue(ids.containsAll(listOf(100L, 101L, 102L)))
        assertEquals("Because you like Daft Punk", quick.reasons[101L])
        assertEquals("Because you like Daft Punk", quick.reasons[102L])
    }

    @Test fun `quick picks avoid long runs of one artist`() {
        val songs = (1L..20L).map { song(it, "Favorite") } + (21L..40L).map { song(it, "Other ${it % 5}") }
        val quick = home(songs, (1L..20L).flatMap { plays(it, 6) }).first { it.id == "quick_picks" }
        assertTrue(longestArtistRun(quick.songs) <= 2)
    }

    @Test fun `variety does not bring in disliked songs`() {
        val songs = (1L..30L).map { song(it, "Favorite") } + (31L..40L).map { song(it, "Disliked") }
        val events = (1L..30L).flatMap { plays(it, 4) } + (31L..40L).flatMap { id -> (1..5).map { skip(id, it * day) } }
        assertTrue(home(songs, events).ids("quick_picks").all { it <= 30 })
    }

    @Test fun `speed dial holds up to nine most returned to songs, best first`() {
        val events = (1L..12L).flatMap { id -> (1..(id.toInt() + 1)).map { play(id, day + it * hour) } }
        val dial = home(library(60), events).first { it.id == "speed_dial" }
        assertEquals(SectionStyle.SPEED_DIAL, dial.style)
        assertEquals((12L downTo 4L).toList(), dial.songs.map { it.id })
    }

    @Test fun `play counts from before events were recorded still fill speed dial`() {
        val songs = library(40).map { if (it.id <= 5) it.copy(playCount = 20) else it }
        assertTrue((1L..5L).toSet().containsAll(home(songs).ids("speed_dial")))
        assertFalse(home(songs).has("rediscover"))
    }

    @Test fun `one evening of repeats is not called a habit`() {
        val oneEvening = (1..4).map { play(1, 8 * day + it * 600_000L, atHour = 20) }
        val reasons = home(library(12), oneEvening + (2L..4L).flatMap { plays(it, 4, daysAgo = 8, atHour = 20) })
            .first { it.id == "quick_picks" }.reasons
        assertNotEquals("You often play this in the evening", reasons[1L])
        assertEquals("You often play this in the evening", reasons[2L])
    }

    @Test fun `one skip does not keep a song out of its mood, repeated skips do`() {
        val songs = (1L..12L).map { song(it, moods = "FOCUS") } + (13L..60L).map { song(it) }
        fun focus(skips: Int) = home(songs, (1..skips).map { skip(1, it * day) }).ids("mood_FOCUS")
        assertTrue(1L in focus(1))
        assertFalse(1L in focus(3))
    }

    @Test fun `radio of the same song is not always the same list`() {
        val songs = library(30)
        fun radioWith(seed: Long) = Recommender.radio(songs[0], songs, emptyList(), evening, emptySet(), 20, seed).map { it.id }
        assertEquals(radioWith(1), radioWith(1))
        assertNotEquals(radioWith(1), radioWith(2))
    }

    @Test fun `speed dial only has full rows of three`() {
        fun dialSize(played: Int) =
            home(library(40).map { if (it.id <= played) it.copy(playCount = 20) else it }).ids("speed_dial").size
        assertEquals(listOf(3, 3, 6, 6, 6, 9, 9), (4..10).map(::dialSize))
    }

    @Test fun `time section and reason need evidence`() {
        val events = (1L..5L).flatMap { plays(it, 4, daysAgo = 8, atHour = 20) } +
            (6L..12L).flatMap { plays(it, 6, daysAgo = 8, atHour = 14) }
        val sections = home(library(50), events)
        assertEquals("Your evenings", sections.first { it.id == "time_evening" }.title)
        assertEquals((1L..5L).toSet(), sections.ids("time_evening").toSet())
        assertEquals("You often play this in the evening", sections.first { it.id == "quick_picks" }.reasons[1L])

        val morning = home(library(50), events, at = ListeningMoment(now, 9, Calendar.WEDNESDAY))
        assertFalse(morning.any { it.id.startsWith("time_") })
        assertFalse(home(library(50), (1L..5L).map { play(it, day, 20) }).any { it.id.startsWith("time_") })
    }

    @Test fun `on repeat is only said about songs finished several times this week`() {
        val events = plays(1, 4, daysAgo = 1) + plays(2, 4, daysAgo = 20)
        val reasons = home(library(30), events).first { it.id == "quick_picks" }.reasons
        assertEquals("On repeat lately", reasons[1L])
        assertNull(reasons[2L])
        assertTrue((3L..30L).all { reasons[it] == null || reasons[it] == "New to you" })
    }

    @Test fun `more from artist uses the clean artist name`() {
        val songs = library(40) + (100L..105L).map { song(it, "Nina - Topic") }
        val more = home(songs, plays(100, 5)).first { it.title.startsWith("More from") }
        assertEquals("More from Nina", more.title)
        assertEquals((100L..105L).toSet(), more.songs.map { it.id }.toSet())
        assertFalse(home(songs).any { it.title.startsWith("More from") })
    }

    @Test fun `rediscover has old favorites only`() {
        val events = (1L..4L).flatMap { plays(it, 4, daysAgo = 60) } + (5L..8L).flatMap { plays(it, 4, daysAgo = 5) } +
            (9L..12L).flatMap { plays(it, 1, daysAgo = 60) } + play(4, 3 * day)
        assertEquals(setOf(1L, 2L, 3L), home(library(50), events).ids("rediscover").toSet())
    }

    @Test fun `not played yet leaves out anything ever started`() {
        val songs = library(50).map { if (it.id == 50L) it.copy(playCount = 1) else it }
        val ids = home(songs, plays(1, 3) + (2L..40L).map { skip(it, 3 * day) }).ids("not_played")
        assertEquals((41L..49L).toSet(), ids.toSet())
    }

    @Test fun `mood filter shows only that mood, or nothing`() {
        val songs = library(30).map { if (it.id % 3 == 0L) it.copy(moods = "RELAX,SAD") else it }
        val sections = home(songs, plays(1, 5) + plays(3, 5), mood = Mood.RELAX)
        assertTrue(sections.isNotEmpty())
        assertTrue(sections.all { s -> s.songs.all { Mood.RELAX in it.moodSet } })
        assertTrue(home(songs, mood = Mood.PARTY).isEmpty())
    }

    @Test fun `mood mixes are named and hold only their mood`() {
        val songs = library(40).map { if (it.id <= 8) it.copy(moods = "RELAX") else it }
        val mix = home(songs).first { it.id == "mood_RELAX" }
        assertEquals("Relax mix", mix.title)
        assertEquals((1L..8L).toSet(), mix.songs.map { it.id }.toSet())
    }

    @Test fun `deleted songs, zero durations and a clock moved back are harmless`() {
        val broken = PlayEvent(0, 2, now - day, 60_000, 0, completed = false, skipped = false, hourOfDay = 20, dayOfWeek = 4)
        val songs = library(30).map { it.copy(durationMs = 0) }
        val events = plays(999, 50) + broken + (1..5).map { play(1, -400 * day - it * hour) }
        val sections = home(songs, events)
        assertTrue(sections.flatMap { it.songs }.none { it.id == 999L })
        // Listens dated in the future must neither hold the song back for a year nor count as this week.
        val quick = sections.first { it.id == "quick_picks" }
        assertTrue(quick.songs.any { it.id == 1L })
        assertNotEquals("On repeat lately", quick.reasons[1L])
        assertEquals(29, radio(songs[0], songs, events, limit = 100).size)
    }

    @Test fun `radio fills the limit when nothing is known, without current or excluded songs`() {
        val songs = library(40).map { it.copy(artist = null) }
        val next = radio(songs[0], songs, exclude = setOf(2, 3), limit = 25)
        assertEquals(25, next.toSet().size)
        assertTrue(next.none { it in setOf(1L, 2L, 3L) })
        assertEquals(37, radio(songs[0], songs, exclude = setOf(2, 3), limit = 100).size)
        assertTrue(radio(songs[0], songs, limit = 0).isEmpty())
        assertTrue(radio(songs[0], songs.take(1)).isEmpty())
        assertEquals(20, radio(song(500), songs).size)
    }

    @Test fun `radio prefers the same artist but keeps it varied`() {
        val songs = (1L..10L).map { song(it, "Same") } + (11L..40L).map { song(it) }
        val next = Recommender.radio(songs[0], songs, emptyList(), evening, emptySet(), 20, 1)
        assertEquals("Same", next.first().artist)
        assertTrue(longestArtistRun(next) <= 2)
    }

    @Test fun `radio uses moods, tags, energy and tempo`() {
        val current = song(1).copy(moods = "SLEEP", tags = "ambient, piano", energy = 0.1f, tempoBpm = 60f)
        val plain = (10L..40L).map { song(it) }
        assertEquals(2L, radio(current, plain + song(2, moods = "SLEEP")).first())
        assertEquals(2L, radio(current, plain + song(2).copy(tags = "Piano,Ambient")).first())
        assertEquals(2L, radio(current, plain + song(2).copy(energy = 0.12f)).first())
        assertEquals(2L, radio(current, plain + song(2).copy(tempoBpm = 120f)).first())
        assertEquals(2L, radio(current, plain + song(2).copy(energy = 1f, tempoBpm = 85f), limit = 100).last())
    }

    @Test fun `radio follows with songs often played in the same session`() {
        val session = (1..6).flatMap { listOf(play(1, it * day), play(2, it * day - 5 * 60_000L), play(3, it * day - 5 * hour)) }
        val next = radio(song(1), library(40), session)
        assertEquals(2L, next.first())
    }

    @Test fun `large libraries are fast enough`() {
        val songs = (1L..5000L).map { song(it, "Artist ${it % 300}", moods = "RELAX,FOCUS") }
        val events = (0 until 20_000).map { play((it * 7L) % 5000 + 1, it * hour / 5, it % 24) }
        repeat(5) { home(songs, events); radio(songs[0], songs, events) }
        fun best(block: () -> Unit) = (1..5).minOf { val t = System.nanoTime(); block(); (System.nanoTime() - t) / 1_000_000 }
        val homeMs = best { home(songs, events) }
        val radioMs = best { radio(songs[0], songs, events) }
        println("5000 songs, 20000 events: home $homeMs ms, radio $radioMs ms")
        assertTrue("home took $homeMs ms", homeMs < 150)
        assertTrue("radio took $radioMs ms", radioMs < 150)
    }

    private fun withEnergy(id: Long, energy: Float) = song(id).copy(energy = energy)

    private fun tuned(tuning: RadioTuning, songs: List<Song>) =
        Recommender.radio(songs[4], songs, emptyList(), evening, emptySet(), 20, 1, tuning)

    @Test fun `calmer and more upbeat pick from the right half of the library`() {
        val songs = (1L..9).map { withEnergy(it, it / 10f) }
        assertEquals(setOf(1L, 2L, 3L, 4L), tuned(RadioTuning.CALMER, songs).mapTo(HashSet()) { it.id })
        assertEquals(setOf(6L, 7L, 8L, 9L), tuned(RadioTuning.UPBEAT, songs).mapTo(HashSet()) { it.id })
        assertEquals(1L, tuned(RadioTuning.CALMER, songs).first().id)
        assertEquals(9L, tuned(RadioTuning.UPBEAT, songs).first().id)
        assertEquals(8, tuned(RadioTuning.ALL, songs).size)
    }

    @Test fun `tuning falls back to moods when the sound was not measured`() {
        val songs = (1L..9).map { song(it, moods = if (it % 2 == 0L) "SLEEP" else "PARTY") }
        assertEquals("SLEEP", tuned(RadioTuning.CALMER, songs).first().moods)
        assertEquals("PARTY", tuned(RadioTuning.UPBEAT, songs).first().moods)
    }

    @Test fun `connections only name what two songs really share`() {
        val current = song(1, "Luna", "RELAX").copy(energy = 0.5f, tempoBpm = 100f)
        val songs = listOf(
            current, song(2, "Luna"), song(3).copy(tempoBpm = 101f), song(4).copy(energy = 0.52f),
            song(5, moods = "RELAX"), song(6).copy(energy = 0.9f, tempoBpm = 135f)
        )
        assertEquals(
            mapOf(2L to "Same artist", 3L to "Similar tempo", 4L to "Same energy", 5L to "Same mood: Relax"),
            Recommender.connections(current, songs, emptyList())
        )
    }

    @Test fun `related never offers the current song or an empty section`() {
        val songs = library(8).map { if (it.id == 1L) it.copy(moods = "RELAX") else it } + song(9, "Artist 1", "RELAX") + song(10, moods = "RELAX")
        val sections = Recommender.related(songs[0], songs, emptyList(), evening, 1)
        assertEquals(listOf("related_alike", "related_artist", "related_mood"), sections.map { it.id })
        assertTrue(sections.none { s -> s.songs.isEmpty() || s.songs.any { it.id == 1L } })
        assertTrue(Recommender.related(songs[0], listOf(songs[0]), emptyList(), evening, 1).isEmpty())
    }

    @Test fun `moment mix fits the time of day and only claims habits that exist`() {
        val songs = library(20).map { if (it.id <= 6) it.copy(moods = "RELAX") else it }
        val mix = Recommender.momentMix(songs, emptyList(), evening, 1)!!
        assertEquals("Your evening mix" to "Easy songs to wind down", mix.title to mix.subtitle)
        assertEquals((1L..6).toSet(), mix.songs.mapTo(HashSet()) { it.id })
        val habit = (10L..15).flatMap { plays(it, 3, atHour = 20) }
        assertEquals("What you usually play in the evening", Recommender.momentMix(library(20), habit, evening, 1)!!.subtitle)
        assertEquals("Songs picked for right now", Recommender.momentMix(library(20), emptyList(), evening, 1)!!.subtitle)
        assertNull(Recommender.momentMix(library(4), emptyList(), evening, 1))
    }
}
