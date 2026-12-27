package com.cybai.musicplayer.mood

import com.cybai.musicplayer.mood.Mood.*
import org.junit.Assert.*
import org.junit.Test

class MoodClassifierTest {
    private val quiet = AudioFeatures(0.2f, 75f)
    private val middle = AudioFeatures(0.55f, 105f)
    private val loud = AudioFeatures(0.85f, 140f)

    private fun moods(title: String, tags: String? = null, features: AudioFeatures? = null, artist: String? = null) =
        MoodClassifier.classify(title, artist, tags, features)

    private fun assertHas(mood: Mood, title: String, tags: String? = null) =
        assertTrue("$title / $tags: ${moods(title, tags)}", mood in moods(title, tags))

    @Test
    fun readsEnglishWords() {
        assertHas(FOCUS, "Lo-Fi beats to study to")
        assertHas(RELAX, "Perfect (Acoustic)")
        assertHas(ROMANCE, "Track 1", "ballad, pop")
        assertHas(PARTY, "Track 1", "EDM,electronic")
        assertHas(ENERGIZE, "Levels (Remix)")
        assertHas(SLEEP, "Deep Sleep Music")
        assertHas(WORKOUT, "Workout mix 2024")
        assertHas(FEEL_GOOD, "All I Want for Christmas Is You")
        assertHas(SAD, "Sad song")
    }

    @Test
    fun readsFilipinoWords() {
        assertHas(SAD, "Hugot playlist")
        assertHas(ROMANCE, "Kilig")
        assertHas(SLEEP, "Pampatulog na tugtog")
        assertHas(ROMANCE, "Harana")
        assertHas(PARTY, "Budots Budots")
        assertHas(FEEL_GOOD, "Pasko na naman")
        assertHas(ROMANCE, "Mahál Kitá")
    }

    @Test
    fun matchesWholeWordsOnly() {
        assertTrue(moods("Partying Counterparty Sleepless Gladiator Unhappy").isEmpty())
        assertTrue(moods("Chilled Sadie Loveland Gymnopedie").isEmpty())
        assertTrue(moods("PARTYNEXTDOOR").isEmpty())
    }

    @Test
    fun negatedWordsAreNotEvidence() {
        for (title in listOf(
            "Don't Sleep", "Don\u2019t sleep", "No Sleep Till Brooklyn", "I Don't Want to Sleep", "Can't Sleep",
            "Never go to sleep", "Don't Be Sad", "No More Sad Songs", "Wag kang matulog", "Walang tulog"
        )) assertTrue("$title: ${moods(title)}", moods(title).none { it == SLEEP || it == SAD })
        assertHas(PARTY, "Don't Stop the Party")
        assertHas(ROMANCE, "Can't Help Falling in Love")
    }

    @Test
    fun ignoresMisleadingPhrasesAndArtistNames() {
        assertTrue(moods("Sleep Token - Euclid").isEmpty())
        assertTrue(moods("The Party Is Over").isEmpty())
        assertTrue(moods("The Summoning", tags = "Sleep", artist = "Sleep").isEmpty())
        assertTrue(moods("House of Cards").isEmpty())
        assertTrue(FOCUS in moods("Snowman", artist = "Lofi Girl"))
    }

    @Test
    fun wordsOutweighAudio() {
        assertTrue(SLEEP in moods("Pampatulog", features = loud))
        assertTrue(moods("Lofi study beats", features = loud).none { it == ENERGIZE || it == WORKOUT })
        assertTrue(moods("Party mix", features = quiet).none { it == RELAX || it == SLEEP })
    }

    @Test
    fun calmVersionOfRemixIsCalm() {
        assertEquals(setOf(FOCUS, RELAX), moods("Paraluman (Lofi Remix)"))
    }

    @Test
    fun audioSettlesUnclearWords() {
        assertTrue(moods("Love").isEmpty())
        assertTrue(ROMANCE in moods("Love", features = quiet))
        assertFalse(ROMANCE in moods("Love", features = loud))
    }

    @Test
    fun audioAloneNeverMeansSadOrRomance() {
        for (energy in 0..100) for (tempo in listOf(null, 60f, 90f, 120f, 180f)) {
            val result = moods("Track 1", features = AudioFeatures(energy / 100f, tempo))
            assertTrue(result.none { it == SAD || it == ROMANCE })
        }
        assertEquals(setOf(ENERGIZE, WORKOUT), moods("Track 1", features = loud))
        assertEquals(setOf(RELAX), moods("Track 1", features = quiet))
    }

    @Test
    fun weakEvidenceGivesNothing() {
        assertTrue(moods("Track 1", features = middle).isEmpty())
        assertTrue(moods("").isEmpty())
        assertTrue(moods("\u6771\u4eac", tags = " , ,").isEmpty())
    }

    @Test
    fun neverMoreThanThree() {
        val result = moods("Happy romantic party", "workout, edm, zumba, love songs, birthday, dance", loud)
        assertEquals(3, result.size)
    }
}
