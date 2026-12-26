package com.cybai.musicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryIndexTest {
    private var nextId = 1L
    private fun song(artist: String?, album: String? = null, track: Int? = null) =
        nextId++.let { Song(it, "Song $it", "/$it.mp3", 1000, "u", it, artist = artist, album = album, trackNumber = track) }

    private fun artistsOf(vararg names: String?) =
        LibraryIndex.artists(names.map { song(it) }).associate { it.name to it.songs.size }

    @Test fun `one artist however the name is written`() {
        assertEquals(mapOf("Daft Punk" to 4), artistsOf("daftpunkVEVO", "Daft Punk", "Daft Punk - Topic", "DAFT PUNK"))
        assertEquals(emptyMap<String, Int>(), artistsOf(null, "", "<unknown>", "Unknown Artist"))
    }

    @Test fun `guests are left out`() {
        assertEquals(mapOf("Rihanna" to 3), artistsOf("Rihanna", "Rihanna feat. Drake", "Rihanna (ft. Drake)"))
    }

    @Test fun `joint songs count for each artist, but band names stay whole`() {
        assertEquals(mapOf("Ben&Ben" to 1, "Juan Karlos" to 1, "Moira" to 2), artistsOf("Moira", "Moira, Juan Karlos", "Ben&Ben"))
        assertEquals(mapOf("Earth, Wind & Fire" to 2), artistsOf("Earth, Wind & Fire", "Earth, Wind & Fire"))
    }

    @Test fun `albums are in track order and split by artist`() {
        val songs = listOf(
            song("Queen", "Greatest Hits", 2), song("Queen", "greatest hits", 1), song("Queen", " Greatest Hits "),
            song("ABBA", "Greatest Hits", 1), song("Queen"), song("Queen", "<unknown>")
        )
        val albums = LibraryIndex.albums(songs)
        assertEquals(listOf(1, 3), albums.map { it.songs.size }.sorted())
        val queen = albums.first { it.artist == "Queen" }
        assertEquals(listOf(2L, 1L, 3L), queen.songs.map { it.id })
        assertNotEquals(albums[0].key, albums[1].key)
    }

    @Test fun `an album without an artist still works`() {
        val album = LibraryIndex.albums(listOf(song(null, "Field recordings"))).single()
        assertNull(album.artist)
    }
}
