package com.cybai.musicplayer.worker

import com.cybai.musicplayer.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongImportTest {
    private val standard = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"

    @Test
    fun everyFormOfAYouTubeLinkBecomesTheSame() {
        listOf(
            "https://youtu.be/dQw4w9WgXcQ?si=abc",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDAMVM",
            "  m.youtube.com/watch?list=PL1&v=dQw4w9WgXcQ \n",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ",
            "Listen to this: https://youtu.be/dQw4w9WgXcQ."
        ).forEach { assertEquals(standard, SongLink.find(it)) }
    }

    @Test
    fun rejectsTextAndPagesThatAreNotOneSong() {
        listOf("", "hello", "https://", "local_sync", "https://localhost").forEach { assertNull(it, SongLink.find(it)) }
        assertFalse(SongLink.isSingleSong("https://www.youtube.com/playlist?list=PL1"))
        assertFalse(SongLink.isSingleSong("https://www.youtube.com/@someone"))
        assertTrue(SongLink.isSingleSong(standard))
        assertTrue(SongLink.isSingleSong("https://soundcloud.com/a/b"))
    }

    @Test
    fun findsSongSavedUnderAnotherFormOfTheLink() {
        fun song(id: Long, url: String) = Song(id, "t", "/f$id", 1, url, 0)
        val songs = listOf(song(1, "local_sync"), song(2, "https://youtu.be/dQw4w9WgXcQ?si=x"))
        assertEquals(2L, SongLink.findSaved(standard, songs)?.id)
        assertNull(SongLink.findSaved("https://soundcloud.com/a/b", songs))
    }

    @Test
    fun worksOutTitleAndArtist() {
        fun check(title: String, artist: String?, channel: String?, expectedTitle: String, expectedArtist: String?) =
            assertEquals(SongDetails(expectedTitle, expectedArtist), SongDetails.from(title, artist, channel))

        check("Hello", null, "Adele - Topic", "Hello", "Adele")
        check("Hello", "Adele - Topic", null, "Hello", "Adele")
        check("Hello - Live", null, "Adele - Topic", "Hello - Live", "Adele")
        check("Rick Astley - Never Gonna Give You Up", null, "RickAstleyVEVO", "Never Gonna Give You Up", "Rick Astley")
        check("Hurt – Johnny Cash", null, "Johnny Cash", "Hurt", "Johnny Cash")
        check("Daft Punk - Get Lucky - Edit", null, "Some channel", "Get Lucky - Edit", "Daft Punk")
        check("Daft Punk - Get Lucky", "Daft Punk, Pharrell Williams", "x", "Get Lucky", "Daft Punk, Pharrell Williams")
        check("Theme - Main title", "Hans Zimmer", "x", "Theme - Main title", "Hans Zimmer")
        check("Yellow - Official Video", null, "Coldplay", "Yellow - Official Video", "Coldplay")
        check("Self-made\nsong", null, null, "Self-made song", null)
    }
}
