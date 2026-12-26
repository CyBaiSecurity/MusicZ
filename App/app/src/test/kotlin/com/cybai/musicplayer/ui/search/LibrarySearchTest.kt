package com.cybai.musicplayer.ui.search

import com.cybai.musicplayer.data.Playlist
import com.cybai.musicplayer.data.Song
import com.cybai.musicplayer.mood.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchTest {
    private var nextId = 1L
    private fun song(title: String, artist: String? = null, album: String? = null, plays: Int = 0, moods: String? = null) =
        nextId++.let { Song(it, title, "/$it.mp3", 1000, "u", it, playCount = plays, artist = artist, album = album, moods = moods) }

    private fun titles(query: String, vararg songs: Song) =
        LibrarySearch(songs.toList(), emptyList()).search(query).songs.map { it.title }

    @Test fun `every word must match, in title, artist or album`() {
        val songs = arrayOf(song("One More Time", "Daft Punk", "Discovery"), song("Time", "Pink Floyd"))
        assertEquals(listOf("One More Time"), titles("time daft", *songs))
        assertEquals(listOf("One More Time"), titles("discovery punk", *songs))
        assertEquals(emptyList<String>(), titles("time queen", *songs))
    }

    @Test fun `case, accents and punctuation do not matter`() {
        assertEquals(listOf("Déjà Vu"), titles("DEJA vu", song("Déjà Vu", "Beyoncé")))
        assertEquals(listOf("Deja Vu"), titles("déjà", song("Deja Vu")))
        for (query in listOf("dont", "don't", "don’t", "don t")) assertEquals(listOf("Don't Stop"), titles(query, song("Don't Stop")))
        for (query in listOf("acdc", "ac/dc", "ac dc", "ac-dc")) assertEquals(listOf("TNT"), titles(query, song("TNT", "AC/DC")))
        assertEquals(listOf("TNT"), titles("ac/dc", song("TNT", "AC DC")))
        assertEquals(listOf("Halo"), titles(" halo  - beyonce ", song("Halo", "Beyoncé")))
    }

    @Test fun `words are not matched across a space`() {
        assertEquals(emptyList<String>(), titles("hee", song("The End")))
    }

    @Test fun `title prefix, then word prefix, then contains`() {
        val songs = arrayOf(song("Glove", plays = 9), song("My Love", plays = 5), song("Love Me", plays = 1))
        assertEquals(listOf("Love Me", "My Love", "Glove"), titles("love", *songs))
    }

    @Test fun `ties go by play count, then title`() {
        val songs = arrayOf(song("Love C"), song("Love b"), song("Love A"), song("Love Z", plays = 3))
        assertEquals(listOf("Love Z", "Love A", "Love b", "Love C"), titles("love", *songs))
    }

    @Test fun `names made of symbols can be found`() {
        assertEquals(listOf("???", "Why???"), titles("???", song("Why???"), song("???"), song("Why")))
        assertEquals(emptyList<String>(), titles("  ", song("Why")))
    }

    @Test fun `finds artists and playlists by name`() {
        val songs = listOf(song("Bohemian Rhapsody", "Queen"), song("Halo", "Beyoncé"))
        val search = LibrarySearch(songs, listOf(Playlist(1, "Rock"), Playlist(2, "Queen of pop")))
        val results = search.search("queen")
        assertEquals(listOf("Bohemian Rhapsody"), results.songs.map { it.title })
        assertEquals(listOf("Queen"), results.artists.map { it.name })
        assertEquals(listOf("Queen of pop"), results.playlists.map { it.name })
        assertTrue(search.search("nothing").isEmpty)
    }

    @Test fun `only moods with songs`() {
        val moods = LibrarySearch(listOf(song("A", moods = "SLEEP,PARTY"), song("B", moods = "SLEEP"), song("C")), emptyList()).moods
        assertEquals(listOf(Mood.PARTY, Mood.SLEEP), moods.keys.toList())
        assertEquals(listOf("A", "B"), moods.getValue(Mood.SLEEP).map { it.title })
    }
}
